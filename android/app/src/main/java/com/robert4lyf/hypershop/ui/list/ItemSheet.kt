package com.robert4lyf.hypershop.ui.list

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalMall
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.robert4lyf.hypershop.ui.common.EdgeDivider
import com.robert4lyf.hypershop.ui.common.InfoBanner
import com.robert4lyf.hypershop.ui.common.SectionLabel
import com.robert4lyf.hypershop.ui.common.SheetHeader
import com.robert4lyf.hypershop.ui.common.WrongNote
import com.robert4lyf.hypershop.ui.common.cardLift
import com.robert4lyf.hypershop.ui.common.rememberOpenLink
import com.robert4lyf.hypershop.ui.theme.card

data class ItemSheetActions(
    /** The edit section's Save: name, amount and unit, aisle and category at once. False when the amount has no number. */
    val onSave: (ItemChanges) -> Boolean,
    /** Takes the item off the list (with Undo on the list). */
    val onDelete: () -> Unit = {},
    /** Swap for this name; true = always use it instead from now on. */
    val onSwap: (String, Boolean) -> Unit = { _, _ -> },
    /** "Tick" / "Untick" at the top of the sheet: the same as the row's round tick. */
    val onToggle: () -> Unit = {},
    /** W.4 "This is wrong": what was expected, and whether to share the note too. */
    val onWrong: (String, Boolean) -> Unit = { _, _ -> },
    /** Step Z (from the old shop screen): "Can't find it" sets the item aside for this trip; "Found it" takes that back. */
    val onCantFind: () -> Unit = {},
    val onFound: () -> Unit = {},
    /** The row a rename to this name would merge into ("chicken stock", already on the list), or null: asked first. */
    val mergesWith: (String) -> String? = { null },
)

/**
 * What a sheet with unsaved edits was asked to do, held as a description rather than a callback so that it can be
 * saved with the activity and acted on only when confirmed. [Close] is plain Back or a swipe down.
 */
sealed interface PendingSheetAction {
    /** The confirm button's words: what happens to the edits and what happens next. */
    val confirm: String

    data object Close : PendingSheetAction {
        override val confirm = "Discard changes"
    }

    /** "Mark bought" ([bought] true) or "Mark not bought", as the sheet showed it when tapped. */
    data class Tick(
        val bought: Boolean,
    ) : PendingSheetAction {
        override val confirm = if (bought) "Discard edits and mark bought" else "Discard edits and mark not bought"
    }

    data object Remove : PendingSheetAction {
        override val confirm = "Discard edits and remove"
    }

    data class Swap(
        val to: String,
        val always: Boolean,
    ) : PendingSheetAction {
        override val confirm = "Discard edits and swap for $to"
    }

    companion object {
        /** Kept as plain strings in the saved state; anything unreadable restores as nothing pending. */
        val Saver: Saver<PendingSheetAction?, Any> =
            Saver(
                save = { a ->
                    when (a) {
                        null -> arrayListOf("none")
                        Close -> arrayListOf("close")
                        Remove -> arrayListOf("remove")
                        is Tick -> arrayListOf("tick", a.bought.toString())
                        is Swap -> arrayListOf("swap", a.to, a.always.toString())
                    }
                },
                restore = { v ->
                    val l = (v as? List<*>)?.map { it as? String }
                    when (l?.firstOrNull()) {
                        "close" -> Close
                        "remove" -> Remove
                        "tick" -> l.getOrNull(1)?.toBooleanStrictOrNull()?.let { Tick(it) }
                        "swap" -> {
                            val to = l.getOrNull(1)
                            val always = l.getOrNull(2)?.toBooleanStrictOrNull()
                            if (to != null && always != null) Swap(to, always) else null
                        }
                        else -> null
                    }
                },
            )
    }
}

