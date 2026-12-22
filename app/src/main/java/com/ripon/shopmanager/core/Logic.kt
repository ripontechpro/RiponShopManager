package com.ripon.shopmanager.core

import com.ripon.shopmanager.data.*
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter

const val SHOP_NAME = "Ripon Computer And Electronics"

object Money {
    private const val MAX = 100_000_000_000L // 100 crore taka, in paisa

    fun digits(s: String): String =
        s.map { if (it in '০'..'৯') '0' + (it - '০') else it }.joinToString("")

    /** Text to paisa. Blank is zero; invalid or negative is null. */
    fun parse(s: String): Long? {
        val t = digits(s).replace(",", "").replace("৳", "").trim()
        if (t.isEmpty()) return 0L
        if (!Regex("""\d{1,10}(\.\d{0,2})?""").matches(t)) return null
        val v = BigDecimal(t).movePointRight(2).toLong()
        return if (v <= MAX) v else null
    }

    /** Plain number with no grouping, for editing and Excel. */
    fun plain(p: Long): String = BigDecimal.valueOf(p, 2).stripTrailingZeros().toPlainString()

    /** Bangladeshi grouping: 12,34,567.50 */
    fun format(p: Long): String {
        val a = Math.abs(p)
        val whole = (a / 100).toString()
        val grouped = if (whole.length <= 3) whole else
            whole.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + whole.takeLast(3)
        val frac = if (a % 100 == 0L) "" else "." + (a % 100).toString().padStart(2, '0')
        return (if (p < 0) "-" else "") + "৳" + grouped + frac
    }

    fun quantity(s: String): Int? = digits(s).trim().toIntOrNull()?.takeIf { it in 0..1_000_000 }
}

object Dates {
    private val shown = DateTimeFormatter.ofPattern("dd-MM-yyyy")
    fun today(): String = LocalDate.now().toString()
    fun show(iso: String): String = LocalDate.parse(iso).format(shown)
}

data class Line(val productId: Long?, val name: String, val qty: Int, val price: Long, val cost: Long)
data class Totals(val subtotal: Long, val discount: Long, val total: Long, val paid: Long, val due: Long)

object Calc {
    fun totals(lines: List<Line>, discount: Long, paid: Long): Totals {
        require(lines.isNotEmpty()) { "অন্তত একটি আইটেম যোগ করুন" }
        require(lines.all { it.qty > 0 && it.price >= 0 && it.cost >= 0 && it.name.isNotBlank() }) { "আইটেমের তথ্য সঠিক নয়" }
        val sub = lines.sumOf { it.qty * it.price }
        require(discount in 0..sub) { "ছাড় মোট টাকার বেশি হতে পারবে না" }
        val total = sub - discount
        require(paid in 0..total) { "পরিশোধ বিলের বেশি হতে পারবে না" }
        return Totals(sub, discount, total, paid, total - paid)
    }

    /** Weighted average unit cost after buying [qty] at [price]. */
    fun addCost(stock: Int, cost: Long, qty: Int, price: Long): Long {
        if (stock <= 0) return price
        val n = (stock + qty).toLong()
        return (stock * cost + qty * price + n / 2) / n
    }

    /** Reverses [addCost] when a purchase is cancelled. */
    fun removeCost(stock: Int, cost: Long, qty: Int, price: Long): Long {
        val n = (stock - qty).toLong()
        val value = stock * cost - qty * price
        if (n <= 0 || value <= 0) return cost
        return (value + n / 2) / n
    }

    /** Spreads a payment over unpaid invoices, oldest first. */
    fun allocate(invoices: List<Invoice>, amount: Long): List<Pair<Invoice, Long>> {
        val open = invoices.filter { !it.cancelled && it.due > 0 }.sortedWith(compareBy({ it.date }, { it.id }))
        require(amount > 0) { "টাকার পরিমাণ লিখুন" }
        require(amount <= open.sumOf { it.due }) { "বাকির চেয়ে বেশি টাকা নেওয়া যাবে না" }
        var left = amount
        val out = mutableListOf<Pair<Invoice, Long>>()
        for (inv in open) {
            if (left == 0L) break
            val x = minOf(left, inv.due)
            out += inv to x
            left -= x
        }
        return out
    }
}

data class Snapshot(
    val parties: List<Party> = emptyList(),
    val products: List<Product> = emptyList(),
    val invoices: List<Invoice> = emptyList(),
    val items: List<Item> = emptyList(),
    val payments: List<Payment> = emptyList(),
    val expenses: List<Expense> = emptyList(),
)

data class Period(val from: String, val to: String, val label: String) {
    operator fun contains(date: String) = date >= from && date <= to

    companion object {
        fun day(d: LocalDate) = Period(d.toString(), d.toString(), Dates.show(d.toString()))
        fun month(d: LocalDate) = Period(
            d.withDayOfMonth(1).toString(), d.withDayOfMonth(d.lengthOfMonth()).toString(),
            d.format(DateTimeFormatter.ofPattern("MM-yyyy")),
        )
        fun year(d: LocalDate) = Period("${d.year}-01-01", "${d.year}-12-31", d.year.toString())
    }
}

data class Summary(
    val sales: Long, val productCost: Long, val serviceCost: Long, val expenses: Long,
    val withdrawals: Long, val received: Long, val paidOut: Long,
) {
    val grossProfit get() = sales - productCost - serviceCost
    val netProfit get() = grossProfit - expenses // withdrawals are NOT an expense
}

