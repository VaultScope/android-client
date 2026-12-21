package com.vaultscope.client.model

import com.vaultscope.client.core.get
import com.vaultscope.client.core.displayText
import com.vaultscope.client.core.instant
import com.vaultscope.client.core.jsonOf
import com.vaultscope.client.core.list
import com.vaultscope.client.core.str
import kotlinx.serialization.json.JsonElement
import java.time.Instant
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

data class Ticket(
    val id: String,
    val number: String,
    val category: String,
    val subject: String,
    val status: String,
    val priority: String,
    val relatedServiceId: String?,
    val createdAt: Instant?,
    val updatedAt: Instant?,
) {
    val isClosed: Boolean get() = status == "closed"
    val awaitsCustomer: Boolean get() = status == "waiting_customer"

    val statusTitle: String
        get() = status.displayText

    companion object {
        fun from(json: JsonElement?): Ticket? {
            val id = json["id"].str ?: return null
            return Ticket(
                id = id,
                number = json["ticket_number"].str ?: "",
                category = json["category"].str ?: "support",
                subject = json["subject"].str ?: "",
                status = json["status"].str ?: "open",
                priority = json["priority"].str ?: "normal",
                relatedServiceId = json["related_service_id"].str,
                createdAt = json["created_at"].instant(),
                updatedAt = json["updated_at"].instant(),
            )
        }
    }
}

data class TicketAttachment(val url: String, val filename: String, val contentType: String) {
    val isImage: Boolean get() = contentType.isEmpty() || contentType.lowercase().startsWith("image/")
}

data class TicketMessage(
    val id: String,
    val ticketId: String,
    val authorType: String,
    val content: String,
    val attachments: List<TicketAttachment>,
    val createdAt: Instant,
) {
    val isFromCustomer: Boolean get() = authorType == "customer"

    val authorTitle: String
        get() = when {
            isFromCustomer -> tr(R.string.you)
            authorType == "system" -> tr(R.string.system)
            else -> tr(R.string.vaultscope_support)
        }

    companion object {
        fun from(json: JsonElement?): TicketMessage? {
            val id = json["id"].str ?: return null
            return TicketMessage(
                id = id,
                ticketId = json["ticket_id"].str ?: "",
                authorType = json["author_type"].str ?: "staff",
                content = json["content"].str ?: "",
                attachments = json["attachments"].list.mapNotNull { item ->
                    val url = item["url"].str ?: return@mapNotNull null
                    TicketAttachment(url, item["filename"].str ?: tr(R.string.attachment), item["content_type"].str ?: "")
                },
                createdAt = json["created_at"].instant() ?: Instant.now(),
            )
        }
    }
}

data class TicketDetail(val ticket: Ticket, val messages: List<TicketMessage>, val relatedService: Service?) {
    companion object {
        fun from(json: JsonElement?): TicketDetail? {
            val ticket = Ticket.from(json["ticket"]) ?: return null
            return TicketDetail(
                ticket = ticket,
                messages = json["messages"].list.mapNotNull(TicketMessage::from),
                relatedService = Service.from(json["related_service"]),
            )
        }
    }
}

data class UploadedAttachment(val url: String, val filename: String, val contentType: String) {
    fun toJson() = jsonOf("url" to url, "filename" to filename, "content_type" to contentType)

    companion object {
        fun from(json: JsonElement?) = UploadedAttachment(
            url = json["url"].str ?: "",
            filename = json["filename"].str ?: "image.jpg",
            contentType = json["content_type"].str ?: "image/jpeg",
        )
    }
}
