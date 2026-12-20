package com.vaultscope.client.core

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.vaultscope.client.model.TicketMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

/**
 * Live ticket replies over Server-Sent Events.
 *
 * The stream authenticates with a single-use ticket from `POST /api/auth/sse-ticket`, so the session
 * token never appears in a URL. It reconnects with backoff until the collector is cancelled.
 */
object TicketStream {
    private val streamClient by lazy {
        Api.http.newBuilder()
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    fun messages(ticketId: String): Flow<TicketMessage> = channelFlow {
        var backoff = 1_000L
        while (isActive) {
            try {
                connect(ticketId).collect { message ->
                    backoff = 1_000L
                    send(message)
                }
            } catch (e: Exception) {
                e.rethrowIfCancelled()
            }
            delay(backoff)
            backoff = min(backoff * 2, 30_000L)
        }
    }

    private suspend fun connect(ticketId: String): Flow<TicketMessage> {
        val ticket = Api.sseTicket()
        val url = Api.BASE_URL.toHttpUrl().newBuilder()
            .encodedPath("/api/storefront/tickets/$ticketId/events")
            .addQueryParameter("ticket", ticket)
            .build()
        val request = Request.Builder().url(url).header("Accept", "text/event-stream").build()

        return callbackFlow {
            val source = EventSources.createFactory(streamClient).newEventSource(request, object : EventSourceListener() {
                override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                    runCatching { TicketMessage.from(Api.parse(data.toByteArray())) }.getOrNull()?.let { trySend(it) }
                }

                override fun onClosed(eventSource: EventSource) {
                    close()
                }

                override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                    close()
                }
            })
            awaitClose { source.cancel() }
        }
    }
}

object ImagePreparation {
    /** Re-encodes a picked photo as a JPEG no larger than [maxDimension], so huge or HEIC originals upload reliably. */
    suspend fun jpeg(resolver: ContentResolver, uri: Uri, maxDimension: Int = 2048): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val source = ImageDecoder.createSource(resolver, uri)
            val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val longest = max(info.size.width, info.size.height)
                if (longest > maxDimension) {
                    val scale = maxDimension.toFloat() / longest
                    decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                out.toByteArray()
            }
        } catch (e: Exception) {
            null
        }
    }
}
