package com.issaczerubbabel.ledgar.data.bucket

import com.issaczerubbabel.ledgar.data.local.entity.BucketCategory
import com.issaczerubbabel.ledgar.data.local.entity.BudgetBucket
import com.issaczerubbabel.ledgar.data.local.entity.BudgetCycle
import com.issaczerubbabel.ledgar.data.local.entity.ExpenseRecord
import com.issaczerubbabel.ledgar.data.repository.PendingSplitInfo
import com.issaczerubbabel.ledgar.ledger.Ledger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CycleSummaryBuilderSplitTest {

    @Test
    fun rollsUpPendingSplitAmountsAcrossCategoryBucketAndCycle() {
        val cycle = BudgetCycle(id = 1L, startDate = "2026-11-01", endDate = "2026-11-30", spendableAmount = 20000.0)
        val foodBucket = BudgetBucket(id = 10L, cycleId = 1L, name = "Dining", colorIndex = 0, allocatedAmount = 3000.0)
        val routing = listOf(BucketCategory(id = 1L, cycleId = 1L, bucketId = 10L, category = "Food & Snacks"))
        val records = listOf(
            ExpenseRecord(id = 1L, date = "2026-11-10", type = "Expense", category = "Food & Snacks", description = "Group dinner", amount = 1200.0, remarks = ""),
            ExpenseRecord(id = 2L, date = "2026-11-11", type = "Expense", category = "Food & Snacks", description = "Coffee", amount = 200.0, remarks = "")
        )

        val summary = CycleSummaryBuilder.build(
            cycle = cycle,
            buckets = listOf(foodBucket),
            assignments = routing,
            records = records,
            today = LocalDate.of(2026, 11, 15),
            pendingSplits = mapOf(1L to 900.0)
        )

        assertEquals(1400.0, summary.totalSpent, 0.001)
        assertEquals(900.0, summary.pendingSplit, 0.001)
        assertEquals(1400.0, summary.buckets.single().spent, 0.001)
        assertEquals(900.0, summary.buckets.single().pendingSplit, 0.001)
        assertEquals(900.0, summary.buckets.single().categories.single().pendingSplit, 0.001)

        // Once settled, ExpenseRecord.amount drops to ₹300 and pendingSplits is empty.
        val settledSummary = CycleSummaryBuilder.build(
            cycle = cycle,
            buckets = listOf(foodBucket),
            assignments = routing,
            records = listOf(records[0].copy(amount = 300.0), records[1]),
            today = LocalDate.of(2026, 11, 15),
            pendingSplits = emptyMap()
        )
        assertEquals(500.0, settledSummary.totalSpent, 0.001)
        assertEquals(0.0, settledSummary.pendingSplit, 0.001)
    }

    @Test
    fun ledgerRowCarriesPendingSplitBadgeAndSpokenLabel() {
        val tx = ExpenseRecord(
            id = 7L,
            date = "2026-11-10",
            type = "Expense",
            category = "Food & Snacks",
            description = "Group dinner",
            amount = 900.0,
            remarks = ""
        )
        val pending = mapOf(
            7L to PendingSplitInfo(
                expenseId = 7L,
                totalPaidPaise = 120000L,
                selfSharePaise = 30000L,
                pendingPaise = 60000L,
                unpaidCount = 2,
                totalParticipants = 3
            )
        )
        val month = Ledger.build(
            transactions = listOf(tx),
            accounts = emptyList(),
            month = YearMonth.of(2026, 11),
            today = LocalDate.of(2026, 11, 15),
            pendingSplits = pending
        )
        val row = month.days.single().rows.single()
        assertEquals("₹600 owed · ₹300 yours", row.pendingSplitLabel)
        assertTrue(row.spokenLabel.contains("₹600 owed"))
    }
}
