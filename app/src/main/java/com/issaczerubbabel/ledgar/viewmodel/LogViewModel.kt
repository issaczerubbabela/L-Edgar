package com.issaczerubbabel.ledgar.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.issaczerubbabel.ledgar.capture.CaptureConfirmation
import com.issaczerubbabel.ledgar.capture.CaptureConfirmer
import com.issaczerubbabel.ledgar.capture.CaptureDraftHandoff
import com.issaczerubbabel.ledgar.capture.notify.displayTitle
import com.issaczerubbabel.ledgar.data.bucket.BucketPreview
import com.issaczerubbabel.ledgar.data.bucket.BucketPreviewCalculator
import com.issaczerubbabel.ledgar.data.bucket.BucketPreviewContext
import com.issaczerubbabel.ledgar.data.bucket.BucketPreviewSource
import com.issaczerubbabel.ledgar.data.local.entity.AccountRecord
import com.issaczerubbabel.ledgar.data.local.entity.CapturedTransaction
import com.issaczerubbabel.ledgar.data.local.entity.ExpenseRecord
import com.issaczerubbabel.ledgar.data.local.entity.RecurringRule
import com.issaczerubbabel.ledgar.data.preferences.ReminderPreferences
import com.issaczerubbabel.ledgar.data.repository.AccountRepository
import com.issaczerubbabel.ledgar.data.repository.CaptureRepository
import com.issaczerubbabel.ledgar.data.repository.DropdownOptionRepository
import com.issaczerubbabel.ledgar.data.repository.ExpenseRepository
import com.issaczerubbabel.ledgar.data.repository.FundRepository
import com.issaczerubbabel.ledgar.data.repository.HoldingResult
import com.issaczerubbabel.ledgar.fund.EarmarkOffer
import com.issaczerubbabel.ledgar.fund.KeepEarmarked
import com.issaczerubbabel.ledgar.util.formatRupees
import com.issaczerubbabel.ledgar.data.repository.RecurringRepository
import com.issaczerubbabel.ledgar.data.repository.TransactionSplitRepository
import com.issaczerubbabel.ledgar.data.repository.UndoableActions
import com.issaczerubbabel.ledgar.ledger.Ledger
import com.issaczerubbabel.ledgar.split.SplitDraft
import com.issaczerubbabel.ledgar.split.SplitMath
import com.issaczerubbabel.ledgar.sync.SyncScheduler
import com.issaczerubbabel.ledgar.sync.SyncStatus
import com.issaczerubbabel.ledgar.util.CurrentDate
import com.issaczerubbabel.ledgar.util.DescriptionSuggestion
import com.issaczerubbabel.ledgar.util.DescriptionSuggestions
import com.issaczerubbabel.ledgar.util.KeypadAction
import com.issaczerubbabel.ledgar.util.RecurrenceCalculator
import com.issaczerubbabel.ledgar.util.RepeatSchedule
import com.issaczerubbabel.ledgar.util.TransactionType
import com.issaczerubbabel.ledgar.util.amountValue
import com.issaczerubbabel.ledgar.util.applyKeypadAction
import com.issaczerubbabel.ledgar.util.isAmountExpression
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** Which of the transaction's accounts an account pick applies to. */
enum class AccountTarget { Account, From, To }

