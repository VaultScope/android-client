package com.vaultscope.client.core

import com.vaultscope.client.core.Api.STORE
import com.vaultscope.client.model.ActivityEntry
import com.vaultscope.client.model.ActivityPage
import com.vaultscope.client.model.ApiKey
import com.vaultscope.client.model.BillingEmail
import com.vaultscope.client.model.BillingSummary
import com.vaultscope.client.model.DiscordStatus
import com.vaultscope.client.model.InstanceVersion
import com.vaultscope.client.model.Invoice
import com.vaultscope.client.model.MfaSetup
import com.vaultscope.client.model.OcdDatabases
import com.vaultscope.client.model.OcdDomainsOverview
import com.vaultscope.client.model.OcdGroup
import com.vaultscope.client.model.OcdLogs
import com.vaultscope.client.model.OcdNode
import com.vaultscope.client.model.OcdRuntime
import com.vaultscope.client.model.Passkey
import com.vaultscope.client.model.PowerAction
import com.vaultscope.client.model.Product
import com.vaultscope.client.model.Profile
import com.vaultscope.client.model.Service
import com.vaultscope.client.model.ServiceCredentials
import com.vaultscope.client.model.ServicePort
import com.vaultscope.client.model.SftpPasswordReset
import com.vaultscope.client.model.Ticket
import com.vaultscope.client.model.TicketDetail
import com.vaultscope.client.model.TicketMessage
import com.vaultscope.client.model.UploadedAttachment
import com.vaultscope.client.model.VatCheck
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

sealed interface LoginOutcome {
    data class SignedIn(val token: String) : LoginOutcome
    data object NeedsCode : LoginOutcome
}

private fun <T> JsonElement.required(what: String, map: (JsonElement) -> T?): T =
    map(this) ?: throw ApiException.Decoding("Missing $what")

// MARK: Authentication

suspend fun Api.login(identifier: String, password: String, code: String?): LoginOutcome {
    val fields = mutableMapOf<String, Any?>("password" to password, "audience" to "storefront")
    if ("@" in identifier) {
        fields["email"] = identifier
    } else {
        fields["email"] = ""
        fields["username"] = identifier
    }
    if (!code.isNullOrEmpty()) fields["totp_code"] = code
    val json = json("POST", "/api/auth/login", body = fields.toJsonElement(), authenticated = false)
    if (json["mfa_required"].bool == true) return LoginOutcome.NeedsCode
    val token = json["token"].str ?: throw ApiException.Decoding("Missing token in sign-in response")
    return LoginOutcome.SignedIn(token)
}

suspend fun Api.logout() {
    try {
        perform("POST", "/api/auth/logout")
    } catch (e: Exception) {
        // Signing out locally still works when the server can't be reached.
        e.rethrowIfCancelled()
    }
}

suspend fun Api.forgotPassword(email: String) =
    perform("POST", "/api/auth/forgot-password", body = jsonOf("email" to email), authenticated = false)

suspend fun Api.sseTicket(): String =
    json("POST", "/api/auth/sse-ticket")["ticket"].str ?: throw ApiException.Decoding("Missing ticket")

// MARK: Profile & account

suspend fun Api.profile(): Profile = json("GET", "$STORE/profile").required("profile", Profile::from)

suspend fun Api.updateProfile(fields: Map<String, String>): Profile =
    json("PUT", "$STORE/profile", body = fields.toJsonElement()).required("profile", Profile::from)

suspend fun Api.changePassword(current: String, new: String) =
    perform("POST", "$STORE/profile/password", body = jsonOf("current_password" to current, "new_password" to new))

suspend fun Api.verifyVat(vatId: String): VatCheck =
    VatCheck.from(json("POST", "$STORE/profile/verify-vat", body = jsonOf("vat_id" to vatId)))

suspend fun Api.billingEmails(): List<BillingEmail> =
    json("GET", "$STORE/profile/billing-emails").list.mapNotNull(BillingEmail::from)

suspend fun Api.addBillingEmail(email: String) =
    perform("POST", "$STORE/profile/billing-emails", body = jsonOf("email" to email))

suspend fun Api.deleteBillingEmail(id: String) = perform("DELETE", "$STORE/profile/billing-emails/$id")

