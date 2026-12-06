package com.issaczerubbabel.ledgar.capture.pair

import com.issaczerubbabel.ledgar.data.local.entity.CapturedTransaction
import com.issaczerubbabel.ledgar.data.repository.ActiveSplitItem
import com.issaczerubbabel.ledgar.split.SplitMath
import com.issaczerubbabel.ledgar.util.parseFlexibleDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A pending Transaction split share that a waiting CREDIT capture likely repays. */
data class SplitRepaymentMatch(
    val shareId: Long,
    val expenseId: Long,
    val personName: String,
    val amountPaise: Long,
    val expenseDescription: String,
    val expenseDate: String,
    val category: String,
    val nameMatched: Boolean
)

/**
 * Matches an incoming CREDIT capture (e.g. Google Pay "ALICE paid you ₹300") against unsettled
 * Transaction split shares so the user can mark that share paid in one tap instead of dismissing
 * the alert and hunting down the Expense. Pure: no Room, no Android.
 */
object SplitRepaymentMatcher {

    /** A repayment can arrive from 1 day before (backdated/timezone) up to 60 days after the split expense. */
    private const val MAX_DAYS_BEFORE = 1L
    private const val MAX_DAYS_AFTER = 60L

    private val GENERIC_PERSON = Regex("^person\\s+\\d+$", RegexOption.IGNORE_CASE)

    fun bestMatch(
        capture: CapturedTransaction,
        activeSplits: List<ActiveSplitItem>,
        zone: ZoneId = ZoneId.systemDefault()
    ): SplitRepaymentMatch? {
        if (capture.direction != "CREDIT") return null
        val capturePaise = SplitMath.paise(capture.amount)
        if (capturePaise <= 0L) return null
        val captureDate = Instant.ofEpochMilli(capture.txnTime).atZone(zone).toLocalDate()
        val payerTokens = tokensOf(capture.merchantRaw, capture.merchantNorm)

        val candidates = mutableListOf<Candidate>()
        activeSplits.forEach { item ->
            if (item.isSettled) return@forEach
            val expenseDate = parseFlexibleDate(item.transaction.date) ?: return@forEach
            val daysAfter = ChronoUnit.DAYS.between(expenseDate, captureDate)
            if (daysAfter < -MAX_DAYS_BEFORE || daysAfter > MAX_DAYS_AFTER) return@forEach

            val description = item.transaction.description.ifBlank { item.transaction.category.ifBlank { "Expense" } }
            item.split.orderedShares.forEach { share ->
                if (share.isPaid) return@forEach
                if (share.remainingPaise != capturePaise) return@forEach
                val nameHit = matchesName(share.personName, payerTokens)
                candidates += Candidate(
                    match = SplitRepaymentMatch(
                        shareId = share.id,
                        expenseId = item.expenseId,
                        personName = share.personName,
                        amountPaise = share.remainingPaise,
                        expenseDescription = description,
                        expenseDate = item.transaction.date,
                        category = item.transaction.category,
                        nameMatched = nameHit
                    ),
                    expenseDate = expenseDate,
                    displayOrder = share.displayOrder
                )
            }
        }

        return candidates.sortedWith(
            compareByDescending<Candidate> { it.match.nameMatched }
                .thenByDescending { it.expenseDate }
                .thenBy { it.displayOrder }
                .thenBy { it.match.shareId }
        ).firstOrNull()?.match
    }

    private fun tokensOf(raw: String?, norm: String?): Set<String> =
        listOfNotNull(raw, norm)
            .flatMap { it.lowercase().split(Regex("[^a-z]+")) }
            .filter { it.length >= 2 }
            .toSet()

    private fun matchesName(personName: String, payerTokens: Set<String>): Boolean {
        val trimmed = personName.trim()
        if (trimmed.isEmpty() || GENERIC_PERSON.matches(trimmed) || payerTokens.isEmpty()) return false
        val personTokens = trimmed.lowercase().split(Regex("[^a-z]+")).filter { it.length >= 2 }
        if (personTokens.isEmpty()) return false
        return personTokens.any { pt ->
            payerTokens.any { it == pt || (pt.length >= 3 && (it.startsWith(pt) || pt.startsWith(it))) }
        }
    }

    private data class Candidate(
        val match: SplitRepaymentMatch,
        val expenseDate: LocalDate,
        val displayOrder: Int
    )
}
