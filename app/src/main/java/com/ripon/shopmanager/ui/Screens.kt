package com.ripon.shopmanager.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ripon.shopmanager.core.*
import com.ripon.shopmanager.data.*
import com.ripon.shopmanager.export.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID

private val categories = listOf(
    "কম্পিউটার এক্সেসরিজ", "মোবাইল এক্সেসরিজ", "চার্জার ও ডাটা কেবল", "LED বাল্ব ও লাইট", "বাল্ব হোল্ডার",
    "সুইচ ও সকেট", "প্লাগ ও তার", "মাল্টিপ্লাগ", "অন্যান্য পণ্য",
)
private val expenseTypes = listOf("দোকান ভাড়া", "বিদ্যুৎ বিল", "ইন্টারনেট বিল", "যাতায়াত", "মেরামত", "অন্যান্য খরচ", "ব্যক্তিগত উত্তোলন")

@Composable
fun Dashboard(data: Snapshot, go: (Screen) -> Unit) = Page {
    val today = LocalDate.now()
    val d = data.summary(Period.day(today))
    val m = data.summary(Period.month(today))
    Text(SHOP_NAME, style = MaterialTheme.typography.titleLarge)
    Text("আজ ${Dates.show(today.toString())}")
    BigButton("+ নতুন বিক্রয়") { go(Screen.NewInvoice("S")) }
    @Composable
    fun pair(a: String, av: Long, b: String, bv: Long) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(a to av, b to bv).forEach { (label, v) ->
            ElevatedCard(Modifier.weight(1f)) {
                Column(Modifier.padding(14.dp)) {
                    Text(label)
                    Text(Money.format(v), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    pair("আজকের বিক্রয়", d.sales, "আজকের আয় (নগদ জমা)", d.received)
    pair("আজকের খরচ", d.expenses, "আজকের লাভ", d.netProfit)
    pair("কাস্টমারের বাকি", data.totalDue("C"), "সাপ্লায়ারের বাকি", data.totalDue("S"))
    pair("এ মাসের আয়", m.received, "এ মাসের খরচ", m.expenses)
    val low = data.products.filter { it.stock <= it.lowStock }
    if (low.isNotEmpty()) {
        Heading("স্টক কম")
        low.take(10).forEach { RowCard(it.name, value = "${it.stock}টি") { go(Screen.Products) } }
    }
}

@Composable
fun InvoiceList(data: Snapshot, kind: String, go: (Screen) -> Unit) = Page {
    var search by remember { mutableStateOf("") }
    BigButton(if (kind == "S") "+ নতুন বিক্রয়" else "+ নতুন ক্রয়") { go(Screen.NewInvoice(kind)) }
    Field("নাম বা মেমো নম্বর দিয়ে খুঁজুন", search, { search = it })
    val list = data.invoices.filter {
        it.kind == kind && (it.partyName.contains(search, true) || invoiceNo(it.id).contains(search, true))
    }
    if (list.isEmpty()) Text("কোনো হিসাব নেই")
    list.take(200).forEach {
        val state = if (it.cancelled) "বাতিল" else if (it.due > 0) "বাকি ${Money.format(it.due)}" else "পরিশোধিত"
        RowCard(it.partyName, "${invoiceNo(it.id)} • ${Dates.show(it.date)} • $state", Money.format(it.total)) { go(Screen.Memo(it.id)) }
    }
}

@Composable
fun Memo(repo: Repo, data: Snapshot, id: Long) = Page {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    val inv = data.invoices.firstOrNull { it.id == id }
    if (inv == null) {
        Text("লোড হচ্ছে…")
        return@Page
    }
    val items = data.items.filter { it.invoiceId == id }
    val phone = data.parties.firstOrNull { it.id == inv.partyId }?.phone.orEmpty()
    Heading("${invoiceNo(inv.id)} • ${Dates.show(inv.date)}")
    Text(inv.partyName + " " + phone)
    if (inv.cancelled) Text("এই হিসাবটি বাতিল করা হয়েছে", color = MaterialTheme.colorScheme.error)
    items.forEach { RowCard(it.name, "${it.qty} × ${Money.format(it.price)}", Money.format(it.qty * it.price)) }
    RowCard("ছাড়", value = Money.format(inv.discount))
    RowCard("সর্বমোট", value = Money.format(inv.total))
    RowCard("পরিশোধ", value = Money.format(inv.paid))
    RowCard("বাকি", value = Money.format(inv.due))
    if (inv.kind.startsWith("O")) {
        Text("এটি আগের খাতার বাকি।")
    } else {
        BigButton("প্রিন্ট করুন") {
            scope.attempt(context) { printPdf(context, memoPdf(context, inv, items, phone)) }
        }
        OutButton("PDF শেয়ার করুন") {
            scope.attempt(context) { share(context, memoPdf(context, inv, items, phone), "application/pdf") }
        }
    }
    if (!inv.cancelled) TextButton({ confirm = true }) { Text("ভুল হিসাব বাতিল করুন", color = MaterialTheme.colorScheme.error) }
    if (confirm) Popup("বাতিল করবেন?", "হ্যাঁ, বাতিল", { confirm = false }, {
        confirm = false
        scope.attempt(context) { repo.cancelInvoice(inv.id) }
    }) { Text("স্টক আগের অবস্থায় ফিরবে এবং এই মেমোর সব জমা/পরিশোধ বাতিল হবে। টাকা ফেরত দিতে হলে দিন।") }
}

/** type "C" = customers, "S" = suppliers */
@Composable
fun PartyList(repo: Repo, data: Snapshot, type: String, go: (Screen) -> Unit) = Page {
    var search by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    BigButton(if (type == "C") "+ নতুন কাস্টমার" else "+ নতুন সাপ্লায়ার") { adding = true }
    Field("নাম বা ফোন দিয়ে খুঁজুন", search, { search = it })
    RowCard("মোট বাকি", value = Money.format(data.totalDue(type)))
    data.parties.filter { it.type == type && (it.name.contains(search, true) || it.phone.contains(search)) }.forEach { p ->
        val due = data.invoicesOf(p.id).sumOf { it.due }
        RowCard(p.name, p.phone, if (due > 0) "বাকি ${Money.format(due)}" else "") { go(Screen.PartyDetail(p.id)) }
    }
    if (adding) PartyEditor(repo, Party(type = type, name = "", phone = "")) { adding = false }
}

@Composable
private fun PartyEditor(repo: Repo, party: Party, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(party.name) }
    var phone by remember { mutableStateOf(party.phone) }
    Popup("নাম ও ফোন", "সংরক্ষণ", close, {
        scope.attempt(context, onDone = close) { repo.saveParty(party.copy(name = name.trim(), phone = phone.trim())) }
    }) {
        Field("নাম", name, { name = it })
        Field("ফোন", phone, { phone = it })
    }
}

@Composable
fun PartyDetail(repo: Repo, data: Snapshot, id: Long, go: (Screen) -> Unit) = Page {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var paying by remember { mutableStateOf(false) }
    var oldDue by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf<Payment?>(null) }
    val party = data.parties.firstOrNull { it.id == id } ?: return@Page
    val list = data.invoicesOf(id)
    val due = list.sumOf { it.due }
    Heading("${party.name} ${party.phone}")
    RowCard(if (party.type == "C") "মোট ক্রয় (পুরনো বাকিসহ)" else "মোট মাল নেওয়া (পুরনো বাকিসহ)", value = Money.format(list.sumOf { it.total }))
    RowCard("মোট পরিশোধ", value = Money.format(list.sumOf { it.paid }))
    RowCard("বাকি", value = Money.format(due))
    if (due > 0) BigButton(if (party.type == "C") "বাকি টাকা জমা নিন" else "বাকি পরিশোধ করুন") { paying = true }
    OutButton("আগের খাতার বাকি যোগ করুন") { oldDue = true }
    OutButton("নাম / ফোন সংশোধন") { editing = true }
    Heading("লেনদেন")
    list.forEach {
        val old = it.kind.startsWith("O")
        RowCard(if (old) "পুরনো বাকি" else invoiceNo(it.id), "${Dates.show(it.date)} • বাকি ${Money.format(it.due)}", Money.format(it.total)) { go(Screen.Memo(it.id)) }
    }
    Heading("টাকা জমা/পরিশোধের ইতিহাস")
    data.payments.filter { it.partyId == id && !it.cancelled }.forEach {
        RowCard(Dates.show(it.date), "মেমো ${invoiceNo(it.invoiceId)} • ভুল হলে চাপ দিন", Money.format(it.amount)) { wrong = it }
    }
    wrong?.let { pay ->
        Popup("এই জমা/পরিশোধ বাতিল করবেন?", "হ্যাঁ, বাতিল", { wrong = null }, {
            wrong = null
            scope.attempt(context) { repo.cancelPayment(pay.id) }
        }) { Text("${Money.format(pay.amount)} আবার বাকি হিসেবে যোগ হবে।") }
    }
    if (editing) PartyEditor(repo, party) { editing = false }
    if (paying || oldDue) {
        val token = remember { UUID.randomUUID().toString() }
        var amount by remember { mutableStateOf("") }
        var date by remember { mutableStateOf(Dates.today()) }
        var busy by remember { mutableStateOf(false) }
        val close = { paying = false; oldDue = false }
        Popup(if (paying) "টাকার পরিমাণ" else "আগের বাকি", "সংরক্ষণ", close, {
            val a = Money.parse(amount)
            if (a == null) toast(context, "টাকার অঙ্ক সঠিক নয়")
            else if (!busy) {
                busy = true
                scope.attempt(context, onDone = close, onFinally = { busy = false }) {
                    if (paying) repo.payDue(token, party, a, date) else repo.addOldDue(token, party, a)
                }
            }
        }) {
            Field("টাকা (৳)", amount, { amount = it }, number = true)
            if (paying) DateButton(date) { date = it }
        }
    }
}

@Composable
fun Products(repo: Repo, data: Snapshot) = Page {
    var search by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Product?>(null) }
    BigButton("+ নতুন পণ্য") { editing = Product(name = "", category = categories[0], buyPrice = 0, sellPrice = 0, stock = 0) }
    Field("পণ্য খুঁজুন", search, { search = it })
    data.products.filter { it.name.contains(search, true) || it.category.contains(search, true) }.forEach {
        RowCard(it.name, "${it.category} • ক্রয় ${Money.format(it.buyPrice)} • বিক্রয় ${Money.format(it.sellPrice)}", "${it.stock}টি") { editing = it }
    }
    editing?.let { p -> ProductEditor(repo, p) { editing = null } }
}

@Composable
private fun ProductEditor(repo: Repo, p: Product, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(p.name) }
    var category by remember { mutableStateOf(p.category) }
    var buy by remember { mutableStateOf(if (p.id == 0L) "" else Money.plain(p.buyPrice)) }
    var sell by remember { mutableStateOf(if (p.id == 0L) "" else Money.plain(p.sellPrice)) }
    var stock by remember { mutableStateOf(if (p.id == 0L) "" else p.stock.toString()) }
    var low by remember { mutableStateOf(p.lowStock.toString()) }
    Popup(if (p.id == 0L) "নতুন পণ্য" else "পণ্য সংশোধন", "সংরক্ষণ", close, {
        val b = Money.parse(buy)
        val s = Money.parse(sell)
        val q = Money.quantity(stock.ifBlank { "0" })
        val l = Money.quantity(low.ifBlank { "0" })
        if (b == null || s == null || q == null || l == null) toast(context, "সংখ্যা সঠিক নয়")
        else scope.attempt(context, onDone = close) {
            repo.saveProduct(p.copy(name = name.trim(), category = category, buyPrice = b, sellPrice = s, stock = q, lowStock = l))
        }
    }) {
        Field("পণ্যের নাম", name, { name = it })
        Choice("ধরন", categories, category) { category = categories[it] }
        Field("ক্রয় দর (৳)", buy, { buy = it }, number = true)
        Field("বিক্রয় দর (৳)", sell, { sell = it }, number = true)
        Field("বর্তমান স্টক", stock, { stock = it }, number = true)
        Field("স্টক কমের সতর্কতা", low, { low = it }, number = true)
        if (p.id != 0L) TextButton({ scope.attempt(context, onDone = close) { repo.deleteProduct(p) } }) {
            Text("পণ্য মুছুন", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
fun Expenses(repo: Repo, data: Snapshot) = Page {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf(UUID.randomUUID().toString()) }
    var type by remember { mutableStateOf(expenseTypes[0]) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(Dates.today()) }
    var saving by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Expense?>(null) }
    Choice("খাত", expenseTypes, type) { type = expenseTypes[it] }
    Field("টাকা (৳)", amount, { amount = it }, number = true)
    Field("বিবরণ (ঐচ্ছিক)", note, { note = it })
    DateButton(date) { date = it }
    BigButton("সংরক্ষণ করুন", enabled = !saving) {
        val a = Money.parse(amount) ?: return@BigButton toast(context, "টাকার অঙ্ক সঠিক নয়")
        saving = true
        scope.attempt(context, onDone = {
            amount = ""
            note = ""
            token = UUID.randomUUID().toString()
            toast(context, "সংরক্ষণ হয়েছে")
        }, onFinally = { saving = false }) {
            repo.addExpense(Expense(token = token, category = type, note = note.trim(), amount = a, date = date, withdrawal = type == expenseTypes.last()))
        }
    }
    Heading("সাম্প্রতিক")
    data.expenses.filter { !it.cancelled }.take(100).forEach {
        RowCard(it.category, "${Dates.show(it.date)} ${it.note}", Money.format(it.amount)) { removing = it }
    }
    removing?.let { e ->
        Popup("এই খরচটি বাতিল করবেন?", "বাতিল করুন", { removing = null }, {
            removing = null
            scope.attempt(context) { repo.cancelExpense(e.id) }
        }) { Text("${e.category}: ${Money.format(e.amount)}") }
    }
}

@Composable
fun Reports(data: Snapshot) = Page {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var type by remember { mutableStateOf(ReportType.DAILY) }
    var date by remember { mutableStateOf(Dates.today()) }
    var span by remember { mutableStateOf(1) }
    val spans = listOf("দিন", "মাস", "বছর")
    Choice("রিপোর্ট", ReportType.values().map { it.label }, type.label) { type = ReportType.values()[it] }
    val chooseSpan = type == ReportType.SALES || type == ReportType.EXPENSE || type == ReportType.PROFIT
    if (chooseSpan) Choice("সময়কাল", spans, spans[span]) { span = it }
    if (type.dated) DateButton(date) { date = it }
    val d = LocalDate.parse(date)
    val effective = when {
        type == ReportType.DAILY -> 0
        type == ReportType.MONTHLY -> 1
        type == ReportType.YEARLY -> 2
        else -> span
    }
    val period = when (effective) { 0 -> Period.day(d); 1 -> Period.month(d); else -> Period.year(d) }
    val report = data.report(type, period)
    Heading(report.title)
    report.rows.take(300).forEach { row ->
        RowCard(cellText(row.first()), row.drop(1).dropLast(1).joinToString(" • ") { cellText(it) }, cellText(row.last()))
    }
    if (report.rows.isEmpty()) Text("কোনো তথ্য নেই")
    report.totals.forEach { RowCard(it.first, value = Money.format(it.second)) }
    BigButton("PDF শেয়ার") { scope.attempt(context) { share(context, reportPdf(context, report), "application/pdf") } }
    OutButton("প্রিন্ট") { scope.attempt(context) { printPdf(context, reportPdf(context, report)) } }
    OutButton("Excel শেয়ার") {
        scope.attempt(context) {
            val file = shareFile(context, "report.xlsx")
            file.outputStream().use { Xlsx.write(report, it) }
            share(context, file, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
        }
    }
}

@Composable
fun BackupScreen() = Page {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { ShopDb.get(context) }
    var restoreFrom by remember { mutableStateOf<Uri?>(null) }
    val name = "ripon-backup-${Dates.show(Dates.today())}.json"
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.attempt(context, onDone = { toast(context, "ব্যাকআপ রাখা হয়েছে") }) {
            withContext(Dispatchers.IO) {
                val out = requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "ফাইল খোলা যায়নি" }
                out.use { it.write(Backup.export(db).toByteArray()) }
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreFrom = it }
    Text("ফোন হারালে বা নষ্ট হলে হিসাব ফিরে পেতে প্রতিদিন ব্যাকআপ রাখুন এবং Google Drive বা অন্য ফোনে পাঠিয়ে দিন।")
    BigButton("ফোনে ব্যাকআপ রাখুন") { save.launch(name) }
    OutButton("ব্যাকআপ শেয়ার করুন") {
        scope.attempt(context) {
            val file = withContext(Dispatchers.IO) { shareFile(context, name).also { it.writeText(Backup.export(db)) } }
            share(context, file, "application/json")
        }
    }
    OutButton("ব্যাকআপ থেকে ফিরিয়ে আনুন") { open.launch(arrayOf("*/*")) }
    restoreFrom?.let { uri ->
        Popup("সতর্কতা", "ফিরিয়ে আনুন", { restoreFrom = null }, {
            restoreFrom = null
            scope.attempt(context, onDone = { toast(context, "ব্যাকআপ ফিরিয়ে আনা হয়েছে") }) {
                withContext(Dispatchers.IO) {
                    val input = requireNotNull(context.contentResolver.openInputStream(uri)) { "ফাইল খোলা যায়নি" }
                    Backup.restore(db, input.use { it.reader().readText() })
                }
            }
        }) { Text("বর্তমান সব হিসাব মুছে ব্যাকআপের হিসাব বসবে।") }
    }
}