/** Repeated taps closer together than this act once: the sheet closes after the first. */
private const val REPEAT_TAP_MS = 1_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemSheetHost(
    sheet: ItemSheet,
    actions: ItemSheetActions,
    onDismiss: () -> Unit,
    /** The clock repeated taps are measured on; a test may pass its own. */
    now: () -> Long = { android.os.SystemClock.uptimeMillis() },
    initiallyEditing: Boolean = false,
) {
    var dirty by rememberSaveable(sheet.id) { mutableStateOf(false) }
    // A description, never a callback: it survives recreation and runs only from the confirmation's button.
    var pending by rememberSaveable(sheet.id, stateSaver = PendingSheetAction.Saver) { mutableStateOf<PendingSheetAction?>(null) }
    // Bumped when edits are discarded, so the editor starts again from the item rather than the draft.
    var draft by rememberSaveable(sheet.id) { mutableIntStateOf(0) }
    var lastRun by remember(sheet.id) { mutableLongStateOf(Long.MIN_VALUE) }
    val current by rememberUpdatedState(sheet)
    val run: (PendingSheetAction) -> Unit = { a ->
        val t = now()
        if (lastRun == Long.MIN_VALUE || t - lastRun >= REPEAT_TAP_MS) {
            lastRun = t
            when (a) {
                PendingSheetAction.Close -> onDismiss()
                PendingSheetAction.Remove -> actions.onDelete()
                is PendingSheetAction.Swap -> actions.onSwap(a.to, a.always)
                // Ticked or unticked elsewhere meanwhile (the watch, the list): already as asked, so only close.
                is PendingSheetAction.Tick -> if (current.done != a.bought) actions.onToggle() else onDismiss()
            }
        }
    }
    val request: (PendingSheetAction) -> Unit = { a ->
        if (!current.saving) {
            if (dirty) pending = a else run(a)
        }
    }
    val state =
        rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = {
            if (it == SheetValue.Hidden && (dirty || current.saving)) {
                if (!current.saving) pending = PendingSheetAction.Close
                false
            } else {
                true
            }
        })
    BackHandler { request(PendingSheetAction.Close) }
    ModalBottomSheet(onDismissRequest = { request(PendingSheetAction.Close) }, sheetState = state) {
        ItemSheetContent(
            sheet,
            actions.copy(
                onDelete = { request(PendingSheetAction.Remove) },
                onToggle = { request(PendingSheetAction.Tick(bought = !current.done)) },
                onSwap = { name, always -> request(PendingSheetAction.Swap(name, always)) },
            ),
            Modifier.imePadding(),
            onDirty = { dirty = it },
            draft = draft,
            initiallyEditing = initiallyEditing,
        )
    }
    pending?.let { asked ->
        DiscardDialog(
            asked,
            saving = sheet.saving,
            onConfirm = {
                // Read and cleared before acting: a second tap, or one in the same frame, finds nothing to run.
                val a = pending
                pending = null
                if (a != null && !current.saving) {
                    draft++
                    dirty = false
                    run(a)
                }
            },
            onKeep = { pending = null },
        )
    }
}

@Composable
private fun DiscardDialog(
    asked: PendingSheetAction,
    saving: Boolean,
    onConfirm: () -> Unit,
    onKeep: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text("Discard item changes?") },
        text = { Text("Your edits to this item have not been saved.") },
        confirmButton = {
            TextButton(enabled = !saving, onClick = onConfirm, modifier = Modifier.testTag("discard-confirm")) { Text(asked.confirm) }
        },
        dismissButton = { TextButton(onClick = onKeep, modifier = Modifier.testTag("discard-keep")) { Text("Keep editing") } },
    )
}

/**
 * The item sheet (PLAN §3.5): tick, totals per dimension, sources, pack note,
 * swaps, the edit section (name, amount and unit, aisle, category), and "Remove from list" at the end, labelled and
 * away from the tick so neither is hit by mistake.
 */
@Composable
fun ItemSheetContent(
    sheet: ItemSheet,
    actions: ItemSheetActions,
    modifier: Modifier = Modifier,
    onDirty: (Boolean) -> Unit = {},
    /** A new value starts the editor again from [sheet], dropping its draft. */
    draft: Int = 0,
    /** Open straight into Change amount (the editor), as after tapping it. */
    initiallyEditing: Boolean = false,
) {
    // Step Q: first what to buy and what it is for, with three plain actions; the form and the bookkeeping behind
    // Change amount and More details. A draft survives a rotation, and Change amount stays open with it.
    var editing by rememberSaveable(sheet.id, draft) { mutableStateOf(initiallyEditing) }
    // Step AA: opened by "Change amount", the editor starts in the amount field (keyboard up), not a tap later.
    var amountFirst by rememberSaveable(sheet.id, draft) { mutableStateOf(false) }
    var more by rememberSaveable(sheet.id) { mutableStateOf(false) }
    // Step AC: More details › Category and usual pack opens the second small form.
    var extras by rememberSaveable(sheet.id, draft) { mutableStateOf(false) }
    val full: @Composable () -> Unit = {
        SheetHeader(sheet.name, sheet.aisle)
        Button(onClick = actions.onToggle, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("toggle-item")) {
            Icon(if (sheet.done) Icons.Rounded.Undo else Icons.Rounded.Check, contentDescription = null, Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(if (sheet.done) "Mark not bought" else "Mark bought")
        }
        if (sheet.totals.isNotEmpty()) {
            val amount = sheet.totals.joinToString(" + ")
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append("On the list: ") }
                    withStyle(MaterialTheme.typography.titleLarge.toSpanStyle()) { append(amount) }
                },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag("totals"),
            )
        }
        sheet.purchaseSuggestion?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        sheet.packNote?.let { InfoBanner("Usually sold as $it", Icons.Rounded.LocalMall) }
        if (sheet.explanation.isNotBlank()) Text(sheet.explanation, style = MaterialTheme.typography.bodyMedium)
        if (sheet.sources.isNotEmpty()) Sources(sheet.sources)
        Swaps(sheet, actions.onSwap)
        EdgeDivider()
        OutlinedButton(
            onClick = actions.onDelete,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("delete-item"),
        ) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text("Remove from list")
        }
        WrongNote(actions.onWrong)
    }
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.9f).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (editing) {
                ItemEditor(
                    sheet,
                    actions.onSave,
                    Modifier.weight(1f),
                    onDirty,
                    draft,
                    focusAmount = amountFirst,
                    extras = extras,
                    mergesWith = actions.mergesWith,
                )
            } else {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).testTag("item-summary"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SheetHeader(sheet.name, sheet.aisle)
                    ItemSummary(sheet)
                    Button(onClick = actions.onToggle, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("toggle-item")) {
                        Icon(if (sheet.done) Icons.Rounded.Undo else Icons.Rounded.Check, contentDescription = null, Modifier.size(20.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(if (sheet.done) "Mark not bought" else "Mark bought")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = {
                                amountFirst = true
                                extras = false
                                editing = true
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("item-change"),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("Edit name or amount")
                        }
                        TextButton(
                            onClick = { more = !more },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("item-more"),
                        ) { Text(if (more) "Less" else "More details") }
                    }
                    if (sheet.unavailable) {
                        OutlinedButton(
                            onClick = actions.onFound,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("item-found"),
                        ) { Text("Found it") }
                    } else if (!sheet.done) {
                        TextButton(
                            onClick = actions.onCantFind,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("item-cant-find"),
                        ) { Text("Can't find it") }
                    }
                    // Only a suggestion: it never changes the amount needed or records a purchase.
                    sheet.purchaseSuggestion?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (more) {
                        sheet.packNote?.let { InfoBanner("Usually sold as $it", Icons.Rounded.LocalMall) }
                        if (sheet.explanation.isNotBlank()) {
                            Text(
                                sheet.explanation,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.testTag("item-breakdown"),
                            )
                        }
                        if (sheet.sources.isNotEmpty()) Sources(sheet.sources)
                        Swaps(sheet, actions.onSwap)
                        TextButton(
                            onClick = {
                                amountFirst = false
                                extras = true
                                editing = true
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("item-extras"),
                        ) { Text("Category and usual pack") }
                        EdgeDivider()
                        OutlinedButton(
                            onClick = actions.onDelete,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("delete-item"),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, Modifier.size(20.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("Remove from list")
                        }
                        WrongNote(actions.onWrong)
                    }
                }
            }
        }
    }
}

