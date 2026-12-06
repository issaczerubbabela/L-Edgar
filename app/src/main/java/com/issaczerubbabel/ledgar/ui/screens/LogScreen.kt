package com.issaczerubbabel.ledgar.ui.screens

import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import com.issaczerubbabel.ledgar.viewmodel.RepeatEditMode
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.issaczerubbabel.ledgar.data.local.entity.AccountRecord
import com.issaczerubbabel.ledgar.ui.components.AmountDisplay
import com.issaczerubbabel.ledgar.ui.components.BucketPreviewSlot
import com.issaczerubbabel.ledgar.ui.components.ChipRow
import com.issaczerubbabel.ledgar.ui.components.ChipSpec
import com.issaczerubbabel.ledgar.ui.components.NumericKeypad
import com.issaczerubbabel.ledgar.ui.components.OptionPickerSheet
import com.issaczerubbabel.ledgar.ui.components.PickerOption
import com.issaczerubbabel.ledgar.ui.components.SingleDatePickerDialog
import com.issaczerubbabel.ledgar.ui.components.SplitEditorSheet
import com.issaczerubbabel.ledgar.split.SplitMath
import com.issaczerubbabel.ledgar.util.formatRupeesExact
import com.issaczerubbabel.ledgar.util.DescriptionSuggestion
import com.issaczerubbabel.ledgar.util.RecurrenceCalculator
import com.issaczerubbabel.ledgar.util.RecurrenceFrequency
import com.issaczerubbabel.ledgar.util.TransactionType
import com.issaczerubbabel.ledgar.util.KeypadAction
import com.issaczerubbabel.ledgar.util.amountValue
import com.issaczerubbabel.ledgar.util.applyKeypadAction
import com.issaczerubbabel.ledgar.util.isAmountExpression
import com.issaczerubbabel.ledgar.viewmodel.AccountTarget
import com.issaczerubbabel.ledgar.viewmodel.LogViewModel
import com.issaczerubbabel.ledgar.sync.SyncStatus
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private sealed interface LogSheet {
    data object Category : LogSheet
    data class Account(val target: AccountTarget) : LogSheet
    data object Note : LogSheet
    data object Repeat : LogSheet
    data object Split : LogSheet
}

/** [PickerOption.key] for each Repeat choice; "NEVER" carries no frequency. */
private val repeatPickerOptions = listOf(
    PickerOption(key = "NEVER", label = "Never"),
    PickerOption(key = "${RecurrenceFrequency.WEEKLY}:1", label = "Weekly"),
    PickerOption(key = "${RecurrenceFrequency.WEEKLY}:2", label = "Every 2 weeks"),
    PickerOption(key = "${RecurrenceFrequency.MONTHLY}:1", label = "Monthly"),
    PickerOption(key = "${RecurrenceFrequency.MONTHLY}:3", label = "Every 3 months"),
    PickerOption(key = "${RecurrenceFrequency.YEARLY}:1", label = "Yearly")
)

private fun repeatKeyOf(frequency: String?, interval: Int): String =
    if (frequency == null) "NEVER" else "$frequency:$interval"

