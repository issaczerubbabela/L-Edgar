package com.issaczerubbabel.ledgar.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.issaczerubbabel.ledgar.data.local.entity.AccountRecord
import com.issaczerubbabel.ledgar.data.local.entity.ExpenseRecord
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitWithShares
import com.issaczerubbabel.ledgar.data.repository.AccountRepository
import com.issaczerubbabel.ledgar.data.repository.DropdownOptionRepository
import com.issaczerubbabel.ledgar.data.repository.ExpenseRepository
import com.issaczerubbabel.ledgar.data.repository.PendingSplitInfo
import com.issaczerubbabel.ledgar.data.repository.TransactionSplitRepository
import com.issaczerubbabel.ledgar.data.repository.UndoableAction
import com.issaczerubbabel.ledgar.data.repository.UndoableActions
import com.issaczerubbabel.ledgar.split.SplitDraft
import com.issaczerubbabel.ledgar.ledger.BatchAction
import com.issaczerubbabel.ledgar.ledger.FilterChipUi
import com.issaczerubbabel.ledgar.ledger.FilterOptions
import com.issaczerubbabel.ledgar.ledger.FilterSection
import com.issaczerubbabel.ledgar.ledger.Ledger
import com.issaczerubbabel.ledgar.ledger.LedgerFilter
import com.issaczerubbabel.ledgar.ledger.LedgerWeek
import com.issaczerubbabel.ledgar.ledger.LedgerYear
import com.issaczerubbabel.ledgar.ledger.year
import com.issaczerubbabel.ledgar.ledger.filterChips
import com.issaczerubbabel.ledgar.ledger.filterOptions
import com.issaczerubbabel.ledgar.ledger.batchPlan
import com.issaczerubbabel.ledgar.util.TransactionType
import com.issaczerubbabel.ledgar.ledger.LedgerMonth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

// ── ViewModel ─────────────────────────────────────────────────────────────────

