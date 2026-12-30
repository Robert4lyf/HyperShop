package com.robert4lyf.hypershop.ui.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.robert4lyf.hypershop.core.merge.Display
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.ui.common.PillShape
import com.robert4lyf.hypershop.ui.common.SectionLabel
import com.robert4lyf.hypershop.ui.common.basilChipColors
import com.robert4lyf.hypershop.ui.theme.icon

/**
 * The item sheet's edit section: name, amount and unit, aisle and category, all
 * on one form with one Save, so a row is put right in one go rather than one
 * field and one dialog at a time. What is not touched is left as it is.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ItemEditor(
    sheet: ItemSheet,
    onSave: (ItemChanges) -> Boolean,
    modifier: Modifier = Modifier,
    onDirty: (Boolean) -> Unit = {},
    /** A new value drops the draft: the editor starts again from [sheet] (edits discarded on the sheet). */
    draft: Int = 0,
    /** Step AA: start in the amount field ("Change amount"), its text selected so typing replaces it. */
    focusAmount: Boolean = false,
    /** Step AC: the second small form (More details › Category and usual pack) instead of name, amount and aisle. */
    extras: Boolean = false,
    /** The row on the list a rename would merge into, or null: only then is the rename asked about first. */
    mergesWith: (String) -> String? = { null },
) {
    // Keyed on the item: another row's sheet starts from that row. Survives a rotation.
    var name by rememberSaveable(sheet.id, draft) { mutableStateOf(sheet.name) }
    var amount by rememberSaveable(sheet.id, draft) { mutableStateOf(sheet.amount) }
    // The amount starts selected, so a new one typed replaces it.
    var amountSelection by remember(sheet.id, draft) { mutableStateOf(TextRange(0, sheet.amount.length)) }
    val amountFocus = remember { FocusRequester() }
    LaunchedEffect(sheet.id, draft, focusAmount) { if (focusAmount) runCatching { amountFocus.requestFocus() } }
    var aisle by rememberSaveable(sheet.id, draft) { mutableStateOf(sheet.aisle) }
    var always by rememberSaveable(sheet.id, draft) { mutableStateOf(true) }
    var group by rememberSaveable(sheet.id, draft) { mutableStateOf(sheet.group) }
    var newGroup by rememberSaveable(sheet.id, draft) { mutableStateOf("") }
    var bad by rememberSaveable(sheet.id, draft) { mutableStateOf(false) }

    var pack by rememberSaveable(sheet.id, draft) { mutableStateOf(sheet.preferredPack) }
    var newUnit by rememberSaveable(sheet.id, draft) { mutableStateOf<String?>(null) }
    var unitAmount by rememberSaveable(sheet.id, draft) { mutableStateOf("") }
    var mergeInto by rememberSaveable(sheet.id, draft) { mutableStateOf<String?>(null) }
    var allUnits by rememberSaveable(sheet.id, draft) { mutableStateOf(false) }
    var soldIn by rememberSaveable(sheet.id, draft) { mutableStateOf(sheet.soldIn) }

    val changes =
        ItemChanges(
            name = name.trim().takeIf { it.isNotEmpty() && !it.equals(sheet.name, ignoreCase = true) },
            amount = amount.trim().takeIf { it != sheet.amount },
            aisle = aisle.takeIf { it != sheet.aisle },
            alwaysAisle = always,
            groupChanged = group != sheet.group,
            group = group,
            packChanged = pack != sheet.preferredPack,
            pack = pack.takeIf { it.isNotBlank() },
            soldIn = soldIn.takeIf { it != sheet.soldIn },
        )

    val dirty =
        pack != sheet.preferredPack || name != sheet.name || amount != sheet.amount ||
            aisle != sheet.aisle || group != sheet.group || newGroup.isNotBlank() || soldIn != sheet.soldIn
    SideEffect { onDirty(dirty) }
    val save = {
        // A plain rename just saves; one that would make two rows one is asked about first.
        val other = changes.name?.let(mergesWith)
        if (other != null) mergeInto = other else bad = !onSave(changes)
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Step AC: one small form. Change amount: the name, the amount and the aisle. Category and usual pack: those two.
            if (!extras) {
                OutlinedTextField(
                    value = name,
                    enabled = !sheet.saving,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().testTag("edit-name"),
                )
                OutlinedTextField(
                    value =
                        TextFieldValue(
                            amount,
                            TextRange(amountSelection.start.coerceAtMost(amount.length), amountSelection.end.coerceAtMost(amount.length)),
                        ),
                    enabled = !sheet.saving,
                    onValueChange = {
                        amount = it.text
                        amountSelection = it.selection
                        bad = false
                    },
                    label = { Text("Total needed, e.g. 3 or 500 g") },
                    isError = bad,
                    supportingText =
                        when {
                            bad -> ({ Text("Enter an amount, like 2 or 200 ml") })
                            // Step AC: the item's other kind of amount, said in words; the form leaves it as it is.
                            sheet.amountRest != null -> ({ Text("Also ${sheet.amountRest} on the list, kept as it is") })
                            else -> null
                        },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (!changes.isEmpty && name.isNotBlank() && !sheet.saving) save() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(amountFocus).testTag("edit-qty"),
                )
                val unit = ItemEdit.unitOf(amount)
                // The current unit and its exact alternatives first; the rest behind "More units".
                val common = ItemEdit.commonUnits(unit)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (u in if (allUnits) ItemEdit.UNITS else common) {
                        FilterChip(
                            enabled = !sheet.saving,
                            selected = u == unit,
                            onClick = {
                                if (u != unit) {
                                    val converted = ItemEdit.withUnit(amount, u)
                                    if (converted != null) {
                                        amount = converted
                                    } else {
                                        // No conversion: the amount is asked for, never carried over as if it were one.
                                        newUnit = u
                                        unitAmount = ""
                                    }
                                    bad = false
                                }
                            },
                            label = { Text(u) },
                            shape = PillShape,
                            colors = basilChipColors(),
                            modifier = Modifier.testTag("unit-$u"),
                        )
                    }
                    TextButton(
                        onClick = { allUnits = !allUnits },
                        enabled = !sheet.saving,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("more-units"),
                    ) { Text(if (allUnits) "Fewer units" else "More units") }
                }

                soldIn?.let { now -> SoldIn(now, sheet, onPick = { soldIn = it }) }

                var aisleMenu by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(
                        onClick = { aisleMenu = true },
                        enabled = !sheet.saving,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("edit-aisle"),
                    ) {
                        Icon(aisle.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Aisle: ${aisle.displayName}", Modifier.weight(1f))
                        Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = aisleMenu, onDismissRequest = { aisleMenu = false }) {
                        for (a in AisleCode.entries) {
                            DropdownMenuItem(
                                text = { Text(a.displayName) },
                                leadingIcon = { Icon(a.icon, contentDescription = null) },
                                trailingIcon = { if (a == aisle) Icon(Icons.Rounded.Check, contentDescription = null) },
                                onClick = {
                                    aisleMenu = false
                                    // The category stays: it is the ingredient's own, for good, and moving one row must
                                    // not take it away (nor could the move's Undo give it back).
                                    aisle = a
                                },
                                modifier = Modifier.testTag("aisle-${a.name}"),
                            )
                        }
                    }
                }
                // Step AB: a hand-added item's move is remembered without asking (the message says so, with Undo).
                if (aisle != sheet.aisle && !sheet.byHand) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            enabled = !sheet.saving,
                            checked = always,
                            onCheckedChange = { always = it },
                            modifier = Modifier.testTag("always-aisle"),
                        )
                        Text(
                            "Always put ${name.trim().ifEmpty { sheet.name }} in ${aisle.displayName}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            if (extras) {
                OutlinedTextField(
                    value = pack,
                    enabled = !sheet.saving,
                    onValueChange = {
                        pack = it
                        bad = false
                    },
                    label = { Text("Usual pack at ${sheet.storeName}, e.g. 400 g") },
                    isError = bad,
                    supportingText = if (bad) ({ Text("Enter a size, like 400 g or 1 l") }) else null,
                    modifier = Modifier.fillMaxWidth().testTag("preferred-pack"),
                )
                SectionLabel("Category")
                val groups = (sheet.groups[aisle].orEmpty() + listOfNotNull(group)).distinct()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        enabled = !sheet.saving,
                        selected = group == null,
                        onClick = { group = null },
                        label = { Text("None") },
                        shape = PillShape,
                        colors = basilChipColors(),
                        modifier = Modifier.testTag("group-none"),
                    )
                    for (g in groups) {
                        FilterChip(
                            enabled = !sheet.saving,
                            selected = g == group,
                            onClick = { group = g },
                            label = { Text(g) },
                            shape = PillShape,
                            colors = basilChipColors(),
                            modifier = Modifier.testTag("group-$g"),
                        )
                    }
                }
                val addGroup = {
                    newGroup.trim().takeIf { it.isNotEmpty() }?.let {
                        group = it.replaceFirstChar { c -> c.uppercase() }
                        newGroup = ""
                    }
                }
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newGroup,
                        enabled = !sheet.saving,
                        onValueChange = { newGroup = it },
                        label = { Text("New category") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { addGroup() }),
                        modifier = Modifier.weight(1f).testTag("new-group"),
                    )
                    FilledTonalButton(
                        onClick = { addGroup() },
                        enabled = newGroup.isNotBlank() && !sheet.saving,
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        Text("Add")
                    }
                }
                if (changes.groupChanged) {
                    Text(
                        "The category is kept for next time too.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        sheet.saveError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("item-save-error")) }
        Button(
            onClick = save,
            enabled = !changes.isEmpty && name.isNotBlank() && !sheet.saving,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save-item"),
        ) { Text(if (sheet.saving) "Saving…" else "Save changes") }
    }
    mergeInto?.let { other ->
        AlertDialog(
            onDismissRequest = { mergeInto = null },
            title = { Text("Merge with $other?") },
            text = { Text("$other is already on the list: ${sheet.name} and it become one row.") },
            confirmButton = {
                TextButton(onClick = {
                    mergeInto = null
                    bad = !onSave(changes)
                }, modifier = Modifier.testTag("merge-confirm")) { Text("Merge and save") }
            },
            dismissButton = { TextButton(onClick = { mergeInto = null }) { Text("Cancel") } },
        )
    }
    newUnit?.let { unit ->
        UnitAmountDialog(
            from = ItemEdit.unitOf(amount),
            unit = unit,
            typed = unitAmount,
            onType = { unitAmount = it },
            onConfirm = { text ->
                // The draft only: Save still persists it.
                amount = text
                newUnit = null
                unitAmount = ""
                bad = false
            },
            onCancel = {
                newUnit = null
                unitAmount = ""
            },
        )
    }
}

