package com.vaultscope.client.app

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.vaultscope.client.R
import com.vaultscope.client.features.account.AccountTab
import com.vaultscope.client.features.auth.LoginScreen
import com.vaultscope.client.features.home.HomeTab
import com.vaultscope.client.features.services.ServicesTab
import com.vaultscope.client.features.support.SupportTab
import com.vaultscope.client.ui.LocalMessenger
import com.vaultscope.client.ui.Messenger
import com.vaultscope.client.ui.LocalPendingScreen
import com.vaultscope.client.ui.PendingScreen
import kotlinx.coroutines.launch
import com.vaultscope.client.core.tr
import androidx.annotation.StringRes

@Composable
fun Root(state: AppState) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val messenger = remember { Messenger(snackbar, scope) }

    LaunchedEffect(state) { state.start() }

    CompositionLocalProvider(LocalAppState provides state, LocalMessenger provides messenger) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.fillMaxSize()) {
                when (state.phase) {
                    AppState.Phase.Launching -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    AppState.Phase.SignedOut -> LoginScreen()
                    AppState.Phase.SignedIn -> MainTabs()
                }

                if (state.phase == AppState.Phase.SignedIn && state.isLocked) LockScreen(state)

                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
            }
        }
    }
}

@Composable
private fun LockScreen(state: AppState) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { state.unlock() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        ) {
            VaultMark(Modifier.height(56.dp))
            Text(tr(R.string.vaultscope_is_locked), style = MaterialTheme.typography.titleLarge)
            Button(onClick = { scope.launch { state.unlock() } }) {
                Icon(Icons.Outlined.LockOpen, contentDescription = null)
                Text(tr(R.string.unlock), Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** The V mark, tinted with the theme's primary colour so it reads in light and dark mode. */
@Composable
fun VaultMark(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.vault_mark),
        contentDescription = "VaultScope",
        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
        modifier = modifier,
    )
}

private enum class Tab(@StringRes private val labelRes: Int, val icon: ImageVector) {
    Home(R.string.home, Icons.Outlined.Home),
    Services(R.string.services, Icons.Outlined.Dns),
    Support(R.string.support, Icons.Outlined.SupportAgent),
    Account(R.string.account, Icons.Outlined.AccountCircle);

    val label: String get() = tr(labelRes)
}

/**
 * The four tabs. The navigation suite shows a bottom navigation bar on phones and a navigation rail on
 * tablets, unfolded foldables and wide windows.
 */
@Composable
private fun MainTabs() {
    val app = LocalAppState.current
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    val holder = rememberSaveableStateHolder()

    // Asks once for the notification permission after signing in; the answer is remembered by Android.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && app.shouldAskForNotifications()) {
            app.markAskedForNotifications()
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // A tapped notification switches to its tab; that tab's list-detail scaffold then opens the screen.
    val link = app.pendingLink
    LaunchedEffect(link) {
        link?.let { target -> Tab.entries.firstOrNull { it.name == target.tab }?.let { tab = it } }
    }
    val pending = link?.takeIf { it.tab == tab.name }?.let { target -> PendingScreen(target.screen) { app.pendingLink = null } }

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            Tab.entries.forEach { entry ->
                item(
                    selected = entry == tab,
                    onClick = { tab = entry },
                    icon = { Icon(entry.icon, contentDescription = null) },
                    label = { Text(entry.label) },
                )
            }
        },
    ) {
        CompositionLocalProvider(LocalPendingScreen provides pending) {
            holder.SaveableStateProvider(tab.name) {
                when (tab) {
                    Tab.Home -> HomeTab()
                    Tab.Services -> ServicesTab()
                    Tab.Support -> SupportTab()
                    Tab.Account -> AccountTab()
                }
            }
        }
    }
}
