package com.robert4lyf.hypershop.ui.meals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.robert4lyf.hypershop.core.nutrition.BatchPortions
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.NewBatch
import com.robert4lyf.hypershop.core.nutrition.PortionCount
import com.robert4lyf.hypershop.data.MealPreview
import com.robert4lyf.hypershop.data.MealSource

/**
 * Another batch, as it is being said: [on], that it is to be one, and what it made and how much of that is left, each
 * null until it is touched and then just what was typed. Nothing is begun by any of it: "Log" or "Start" does that.
 */
@Stable
internal class NewBatchState(
    on: Boolean,
    made: String?,
    left: String?,
) {
    var on by mutableStateOf(on)
    var made by mutableStateOf(made)
    var left by mutableStateOf(left)

    /** What the field shows: what was typed, or what [p] offers, or nothing where nobody has said what it makes. */
    fun madeText(p: MealPreview): String = made ?: p.makes?.let(PortionCount::typed).orEmpty()

    private fun made(p: MealPreview): Exact? = BatchPortions.made(madeText(p))

    /** All of it, less what has gone in the freezer these few days, until another number is typed. */
    fun leftText(p: MealPreview): String =
        left ?: made(p)?.let { PortionCount.typed(maxOf(it - Exact.of(p.frozenLately.toLong()), Exact.ZERO)) }.orEmpty()

    /** The batch as it stands on the screen, or null while a number is missing or cannot be. */
    fun read(p: MealPreview): NewBatch? {
        val made = made(p) ?: return null
        if (!asksLeft(p)) return NewBatch(made)
        return BatchPortions.left(leftText(p), made)?.let { NewBatch(made, it) }
    }

    companion object {
        val Saver =
            listSaver<NewBatchState, String?>(
                save = { listOf(it.on.toString(), it.made, it.left) },
                restore = { NewBatchState(it[0].toBoolean(), it[1], it[2]) },
            )

        /** Some of it may have gone already, from before there were batches or to the freezer: how much is left is asked. */
        fun asksLeft(p: MealPreview): Boolean = p.loggedBefore || p.frozenLately > 0
    }
}

@Composable
internal fun rememberNewBatch(): NewBatchState = rememberSaveable(saver = NewBatchState.Saver) { NewBatchState(false, null, null) }

/** "3 of 4 left" or "Start new batch": which of them it is. With none left of this one, only the other can be had. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BatchChips(
    batch: CookedBatch,
    another: Boolean,
    /** With none left it still can be chosen: to put the number right. */
    emptyToo: Boolean = false,
    onAnother: (Boolean) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilterChip(
            selected = !another,
            onClick = { onAnother(false) },
            enabled = emptyToo || batch.left.isPositive,
            label = { Text(BatchPortions.label(batch)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("batch-this"),
        )
        FilterChip(
            selected = another,
            onClick = { onAnother(true) },
            label = { Text("Start new batch") },
            modifier = Modifier.heightIn(min = 48.dp).testTag("batch-new"),
        )
    }
}

/** What a new batch made, and, where some of it may have gone already, how much is left now. */
@Composable
internal fun NewBatchFields(
    state: NewBatchState,
    preview: MealPreview,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val madeText = state.madeText(preview)
        val made = BatchPortions.made(madeText)
        PortionsField(
            madeText,
            "Portions made",
            "batch-made",
            "Up to ${PortionCount.label(BatchPortions.MAX)}".takeIf { madeText.isNotBlank() && made == null },
        ) { state.made = it }
        if (made != null && NewBatchState.asksLeft(preview)) {
            val leftText = state.leftText(preview)
            LeftField(leftText, made, "Left now", "batch-left-now") { state.left = it }
        }
    }
}

/** How many are left: none, up to [most]. */
@Composable
private fun LeftField(
    text: String,
    most: Exact,
    label: String,
    tag: String,
    onText: (String) -> Unit,
) = PortionsField(text, label, tag, "Up to ${PortionCount.label(most)}".takeIf { BatchPortions.left(text, most) == null }, onText)

/** A number of portions, typed; [wrong] is said under it while it is not one that can be. */
@Composable
private fun PortionsField(
    text: String,
    label: String,
    tag: String,
    wrong: String?,
    onText: (String) -> Unit,
) {
    OutlinedTextField(
        value = text,
        onValueChange = { onText(it.take(MAX_TYPED)) },
        label = { Text(label) },
        supportingText = wrong?.let { { Text(it) } },
        isError = wrong != null,
        singleLine = true,
        // Not the number pad: "4 1/2" has a stroke in it.
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
}

/**
 * "3 of 4 left" tapped on a recipe's page: how many are left put right (some given away, or never written down), or
 * another batch begun. Neither logs a meal, and what was logged from this batch stays this batch's.
 */
@Composable
internal fun BatchDialog(
    name: String,
    batch: CookedBatch,
    actions: MealActions,
    onDismiss: () -> Unit,
) {
    val new = rememberNewBatch()
    var typed by rememberSaveable(batch.id) { mutableStateOf<String?>(null) }
    val text = typed ?: PortionCount.typed(batch.left)
    val left = BatchPortions.left(text, batch.most)
    // What a new one would be: read when it is asked for, and again when this one has changed under it.
    val preview by produceState<MealPreview?>(null, batch, new.on) {
        value = if (new.on) actions.preview(MealSource.Recipe(batch.libraryKey, starts = ASKED)) else null
    }
    val starts = preview?.let(new::read)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("batch-form"),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BatchChips(batch, new.on, emptyToo = true) { new.on = it }
                if (new.on) {
                    preview?.let { NewBatchFields(new, it) }
                } else {
                    LeftField(text, batch.most, "Portions left", "batch-left-field") { typed = it }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (new.on) actions.startBatch(name, batch, starts!!) else actions.setLeft(name, batch, left!!)
                    onDismiss()
                },
                enabled = if (new.on) starts != null else left != null && left != batch.left,
                modifier = Modifier.heightIn(min = 48.dp).testTag("batch-save"),
            ) { Text(if (new.on) "Start" else "Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp).testTag("batch-cancel")) {
                Text("Cancel")
            }
        },
    )
}

/** That another batch is asked for, before it is known how big: what a preview needs to know, and no more. */
internal val ASKED = NewBatch(Exact.ONE)

private const val MAX_TYPED = 10
