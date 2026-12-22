package com.ripon.shopmanager

import com.ripon.shopmanager.core.*
import com.ripon.shopmanager.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class LogicTest {
    private fun inv(id: Long, kind: String, total: Long, paid: Long, date: String = "2026-12-22", cancelled: Boolean = false, party: Long = 1) =
        Invoice(id, "t$id", kind, party, "x", date, total, 0, total, paid, cancelled)

    private fun rejects(block: () -> Unit) {
        try { block() } catch (e: IllegalArgumentException) { return }
        fail("should have been rejected")
    }

    @Test fun moneyParsing() {
        assertEquals(12550L, Money.parse("125.50"))
        assertEquals(12550L, Money.parse("১২৫.৫"))
        assertEquals(10000000L, Money.parse("1,00,000"))
        assertEquals(0L, Money.parse(""))
        assertNull(Money.parse("-5"))
        assertNull(Money.parse("1.234"))
        assertNull(Money.parse("abc"))
        assertNull(Money.parse("9999999999"))
    }

    @Test fun moneyFormat() {
        assertEquals("৳0", Money.format(0))
        assertEquals("৳999", Money.format(99900))
        assertEquals("৳12,34,567.05", Money.format(123456705))
        assertEquals("-৳1,000", Money.format(-100000))
        assertEquals("125.5", Money.plain(12550))
        assertEquals("100", Money.plain(10000))
        assertEquals("22-12-2026", Dates.show("2026-12-22"))
    }

    @Test fun invoiceTotals() {
        val t = Calc.totals(listOf(Line(1, "a", 3, 10000, 0), Line(null, "b", 2, 500, 100)), 1000, 20000)
        assertEquals(31000L, t.subtotal)
        assertEquals(30000L, t.total)
        assertEquals(10000L, t.due)
        val one = listOf(Line(null, "a", 1, 100, 0))
        rejects { Calc.totals(emptyList(), 0, 0) }
        rejects { Calc.totals(one, 101, 0) }
        rejects { Calc.totals(one, 0, 101) }
        rejects { Calc.totals(listOf(Line(null, "a", 0, 100, 0)), 0, 0) }
    }

    @Test fun averageCost() {
        assertEquals(11000L, Calc.addCost(10, 10000, 10, 12000))
        assertEquals(12000L, Calc.addCost(0, 10000, 5, 12000))
        assertEquals(10000L, Calc.removeCost(20, 11000, 10, 12000))
        assertEquals(11000L, Calc.removeCost(10, 11000, 10, 12000))
        assertEquals(15000L, Calc.removeCost(12, 15000, 10, 20000))
    }

    @Test fun dueCollectionOldestFirst() {
        val list = listOf(inv(2, "S", 5000, 0, "2026-12-02"), inv(1, "S", 3000, 1000, "2026-12-01"))
        val got = Calc.allocate(list, 2500)
        assertEquals(listOf(1L to 2000L, 2L to 500L), got.map { it.first.id to it.second })
        rejects { Calc.allocate(list, 7001) }
        rejects { Calc.allocate(list, 0) }
    }

    private val data = Snapshot(
        parties = listOf(Party(1, "C", "Karim", "01700000000"), Party(2, "S", "Dealer", "")),
        products = listOf(Product(1, "Cable", "x", 6000, 10000, 8)),
        invoices = listOf(
            inv(1, "S", 21000, 15000), inv(2, "S", 9999, 0, cancelled = true), inv(3, "OS", 4000, 0),
            inv(4, "P", 60000, 40000, party = 2), inv(5, "S", 1000, 1000, "2026-11-30"),
        ),
        items = listOf(
            Item(1, 1, 1, "Cable", 2, 10000, 6000), Item(2, 1, null, "Print", 10, 100, 30),
            Item(3, 2, 1, "Cable", 1, 9999, 6000),
        ),
        payments = listOf(
            Payment(1, "a", 1, 1, "IN", 15000, "2026-12-22"), Payment(2, "b", 4, 2, "OUT", 40000, "2026-12-22"),
            Payment(3, "c", 2, 1, "IN", 9999, "2026-12-22", true),
        ),
        expenses = listOf(
            Expense(1, "e1", "rent", "", 5000, "2026-12-22", false),
            Expense(2, "e2", "own", "", 7000, "2026-12-22", true),
            Expense(3, "e3", "rent", "", 800, "2026-12-22", false, true),
        ),
    )

    @Test fun profitAndDues() {
        val s = data.summary(Period.day(LocalDate.parse("2026-12-22")))
        assertEquals(21000L, s.sales)
        assertEquals(12000L, s.productCost)
        assertEquals(300L, s.serviceCost)
        assertEquals(8700L, s.grossProfit)
        assertEquals(5000L, s.expenses)
        assertEquals(7000L, s.withdrawals)
        assertEquals(3700L, s.netProfit)
        assertEquals(15000L, s.received)
        assertEquals(40000L, s.paidOut)
        assertEquals(10000L, data.totalDue("C"))
        assertEquals(20000L, data.totalDue("S"))
    }

    @Test fun periodsAndReports() {
        val d = LocalDate.parse("2026-12-22")
        assertEquals("2026-12-31", Period.month(d).to)
        assertEquals(21000L, data.summary(Period.month(d)).sales)
        assertEquals(22000L, data.summary(Period.year(d)).sales)
        for (t in ReportType.values()) {
            val r = data.report(t, Period.month(d))
            assertTrue(r.rows.all { it.size == r.header.size })
        }
        assertEquals(48000L, data.report(ReportType.STOCK, Period.day(d)).totals[0].second)
        assertEquals(10000L, data.report(ReportType.DUE, Period.day(d)).totals[0].second)
    }
}
