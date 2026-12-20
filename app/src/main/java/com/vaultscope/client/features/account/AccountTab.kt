package com.vaultscope.client.features.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vaultscope.client.app.LocalAppState
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.updateProfile
import com.vaultscope.client.core.verifyVat
import com.vaultscope.client.model.Profile
import com.vaultscope.client.ui.ActionRow
import com.vaultscope.client.ui.ConfirmDialog
import com.vaultscope.client.ui.EmptyState
import com.vaultscope.client.ui.FormNote
import com.vaultscope.client.ui.FormScaffold
import com.vaultscope.client.ui.ListDetailTab
import com.vaultscope.client.ui.LoadingState
import com.vaultscope.client.ui.LocalPaneNav
import com.vaultscope.client.ui.PaneScaffold
import com.vaultscope.client.ui.RefreshableList
import com.vaultscope.client.ui.Screen
import com.vaultscope.client.ui.SelectableRow
import com.vaultscope.client.ui.StatusLabel
import com.vaultscope.client.ui.Tone
import com.vaultscope.client.ui.color
import com.vaultscope.client.ui.rememberActions
import com.vaultscope.client.ui.section
import kotlinx.coroutines.launch

@Composable
fun AccountTab() {
    ListDetailTab(
        defaultSelection = Screen.Profile,
        placeholder = { EmptyState(Icons.Outlined.AccountCircle, "Select a setting") },
    ) { AccountList() }
}

@Composable
private fun AccountList() {
    val app = LocalAppState.current
    val nav = LocalPaneNav.current
    val scope = rememberCoroutineScope()
    var confirmSignOut by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { app.refreshProfile() }

    @Composable
    fun Entry(title: String, icon: ImageVector, screen: Screen) {
        SelectableRow(
            title,
            selected = nav.selected == screen,
            onClick = { nav.open(screen) },
            leading = { Icon(icon, contentDescription = null) },
        )
    }

    PaneScaffold("Account", isDetail = false) { padding ->
        RefreshableList(padding, onRefresh = app::refreshProfile) {
            app.profile?.let { profile ->
                item(key = "profile") {
                    SelectableRow(
                        profile.displayName,
                        selected = nav.selected == Screen.Profile,
                        onClick = { nav.open(Screen.Profile) },
                        leading = { Icon(Icons.Outlined.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        supporting = { Text(profile.email) },
                    )
                }
            }
            section(null, key = "money") {
                item { Entry("Billing and invoices", Icons.Outlined.CreditCard, Screen.Billing) }
                item { Entry("Activity", Icons.Outlined.History, Screen.Activity) }
            }
            section(null, key = "access") {
                item { Entry("Security", Icons.Outlined.Security, Screen.Security) }
                item { Entry("API keys", Icons.Outlined.Key, Screen.ApiKeys) }
                item { Entry("Discord", Icons.Outlined.Forum, Screen.Discord) }
            }
            section(null, key = "app") {
                item { Entry("Data and privacy", Icons.Outlined.PanTool, Screen.Privacy) }
                item { Entry("App settings", Icons.Outlined.Settings, Screen.AppSettings) }
            }
            section(null, key = "signout") {
                item { ActionRow("Sign out", Icons.AutoMirrored.Outlined.Logout, destructive = true) { confirmSignOut = true } }
            }
        }
    }

    if (confirmSignOut) {
        ConfirmDialog(
            title = "Sign out?",
            text = null,
            confirmLabel = "Sign out",
            onConfirm = { scope.launch { app.signOut() } },
            onDismiss = { confirmSignOut = false },
        )
    }
}

// MARK: - Profile

private data class ProfileDraft(
    val username: String = "",
    val name: String = "",
    val phone: String = "",
    val company: String = "",
    val address: String = "",
    val postalCode: String = "",
    val city: String = "",
    val country: String = "",
    val vatId: String = "",
) {
    constructor(p: Profile) : this(p.username, p.name, p.phone, p.company, p.address, p.postalCode, p.city, p.country, p.vatId)

    /** Only the fields that differ from [original]. */
    fun changes(original: ProfileDraft): Map<String, String> = buildMap {
        fun add(key: String, new: String, old: String) {
            if (new.trim() != old.trim()) put(key, new.trim())
        }
        add("username", username, original.username)
        add("name", name, original.name)
        add("phone", phone, original.phone)
        add("company", company, original.company)
        add("address", address, original.address)
        add("postal_code", postalCode, original.postalCode)
        add("city", city, original.city)
        add("country", country, original.country)
        add("vat_id", vatId, original.vatId)
    }
}

@Composable
fun ProfileScreen() {
    val app = LocalAppState.current
    val profile = app.profile
    if (profile == null) {
        LaunchedEffect(Unit) { app.refreshProfile() }
        PaneScaffold("Profile") { padding -> LoadingState(Modifier.padding(padding)) }
        return
    }

    val actions = rememberActions()
    var original by remember(profile.id) { mutableStateOf(ProfileDraft(profile)) }
    var draft by remember(profile.id) { mutableStateOf(original) }
    var vatMessage by rememberSaveable { mutableStateOf<String?>(null) }
    val changes = draft.changes(original)

    FormScaffold(
        title = "Profile",
        confirmLabel = "Save",
        canConfirm = changes.isNotEmpty(),
        busy = actions.busy == "save",
        onConfirm = {
            actions.run("save", success = "Profile saved") {
                val updated = Api.updateProfile(changes)
                app.profile = updated
                original = ProfileDraft(updated)
                draft = original
            }
        },
    ) {
        Text("Contact", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Field("Name", draft.name) { draft = draft.copy(name = it) }
        Field("Username", draft.username, capitalization = KeyboardCapitalization.None) { draft = draft.copy(username = it) }
        OutlinedTextField(
            value = profile.email,
            onValueChange = {},
            readOnly = true,
            label = { Text("Email") },
            supportingText = if (profile.emailVerified) null else ({ Text("Not verified yet", color = Tone.Warning.color) }),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Field("Phone", draft.phone, keyboardType = KeyboardType.Phone) { draft = draft.copy(phone = it) }

        Text("Billing address", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Field("Company (optional)", draft.company) { draft = draft.copy(company = it) }
        Field("Street and number", draft.address) { draft = draft.copy(address = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field("Postal code", draft.postalCode, Modifier.weight(1f)) { draft = draft.copy(postalCode = it) }
            Field("City", draft.city, Modifier.weight(2f)) { draft = draft.copy(city = it) }
        }
        Field("Country", draft.country) { draft = draft.copy(country = it) }

        Text("VAT", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Field("VAT ID", draft.vatId, capitalization = KeyboardCapitalization.Characters) { draft = draft.copy(vatId = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(
                enabled = draft.vatId.trim().length >= 4 && actions.busy != "vat",
                onClick = {
                    actions.run("vat") {
                        val result = Api.verifyVat(draft.vatId.trim())
                        vatMessage = if (result.valid) "Valid" + (result.companyName?.let { " · $it" } ?: "") else result.message
                        app.refreshProfile()
                    }
                },
            ) {
                Icon(Icons.Outlined.Verified, contentDescription = null)
                Text("Verify VAT ID", Modifier.padding(start = 8.dp))
            }
            if (profile.vatVerified && draft.vatId == original.vatId) StatusLabel("Verified", Tone.Good)
        }
        vatMessage?.let { FormNote(it) }
        FormNote("Valid EU VAT IDs are used on your invoices.")
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Words,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization, autoCorrectEnabled = false),
        modifier = modifier,
    )
}

