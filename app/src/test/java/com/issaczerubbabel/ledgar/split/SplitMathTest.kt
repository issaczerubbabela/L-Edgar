package com.issaczerubbabel.ledgar.split

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitMathTest {

    @Test
    fun equalSplitDividesEvenlyAndSumsToTotal() {
        val draft = SplitMath.equalDraft(
            totalPaidPaise = 120000L,
            otherNames = listOf("Alice", "Bob", "Charlie"),
            includeSelf = true
        )
        assertNull(SplitMath.validate(draft))
        assertEquals(30000L, draft.selfSharePaise)
        assertEquals(listOf(30000L, 30000L, 30000L), draft.shares.map { it.sharePaise })
        assertEquals(90000L, draft.pendingPaise)
        assertEquals(120000L, draft.effectiveExpensePaise)
    }

    @Test
    fun equalSplitDistributesLeftoverPaiseExactly() {
        val draft = SplitMath.equalDraft(
            totalPaidPaise = 100000L,
            otherNames = listOf("Alice", "Bob"),
            includeSelf = true
        )
        assertNull(SplitMath.validate(draft))
        assertEquals(100000L, draft.selfSharePaise + draft.shares.sumOf { it.sharePaise })
        assertEquals(33334L, draft.selfSharePaise)
        assertEquals(listOf(33333L, 33333L), draft.shares.map { it.sharePaise })
    }

    @Test
    fun paidEntirelyForOthersHasZeroSelfShare() {
        val draft = SplitMath.equalDraft(
            totalPaidPaise = 60000L,
            otherNames = listOf("Alice", "Bob"),
            includeSelf = false
        )
        assertNull(SplitMath.validate(draft))
        assertEquals(0L, draft.selfSharePaise)
        assertEquals(listOf(30000L, 30000L), draft.shares.map { it.sharePaise })
        assertEquals(60000L, draft.pendingPaise)
    }

    @Test
    fun customSplitLocksTypedAmountsAndSplitsRemainder() {
        val result = SplitMath.customDraft(
            totalPaidPaise = 120000L,
            selfLockedPaise = null,
            others = listOf(
                CustomParticipantInput(personName = "Alice", lockedPaise = 60000L),
                CustomParticipantInput(personName = "Bob", lockedPaise = null)
            ),
            includeSelf = true
        )
        assertNull(result.error)
        assertEquals(30000L, result.draft.selfSharePaise)
        assertEquals(listOf(60000L, 30000L), result.draft.shares.map { it.sharePaise })
    }

    @Test
    fun customSplitFlagsOverAndUnderAssignment() {
        val over = SplitMath.customDraft(
            totalPaidPaise = 50000L,
            selfLockedPaise = 20000L,
            others = listOf(CustomParticipantInput(personName = "Alice", lockedPaise = 40000L)),
            includeSelf = true
        )
        assertEquals(SplitValidationError.OverAssigned(10000L), over.error)

        val under = SplitMath.customDraft(
            totalPaidPaise = 50000L,
            selfLockedPaise = 20000L,
            others = listOf(CustomParticipantInput(personName = "Alice", lockedPaise = 20000L)),
            includeSelf = true
        )
        assertEquals(SplitValidationError.UnderAssigned(10000L), under.error)
    }

    @Test
    fun markingSharesPaidDeductsEffectiveExpenseUntilSelfShareRemains() {
        // ₹1,200 dinner split 4 ways: ₹300 each
        val initial = SplitMath.equalDraft(120000L, listOf("Alice", "Bob", "Charlie"), includeSelf = true)
        assertEquals(120000L, initial.effectiveExpensePaise)

        // Alice pays ₹300 -> ₹900 logged, ₹600 pending
        val afterAlice = initial.copy(
            shares = initial.shares.mapIndexed { idx, s -> if (idx == 0) s.copy(paidPaise = s.sharePaise) else s }
        )
        assertEquals(90000L, afterAlice.effectiveExpensePaise)
        assertEquals(60000L, afterAlice.pendingPaise)

        // Partial repayment from Bob (₹150 of ₹300) -> ₹750 logged, ₹450 pending
        val afterPartialBob = afterAlice.copy(
            shares = afterAlice.shares.mapIndexed { idx, s -> if (idx == 1) s.copy(paidPaise = 15000L) else s }
        )
        assertEquals(75000L, afterPartialBob.effectiveExpensePaise)
        assertEquals(45000L, afterPartialBob.pendingPaise)

        // Everyone pays -> ₹300 logged (user's exact share), ₹0 pending, settled
        val settled = initial.copy(shares = initial.shares.map { it.copy(paidPaise = it.sharePaise) })
        assertEquals(30000L, settled.effectiveExpensePaise)
        assertEquals(0L, settled.pendingPaise)
        assertTrue(settled.isSettled)
    }

    @Test
    fun ledgerChipAndBadgeFormatting() {
        assertNull(SplitMath.ledgerChipLabel(0, 0L))
        assertEquals("₹900 owed · 1 split", SplitMath.ledgerChipLabel(1, 90000L))
        assertEquals("₹1,500 owed · 2 splits", SplitMath.ledgerChipLabel(2, 150000L))
        assertEquals("₹600 owed · ₹300 yours", SplitMath.pendingBadgeText(60000L, 30000L))
        assertEquals("₹600 owed", SplitMath.pendingBadgeText(60000L, 0L))
    }

    @Test
    fun changedAmountOnASplitExpenseNeedsTheSplitUpdated() {
        val draft = SplitMath.equalDraft(
            totalPaidPaise = 90000L,
            otherNames = listOf("Alice", "Bob"),
            includeSelf = true,
            existingPaidByIndex = mapOf(0 to (30000L to 1L))
        )
        // Alice paid back ₹300, so ₹600 of the ₹900 is still logged.
        assertEquals(60000L, draft.effectiveExpensePaise)
        assertEquals(false, SplitMath.needsRebalance(draft, 60000L))
        assertTrue(SplitMath.needsRebalance(draft, 70000L))
    }

    @Test
    fun aChangedAmountIsWhatStaysLoggedOnceTheSplitIsRebalanced() {
        val draft = SplitMath.equalDraft(
            totalPaidPaise = 90000L,
            otherNames = listOf("Alice", "Bob"),
            includeSelf = true,
            existingPaidByIndex = mapOf(0 to (30000L to 1L))
        )
        val newTotal = SplitMath.totalForLoggedAmount(draft, 70000L)
        assertEquals(100000L, newTotal)

        val rebalanced = SplitMath.equalDraft(
            totalPaidPaise = newTotal,
            otherNames = listOf("Alice", "Bob"),
            includeSelf = true,
            existingPaidByIndex = mapOf(0 to (30000L to 1L))
        )
        assertNull(SplitMath.validate(rebalanced))
        assertEquals(70000L, rebalanced.effectiveExpensePaise)
        assertEquals(false, SplitMath.needsRebalance(rebalanced, 70000L))
    }
}
