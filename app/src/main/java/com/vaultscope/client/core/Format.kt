package com.vaultscope.client.core

import android.text.format.DateUtils
import com.vaultscope.client.R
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

/** Labels for status, category and action values from the API. Values the app doesn't know fall back to [humanized]. */
private val apiValueLabels: Map<String, Int> = mapOf(
    "running" to R.string.value_running,
    "active" to R.string.value_active,
    "pending" to R.string.value_pending,
    "suspended" to R.string.value_suspended,
    "terminated" to R.string.value_terminated,
    "stopped" to R.string.value_stopped,
    "offline" to R.string.value_offline,
    "online" to R.string.value_online,
    "starting" to R.string.value_starting,
    "stopping" to R.string.value_stopping,
    "provisioning" to R.string.value_provisioning,
    "installing" to R.string.value_installing,
    "connected" to R.string.value_connected,
    "verified" to R.string.value_verified,
    "unverified" to R.string.value_unverified,
    "ready" to R.string.value_ready,
    "failed" to R.string.value_failed,
    "error" to R.string.value_error,
    "unreachable" to R.string.value_unreachable,
    "unknown" to R.string.value_unknown,
    "payment_received" to R.string.value_payment_received,
    "hardware_setup" to R.string.value_hardware_setup,
    "action_required" to R.string.value_action_required,
    "cancelled" to R.string.value_cancelled,
    "draft" to R.string.value_draft,
    "paid" to R.string.value_paid,
    "overdue" to R.string.value_overdue,
    "void" to R.string.value_void,
    "refunded" to R.string.value_refunded,
    "kleinunternehmer_19_ustg" to R.string.value_tax_small_business,
    "standard_vat_19" to R.string.value_tax_vat_19,
    "unverified_pending" to R.string.value_tax_pending,
    "open" to R.string.value_open,
    "in_progress" to R.string.value_in_progress,
    "waiting_customer" to R.string.value_waiting_customer,
    "closed" to R.string.value_closed,
    "low" to R.string.value_low,
    "normal" to R.string.value_normal,
    "high" to R.string.value_high,
    "critical" to R.string.value_critical,
    "game" to R.string.value_port_game,
    "query" to R.string.value_port_query,
    "voice" to R.string.value_port_voice,
    "extra" to R.string.value_port_extra,
    "account" to R.string.value_category_account,
    "auth" to R.string.value_category_auth,
    "billing" to R.string.value_category_billing,
    "security" to R.string.value_category_security,
    "service" to R.string.value_category_services,
    "services" to R.string.value_category_services,
    "ocd" to R.string.value_category_ocd,
    "infrastructure" to R.string.value_category_infrastructure,
    "customer" to R.string.value_category_customer,
    "login" to R.string.value_action_login,
    "registered" to R.string.value_action_registered,
    "password_reset" to R.string.value_action_password_reset,
    "profile_updated" to R.string.value_action_profile_updated,
    "2fa_enabled" to R.string.value_action_2fa_enabled,
    "2fa_disabled" to R.string.value_action_2fa_disabled,
    "2fa_recovery_used" to R.string.value_action_2fa_recovery_used,
    "security.passkey_added" to R.string.value_action_passkey_added,
    "security.passkey_removed" to R.string.value_action_passkey_removed,
    "security.passkey_failed" to R.string.value_action_passkey_failed,
    "security.sftp_password" to R.string.value_action_sftp_password,
    "security.sftp_password_failed" to R.string.value_action_sftp_password_failed,
    "api_key_created" to R.string.value_action_api_key_created,
    "api_key_revoked" to R.string.value_action_api_key_revoked,
    "discord_unlinked" to R.string.value_action_discord_unlinked,
    "account.data_export" to R.string.value_action_data_export,
    "account_closed" to R.string.value_action_account_closed,
    "invoice_paid" to R.string.value_action_invoice_paid,
    "invoice_overdue" to R.string.value_action_invoice_overdue,
    "service_renamed" to R.string.value_action_service_renamed,
    "service.order_state_updated" to R.string.value_action_order_state_updated,
    "reactivated" to R.string.value_action_reactivated,
    "app_version_update" to R.string.value_action_app_version_update,
    "ocd_bundle_exported" to R.string.value_action_bundle_exported,
    "created" to R.string.value_action_created,
    "updated" to R.string.value_action_updated,
    "removed" to R.string.value_action_removed,
)

/** A localized label for a status, category or action value from the API. */
val String.displayText: String
    get() = when (val value = lowercase()) {
        "rcon" -> "RCON"
        else -> apiValueLabels[value]?.let { tr(it) } ?: humanized
    }

/** Memory sizes given in MB, shown as "4 GB" or "512 MB". */
val Int.megabytesText: String get() = if (this >= 1024 && this % 1024 == 0) "${this / 1024} GB" else "$this MB"
