package com.vaultscope.client.model

import com.vaultscope.client.core.DateParsing
import com.vaultscope.client.core.Money
import com.vaultscope.client.core.bool
import com.vaultscope.client.core.get
import com.vaultscope.client.core.instant
import com.vaultscope.client.core.int
import com.vaultscope.client.core.list
import com.vaultscope.client.core.str
import kotlinx.serialization.json.JsonElement
import java.time.Instant
import java.util.UUID

data class Invoice(
    val id: String,
    val number: String,
    val status: String,
    val subtotal: Money,
    val taxRate: Money,
    val taxAmount: Money,
    val total: Money,
    val issueDate: Instant?,
    val dueDate: Instant?,
    val paidAt: Instant?,
    val notes: String,
    val taxRegime: String,
) {
    val isPaid: Boolean get() = status == "paid"
    val isOpen: Boolean get() = status == "pending" || status == "overdue"
    val isOverdue: Boolean get() = status == "overdue"

    companion object {
        fun from(json: JsonElement?): Invoice? {
            val id = json["id"].str ?: return null
            return Invoice(
                id = id,
                number = json["invoice_number"].str ?: id.take(8),
                status = json["status"].str ?: "pending",
                subtotal = Money.from(json["subtotal"]),
                taxRate = Money.from(json["tax_rate"]),
                taxAmount = Money.from(json["tax_amount"]),
                total = Money.from(json["total"]),
                issueDate = json["issue_date"].instant(),
                dueDate = json["due_date"].instant(),
                paidAt = json["paid_at"].instant(),
                notes = json["notes"].str ?: "",
                taxRegime = json["tax_regime"].str ?: "",
            )
        }
    }
}

data class BillingSubscription(
    val id: String,
    val name: String,
    val price: Money,
    val nextDate: String,
    val cancelAtPeriodEnd: Boolean,
) {
    val nextDateValue: Instant? get() = DateParsing.parse(nextDate)

    companion object {
        fun from(json: JsonElement?) = BillingSubscription(
            id = json["id"].str ?: UUID.randomUUID().toString(),
            name = json["name"].str ?: "",
            price = Money.from(json["price"]),
            nextDate = json["next_date"].str ?: "",
            cancelAtPeriodEnd = json["cancel_at_period_end"].bool ?: false,
        )
    }
}

data class BillingSummary(
    val balance: Money,
    val amountDue: Money,
    val openInvoices: Int,
    val overdueInvoices: Int,
    val nextCharge: String?,
    val cardLast4: String?,
    val cardExpiry: String?,
    val vatId: String?,
    val subscriptions: List<BillingSubscription>,
) {
    companion object {
        fun from(json: JsonElement?) = BillingSummary(
            balance = Money.from(json["balance"]),
            amountDue = Money.from(json["amount_due"]),
            openInvoices = json["open_invoices_count"].int ?: 0,
            overdueInvoices = json["overdue_invoices_count"].int ?: 0,
            nextCharge = json["next_charge"].str,
            cardLast4 = json["card_last4"].str,
            cardExpiry = json["card_exp"].str,
            vatId = json["vat_id"].str,
            subscriptions = json["subscriptions"].list.map(BillingSubscription::from),
        )
    }
}
