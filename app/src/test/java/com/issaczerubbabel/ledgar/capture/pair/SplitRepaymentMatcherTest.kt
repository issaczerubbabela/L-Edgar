package com.issaczerubbabel.ledgar.capture.pair

import com.issaczerubbabel.ledgar.data.local.entity.CapturedTransaction
import com.issaczerubbabel.ledgar.data.local.entity.ExpenseRecord
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitRecord
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitShareRecord
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitWithShares
import com.issaczerubbabel.ledgar.data.repository.ActiveSplitItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class SplitRepaymentMatcherTest {

    private val zone = ZoneOffset.UTC

    private fun creditCapture(amount: Double, date: String, merchantRaw: String?, merchantNorm: String? = null) =
        CapturedTransaction(
            id = 10L,
            sources = "UPI_APP",
            sender = "Google Pay",
            rawText = "$merchantRaw paid you ₹$amount",
            rawHash = "hash-$amount-$merchantRaw",
            capturedAt = LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli(),
            txnTime = LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli(),
            amount = amount,
            direction = "CREDIT",
            channel = "UPI",
            merchantRaw = merchantRaw,
            merchantNorm = merchantNorm ?: merchantRaw?.uppercase()
        )

    private fun splitItem(
        expenseId: Long,
        date: String,
        description: String,
        shares: List<TransactionSplitShareRecord>
    ): ActiveSplitItem {
        val tx = ExpenseRecord(
            id = expenseId,
            date = date,
            type = "Expense",
            category = "Food & Snacks",
            description = description,
            amount = 1200.0,
            remarks = ""
        )
        val split = TransactionSplitRecord(
            id = expenseId * 10,
            expenseId = expenseId,
            totalPaidPaise = 120000L,
            selfSharePaise = 30000L
        )
        return ActiveSplitItem(TransactionSplitWithShares(split, shares), tx)
    }

    @Test
    fun matchesCreditByAmountAndPrefersNameMatch() {
        val dinner = splitItem(
            expenseId = 1L,
            date = "2026-11-10",
            description = "Dinner",
            shares = listOf(
                TransactionSplitShareRecord(id = 101L, splitId = 10L, personName = "Alice", sharePaise = 30000L, displayOrder = 0),
                TransactionSplitShareRecord(id = 102L, splitId = 10L, personName = "Bob", sharePaise = 30000L, displayOrder = 1)
            )
        )
        val capture = creditCapture(amount = 300.0, date = "2026-11-11", merchantRaw = "BOB KUMAR", merchantNorm = "BOB KUMAR")

        val match = SplitRepaymentMatcher.bestMatch(capture, listOf(dinner), zone)
        assertNotNull(match)
        assertEquals(102L, match!!.shareId)
        assertEquals("Bob", match.personName)
        assertTrue(match.nameMatched)
    }

    @Test
    fun ignoresDebitsAndAlreadyPaidShares() {
        val dinner = splitItem(
            expenseId = 1L,
            date = "2026-11-10",
            description = "Dinner",
            shares = listOf(
                TransactionSplitShareRecord(id = 101L, splitId = 10L, personName = "Alice", sharePaise = 30000L, paidPaise = 30000L)
            )
        )
        assertNull(SplitRepaymentMatcher.bestMatch(creditCapture(300.0, "2026-11-11", "ALICE"), listOf(dinner), zone))

        val unpaid = splitItem(
            expenseId = 2L,
            date = "2026-11-10",
            description = "Dinner",
            shares = listOf(TransactionSplitShareRecord(id = 201L, splitId = 20L, personName = "Alice", sharePaise = 30000L))
        )
        val debit = creditCapture(300.0, "2026-11-11", "ALICE").copy(direction = "DEBIT")
        assertNull(SplitRepaymentMatcher.bestMatch(debit, listOf(unpaid), zone))
    }

    @Test
    fun ignoresCapturesOutsideDateWindow() {
        val dinner = splitItem(
            expenseId = 1L,
            date = "2026-11-10",
            description = "Dinner",
            shares = listOf(TransactionSplitShareRecord(id = 101L, splitId = 10L, personName = "Alice", sharePaise = 30000L))
        )
        assertNull(SplitRepaymentMatcher.bestMatch(creditCapture(300.0, "2026-11-05", "ALICE"), listOf(dinner), zone))
        assertNull(SplitRepaymentMatcher.bestMatch(creditCapture(300.0, "2027-02-01", "ALICE"), listOf(dinner), zone))
    }
}
