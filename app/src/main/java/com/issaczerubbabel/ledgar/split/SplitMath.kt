package com.issaczerubbabel.ledgar.split

import com.issaczerubbabel.ledgar.util.formatRupeesExact
import kotlin.math.roundToLong

enum class TransactionSplitMode { EQUAL, CUSTOM }

/** One other participant's share in a Transaction split draft or editor. */
data class SplitDraftShare(
    val id: Long = 0L,
    val personName: String,
    val sharePaise: Long,
    val paidPaise: Long = 0L,
    val paidAt: Long? = null,
    val locked: Boolean = false,
    val linkedCaptureId: Long? = null
) {
    val remainingPaise: Long get() = (sharePaise - paidPaise).coerceAtLeast(0L)
    val isPaid: Boolean get() = sharePaise > 0L && paidPaise >= sharePaise
}

/** A complete split plan ready to attach to an Expense Transaction. */
data class SplitDraft(
    val totalPaidPaise: Long,
    val selfSharePaise: Long,
    val mode: TransactionSplitMode,
    val shares: List<SplitDraftShare>
) {
    val totalOthersPaise: Long get() = shares.sumOf { it.sharePaise }
    val repaidPaise: Long get() = shares.sumOf { it.paidPaise.coerceIn(0L, it.sharePaise) }
    val pendingPaise: Long get() = (totalOthersPaise - repaidPaise).coerceAtLeast(0L)
    val effectiveExpensePaise: Long get() = SplitMath.effectiveExpensePaise(totalPaidPaise, repaidPaise)
    val isSettled: Boolean get() = pendingPaise == 0L
}

/** Input row for Custom split computation: [lockedPaise] is non-null when manually typed by the user. */
data class CustomParticipantInput(
    val id: Long = 0L,
    val personName: String,
    val lockedPaise: Long?,
    val paidPaise: Long = 0L,
    val paidAt: Long? = null,
    val linkedCaptureId: Long? = null
)

/** Why a Transaction split cannot be saved yet, or null when valid. */
sealed interface SplitValidationError {
    data object InvalidTotal : SplitValidationError
    data object NoParticipants : SplitValidationError
    data object InvalidShare : SplitValidationError
    data class OverAssigned(val overPaise: Long) : SplitValidationError
    data class UnderAssigned(val leftPaise: Long) : SplitValidationError
}

data class CustomSplitResult(
    val draft: SplitDraft,
    val error: SplitValidationError?
)

/**
 * Pure whole-paise math for Transaction splits (no Room, no Android).
 *
 * Invariant: `totalPaidPaise == selfSharePaise + sum(other.sharePaise)`, and the linked
 * ExpenseRecord's logged amount is always `effectiveExpensePaise = totalPaidPaise - sum(paidPaise)`
 * (`selfSharePaise + pendingPaise`).
 */
object SplitMath {

    fun paise(rupees: Double): Long = (rupees * 100.0).roundToLong()

    /** Never returns -0.0. */
    fun rupees(paise: Long): Double = if (paise == 0L) 0.0 else paise / 100.0

    fun effectiveExpensePaise(totalPaidPaise: Long, repaidPaise: Long): Long =
        (totalPaidPaise - repaidPaise).coerceAtLeast(0L)

    fun effectiveExpenseRupees(totalPaidPaise: Long, repaidPaise: Long): Double =
        rupees(effectiveExpensePaise(totalPaidPaise, repaidPaise))

    /**
     * True when the amount typed on a split Expense ([loggedPaise]) no longer matches what the split
     * says is logged: saving it as is would leave the two disagreeing until the next repayment
     * silently overwrote the typed amount.
     */
    fun needsRebalance(draft: SplitDraft, loggedPaise: Long): Boolean =
        loggedPaise != draft.effectiveExpensePaise

    /**
     * The split's new total for a typed logged amount: the amount field shows what is still logged
     * (total less repayments), so repayments already received are added back.
     */
    fun totalForLoggedAmount(draft: SplitDraft, loggedPaise: Long): Long =
        loggedPaise.coerceAtLeast(0L) + draft.repaidPaise

