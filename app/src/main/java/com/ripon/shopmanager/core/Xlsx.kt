package com.ripon.shopmanager.core

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Minimal .xlsx writer (one sheet), so no large library is needed. */
object Xlsx {
    private fun esc(s: String) = s.filter { it >= ' ' || it == '\n' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun write(r: Report, out: OutputStream) {
        val rows = mutableListOf<List<Any>>(listOf(SHOP_NAME), listOf(r.title), r.header)
        rows.addAll(r.rows)
        r.totals.forEach { rows.add(listOf(it.first, it.second)) }
        val sheet = rows.joinToString("") { row ->
            "<row>" + row.joinToString("") { c ->
                if (c is Long) "<c><v>${Money.plain(c)}</v></c>"
                else "<c t=\"inlineStr\"><is><t>${esc(c.toString())}</t></is></c>"
            } + "</row>"
        }
        val head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        val pkg = "http://schemas.openxmlformats.org/package/2006"
        val doc = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val ct = "application/vnd.openxmlformats-officedocument.spreadsheetml"
        ZipOutputStream(out).use { z ->
            fun put(name: String, body: String) {
                z.putNextEntry(ZipEntry(name))
                z.write((head + body).toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
            put("[Content_Types].xml", "<Types xmlns=\"$pkg/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/xl/workbook.xml\" ContentType=\"$ct.sheet.main+xml\"/>" +
                "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"$ct.worksheet+xml\"/></Types>")
            put("_rels/.rels", "<Relationships xmlns=\"$pkg/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"$doc/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
            put("xl/workbook.xml", "<workbook xmlns=\"$main\" xmlns:r=\"$doc\">" +
                "<sheets><sheet name=\"Report\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>")
            put("xl/_rels/workbook.xml.rels", "<Relationships xmlns=\"$pkg/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"$doc/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>")
            put("xl/worksheets/sheet1.xml", "<worksheet xmlns=\"$main\">" +
                "<cols><col min=\"1\" max=\"4\" width=\"24\" customWidth=\"1\"/></cols><sheetData>$sheet</sheetData></worksheet>")
        }
    }
}
