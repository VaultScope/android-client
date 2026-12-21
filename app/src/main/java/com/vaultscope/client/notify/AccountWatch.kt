package com.vaultscope.client.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vaultscope.client.MainActivity
import com.vaultscope.client.R
import com.vaultscope.client.VaultScopeApplication
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.ApiException
import com.vaultscope.client.core.invoices
import com.vaultscope.client.core.rethrowIfCancelled
import com.vaultscope.client.core.services
import com.vaultscope.client.core.shortDate
import com.vaultscope.client.core.tickets
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import com.vaultscope.client.core.tr
import androidx.annotation.StringRes

/**
 * Notifications for account changes. VAMOS has no push channel for customers, so the app checks in the
 * background (about every 15 minutes, when a network is available) and compares with what it saw last time:
 *
 * - support replied to a ticket, or closed it,
 * - a service became ready, was suspended or was terminated,
 * - a new invoice is due, or an invoice became overdue.
 *
 * Nothing is posted for the state found on the first check, only for changes after it.
 */
object AccountWatch {
    private const val WORK = "account-watch"
    private const val PREFS = "account_watch"

    const val EXTRA_TAB = "link_tab"
    const val EXTRA_KIND = "link_kind"
    const val EXTRA_ID = "link_id"

    private enum class Channel(val id: String, @StringRes val title: Int, @StringRes val description: Int) {
        Support("support", R.string.channel_support, R.string.channel_support_description),
        Services("services", R.string.channel_services, R.string.channel_services_description),
        Billing("billing", R.string.channel_billing, R.string.channel_billing_description),
    }

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<Worker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Stops checking and forgets what was seen, so another account starts fresh. */
    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { clear() }
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val app = applicationContext as VaultScopeApplication
            val store = app.sessionStore
            if (!store.notificationsEnabled) return Result.success()
            val token = store.token ?: return Result.success()
            if (Api.token == null) Api.token = token
            return try {
                check(applicationContext)
                Result.success()
            } catch (e: Exception) {
                e.rethrowIfCancelled()
                // A signed-out session waits for the next sign-in; anything else is retried on the next run.
                if (e is ApiException.Unauthorized) Result.success() else Result.retry()
            }
        }
    }

    private data class Note(val channel: Channel, val key: String, val title: String, val text: String, val tab: String, val kind: String, val id: String)

    private suspend fun check(context: Context) {
        val services = Api.services()
        val tickets = Api.tickets()
        val invoices = try {
            Api.invoices()
        } catch (e: ApiException.Forbidden) {
            emptyList()
        }

        val now = JSONObject().apply {
            services.forEach { put("s:${it.id}", it.status) }
            tickets.forEach { put("t:${it.id}", "${it.status}|${it.updatedAt?.toEpochMilli() ?: 0}") }
            invoices.forEach { put("i:${it.id}", it.status) }
        }

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val before = prefs.getString("snapshot", null)?.let(::JSONObject)
        prefs.edit { putString("snapshot", now.toString()) }
        if (before == null) return

        val notes = mutableListOf<Note>()
        services.forEach { service ->
            val old = before.optString("s:${service.id}", "")
            if (old == service.status) return@forEach
            val name = service.displayName
            when {
                service.status == "suspended" ->
                    notes += Note(Channel.Services, "s:${service.id}", tr(R.string.x_was_suspended, name), tr(R.string.open_the_service_to_see_why), "Services", "service", service.id)
                service.status == "terminated" && old.isNotEmpty() ->
                    notes += Note(Channel.Services, "s:${service.id}", tr(R.string.x_has_ended, name), tr(R.string.the_service_was_terminated), "Services", "service", service.id)
                service.isRunning && (old.isEmpty() || old in setOf("pending", "provisioning", "installing", "suspended")) ->
                    notes += Note(Channel.Services, "s:${service.id}", tr(R.string.x_is_ready, name), if (old == "suspended") tr(R.string.the_service_is_active_again) else tr(R.string.your_new_service_is_up_and), "Services", "service", service.id)
            }
        }
        tickets.forEach { ticket ->
            val old = before.optString("t:${ticket.id}", "")
            val current = "${ticket.status}|${ticket.updatedAt?.toEpochMilli() ?: 0}"
            if (old.isEmpty() || old == current) return@forEach
            val oldStatus = old.substringBefore('|')
            when {
                ticket.awaitsCustomer ->
                    notes += Note(Channel.Support, "t:${ticket.id}", tr(R.string.support_replied), ticket.subject, "Support", "ticket", ticket.id)
                ticket.isClosed && oldStatus != "closed" ->
                    notes += Note(Channel.Support, "t:${ticket.id}", tr(R.string.ticket_closed), ticket.subject, "Support", "ticket", ticket.id)
            }
        }
        invoices.forEach { invoice ->
            val old = before.optString("i:${invoice.id}", "")
            if (old == invoice.status) return@forEach
            val due = invoice.dueDate?.let { " · " + tr(R.string.notify_invoice_due, it.shortDate) } ?: ""
            when {
                invoice.isOverdue ->
                    notes += Note(Channel.Billing, "i:${invoice.id}", tr(R.string.invoice_overdue), "${invoice.number} · ${invoice.total.formatted}", "Account", "invoice", invoice.id)
                old.isEmpty() && invoice.isOpen ->
                    notes += Note(Channel.Billing, "i:${invoice.id}", tr(R.string.new_invoice), "${invoice.number} · ${invoice.total.formatted}$due", "Account", "invoice", invoice.id)
            }
        }
        if (notes.isNotEmpty()) post(context, notes)
    }

    private fun post(context: Context, notes: List<Note>) {
        if (!canPost(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        Channel.entries.forEach { channel ->
            manager.createNotificationChannel(
                NotificationChannel(channel.id, context.getString(channel.title), NotificationManager.IMPORTANCE_DEFAULT).apply { description = context.getString(channel.description) },
            )
        }
        val compat = NotificationManagerCompat.from(context)
        notes.forEach { note ->
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_TAB, note.tab)
                putExtra(EXTRA_KIND, note.kind)
                putExtra(EXTRA_ID, note.id)
            }
            val pending = PendingIntent.getActivity(
                context, note.key.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, note.channel.id)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF5201F5.toInt())
                .setContentTitle(note.title)
                .setContentText(note.text)
                .setContentIntent(pending)
                .setAutoCancel(true)
                // Ticket subjects and invoice amounts stay hidden on a locked screen.
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .build()
            try {
                compat.notify(note.key.hashCode(), notification)
            } catch (e: SecurityException) {
                return
            }
        }
    }
}