    /**
     * Splits [totalPaidPaise] equally across [otherNames] (plus the user when [includeSelf] is true).
     * Any leftover paise are distributed 1 paisa each from the start so the shares sum to [totalPaidPaise]
     * exactly. Existing paid states in [existingPaidByIndex] are clamped to each new share.
     */
    fun equalDraft(
        totalPaidPaise: Long,
        otherNames: List<String>,
        includeSelf: Boolean = true,
        existingPaidByIndex: Map<Int, Pair<Long, Long?>> = emptyMap(),
        existingIdsByIndex: Map<Int, Long> = emptyMap(),
        existingCaptureByIndex: Map<Int, Long?> = emptyMap()
    ): SplitDraft {
        val cleanNames = otherNames.mapIndexed { idx, raw -> raw.trim().ifEmpty { "Person ${idx + 1}" } }
        if (cleanNames.isEmpty() || totalPaidPaise <= 0L) {
            return SplitDraft(
                totalPaidPaise = totalPaidPaise.coerceAtLeast(0L),
                selfSharePaise = if (includeSelf) totalPaidPaise.coerceAtLeast(0L) else 0L,
                mode = TransactionSplitMode.EQUAL,
                shares = emptyList()
            )
        }
        val count = cleanNames.size + if (includeSelf) 1 else 0
        val base = totalPaidPaise / count
        var remainder = (totalPaidPaise - base * count).toInt()

        val selfShare = if (includeSelf) {
            val extra = if (remainder > 0) { remainder--; 1L } else 0L
            base + extra
        } else {
            0L
        }

        val shares = cleanNames.mapIndexed { idx, name ->
            val extra = if (remainder > 0) { remainder--; 1L } else 0L
            val sharePaise = base + extra
            val (prevPaid, prevPaidAt) = existingPaidByIndex[idx] ?: (0L to null)
            val clampedPaid = prevPaid.coerceIn(0L, sharePaise)
            SplitDraftShare(
                id = existingIdsByIndex[idx] ?: 0L,
                personName = name,
                sharePaise = sharePaise,
                paidPaise = clampedPaid,
                paidAt = if (clampedPaid > 0L) prevPaidAt else null,
                locked = false,
                linkedCaptureId = existingCaptureByIndex[idx]
            )
        }

        return SplitDraft(
            totalPaidPaise = totalPaidPaise,
            selfSharePaise = selfShare,
            mode = TransactionSplitMode.EQUAL,
            shares = shares
        )
    }

    /**
     * Computes a Custom split: every participant with a non-null locked amount keeps that exact share,
     * and any unlocked participants (including the user when [includeSelf] is true and [selfLockedPaise]
     * is null) split what remains equally.
     */
    fun customDraft(
        totalPaidPaise: Long,
        selfLockedPaise: Long?,
        others: List<CustomParticipantInput>,
        includeSelf: Boolean = true
    ): CustomSplitResult {
        if (totalPaidPaise <= 0L) {
            val empty = SplitDraft(0L, 0L, TransactionSplitMode.CUSTOM, emptyList())
            return CustomSplitResult(empty, SplitValidationError.InvalidTotal)
        }
        if (others.isEmpty()) {
            val empty = SplitDraft(totalPaidPaise, if (includeSelf) totalPaidPaise else 0L, TransactionSplitMode.CUSTOM, emptyList())
            return CustomSplitResult(empty, SplitValidationError.NoParticipants)
        }

        val effectiveSelfLocked = if (includeSelf) selfLockedPaise else 0L
        val lockedSelf = effectiveSelfLocked != null
        if ((effectiveSelfLocked ?: 0L) < 0L || others.any { (it.lockedPaise ?: 0L) < 0L }) {
            val draft = SplitDraft(
                totalPaidPaise = totalPaidPaise,
                selfSharePaise = (effectiveSelfLocked ?: 0L).coerceAtLeast(0L),
                mode = TransactionSplitMode.CUSTOM,
                shares = others.mapIndexed { idx, o ->
                    SplitDraftShare(
                        id = o.id,
                        personName = o.personName.trim().ifEmpty { "Person ${idx + 1}" },
                        sharePaise = (o.lockedPaise ?: 0L).coerceAtLeast(0L),
                        paidPaise = o.paidPaise.coerceAtLeast(0L),
                        paidAt = o.paidAt,
                        locked = o.lockedPaise != null,
                        linkedCaptureId = o.linkedCaptureId
                    )
                }
            )
            return CustomSplitResult(draft, SplitValidationError.InvalidShare)
        }

        val lockedSum = (effectiveSelfLocked ?: 0L) + others.sumOf { it.lockedPaise ?: 0L }
        val unlockedOthersCount = others.count { it.lockedPaise == null }
        val unlockedCount = unlockedOthersCount + if (!lockedSelf) 1 else 0

        if (lockedSum > totalPaidPaise) {
            val draft = SplitDraft(
                totalPaidPaise = totalPaidPaise,
                selfSharePaise = effectiveSelfLocked ?: 0L,
                mode = TransactionSplitMode.CUSTOM,
                shares = others.mapIndexed { idx, o ->
                    val share = o.lockedPaise ?: 0L
                    val clampedPaid = o.paidPaise.coerceIn(0L, share)
                    SplitDraftShare(
                        id = o.id,
                        personName = o.personName.trim().ifEmpty { "Person ${idx + 1}" },
                        sharePaise = share,
                        paidPaise = clampedPaid,
                        paidAt = if (clampedPaid > 0L) o.paidAt else null,
                        locked = o.lockedPaise != null,
                        linkedCaptureId = o.linkedCaptureId
                    )
                }
            )
            return CustomSplitResult(draft, SplitValidationError.OverAssigned(lockedSum - totalPaidPaise))
        }

        val remaining = totalPaidPaise - lockedSum
        if (unlockedCount == 0 && remaining > 0L) {
            val draft = SplitDraft(
                totalPaidPaise = totalPaidPaise,
                selfSharePaise = effectiveSelfLocked ?: 0L,
                mode = TransactionSplitMode.CUSTOM,
                shares = others.mapIndexed { idx, o ->
                    val share = o.lockedPaise ?: 0L
                    val clampedPaid = o.paidPaise.coerceIn(0L, share)
                    SplitDraftShare(
                        id = o.id,
                        personName = o.personName.trim().ifEmpty { "Person ${idx + 1}" },
                        sharePaise = share,
                        paidPaise = clampedPaid,
                        paidAt = if (clampedPaid > 0L) o.paidAt else null,
                        locked = true,
                        linkedCaptureId = o.linkedCaptureId
                    )
                }
            )
            return CustomSplitResult(draft, SplitValidationError.UnderAssigned(remaining))
        }

        val freeBase = if (unlockedCount > 0) remaining / unlockedCount else 0L
        var freeRem = if (unlockedCount > 0) (remaining - freeBase * unlockedCount).toInt() else 0

        val selfShare = if (lockedSelf) {
            effectiveSelfLocked
        } else {
            val extra = if (freeRem > 0) { freeRem--; 1L } else 0L
            freeBase + extra
        }

        val shares = others.mapIndexed { idx, o ->
            val share = if (o.lockedPaise != null) {
                o.lockedPaise
            } else {
                val extra = if (freeRem > 0) { freeRem--; 1L } else 0L
                freeBase + extra
            }
            val clampedPaid = o.paidPaise.coerceIn(0L, share)
            SplitDraftShare(
                id = o.id,
                personName = o.personName.trim().ifEmpty { "Person ${idx + 1}" },
                sharePaise = share,
                paidPaise = clampedPaid,
                paidAt = if (clampedPaid > 0L) o.paidAt else null,
                locked = o.lockedPaise != null,
                linkedCaptureId = o.linkedCaptureId
            )
        }

        val draft = SplitDraft(
            totalPaidPaise = totalPaidPaise,
            selfSharePaise = selfShare,
            mode = TransactionSplitMode.CUSTOM,
            shares = shares
        )
        return CustomSplitResult(draft, validate(draft))
    }