fun Snapshot.summary(p: Period): Summary {
    val sold = invoices.filter { it.kind == "S" && !it.cancelled && it.date in p }
    val ids = sold.map { it.id }.toSet()
    val lines = items.filter { it.invoiceId in ids }
    val spent = expenses.filter { !it.cancelled && it.date in p }
    val money = payments.filter { !it.cancelled && it.date in p }
    return Summary(
        sales = sold.sumOf { it.total },
        productCost = lines.filter { it.productId != null }.sumOf { it.qty * it.cost },
        serviceCost = lines.filter { it.productId == null }.sumOf { it.qty * it.cost },
        expenses = spent.filter { !it.withdrawal }.sumOf { it.amount },
        withdrawals = spent.filter { it.withdrawal }.sumOf { it.amount },
        received = money.filter { it.direction == "IN" }.sumOf { it.amount },
        paidOut = money.filter { it.direction == "OUT" }.sumOf { it.amount },
    )
}

fun kindsOf(partyType: String) = if (partyType == "C") listOf("S", "OS") else listOf("P", "OP")

fun Snapshot.invoicesOf(partyId: Long) = invoices.filter { it.partyId == partyId && !it.cancelled }
fun Snapshot.totalDue(partyType: String) =
    invoices.filter { it.kind in kindsOf(partyType) && !it.cancelled }.sumOf { it.due }

/** A report cell is text, or money in paisa (Long). */
data class Report(
    val title: String,
    val header: List<String>,
    val rows: List<List<Any>>,
    val totals: List<Pair<String, Long>>,
)

fun cellText(c: Any): String = if (c is Long) Money.format(c) else c.toString()

enum class ReportType(val label: String, val dated: Boolean) {
    DAILY("দৈনিক রিপোর্ট", true), MONTHLY("মাসিক রিপোর্ট", true), YEARLY("বার্ষিক রিপোর্ট", true),
    SALES("বিক্রয় রিপোর্ট", true), EXPENSE("খরচ রিপোর্ট", true), PROFIT("লাভ-ক্ষতি", true),
    DUE("কাস্টমার বাকি", false), SUPPLIER_DUE("সাপ্লায়ার বাকি", false), STOCK("স্টক রিপোর্ট", false),
}

fun Snapshot.report(type: ReportType, p: Period): Report {
    val title = type.label + if (type.dated) " (${p.label})" else " (${Dates.show(Dates.today())})"
    return when (type) {
        ReportType.DAILY, ReportType.MONTHLY, ReportType.YEARLY, ReportType.PROFIT -> {
            val s = summary(p)
            Report(title, listOf("বিবরণ", "টাকা"), listOf(
                listOf("মোট বিক্রয়", s.sales),
                listOf("পণ্যের ক্রয়মূল্য", s.productCost),
                listOf("সেবার খরচ", s.serviceCost),
                listOf("মোট লাভ (খরচের আগে)", s.grossProfit),
                listOf("দোকানের খরচ", s.expenses),
                listOf("নিট লাভ / ক্ষতি", s.netProfit),
                listOf("আয় (নগদ জমা)", s.received),
                listOf("সাপ্লায়ারকে পরিশোধ", s.paidOut),
                listOf("ব্যক্তিগত উত্তোলন", s.withdrawals),
            ), emptyList())
        }
        ReportType.SALES -> {
            val list = invoices.filter { it.kind == "S" && !it.cancelled && it.date in p }.sortedBy { it.date }
            Report(title, listOf("তারিখ", "মেমো / কাস্টমার", "মোট", "বাকি"),
                list.map { listOf(Dates.show(it.date), "${invoiceNo(it.id)} ${it.partyName}", it.total, it.due) },
                listOf("মোট বিক্রয়" to list.sumOf { it.total }, "মোট বাকি" to list.sumOf { it.due }))
        }
        ReportType.EXPENSE -> {
            val list = expenses.filter { !it.cancelled && it.date in p }.sortedBy { it.date }
            Report(title, listOf("তারিখ", "খাত", "বিবরণ", "টাকা"),
                list.map { listOf(Dates.show(it.date), it.category, it.note, it.amount) },
                listOf("দোকানের খরচ" to list.filter { !it.withdrawal }.sumOf { it.amount },
                    "ব্যক্তিগত উত্তোলন" to list.filter { it.withdrawal }.sumOf { it.amount }))
        }
        ReportType.DUE, ReportType.SUPPLIER_DUE -> {
            val t = if (type == ReportType.DUE) "C" else "S"
            val rows = parties.filter { it.type == t }
                .map { it to invoicesOf(it.id).sumOf { i -> i.due } }
                .filter { it.second > 0 }.sortedByDescending { it.second }
            Report(title, listOf("নাম", "ফোন", "বাকি"), rows.map { listOf(it.first.name, it.first.phone, it.second) },
                listOf("মোট বাকি" to rows.sumOf { it.second }))
        }
        ReportType.STOCK -> Report(title, listOf("পণ্য", "স্টক", "ক্রয় দর", "স্টক মূল্য"),
            products.sortedBy { it.name }.map { listOf(it.name, it.stock.toString(), it.buyPrice, it.stock * it.buyPrice) },
            listOf("মোট স্টক মূল্য" to products.sumOf { it.stock * it.buyPrice }))
    }
}

fun invoiceNo(id: Long) = "RCE-" + id.toString().padStart(5, '0')
