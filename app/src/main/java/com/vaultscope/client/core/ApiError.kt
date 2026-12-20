package com.vaultscope.client.core

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

sealed class ApiException(message: String) : Exception(message) {
    class Offline : ApiException("You're offline. Check your connection and try again.")
    class Unauthorized : ApiException("Your session has ended. Please sign in again.")
    class Forbidden(message: String) : ApiException(message)
    class NotFound(message: String) : ApiException(message)
    class RateLimited : ApiException("Too many requests. Please wait a moment and try again.")
    class Server(val status: Int, message: String) : ApiException(message)
    class Decoding(detail: String) : ApiException("The server sent an unexpected response.") {
        val detail: String = detail
    }
    class Transport(message: String) : ApiException(message)

    val isTransient: Boolean
        get() = when (this) {
            is Transport, is RateLimited -> true
            is Server -> status in setOf(502, 503, 504)
            else -> false
        }
}

/** A message that can be shown to the user for any failure. */
val Throwable.userMessage: String
    get() = when (this) {
        is ApiException -> message ?: "Something went wrong."
        is IOException -> "Can't reach VaultScope. Check your connection and try again."
        else -> message?.takeIf { it.isNotBlank() } ?: "Something went wrong."
    }

/** Rethrows coroutine cancellation so it is never reported as an error. */
fun Throwable.rethrowIfCancelled() {
    if (this is CancellationException) throw this
}
