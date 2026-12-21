package com.vaultscope.client.model

import com.vaultscope.client.core.bool
import com.vaultscope.client.core.get
import com.vaultscope.client.core.displayText
import com.vaultscope.client.core.instant
import com.vaultscope.client.core.int
import com.vaultscope.client.core.list
import com.vaultscope.client.core.str
import kotlinx.serialization.json.JsonElement
import java.time.Instant
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

// OCD (apps and game servers on the Pelican engine). These endpoints return loose JSON,
// so each type tolerates missing fields.

data class OcdGroup(
    val id: String,
    val name: String,
    val description: String,
    val targetNodeId: String?,
    val targetNodeName: String?,
    val serviceIds: List<String>,
) {
    companion object {
        fun from(json: JsonElement?): OcdGroup? {
            val id = json["id"].str ?: return null
            return OcdGroup(
                id = id,
                name = json["name"].str ?: tr(R.string.group),
                description = json["description"].str ?: "",
                targetNodeId = json["target_node_id"].str,
                targetNodeName = json["target_node_name"].str,
                serviceIds = json["service_ids"].list.mapNotNull { it.str },
            )
        }
    }
}

data class OcdNode(
    val id: String,
    val name: String,
    val hostIp: String,
    val sshPort: Int,
    val sshUser: String,
    val status: String,
    val dockerVersion: String?,
    val lastCheckedAt: Instant?,
) {
    val isVerified: Boolean get() = status.lowercase() in setOf("connected", "verified", "ready", "online", "active")

    companion object {
        fun from(json: JsonElement?): OcdNode? {
            val id = json["id"].str ?: return null
            return OcdNode(
                id = id,
                name = json["name"].str ?: tr(R.string.node),
                hostIp = json["host_ip"].str ?: "",
                sshPort = json["ssh_port"].int ?: 22,
                sshUser = json["ssh_user"].str ?: "",
                status = json["status"].str ?: "unknown",
                dockerVersion = json["docker_version"].str,
                lastCheckedAt = json["last_checked_at"].instant(),
            )
        }
    }
}

data class OcdDomain(
    val id: String,
    val domain: String,
    val domainType: String,
    val dnsVerified: Boolean,
    val isPrimary: Boolean,
    val verificationName: String?,
    val verificationValue: String?,
) {
    val isCustom: Boolean get() = domainType == "custom_domain"

    companion object {
        fun from(json: JsonElement?): OcdDomain? {
            val id = json["id"].str ?: return null
            return OcdDomain(
                id = id,
                domain = json["domain"].str ?: "",
                domainType = json["domain_type"].str ?: "vaultscope_subdomain",
                dnsVerified = json["dns_verified"].bool ?: false,
                isPrimary = json["is_primary"].bool ?: json["primary"].bool ?: false,
                verificationName = json["verification_record_name"].str,
                verificationValue = json["verification_record_value"].str,
            )
        }
    }
}

data class OcdDomainsOverview(
    val domains: List<OcdDomain>,
    val usedSubdomains: Int?,
    val totalSubdomainLimit: Int?,
    val subdomainBase: String,
) {
    companion object {
        fun from(json: JsonElement?) = OcdDomainsOverview(
            domains = json["domains"].list.mapNotNull(OcdDomain::from),
            usedSubdomains = json["quota"]["used_subdomains"].int,
            totalSubdomainLimit = json["quota"]["total_subdomain_limit"].int,
            subdomainBase = json["quota"]["subdomain_base"].str ?: "vaultscope.dev",
        )
    }
}

data class OcdDatabase(val id: String, val database: String, val username: String, val host: String, val remote: String) {
    companion object {
        fun from(json: JsonElement?): OcdDatabase? {
            val id = json["id"].str ?: return null
            val hostValue = json["host"]
            val address = hostValue["address"].str
            val host = if (address != null) hostValue["port"].str?.let { "$address:$it" } ?: address else hostValue.str ?: ""
            return OcdDatabase(id, json["database"].str ?: json["name"].str ?: "", json["username"].str ?: "", host, json["remote"].str ?: "")
        }
    }
}

data class DatabaseHost(val id: Int, val name: String)

data class OcdDatabases(val databases: List<OcdDatabase>, val hosts: List<DatabaseHost>) {
    companion object {
        fun from(json: JsonElement?) = OcdDatabases(
            databases = json["databases"].list.mapNotNull(OcdDatabase::from),
            hosts = json["hosts"].list.mapNotNull { item ->
                val id = item["id"].int ?: return@mapNotNull null
                DatabaseHost(id, item["name"].str ?: tr(R.string.host_x, id))
            },
        )
    }
}

/** Live container state from the panel. */
data class OcdRuntime(
    val state: String?,
    val panelUrl: String?,
    val isConfigured: Boolean,
    val isSuspended: Boolean,
) {
    val isRunning: Boolean get() = state in setOf("running", "active")
    val isOffline: Boolean get() = state in setOf("offline", "stopped")
    val stateTitle: String get() = state?.displayText ?: tr(R.string.unknown)

    companion object {
        fun from(json: JsonElement?): OcdRuntime {
            val wings = json["wings_state"]
            return OcdRuntime(
                state = (wings.str ?: wings["state"].str ?: wings["current_state"].str)?.lowercase(),
                panelUrl = json["panel_url"].str,
                isConfigured = json["pelican_configured"].bool ?: false,
                isSuspended = json["live_server"]["suspended"].bool ?: false,
            )
        }
    }
}

data class OcdLogs(val text: String, val source: String) {
    val isLive: Boolean get() = source == "pelican_wings"

    companion object {
        fun from(json: JsonElement?) = OcdLogs(json["logs"].str ?: "", json["source"].str ?: "")
    }
}

data class InstanceVersion(val deployed: String?, val latest: String?, val updateAvailable: Boolean, val note: String?) {
    companion object {
        fun from(json: JsonElement?) = InstanceVersion(
            deployed = json["deployed"].str,
            latest = json["latest"].str,
            updateAvailable = json["update_available"].bool ?: false,
            note = json["note"].str,
        )
    }
}
