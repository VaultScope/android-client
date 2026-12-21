package com.vaultscope.client.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.ConnectException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import com.vaultscope.client.R

/**
 * The VAMOS REST client.
 *
 * Authenticated requests carry the session JWT as a bearer token, which the API accepts without a
 * CSRF token. Unauthenticated mutating requests (sign-in, password reset) go through the CSRF
 * handshake instead. GET requests retry on transient failures; mutations are never retried.
 */
object Api {
    const val BASE_URL = "https://api.vaultscope.de"
    const val STORE = "/api/storefront"
    private val baseUrl: HttpUrl = BASE_URL.toHttpUrl()
    private val jsonType = "application/json".toMediaType()

    val http: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(MemoryCookieJar())
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .apply { demoInterceptor?.let(::addInterceptor) }
        .build()

    @Volatile
    var token: String? = null

    /** Called when an authenticated request is rejected because the session ended. */
    @Volatile
    var onUnauthorized: (() -> Unit)? = null

    @Volatile
    private var csrfToken: String? = null

    val hasToken: Boolean get() = token != null

    /** Whether a URL points at the VaultScope API, so it may receive the session token. */
    fun isApiUrl(url: HttpUrl): Boolean = url.scheme == "https" && url.host == baseUrl.host

    // MARK: Typed helpers

    suspend fun json(
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        body: JsonElement? = null,
        authenticated: Boolean = true,
    ): JsonElement {
        val bytes = send(method, path, query, body, authenticated)
        return parse(bytes)
    }

    suspend fun perform(
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        body: JsonElement? = null,
        authenticated: Boolean = true,
    ) {
        send(method, path, query, body, authenticated)
    }

    suspend fun send(
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        body: JsonElement? = null,
        authenticated: Boolean = true,
    ): ByteArray {
        val payload = body?.toString()?.toRequestBody(jsonType)
        return execute(method, path, query, payload, authenticated)
    }

    /** Uploads one file as `multipart/form-data` in the field `file`. */
    suspend fun upload(path: String, fileName: String, mimeType: String, data: ByteArray): JsonElement {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", fileName, data.toRequestBody(mimeType.toMediaType()))
            .build()
        return parse(execute("POST", path, emptyMap(), body, authenticated = true))
    }

    fun parse(bytes: ByteArray): JsonElement {
        if (bytes.isEmpty()) return JsonNull
        return try {
            JsonParser.parseToJsonElement(bytes.decodeToString())
        } catch (e: Exception) {
            throw ApiException.Decoding(e.message ?: "Invalid JSON")
        }
    }

    // MARK: Core

    private suspend fun execute(
        method: String,
        path: String,
        query: Map<String, String>,
        body: RequestBody?,
        authenticated: Boolean,
    ): ByteArray {
        val attempts = if (method == "GET") 3 else 1
        var attempt = 1
        while (true) {
            try {
                return attemptOnce(method, path, query, body, authenticated, allowCsrfRefresh = true)
            } catch (e: ApiException) {
                if (attempt < attempts && e.isTransient) {
                    delay(400L * attempt)
                    attempt++
                    continue
                }
                throw e
            }
        }
    }

    private suspend fun attemptOnce(
        method: String,
        path: String,
        query: Map<String, String>,
        body: RequestBody?,
        authenticated: Boolean,
        allowCsrfRefresh: Boolean,
    ): ByteArray {
        val url = baseUrl.newBuilder().encodedPath(path).apply {
            query.toSortedMap().forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()

        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "VaultScope-Android/2.0")

        val bearer = if (authenticated) token else null
        if (bearer != null) builder.header("Authorization", "Bearer $bearer")
        val needsCsrf = method != "GET" && bearer == null
        if (needsCsrf) fetchCsrf()?.let { builder.header("x-csrf-token", it) }

        val requestBody = body ?: if (method in setOf("POST", "PUT", "PATCH")) ByteArray(0).toRequestBody(null) else null
        builder.method(method, requestBody)

        val response = try {
            http.newCall(builder.build()).await()
        } catch (e: UnknownHostException) {
            throw ApiException.Offline()
        } catch (e: ConnectException) {
            throw ApiException.Offline()
        } catch (e: IOException) {
            throw ApiException.Transport(e.message ?: tr(R.string.network_error))
        }

        response.use { r ->
            val bytes = r.body.bytes()
            when (r.code) {
                in 200..299 -> return bytes
                401 -> {
                    if (bearer != null) {
                        onUnauthorized?.invoke()
                        throw ApiException.Unauthorized()
                    }
                    throw ApiException.Server(401, message(bytes) ?: tr(R.string.invalid_email_or_password))
                }
                403 -> {
                    if (needsCsrf && allowCsrfRefresh) {
                        csrfToken = null
                        return attemptOnce(method, path, query, body, authenticated, allowCsrfRefresh = false)
                    }
                    throw ApiException.Forbidden(message(bytes) ?: tr(R.string.you_don_t_have_permission_to))
                }
                404 -> throw ApiException.NotFound(message(bytes) ?: tr(R.string.not_found))
                429 -> throw ApiException.RateLimited()
                else -> throw ApiException.Server(r.code, message(bytes) ?: tr(R.string.something_went_wrong_x, r.code))
            }
        }
    }

    private suspend fun fetchCsrf(): String? {
        csrfToken?.let { return it }
        val request = Request.Builder()
            .url(baseUrl.newBuilder().encodedPath("/api/csrf").build())
            .header("Accept", "application/json")
            .build()
        return try {
            http.newCall(request).await().use { r ->
                if (!r.isSuccessful) return null
                parse(r.body.bytes())["token"].str?.also { csrfToken = it }
            }
        } catch (e: Exception) {
            e.rethrowIfCancelled()
            null
        }
    }

    /** The server's error text. Bare status codes ("unauthorized", "forbidden") aren't shown; the caller's wording is used. */
    private fun message(bytes: ByteArray): String? = try {
        val json = parse(bytes)
        (json["message"].str ?: json["error"].str)?.takeUnless { it in statusCodes }
    } catch (e: Exception) {
        null
    }

    private val statusCodes = setOf("unauthorized", "forbidden", "not_found", "not found")
}

/** Runs a call on OkHttp's dispatcher and cancels it with the coroutine. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            continuation.resume(response) { _, value, _ -> value.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (!continuation.isCancelled) continuation.resumeWithException(e)
        }
    })
}

/** Keeps the CSRF cookie for this process only. */
private class MemoryCookieJar : CookieJar {
    private val cookies = mutableMapOf<String, Cookie>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { this.cookies["${it.domain}|${it.path}|${it.name}"] = it }
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        cookies.values.removeAll { it.expiresAt < now }
        return cookies.values.filter { it.matches(url) }
    }
}