/**
 * "Sold in: tin", for a row whose "1 tin" is the catalogue's word: the name can't change that, so it is put right here,
 * and kept for next time.
 */
@Composable
private fun SoldIn(
    now: String,
    sheet: ItemSheet,
    onPick: (String) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { menu = true },
            enabled = !sheet.saving,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("edit-sold-in"),
        ) {
            Text("Sold in: $now", Modifier.weight(1f))
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            for (c in Display.CONTAINERS) {
                DropdownMenuItem(
                    text = { Text(c.replaceFirstChar { it.uppercase() }) },
                    trailingIcon = { if (c == now) Icon(Icons.Rounded.Check, contentDescription = null) },
                    onClick = {
                        menu = false
                        onPick(c)
                    },
                    modifier = Modifier.testTag("sold-in-$c"),
                )
            }
        }
    }
    if (now != sheet.soldIn) {
        Text(
            "Kept for next time too" + (sheet.filedAs?.let { ", for $it as well." } ?: "."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("sold-in-kept"),
        )
    }
}

/**
 * A unit with no exact conversion from the current one (g to ml, a count to kg): the amount is typed for the new
 * unit. Nothing is suggested, so no density or pack size is implied. Use stays off until the amount is a positive
 * number; what is typed is kept, with what to fix, until it is.
 */
