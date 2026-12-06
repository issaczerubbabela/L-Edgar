package com.issaczerubbabel.ledgar.data.repository

import com.issaczerubbabel.ledgar.data.local.entity.ExpenseRecord
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitWithShares
import com.issaczerubbabel.ledgar.split.SplitDraft
import com.issaczerubbabel.ledgar.split.SplitMath
import kotlinx.coroutines.flow.Flow

/** One active Transaction split paired with its live Expense Transaction. */
data class ActiveSplitItem(
    val split: TransactionSplitWithShares,
    val transaction: ExpenseRecord
) {
    val expenseId: Long get() = transaction.id
    val pendingPaise: Long get() = split.pendingPaise
    val repaidPaise: Long get() = split.repaidPaise
    val isSettled: Boolean get() = split.isSettled
}

/** Lightweight pending-split summary for Ledger rows, Budget buckets, and Stats. */
data class PendingSplitInfo(
    val expenseId: Long,
    val totalPaidPaise: Long,
    val selfSharePaise: Long,
    val pendingPaise: Long,
    val unpaidCount: Int,
    val totalParticipants: Int
) {
    val pendingRupees: Double get() = SplitMath.rupees(pendingPaise)
    val badgeText: String get() = SplitMath.pendingBadgeText(pendingPaise, selfSharePaise)
}

/** Returned when toggling a share's paid state so the UI can show a clear Undo message. */
data class SharePaidOutcome(
    val personName: String,
    val sharePaise: Long,
    val previousPaidPaise: Long,
    val previousPaidAt: Long?,
    val nowPaid: Boolean,
    val remainingExpensePaise: Long
)

interface TransactionSplitRepository {
    /** Every non-deleted Transaction that has a split (both pending and settled), newest first. */
    fun observeActiveSplits(): Flow<List<ActiveSplitItem>>

    /** Unsettled splits indexed by [ExpenseRecord.id], for Ledger badges and Budget pending totals. */
    fun observePendingByExpenseId(): Flow<Map<Long, PendingSplitInfo>>

    fun observeSplitForExpense(expenseId: Long): Flow<TransactionSplitWithShares?>

    suspend fun getSplitForExpense(expenseId: Long): TransactionSplitWithShares?

    fun observeRecentPeople(): Flow<List<String>>

    /**
     * Creates or updates the split on [expenseId] and updates [ExpenseRecord.amount] to the split's
     * effective expenditure in one Room transaction.
     */
    suspend fun saveSplit(expenseId: Long, draft: SplitDraft)

    /**
     * Marks [shareId] fully paid or unpaid and immediately deducts (or restores) [ExpenseRecord.amount]
     * in one Room transaction.
     */
    suspend fun setSharePaid(
        shareId: Long,
        paid: Boolean,
        paidAt: Long = System.currentTimeMillis()
    ): SharePaidOutcome?

    /**
     * Records a specific [paidPaise] amount (`0..sharePaise`) on [shareId] (supporting partial
     * repayments and Undo restoration) and atomically updates [ExpenseRecord.amount].
     */
    suspend fun setSharePaidAmount(
        shareId: Long,
        paidPaise: Long,
        paidAt: Long? = System.currentTimeMillis()
    ): SharePaidOutcome?

    /** Marks all unpaid shares of [splitId] as paid and deducts [ExpenseRecord.amount] to selfShare. */
    suspend fun markAllPaid(splitId: Long, paidAt: Long = System.currentTimeMillis()): Boolean

    /**
     * Resolves a waiting CREDIT capture as a repayment of [shareId]: marks the share paid,
     * deducts [ExpenseRecord.amount], and sets the capture status to `SPLIT_REPAYMENT` atomically.
     */
    suspend fun markSharePaidFromCapture(shareId: Long, captureId: Long, paidAt: Long): Boolean

    /**
     * Removes the split from [expenseId]. When [restoreOriginalAmount] is true, resets
     * [ExpenseRecord.amount] back to the original full amount paid.
     */
    suspend fun removeSplit(expenseId: Long, restoreOriginalAmount: Boolean)
}
