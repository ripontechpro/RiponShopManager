package com.ripon.shopmanager

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import com.ripon.shopmanager.data.Repo
import com.ripon.shopmanager.data.ShopDb
import com.ripon.shopmanager.core.Snapshot
import com.ripon.shopmanager.ui.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = Repo(ShopDb.get(this))
        val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        setContent {
            var theme by remember { mutableStateOf(prefs.getInt("theme", 0)) }
            ShopTheme(theme) {
                App(repo, theme) {
                    theme = (theme + 1) % 3
                    prefs.edit().putInt("theme", theme).apply()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun App(repo: Repo, theme: Int, nextTheme: () -> Unit) {
    val snapshot = remember { repo.snapshot }
    val data by snapshot.collectAsState(initial = Snapshot())
    val stack = rememberSaveable(
        saver = listSaver<SnapshotStateList<Screen>, String>(
            save = { list -> list.map { it.key() } },
            restore = { keys -> keys.map(::screenOf).toMutableStateList() },
        ),
    ) { mutableStateListOf<Screen>(Screen.Home) }
    val screen = stack.last()
    val go: (Screen) -> Unit = { stack.add(it) }
    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    BackHandler(stack.size > 1) { back() }

    val tabs = listOf(
        Triple(Screen.Home, "হোম", Icons.Default.Home),
        Triple(Screen.Sales, "বিক্রয়", Icons.Default.ShoppingCart),
        Triple(Screen.Customers, "কাস্টমার", Icons.Default.Person),
        Triple(Screen.Reports, "রিপোর্ট", Icons.Default.Info),
        Triple(Screen.More, "আরও", Icons.Default.Menu),
    )
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(screen.title) },
                navigationIcon = {
                    if (stack.size > 1) IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "ফিরে যান") }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEach { (target, label, icon) ->
                    NavigationBarItem(
                        selected = stack.getOrElse(1) { Screen.Home } == target,
                        onClick = {
                            while (stack.size > 1) stack.removeAt(stack.lastIndex)
                            if (target != Screen.Home) stack.add(target)
                        },
                        icon = { Icon(icon, null) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
            key(stack.size, screen) {
                when (screen) {
                    Screen.Home -> Dashboard(data, go)
                    Screen.Sales -> InvoiceList(data, "S", go)
                    Screen.Purchases -> InvoiceList(data, "P", go)
                    is Screen.NewInvoice -> InvoiceForm(repo, data, screen.kind) { id ->
                        back()
                        go(Screen.Memo(id))
                    }
                    is Screen.Memo -> Memo(repo, data, screen.id)
                    Screen.Customers -> PartyList(repo, data, "C", go)
                    Screen.Suppliers -> PartyList(repo, data, "S", go)
                    is Screen.PartyDetail -> PartyDetail(repo, data, screen.id, go)
                    Screen.Products -> Products(repo, data)
                    Screen.Expenses -> Expenses(repo, data)
                    Screen.Reports -> Reports(data)
                    Screen.BackupRestore -> BackupScreen()
                    Screen.More -> Page {
                        BigButton("পণ্য ও স্টক") { go(Screen.Products) }
                        BigButton("পণ্য ক্রয়") { go(Screen.Purchases) }
                        BigButton("সাপ্লায়ার") { go(Screen.Suppliers) }
                        BigButton("খরচ ও উত্তোলন") { go(Screen.Expenses) }
                        BigButton("ব্যাকআপ ও রিস্টোর") { go(Screen.BackupRestore) }
                        OutButton("থিম: " + listOf("ফোন অনুযায়ী", "লাইট", "ডার্ক")[theme]) { nextTheme() }
                    }
                }
            }
        }
    }
}