@Composable
private fun UnitAmountDialog(
    from: String?,
    unit: String,
    typed: String,
    onType: (String) -> Unit,
    onConfirm: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val proposal = ItemEdit.propose(typed, unit)
    var tried by rememberSaveable(unit) { mutableStateOf(false) }
    val showError = proposal.error != null && (typed.isNotBlank() || tried)
    val focus = remember { FocusRequester() }
    LaunchedEffect(unit) { runCatching { focus.requestFocus() } }
    val unitName = if (unit == ItemEdit.EACH) "a count" else unit
    val fromName =
        when (from) {
            null -> "this amount"
            ItemEdit.EACH -> "a count"
            else -> from
        }
    AlertDialog(
        onDismissRequest = onCancel,
        // As the home amount dialog (N.8): a text field in a platform-width dialog never settles its layout.
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("unit-amount-dialog"),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Change to $unitName") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("There is no conversion from $fromName to $unitName. Enter the amount you need.")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = typed,
                        onValueChange = onType,
                        label = { Text("Amount") },
                        isError = showError,
                        supportingText = if (showError) ({ Text(proposal.error!!) }) else null,
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                        keyboardActions =
                            KeyboardActions(onDone = {
                                val text = proposal.text
                                if (text != null) onConfirm(text) else tried = true
                            }),
                        modifier = Modifier.weight(1f).focusRequester(focus).testTag("unit-amount"),
                    )
                    if (unit != ItemEdit.EACH) {
                        Text(unit, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("unit-amount-unit"))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = proposal.text != null,
                onClick = { proposal.text?.let(onConfirm) },
                modifier = Modifier.testTag("unit-amount-use"),
            ) { Text(proposal.text?.let { "Use $it" } ?: "Use amount") }
        },
        dismissButton = { TextButton(onClick = onCancel, modifier = Modifier.testTag("unit-amount-cancel")) { Text("Cancel") } },
    )
}
