package com.issaczerubbabel.ledgar.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitShareRecord
import com.issaczerubbabel.ledgar.data.repository.ActiveSplitItem
import com.issaczerubbabel.ledgar.data.repository.SharePaidOutcome
import com.issaczerubbabel.ledgar.data.repository.TransactionSplitRepository
import com.issaczerubbabel.ledgar.split.SplitDraft
import com.issaczerubbabel.ledgar.split.SplitMath
import com.issaczerubbabel.ledgar.util.formatRupeesExact
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One person's unpaid shares aggregated across all active splits. */
data class PersonPendingGroup(
    val displayName: String,
    val totalPendingPaise: Long,
    val entries: List<PersonPendingEntry>
)

data class PersonPendingEntry(
    val item: ActiveSplitItem,
    val share: TransactionSplitShareRecord
)

data class SplitsUiState(
    val isLoading: Boolean = true,
    val pending: List<ActiveSplitItem> = emptyList(),
    val settled: List<ActiveSplitItem> = emptyList(),
    val byPerson: List<PersonPendingGroup> = emptyList(),
    val totalPendingPaise: Long = 0L
)

/** Undoable snackbar message emitted after toggling a share paid/unpaid on [SplitsScreen]. */
data class SplitUndoEvent(
    val message: String,
    val shareId: Long,
    val previousPaidPaise: Long,
    val previousPaidAt: Long?
)

@HiltViewModel
class SplitsViewModel @Inject constructor(
    private val splitRepository: TransactionSplitRepository
) : ViewModel() {

    val recentPeople: StateFlow<List<String>> = splitRepository.observeRecentPeople()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val uiState: StateFlow<SplitsUiState> = splitRepository.observeActiveSplits()
        .map { items ->
            val (settled, pending) = items.partition { it.isSettled }
            val byPerson = groupByPerson(pending)
            SplitsUiState(
                isLoading = false,
                pending = pending,
                settled = settled,
                byPerson = byPerson,
                totalPendingPaise = pending.sumOf { it.pendingPaise }
            )
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SplitsUiState())

    private val _undoEvents = MutableSharedFlow<SplitUndoEvent>(extraBufferCapacity = 4)
    val undoEvents: SharedFlow<SplitUndoEvent> = _undoEvents.asSharedFlow()

    fun toggleSharePaid(shareId: Long, paid: Boolean) {
        viewModelScope.launch {
            val outcome = splitRepository.setSharePaid(shareId, paid) ?: return@launch
            _undoEvents.tryEmit(outcome.toUndoEvent(shareId))
        }
    }

    fun undoShareToggle(event: SplitUndoEvent) {
        viewModelScope.launch {
            splitRepository.setSharePaidAmount(
                shareId = event.shareId,
                paidPaise = event.previousPaidPaise,
                paidAt = event.previousPaidAt
            )
        }
    }

    fun markAllPaidForSplit(splitId: Long) {
        viewModelScope.launch { splitRepository.markAllPaid(splitId) }
    }

    fun markAllPaidForPerson(group: PersonPendingGroup) {
        viewModelScope.launch {
            group.entries.forEach { entry ->
                splitRepository.setSharePaid(entry.share.id, paid = true)
            }
        }
    }

    fun saveSplit(expenseId: Long, draft: SplitDraft) {
        viewModelScope.launch { splitRepository.saveSplit(expenseId, draft) }
    }

    fun removeSplit(expenseId: Long, restoreOriginalAmount: Boolean = true) {
        viewModelScope.launch { splitRepository.removeSplit(expenseId, restoreOriginalAmount) }
    }

    private fun SharePaidOutcome.toUndoEvent(shareId: Long): SplitUndoEvent {
        val shareText = formatRupeesExact(SplitMath.rupees(sharePaise))
        val remainingText = formatRupeesExact(SplitMath.rupees(remainingExpensePaise))
        val msg = if (nowPaid) {
            "Marked $personName ($shareText) paid · logged $remainingText"
        } else {
            "Marked $personName unpaid · logged $remainingText"
        }
        return SplitUndoEvent(msg, shareId, previousPaidPaise, previousPaidAt)
    }

    private fun groupByPerson(pending: List<ActiveSplitItem>): List<PersonPendingGroup> {
        val grouped = LinkedHashMap<String, MutableList<PersonPendingEntry>>()
        pending.forEach { item ->
            item.split.orderedShares
                .filter { !it.isPaid }
                .forEach { share ->
                    val key = share.personName.trim().lowercase()
                    grouped.getOrPut(key) { mutableListOf() }.add(PersonPendingEntry(item, share))
                }
        }
        return grouped.values.map { entries ->
            PersonPendingGroup(
                displayName = entries.first().share.personName.trim(),
                totalPendingPaise = entries.sumOf { it.share.remainingPaise },
                entries = entries
            )
        }.sortedByDescending { it.totalPendingPaise }
    }
}