@HiltViewModel
class HistoryViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: ExpenseRepository,
    accountRepository: AccountRepository,
    dropdownOptionRepository: DropdownOptionRepository,
    private val splitRepository: TransactionSplitRepository,
    private val undoableActions: UndoableActions
) : ViewModel() {

    private val _month = MutableStateFlow(YearMonth.now())
    /** Transactions deleted but still offering Undo: hidden from the Ledger, not yet written. */
    private val pendingDeleteIds = undoableActions.hiddenTransactionIds
    private var shouldAutoFocusLatestMonth = true
    val selectedTxIds = mutableStateListOf<Long>()

    val accounts: StateFlow<List<AccountRecord>> = accountRepository
        .getAllVisibleAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** For Change category: the Expense categories, then the Income ones, kept apart. */
    val expenseCategories: StateFlow<List<String>> = dropdownOptionRepository
        .getOptionsByType(TransactionType.EXPENSE_CATEGORY_OPTION)
        .map { options -> options.map { it.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val incomeCategories: StateFlow<List<String>> = dropdownOptionRepository
        .getOptionsByType(TransactionType.INCOME_CATEGORY_OPTION)
        .map { options -> options.map { it.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** The Calendar day whose sheet is open: highlighted in the grid while it is. */
    var selectedDate: LocalDate? by mutableStateOf(null)
        private set

    fun openDay(date: LocalDate) {
        selectedDate = date
    }

    fun closeDay() {
        selectedDate = null
    }

    init {
        // The bottom bar marks the Ledger left when another tab is picked; Back from there finds it clear.
        viewModelScope.launch {
            savedStateHandle.getStateFlow(LEFT_LEDGER, false).collect { left ->
                if (left) {
                    clearFilter()
                    savedStateHandle[LEFT_LEDGER] = false
                }
            }
        }
        viewModelScope.launch {
            repository.getAllRecords().collect { records ->
                if (records.isEmpty()) {
                    shouldAutoFocusLatestMonth = true
                    return@collect
                }

                if (!shouldAutoFocusLatestMonth) return@collect

                // Open on the most recent month with Transactions, so imported history is
                // visible straight away.
                val latest = withContext(Dispatchers.Default) { Ledger.latestMonth(records) } ?: return@collect
                if (shouldAutoFocusLatestMonth && _month.value != latest) {
                    _month.value = latest
                    selectedDate = null
                    clearSelection()
                }
                shouldAutoFocusLatestMonth = false
            }
        }
    }

    /**
     * The active filter: kept across months and trips to Search or an edit. It's cleared when another
     * tab is picked ([LEFT_LEDGER]), or when the bottom bar brings back a fresh Ledger.
     */
    private val _filter = MutableStateFlow(LedgerFilter())
    val filter: StateFlow<LedgerFilter> = _filter.asStateFlow()

    val pendingSplits: StateFlow<Map<Long, PendingSplitInfo>> = combine(
        splitRepository.observePendingByExpenseId(),
        pendingDeleteIds
    ) { splits, hidden -> splits.filterKeys { it !in hidden } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val recentSplitPeople: StateFlow<List<String>> = splitRepository.observeRecentPeople()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun observeSplit(expenseId: Long): Flow<TransactionSplitWithShares?> =
        splitRepository.observeSplitForExpense(expenseId)

    fun saveSplit(expenseId: Long, draft: SplitDraft) {
        viewModelScope.launch { splitRepository.saveSplit(expenseId, draft) }
    }

    fun toggleSharePaid(shareId: Long, paid: Boolean) {
        viewModelScope.launch { splitRepository.setSharePaid(shareId, paid) }
    }

    fun markAllSharesPaid(splitId: Long) {
        viewModelScope.launch { splitRepository.markAllPaid(splitId) }
    }

    fun removeSplit(expenseId: Long, restoreOriginalAmount: Boolean = true) {
        viewModelScope.launch { splitRepository.removeSplit(expenseId, restoreOriginalAmount) }
    }

    val uiState: StateFlow<LedgerMonth> =
        combine(
            repository.getAllRecords(),
            accounts,
            _month,
            pendingDeleteIds,
            combine(_filter, pendingSplits, ::Pair)
        ) { records, accounts, month, pending, (filter, splits) ->
            Ledger.build(records, accounts, month, LocalDate.now(), pending, filter, splits)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                Ledger.build(emptyList(), emptyList(), YearMonth.now(), LocalDate.now())
            )

    /** Monthly: the year of the Ledger's month, under the same filter. */
    val year: StateFlow<LedgerYear> =
        combine(repository.getAllRecords(), _month, pendingDeleteIds, _filter) { records, month, pending, filter ->
            Ledger.year(records, month.year, LocalDate.now(), pending, filter)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                Ledger.year(emptyList(), YearMonth.now().year, LocalDate.now())
            )

    private val _expandedMonths = MutableStateFlow<Set<YearMonth>>(emptySet())
    /** Months on Monthly whose weeks are showing. */
    val expandedMonths: StateFlow<Set<YearMonth>> = _expandedMonths.asStateFlow()

    fun toggleMonthExpanded(month: YearMonth) = _expandedMonths.update { if (month in it) it - month else it + month }

    /** Steps Monthly a year, keeping the month, so Daily comes back on the same month. */
    fun nextYear() = shiftMonth(12)
    fun prevYear() = shiftMonth(-12)

    /** A month tapped on Monthly: the Ledger goes to it (the screen switches to Daily). */
    fun openMonth(month: YearMonth) = setMonthYear(month.year, month.monthValue)

    // State, not a one-off event: Daily isn't composed while Monthly shows, so an event would be lost.
    // Any change of month clears it.
    private val _scrollTo = MutableStateFlow<LocalDate?>(null)
    /** A day Daily should scroll to once, after a week is tapped on Monthly. */
    val scrollTo: StateFlow<LocalDate?> = _scrollTo.asStateFlow()

    /** A week tapped on Monthly: its month on Daily, scrolled to the week. */
    fun openWeek(month: YearMonth, week: LedgerWeek) {
        openMonth(month)
        _scrollTo.value = week.scrollTo
    }

    fun onScrolled() {
        _scrollTo.value = null
    }

    val filterChips: StateFlow<List<FilterChipUi>> = combine(_filter, accounts) { filter, accounts ->
        Ledger.filterChips(filter, accounts)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // ── Filter sheet ──────────────────────────────────────────────────────────

    /** What's ticked in the open filter sheet; applied only with Show. */
    private val _filterDraft = MutableStateFlow(LedgerFilter())
    val filterDraft: StateFlow<LedgerFilter> = _filterDraft.asStateFlow()

    private val sheetMonth = combine(_month, _filterDraft, pendingDeleteIds) { month, draft, pending -> Triple(month, draft, pending) }
    private val categoryLists = combine(expenseCategories, incomeCategories) { expense, income -> expense to income }

    val filterOptions: StateFlow<FilterOptions?> =
        combine(repository.getAllRecords(), accounts, categoryLists, sheetMonth) { records, accounts, (expense, income), (month, draft, pending) ->
            Ledger.filterOptions(records, accounts, expense, income, month, draft, pending)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Opens the sheet on the active filter. */
    fun startFilterDraft() {
        _filterDraft.value = _filter.value
    }

    fun toggleExpenseCategory(name: String) = _filterDraft.update { it.copy(expenseCategories = it.expenseCategories.toggle(name)) }
    fun toggleIncomeCategory(name: String) = _filterDraft.update { it.copy(incomeCategories = it.incomeCategories.toggle(name)) }
    fun toggleAccount(id: Long) = _filterDraft.update { it.copy(accountIds = it.accountIds.toggle(id)) }

    /** "Any" on the Expense or Income list: that list's choices off; the other keeps its own. */
    fun clearDraftCategories(income: Boolean) = _filterDraft.update {
        if (income) it.copy(incomeCategories = emptySet()) else it.copy(expenseCategories = emptySet())
    }
    fun clearDraftAccounts() = _filterDraft.update { it.copy(accountIds = emptySet()) }
    fun clearDraft() {
        _filterDraft.value = LedgerFilter()
    }

    fun applyFilterDraft() {
        _filter.value = _filterDraft.value
        clearSelection()
    }

    fun removeFilter(section: FilterSection) {
        _filter.update { it.without(section) }
        clearSelection()
    }

    fun clearFilter() {
        _filter.value = LedgerFilter()
        clearSelection()
    }

    private fun <T> Set<T>.toggle(item: T): Set<T> = if (item in this) this - item else this + item

    // ── Month navigation ──────────────────────────────────────────────────────

    fun nextMonth() = shiftMonth(1)
    fun prevMonth() = shiftMonth(-1)

    fun setMonthYear(year: Int, month: Int) {
        val safeMonth = month.coerceIn(1, 12)
        val safeYear = year.coerceIn(1900, 2100)
        shouldAutoFocusLatestMonth = false
        _month.value = YearMonth.of(safeYear, safeMonth)
        _scrollTo.value = null
        selectedDate = null
        clearSelection()
    }

    private fun shiftMonth(delta: Long) {
        shouldAutoFocusLatestMonth = false
        _month.value = _month.value.plusMonths(delta)
        _scrollTo.value = null
        selectedDate = null
        clearSelection()
    }

    // ── Delete with Undo ──────────────────────────────────────────────────────

    /** The delete the Undo snackbar is offering, if any. */
    val pendingDelete: StateFlow<UndoableAction?> = undoableActions.pending

    /** Hides [record] at once and offers Undo; see [UndoableActions]. */
    fun delete(record: ExpenseRecord) =
        undoableActions.delete(record, Ledger.deletedMessage(record, accounts.value))

    fun undoDelete(pending: UndoableAction) = undoableActions.undo(pending)

    fun commitPendingDelete() = undoableActions.commit()

    override fun onCleared() {
        commitPendingDelete()
    }

    fun onTransactionLongPress(id: Long) {
        if (!selectedTxIds.contains(id)) selectedTxIds.add(id)
    }

    fun toggleTransactionSelection(id: Long) {
        if (selectedTxIds.contains(id)) {
            selectedTxIds.remove(id)
        } else {
            selectedTxIds.add(id)
        }
    }

    fun clearSelection() {
        selectedTxIds.clear()
    }

    fun isSelectionMode(): Boolean = selectedTxIds.isNotEmpty()

    /** The selected Transactions among those the Ledger shows. */
    fun selectedTransactions(): List<ExpenseRecord> {
        val selected = selectedTxIds.toSet()
        return uiState.value.days.flatMap { day -> day.rows.map { it.record } }.filter { it.id in selected }
    }

    /** Deletes the selection at once, with no Undo: the confirm before it is the safety. */
    fun deleteSelectedTransactions() {
        val ids = selectedTxIds.toList()
        if (ids.isEmpty()) return
        commitPendingDelete()
        viewModelScope.launch {
            repository.deleteTransactionsByIds(ids)
            clearSelection()
        }
    }

    private val _batchMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** "Changed 4 Expenses · skipped 1 Transfer", once per batch change. */
    val batchMessages: SharedFlow<String> = _batchMessages.asSharedFlow()

    /** Selects every row the Ledger shows for its month. */
    fun selectAllInMonth() {
        val shown = uiState.value.days.flatMap { day -> day.rows.map { it.id } }
        selectedTxIds.addAll(shown.filterNot { it in selectedTxIds })
    }

    /** Applies [action] to the selected rows it fits, as the batch plan says, and reports what it did. */
    fun applyBatch(action: BatchAction) {
        val plan = Ledger.batchPlan(selectedTransactions(), action)
        clearSelection()
        val ids = plan.changeIds
        if (ids.isNotEmpty()) {
            viewModelScope.launch {
                when (action) {
                    is BatchAction.ChangeDate -> repository.updateTransactionsDateByIds(ids, action.date)
                    is BatchAction.ChangeCategory -> repository.updateTransactionsCategoryByIds(ids, action.category, action.type)
                    is BatchAction.ChangeAccount -> repository.updateTransactionsAssetByIds(ids, action.accountId)
                    is BatchAction.ChangeDescription -> repository.updateTransactionsDescriptionByIds(ids, action.description)
                }
            }
        }
        _batchMessages.tryEmit(plan.summary)
    }

    fun toggleBookmark(record: ExpenseRecord) {
        viewModelScope.launch {
            repository.setBookmarked(id = record.id, isBookmarked = !record.isBookmarked)
        }
    }

    companion object {
        /** Set on the Ledger's back-stack entry when another bottom-bar tab is picked. */
        const val LEFT_LEDGER = "leftLedger"
    }
}
