package com.issaczerubbabel.ledgar.data.repository

import androidx.room.withTransaction
import com.issaczerubbabel.ledgar.data.local.SheetSyncDatabase
import com.issaczerubbabel.ledgar.data.local.dao.CaptureDao
import com.issaczerubbabel.ledgar.data.local.dao.ExpenseDao
import com.issaczerubbabel.ledgar.data.local.dao.TransactionSplitDao
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitRecord
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitShareRecord
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitWithShares
import com.issaczerubbabel.ledgar.split.SplitDraft
import com.issaczerubbabel.ledgar.split.SplitMath
import com.issaczerubbabel.ledgar.util.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class TransactionSplitRepositoryImpl @Inject constructor(
    private val database: SheetSyncDatabase,
    private val splitDao: TransactionSplitDao,
    private val expenseDao: ExpenseDao,
    private val captureDao: CaptureDao
) : TransactionSplitRepository {

    override fun observeActiveSplits(): Flow<List<ActiveSplitItem>> = combine(
        splitDao.observeActiveSplits(),
        expenseDao.getAllRecords()
    ) { splits, records ->
        val byId = records.associateBy { it.id }
        splits.mapNotNull { s ->
            val tx = byId[s.split.expenseId] ?: return@mapNotNull null
            if (tx.type != TransactionType.EXPENSE) return@mapNotNull null
            ActiveSplitItem(split = s, transaction = tx)
        }
    }

    override fun observePendingByExpenseId(): Flow<Map<Long, PendingSplitInfo>> =
        splitDao.observeActiveSplits().map { splits ->
            splits.mapNotNull { item ->
                val pending = item.pendingPaise
                if (pending <= 0L) null
                else item.split.expenseId to PendingSplitInfo(
                    expenseId = item.split.expenseId,
                    totalPaidPaise = item.split.totalPaidPaise,
                    selfSharePaise = item.split.selfSharePaise,
                    pendingPaise = pending,
                    unpaidCount = item.unpaidCount,
                    totalParticipants = item.shares.size
                )
            }.toMap()
        }

    override fun observeSplitForExpense(expenseId: Long): Flow<TransactionSplitWithShares?> =
        splitDao.observeForExpense(expenseId)

    override suspend fun getSplitForExpense(expenseId: Long): TransactionSplitWithShares? =
        splitDao.getForExpense(expenseId)

    override fun observeRecentPeople(): Flow<List<String>> = splitDao.observeRecentPeople()

    override suspend fun saveSplit(expenseId: Long, draft: SplitDraft) {
        val error = SplitMath.validate(draft)
        require(error == null) { "Split is invalid: $error" }
        database.withTransaction {
            val expense = expenseDao.getById(expenseId)
                ?: throw IllegalArgumentException("Transaction $expenseId not found")
            require(expense.type == TransactionType.EXPENSE && expense.syncAction != "DELETE") {
                "Only active Expense transactions can be split"
            }

            val existing = splitDao.getForExpense(expenseId)
            val now = System.currentTimeMillis()
            val splitId = if (existing == null) {
                splitDao.insertSplit(
                    TransactionSplitRecord(
                        expenseId = expenseId,
                        totalPaidPaise = draft.totalPaidPaise,
                        selfSharePaise = draft.selfSharePaise,
                        splitMode = draft.mode.name,
                        createdAt = now
                    )
                )
            } else {
                splitDao.updateSplit(
                    existing.split.copy(
                        totalPaidPaise = draft.totalPaidPaise,
                        selfSharePaise = draft.selfSharePaise,
                        splitMode = draft.mode.name
                    )
                )
                splitDao.deleteSharesForSplit(existing.split.id)
                existing.split.id
            }

            splitDao.insertShares(
                draft.shares.mapIndexed { index, share ->
                    val clampedPaid = share.paidPaise.coerceIn(0L, share.sharePaise)
                    TransactionSplitShareRecord(
                        splitId = splitId,
                        personName = share.personName.trim().ifEmpty { "Person ${index + 1}" },
                        sharePaise = share.sharePaise,
                        paidPaise = clampedPaid,
                        paidAt = if (clampedPaid > 0L) (share.paidAt ?: now) else null,
                        locked = share.locked,
                        displayOrder = index,
                        linkedCaptureId = if (clampedPaid >= share.sharePaise) share.linkedCaptureId else null
                    )
                }
            )

            expenseDao.updateAmountForSplit(expenseId, SplitMath.rupees(draft.effectiveExpensePaise))
        }
    }

    override suspend fun setSharePaid(
        shareId: Long,
        paid: Boolean,
        paidAt: Long
    ): SharePaidOutcome? {
        val share = splitDao.getShareById(shareId) ?: return null
        return setSharePaidAmount(
            shareId = shareId,
            paidPaise = if (paid) share.sharePaise else 0L,
            paidAt = if (paid) paidAt else null
        )
    }

    override suspend fun setSharePaidAmount(
        shareId: Long,
        paidPaise: Long,
        paidAt: Long?
    ): SharePaidOutcome? = database.withTransaction {
        val share = splitDao.getShareById(shareId) ?: return@withTransaction null
        val splitWithShares = splitDao.getById(share.splitId) ?: return@withTransaction null
        val clamped = paidPaise.coerceIn(0L, share.sharePaise)
        val isNowPaid = clamped >= share.sharePaise
        val previousLinkedCaptureId = share.linkedCaptureId

        // If unmarking a share that had resolved a CREDIT capture, return that capture to To review.
        val nextLinkedCaptureId = if (isNowPaid) previousLinkedCaptureId else null
        if (!isNowPaid && previousLinkedCaptureId != null) {
            captureDao.restoreSplitRepayment(previousLinkedCaptureId)
        }

        val updatedShare = share.copy(
            paidPaise = clamped,
            paidAt = if (clamped > 0L) (paidAt ?: System.currentTimeMillis()) else null,
            linkedCaptureId = nextLinkedCaptureId
        )
        splitDao.updateShare(updatedShare)

        val totalRepaid = splitWithShares.shares.sumOf { s ->
            if (s.id == shareId) clamped else s.paidPaise.coerceIn(0L, s.sharePaise)
        }
        val effectivePaise = SplitMath.effectiveExpensePaise(splitWithShares.split.totalPaidPaise, totalRepaid)
        expenseDao.updateAmountForSplit(splitWithShares.split.expenseId, SplitMath.rupees(effectivePaise))

        SharePaidOutcome(
            personName = share.personName,
            sharePaise = share.sharePaise,
            previousPaidPaise = share.paidPaise,
            previousPaidAt = share.paidAt,
            nowPaid = isNowPaid,
            remainingExpensePaise = effectivePaise
        )
    }

    override suspend fun markAllPaid(splitId: Long, paidAt: Long): Boolean = database.withTransaction {
        val splitWithShares = splitDao.getById(splitId) ?: return@withTransaction false
        val unpaid = splitWithShares.shares.filter { !it.isPaid }
        if (unpaid.isEmpty()) return@withTransaction false
        unpaid.forEach { share ->
            splitDao.updateShare(share.copy(paidPaise = share.sharePaise, paidAt = paidAt))
        }
        val effectivePaise = splitWithShares.split.selfSharePaise
        expenseDao.updateAmountForSplit(splitWithShares.split.expenseId, SplitMath.rupees(effectivePaise))
        true
    }

    override suspend fun markSharePaidFromCapture(shareId: Long, captureId: Long, paidAt: Long): Boolean =
        database.withTransaction {
            val capture = captureDao.getById(captureId) ?: return@withTransaction false
            if (capture.status !in WAITING_STATUSES || capture.direction != "CREDIT") return@withTransaction false
            val share = splitDao.getShareById(shareId) ?: return@withTransaction false
            if (share.isPaid) return@withTransaction false
            val splitWithShares = splitDao.getById(share.splitId) ?: return@withTransaction false
            val expense = expenseDao.getById(splitWithShares.split.expenseId) ?: return@withTransaction false
            if (expense.syncAction == "DELETE") return@withTransaction false

            splitDao.updateShare(
                share.copy(
                    paidPaise = share.sharePaise,
                    paidAt = paidAt,
                    linkedCaptureId = captureId
                )
            )
            val totalRepaid = splitWithShares.shares.sumOf { s ->
                if (s.id == shareId) share.sharePaise else s.paidPaise.coerceIn(0L, s.sharePaise)
            }
            val effectivePaise = SplitMath.effectiveExpensePaise(splitWithShares.split.totalPaidPaise, totalRepaid)
            expenseDao.updateAmountForSplit(expense.id, SplitMath.rupees(effectivePaise))
            captureDao.markSplitRepayment(captureId, expense.id)
            true
        }

    override suspend fun removeSplit(expenseId: Long, restoreOriginalAmount: Boolean) {
        database.withTransaction {
            val existing = splitDao.getForExpense(expenseId) ?: return@withTransaction
            existing.shares.mapNotNull { it.linkedCaptureId }.forEach { captureId ->
                captureDao.restoreSplitRepayment(captureId)
            }
            splitDao.deleteForExpense(expenseId)
            if (restoreOriginalAmount) {
                expenseDao.updateAmountForSplit(expenseId, SplitMath.rupees(existing.split.totalPaidPaise))
            }
        }
    }

    private companion object {
        val WAITING_STATUSES = setOf("PENDING", "POSSIBLE_DUPLICATE")
    }
}
