package com.issaczerubbabel.ledgar.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.issaczerubbabel.ledgar.data.local.entity.ExpenseRecord
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitWithShares
import com.issaczerubbabel.ledgar.ledger.Ledger
import com.issaczerubbabel.ledgar.ledger.TransactionDetails
import com.issaczerubbabel.ledgar.split.SplitMath
import com.issaczerubbabel.ledgar.util.TransactionType
import com.issaczerubbabel.ledgar.util.formatRupeesExact
import com.issaczerubbabel.ledgar.viewmodel.TransactionActionsViewModel
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What a transaction sheet can do with its Transaction. The sheet slides away before each one runs. */
class TransactionSheetActions(
    val onEdit: () -> Unit,
    val onToggleBookmark: () -> Unit,
    /** True to copy it for today, false to keep its own date. */
    val onCopy: (useToday: Boolean) -> Unit,
    val onDelete: () -> Unit
)

/** Live split interactions inside [TransactionSheet]: toggling paid updates the sheet in place. */
class TransactionSheetSplitActions(
    val onOpenSplitEditor: () -> Unit,
    val onToggleSharePaid: (shareId: Long, paid: Boolean) -> Unit,
    val onMarkAllPaid: (splitId: Long) -> Unit
)

private val paidDateFmt = DateTimeFormatter.ofPattern("d MMM")

/** The transaction sheet: tapping a Transaction anywhere opens this. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionSheet(
    details: TransactionDetails,
    actions: TransactionSheetActions,
    onDismiss: () -> Unit,
    split: TransactionSplitWithShares? = null,
    splitActions: TransactionSheetSplitActions? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Slide the sheet away, then close it and act.
    fun closeThen(action: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            onDismiss()
            action()
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        TransactionSheetContent(
            details = details,
            actions = TransactionSheetActions(
                onEdit = { closeThen(actions.onEdit) },
                onToggleBookmark = { closeThen(actions.onToggleBookmark) },
                onCopy = { useToday -> closeThen { actions.onCopy(useToday) } },
                onDelete = { closeThen(actions.onDelete) }
            ),
            split = split,
            splitActions = splitActions?.let { sa ->
                TransactionSheetSplitActions(
                    onOpenSplitEditor = {
                        scope.launch { sheetState.hide() }.invokeOnCompletion { sa.onOpenSplitEditor() }
                    },
                    // Keep the sheet open while checking off shares so the amount updates live.
                    onToggleSharePaid = sa.onToggleSharePaid,
                    onMarkAllPaid = sa.onMarkAllPaid
                )
            }
        )
    }
}

/**
 * The sheet's details and actions without the sheet around them, for a sheet that shows other
 * things too.
 */