private fun parseRepeatKey(key: String): Pair<String?, Int> {
    if (key == "NEVER") return null to 1
    val (frequency, interval) = key.split(":")
    return frequency to interval.toInt()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogScreen(
    showEnterAppButton: Boolean = false,
    onEnterApp: () -> Unit = {},
    onBack: () -> Unit = {},
    onSaved: () -> Unit = {},
    onOpenRepeatRule: (Long) -> Unit = {},
    vm: LogViewModel = hiltViewModel()
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showDatePicker by remember { mutableStateOf(false) }
    var activeSheet by remember { mutableStateOf<LogSheet?>(null) }
    var savePulseSignal by remember { mutableIntStateOf(0) }
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val expenseCategories by vm.expenseCategories.collectAsStateWithLifecycle()
    val incomeCategories by vm.incomeCategories.collectAsStateWithLifecycle()
    val descriptionSuggestions by vm.descriptionSuggestions.collectAsStateWithLifecycle()
    val bucketContext by vm.bucketContext.collectAsStateWithLifecycle()
    val recentSplitPeople by vm.recentSplitPeople.collectAsStateWithLifecycle()

    // Save on a split Expense whose amount changed: re-balance the split before it saves.
    LaunchedEffect(vm.openSplitEditor) {
        if (vm.openSplitEditor) {
            activeSheet = LogSheet.Split
            vm.onSplitEditorOpened()
        }
    }

    BackHandler(
        enabled = !showDatePicker && activeSheet == null,
        onBack = onBack
    )

    LaunchedEffect(Unit) {
        vm.startSyncStatusObserver()
    }

    LaunchedEffect(vm.saveSuccess) {
        if (vm.saveSuccess) {
            savePulseSignal++
            if (vm.closesAfterSave) {
                onSaved()
            } else {
                val savedDate = vm.lastSavedDate
                val message = if (savedDate != null && savedDate != vm.today) {
                    "Saved to ${savedDate.format(DateTimeFormatter.ofPattern("EEE, dd MMM"))}"
                } else {
                    "Transaction saved"
                }
                val offer = vm.earmarkOffer
                if (offer != null) {
                    // A Transfer out of a Fund's whole Account released that money; offer to keep it labelled.
                    vm.clearEarmarkOffer()
                    val result = snackbarHostState.showSnackbar(
                        message = "$message. ${offer.message}",
                        actionLabel = "Keep earmarked",
                        withDismissAction = true,
                        duration = SnackbarDuration.Long
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        snackbarHostState.showSnackbar(vm.keepEarmarked(offer))
                    }
                } else {
                    snackbarHostState.showSnackbar(message)
                }
            }
            vm.resetSaveSuccess()
        }
    }
    LaunchedEffect(vm.errorMessage) {
        vm.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearError()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { scaffoldPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding)
        ) {
            LogTopBar(
                title = when {
                    vm.isCaptureMode -> "Review capture"
                    vm.repeatEditMode == RepeatEditMode.Rule -> "Edit Repeat rule"
                    vm.repeatEditMode == RepeatEditMode.Occurrence -> "Add repeating transaction"
                    else -> null
                },
                isEditMode = vm.isEditMode,
                showEnterAppButton = showEnterAppButton,
                syncStatus = vm.syncStatus,
                onRetrySync = vm::retrySync,
                onBack = onBack,
                onEnterApp = onEnterApp,
                onDeleteClick = vm::deleteCurrent
            )

            val transferContext = if (vm.selectedType == TransactionType.TRANSFER) {
                val from = accounts.nameOf(vm.selectedFromAccountId)
                val to = accounts.nameOf(vm.selectedToAccountId)
                if (from != null || to != null) "${from ?: "?"} → ${to ?: "?"}" else null
            } else {
                null
            }

            DatePillRow(
                date = vm.selectedDate,
                isToday = vm.selectedDate == vm.today,
                contextText = transferContext,
                onClick = { showDatePicker = true }
            )

            BucketPreviewSlot(preview = vm.bucketPreview(bucketContext))

            val isAdjustment = vm.selectedType == TransactionType.ADJUSTMENT
            if (isAdjustment) {
                Text(
                    text = TransactionType.label(TransactionType.ADJUSTMENT),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            } else TypeRow(
                selectedType = vm.selectedType,
                onSelect = vm::selectType
            )

            AmountDisplay(
                amount = vm.amount,
                type = vm.selectedType,
                pulseSignal = savePulseSignal,
                allowNegative = isAdjustment,
                modifier = Modifier.weight(1f)
            )

            vm.splitDraft?.takeIf { vm.selectedType == TransactionType.EXPENSE }?.let { split ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    onClick = { activeSheet = LogSheet.Split },
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (vm.splitNeedsRebalance) {
                            "Split: amount changed · tap to update"
                        } else {
                            "Split: ${formatRupeesExact(SplitMath.rupees(split.selfSharePaise))} yours · ${formatRupeesExact(SplitMath.rupees(split.pendingPaise))} owed"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            val isTransfer = vm.selectedType == TransactionType.TRANSFER
            val accountName = accounts.nameOf(vm.selectedAccountId)
            val fromName = accounts.nameOf(vm.selectedFromAccountId)
            val toName = accounts.nameOf(vm.selectedToAccountId)
            val hasNote = vm.description.isNotBlank() || vm.remarks.isNotBlank()
            val activeRule = vm.editingRule
            val repeatLabel = when {
                activeRule != null -> "Repeats ${RecurrenceCalculator.label(activeRule.frequency, activeRule.interval).lowercase()} · Edit rule"
                vm.repeatFrequency != null -> RecurrenceCalculator.label(vm.repeatFrequency!!, vm.repeatInterval)
                else -> "Repeat"
            }
            // A new Transaction can start repeating; an edited one only links to the rule it came from.
            // "Edit & add" saves one occurrence, so it has no Repeat chip of its own.
            // A capture becomes one Transaction: its Confirm can't start a Repeat.
            val showRepeatChip = !isAdjustment && !vm.isCaptureMode && when (vm.repeatEditMode) {
                RepeatEditMode.Rule -> true
                RepeatEditMode.Occurrence -> false
                RepeatEditMode.None -> !vm.isEditMode || activeRule != null
            }
            val showSplitChip = vm.selectedType == TransactionType.EXPENSE && vm.repeatEditMode == RepeatEditMode.None
            val splitChipLabel = vm.splitDraft?.let {
                if (it.pendingPaise > 0L) "Split · ${formatRupeesExact(SplitMath.rupees(it.pendingPaise))} owed"
                else "Split · Settled"
            } ?: "Split"

            ChipRow(
                primaryChips = if (isTransfer) {
                    listOf(
                        ChipSpec(fromName ?: "From account", fromName != null) {
                            activeSheet = LogSheet.Account(AccountTarget.From)
                        },
                        ChipSpec(toName ?: "To account", toName != null) {
                            activeSheet = LogSheet.Account(AccountTarget.To)
                        }
                    )
                } else if (isAdjustment) {
                    listOf(
                        ChipSpec(accountName ?: "Account", accountName != null) {
                            activeSheet = LogSheet.Account(AccountTarget.Account)
                        }
                    )
                } else {
                    listOf(
                        ChipSpec(vm.selectedCategory.ifBlank { "Category" }, vm.selectedCategory.isNotBlank()) {
                            activeSheet = LogSheet.Category
                        },
                        ChipSpec(accountName ?: "Account", accountName != null) {
                            activeSheet = LogSheet.Account(AccountTarget.Account)
                        }
                    )
                },
                swapKey = isTransfer,
                trailingChips = listOfNotNull(
                    if (showSplitChip) {
                        ChipSpec(splitChipLabel, vm.splitDraft != null) {
                            if (vm.splitEditorTotalPaise() > 0L) {
                                activeSheet = LogSheet.Split
                            } else {
                                vm.errorMessage = "Enter the total amount first to split"
                            }
                        }
                    } else null,
                    if (showRepeatChip) {
                        ChipSpec(repeatLabel, activeRule != null || vm.repeatFrequency != null) {
                            if (activeRule != null) onOpenRepeatRule(activeRule.id) else activeSheet = LogSheet.Repeat
                        }
                    } else null,
                    ChipSpec(if (hasNote) "Note added" else "+ Note", hasNote) {
                        activeSheet = LogSheet.Note
                    }
                )
            )

            // Opened from a To review card: the same "Always use" as on the card.
            vm.alwaysUseMerchant?.let { merchant ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = vm.alwaysUse, role = Role.Checkbox, onValueChange = { vm.alwaysUse = it })
                        .padding(horizontal = 4.dp)
                ) {
                    Checkbox(checked = vm.alwaysUse, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                    Text(
                        "Always use this for $merchant",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            val hasExpression = isAmountExpression(vm.amount)
            NumericKeypad(
                onAction = vm::onAmountKeypadAction,
                onCommit = {
                    // "=" works the sum out first; the next tap saves.
                    if (hasExpression) {
                        vm.amount = applyKeypadAction(vm.amount, KeypadAction.Evaluate)
                        savePulseSignal++
                    } else {
                        vm.save()
                    }
                },
                commitEnabled = if (hasExpression) amountValue(vm.amount, allowNegative = isAdjustment) != null else vm.amount.isNotBlank(),
                hasExpression = hasExpression
            )
        }
    }

    when (val sheet = activeSheet) {
        LogSheet.Category -> {
            val categories = if (vm.selectedType == TransactionType.INCOME) incomeCategories else expenseCategories
            OptionPickerSheet(
                title = "Category",
                options = categories.map { PickerOption(it) },
                selectedKey = vm.selectedCategory,
                onSelect = {
                    vm.chooseCategory(it)
                    activeSheet = null
                },
                onCreate = {
                    vm.addCategoryInline(it)
                    activeSheet = null
                },
                onDismiss = { activeSheet = null },
                manageHint = "Reorder or delete in More → Dropdowns"
            )
        }

        is LogSheet.Account -> {
            val (title, selectedId) = when (sheet.target) {
                AccountTarget.Account -> "Account" to vm.selectedAccountId
                AccountTarget.From -> "From Account" to vm.selectedFromAccountId
                AccountTarget.To -> "To Account" to vm.selectedToAccountId
            }
            OptionPickerSheet(
                title = title,
                options = accounts.map { PickerOption(key = it.id.toString(), label = it.accountName) },
                selectedKey = selectedId?.toString(),
                onSelect = { key ->
                    key.toLongOrNull()?.let { vm.setAccount(sheet.target, it) }
                    activeSheet = null
                },
                onDismiss = { activeSheet = null },
                manageHint = "Add accounts from the Accounts tab"
            )
        }

        LogSheet.Note -> NoteSheet(
            description = vm.description,
            remarks = vm.remarks,
            suggestions = descriptionSuggestions,
            accountNames = accounts.associate { it.id to it.accountName },
            onPickSuggestion = vm::applySuggestion,
            onDescriptionChange = { vm.description = it },
            onRemarksChange = { vm.remarks = it },
            onDismiss = { activeSheet = null }
        )

        LogSheet.Repeat -> OptionPickerSheet(
            title = "Repeat",
            // A Repeat rule always repeats: it is paused or deleted on its own screen, not set to Never.
            options = if (vm.repeatEditMode == RepeatEditMode.Rule) repeatPickerOptions.drop(1) else repeatPickerOptions,
            selectedKey = repeatKeyOf(vm.repeatFrequency, vm.repeatInterval),
            onSelect = { key ->
                val (frequency, interval) = parseRepeatKey(key)
                vm.setRepeat(frequency, interval)
                activeSheet = null
            },
            onDismiss = { activeSheet = null }
        )

        LogSheet.Split -> {
            val totalPaise = vm.splitEditorTotalPaise()
            if (totalPaise > 0L) {
                SplitEditorSheet(
                    totalPaidPaise = totalPaise,
                    initialDraft = vm.splitDraft,
                    recentPeople = recentSplitPeople,
                    confirmLabel = if (vm.splitDraft != null) "Update split" else "Apply split",
                    onConfirm = { draft ->
                        vm.applySplit(draft)
                        activeSheet = null
                    },
                    onRemove = vm.splitDraft?.let {
                        {
                            vm.clearSplit(restoreOriginalTotal = true)
                            activeSheet = null
                        }
                    },
                    onDismiss = { activeSheet = null }
                )
            } else {
                activeSheet = null
            }
        }

        null -> Unit
    }

    if (showDatePicker) {
        SingleDatePickerDialog(
            initialDate = vm.selectedDate,
            onDismiss = { showDatePicker = false },
            onConfirm = { vm.pickDate(it); showDatePicker = false }
        )
    }
}

private fun List<AccountRecord>.nameOf(id: Long?): String? = firstOrNull { it.id == id }?.accountName

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogTopBar(
    title: String?,
    isEditMode: Boolean,
    showEnterAppButton: Boolean,
    syncStatus: SyncStatus,
    onRetrySync: () -> Unit,
    onBack: () -> Unit,
    onEnterApp: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
        }
        Spacer(Modifier.weight(1f))
        SyncStatusIndicator(status = syncStatus, onRetry = onRetrySync)
        if (isEditMode) {
            IconButton(onClick = onDeleteClick) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete transaction")
            }
        }
        if (showEnterAppButton) {
            Spacer(Modifier.width(8.dp))
            Button(onClick = onEnterApp) {
                Text("Enter App")
            }
        }
    }
}

@Composable
private fun DatePillRow(date: LocalDate, isToday: Boolean, contextText: String?, onClick: () -> Unit) {
    val containerColor = if (isToday) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.tertiaryContainer
    val contentColor = if (isToday) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onTertiaryContainer
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.CalendarMonth,
                    contentDescription = if (isToday) "Change date" else "Change date, currently kept on ${date.format(DateTimeFormatter.ofPattern("d MMMM yyyy"))}",
                    tint = contentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isToday) "Today" else date.format(DateTimeFormatter.ofPattern("EEE, dd MMM yyyy")),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor
                )
            }
            if (contextText != null) {
                Text(
                    text = contextText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TypeRow(selectedType: String, onSelect: (String) -> Unit) {
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        val types = listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER)
        types.forEachIndexed { index, label ->
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(index, types.size),
                selected = selectedType == label,
                onClick = { onSelect(label) },
                label = { Text(label) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteSheet(
    description: String,
    remarks: String,
    suggestions: List<DescriptionSuggestion>,
    accountNames: Map<Long, String>,
    onPickSuggestion: (DescriptionSuggestion) -> String?,
    onDescriptionChange: (String) -> Unit,
    onRemarksChange: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // What the last picked suggestion filled, read out by TalkBack and shown under the chips.
    var filledNote by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    // Held here so a picked suggestion puts the cursor after the text, not where the typing stopped.
    var descriptionField by remember { mutableStateOf(TextFieldValue(description, TextRange(description.length))) }
    LaunchedEffect(description) {
        if (description != descriptionField.text) descriptionField = TextFieldValue(description, TextRange(description.length))
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Note", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = descriptionField,
                onValueChange = {
                    descriptionField = it
                    onDescriptionChange(it.text)
                },
                label = { Text("Description") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
            if (suggestions.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(suggestions, key = { it.description.lowercase() }) { suggestion ->
                        val label = listOfNotNull(suggestion.description, suggestion.category).joinToString(" · ")
                        val spoken = listOfNotNull(suggestion.description, suggestion.category, suggestion.accountId?.let { accountNames[it] })
                            .joinToString(", ", prefix = "Use ")
                        SuggestionChip(
                            onClick = { filledNote = onPickSuggestion(suggestion) },
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .semantics(mergeDescendants = true) { contentDescription = spoken }
                        )
                    }
                }
            }
            filledNote?.let { note ->
                Text(
                    note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            OutlinedTextField(
                value = remarks,
                onValueChange = onRemarksChange,
                label = { Text("Remarks (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("Done")
            }
        }
    }
}

@Composable
private fun SyncStatusIndicator(status: SyncStatus, onRetry: () -> Unit) {
    val (text, containerColor, contentColor) = when (status) {
        SyncStatus.Idle -> Triple(
            "Sync idle",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        SyncStatus.Syncing -> Triple(
            "Syncing...",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        SyncStatus.Synced -> Triple(
            "Synced",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        SyncStatus.Failed -> Triple(
            "Retry sync",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        SyncStatus.NeedsScriptUpdate -> Triple(
            "Update script",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
    }

    val isRetryEnabled = status == SyncStatus.Failed || status == SyncStatus.NeedsScriptUpdate

    SuggestionChip(
        onClick = onRetry,
        enabled = isRetryEnabled,
        label = { Text(text) },
        colors = SuggestionChipDefaults.suggestionChipColors(
            containerColor = containerColor,
            disabledContainerColor = containerColor,
            labelColor = contentColor,
            disabledLabelColor = contentColor
        )
    )
}
