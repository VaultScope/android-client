package com.vaultscope.client.core

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer

/**
 * Debug builds only: sign in as demo@vaultscope.test (any password) to browse the app with sample data,
 * without an account or network access. Every other sign-in goes to the real API.
 */
val demoInterceptor: Interceptor? = DemoBackend

private object DemoBackend : Interceptor {
    private const val EMAIL = "demo@vaultscope.test"
    private const val TOKEN = "demo-session"

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val path = request.url.encodedPath
        val isDemoLogin = path == "/api/auth/login" &&
            request.body?.let { body -> Buffer().also(body::writeTo).readUtf8().contains(EMAIL) } == true
        if (!isDemoLogin && request.header("Authorization") != "Bearer $TOKEN") return chain.proceed(request)

        val (code, json) = when {
            isDemoLogin -> 200 to """{"token":"$TOKEN"}"""
            else -> route(request.method, path.removePrefix("/api/storefront"))
        }
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Error")
            .body(json.toResponseBody("application/json".toMediaType()))
            .build()
    }

    private fun route(method: String, path: String): Pair<Int, String> {
        if (method != "GET") return 200 to """{"ok":true}"""
        return when {
            path == "/profile" -> 200 to PROFILE
            path == "/services" -> 200 to "[${SERVICES.joinToString(",")}]"
            path.startsWith("/services/") && path.count { it == '/' } == 2 ->
                SERVICES.firstOrNull { it.contains("\"id\":\"${path.substringAfterLast('/')}\"") }?.let { 200 to it } ?: (404 to """{"error":"Service not found"}""")
            path.endsWith("/ports") -> 200 to """[{"ip":"203.0.113.40","port":25565,"role":"game","is_primary":true},{"ip":"203.0.113.40","port":25575,"role":"rcon","is_primary":false}]"""
            path.endsWith("/credentials") -> 200 to """{"username":"root","password":"demo-Password-123"}"""
            path.endsWith("/pelican") -> 200 to """{"wings_state":"running","pelican_configured":true,"panel_url":"https://ocd.vaultscope.de"}"""
            path.endsWith("/logs") -> 200 to """{"logs":"[init] Starting container\n[app] Listening on :8080\n[app] Ready","source":"pelican_wings"}"""
            path.endsWith("/version") -> 200 to """{"deployed":"1.4.2","latest":"1.5.0","update_available":true}"""
            path.endsWith("/databases") -> 200 to """{"databases":[{"id":"db1","database":"s12_app","username":"u12_app","host":{"address":"10.0.0.5","port":3306},"remote":"%"}],"hosts":[{"id":1,"name":"Primary"}]}"""
            path == "/ocd/domains" -> 200 to """{"domains":[{"id":"d1","domain":"cloud.vaultscope.dev","domain_type":"vaultscope_subdomain","dns_verified":true,"is_primary":true}],"used_subdomains":2,"total_subdomain_limit":7,"subdomain_base":"vaultscope.dev"}"""
            path == "/ocd/groups" -> 200 to """[{"id":"g1","name":"Production","description":"Customer-facing apps","service_ids":["s3"]}]"""
            path == "/ocd/nodes" -> 200 to """{"connected_nodes":[]}"""
            path == "/tickets" -> 200 to "[$TICKET]"
            path.startsWith("/tickets/") && !path.endsWith("/events") -> 200 to """{"ticket":$TICKET,"messages":[
                {"id":"m1","ticket_id":"t1","author_type":"customer","content":"My game server restarts every few hours. Can you take a look?","created_at":"2026-12-18T09:12:00Z"},
                {"id":"m2","ticket_id":"t1","author_type":"staff","content":"Thanks for reaching out. The node had a memory issue overnight; it's fixed. Is the server stable now?","created_at":"2026-12-19T14:40:00Z"}
            ]}"""
            path == "/billing" -> 200 to """{"balance":"0.00","amount_due":"5.99","open_invoices_count":1,"overdue_invoices_count":0,"next_charge":"2027-01-01","card_last4":"4242","card_exp":"08/29","subscriptions":[{"id":"s1","name":"Cloud VPS CX22","price":"5.99","next_date":"2027-01-01","cancel_at_period_end":false}]}"""
            path == "/invoices" -> 200 to """[
                {"id":"i2","invoice_number":"INV-202612-000231","status":"pending","subtotal":"5.99","tax_rate":"0","tax_amount":"0","total":"5.99","issue_date":"2026-12-01","due_date":"2026-12-31","tax_regime":"kleinunternehmer"},
                {"id":"i1","invoice_number":"INV-202611-000187","status":"paid","subtotal":"5.99","tax_rate":"0","tax_amount":"0","total":"5.99","issue_date":"2026-11-01","due_date":"2026-11-30","paid_at":"2026-11-03"}
            ]"""
            path == "/activity" -> 200 to """[
                {"id":"a1","category":"services","action":"service_restarted","target":"Minecraft","created_at":"2026-12-20T08:00:00Z"},
                {"id":"a2","category":"auth","action":"signed_in","target":"","detail":"Android","created_at":"2026-12-19T19:30:00Z"}
            ]"""
            path == "/profile/billing-emails" -> 200 to """[{"id":"b1","email":"accounting@example.com","verified":true}]"""
            path == "/profile/passkeys" -> 200 to """[{"id":"p1","name":"Pixel 10","created_at":"2026-10-02T10:00:00Z"}]"""
            path == "/api-keys" -> 200 to """[{"id":"k1","name":"Discord bot","key_prefix":"vs_live_ab12","scopes":["services:read","services:power"],"channels":["api"]}]"""
            path == "/discord" -> 200 to """{"available":true,"link":null}"""
            else -> 200 to "[]"
        }
    }

    private const val PROFILE = """{"id":"c1","username":"alex","name":"Alex Demo","email":"$EMAIL","country":"DE","city":"Berlin","two_factor_enabled":true,"email_verified":true}"""

    private const val TICKET = """{"id":"t1","ticket_number":"T-10422","category":"support","subject":"Game server restarts","status":"waiting_customer","priority":"normal","related_service_id":"s4","created_at":"2026-12-18T09:12:00Z","updated_at":"2026-12-19T14:40:00Z"}"""

    private val SERVICES = listOf(
        """{"id":"s1","name":"Web server","status":"running","ip":"203.0.113.10","hostname":"web-1","price":"5.99","next_due":"2027-01-01","product_id":"p-cx22","product_category":"vps","product_provider":"hetzner_cloud","config":{"os_template":"debian-12"},"created_at":"2026-03-04T10:00:00Z"}""",
        """{"id":"s2","name":"Build box","status":"running","ip":"203.0.113.20","hostname":"ds-1","price":"89.00","next_due":"2027-01-05","product_id":"p-ds","product_category":"dedicated","product_provider":"reliablesite","cancel_at_period_end":true}""",
        """{"id":"s3","name":"Nextcloud","status":"running","price":"5.99","next_due":"2027-01-03","product_id":"p-ocd","product_category":"ocd","product_provider":"ocd_engine","ocd_template_slug":"nextcloud","ocd_group_id":"g1","config":{"env":{"NEXTCLOUD_ADMIN_USER":"admin","NEXTCLOUD_ADMIN_PASSWORD":"secret"}}}""",
        """{"id":"s4","name":"Minecraft","status":"suspended","price":"9.99","next_due":"2026-12-28","product_id":"p-mc","product_category":"gameserver","product_provider":"pelican"}""",
        """{"id":"s5","name":"Backups","status":"active","price":"2.49","next_due":"2027-01-10","product_id":"p-sftp","product_category":"storage","product_provider":"sftpgo","provider_resource_id":"vs_c1_backup","quota_gb":150}""",
    )
}
