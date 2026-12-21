package com.vaultscope.client.core

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import com.vaultscope.client.R

sealed class ApiException(message: String) : Exception(message) {
    class Offline : ApiException(tr(R.string.you_re_offline_check_your_connection))
    class Unauthorized : ApiException(tr(R.string.your_session_has_ended_please_sign))
    class Forbidden(message: String) : ApiException(message)
    class NotFound(message: String) : ApiException(message)
    class RateLimited : ApiException(tr(R.string.too_many_requests_please_wait_a))
    class Server(val status: Int, message: String) : ApiException(message)
    class Decoding(detail: String) : ApiException(tr(R.string.the_server_sent_an_unexpected_response)) {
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
        is ApiException -> message ?: tr(R.string.something_went_wrong)
        is IOException -> tr(R.string.can_t_reach_vaultscope_check_your)
        else -> message?.takeIf { it.isNotBlank() } ?: tr(R.string.something_went_wrong)
    }

/** Rethrows coroutine cancellation so it is never reported as an error. */
fun Throwable.rethrowIfCancelled() {
    if (this is CancellationException) throw this
}