suspend fun Api.resendBillingEmail(id: String) = perform("POST", "$STORE/profile/billing-emails/$id/resend")

suspend fun Api.mfaSetup(): MfaSetup = MfaSetup.from(json("POST", "$STORE/profile/mfa/setup"))

suspend fun Api.mfaEnable(code: String): List<String> =
    json("POST", "$STORE/profile/mfa/enable", body = jsonOf("code" to code))["recovery_codes"].list.mapNotNull { it.str }

suspend fun Api.mfaDisable(code: String?, password: String?) =
    perform("POST", "$STORE/profile/mfa/disable", body = jsonOf("code" to code, "password" to password))

suspend fun Api.requestDataExport() = perform("POST", "$STORE/profile/data-export")

suspend fun Api.deleteAccount(password: String) =
    perform("DELETE", "$STORE/profile", body = jsonOf("password" to password))

suspend fun Api.resetSftpPassword(currentPassword: String): SftpPasswordReset =
    SftpPasswordReset.from(json("POST", "$STORE/profile/sftp-password", body = jsonOf("current_password" to currentPassword)))

suspend fun Api.passkeys(): List<Passkey> = json("GET", "$STORE/profile/passkeys").list.mapNotNull(Passkey::from)

suspend fun Api.deletePasskey(id: String) = perform("DELETE", "$STORE/profile/passkeys/$id")

suspend fun Api.discordStatus(): DiscordStatus = DiscordStatus.from(json("GET", "$STORE/discord"))

suspend fun Api.unlinkDiscord() = perform("DELETE", "$STORE/discord")

suspend fun Api.apiKeys(): List<ApiKey> = json("GET", "$STORE/api-keys").list.mapNotNull(ApiKey::from)

suspend fun Api.createApiKey(name: String, expiresInDays: Int?, scopes: List<String>, channels: List<String>): ApiKey {
    val body = mutableMapOf<String, Any?>("name" to name, "scopes" to scopes, "channels" to channels)
    if (expiresInDays != null) body["expires_in_days"] = expiresInDays
    return json("POST", "$STORE/api-keys", body = body.toJsonElement()).required("API key", ApiKey::from)
}

suspend fun Api.revokeApiKey(id: String) = perform("DELETE", "$STORE/api-keys/$id")

suspend fun Api.activity(page: Int, search: String?, perPage: Int = 25): ActivityPage {
    val query = mutableMapOf("page" to "$page", "per_page" to "$perPage", "paginate" to "true")
    search?.trim()?.takeIf { it.isNotEmpty() }?.let { query["search"] = it }
    return ActivityPage.from(json("GET", "$STORE/activity", query = query))
}

suspend fun Api.recentActivity(limit: Int): List<ActivityEntry> =
    json("GET", "$STORE/activity", query = mapOf("limit" to "$limit")).list.map(ActivityEntry::from)

// MARK: Billing

suspend fun Api.billing(): BillingSummary = BillingSummary.from(json("GET", "$STORE/billing"))

suspend fun Api.invoices(): List<Invoice> = json("GET", "$STORE/invoices").list.mapNotNull(Invoice::from)

suspend fun Api.invoicePdf(id: String): ByteArray = send("GET", "$STORE/invoices/$id/pdf")

// MARK: Services

suspend fun Api.catalog(): List<Product> =
    json("GET", "$STORE/catalog", authenticated = false).list.mapNotNull(Product::from)

suspend fun Api.services(): List<Service> = json("GET", "$STORE/services").list.mapNotNull(Service::from)

suspend fun Api.service(id: String): Service = json("GET", "$STORE/services/$id").required("service", Service::from)

suspend fun Api.ports(serviceId: String): List<ServicePort> =
    json("GET", "$STORE/services/$serviceId/ports").list.map(ServicePort::from)

suspend fun Api.credentials(serviceId: String): ServiceCredentials =
    ServiceCredentials.from(json("GET", "$STORE/services/$serviceId/credentials"))

suspend fun Api.power(serviceId: String, action: PowerAction) =
    perform("POST", "$STORE/services/$serviceId/${action.apiName}")

suspend fun Api.reinstall(serviceId: String, os: String) =
    perform("POST", "$STORE/services/$serviceId/reinstall", body = jsonOf("os" to os))

