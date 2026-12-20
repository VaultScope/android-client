package com.vaultscope.client.ui

import androidx.compose.runtime.Composable
import com.vaultscope.client.features.account.ActivityScreen
import com.vaultscope.client.features.account.ApiKeysScreen
import com.vaultscope.client.features.account.AppSettingsScreen
import com.vaultscope.client.features.account.BillingEmailsScreen
import com.vaultscope.client.features.account.BillingScreen
import com.vaultscope.client.features.account.ChangePasswordScreen
import com.vaultscope.client.features.account.CreateApiKeyScreen
import com.vaultscope.client.features.account.DeleteAccountScreen
import com.vaultscope.client.features.account.DiscordScreen
import com.vaultscope.client.features.account.InvoiceDetailScreen
import com.vaultscope.client.features.account.InvoicePdfScreen
import com.vaultscope.client.features.account.InvoicesScreen
import com.vaultscope.client.features.account.MfaSetupScreen
import com.vaultscope.client.features.account.PrivacyScreen
import com.vaultscope.client.features.account.ProfileScreen
import com.vaultscope.client.features.account.SecurityScreen
import com.vaultscope.client.features.account.SftpPasswordScreen
import com.vaultscope.client.features.ocd.AddDatabaseScreen
import com.vaultscope.client.features.ocd.AddDomainScreen
import com.vaultscope.client.features.ocd.AddNodeScreen
import com.vaultscope.client.features.ocd.CreateGroupScreen
import com.vaultscope.client.features.ocd.OcdComposeScreen
import com.vaultscope.client.features.ocd.OcdDatabasesScreen
import com.vaultscope.client.features.ocd.OcdDomainsScreen
import com.vaultscope.client.features.ocd.OcdEnvironmentScreen
import com.vaultscope.client.features.ocd.OcdExportScreen
import com.vaultscope.client.features.ocd.OcdGroupDetailScreen
import com.vaultscope.client.features.ocd.OcdGroupPickerScreen
import com.vaultscope.client.features.ocd.OcdGroupsScreen
import com.vaultscope.client.features.ocd.OcdLogsScreen
import com.vaultscope.client.features.ocd.OcdNodesScreen
import com.vaultscope.client.features.ocd.OcdUpdatesScreen
import com.vaultscope.client.features.services.ServerCredentialsScreen
import com.vaultscope.client.features.services.ServiceDetailScreen
import com.vaultscope.client.features.support.NewTicketScreen
import com.vaultscope.client.features.support.TicketDetailScreen

/** Maps a [Screen] to its composable. Any tab can show any screen. */
@Composable
fun ScreenContent(screen: Screen) {
    when (screen) {
        is Screen.ServiceDetail -> ServiceDetailScreen(screen.id)
        is Screen.ServerCredentials -> ServerCredentialsScreen(screen.serviceId)
        Screen.OcdGroups -> OcdGroupsScreen()
        is Screen.OcdGroupDetail -> OcdGroupDetailScreen(screen.id)
        Screen.CreateGroup -> CreateGroupScreen()
        Screen.OcdNodes -> OcdNodesScreen()
        Screen.AddNode -> AddNodeScreen()
        is Screen.OcdDomains -> OcdDomainsScreen(screen.serviceId, screen.isGame)
        is Screen.AddDomain -> AddDomainScreen(screen.serviceId, screen.subdomainBase)
        is Screen.OcdEnvironment -> OcdEnvironmentScreen(screen.serviceId)
        is Screen.OcdCompose -> OcdComposeScreen(screen.serviceId)
        is Screen.OcdDatabases -> OcdDatabasesScreen(screen.serviceId)
        is Screen.AddDatabase -> AddDatabaseScreen(screen.serviceId)
        is Screen.OcdLogs -> OcdLogsScreen(screen.serviceId)
        is Screen.OcdUpdates -> OcdUpdatesScreen(screen.serviceId)
        is Screen.OcdGroupPicker -> OcdGroupPickerScreen(screen.serviceId)
        is Screen.OcdExport -> OcdExportScreen(screen.serviceId)
        is Screen.TicketDetail -> TicketDetailScreen(screen.id)
        Screen.NewTicket -> NewTicketScreen()
        Screen.Profile -> ProfileScreen()
        Screen.Billing -> BillingScreen()
        Screen.Invoices -> InvoicesScreen()
        is Screen.InvoiceDetail -> InvoiceDetailScreen(screen.id)
        is Screen.InvoicePdf -> InvoicePdfScreen(screen.id, screen.number)
        Screen.BillingEmails -> BillingEmailsScreen()
        Screen.Activity -> ActivityScreen()
        Screen.Security -> SecurityScreen()
        Screen.ChangePassword -> ChangePasswordScreen()
        Screen.MfaSetup -> MfaSetupScreen()
        Screen.SftpPassword -> SftpPasswordScreen()
        Screen.ApiKeys -> ApiKeysScreen()
        Screen.CreateApiKey -> CreateApiKeyScreen()
        Screen.Discord -> DiscordScreen()
        Screen.Privacy -> PrivacyScreen()
        Screen.DeleteAccount -> DeleteAccountScreen()
        Screen.AppSettings -> AppSettingsScreen()
    }
}
