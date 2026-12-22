package com.ripon.shopmanager.export

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.ripon.shopmanager.core.*
import com.ripon.shopmanager.data.Invoice
import com.ripon.shopmanager.data.Item
import java.io.File
import java.io.FileOutputStream

/** A4 pages. Android's own text engine shapes Bangla correctly. */
private class Pages {
    val doc = PdfDocument()
    private val width = 595
    private val height = 842
    private val margin = 36f
    private var number = 0
    private var page: PdfDocument.Page? = null
    private var y = 0f
    private val line = Paint().apply { color = 0xFFBBBBBB.toInt(); strokeWidth = 0.7f }

    private fun canvas(): Canvas = page!!.canvas

    private fun newPage() {
        page?.let { doc.finishPage(it) }
        number++
        page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, number).create())
        y = margin
    }

    private fun layout(text: String, w: Float, size: Float, bold: Boolean, align: Layout.Alignment): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = size
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, w.toInt()).setAlignment(align).build()
    }

    fun row(
        cells: List<String>, weights: List<Float>, size: Float = 11f, bold: Boolean = false,
        center: Boolean = false, rule: Boolean = false,
    ) {
        if (page == null) newPage()
        val full = width - 2 * margin
        val layouts = cells.mapIndexed { i, s ->
            val align = when {
                center -> Layout.Alignment.ALIGN_CENTER
                i == cells.lastIndex && i > 0 -> Layout.Alignment.ALIGN_OPPOSITE
                else -> Layout.Alignment.ALIGN_NORMAL
            }
            layout(s, full * weights[i] / weights.sum() - 4, size, bold, align)
        }
        val h = layouts.maxOf { it.height } + 5f
        if (y + h > height - margin) newPage()
        var x = margin
        layouts.forEachIndexed { i, l ->
            canvas().save()
            canvas().translate(x + 2, y + 2)
            l.draw(canvas())
            canvas().restore()
            x += full * weights[i] / weights.sum()
        }
        y += h
        if (rule) canvas().drawLine(margin, y, width - margin, y, line)
    }

    fun title(text: String, size: Float) = row(listOf(text), listOf(1f), size, bold = true, center = true)
    fun gap(h: Float = 10f) { y += h }

    fun save(file: File): File {
        page?.let { doc.finishPage(it) }
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }
}

fun shareFile(context: Context, name: String): File {
    val dir = File(context.cacheDir, "share")
    dir.mkdirs()
    return File(dir, name)
}

fun memoPdf(context: Context, inv: Invoice, items: List<Item>, phone: String): File {
    val p = Pages()
    p.title(SHOP_NAME, 19f)
    p.title(if (inv.kind == "S") "ক্যাশ মেমো" else "ক্রয় রসিদ", 14f)
    if (inv.cancelled) p.title("*** বাতিল ***", 16f)
    p.gap()
    p.row(listOf("মেমো নং: ${invoiceNo(inv.id)}", "তারিখ: ${Dates.show(inv.date)}"), listOf(1f, 1f))
    p.row(listOf((if (inv.kind == "S") "ক্রেতা: " else "সাপ্লায়ার: ") + inv.partyName, if (phone.isBlank()) "" else "ফোন: $phone"), listOf(1f, 1f), rule = true)
    val w = listOf(0.5f, 3.5f, 0.9f, 1.4f, 1.5f)
    p.row(listOf("নং", "পণ্য / সেবা", "পরিমাণ", "দর", "মোট"), w, bold = true, rule = true)
    items.forEachIndexed { i, it ->
        p.row(listOf("${i + 1}", it.name, "${it.qty}", Money.format(it.price), Money.format(it.qty * it.price)), w, rule = true)
    }
    p.gap()
    val t = listOf(3f, 2f, 1.5f)
    p.row(listOf("", "উপমোট", Money.format(inv.subtotal)), t)
    p.row(listOf("", "ছাড়", Money.format(inv.discount)), t)
    p.row(listOf("", "সর্বমোট", Money.format(inv.total)), t, bold = true)
    p.row(listOf("", "পরিশোধ", Money.format(inv.paid)), t)
    p.row(listOf("", "বাকি", Money.format(inv.due)), t, bold = true)
    p.gap(50f)
    p.row(listOf("ক্রেতার স্বাক্ষর", "বিক্রেতার স্বাক্ষর"), listOf(1f, 1f))
    p.gap()
    p.title("ধন্যবাদ, আবার আসবেন", 11f)
    return p.save(shareFile(context, "${invoiceNo(inv.id)}.pdf"))
}

fun reportPdf(context: Context, r: Report): File {
    val p = Pages()
    p.title(SHOP_NAME, 18f)
    p.title(r.title, 13f)
    p.gap()
    val w = r.header.indices.map { if (it == 1 && r.header.size > 2) 2f else 1.3f }
    p.row(r.header, w, bold = true, rule = true)
    r.rows.forEach { row -> p.row(row.map { cellText(it) }, w, rule = true) }
    p.gap()
    r.totals.forEach { p.row(listOf(it.first, Money.format(it.second)), listOf(2f, 1f), bold = true) }
    return p.save(shareFile(context, "report.pdf"))
}

fun share(context: Context, file: File, mime: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType(mime)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "শেয়ার করুন"))
}

/** [context] must be the Activity. */
fun printPdf(context: Context, file: File) {
    val manager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
    manager.print(file.name, object : PrintDocumentAdapter() {
        override fun onLayout(
            old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal?,
            callback: LayoutResultCallback, extras: Bundle?,
        ) {
            if (cancel?.isCanceled == true) return callback.onLayoutCancelled()
            val info = PrintDocumentInfo.Builder(file.name)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build()
            callback.onLayoutFinished(info, old != new)
        }

        override fun onWrite(
            pages: Array<out PageRange>, destination: ParcelFileDescriptor,
            cancel: CancellationSignal?, callback: WriteResultCallback,
        ) {
            try {
                file.inputStream().use { input ->
                    FileOutputStream(destination.fileDescriptor).use { input.copyTo(it) }
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message)
            }
        }
    }, null)
}