suspend fun Api.rename(serviceId: String, name: String) =
    perform("PATCH", "$STORE/services/$serviceId", body = jsonOf("name" to name))

suspend fun Api.cancel(serviceId: String, immediately: Boolean) =
    perform("POST", "$STORE/services/$serviceId/cancel", body = jsonOf("mode" to if (immediately) "immediate" else "period_end", "reason" to null))

suspend fun Api.uncancel(serviceId: String) = perform("POST", "$STORE/services/$serviceId/uncancel")

suspend fun Api.deleteService(serviceId: String) = perform("DELETE", "$STORE/services/$serviceId")

/** Out-of-band (IPMI/KVM) session details for a dedicated server. */
suspend fun Api.ipmiSession(serviceId: String): JsonElement =
    json("POST", "$STORE/services/$serviceId/ipmi", body = JsonObject(emptyMap()))

// MARK: OCD

private fun instance(id: String) = "$STORE/ocd/instances/$id"

suspend fun Api.ocdRuntime(serviceId: String): OcdRuntime = OcdRuntime.from(json("GET", "${instance(serviceId)}/pelican"))

suspend fun Api.ocdLogs(serviceId: String): OcdLogs = OcdLogs.from(json("GET", "${instance(serviceId)}/logs"))

suspend fun Api.ocdVersion(serviceId: String): InstanceVersion = InstanceVersion.from(json("GET", "${instance(serviceId)}/version"))

suspend fun Api.ocdUpdate(serviceId: String) = perform("POST", "${instance(serviceId)}/update", body = jsonOf("accept_risks" to true))

suspend fun Api.ocdReinstall(serviceId: String) = perform("POST", "${instance(serviceId)}/reinstall")

suspend fun Api.ocdUpdateEnvironment(serviceId: String, env: Map<String, String>, templateSlug: String?, composeYaml: String?) {
    val body = mutableMapOf<String, Any?>("env" to env, "ocd_template_slug" to templateSlug)
    if (!composeYaml.isNullOrBlank()) body["custom_compose_yaml"] = composeYaml
    perform("PUT", "${instance(serviceId)}/env", body = body.toJsonElement())
}

suspend fun Api.ocdAssignGroup(serviceId: String, groupId: String?) =
    perform("POST", "${instance(serviceId)}/assign-group", body = jsonOf("group_id" to groupId))

suspend fun Api.ocdDatabases(serviceId: String): OcdDatabases = OcdDatabases.from(json("GET", "${instance(serviceId)}/databases"))

suspend fun Api.ocdCreateDatabase(serviceId: String, name: String, remote: String, hostId: Int?) {
    val body = mutableMapOf<String, Any?>("database" to name, "remote" to remote)
    if (hostId != null) body["host"] = hostId
    perform("POST", "${instance(serviceId)}/databases", body = body.toJsonElement())
}

suspend fun Api.ocdResetDatabasePassword(serviceId: String, databaseId: String) =
    perform("POST", "${instance(serviceId)}/databases/$databaseId/reset-password")

suspend fun Api.ocdDeleteDatabase(serviceId: String, databaseId: String) =
    perform("DELETE", "${instance(serviceId)}/databases/$databaseId")

suspend fun Api.ocdDomains(serviceId: String?): OcdDomainsOverview =
    OcdDomainsOverview.from(json("GET", "$STORE/ocd/domains", query = serviceId?.let { mapOf("service_id" to it) } ?: emptyMap()))

suspend fun Api.ocdCreateDomain(serviceId: String, domain: String, custom: Boolean, targetPort: Int?) {
    val body = mutableMapOf<String, Any?>(
        "service_id" to serviceId,
        "domain_type" to if (custom) "custom_domain" else "vaultscope_subdomain",
        "domain" to domain,
    )
    if (targetPort != null) body["target_port"] = targetPort
    perform("POST", "$STORE/ocd/domains", body = body.toJsonElement())
}

suspend fun Api.ocdVerifyDomain(id: String) =
    perform("POST", "$STORE/ocd/domains/$id/verify", body = jsonOf("set_as_primary_hostname" to false))

suspend fun Api.ocdSetPrimaryDomain(id: String) = perform("POST", "$STORE/ocd/domains/$id/primary", body = JsonObject(emptyMap()))