/** "Buy 3" and "For chilli and soup": what to buy now, and what it is for. */
@Composable
private fun ItemSummary(sheet: ItemSheet) {
    Column(Modifier.semantics(mergeDescendants = true) {}.testTag("item-buy")) {
        Text(
            when {
                sheet.toBuy.isNotEmpty() -> "Buy ${sheet.toBuy.joinToString(" + ")}"
                sheet.done -> "Bought"
                sheet.totals.isNotEmpty() -> "Buy ${sheet.totals.joinToString(" + ")}"
                else -> "Buy some"
            },
            style = MaterialTheme.typography.headlineSmall,
        )
        val forWhat = sheet.sources.map { it.title }.distinct()
        if (forWhat.isNotEmpty()) {
            Text(
                "For ${forWhat.joinToString(", ")}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * "Swap for": the ingredient's usual swaps as chips, and a field for anything
 * else. A chip asks first, offering "Always" (the library then sends new recipe
 * lines straight to the swap) as well as "Just this time".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Swaps(
    sheet: ItemSheet,
    onSwap: (String, Boolean) -> Unit,
) {
    // Both survive a rotation: the swap being asked about and the name typed.
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    var other by rememberSaveable { mutableStateOf("") }
    val ask = { if (other.isNotBlank()) asking = other.trim() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Swap for")
        if (sheet.swaps.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (s in sheet.swaps) {
                    AssistChip(
                        onClick = { asking = s },
                        label = { Text(s.replaceFirstChar { it.uppercase() }) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                Modifier.size(AssistChipDefaults.IconSize),
                            )
                        },
                        modifier = Modifier.testTag("swap-$s"),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = other,
                onValueChange = { other = it },
                label = { Text(if (sheet.swaps.isEmpty()) "Swap for, e.g. maple syrup" else "Something else") },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { ask() }),
                modifier = Modifier.weight(1f).testTag("swap-other"),
            )
            FilledTonalButton(
                onClick = ask,
                enabled = other.isNotBlank(),
                modifier = Modifier.padding(top = 8.dp),
            ) { Text("Swap") }
        }
    }
    asking?.let { to ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text("Swap ${sheet.name} for $to?") },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        asking = null
                        onSwap(to, false)
                    }) { Text("Just this time") }
                    if (sheet.canAlways && to in sheet.swaps) {
                        TextButton(onClick = {
                            asking = null
                            onSwap(to, true)
                        }) { Text("Always") }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { asking = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Sources(sources: List<ItemSource>) {
    val open = rememberOpenLink()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("From")
        Surface(Modifier.cardLift(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.card) {
            Column {
                sources.forEachIndexed { i, s ->
                    if (i > 0) EdgeDivider(Modifier.padding(horizontal = 16.dp))
                    val url = s.url
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .then(if (url != null) Modifier.clickable { open(url) }.testTag("source-link") else Modifier)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                s.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (url != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            // What the recipe said, word for word: the amount above is the app's reading of it.
                            s.lines.forEach {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("source-line"),
                                )
                            }
                        }
                        if (url != null) {
                            Icon(
                                Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = "Open recipe",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        s.amount?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                    }
                }
            }
        }
    }
}