@Composable
fun TransactionSheetContent(
    details: TransactionDetails,
    actions: TransactionSheetActions,
    modifier: Modifier = Modifier,
    split: TransactionSplitWithShares? = null,
    splitActions: TransactionSheetSplitActions? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 16.dp)
    ) {
        Text(
            details.typeLabel,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            details.amount,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
            fontStyle = if (details.isAdjustment) FontStyle.Italic else null,
            color = transactionAmountColor(details.type)
        )
        if (split != null) {
            val summary = if (split.isSettled) {
                "Split settled · Originally ${formatRupeesExact(SplitMath.rupees(split.split.totalPaidPaise))}"
            } else {
                "Originally ${formatRupeesExact(SplitMath.rupees(split.split.totalPaidPaise))} · " +
                    "${formatRupeesExact(SplitMath.rupees(split.split.selfSharePaise))} yours · " +
                    "${formatRupeesExact(SplitMath.rupees(split.pendingPaise))} owed"
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = if (split.isSettled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(details.description, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DetailLine("Date", details.date)
            if (details.accounts.isNotBlank()) {
                DetailLine(if (details.isTransfer) "Accounts" else "Account", details.accounts)
            }
            details.category?.let { DetailLine("Category", it) }
            details.note?.let { DetailLine("Note", it) }
        }

        if (split != null && splitActions != null) {
            Spacer(Modifier.height(14.dp))
            SplitChecklistSection(split = split, splitActions = splitActions)
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(4.dp))

        SheetAction(Icons.Filled.Edit, "Edit", onClick = actions.onEdit)
        if (details.type == TransactionType.EXPENSE && splitActions != null) {
            SheetAction(
                Icons.AutoMirrored.Filled.CallSplit,
                if (split == null) "Split expense" else "Edit split",
                onClick = splitActions.onOpenSplitEditor
            )
        }
        SheetAction(
            if (details.isBookmarked) Icons.Filled.Star else Icons.Filled.StarBorder,
            if (details.isBookmarked) "Remove bookmark" else "Bookmark",
            onClick = actions.onToggleBookmark
        )
        SheetAction(Icons.Filled.ContentCopy, "Copy for today", onClick = { actions.onCopy(true) })
        SheetAction(Icons.Filled.ContentCopy, "Copy for ${details.shortDate}", onClick = { actions.onCopy(false) })

        Spacer(Modifier.height(4.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(4.dp))
        // Apart from the rest and in the error colour, so it isn't hit by mistake.
        SheetAction(Icons.Filled.Delete, "Delete", color = MaterialTheme.colorScheme.error, onClick = actions.onDelete)
    }
}

@Composable
private fun SplitChecklistSection(
    split: TransactionSplitWithShares,
    splitActions: TransactionSheetSplitActions
) {
    val zone = remember { ZoneId.systemDefault() }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (split.isSettled) "Split settled" else "Split shares (${split.paidCount}/${split.shares.size} paid)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (split.unpaidCount >= 2) {
                    TextButton(onClick = { splitActions.onMarkAllPaid(split.split.id) }) {
                        Icon(Icons.Filled.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mark all paid", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            split.orderedShares.forEach { share ->
                val paidLabel = share.paidAt?.let { millis ->
                    runCatching { "Paid ${Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().format(paidDateFmt)}" }.getOrNull()
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Checkbox) {
                            splitActions.onToggleSharePaid(share.id, !share.isPaid)
                        }
                        .semantics {
                            contentDescription = "${share.personName}, ${formatRupeesExact(SplitMath.rupees(share.sharePaise))}, " +
                                if (share.isPaid) "paid, tap to mark unpaid" else "unpaid, tap to mark paid"
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = share.isPaid,
                        onCheckedChange = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = share.personName,
                            style = MaterialTheme.typography.bodyMedium,
                            textDecoration = if (share.isPaid) TextDecoration.LineThrough else null,
                            color = if (share.isPaid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        )
                        if (share.isPaid && paidLabel != null) {
                            Text(
                                text = paidLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (share.isPartiallyPaid) {
                            Text(
                                text = "Paid ${formatRupeesExact(SplitMath.rupees(share.paidPaise))} of ${formatRupeesExact(SplitMath.rupees(share.sharePaise))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Text(
                        text = formatRupeesExact(SplitMath.rupees(if (share.isPaid) share.sharePaise else share.remainingPaise)),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (share.isPaid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(88.dp)
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, color: Color = Color.Unspecified, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = if (color == Color.Unspecified) ButtonDefaults.textButtonColors()
        else ButtonDefaults.textButtonColors(contentColor = color)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/**
 * The transaction sheet for screens outside the Ledger (Search, Bookmarks, an Account's page):
 * bookmarking, split updates and deleting go straight to the repositories.
 */
@Composable
fun TransactionSheetHost(
    transaction: ExpenseRecord,
    onDismiss: () -> Unit,
    onEdit: (Long) -> Unit,
    onCopy: (id: Long, useToday: Boolean) -> Unit,
    vm: TransactionActionsViewModel = hiltViewModel()
) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val recentPeople by vm.recentSplitPeople.collectAsStateWithLifecycle()
    val splitFlow = remember(transaction.id) { vm.observeSplit(transaction.id) }
    val split by splitFlow.collectAsStateWithLifecycle(initialValue = null)
    var showSplitEditor by remember { mutableStateOf(false) }

    if (showSplitEditor) {
        val totalPaise = split?.split?.totalPaidPaise ?: SplitMath.paise(transaction.amount)
        SplitEditorSheet(
            totalPaidPaise = totalPaise,
            initialDraft = split?.toDraft(),
            recentPeople = recentPeople,
            confirmLabel = if (split != null) "Update split" else "Save split",
            onConfirm = { draft ->
                vm.saveSplit(transaction.id, draft)
                showSplitEditor = false
                onDismiss()
            },
            onRemove = split?.let {
                {
                    vm.removeSplit(transaction.id, restoreOriginalAmount = true)
                    showSplitEditor = false
                    onDismiss()
                }
            },
            onDismiss = {
                showSplitEditor = false
                onDismiss()
            }
        )
    } else {
        TransactionSheet(
            details = Ledger.details(transaction, accounts),
            actions = TransactionSheetActions(
                onEdit = { onEdit(transaction.id) },
                onToggleBookmark = { vm.toggleBookmark(transaction) },
                onCopy = { useToday -> onCopy(transaction.id, useToday) },
                onDelete = { vm.delete(transaction) }
            ),
            split = split,
            splitActions = if (transaction.type == TransactionType.EXPENSE) {
                TransactionSheetSplitActions(
                    onOpenSplitEditor = { showSplitEditor = true },
                    onToggleSharePaid = vm::toggleSharePaid,
                    onMarkAllPaid = vm::markAllSharesPaid
                )
            } else null,
            onDismiss = onDismiss
        )
    }
}