@HiltViewModel
class LogViewModel @Inject constructor(
    private val repository: ExpenseRepository,
    accountRepository: AccountRepository,
    private val dropdownOptionRepository: DropdownOptionRepository,
    private val recurringRepository: RecurringRepository,
    private val syncScheduler: SyncScheduler,
    private val reminderPreferences: ReminderPreferences,
    bucketPreviewSource: BucketPreviewSource,
    private val savedStateHandle: SavedStateHandle,
    private val undoableActions: UndoableActions,
    private val captureRepository: CaptureRepository,
    private val captureConfirmer: CaptureConfirmer,
    private val captureDraftHandoff: CaptureDraftHandoff,
    private val fundRepository: FundRepository,
    private val splitRepository: TransactionSplitRepository,
    private val currentDate: CurrentDate
) : ViewModel() {

    val accounts: StateFlow<List<AccountRecord>> = accountRepository
        .getAllVisibleAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenseCategories: StateFlow<List<String>> = dropdownOptionRepository
        .getOptionsByType(TransactionType.EXPENSE_CATEGORY_OPTION)
        .map { options -> options.map { it.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val incomeCategories: StateFlow<List<String>> = dropdownOptionRepository
        .getOptionsByType(TransactionType.INCOME_CATEGORY_OPTION)
        .map { options -> options.map { it.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bucketContext: StateFlow<BucketPreviewContext?> = bucketPreviewSource.context
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val recentSplitPeople: StateFlow<List<String>> = splitRepository.observeRecentPeople()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Today's date, moving on at midnight while the screen is open. */
    var today by mutableStateOf(currentDate.now())
        private set

    private var dateState by mutableStateOf(
        LogDateState.restore(
            savedDate = savedStateHandle.get<String>(KEY_SELECTED_DATE),
            pinned = savedStateHandle.get<Boolean>(KEY_DATE_PINNED) ?: false,
            settled = savedStateHandle.get<Boolean>(KEY_DATE_SETTLED) ?: false
        )
    )

    /**
     * The date shown on the date pill: today, unless the user picked another date with [pickDate]
     * or the screen was opened on one (editing, copying, a Repeat rule, a capture, the Calendar).
     */
    val selectedDate: LocalDate get() = dateState.dateOn(today)

    /** Keeps only a pinned date in SavedStateHandle, so a restored screen never brings back an old today. */
    private fun updateDateState(next: LogDateState) {
        dateState = next
        if (next.pinned) savedStateHandle[KEY_SELECTED_DATE] = next.fixedDate.toString()
        else savedStateHandle.remove<String>(KEY_SELECTED_DATE)
        savedStateHandle[KEY_DATE_PINNED] = next.pinned
        savedStateHandle[KEY_DATE_SETTLED] = next.settled
    }

    /**
     * After a new Transfer out of a Fund's whole Account, the offer to keep that money earmarked
     * where it landed (ADR-0011). The save snackbar shows it with a "Keep earmarked" action.
     */
    var earmarkOffer by mutableStateOf<EarmarkOffer?>(null)
        private set

    /** The date the last successful save landed on, for the "Saved to <date>" snackbar. */
    var lastSavedDate by mutableStateOf<LocalDate?>(null)
        private set

    var selectedType by mutableStateOf(TransactionType.EXPENSE)
    var selectedCategory by mutableStateOf("")
    var selectedAccountId by mutableStateOf<Long?>(null)
    var selectedFromAccountId by mutableStateOf<Long?>(null)
    var selectedToAccountId by mutableStateOf<Long?>(null)
    var description by mutableStateOf("")

    /** The user picked the Category or Account themselves, so a Description suggestion leaves it alone. */
    private var categoryChosenByUser = false
    private var accountChosenByUser = false
    var amount by mutableStateOf("")
    var remarks by mutableStateOf("")
    var saveSuccess by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
    var syncStatus by mutableStateOf(SyncStatus.Idle)

    /** Null means Never. Only meaningful for a brand-new Transaction: repeat can't be added while editing. */
    var repeatFrequency by mutableStateOf<String?>(null)
    var repeatInterval by mutableStateOf(1)

    /** Optional split configured for this Expense (new, edit, or capture review). */
    var splitDraft by mutableStateOf<SplitDraft?>(null)
        private set
    private var hadExistingSplit = false
    private var splitEdited = false
    private var removeSplitOnSave = false

    /** Set by Save when the amount no longer matches the split; LogScreen opens the split editor. */
    var openSplitEditor by mutableStateOf(false)
        private set

    fun onSplitEditorOpened() {
        openSplitEditor = false
    }

    /** The amount was changed on an Expense that is already split, and the split hasn't been updated. */
    val splitNeedsRebalance: Boolean
        get() {
            val draft = splitDraft?.takeIf { selectedType == TransactionType.EXPENSE } ?: return false
            val typed = typedAmountPaise() ?: return false
            return SplitMath.needsRebalance(draft, typed)
        }

    private fun typedAmountPaise(): Long? {
        val evaluated = if (isAmountExpression(amount)) applyKeypadAction(amount, KeypadAction.Evaluate) else amount
        return evaluated.toDoubleOrNull()?.let(SplitMath::paise)
    }

    /** The rule behind the Transaction being edited, if any, so its cadence can be shown. */
    var editingRule by mutableStateOf<RecurringRule?>(null)
        private set

    /**
     * Opened from More > Repeating transactions: [RepeatEditMode.Occurrence] is "Edit & add" on a
     * waiting occurrence, [RepeatEditMode.Rule] edits the Repeat rule itself. Both close after saving.
     */
    val repeatEditMode: RepeatEditMode =
        RepeatEditMode.from(savedStateHandle.get<String>("repeatMode"), savedStateHandle.get<Long>("repeatRuleId"))
    private var repeatRule: RecurringRule? = null
    private var repeatOccurrenceDate: LocalDate? = null

    private var editingRecordId: Long? = null

    /**
     * Opened with Edit on a To review card: Save is that capture's Confirm, with the same learning,
     * Transfer pairing and Undo, and Back leaves it waiting.
     */
    val captureId: Long? = savedStateHandle.get<Long>("captureId")?.takeIf { it > 0L }
    val isCaptureMode: Boolean get() = captureId != null
    private var capture by mutableStateOf<CapturedTransaction?>(null)

    /** The "Always use this for <merchant>" box, offered only for a capture with a merchant. */
    var alwaysUse by mutableStateOf(false)

    /** The merchant's name for the "Always use this" box, or null when it can't be offered. */
    val alwaysUseMerchant: String?
        get() = capture?.takeIf { !it.merchantNorm.isNullOrBlank() }?.displayTitle()

    /** The record being edited, as first loaded: its amount is already in its bucket's spend. */
    private var editingOriginal by mutableStateOf<ExpenseRecord?>(null)
    private var hasStartedSyncObserver = false
    val isEditMode: Boolean get() = editingRecordId != null

    /** Editing, a capture, or one of the Repeat modes: the screen closes after Save instead of starting another. */
    val closesAfterSave: Boolean get() = isEditMode || isCaptureMode || repeatEditMode != RepeatEditMode.None

    init {
        val navId = savedStateHandle.get<Long>("transactionId")
        editingRecordId = navId?.takeIf { it > 0L }
        val copyTransactionId = savedStateHandle.get<Long>("copyTransactionId")?.takeIf { it > 0L }
        val copyDateMode = savedStateHandle.get<String>("copyDateMode") ?: "original"

        viewModelScope.launch { currentDate.today.collect { today = it } }

        if (captureId != null) {
            viewModelScope.launch { loadCapture(captureId) }
        } else if (repeatEditMode != RepeatEditMode.None) {
            viewModelScope.launch { loadRepeatRule(savedStateHandle.get<Long>("repeatRuleId") ?: return@launch) }
        } else if (editingRecordId != null) {
            viewModelScope.launch {
                val record = repository.getById(editingRecordId ?: return@launch)
                if (record == null) {
                    errorMessage = "Transaction not found"
                    return@launch
                }
                editingOriginal = record
                updateDateState(dateState.load(runCatching { LocalDate.parse(record.date) }.getOrNull()))
                selectedType = record.type
                selectedCategory = record.category
                selectedAccountId = when (record.type) {
                    TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.ADJUSTMENT -> record.accountId
                    else -> null
                }
                selectedFromAccountId = record.fromAccountId
                selectedToAccountId = record.toAccountId
                description = record.description
                amount = if (record.amount % 1.0 == 0.0) record.amount.toInt().toString() else record.amount.toString()
                remarks = record.remarks
                editingRule = record.recurringRuleId?.let { recurringRepository.getById(it) }
                val existingSplit = splitRepository.getSplitForExpense(record.id)
                if (existingSplit != null) {
                    splitDraft = existingSplit.toDraft()
                    hadExistingSplit = true
                }
            }
        } else if (copyTransactionId == null) {
            // Opened from an Account's page: start an Expense, Income or Transfer from that Account.
            val prefillType = savedStateHandle.get<String>("prefillType").orEmpty()
            val prefillAccountId = savedStateHandle.get<Long>("prefillAccountId")?.takeIf { it > 0L }
            if (prefillType in listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER)) {
                selectedType = prefillType
            }
            if (prefillAccountId != null) {
                if (selectedType == TransactionType.TRANSFER) selectedFromAccountId = prefillAccountId
                else selectedAccountId = prefillAccountId
            }
            // From the Calendar's "Add on <day>": that date for this Transaction only. Not pinned, so the
            // next one after saving starts on today again. Not reapplied over a date the user picked,
            // or after a save, when the screen comes back after the process was killed.
            savedStateHandle.get<String>("prefillDate")?.takeIf { it.isNotBlank() }
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?.let { updateDateState(dateState.prefill(it)) }
        } else {
            viewModelScope.launch {
                val source = repository.getById(copyTransactionId)
                if (source == null) {
                    errorMessage = "Transaction to copy not found"
                    return@launch
                }

                // Copy to today follows today, like a new Transaction.
                updateDateState(
                    dateState.load(
                        if (copyDateMode.equals("today", ignoreCase = true)) null
                        else runCatching { LocalDate.parse(source.date) }.getOrNull()
                    )
                )

                // Only Reconcile creates Balance adjustments, so a copy of one starts as an Expense.
                val isAdjustment = source.type == TransactionType.ADJUSTMENT
                selectedType = if (isAdjustment) TransactionType.EXPENSE else source.type
                selectedCategory = if (isAdjustment) "" else source.category
                selectedAccountId = when (source.type) {
                    TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.ADJUSTMENT -> source.accountId
                    else -> null
                }
                selectedFromAccountId = source.fromAccountId
                selectedToAccountId = source.toAccountId
                categoryChosenByUser = selectedCategory.isNotBlank()
                accountChosenByUser = selectedAccountId != null
                description = source.description
                val copiedAmount = if (isAdjustment) kotlin.math.abs(source.amount) else source.amount
                amount = if (copiedAmount % 1.0 == 0.0) copiedAmount.toInt().toString() else copiedAmount.toString()
                remarks = source.remarks
            }
        }
    }

    /** Fills the form from the capture, with the choices its card already had. */
    private suspend fun loadCapture(id: Long) {
        val found = captureRepository.getById(id)
        if (found == null || found.status !in CaptureForm.WAITING) {
            errorMessage = "This capture was already confirmed or dismissed"
            return
        }
        capture = found
        val form = CaptureForm.prefill(found, captureDraftHandoff.take(id), captureRepository.titleFor(found))
        updateDateState(dateState.prefill(form.date))
        selectedType = form.type
        selectedCategory = form.category
        selectedAccountId = form.accountId
        selectedFromAccountId = form.fromAccountId
        selectedToAccountId = form.toAccountId
        categoryChosenByUser = form.category.isNotBlank()
        accountChosenByUser = form.accountId != null
        description = form.description
        amount = if (form.amount % 1.0 == 0.0) form.amount.toLong().toString() else form.amount.toString()
        remarks = ""
        alwaysUse = form.alwaysUse
        splitDraft = form.splitDraft
        splitEdited = form.splitDraft != null
    }

    /** Fills the form from the rule's template, dated on its due occurrence (or its next date, for the rule). */
    private suspend fun loadRepeatRule(ruleId: Long) {
        val rule = recurringRepository.getById(ruleId)
        if (rule == null) {
            errorMessage = "Repeat rule not found"
            return
        }
        repeatRule = rule
        val next = LocalDate.parse(rule.nextDate)
        repeatOccurrenceDate = next
        updateDateState(dateState.prefill(next))
        selectedType = rule.type
        selectedCategory = rule.category
        selectedAccountId = if (rule.type == TransactionType.TRANSFER) null else rule.accountId
        selectedFromAccountId = rule.fromAccountId
        selectedToAccountId = rule.toAccountId
        description = rule.description
        amount = if (rule.amount % 1.0 == 0.0) rule.amount.toInt().toString() else rule.amount.toString()
        remarks = rule.remarks
        repeatFrequency = rule.frequency
        repeatInterval = rule.interval
    }

    fun save() {
        // The keypad works a sum out before it saves; this only covers a caller that didn't.
        if (isAmountExpression(amount)) amount = applyKeypadAction(amount, KeypadAction.Evaluate)
        val parsedAmount = amount.toDoubleOrNull()
        // A Balance adjustment is signed: negative lowers the balance.
        val isAdjustment = selectedType == TransactionType.ADJUSTMENT
        val allowZeroForSettledSplit = selectedType == TransactionType.EXPENSE &&
            splitDraft != null && splitDraft!!.effectiveExpensePaise == 0L
        if (parsedAmount == null || (if (isAdjustment) parsedAmount == 0.0 else if (allowZeroForSettledSplit) parsedAmount < 0.0 else parsedAmount <= 0.0)) {
            errorMessage = "Enter a valid amount"; return
        }
        if (splitNeedsRebalance) {
            errorMessage = "The amount changed: update the split to match"
            openSplitEditor = true
            return
        }
        if (isAdjustment) {
            if (selectedAccountId == null) { errorMessage = "Select an account"; return }
        } else if (selectedType == TransactionType.TRANSFER) {
            if (selectedFromAccountId == null) { errorMessage = "Select From Account"; return }
            if (selectedToAccountId == null) { errorMessage = "Select To Account"; return }
            if (selectedFromAccountId == selectedToAccountId) { errorMessage = "From and To accounts must differ"; return }
        } else {
            if (selectedCategory.isBlank()) { errorMessage = "Select a category"; return }
            if (selectedAccountId == null) { errorMessage = "Select an account"; return }
        }

        // Today as it is now, not when the screen opened: right even if the screen never redrew past midnight.
        val saveDate = dateState.dateOn(currentDate.now())

        if (isCaptureMode) {
            capture?.let { confirmCapture(it, parsedAmount, saveDate) }
            return
        }

        viewModelScope.launch {
            val baseRecord = editingRecordId?.let { repository.getById(it) }
            val accountNameById = accounts.value.associate { it.id to it.accountName }

            var record = ExpenseRecord(
                id = baseRecord?.id ?: 0,
                date = saveDate.toString(),
                type = selectedType,
                category = if (selectedType == TransactionType.TRANSFER) TransactionType.TRANSFER else selectedCategory,
                description = description,
                amount = parsedAmount,
                accountId = if (selectedType == TransactionType.TRANSFER) null else selectedAccountId,
                remarks = remarks,
                fromAccountId = when (selectedType) {
                    TransactionType.EXPENSE -> selectedAccountId
                    TransactionType.TRANSFER -> selectedFromAccountId
                    else -> null
                },
                toAccountId = when (selectedType) {
                    TransactionType.INCOME -> selectedAccountId
                    TransactionType.TRANSFER -> selectedToAccountId
                    else -> null
                },
                toAccountName = when (selectedType) {
                    TransactionType.TRANSFER -> selectedToAccountId?.let { accountNameById[it] }
                    else -> baseRecord?.toAccountName
                },
                isBookmarked = baseRecord?.isBookmarked ?: false,
                isSynced = false,
                remoteTimestamp = baseRecord?.remoteTimestamp,
                syncAction = if (isEditMode) "UPDATE" else "INSERT",
                recurringRuleId = baseRecord?.recurringRuleId
            )

            val rule = repeatRule
            if (repeatEditMode == RepeatEditMode.Rule && rule != null) {
                val frequency = repeatFrequency ?: rule.frequency
                recurringRepository.updateRule(
                    rule.copy(
                        type = record.type,
                        category = record.category,
                        description = record.description,
                        amount = record.amount,
                        accountId = record.accountId,
                        remarks = record.remarks,
                        fromAccountId = record.fromAccountId,
                        toAccountId = record.toAccountId,
                        frequency = frequency,
                        interval = repeatInterval,
                        anchorDay = RepeatSchedule.anchorDayFor(frequency, saveDate),
                        nextDate = saveDate.toString()
                    )
                )
                saveSuccess = true
                return@launch
            }
            if (repeatEditMode == RepeatEditMode.Occurrence && rule != null) {
                recurringRepository.saveEditedOccurrence(rule.id, repeatOccurrenceDate ?: saveDate, record)
                reminderPreferences.markLoggedToday(currentDate.now().toEpochDay())
                saveSuccess = true
                return@launch
            }

            val frequency = repeatFrequency
            if (!isEditMode && frequency != null) {
                val anchorDay = RepeatSchedule.anchorDayFor(frequency, saveDate)
                val ruleId = recurringRepository.createRule(
                    RecurringRule(
                        type = record.type,
                        category = record.category,
                        description = record.description,
                        amount = record.amount,
                        accountId = record.accountId,
                        remarks = record.remarks,
                        fromAccountId = record.fromAccountId,
                        toAccountId = record.toAccountId,
                        frequency = frequency,
                        interval = repeatInterval,
                        anchorDay = anchorDay,
                        startDate = record.date,
                        nextDate = RecurrenceCalculator.nextAfter(saveDate, frequency, repeatInterval, anchorDay).toString(),
                        createdAt = currentDate.now().toString()
                    )
                )
                record = record.copy(recurringRuleId = ruleId)
            }

            val activeSplit = splitDraft.takeIf { selectedType == TransactionType.EXPENSE }
            val effectiveAmount = if (activeSplit != null && splitEdited) {
                SplitMath.rupees(activeSplit.effectiveExpensePaise)
            } else {
                parsedAmount
            }
            record = record.copy(amount = effectiveAmount)

            if (isEditMode) {
                repository.update(record)
                if (activeSplit != null && splitEdited) {
                    splitRepository.saveSplit(record.id, activeSplit)
                } else if (removeSplitOnSave || (hadExistingSplit && selectedType != TransactionType.EXPENSE)) {
                    splitRepository.removeSplit(record.id, restoreOriginalAmount = false)
                }
            } else {
                val savedId = repository.save(record)
                if (activeSplit != null) {
                    splitRepository.saveSplit(savedId, activeSplit)
                }
                // A backdated entry logged tonight still counts as logged today.
                reminderPreferences.markLoggedToday(currentDate.now().toEpochDay())
            }

            if (!isEditMode) {
                earmarkOffer = if (record.type == TransactionType.TRANSFER) {
                    KeepEarmarked.offerFor(record, fundRepository.getSnapshot(), accountNameById)
                } else {
                    null
                }
                lastSavedDate = saveDate
                resetForm()
            }
            saveSuccess = true
        }
    }

    /** Save from a capture is its Confirm, offering Undo on To review once this screen closes. */
    private fun confirmCapture(capture: CapturedTransaction, parsedAmount: Double, date: LocalDate) {
        val edits = CaptureForm.toEdits(
            capture = capture,
            type = selectedType,
            category = selectedCategory,
            accountId = selectedAccountId,
            fromAccountId = selectedFromAccountId,
            toAccountId = selectedToAccountId,
            // Left empty, the Description is the bank's own text, as on the card.
            description = description.trim().ifEmpty { capture.displayTitle() },
            remarks = remarks,
            amount = parsedAmount,
            date = date,
            alwaysUse = alwaysUse && alwaysUseMerchant != null,
            splitDraft = splitDraft.takeIf { selectedType == TransactionType.EXPENSE }
        ) ?: run { errorMessage = "Select an account"; return }
        val accountNames = accounts.value.associate { it.id to it.accountName }
        viewModelScope.launch {
            captureConfirmer.confirm(listOf(CaptureConfirmation(capture, edits, edits.description)), accountNames)
            saveSuccess = true
        }
    }

    fun setRepeat(frequency: String?, interval: Int) {
        repeatFrequency = frequency
        repeatInterval = interval
    }

    /**
     * Total paid in paise to pass into SplitEditorSheet: the split's total, or the total the typed
     * amount implies when it was changed on an Expense already split, else the keypad amount.
     */
    fun splitEditorTotalPaise(): Long {
        splitDraft?.let { draft ->
            val typed = typedAmountPaise()
            return if (typed != null && splitNeedsRebalance) SplitMath.totalForLoggedAmount(draft, typed) else draft.totalPaidPaise
        }
        return typedAmountPaise()?.takeIf { it > 0L } ?: 0L
    }

    fun applySplit(draft: SplitDraft) {
        splitDraft = draft
        splitEdited = true
        removeSplitOnSave = false
        val logged = SplitMath.rupees(draft.effectiveExpensePaise)
        amount = if (logged % 1.0 == 0.0) logged.toLong().toString() else logged.toString()
    }

    /** Editing the keypad amount on a brand-new Expense invalidates a previously configured split draft. */
    fun onAmountKeypadAction(action: KeypadAction) {
        val next = applyKeypadAction(amount, action)
        if (next != amount && splitDraft != null && !isEditMode) {
            splitDraft = null
            splitEdited = false
        }
        amount = next
    }

    fun clearSplit(restoreOriginalTotal: Boolean = true) {
        // A changed amount is what the user wants logged once the split is gone, so it stays.
        val original = splitDraft?.totalPaidPaise?.takeUnless { splitNeedsRebalance }
        splitDraft = null
        splitEdited = true
        removeSplitOnSave = hadExistingSplit
        if (restoreOriginalTotal && original != null && original > 0L) {
            val restored = SplitMath.rupees(original)
            amount = if (restored % 1.0 == 0.0) restored.toLong().toString() else restored.toString()
        }
    }

    /** Called when the user picks a date from the date pill's picker. */
    fun pickDate(date: LocalDate) {
        updateDateState(dateState.pick(date, currentDate.now()))
    }

    fun deleteCurrent() {
        val id = editingRecordId ?: return
        viewModelScope.launch {
            val current = repository.getById(id)
            if (current == null) {
                errorMessage = "Transaction not found"
                return@launch
            }

            // The screen closes; the one underneath offers Undo.
            undoableActions.delete(current, Ledger.deletedMessage(current, accounts.value))

            saveSuccess = true
        }
    }

    fun resetSaveSuccess() { saveSuccess = false }

    fun clearEarmarkOffer() { earmarkOffer = null }

    /** Adds or raises the Fund's fixed holding where [offer]'s money landed. Says what it did, for the snackbar. */
    suspend fun keepEarmarked(offer: EarmarkOffer): String {
        // In the ViewModel's scope, so the holding is saved even if the screen stops waiting.
        val result = viewModelScope.async {
            fundRepository.saveHolding(KeepEarmarked.holdingFor(offer, fundRepository.getSnapshot()))
        }.await()
        return if (result is HoldingResult.Saved) {
            "Kept ${formatRupees(offer.amount)} of ${offer.toAccountName} for ${offer.fundName}"
        } else {
            "Couldn't keep it earmarked: ${offer.toAccountName} is held by another Fund"
        }
    }
    fun clearError() { errorMessage = null }

    fun retrySync() {
        viewModelScope.launch { syncScheduler.retrySync() }
    }

    /**
     * Creates a category on the type currently selected without leaving the screen, or selects
     * the existing one. If the type changes while the insert is in flight the new category
     * belongs to the old type's list, so it is not selected under the new one.
     */
    fun addCategoryInline(name: String) {
        val typeAtRequest = selectedType
        viewModelScope.launch {
            val category = dropdownOptionRepository
                .addOptionIfAbsent(TransactionType.categoryOptionType(typeAtRequest), name)
                ?: return@launch
            if (selectedType == typeAtRequest) selectedCategory = category
        }
    }

    fun chooseCategory(category: String) {
        selectedCategory = category
        categoryChosenByUser = true
    }

    /**
     * Switching type clears the Category and Accounts, and with them the user's choices. A
     * capture keeps its own Account, on the side the bank's direction puts it.
     */
    fun selectType(type: String) {
        val captured = capture
        val captureSide = captured?.let {
            CaptureForm.captureSideAccountId(it, selectedType, selectedAccountId, selectedFromAccountId, selectedToAccountId)
        }
        selectedType = type
        selectedCategory = if (type == TransactionType.TRANSFER) TransactionType.TRANSFER else ""
        selectedAccountId = null
        selectedFromAccountId = null
        selectedToAccountId = null
        categoryChosenByUser = false
        accountChosenByUser = false
        if (type != TransactionType.EXPENSE) {
            splitDraft = null
            if (hadExistingSplit) removeSplitOnSave = true
        }
        if (captured != null && captureSide != null) {
            val placed = CaptureForm.place(captured, type, captureSide, otherAccountId = null)
            selectedAccountId = placed.accountId
            selectedFromAccountId = placed.fromAccountId
            selectedToAccountId = placed.toAccountId
        }
    }

    // Bumped after each save, so the Description just used is offered next time.
    private val descriptionUsesVersion = MutableStateFlow(0)

    /**
     * Up to five Descriptions used before that match what's typed, for an Expense or Income. The
     * ranking runs off the main thread, a moment after typing stops.
     */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val descriptionSuggestions: StateFlow<List<DescriptionSuggestion>> = combine(
        snapshotFlow { selectedType }.combine(descriptionUsesVersion) { type, _ -> type }.mapLatest { type ->
            type to if (type == TransactionType.EXPENSE || type == TransactionType.INCOME) repository.descriptionUses(type) else emptyList()
        },
        snapshotFlow { description }.debounce(150),
        expenseCategories,
        incomeCategories,
        accounts
    ) { (type, uses), query, expense, income, accountList ->
        val categories = if (type == TransactionType.INCOME) income else expense
        DescriptionSuggestions.suggest(uses, query, categories.toSet(), accountList.map { it.id }.toSet(), currentDate.now())
            .filterNot { it.description.equals(query.trim(), ignoreCase = true) }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Fills the Description from [suggestion], and its Category and Account where the user hasn't
     * picked one. Returns what else it filled, for TalkBack ("Filled Food and HDFC Savings"), or null.
     */
    fun applySuggestion(suggestion: DescriptionSuggestion): String? {
        val fill = DescriptionSuggestions.fill(suggestion, categoryChosenByUser, accountChosenByUser, isEditMode)
        description = fill.description
        fill.category?.let { selectedCategory = it }
        fill.accountId?.let { selectedAccountId = it }
        val filled = listOfNotNull(fill.category, fill.accountId?.let { id -> accounts.value.firstOrNull { it.id == id }?.accountName })
        return filled.takeIf { it.isNotEmpty() }?.joinToString(" and ", prefix = "Filled ")
    }

    fun setAccount(target: AccountTarget, accountId: Long) {
        when (target) {
            AccountTarget.Account -> {
                selectedAccountId = accountId
                accountChosenByUser = true
            }
            AccountTarget.From -> selectedFromAccountId = accountId
            AccountTarget.To -> selectedToAccountId = accountId
        }
    }

    /** The bucket this transaction would land in, counting the amount typed so far. */
    fun bucketPreview(context: BucketPreviewContext?): BucketPreview? = BucketPreviewCalculator.preview(
        context = context,
        type = selectedType,
        category = selectedCategory,
        date = selectedDate,
        draftAmount = amountValue(amount, allowNegative = selectedType == TransactionType.ADJUSTMENT) ?: 0.0,
        original = editingOriginal
    )

    fun startSyncStatusObserver() {
        if (hasStartedSyncObserver) return
        hasStartedSyncObserver = true
        observeSyncStatus()
    }

    private fun resetForm() {
        updateDateState(dateState.afterSave())
        selectedType = TransactionType.EXPENSE
        selectedCategory = ""
        selectedAccountId = null
        selectedFromAccountId = null
        selectedToAccountId = null
        description = ""
        amount = ""
        remarks = ""
        repeatFrequency = null
        repeatInterval = 1
        splitDraft = null
        hadExistingSplit = false
        splitEdited = false
        removeSplitOnSave = false
        categoryChosenByUser = false
        accountChosenByUser = false
        descriptionUsesVersion.value++
    }

    private fun observeSyncStatus() {
        viewModelScope.launch {
            syncScheduler.transactionSyncStatus.collect { syncStatus = it }
        }
    }

    private companion object {
        const val KEY_SELECTED_DATE = "logSelectedDate"
        const val KEY_DATE_PINNED = "logDatePinned"
        const val KEY_DATE_SETTLED = "logDateSettled"
    }
}

/** How Add Transaction was opened from More > Repeating transactions, if it was. */
enum class RepeatEditMode {
    None, Occurrence, Rule;

    companion object {
        fun from(mode: String?, ruleId: Long?): RepeatEditMode = when {
            ruleId == null || ruleId <= 0L -> None
            mode == "rule" -> Rule
            mode == "occurrence" -> Occurrence
            else -> None
        }
    }
}