suspend fun Api.ocdDeleteDomain(id: String) = perform("DELETE", "$STORE/ocd/domains/$id")

suspend fun Api.ocdGroups(): List<OcdGroup> = json("GET", "$STORE/ocd/groups").list.mapNotNull(OcdGroup::from)

suspend fun Api.ocdCreateGroup(name: String, description: String, nodeId: String?) =
    perform("POST", "$STORE/ocd/groups", body = jsonOf("name" to name, "description" to description, "target_node_id" to nodeId))

suspend fun Api.ocdUpdateGroup(id: String, name: String, description: String) =
    perform("PUT", "$STORE/ocd/groups/$id", body = jsonOf("name" to name, "description" to description))

suspend fun Api.ocdDeleteGroup(id: String) = perform("DELETE", "$STORE/ocd/groups/$id")

suspend fun Api.ocdGroupAction(id: String, action: PowerAction) =
    perform("POST", "$STORE/ocd/groups/$id/action", body = jsonOf("action" to action.apiName))

suspend fun Api.ocdNodes(): List<OcdNode> = json("GET", "$STORE/ocd/nodes")["connected_nodes"].list.mapNotNull(OcdNode::from)

suspend fun Api.ocdCreateNode(name: String, host: String, port: Int, user: String, privateKey: String) =
    perform(
        "POST", "$STORE/ocd/nodes",
        body = jsonOf(
            "name" to name, "node_type" to "external_vps", "host_ip" to host,
            "ssh_port" to port, "ssh_user" to user, "ssh_private_key" to privateKey,
        ),
    )

suspend fun Api.ocdVerifyNode(id: String) = perform("POST", "$STORE/ocd/nodes/$id/verify")

suspend fun Api.ocdDeleteNode(id: String) = perform("DELETE", "$STORE/ocd/nodes/$id")

/** The compose definition currently used for one app. */
suspend fun Api.ocdExport(serviceId: String): JsonElement =
    json("GET", "$STORE/ocd/export", query = mapOf("scope" to "app", "service_id" to serviceId))

/** Generates a portable bundle (compose file, environment, restore script) for one app. */
suspend fun Api.ocdPortableBundle(serviceId: String): JsonElement? =
    json(
        "POST", "$STORE/ocd/migrate",
        body = jsonOf(
            "scope" to "app", "service_ids" to listOf(serviceId),
            "destination_type" to "export_bundle", "include_volumes" to true,
        ),
    )["portable_bundle"]

// MARK: Support

suspend fun Api.tickets(): List<Ticket> = json("GET", "$STORE/tickets").list.mapNotNull(Ticket::from)

suspend fun Api.ticket(id: String): TicketDetail = json("GET", "$STORE/tickets/$id").required("ticket", TicketDetail::from)

suspend fun Api.createTicket(subject: String, content: String, category: String, priority: String, serviceId: String?): Ticket =
    json(
        "POST", "$STORE/tickets",
        body = jsonOf(
            "subject" to subject, "content" to content, "category" to category,
            "priority" to priority, "related_service_id" to serviceId,
        ),
    ).required("ticket", Ticket::from)

suspend fun Api.reply(ticketId: String, content: String, attachments: List<UploadedAttachment>): TicketMessage {
    val body = mutableMapOf<String, Any?>("content" to content)
    if (attachments.isNotEmpty()) body["attachments"] = attachments.map { it.toJson() }
    return json("POST", "$STORE/tickets/$ticketId/messages", body = body.toJsonElement()).required("message", TicketMessage::from)
}

suspend fun Api.uploadAttachment(ticketId: String, fileName: String, mimeType: String, data: ByteArray): UploadedAttachment =
    UploadedAttachment.from(upload("$STORE/tickets/$ticketId/attachments", fileName, mimeType, data))

/**
 * The absolute URL of a ticket attachment. Uploads are only served behind authentication under `/api`;
 * the image loader adds the session token for API URLs.
 */
fun Api.attachmentUrl(url: String): String {
    val parsed = url.toHttpUrlOrNull()
    var path = parsed?.encodedPath ?: url
    if (!path.startsWith("/")) path = "/$path"
    if (path.startsWith("/uploads/tickets/")) path = "/api$path"
    return BASE_URL + path
}
