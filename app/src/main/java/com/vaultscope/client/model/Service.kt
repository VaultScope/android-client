package com.vaultscope.client.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.ui.graphics.vector.ImageVector
import com.vaultscope.client.core.Money
import com.vaultscope.client.core.bool
import com.vaultscope.client.core.fields
import com.vaultscope.client.core.get
import com.vaultscope.client.core.displayText
import com.vaultscope.client.core.instant
import com.vaultscope.client.core.int
import com.vaultscope.client.core.isNull
import com.vaultscope.client.core.megabytesText
import com.vaultscope.client.R
import com.vaultscope.client.core.str
import com.vaultscope.client.core.tr
import androidx.annotation.StringRes
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import java.time.Instant

/** What kind of product a service is. Mirrors the web dashboard's `classifyService`. */
enum class ServiceKind(@StringRes private val titleRes: Int, @StringRes private val pluralRes: Int, val icon: ImageVector) {
    Vps(R.string.kind_vps, R.string.kind_vps_plural, Icons.Outlined.Dns),
    Dedicated(R.string.kind_dedicated, R.string.kind_dedicated_plural, Icons.Outlined.Storage),
    Ocd(R.string.kind_app, R.string.kind_app_plural, Icons.Outlined.Inventory2),
    Game(R.string.kind_game, R.string.kind_game_plural, Icons.Outlined.SportsEsports),
    Storage(R.string.kind_storage, R.string.kind_storage_plural, Icons.Outlined.Folder),
    Other(R.string.kind_other, R.string.kind_other_plural, Icons.Outlined.Widgets);

    val title: String get() = tr(titleRes)
    val pluralTitle: String get() = tr(pluralRes)

    /** Runs on the OCD engine (Pelican), so it has container controls. */
    val isContainer: Boolean get() = this == Ocd || this == Game
}

data class Service(
    val id: String,
    val name: String,
    val status: String,
    val providerResourceId: String,
    val ip: String,
    val hostname: String,
    val config: JsonElement,
    val price: Money,
    val nextDue: Instant?,
    val createdAt: Instant?,
    val cancelAtPeriodEnd: Boolean,
    val cancellationReason: String?,
    val isTrial: Boolean,
    val trialEndsAt: Instant?,
    val quotaGb: Int?,
    val orderState: String,
    val orderStateNote: String?,
    val ocdGroupId: String?,
    val ocdTemplateSlug: String?,
    val productId: String,
    val productCategory: String?,
    val productProvider: String?,
) {
    val kind: ServiceKind
        get() {
            val category = productCategory.orEmpty().trim().lowercase()
            val provider = productProvider.orEmpty().trim().lowercase()
            return when {
                category in setOf("sftp", "storage") || provider == "sftpgo" -> ServiceKind.Storage
                category in setOf("ds", "dedicated", "dedicated servers", "bare-metal") ||
                    provider in setOf("reliablesite", "vaultscope_dedicated") -> ServiceKind.Dedicated
                category in setOf("gameserver", "game", "games") -> ServiceKind.Game
                category in setOf("odp", "ocd") || provider in setOf("pelican", "ocd_engine") -> ServiceKind.Ocd
                category in setOf("vps", "cloud") || provider == "hetzner_cloud" -> ServiceKind.Vps
                category.isEmpty() && provider.isEmpty() && !config["storage_gb"].isNull -> ServiceKind.Storage
                else -> ServiceKind.Other
            }
        }

    val isRunning: Boolean get() = status == "running" || status == "active"
    val isTerminated: Boolean get() = status == "terminated"
    val isSuspended: Boolean get() = status == "suspended"
    val isEnding: Boolean get() = cancelAtPeriodEnd && !isTerminated

    /** "active" says nothing about power, so both directions stay available; "running" and "stopped" do. */
    val canStart: Boolean get() = !isTerminated && !isSuspended && status != "running" && status != "pending"
    val canStop: Boolean get() = !isTerminated && !isSuspended && status != "stopped" && status != "offline" && status != "pending"

    /** Name for lists: the customer's chosen name, then the hostname, then a short id. */
    val displayName: String
        get() = name.trim().ifEmpty { hostname.ifEmpty { tr(R.string.service_x, id.take(8)) } }

    val statusTitle: String get() = if (isEnding) tr(R.string.cancelling) else status.displayText

    /** Environment variables of an OCD app, sorted for stable display. */
    val environment: List<Pair<String, String>>
        get() = config["env"].fields.map { (key, value) -> key to (value.str ?: "") }.sortedBy { it.first }

    val customComposeYaml: String? get() = config["custom_compose_yaml"].str

    companion object {
        fun from(json: JsonElement?): Service? {
            val id = json["id"].str ?: return null
            return Service(
                id = id,
                name = json["name"].str ?: "",
                status = json["status"].str ?: "pending",
                providerResourceId = json["provider_resource_id"].str ?: "",
                ip = json["ip"].str ?: "",
                hostname = json["hostname"].str ?: "",
                config = json["config"] ?: JsonNull,
                price = Money.from(json["price"]),
                nextDue = json["next_due"].instant(),
                createdAt = json["created_at"].instant(),
                cancelAtPeriodEnd = json["cancel_at_period_end"].bool ?: false,
                cancellationReason = json["cancellation_reason"].str,
                isTrial = json["is_trial"].bool ?: false,
                trialEndsAt = json["trial_ends_at"].instant(),
                quotaGb = json["quota_gb"].int,
                orderState = json["order_state"].str ?: "active",
                orderStateNote = json["order_state_note"].str,
                ocdGroupId = json["ocd_group_id"].str,
                ocdTemplateSlug = json["ocd_template_slug"].str,
                productId = json["product_id"].str ?: "",
                productCategory = json["product_category"].str,
                productProvider = json["product_provider"].str,
            )
        }
    }
}

