package com.issaczerubbabel.ledgar.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.issaczerubbabel.ledgar.split.CustomParticipantInput
import com.issaczerubbabel.ledgar.split.SplitDraft
import com.issaczerubbabel.ledgar.split.SplitMath
import com.issaczerubbabel.ledgar.split.SplitValidationError
import com.issaczerubbabel.ledgar.split.TransactionSplitMode
import com.issaczerubbabel.ledgar.util.formatRupeesExact

private data class EditorParticipant(
    val key: Int,
    val id: Long = 0L,
    val name: String = "",
    /** Non-blank when locked in Custom mode. */
    val customAmountText: String = "",
    val paidPaise: Long = 0L,
    val paidAt: Long? = null,
    val linkedCaptureId: Long? = null
)

/**
 * Reusable bottom sheet for creating or editing a Transaction split from:
 * - Auto-capture To review card
 * - Add / Edit Transaction (`LogScreen`)
 * - Existing Expense in `TransactionSheet`
 *
 * Uses existing Material 3 theme tokens only; supports fast 2-tap Equal splits and locked Custom splits.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SplitEditorSheet(
    totalPaidPaise: Long,
    initialDraft: SplitDraft? = null,
    recentPeople: List<String> = emptyList(),
    confirmLabel: String = "Save split",
    onConfirm: (SplitDraft) -> Unit,
    onRemove: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var mode by remember(initialDraft) {
        mutableStateOf(initialDraft?.mode ?: TransactionSplitMode.EQUAL)
    }
    var includeSelf by remember(initialDraft) {
        mutableStateOf(initialDraft?.let { it.selfSharePaise > 0L } ?: true)
    }
    var selfCustomText by remember(initialDraft) {
        mutableStateOf(
            if (initialDraft != null && initialDraft.mode == TransactionSplitMode.CUSTOM && initialDraft.selfSharePaise > 0L) {
                paiseToInputText(initialDraft.selfSharePaise)
            } else {
                ""
            }
        )
    }
    var nextKey by remember { mutableStateOf(100) }
    val participants = remember(initialDraft) {
        mutableStateListOf<EditorParticipant>().apply {
            if (initialDraft != null && initialDraft.shares.isNotEmpty()) {
                initialDraft.shares.forEachIndexed { idx, share ->
                    add(
                        EditorParticipant(
                            key = idx + 1,
                            id = share.id,
                            name = share.personName,
                            customAmountText = if (share.locked) paiseToInputText(share.sharePaise) else "",
                            paidPaise = share.paidPaise,
                            paidAt = share.paidAt,
                            linkedCaptureId = share.linkedCaptureId
                        )
                    )
                }
            } else {
                // Default to 2-way split (You + 1 other person) for fast 2-tap confirmation.
                add(EditorParticipant(key = 1, name = ""))
            }
        }
    }

    fun setParticipantCount(otherCount: Int) {
        val target = otherCount.coerceIn(1, 20)
        while (participants.size < target) {
            nextKey++
            participants.add(EditorParticipant(key = nextKey, name = ""))
        }
        while (participants.size > target) {
            participants.removeAt(participants.lastIndex)
        }
    }

    val computed = remember(
        totalPaidPaise,
        mode,
        includeSelf,
        selfCustomText,
        participants.toList()
    ) {
        if (mode == TransactionSplitMode.EQUAL) {
            val draft = SplitMath.equalDraft(
                totalPaidPaise = totalPaidPaise,
                otherNames = participants.map { it.name },
                includeSelf = includeSelf,
                existingPaidByIndex = participants.mapIndexed { idx, p -> idx to (p.paidPaise to p.paidAt) }.toMap(),
                existingIdsByIndex = participants.mapIndexed { idx, p -> idx to p.id }.toMap(),
                existingCaptureByIndex = participants.mapIndexed { idx, p -> idx to p.linkedCaptureId }.toMap()
            )
            draft to SplitMath.validate(draft)
        } else {
            val selfLocked = if (!includeSelf) {
                0L
            } else {
                parseRupeesToPaise(selfCustomText)
            }
            val result = SplitMath.customDraft(
                totalPaidPaise = totalPaidPaise,
                selfLockedPaise = selfLocked,
                others = participants.map { p ->
                    CustomParticipantInput(
                        id = p.id,
                        personName = p.name,
                        lockedPaise = parseRupeesToPaise(p.customAmountText),
                        paidPaise = p.paidPaise,
                        paidAt = p.paidAt,
                        linkedCaptureId = p.linkedCaptureId
                    )
                },
                includeSelf = includeSelf
            )
            result.draft to result.error
        }
    }

    val draft = computed.first
    val error = computed.second
    val totalPeopleCount = participants.size + if (includeSelf) 1 else 0
    val usedNamesLower = remember(participants.toList()) {
        participants.map { it.name.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    }
    val suggestedPeople = remember(recentPeople, usedNamesLower) {
        recentPeople.filter { it.trim().lowercase() !in usedNamesLower }.take(8)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            Text(
                text = if (initialDraft != null) "Edit split" else "Split expense",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = "Total paid: ${formatRupeesExact(SplitMath.rupees(totalPaidPaise))}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(12.dp))

            // Live summary strip: makes temporary expenditure vs actual share immediately clear.
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SummaryMetric(
                        label = "Your share",
                        value = formatRupeesExact(SplitMath.rupees(draft.selfSharePaise)),
                        emphasized = false
                    )
                    SummaryMetric(
                        label = "Owed to you",
                        value = formatRupeesExact(SplitMath.rupees(draft.pendingPaise)),
                        emphasized = draft.pendingPaise > 0L
                    )
                    SummaryMetric(
                        label = "Logged now",
                        value = formatRupeesExact(SplitMath.rupees(draft.effectiveExpensePaise)),
                        emphasized = false
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = listOf(TransactionSplitMode.EQUAL to "Equal", TransactionSplitMode.CUSTOM to "Custom")
                modes.forEachIndexed { idx, (m, label) ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(idx, modes.size),
                        selected = mode == m,
                        onClick = { mode = m },
                        label = { Text(label) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Include-me switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Include my share", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            if (includeSelf) "Part of this bill is your own expense"
                            else "Paid 100% on behalf of others (your share ₹0)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = includeSelf,
                        onCheckedChange = { checked ->
                            includeSelf = checked
                            if (!checked) selfCustomText = ""
                        }
                    )
                }

                // Fast Equal-split headcount selector
                if (mode == TransactionSplitMode.EQUAL) {
                    val minTotal = if (includeSelf) 2 else 1
                    val presets = if (includeSelf) listOf(2, 3, 4, 5, 6) else listOf(1, 2, 3, 4, 5)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (includeSelf) "Split ways" else "People",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { setParticipantCount(participants.size - 1) },
                                enabled = totalPeopleCount > minTotal,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Filled.Remove, contentDescription = "Fewer people", modifier = Modifier.size(18.dp))
                            }
                            Text(
                                text = "$totalPeopleCount",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            IconButton(
                                onClick = { setParticipantCount(participants.size + 1) },
                                enabled = participants.size < 20,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "More people", modifier = Modifier.size(18.dp))
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            presets.forEach { count ->
                                FilterChip(
                                    selected = totalPeopleCount == count,
                                    onClick = {
                                        val others = if (includeSelf) count - 1 else count
                                        setParticipantCount(others)
                                    },
                                    label = { Text("$count", maxLines = 1) }
                                )
                            }
                        }
                    }
                }

                // Custom self share row
                if (mode == TransactionSplitMode.CUSTOM && includeSelf) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "You",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = selfCustomText,
                            onValueChange = { selfCustomText = sanitizeDecimalInput(it) },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    paiseToInputText(draft.selfSharePaise) + " (auto)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            prefix = { Text("₹") },
                            trailingIcon = if (selfCustomText.isNotBlank()) {
                                {
                                    IconButton(onClick = { selfCustomText = "" }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Unlock your share", modifier = Modifier.size(16.dp))
                                    }
                                }
                            } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.width(156.dp)
                        )
                    }
                }

                // Recent participant suggestions
                if (suggestedPeople.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(suggestedPeople, key = { it }) { person ->
                            SuggestionChip(
                                onClick = {
                                    val emptyIdx = participants.indexOfFirst { it.name.isBlank() }
                                    if (emptyIdx >= 0) {
                                        participants[emptyIdx] = participants[emptyIdx].copy(name = person)
                                    } else if (participants.size < 20) {
                                        nextKey++
                                        participants.add(EditorParticipant(key = nextKey, name = person))
                                    }
                                },
                                label = { Text("+ $person") }
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    "Others (${participants.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                participants.forEachIndexed { idx, p ->
                    val share = draft.shares.getOrNull(idx)
                    val sharePaise = share?.sharePaise ?: 0L
                    val isAlreadyPaid = share != null && share.isPaid
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = p.name,
                            onValueChange = { updated -> participants[idx] = p.copy(name = updated) },
                            singleLine = true,
                            placeholder = { Text("Person ${idx + 1}") },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                            modifier = Modifier.weight(1f)
                        )
                        if (mode == TransactionSplitMode.CUSTOM) {
                            OutlinedTextField(
                                value = p.customAmountText,
                                onValueChange = { updated ->
                                    participants[idx] = p.copy(customAmountText = sanitizeDecimalInput(updated))
                                },
                                singleLine = true,
                                placeholder = {
                                    Text(paiseToInputText(sharePaise), maxLines = 1)
                                },
                                prefix = { Text("₹") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.width(108.dp)
                            )
                        } else {
                            Text(
                                text = formatRupeesExact(SplitMath.rupees(sharePaise)),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                        FilterChip(
                            selected = isAlreadyPaid,
                            onClick = {
                                if (isAlreadyPaid) {
                                    participants[idx] = p.copy(paidPaise = 0L, paidAt = null)
                                } else if (sharePaise > 0L) {
                                    participants[idx] = p.copy(paidPaise = sharePaise, paidAt = System.currentTimeMillis())
                                }
                            },
                            label = { Text("Paid", maxLines = 1) },
                            leadingIcon = if (isAlreadyPaid) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier.semantics {
                                contentDescription = "${p.name.ifBlank { "Person ${idx + 1}" }}, ${if (isAlreadyPaid) "paid" else "unpaid"}"
                            }
                        )
                        if (participants.size > 1) {
                            IconButton(
                                onClick = { participants.removeAt(idx) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "Remove ${p.name.ifBlank { "Person ${idx + 1}" }}",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                TextButton(
                    onClick = {
                        if (participants.size < 20) {
                            nextKey++
                            participants.add(EditorParticipant(key = nextKey, name = ""))
                        }
                    },
                    enabled = participants.size < 20
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add person")
                }

                error?.let { problem ->
                    Text(
                        text = validationMessage(problem),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(8.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.Center
            ) {
                if (onRemove != null) {
                    TextButton(onClick = onRemove) {
                        Text("Remove split", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(
                        onClick = { onConfirm(draft) },
                        enabled = error == null
                    ) {
                        Text(confirmLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryMetric(label: String, value: String, emphasized: Boolean) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun validationMessage(error: SplitValidationError): String = when (error) {
    SplitValidationError.InvalidTotal -> "Enter a valid expense amount first."
    SplitValidationError.NoParticipants -> "Add at least one person to split with."
    SplitValidationError.InvalidShare -> "Every other person's share must be above ₹0."
    is SplitValidationError.OverAssigned ->
        "Assigned shares exceed the total by ${formatRupeesExact(SplitMath.rupees(error.overPaise))}."
    is SplitValidationError.UnderAssigned ->
        "${formatRupeesExact(SplitMath.rupees(error.leftPaise))} is still unassigned. Clear one field to split automatically."
}

private fun sanitizeDecimalInput(raw: String): String {
    val filtered = raw.filter { it.isDigit() || it == '.' }
    val dot = filtered.indexOf('.')
    if (dot < 0) return filtered.take(9)
    val whole = filtered.substring(0, dot).take(9)
    val frac = filtered.substring(dot + 1).replace(".", "").take(2)
    return "$whole.$frac"
}

private fun parseRupeesToPaise(text: String): Long? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    val value = trimmed.toDoubleOrNull() ?: return null
    return SplitMath.paise(value)
}

private fun paiseToInputText(paise: Long): String {
    if (paise <= 0L) return "0"
    val whole = paise / 100
    val frac = paise % 100
    return if (frac == 0L) whole.toString() else "$whole.${frac.toString().padStart(2, '0')}"
}
