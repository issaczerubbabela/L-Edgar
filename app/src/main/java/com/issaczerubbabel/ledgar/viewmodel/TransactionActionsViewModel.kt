package com.issaczerubbabel.ledgar.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.issaczerubbabel.ledgar.data.local.entity.AccountRecord
import com.issaczerubbabel.ledgar.data.local.entity.ExpenseRecord
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitWithShares
import com.issaczerubbabel.ledgar.data.repository.AccountRepository
import com.issaczerubbabel.ledgar.data.repository.ExpenseRepository
import com.issaczerubbabel.ledgar.data.repository.TransactionSplitRepository
import com.issaczerubbabel.ledgar.data.repository.UndoableAction
import com.issaczerubbabel.ledgar.data.repository.UndoableActions
import com.issaczerubbabel.ledgar.ledger.Ledger
import com.issaczerubbabel.ledgar.split.SplitDraft
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the transaction sheet does on screens outside the Ledger: Search, Bookmarks, an Account's page. */
@HiltViewModel
class TransactionActionsViewModel @Inject constructor(
    private val repository: ExpenseRepository,
    accountRepository: AccountRepository,
    private val splitRepository: TransactionSplitRepository,
    private val undoableActions: UndoableActions
) : ViewModel() {

    /** For the Account names a Transaction's rows and sheet show. */
    val accounts: StateFlow<List<AccountRecord>> = accountRepository
        .getAllAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentSplitPeople: StateFlow<List<String>> = splitRepository
        .observeRecentPeople()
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

    fun toggleBookmark(transaction: ExpenseRecord) {
        viewModelScope.launch { repository.setBookmarked(id = transaction.id, isBookmarked = !transaction.isBookmarked) }
    }

    /** The delete the Undo snackbar is offering, if any. */
    val pendingDelete: StateFlow<UndoableAction?> = undoableActions.pending

    /** Hides [transaction] everywhere at once and offers Undo; see [UndoableActions]. */
    fun delete(transaction: ExpenseRecord) =
        undoableActions.delete(transaction, Ledger.deletedMessage(transaction, accounts.value))

    fun undoDelete(delete: UndoableAction) = undoableActions.undo(delete)

    fun commitPendingDelete() = undoableActions.commit()

    override fun onCleared() {
        commitPendingDelete()
    }
}