/** A catalog product. Used only to describe a service's plan (name and specs). */
data class Product(
    val id: String,
    val name: String,
    val category: String,
    val provider: String,
    val specs: JsonElement,
    val price: Money,
    val billingCycle: String,
) {
    /** Human-readable spec lines (CPU, memory, storage, location) for a plan. */
    val specRows: List<Pair<String, String>>
        get() = buildList {
            (specs["cpu"].str ?: specs["server_type"].str
                ?: specs["cpu_cores"].int?.let { "$it vCPU" }
                ?: specs["cores"].int?.let { "$it vCPU" })?.let { add(tr(R.string.processor) to it) }
            (specs["ram"].str?.takeIf { specs["ram"].int == null }
                ?: specs["ram_mb"].int?.megabytesText
                ?: specs["memory_gb"].int?.let { "$it GB" }
                ?: specs["ram"].str)?.let { add(tr(R.string.memory) to it) }
            (specs["disk"].str?.takeIf { specs["disk"].int == null }
                ?: specs["disk_gb"].int?.let { "$it GB" }
                ?: specs["storage_gb"].int?.let { "$it GB" }
                ?: specs["disk"].str)?.let { add(tr(R.string.storage) to it) }
            specs["location"].str?.let { add(tr(R.string.location) to it) }
            specs["os"].str?.let { add(tr(R.string.operating_system) to it) }
        }

    companion object {
        fun from(json: JsonElement?): Product? {
            val id = json["id"].str ?: return null
            return Product(
                id = id,
                name = json["name"].str ?: "",
                category = json["category"].str ?: "",
                provider = json["provider"].str ?: "",
                specs = json["specs"] ?: JsonNull,
                price = Money.from(json["price"]),
                billingCycle = json["billing_cycle"].str ?: "",
            )
        }
    }
}

data class ServicePort(val ip: String, val port: Int, val role: String, val isPrimary: Boolean) {
    companion object {
        fun from(json: JsonElement?) = ServicePort(
            ip = json["ip"].str ?: "",
            port = json["port"].int ?: 0,
            role = json["role"].str ?: "extra",
            isPrimary = json["is_primary"].bool ?: false,
        )
    }
}

data class ServiceCredentials(val username: String, val password: String?) {
    companion object {
        fun from(json: JsonElement?) = ServiceCredentials(json["username"].str ?: "", json["password"].str)
    }
}

enum class PowerAction(val apiName: String, @StringRes private val titleRes: Int, @StringRes private val progressRes: Int) {
    Start("start", R.string.power_start, R.string.power_starting),
    Restart("restart", R.string.power_restart, R.string.power_restarting),
    Stop("stop", R.string.power_stop, R.string.power_stopping),
    Kill("kill", R.string.power_kill, R.string.power_stopping);

    val title: String get() = tr(titleRes)
    val progress: String get() = tr(progressRes)
}
