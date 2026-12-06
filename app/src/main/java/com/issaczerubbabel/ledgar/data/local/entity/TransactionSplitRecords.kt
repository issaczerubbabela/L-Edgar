package com.issaczerubbabel.ledgar.data.local.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.issaczerubbabel.ledgar.split.SplitDraft
import com.issaczerubbabel.ledgar.split.SplitDraftShare
import com.issaczerubbabel.ledgar.split.SplitMath
import com.issaczerubbabel.ledgar.split.TransactionSplitMode

/**
 * Local-only metadata for an Expense Transaction whose total was paid by the user on behalf of a
 * group (ADR-0013). Marking a participant's share paid immediately deducts [ExpenseRecord.amount]
 * so Ledger, Budget Buckets, Stats, Account balance, and Google Sheets stay in agreement.
 */
@Entity(
    tableName = "transaction_splits",
    foreignKeys = [
        ForeignKey(
            entity = ExpenseRecord::class,
            parentColumns = ["id"],
            childColumns = ["expenseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["expenseId"], unique = true)]
)
data class TransactionSplitRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val expenseId: Long,
    /** Original full amount paid by the user, in whole paise. */
    val totalPaidPaise: Long,
    /** The user's own permanent share of this expense, in whole paise (>= 0). */
    val selfSharePaise: Long,
    /** EQUAL | CUSTOM */
    val splitMode: String = TransactionSplitMode.EQUAL.name,
    /** Epoch millis when the split was created. */
    val createdAt: Long = 0L
)

/** One other participant's share of a [TransactionSplitRecord]. */
@Entity(
    tableName = "transaction_split_shares",
    foreignKeys = [
        ForeignKey(
            entity = TransactionSplitRecord::class,
            parentColumns = ["id"],
            childColumns = ["splitId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("splitId")]
)
data class TransactionSplitShareRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val splitId: Long,
    val personName: String,
    /** Total amount this person owes, in whole paise (> 0). */
    val sharePaise: Long,
    /** Amount already paid back by this person, in whole paise (0..sharePaise). */
    val paidPaise: Long = 0L,
    /** Epoch millis when marked paid, or null while unpaid. */
    val paidAt: Long? = null,
    /** True when the user manually typed this person's share in Custom mode. */
    val locked: Boolean = false,
    val displayOrder: Int = 0,
    /** Optional Auto-capture CREDIT alert resolved by marking this share paid. */
    val linkedCaptureId: Long? = null
) {
    val remainingPaise: Long get() = (sharePaise - paidPaise).coerceAtLeast(0L)
    val isPaid: Boolean get() = sharePaise > 0L && paidPaise >= sharePaise
    val isPartiallyPaid: Boolean get() = paidPaise in 1L until sharePaise
}

/** A [TransactionSplitRecord] joined with all of its participant shares. */
data class TransactionSplitWithShares(
    @Embedded val split: TransactionSplitRecord,
    @Relation(parentColumn = "id", entityColumn = "splitId")
    val shares: List<TransactionSplitShareRecord>
) {
    val orderedShares: List<TransactionSplitShareRecord>
        get() = shares.sortedWith(compareBy({ it.displayOrder }, { it.id }))

    val totalOthersPaise: Long get() = shares.sumOf { it.sharePaise }
    val repaidPaise: Long get() = shares.sumOf { it.paidPaise.coerceIn(0L, it.sharePaise) }
    val pendingPaise: Long get() = (totalOthersPaise - repaidPaise).coerceAtLeast(0L)
    val effectiveExpensePaise: Long get() = SplitMath.effectiveExpensePaise(split.totalPaidPaise, repaidPaise)
    val isSettled: Boolean get() = pendingPaise == 0L
    val unpaidCount: Int get() = shares.count { !it.isPaid }
    val paidCount: Int get() = shares.count { it.isPaid }

    fun toDraft(): SplitDraft = SplitDraft(
        totalPaidPaise = split.totalPaidPaise,
        selfSharePaise = split.selfSharePaise,
        mode = if (split.splitMode == TransactionSplitMode.CUSTOM.name) TransactionSplitMode.CUSTOM else TransactionSplitMode.EQUAL,
        shares = orderedShares.map {
            SplitDraftShare(
                id = it.id,
                personName = it.personName,
                sharePaise = it.sharePaise,
                paidPaise = it.paidPaise,
                paidAt = it.paidAt,
                locked = it.locked,
                linkedCaptureId = it.linkedCaptureId
            )
        }
    )
}