    /** Validates that [draft] is internally consistent and sums to [SplitDraft.totalPaidPaise]. */
    fun validate(draft: SplitDraft): SplitValidationError? {
        if (draft.totalPaidPaise <= 0L) return SplitValidationError.InvalidTotal
        if (draft.shares.isEmpty()) return SplitValidationError.NoParticipants
        if (draft.selfSharePaise < 0L) return SplitValidationError.InvalidShare
        if (draft.shares.any { it.sharePaise <= 0L || it.paidPaise < 0L || it.paidPaise > it.sharePaise }) {
            return SplitValidationError.InvalidShare
        }
        val assigned = draft.selfSharePaise + draft.shares.sumOf { it.sharePaise }
        return when {
            assigned > draft.totalPaidPaise -> SplitValidationError.OverAssigned(assigned - draft.totalPaidPaise)
            assigned < draft.totalPaidPaise -> SplitValidationError.UnderAssigned(draft.totalPaidPaise - assigned)
            else -> null
        }
    }

    /** Compact label for Ledger rows with an unsettled split: e.g. "₹600 owed · ₹300 yours". */
    fun pendingBadgeText(pendingPaise: Long, selfSharePaise: Long): String {
        val owed = formatRupeesExact(rupees(pendingPaise))
        return if (selfSharePaise > 0L) {
            "$owed owed · ${formatRupeesExact(rupees(selfSharePaise))} yours"
        } else {
            "$owed owed"
        }
    }

    /** Compact chip label at the top of Ledger: "₹900 owed · 2 splits", or null when nothing is owed. */
    fun ledgerChipLabel(pendingSplitCount: Int, pendingTotalPaise: Long): String? {
        if (pendingSplitCount <= 0 || pendingTotalPaise <= 0L) return null
        val noun = if (pendingSplitCount == 1) "split" else "splits"
        return "${formatRupeesExact(rupees(pendingTotalPaise))} owed · $pendingSplitCount $noun"
    }

    /** Plain-text reminder message a user can share via WhatsApp/SMS. */
    fun reminderText(description: String, date: String, totalPaidPaise: Long, personName: String, remainingPaise: Long): String {
        val label = description.trim().ifEmpty { "shared expense" }
        return "Hi $personName, your share for $label ($date, total ${formatRupeesExact(rupees(totalPaidPaise))}) is ${formatRupeesExact(rupees(remainingPaise))}."
    }
}
