package com.issaczerubbabel.ledgar.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.issaczerubbabel.ledgar.data.repository.ActiveSplitItem
import com.issaczerubbabel.ledgar.split.SplitMath
import com.issaczerubbabel.ledgar.ui.components.SplitEditorSheet
import com.issaczerubbabel.ledgar.ui.components.tabularNumbers
import com.issaczerubbabel.ledgar.util.formatRupeesExact
import com.issaczerubbabel.ledgar.viewmodel.PersonPendingGroup
import com.issaczerubbabel.ledgar.viewmodel.SplitsViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val splitPaidDateFormat = DateTimeFormatter.ofPattern("d MMM")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitsScreen(
    innerPadding: PaddingValues,
    onBack: () -> Unit,
    vm: SplitsViewModel = hiltViewModel()
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val recentPeople by vm.recentPeople.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Pending, 1 = Settled
    var groupMode by rememberSaveable { mutableIntStateOf(0) } // 0 = By expense, 1 = By person
    var editingItem by remember { mutableStateOf<ActiveSplitItem?>(null) }

    LaunchedEffect(Unit) {
        vm.undoEvents.collect { event ->
            val result = snackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                vm.undoShareToggle(event)
            }
        }
    }

    fun shareReminder(message: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Send reminder")) }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Splits") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding())
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { scaffoldPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = scaffoldPadding.calculateTopPadding())
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            SecondaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = {
                        Text(
                            if (state.pending.isNotEmpty()) "Pending (${state.pending.size})" else "Pending"
                        )
                    }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = {
                        Text(
                            if (state.settled.isNotEmpty()) "Settled (${state.settled.size})" else "Settled"
                        )
                    }
                )
            }

            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                selectedTab == 0 && state.pending.isEmpty() -> EmptySplitsState(
                    title = "No pending splits",
                    body = "When you pay for a group, tap Split while confirming a capture or logging an expense. As people pay you back, mark them paid here to deduct your logged spend."
                )

                selectedTab == 1 && state.settled.isEmpty() -> EmptySplitsState(
                    title = "No settled splits yet",
                    body = "Splits where everyone has paid you back appear here for reference."
                )

                selectedTab == 0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "summary") {
                            PendingSummaryCard(
                                totalPendingPaise = state.totalPendingPaise,
                                splitCount = state.pending.size,
                                peopleCount = state.byPerson.size
                            )
                        }
                        item(key = "group-mode") {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                listOf("By expense", "By person").forEachIndexed { idx, label ->
                                    SegmentedButton(
                                        shape = SegmentedButtonDefaults.itemShape(idx, 2),
                                        selected = groupMode == idx,
                                        onClick = { groupMode = idx },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                        if (groupMode == 0) {
                            items(state.pending, key = { "exp-${it.expenseId}" }) { item ->
                                ExpenseSplitCard(
                                    item = item,
                                    onToggleSharePaid = vm::toggleSharePaid,
                                    onMarkAllPaid = { vm.markAllPaidForSplit(item.split.split.id) },
                                    onEdit = { editingItem = item },
                                    onRemind = { name, remaining ->
                                        shareReminder(
                                            SplitMath.reminderText(
                                                description = item.transaction.description.ifBlank { item.transaction.category },
                                                date = item.transaction.date,
                                                totalPaidPaise = item.split.split.totalPaidPaise,
                                                personName = name,
                                                remainingPaise = remaining
                                            )
                                        )
                                    }
                                )
                            }
                        } else {
                            items(state.byPerson, key = { "person-${it.displayName.lowercase()}" }) { group ->
                                PersonSplitCard(
                                    group = group,
                                    onToggleSharePaid = vm::toggleSharePaid,
                                    onMarkAllPaid = { vm.markAllPaidForPerson(group) },
                                    onRemind = {
                                        val lines = group.entries.joinToString("\n") { e ->
                                            val label = e.item.transaction.description.ifBlank { e.item.transaction.category }
                                            "• $label (${e.item.transaction.date}): ${formatRupeesExact(SplitMath.rupees(e.share.remainingPaise))}"
                                        }
                                        shareReminder(
                                            "Hi ${group.displayName}, total pending share is ${formatRupeesExact(SplitMath.rupees(group.totalPendingPaise))}:\n$lines"
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(state.settled, key = { "settled-${it.expenseId}" }) { item ->
                            ExpenseSplitCard(
                                item = item,
                                onToggleSharePaid = vm::toggleSharePaid,
                                onMarkAllPaid = {},
                                onEdit = { editingItem = item },
                                onRemind = { _, _ -> }
                            )
                        }
                    }
                }
            }
        }
    }

    editingItem?.let { item ->
        SplitEditorSheet(
            totalPaidPaise = item.split.split.totalPaidPaise,
            initialDraft = item.split.toDraft(),
            recentPeople = recentPeople,
            confirmLabel = "Update split",
            onConfirm = { draft ->
                vm.saveSplit(item.expenseId, draft)
                editingItem = null
            },
            onRemove = {
                vm.removeSplit(item.expenseId, restoreOriginalAmount = true)
                editingItem = null
            },
            onDismiss = { editingItem = null }
        )
    }
}

@Composable
private fun PendingSummaryCard(totalPendingPaise: Long, splitCount: Int, peopleCount: Int) {
    val splitNoun = if (splitCount == 1) "expense" else "expenses"
    val peopleNoun = if (peopleCount == 1) "person" else "people"
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Owed to you",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = formatRupeesExact(SplitMath.rupees(totalPendingPaise)),
                style = tabularNumbers(MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold)),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = "Across $splitCount $splitNoun · $peopleCount $peopleNoun — deducted from your spend as each person pays",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun ExpenseSplitCard(
    item: ActiveSplitItem,
    onToggleSharePaid: (shareId: Long, paid: Boolean) -> Unit,
    onMarkAllPaid: () -> Unit,
    onEdit: () -> Unit,
    onRemind: (personName: String, remainingPaise: Long) -> Unit
) {
    val zone = remember { ZoneId.systemDefault() }
    val tx = item.transaction
    val split = item.split
    val title = tx.description.ifBlank { tx.category.ifBlank { "Expense" } }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(tx.category.takeIf { it.isNotBlank() }, tx.date).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formatRupeesExact(tx.amount),
                        style = tabularNumbers(MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    )
                    Text(
                        text = "of ${formatRupeesExact(SplitMath.rupees(split.split.totalPaidPaise))}",
                        style = tabularNumbers(MaterialTheme.typography.labelSmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (split.isSettled) {
                        "Settled · Your final share ${formatRupeesExact(SplitMath.rupees(split.split.selfSharePaise))}"
                    } else {
                        "Your share ${formatRupeesExact(SplitMath.rupees(split.split.selfSharePaise))} · " +
                            "${formatRupeesExact(SplitMath.rupees(split.pendingPaise))} pending"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (split.isSettled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            split.orderedShares.forEach { share ->
                val paidDateText = share.paidAt?.let { millis ->
                    runCatching { "Paid ${Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().format(splitPaidDateFormat)}" }.getOrNull()
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Checkbox) { onToggleSharePaid(share.id, !share.isPaid) }
                        .semantics {
                            contentDescription = "${share.personName}, ${formatRupeesExact(SplitMath.rupees(share.sharePaise))}, " +
                                if (share.isPaid) "paid, tap to mark unpaid" else "unpaid, tap to mark paid"
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = share.isPaid, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = share.personName,
                            style = MaterialTheme.typography.bodyMedium,
                            textDecoration = if (share.isPaid) TextDecoration.LineThrough else null,
                            color = if (share.isPaid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        )
                        if (share.isPaid && paidDateText != null) {
                            Text(
                                text = paidDateText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = formatRupeesExact(SplitMath.rupees(if (share.isPaid) share.sharePaise else share.remainingPaise)),
                        style = tabularNumbers(MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)),
                        color = if (share.isPaid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                    if (!share.isPaid) {
                        IconButton(
                            onClick = { onRemind(share.personName, share.remainingPaise) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Filled.Share,
                                contentDescription = "Remind ${share.personName}",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit split")
                }
                if (split.unpaidCount >= 2) {
                    TextButton(onClick = onMarkAllPaid) {
                        Icon(Icons.Filled.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mark all paid")
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonSplitCard(
    group: PersonPendingGroup,
    onToggleSharePaid: (shareId: Long, paid: Boolean) -> Unit,
    onMarkAllPaid: () -> Unit,
    onRemind: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = group.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatRupeesExact(SplitMath.rupees(group.totalPendingPaise)),
                    style = tabularNumbers(MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            group.entries.forEach { entry ->
                val tx = entry.item.transaction
                val label = tx.description.ifBlank { tx.category.ifBlank { "Expense" } }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Checkbox) { onToggleSharePaid(entry.share.id, true) }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = false, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(tx.category.takeIf { it.isNotBlank() }, tx.date).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = formatRupeesExact(SplitMath.rupees(entry.share.remainingPaise)),
                        style = tabularNumbers(MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onRemind) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Remind")
                }
                if (group.entries.size >= 2) {
                    TextButton(onClick = onMarkAllPaid) {
                        Icon(Icons.Filled.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mark all paid")
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySplitsState(title: String, body: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.AutoMirrored.Filled.CallSplit,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
