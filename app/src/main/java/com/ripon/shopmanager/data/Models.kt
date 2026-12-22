package com.ripon.shopmanager.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Money is always stored in paisa (Long). Dates are stored as yyyy-MM-dd.

@Entity(tableName = "parties")
data class Party(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // C = customer, S = supplier
    val name: String,
    val phone: String,
)

@Entity(tableName = "products", indices = [Index(value = ["name"], unique = true)])
data class Product(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    val buyPrice: Long,
    val sellPrice: Long,
    val stock: Int,
    val lowStock: Int = 2,
)

// kind: S sale, P purchase, OS old customer due, OP old supplier due
@Entity(tableName = "invoices", indices = [Index(value = ["token"], unique = true)])
data class Invoice(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val token: String,
    val kind: String,
    val partyId: Long?,
    val partyName: String,
    val date: String,
    val subtotal: Long,
    val discount: Long,
    val total: Long,
    val paid: Long,
    val cancelled: Boolean = false,
) {
    val due: Long get() = total - paid
}

@Entity(tableName = "items", indices = [Index(value = ["invoiceId"])])
data class Item(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceId: Long,
    val productId: Long?, // null = service
    val name: String,
    val qty: Int,
    val price: Long,
    val cost: Long, // unit cost at the time of sale
)

// direction: IN = from customer, OUT = to supplier
@Entity(tableName = "payments", indices = [Index(value = ["token"], unique = true)])
data class Payment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val token: String,
    val invoiceId: Long,
    val partyId: Long?,
    val direction: String,
    val amount: Long,
    val date: String,
    val cancelled: Boolean = false,
)

@Entity(tableName = "expenses", indices = [Index(value = ["token"], unique = true)])
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val token: String,
    val category: String,
    val note: String,
    val amount: Long,
    val date: String,
    val withdrawal: Boolean,
    val cancelled: Boolean = false,
)
