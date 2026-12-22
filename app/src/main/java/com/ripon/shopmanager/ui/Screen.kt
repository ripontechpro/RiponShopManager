package com.ripon.shopmanager.ui

sealed class Screen(val title: String) {
    /** Text form, so the open screen survives Android closing the app in the background. */
    fun key(): String = when (this) {
        is NewInvoice -> "new:$kind"
        is Memo -> "memo:$id"
        is PartyDetail -> "party:$id"
        Home -> "home"
        Sales -> "sales"
        Purchases -> "purchases"
        Customers -> "customers"
        Suppliers -> "suppliers"
        Products -> "products"
        Expenses -> "expenses"
        Reports -> "reports"
        More -> "more"
        BackupRestore -> "backup"
    }

    data object Home : Screen("Ripon Shop Manager")
    data object Sales : Screen("বিক্রয়")
    data object Purchases : Screen("পণ্য ক্রয়")
    data class NewInvoice(val kind: String) : Screen(if (kind == "S") "নতুন বিক্রয়" else "নতুন ক্রয়")
    data class Memo(val id: Long) : Screen("মেমো")
    data object Customers : Screen("কাস্টমার")
    data object Suppliers : Screen("সাপ্লায়ার")
    data class PartyDetail(val id: Long) : Screen("হিসাব")
    data object Products : Screen("পণ্য ও স্টক")
    data object Expenses : Screen("খরচ ও উত্তোলন")
    data object Reports : Screen("রিপোর্ট")
    data object More : Screen("আরও")
    data object BackupRestore : Screen("ব্যাকআপ ও রিস্টোর")
}

fun screenOf(key: String): Screen {
    val arg = key.substringAfter(':', "")
    return when (key.substringBefore(':')) {
        "new" -> Screen.NewInvoice(arg)
        "memo" -> Screen.Memo(arg.toLong())
        "party" -> Screen.PartyDetail(arg.toLong())
        "sales" -> Screen.Sales
        "purchases" -> Screen.Purchases
        "customers" -> Screen.Customers
        "suppliers" -> Screen.Suppliers
        "products" -> Screen.Products
        "expenses" -> Screen.Expenses
        "reports" -> Screen.Reports
        "more" -> Screen.More
        "backup" -> Screen.BackupRestore
        else -> Screen.Home
    }
}
