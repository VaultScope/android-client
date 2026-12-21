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
import java.util.UUID
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

data class Profile(
    val id: String,
    val username: String,
    val name: String,
    val email: String,
    val phone: String,
    val company: String,
    val address: String,
    val postalCode: String,
    val city: String,
    val country: String,
    val vatId: String,
    val vatVerified: Boolean,
    val twoFactorEnabled: Boolean,
    val emailVerified: Boolean,
) {
    val displayName: String get() = name.trim().ifEmpty { username.ifEmpty { email } }

    companion object {
        fun from(json: JsonElement?): Profile? {
            val id = json["id"].str ?: return null
            return Profile(
                id = id,
                username = json["username"].str ?: "",
                name = json["name"].str ?: "",
                email = json["email"].str ?: "",
                phone = json["phone"].str ?: "",
                company = json["company"].str ?: "",
                address = json["address"].str ?: "",
                postalCode = json["postal_code"].str ?: "",
                city = json["city"].str ?: "",
                country = json["country"].str ?: "",
                vatId = json["vat_id"].str ?: "",
                vatVerified = json["vat_verified"].bool ?: false,
                twoFactorEnabled = json["two_factor_enabled"].bool ?: false,
                emailVerified = json["email_verified"].bool ?: false,
            )
        }
    }
}

data class ActivityEntry(
    val id: String,
    val category: String,
    val action: String,
    val target: String,
    val detail: String,
    val createdAt: Instant?,
) {
    val title: String get() = if (target.isEmpty()) action.displayText else "${action.displayText} · $target"

    companion object {
        fun from(json: JsonElement?) = ActivityEntry(
            id = json["id"].str ?: UUID.randomUUID().toString(),
            category = json["category"].str ?: "",
            action = json["action"].str ?: "",
            target = json["target"].str ?: "",
            detail = json["detail"].str ?: "",
            createdAt = json["created_at"].instant(),
        )
    }
}

data class ActivityPage(val items: List<ActivityEntry>, val page: Int, val totalPages: Int) {
    companion object {
        fun from(json: JsonElement?) = ActivityPage(
            items = json["items"].list.map(ActivityEntry::from),
            page = json["page"].int ?: 1,
            totalPages = json["total_pages"].int ?: 1,
        )
    }
}

data class ApiKey(
    val id: String,
    val name: String,
    val keyPrefix: String,
    val scopes: List<String>,
    val channels: List<String>,
    val lastUsedAt: Instant?,
    val expiresAt: Instant?,
    /** Plaintext token. Only present in the response that creates the key. */
    val token: String?,
) {
    companion object {
        fun from(json: JsonElement?): ApiKey? {
            val id = json["id"].str ?: return null
            return ApiKey(
                id = id,
                name = json["name"].str ?: "",
                keyPrefix = json["key_prefix"].str ?: "",
                scopes = json["scopes"].list.mapNotNull { it.str },
                channels = json["channels"].list.mapNotNull { it.str },
                lastUsedAt = json["last_used_at"].instant(),
                expiresAt = json["expires_at"].instant(),
                token = json["token"].str,
            )
        }
    }
}

data class BillingEmail(val id: String, val email: String, val verified: Boolean) {
    companion object {
        fun from(json: JsonElement?): BillingEmail? {
            val id = json["id"].str ?: return null
            return BillingEmail(id, json["email"].str ?: "", json["verified"].bool ?: false)
        }
    }
}

data class Passkey(val id: String, val name: String, val createdAt: Instant?, val lastUsedAt: Instant?) {
    companion object {
        fun from(json: JsonElement?): Passkey? {
            val id = json["id"].str ?: return null
            return Passkey(id, json["name"].str ?: tr(R.string.passkey), json["created_at"].instant(), json["last_used_at"].instant())
        }
    }
}

data class MfaSetup(val secret: String, val url: String) {
    companion object {
        fun from(json: JsonElement?) = MfaSetup(json["secret"].str ?: "", json["url"].str ?: "")
    }
}

data class DiscordStatus(val available: Boolean, val username: String?, val linkedAt: Instant?, val lastError: String?) {
    companion object {
        fun from(json: JsonElement?): DiscordStatus {
            val link = json["link"]
            return DiscordStatus(
                available = json["available"].bool ?: false,
                username = link["discord_username"].str,
                linkedAt = link["linked_at"].instant(),
                lastError = link["last_error"].str,
            )
        }
    }
}

data class VatCheck(val valid: Boolean, val companyName: String?, val message: String) {
    companion object {
        fun from(json: JsonElement?) = VatCheck(json["valid"].bool ?: false, json["company_name"].str, json["message"].str ?: "")
    }
}

data class SftpPasswordReset(val username: String, val password: String) {
    companion object {
        fun from(json: JsonElement?) = SftpPasswordReset(json["username"].str ?: "", json["password"].str ?: "")
    }
}
