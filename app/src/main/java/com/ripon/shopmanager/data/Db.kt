package com.ripon.shopmanager.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ShopDao {
    @Query("SELECT * FROM parties ORDER BY name") fun parties(): Flow<List<Party>>
    @Query("SELECT * FROM products ORDER BY name") fun products(): Flow<List<Product>>
    @Query("SELECT * FROM invoices ORDER BY date DESC, id DESC") fun invoices(): Flow<List<Invoice>>
    @Query("SELECT * FROM items") fun items(): Flow<List<Item>>
    @Query("SELECT * FROM payments ORDER BY date DESC, id DESC") fun payments(): Flow<List<Payment>>
    @Query("SELECT * FROM expenses ORDER BY date DESC, id DESC") fun expenses(): Flow<List<Expense>>

    @Query("SELECT * FROM parties WHERE type = :type AND name = :name AND phone = :phone LIMIT 1")
    suspend fun findParty(type: String, name: String, phone: String): Party?
    @Query("SELECT * FROM products WHERE id = :id") suspend fun product(id: Long): Product?
    @Query("SELECT * FROM invoices WHERE id = :id") suspend fun invoice(id: Long): Invoice?
    @Query("SELECT * FROM invoices WHERE token = :token") suspend fun invoiceByToken(token: String): Invoice?
    @Query("SELECT * FROM invoices WHERE partyId = :partyId") suspend fun invoicesOf(partyId: Long): List<Invoice>
    @Query("SELECT * FROM items WHERE invoiceId = :id") suspend fun itemsOf(id: Long): List<Item>
    @Query("SELECT COUNT(*) FROM items WHERE productId = :id") suspend fun productUses(id: Long): Int
    @Query("SELECT COUNT(*) FROM payments WHERE token LIKE :prefix || '%'") suspend fun paymentsWith(prefix: String): Int

    @Insert suspend fun addParty(p: Party): Long
    @Update suspend fun updateParty(p: Party)
    @Insert suspend fun addProduct(p: Product): Long
    @Update suspend fun updateProduct(p: Product)
    @Delete suspend fun deleteProduct(p: Product)
    @Insert suspend fun addInvoice(i: Invoice): Long
    @Update suspend fun updateInvoice(i: Invoice)
    @Insert suspend fun addItems(items: List<Item>)
    @Insert suspend fun addPayment(p: Payment)
    @Query("UPDATE payments SET cancelled = 1 WHERE invoiceId = :id") suspend fun cancelPayments(id: Long)
    @Query("SELECT * FROM payments WHERE id = :id") suspend fun payment(id: Long): Payment?
    @Query("UPDATE payments SET cancelled = 1 WHERE id = :id") suspend fun cancelPaymentRow(id: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addExpense(e: Expense): Long
    @Query("UPDATE expenses SET cancelled = 1 WHERE id = :id") suspend fun cancelExpense(id: Long)
}

@Database(
    entities = [Party::class, Product::class, Invoice::class, Item::class, Payment::class, Expense::class],
    version = 1,
    exportSchema = false,
)
abstract class ShopDb : RoomDatabase() {
    abstract fun dao(): ShopDao

    companion object {
        @Volatile private var instance: ShopDb? = null
        fun get(context: Context): ShopDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, ShopDb::class.java, "shop.db")
                .build().also { instance = it }
        }
    }
}
