package com.ripon.shopmanager.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Callable

object Backup {
    private const val APP = "ripon-shop-manager"
    private val tables = listOf("parties", "products", "invoices", "items", "payments", "expenses")

    fun export(db: ShopDb): String = db.runInTransaction(Callable<String> {
        val root = JSONObject().put("app", APP).put("version", 1)
        for (t in tables) {
            val rows = JSONArray()
            db.query("SELECT * FROM $t", null).use { c ->
                while (c.moveToNext()) {
                    val o = JSONObject()
                    for (i in 0 until c.columnCount) {
                        o.put(
                            c.getColumnName(i),
                            when (c.getType(i)) {
                                Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                                Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                                else -> c.getString(i)
                            },
                        )
                    }
                    rows.put(o)
                }
            }
            root.put(t, rows)
        }
        root.toString()
    })

    /** Replaces all data. If anything is wrong the old data stays untouched. */
    fun restore(db: ShopDb, text: String) {
        val root = JSONObject(text)
        require(root.optString("app") == APP && root.optInt("version") == 1) { "এটি সঠিক ব্যাকআপ ফাইল নয়" }
        db.runInTransaction(Runnable {
            val w = db.openHelper.writableDatabase
            for (t in tables) {
                w.execSQL("DELETE FROM $t")
                val rows = root.getJSONArray(t)
                for (r in 0 until rows.length()) {
                    val o = rows.getJSONObject(r)
                    val v = ContentValues()
                    for (k in o.keys()) {
                        when (val x = o.get(k)) {
                            JSONObject.NULL -> v.putNull(k)
                            is Number -> v.put(k, x.toLong())
                            else -> v.put(k, x.toString())
                        }
                    }
                    w.insert(t, SQLiteDatabase.CONFLICT_ABORT, v)
                }
            }
        })
    }
}
