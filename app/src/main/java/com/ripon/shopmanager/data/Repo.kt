package com.ripon.shopmanager.data

import androidx.room.withTransaction
import com.ripon.shopmanager.core.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class Repo(private val db: ShopDb) {
    private val dao = db.dao()

    val snapshot: Flow<Snapshot> = combine(
        combine(dao.parties(), dao.products(), dao.invoices()) { a, b, c -> Triple(a, b, c) },
        combine(dao.items(), dao.payments(), dao.expenses()) { a, b, c -> Triple(a, b, c) },
    ) { x, y -> Snapshot(x.first, x.second, x.third, y.first, y.second, y.third) }

    private suspend fun partyId(type: String, name: String, phone: String): Long? {
        if (name.isBlank()) return null
        return dao.findParty(type, name.trim(), phone.trim())?.id
            ?: dao.addParty(Party(type = type, name = name.trim(), phone = phone.trim()))
    }

    /** Saves a sale ("S") or purchase ("P") atomically. The same token is never saved twice. */
    suspend fun saveInvoice(
        token: String, kind: String, party: Party?, date: String,
        lines: List<Line>, discount: Long, paid: Long,
    ): Long = db.withTransaction {
        dao.invoiceByToken(token)?.let { return@withTransaction it.id }
        val t = Calc.totals(lines, discount, paid)
        val name = party?.name?.trim().orEmpty()
        require(t.due == 0L || name.isNotEmpty()) { "বাকি থাকলে নাম দিতে হবে" }
        require(kind == "S" || name.isNotEmpty()) { "সাপ্লায়ারের নাম দিন" }

        val costs = mutableListOf<Long>()
        for (line in lines) {
            val id = line.productId
            if (id == null) {
                require(kind == "S") { "ক্রয়ে শুধু পণ্য যোগ করা যায়" }
                costs += line.cost
                continue
            }
            val p = requireNotNull(dao.product(id)) { "পণ্য পাওয়া যায়নি" }
            if (kind == "S") {
                require(p.stock >= line.qty) { "${p.name}: স্টকে আছে ${p.stock}টি" }
                costs += p.buyPrice
                dao.updateProduct(p.copy(stock = p.stock - line.qty))
            } else {
                costs += line.price
                dao.updateProduct(
                    p.copy(stock = p.stock + line.qty, buyPrice = Calc.addCost(p.stock, p.buyPrice, line.qty, line.price)),
                )
            }
        }
        val pid = partyId(if (kind == "S") "C" else "S", name, party?.phone.orEmpty())
        val id = dao.addInvoice(
            Invoice(
                token = token, kind = kind, partyId = pid, partyName = name.ifEmpty { "নগদ ক্রেতা" }, date = date,
                subtotal = t.subtotal, discount = t.discount, total = t.total, paid = t.paid,
            ),
        )
        dao.addItems(lines.mapIndexed { i, l ->
            Item(invoiceId = id, productId = l.productId, name = l.name, qty = l.qty, price = l.price, cost = costs[i])
        })
        if (t.paid > 0) {
            dao.addPayment(
                Payment(token = "$token-0", invoiceId = id, partyId = pid, direction = if (kind == "S") "IN" else "OUT", amount = t.paid, date = date),
            )
        }
        id
    }

    /** Due that existed before the app was installed. Not counted as a sale or purchase. */
    suspend fun addOldDue(token: String, party: Party, amount: Long) = db.withTransaction {
        if (dao.invoiceByToken(token) != null) return@withTransaction
        require(amount > 0) { "টাকার পরিমাণ লিখুন" }
        dao.addInvoice(
            Invoice(
                token = token, kind = if (party.type == "C") "OS" else "OP", partyId = party.id, partyName = party.name,
                date = Dates.today(), subtotal = amount, discount = 0, total = amount, paid = 0,
            ),
        )
        Unit
    }

    suspend fun payDue(token: String, party: Party, amount: Long, date: String) = db.withTransaction {
        if (dao.paymentsWith("$token-") > 0) return@withTransaction
        val open = dao.invoicesOf(party.id).filter { it.kind in kindsOf(party.type) }
        for ((inv, x) in Calc.allocate(open, amount)) {
            dao.updateInvoice(inv.copy(paid = inv.paid + x))
            dao.addPayment(
                Payment(token = "$token-${inv.id}", invoiceId = inv.id, partyId = party.id, direction = if (party.type == "C") "IN" else "OUT", amount = x, date = date),
            )
        }
    }

    /** Reverses one wrongly entered payment; the amount becomes due again. */
    suspend fun cancelPayment(id: Long) = db.withTransaction {
        val pay = dao.payment(id) ?: return@withTransaction
        if (pay.cancelled) return@withTransaction
        val inv = dao.invoice(pay.invoiceId) ?: return@withTransaction
        dao.cancelPaymentRow(id)
        dao.updateInvoice(inv.copy(paid = inv.paid - pay.amount))
    }

    /** Cancels a wrong entry: stock is restored and its payments are cancelled. */
    suspend fun cancelInvoice(id: Long) = db.withTransaction {
        val inv = dao.invoice(id) ?: return@withTransaction
        if (inv.cancelled) return@withTransaction
        for (item in dao.itemsOf(id)) {
            val p = item.productId?.let { dao.product(it) } ?: continue
            if (inv.kind == "S") {
                dao.updateProduct(p.copy(stock = p.stock + item.qty, buyPrice = Calc.addCost(p.stock, p.buyPrice, item.qty, item.cost)))
            } else {
                require(p.stock >= item.qty) { "${p.name}: বিক্রি হয়ে গেছে, ক্রয় বাতিল করা যাবে না" }
                dao.updateProduct(p.copy(stock = p.stock - item.qty, buyPrice = Calc.removeCost(p.stock, p.buyPrice, item.qty, item.price)))
            }
        }
        dao.cancelPayments(id)
        dao.updateInvoice(inv.copy(cancelled = true))
    }

    suspend fun saveProduct(p: Product) {
        require(p.name.isNotBlank()) { "পণ্যের নাম দিন" }
        require(p.buyPrice >= 0 && p.sellPrice >= 0 && p.stock >= 0) { "দাম ও স্টক সঠিক নয়" }
        if (p.id == 0L) dao.addProduct(p) else dao.updateProduct(p)
    }

    suspend fun deleteProduct(p: Product) = db.withTransaction {
        require(dao.productUses(p.id) == 0) { "এই পণ্যের লেনদেন আছে, মোছা যাবে না" }
        dao.deleteProduct(p)
    }

    suspend fun saveParty(p: Party) {
        require(p.name.isNotBlank()) { "নাম দিন" }
        if (p.id == 0L) {
            require(dao.findParty(p.type, p.name, p.phone) == null) { "এই নাম ও ফোন আগে থেকেই আছে" }
            dao.addParty(p)
        } else dao.updateParty(p)
    }

    suspend fun addExpense(e: Expense) {
        require(e.amount > 0) { "টাকার পরিমাণ লিখুন" }
        dao.addExpense(e)
    }

    suspend fun cancelExpense(id: Long) = dao.cancelExpense(id)
}
