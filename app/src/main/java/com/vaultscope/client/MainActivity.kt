package com.vaultscope.client

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewModelScope
import com.vaultscope.client.app.AppState
import com.vaultscope.client.app.Root
import com.vaultscope.client.notify.AccountWatch
import com.vaultscope.client.ui.VaultScopeTheme
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import com.vaultscope.client.core.tr

/** Keeps the session state across activity recreation. */
class AppViewModel(application: Application) : AndroidViewModel(application) {
    val state = AppState(application, (application as VaultScopeApplication).sessionStore, viewModelScope)

    private val observer = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) = state.onBackground()
        override fun onStart(owner: LifecycleOwner) = state.onForeground()
    }

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(observer)
    }

    override fun onCleared() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(observer)
    }
}

// FragmentActivity (a ComponentActivity) is required by BiometricPrompt.
class MainActivity : FragmentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val state = model.state
        state.authenticator = { authenticate() }
        if (savedInstanceState == null) openLink(intent)

        setContent {
            // With the app lock on, Android shows a blank card in Recents instead of a screenshot.
            LaunchedEffect(state) {
                snapshotFlow { state.appLockEnabled }.collect { enabled ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(!enabled)
                }
            }
            VaultScopeTheme { Root(state) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openLink(intent)
    }

    private fun openLink(intent: Intent?) {
        intent ?: return
        model.state.openLink(
            intent.getStringExtra(AccountWatch.EXTRA_TAB),
            intent.getStringExtra(AccountWatch.EXTRA_KIND),
            intent.getStringExtra(AccountWatch.EXTRA_ID),
        )
    }

    override fun onDestroy() {
        if (model.state.authenticator != null && isFinishing) model.state.authenticator = null
        super.onDestroy()
    }

    /**
     * Asks for biometrics, with the device PIN, pattern or password as fallback.
     * Returns true when the device has no screen lock at all, so nobody is locked out.
     */
    private suspend fun authenticate(): Boolean {
        val allowed = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) return true
        return suspendCancellableCoroutine { continuation ->
            val prompt = BiometricPrompt(
                this,
                ContextCompat.getMainExecutor(this),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (continuation.isActive) continuation.resume(true)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (continuation.isActive) continuation.resume(false)
                    }
                },
            )
            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(tr(R.string.unlock_vaultscope))
                    .setAllowedAuthenticators(allowed)
                    .build(),
            )
            continuation.invokeOnCancellation { prompt.cancelAuthentication() }
        }
    }
}
