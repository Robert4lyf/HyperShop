package com.robert4lyf.hypershop.ui.freezer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.robert4lyf.hypershop.core.nutrition.BatchPortions
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.data.ListRepository
import com.robert4lyf.hypershop.ui.common.CheckRow
import com.robert4lyf.hypershop.ui.common.ServingsStepper
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

internal fun portions(n: Int) = if (n == 1) "1 portion" else "$n portions"

/** "Frozen today", "Frozen 4 Dec · 3 weeks ago": when, never "use by". Another year's date says so. */
internal fun frozenLine(
    on: LocalDate,
    today: LocalDate,
): String {
    val days = ChronoUnit.DAYS.between(on, today)
    val ago =
        when {
            days <= 0 -> return "Frozen today"
            days == 1L -> return "Frozen yesterday"
            days < 14 -> "$days days ago"
            days < 63 -> "${days / 7} weeks ago"
            days < 730 -> "${ChronoUnit.MONTHS.between(on, today)} months ago"
            else -> "${ChronoUnit.YEARS.between(on, today)} years ago"
        }
    val date = DateTimeFormatter.ofPattern(if (on.year == today.year) "d MMM" else "d MMM yyyy", Locale.getDefault()).format(on)
    return "Frozen $date · $ago"
}

/**
 * How many portions to offer first: what was cooked beyond the recipe's own servings (cooking 8 of a recipe for 4 leaves
 * 4), else all of it. Only where the number starts.
 */
internal fun portionsToOffer(
    cookingFor: Int?,
    written: Int?,
): Int =
    when {
        cookingFor == null -> written ?: 1
        written != null && cookingFor > written -> cookingFor - written
        else -> cookingFor
    }.coerceIn(1, ListRepository.MAX_PORTIONS)

/** What the form starts with. */
data class FreezerForm(
    val name: String = "",
    /** A saved recipe's portions: the name is the recipe's. */
    val fixedName: Boolean = false,
    val portions: Int = 1,
    /** Null: today. */
    val frozenOn: LocalDate? = null,
    /** Correcting what is there, rather than putting more in. */
    val editing: Boolean = false,
    /** Saved recipes' titles, offered as the name is typed. */
    val saved: List<String> = emptyList(),
    /** The batch there is of a saved recipe, by [batchName] of its title: what the portions can come out of. */
    val batches: Map<String, CookedBatch> = emptyMap(),
)

/** A recipe's name as [FreezerForm.batches] has it: typed in any case, it is that recipe. */
internal fun batchName(title: String) = title.trim().lowercase()

/**
 * "Put in the freezer": what, how many portions and when it was frozen (today, unless changed). While there is a whole
 * portion left of a batch of it, they come out of that batch, and no more than are left, unless the tick is taken off.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FreezerDialog(
    form: FreezerForm,
    today: LocalDate,
    onSave: (String, Int, LocalDate, CookedBatch?) -> Unit,
    onDismiss: () -> Unit,
    onRemove: () -> Unit = {},
) {
    var name by rememberSaveable { mutableStateOf(form.name) }
    var n by rememberSaveable { mutableIntStateOf(form.portions) }
    var day by rememberSaveable { mutableLongStateOf((form.frozenOn ?: today).toEpochDay()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var fromBatch by rememberSaveable { mutableStateOf(true) }
    val batch = form.batches[batchName(name)]?.takeIf { BatchPortions.whole(it.left) > 0 }
    val from = batch?.takeIf { fromBatch }
    val most = from?.let { BatchPortions.whole(it.left) } ?: ListRepository.MAX_PORTIONS
    AlertDialog(
        onDismissRequest = onDismiss,
        // As the unit amount dialog: with a text field, a platform-width dialog never goes idle in tests of this screen size.
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("freezer-form"),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(if (form.editing) "In the freezer" else "Put in the freezer") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (form.fixedName) {
                    Text(form.name, style = MaterialTheme.typography.titleMedium)
                } else {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(MAX_NAME) },
                        label = { Text("What is it?") },
                        singleLine = true,
                        keyboardOptions =
                            KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth().testTag("freezer-name"),
                    )
                    val typed = name.trim()
                    val offered =
                        if (typed.length < 2 || form.saved.any { it.equals(typed, ignoreCase = true) }) {
                            emptyList()
                        } else {
                            form.saved.filter { it.contains(typed, ignoreCase = true) }
                        }
                    if (offered.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (title in offered.take(OFFERED)) {
                                SuggestionChip(onClick = { name = title }, label = { Text(title, maxLines = 1) })
                            }
                        }
                    }
                }
                batch?.let { b ->
                    CheckRow("From the batch · ${BatchPortions.label(b)}", fromBatch, "freezer-from-batch") { fromBatch = it }
                }
                PortionsStepper(
                    minOf(n, most),
                    onChange = { n = it },
                    tag = "freezer-portions",
                    modifier = Modifier.offset(x = (-12).dp),
                    most = most,
                )
                AssistChip(
                    onClick = { picking = true },
                    label = { Text(frozenLine(LocalDate.ofEpochDay(day), today)) },
                    leadingIcon = { Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("freezer-day"),
                )
                if (form.editing) {
                    TextButton(
                        onClick = onRemove,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.offset(x = (-12).dp).testTag("freezer-remove"),
                    ) { Text("Remove from the freezer") }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name.trim(), minOf(n, most), LocalDate.ofEpochDay(day), from) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("freezer-save"),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (picking) {
        FrozenOnPicker(LocalDate.ofEpochDay(day), today, onDismiss = { picking = false }) {
            day = it.toEpochDay()
            picking = false
        }
    }
}

/** "− 4 portions +". Down to [least]: 0 on the freezer's own list, where the last one out takes the line with it. */
@Composable
internal fun PortionsStepper(
    n: Int,
    onChange: (Int) -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    least: Int = 1,
    most: Int = ListRepository.MAX_PORTIONS,
) = ServingsStepper(
    n,
    onChange,
    tag = tag,
    modifier = modifier,
    label = ::portions,
    fewer = if (least == 0) "Take a portion out" else "Fewer portions",
    more = if (least == 0) "Put a portion in" else "More portions",
    least = least,
    most = most,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FrozenOnPicker(
    day: LocalDate,
    today: LocalDate,
    onDismiss: () -> Unit,
    onPick: (LocalDate) -> Unit,
) {
    // The picker's days are midnights in UTC, whatever the phone's zone.
    val state =
        rememberDatePickerState(
            initialSelectedDateMillis = day.toEpochDay() * MS_PER_DAY,
            yearRange = today.year - YEARS_BACK..today.year,
            selectableDates =
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today.toEpochDay() * MS_PER_DAY

                    override fun isSelectableYear(year: Int) = year <= today.year
                },
        )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(Math.floorDiv(it, MS_PER_DAY))) } }) {
                Text("OK")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state, title = null, headline = null, showModeToggle = false)
    }
}

private const val MS_PER_DAY = 24 * 60 * 60 * 1000L
private const val YEARS_BACK = 10
private const val OFFERED = 3
private const val MAX_NAME = 80
