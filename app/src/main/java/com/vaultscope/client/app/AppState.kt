package com.vaultscope.client.app

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.SessionStore
import com.vaultscope.client.core.catalog
import com.vaultscope.client.core.logout
import com.vaultscope.client.core.profile
import com.vaultscope.client.model.Product
import com.vaultscope.client.model.Profile
import com.vaultscope.client.model.Service
import com.vaultscope.client.notify.AccountWatch
import com.vaultscope.client.ui.Screen
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The signed-in session, the profile, the product catalog and the app lock. */
@Stable
/** A screen to open from outside the app, such as a tapped notification. */
data class DeepLink(val tab: String, val screen: Screen)

class AppState(
    private val context: Context,
    private val store: SessionStore,
    private val scope: CoroutineScope,
) {
    enum class Phase { Launching, SignedOut, SignedIn }

    var phase by mutableStateOf(Phase.Launching)
        private set
    var profile by mutableStateOf<Profile?>(null)
    var isLocked by mutableStateOf(false)
        private set
    var products by mutableStateOf<Map<String, Product>>(emptyMap())
        private set

    var appLockEnabled by mutableStateOf(store.appLockEnabled)
        private set

    var notificationsEnabled by mutableStateOf(store.notificationsEnabled)
        private set

    var pendingLink by mutableStateOf<DeepLink?>(null)

    /** Set by the activity: asks for biometrics or the device credential. */
    var authenticator: (suspend () -> Boolean)? = null

    private var started = false
    private var backgroundedAt: Long? = null
    private val main = Handler(Looper.getMainLooper())

    suspend fun start() {
        if (started) return
        started = true
        Api.onUnauthorized = { main.post { sessionExpired() } }

        val token = store.token
        if (token == null) {
            phase = Phase.SignedOut
            return
        }
        Api.token = token
        isLocked = appLockEnabled
        phase = Phase.SignedIn
        loadAccount()
    }

    fun signedIn(token: String) {
        store.token = token
        Api.token = token
        isLocked = false
        phase = Phase.SignedIn
        loadAccount()
    }

    /** Runs in the app's scope: the screen that signed in leaves composition as soon as [phase] changes. */
    private fun loadAccount() {
        scope.launch { refreshProfile() }
        scope.launch { loadCatalog() }
        if (store.notificationsEnabled) AccountWatch.schedule(context)
    }

    suspend fun signOut() {
        Api.logout()
        clearSession()
    }

    private fun sessionExpired() {
        if (phase == Phase.SignedIn) clearSession()
    }

    private fun clearSession() {
        store.token = null
        Api.token = null
        AccountWatch.cancel(context)
        profile = null
        isLocked = false
        phase = Phase.SignedOut
    }

    suspend fun refreshProfile() {
        runCatching { Api.profile() }.getOrNull()?.let { profile = it }
    }

    private suspend fun loadCatalog() {
        runCatching { Api.catalog() }.getOrNull()?.let { list -> products = list.associateBy { it.id } }
    }

    fun product(service: Service): Product? = products[service.productId]

    // MARK: App lock

    fun setNotifications(enabled: Boolean) {
        notificationsEnabled = enabled
        store.notificationsEnabled = enabled
        if (enabled && phase == Phase.SignedIn) AccountWatch.schedule(context) else AccountWatch.cancel(context)
    }

    /** Asks for the notification permission once, after the first sign-in. */
    fun shouldAskForNotifications(): Boolean = notificationsEnabled && !store.askedForNotifications && !AccountWatch.canPost(context)

    fun markAskedForNotifications() {
        store.askedForNotifications = true
    }

    fun openLink(tab: String?, kind: String?, id: String?) {
        if (tab == null || id == null) return
        val screen = when (kind) {
            "ticket" -> Screen.TicketDetail(id)
            "service" -> Screen.ServiceDetail(id)
            "invoice" -> Screen.InvoiceDetail(id)
            else -> return
        }
        pendingLink = DeepLink(tab, screen)
    }

    fun setAppLock(enabled: Boolean) {
        appLockEnabled = enabled
        store.appLockEnabled = enabled
    }

    fun onBackground() {
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    /** Locks when the app comes back after more than [LOCK_GRACE_MS] in the background. */
    fun onForeground() {
        val since = backgroundedAt ?: return
        backgroundedAt = null
        if (appLockEnabled && phase == Phase.SignedIn && SystemClock.elapsedRealtime() - since >= LOCK_GRACE_MS) {
            isLocked = true
        }
    }

    suspend fun unlock() {
        if (!isLocked) return
        val authenticate = authenticator ?: return
        if (authenticate()) isLocked = false
    }

    companion object {
        /** Short trips out of the app (the photo picker, a browser, the share sheet) don't lock it. */
        const val LOCK_GRACE_MS = 30_000L
    }
}

val LocalAppState = compositionLocalOf<AppState> { error("No AppState provided") }
