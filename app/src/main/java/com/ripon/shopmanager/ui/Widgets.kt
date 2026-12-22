package com.ripon.shopmanager.ui

import android.app.DatePickerDialog
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ripon.shopmanager.core.Dates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate

private val Light = lightColorScheme(
    primary = Color(0xFF1B7F4B), onPrimary = Color.White,
    primaryContainer = Color(0xFFD5F2E0), onPrimaryContainer = Color(0xFF00391C),
    secondaryContainer = Color(0xFFD5F2E0), onSecondaryContainer = Color(0xFF00391C),
    background = Color(0xFFF7FBF8), surface = Color(0xFFF7FBF8),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF7DD9A3), onPrimary = Color(0xFF00391C),
    primaryContainer = Color(0xFF00522C), onPrimaryContainer = Color(0xFFD5F2E0),
    secondaryContainer = Color(0xFF00522C), onSecondaryContainer = Color(0xFFD5F2E0),
)

/** mode: 0 = follow phone, 1 = light, 2 = dark */
@Composable
fun ShopTheme(mode: Int, content: @Composable () -> Unit) {
    val dark = mode == 2 || (mode == 0 && isSystemInDarkTheme())
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}

fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

/** Runs a write and shows a Bangla message if it is rejected. */
fun CoroutineScope.attempt(context: Context, onDone: () -> Unit = {}, onFinally: () -> Unit = {}, block: suspend () -> Unit) {
    launch {
        try {
            block()
            onDone()
        } catch (e: IllegalArgumentException) {
            toast(context, e.message ?: "তথ্য সঠিক নয়")
        } catch (e: Exception) {
            toast(context, "কাজটি করা যায়নি: ${e.message}")
        } finally {
            onFinally()
        }
    }
}

@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
    content = content,
)

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, number: Boolean = false) = OutlinedTextField(
    value = value,
    onValueChange = onChange,
    label = { Text(label) },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text),
    modifier = Modifier.fillMaxWidth(),
)

@Composable
fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().height(54.dp), enabled = enabled) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }

@Composable
fun OutButton(text: String, onClick: () -> Unit) =
    OutlinedButton(onClick, Modifier.fillMaxWidth().height(50.dp)) { Text(text) }

@Composable
fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

@Composable
fun RowCard(title: String, subtitle: String = "", value: String = "", onClick: (() -> Unit)? = null) {
    val base = Modifier.fillMaxWidth()
    Card(if (onClick != null) base.clickable(onClick = onClick) else base) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            }
            if (value.isNotEmpty()) Text(value, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun Choice(label: String, options: List<String>, selected: String, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutButton("$label: $selected  ▼") { open = true }
        DropdownMenu(open, { open = false }) {
            options.forEachIndexed { i, o -> DropdownMenuItem({ Text(o) }, { open = false; onPick(i) }) }
        }
    }
}

@Composable
fun DateButton(date: String, onPick: (String) -> Unit) {
    val context = LocalContext.current
    OutButton("তারিখ: ${Dates.show(date)}") {
        val d = LocalDate.parse(date)
        val dialog = DatePickerDialog(context, { _, y, m, day -> onPick(LocalDate.of(y, m + 1, day).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth)
        dialog.datePicker.maxDate = System.currentTimeMillis()
        dialog.show()
    }
}

@Composable
fun Popup(title: String, ok: String, onDismiss: () -> Unit, onOk: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) },
        confirmButton = { Button(onOk) { Text(ok) } },
        dismissButton = { TextButton(onDismiss) { Text("বন্ধ") } },
    )
