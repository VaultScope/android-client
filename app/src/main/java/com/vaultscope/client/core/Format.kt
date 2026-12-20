package com.vaultscope.client.core

import android.text.format.DateUtils
import kotlinx.serialization.json.JsonElement
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

/** A monetary amount. The API sends decimal strings (`"5.99"`); numbers are accepted too. */
@JvmInline
value class Money(val value: BigDecimal) {
    val formatted: String
        get() = NumberFormat.getCurrencyInstance(Locale.getDefault()).apply {
            currency = Currency.getInstance("EUR")
        }.format(value)

    val isPositive: Boolean get() = value.signum() > 0
    val isZero: Boolean get() = value.signum() == 0

    companion object {
        val Zero = Money(BigDecimal.ZERO)

        fun from(json: JsonElement?): Money =
            json.str?.trim()?.toBigDecimalOrNull()?.let(::Money) ?: Zero
    }
}

object DateParsing {
    /** Parses `2026-12-16T09:00:00.123456Z` style timestamps and plain `2026-12-16` dates. */
    fun parse(raw: String?): Instant? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        attempt { OffsetDateTime.parse(text).toInstant() }?.let { return it }
        attempt { Instant.parse(text) }?.let { return it }
        // Timestamps without an offset are UTC.
        attempt { java.time.LocalDateTime.parse(text).atZone(ZoneId.of("UTC")).toInstant() }?.let { return it }
        return attempt { LocalDate.parse(text.take(10)).atStartOfDay(ZoneId.systemDefault()).toInstant() }
    }

    private inline fun attempt(block: () -> Instant): Instant? = try {
        block()
    } catch (e: java.time.format.DateTimeParseException) {
        null
    }
}

fun JsonElement?.instant(): Instant? = DateParsing.parse(str)

private val dateFormatter: DateTimeFormatter
    get() = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault())

private val dateTimeFormatter: DateTimeFormatter
    get() = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(Locale.getDefault())

val Instant.shortDate: String get() = dateFormatter.format(atZone(ZoneId.systemDefault()))

val Instant.shortDateTime: String get() = dateTimeFormatter.format(atZone(ZoneId.systemDefault()))

val Instant.relative: String
    get() = DateUtils.getRelativeTimeSpanString(
        toEpochMilli(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
    ).toString()

/** `waiting_customer` → "Waiting Customer". */
val String.humanized: String
    get() = replace('_', ' ').replace('-', ' ')
        .split(' ')
        .filter { it.isNotEmpty() }
        .joinToString(" ") { word -> word.replaceFirstChar { it.titlecase(Locale.getDefault()) } }

/** Memory sizes given in MB, shown as "4 GB" or "512 MB". */
val Int.megabytesText: String get() = if (this >= 1024 && this % 1024 == 0) "${this / 1024} GB" else "$this MB"
