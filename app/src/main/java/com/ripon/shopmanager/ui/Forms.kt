package com.ripon.shopmanager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.ripon.shopmanager.core.*
import com.ripon.shopmanager.data.*
import java.util.UUID

private val services = listOf(
    "ফটোকপি", "প্রিন্ট", "স্ক্যান", "ল্যামিনেটিং", "ফটোগ্রাফি", "পাসপোর্ট সাইজ ছবি",
    "ছবি এডিটিং", "মোবাইল সার্ভিসিং", "অনলাইন আবেদন", "অন্যান্য সেবা",
)

/** kind "S" = sale, "P" = purchase */
@Composable
fun InvoiceForm(repo: Repo, data: Snapshot, kind: String, onSaved: (Long) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sale = kind == "S"
    val partyType = if (sale) "C" else "S"
    val token = remember { UUID.randomUUID().toString() }
    var saving by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(Dates.today()) }
    val lines = remember { mutableStateListOf<Line>() }
    var discount by remember { mutableStateOf("") }
    var paid by remember { mutableStateOf("") }
    var addProduct by remember { mutableStateOf(false) }
    var addService by remember { mutableStateOf(false) }

    val sub = lines.sumOf { it.qty * it.price }
    val off = Money.parse(discount)
    val got = Money.parse(paid)
    val total = sub - (off ?: 0)

    Page {
        DateButton(date) { date = it }
        Heading(if (sale) "কাস্টমার (নগদ হলে ফাঁকা রাখতে পারেন)" else "সাপ্লায়ার")
        val known = data.parties.filter { it.type == partyType }
        if (known.isNotEmpty()) {
            Choice("পুরনো তালিকা থেকে", known.map { "${it.name} ${it.phone}" }, name.ifEmpty { "বাছাই করুন" }) {
                name = known[it].name
                phone = known[it].phone
            }
        }
        Field("নাম", name, { name = it })
        Field("ফোন নম্বর", phone, { phone = it })

        Heading("আইটেম")
        lines.forEachIndexed { i, l ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { RowCard(l.name, "${l.qty} × ${Money.format(l.price)}", Money.format(l.qty * l.price)) }
                IconButton({ lines.removeAt(i) }) { Icon(Icons.Default.Delete, "মুছুন") }
            }
        }
        OutButton("+ পণ্য যোগ করুন") { addProduct = true }
        if (sale) OutButton("+ সেবা যোগ করুন") { addService = true }

        if (sale) Field("ছাড় (৳)", discount, { discount = it }, number = true)
        RowCard("সর্বমোট", value = Money.format(total))
        Field(if (sale) "জমা / পরিশোধ (৳)" else "পরিশোধ (৳)", paid, { paid = it }, number = true)
        OutButton("পুরো টাকা পরিশোধ") { paid = Money.plain(maxOf(0L, total)) }
        RowCard("বাকি", value = Money.format(total - (got ?: 0)))
        BigButton(if (sale) "বিক্রয় সংরক্ষণ করুন" else "ক্রয় সংরক্ষণ করুন", enabled = !saving && lines.isNotEmpty()) {
            if (off == null || got == null) return@BigButton toast(context, "টাকার অঙ্ক সঠিক নয়")
            saving = true
            var id = 0L
            scope.attempt(context, onDone = { onSaved(id) }, onFinally = { saving = false }) {
                id = repo.saveInvoice(token, kind, Party(type = partyType, name = name, phone = phone), date, lines.toList(), off, got)
            }
        }
    }

    if (addProduct) {
        var search by remember { mutableStateOf("") }
        var picked by remember { mutableStateOf<Product?>(null) }
        var qty by remember { mutableStateOf("1") }
        var price by remember { mutableStateOf("") }
        Popup("পণ্য যোগ", "যোগ করুন", { addProduct = false }, {
            val p = picked
            val q = Money.quantity(qty)
            val pr = Money.parse(price)
            if (p == null || q == null || q == 0 || pr == null || price.isBlank()) {
                toast(context, "পণ্য, পরিমাণ ও দর দিন")
            } else if (sale && lines.filter { it.productId == p.id }.sumOf { it.qty } + q > p.stock) {
                toast(context, "স্টকে আছে ${p.stock}টি")
            } else {
                lines.add(Line(p.id, p.name, q, pr, 0))
                addProduct = false
            }
        }) {
            val p = picked
            if (p == null) {
                if (data.products.isEmpty()) Text("আগে ‘আরও → পণ্য ও স্টক’ থেকে পণ্য যোগ করুন।")
                Field("পণ্য খুঁজুন", search, { search = it })
                data.products.filter { it.name.contains(search, ignoreCase = true) }.take(30).forEach {
                    RowCard(it.name, "স্টক ${it.stock}", Money.format(if (sale) it.sellPrice else it.buyPrice)) {
                        picked = it
                        price = Money.plain(if (sale) it.sellPrice else it.buyPrice)
                    }
                }
            } else {
                Heading(p.name)
                Field("পরিমাণ", qty, { qty = it }, number = true)
                Field("প্রতিটির দর (৳)", price, { price = it }, number = true)
            }
        }
    }

    if (addService) {
        var service by remember { mutableStateOf(services[0]) }
        var detail by remember { mutableStateOf("") }
        var qty by remember { mutableStateOf("1") }
        var price by remember { mutableStateOf("") }
        var cost by remember { mutableStateOf("") }
        Popup("সেবা যোগ", "যোগ করুন", { addService = false }, {
            val q = Money.quantity(qty)
            val pr = Money.parse(price)
            val c = Money.parse(cost)
            if (q == null || q == 0 || pr == null || price.isBlank() || c == null) {
                toast(context, "পরিমাণ ও দর দিন")
            } else {
                val label = if (detail.isBlank()) service else "$service - ${detail.trim()}"
                lines.add(Line(null, label, q, pr, c))
                addService = false
            }
        }) {
            Choice("সেবা", services, service) { service = services[it] }
            Field("বিবরণ (ঐচ্ছিক)", detail, { detail = it })
            Field("পরিমাণ", qty, { qty = it }, number = true)
            Field("প্রতিটির দর (৳)", price, { price = it }, number = true)
            Field("প্রতিটিতে আপনার খরচ (কাগজ, কালি ইত্যাদি)", cost, { cost = it }, number = true)
        }
    }
}
