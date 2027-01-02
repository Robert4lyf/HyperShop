package com.robert4lyf.hypershop.ui.meals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.MealKind
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.PortionCount
import com.robert4lyf.hypershop.core.nutrition.TypedFigures
import com.robert4lyf.hypershop.data.LogRequest
import com.robert4lyf.hypershop.data.LoggedMeal
import com.robert4lyf.hypershop.data.MealEdit
import com.robert4lyf.hypershop.data.MealLog
import com.robert4lyf.hypershop.data.MealPreview
import com.robert4lyf.hypershop.data.MealSource
import com.robert4lyf.hypershop.ui.common.CheckRow
import com.robert4lyf.hypershop.ui.freezer.frozenLine
import java.math.BigInteger
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** The review for whatever [state] has open, over the screen that opened it. */
@Composable
internal fun LogMealHost(
    state: LogMealState,
    actions: MealActions,
) {
    val target = state.open ?: return
    val id = state.id ?: return
    // Each review its own: what was chosen in the last one is not carried into the next.
    key(id) { LogMealDialog(target, id, actions, onDismiss = state::close) }
}

/** What logging would write, once read: null inside for a recipe or a freezer line that is not there any more. */
private data class Read(
    val preview: MealPreview?,
)

/**
 * "Log meal": when it was eaten, how many portions, and what will be logged, before anything is. "Log" writes one
 * meal under [id], which the screen made when this opened; nothing is written before it, and nothing else by it
 * unless the freezer's tick says so, or it is the first of a new batch.
 *
 * A portion of a recipe is a portion of a batch of it, and there are no more to have than are left. With no batch yet,
 * what was cooked is asked here; with none left, "Start new batch" is for you to tap.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LogMealDialog(
    target: LogTarget,
    id: String,
    actions: MealActions,
    onDismiss: () -> Unit,
) {
    val eatenAt = rememberWhen(actions.now())
    val portions = rememberPortions(Exact.ONE)
    var asRecipeNow by rememberSaveable { mutableStateOf(false) }
    var takeOut by rememberSaveable { mutableStateOf(false) }
    val typed = rememberSaveable(saver = TypedState.Saver) { TypedState("", Nutrient.entries.map { "" }) }
    val another = rememberNewBatch()
    val source: MealSource? =
        when (target) {
            is LogTarget.Recipe -> MealSource.Recipe(target.libraryKey, ASKED.takeIf { another.on }, asRecipeNow, target.cookingFor)
            is LogTarget.Frozen -> MealSource.Frozen(target.freezerId, asRecipeNow)
            LogTarget.Other -> null
        }
    // What would be logged, read again whenever what is asked for is another thing.
    val read by produceState<Read?>(null, source) { value = source?.let { Read(actions.preview(it)) } }
    val other = target is LogTarget.Other
    val preview = read?.preview
    // Of a recipe: the batch there is, or, with none or when you say so, another that is begun with this meal.
    val cooked = preview?.cooked
    val starting = target is LogTarget.Recipe && preview != null && (another.on || cooked == null)
    val starts = if (starting) another.read(preview!!) else null
    val most = if (starting) starts?.left else cooked?.left
    val eaten = portions.held(most)
    val snapshot: MealSnapshot? = if (other) typed.read()?.let { MealSnapshot.typed(it, 0) } else preview?.snapshot
    val name = if (other) MealLog.named(typed.name) else preview?.name.orEmpty()
    val frozen = preview?.frozen
    // Whole portions that are there to take: the only amount the tick can be about.
    val toTake = eaten?.takeIf { it.den == BigInteger.ONE }?.num?.toInt()?.takeIf { frozen != null && it <= frozen.portions }
    val now = actions.now()
    val today = now.date
    val zone = actions.zone()
    // The time that will be logged, which is the time shown: nothing is eaten at a time still to come.
    val at = eatenAt.at(zone)
    val toCome = at.instant > now.instant
    // The very thing shown, which "Log" is then of: its name, its recipe, its figures, and for the freezer its line.
    val shown = if (other) snapshot?.let { MealPreview(MealKind.OTHER, name, it) } else preview
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("log-meal-form"),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(MealLogText.LOG_MEAL) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    other -> NameField(typed.name) { typed.name = it }
                    read != null && preview == null -> Text("It isn't there any more.", modifier = Modifier.testTag("log-gone"))
                    else -> Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("log-name"))
                }
                frozen?.let {
                    Text(
                        "From the freezer · ${frozenLine(it.frozenOn, today)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                WhenRow(at, zone, today, toCome, onDay = eatenAt::onDay, onMinute = eatenAt::onMinute)
                cooked?.let { b -> BatchChips(b, another.on) { another.on = it } }
                if (starting) NewBatchFields(another, preview!!)
                PortionsRow(portions, most)
                if (other) TypedFields(typed)
                if (preview?.recipeNow != null) {
                    CheckRow("Use the recipe as saved today", asRecipeNow, "log-recipe-now") { asRecipeNow = it }
                    if (asRecipeNow) {
                        Text(
                            MealLogText.RECIPE_NOT_BATCH,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("log-recipe-now-note"),
                        )
                    }
                }
                if (frozen != null && toTake != null) {
                    CheckRow("Take $toTake out of the freezer", takeOut, "log-take-out") { takeOut = it }
                }
                if (eaten != null && snapshot != null) WillLog(snapshot, eaten)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val what =
                        when (target) {
                            is LogTarget.Recipe -> MealSource.Recipe(target.libraryKey, starts, asRecipeNow, target.cookingFor)
                            is LogTarget.Frozen -> MealSource.Frozen(target.freezerId, asRecipeNow, if (takeOut) toTake ?: 0 else 0)
                            LogTarget.Other -> MealSource.Other(name, typed.read().orEmpty())
                        }
                    actions.log(LogRequest(id, what, at, eaten!!, shown!!))
                    onDismiss()
                },
                enabled = eaten != null && shown != null && name.isNotEmpty() && !toCome && (!starting || starts != null),
                modifier = Modifier.heightIn(min = 48.dp).testTag("log-confirm"),
            ) { Text("Log") }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp).testTag("log-cancel"),
            ) { Text("Cancel") }
        },
    )
}

/**
 * A logged meal, opened: when, how many portions, and for something typed its name and figures, changed; or deleted.
 * What a recipe's or a batch's portion held is shown and is not changed here: more portions are more of the same.
 * [most]: what it ate of its batch and what is left of that, which is all there is to have.
 */
@Composable
internal fun EditMealDialog(
    meal: LoggedMeal,
    actions: MealActions,
    onSave: (MealEdit) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    most: Exact? = null,
) {
    // Its own time until another is chosen: the second 01:30 of the night the clocks go back stays the second.
    val eatenAt = rememberWhen(meal.at)
    val now = actions.now()
    val today = now.date
    // The zone it was eaten in, while this phone still knows it.
    val zone = runCatching { ZoneId.of(meal.at.zone) }.getOrDefault(actions.zone())
    val at = eatenAt.at(zone)
    // Its own time stands; a time it is moved to must have come.
    val toCome = at != meal.at && at.instant > now.instant
    val portions = rememberPortions(meal.portions)
    val other = meal.kind == MealKind.OTHER
    val typed =
        rememberSaveable(saver = TypedState.Saver) {
            TypedState(meal.name, Nutrient.entries.map { meal.snapshot[it].amount.orEmpty() })
        }
    val eaten = portions.held(most)
    val snapshot: MealSnapshot? = if (other) typed.read()?.let { MealSnapshot.typed(it, 0) } else meal.snapshot
    val name = if (other) MealLog.named(typed.name) else meal.name
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("edit-meal-form"),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Logged meal") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (other) {
                    NameField(typed.name) { typed.name = it }
                } else {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                }
                MealLogText.from(meal)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                WhenRow(at, zone, today, toCome, onDay = eatenAt::onDay, onMinute = eatenAt::onMinute)
                PortionsRow(portions, most)
                if (other) TypedFields(typed)
                if (eaten != null && snapshot != null) WillLog(snapshot, eaten)
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.offset(x = (-12).dp).heightIn(min = 48.dp).testTag("meal-delete"),
                ) { Text("Delete from the log") }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(MealEdit(at, eaten!!, if (other) MealSource.Other(name, typed.read().orEmpty()) else null)) },
                enabled = eaten != null && snapshot != null && name.isNotEmpty() && !toCome,
                modifier = Modifier.heightIn(min = 48.dp).testTag("meal-save"),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } },
    )
}

/** What the portions chosen come to: the line the log will show. Read out when it changes. */
@Composable
private fun WillLog(
    snapshot: MealSnapshot,
    eaten: Exact,
) {
    Text(
        "${PortionCount.portions(eaten)} · ${MealLogText.figures(snapshot, eaten)}",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("log-figures"),
    )
}

@Composable
private fun NameField(
    name: String,
    onName: (String) -> Unit,
) {
    OutlinedTextField(
        value = name,
        onValueChange = { onName(it.take(MealLog.MAX_NAME)) },
        label = { Text("What was it?") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth().testTag("log-other-name"),
    )
}

/**
 * When it was eaten, as a review holds it: the moment it opened on ([first]: now, or a logged meal's own time) until
 * another day or time is chosen. While the day and minute are [first]'s, the time is [first] itself, offset and all.
 */
@Stable
internal class WhenState(
    val first: EatenAt,
    day: Long,
    minute: Int,
) {
    var day by mutableLongStateOf(day)
        private set
    var minute by mutableIntStateOf(minute)
        private set

    fun onDay(d: Long) {
        day = d
    }

    fun onMinute(m: Int) {
        minute = m
    }

    /**
     * The time that is shown and will be logged. Unchanged, the moment it was. Chosen, that wall time in [zone] as the
     * clocks really showed it: one they skipped is the time they showed instead, one they showed twice is the first.
     */
    fun at(zone: ZoneId): EatenAt =
        if (day == first.day && minute == first.minute) {
            first
        } else {
            EatenAt.of(LocalDate.ofEpochDay(day), LocalTime.ofSecondOfDay(minute * 60L), zone)
        }

    companion object {
        val Saver =
            listSaver<WhenState, String>(
                save = {
                    listOf(
                        "${it.first.day}",
                        "${it.first.minute}",
                        "${it.first.offsetSeconds}",
                        it.first.zone,
                        "${it.day}",
                        "${it.minute}",
                    )
                },
                restore = { WhenState(EatenAt(it[0].toLong(), it[1].toInt(), it[2].toInt(), it[3]), it[4].toLong(), it[5].toInt()) },
            )
    }
}

@Composable
internal fun rememberWhen(first: EatenAt): WhenState =
    rememberSaveable(saver = WhenState.Saver) { WhenState(first, first.day, first.minute) }

/**
 * When it was eaten: the day and the time that will be logged, each a chip that opens its picker. [toCome]: that time
 * has not happened yet, said under them; the buttons that would log it are off.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhenRow(
    at: EatenAt,
    zone: ZoneId,
    today: LocalDate,
    toCome: Boolean,
    onDay: (Long) -> Unit,
    onMinute: (Int) -> Unit,
) {
    var pickingDay by rememberSaveable { mutableStateOf(false) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val said = MealLogText.day(at.date, today)
            AssistChip(
                onClick = { pickingDay = true },
                label = { Text(said) },
                leadingIcon = { Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier =
                    Modifier.heightIn(
                        min = 48.dp,
                    ).semantics { contentDescription = "Eaten $said. Change the day" }.testTag("log-day"),
            )
            val time = MealLogText.time(at, zone)
            AssistChip(
                onClick = { pickingTime = true },
                label = { Text(time) },
                leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier =
                    Modifier.heightIn(
                        min = 48.dp,
                    ).semantics { contentDescription = "Eaten at $time. Change the time" }.testTag("log-time"),
            )
        }
        if (toCome) {
            Text(
                MealLogText.TO_COME,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("log-to-come"),
            )
        }
    }
    if (pickingDay) {
        DayPicker(at.date, today, onDismiss = { pickingDay = false }) {
            onDay(it.toEpochDay())
            pickingDay = false
        }
    }
    if (pickingTime) {
        TimePicker(at.minute, onDismiss = { pickingTime = false }) {
            onMinute(it)
            pickingTime = false
        }
    }
}

/** A day something was eaten on: up to today, never a day to come. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayPicker(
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

/** The time it was eaten, typed: an hour and a minute, which fit where a clock face would not. */
@Composable
private fun TimePicker(
    minute: Int,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
) {
    var hour by rememberSaveable { mutableStateOf("%02d".format(minute / 60)) }
    var min by rememberSaveable { mutableStateOf("%02d".format(minute % 60)) }
    val h = hour.toIntOrNull()?.takeIf { hour.length <= 2 && it in 0..23 }
    val m = min.toIntOrNull()?.takeIf { min.length <= 2 && it in 0..59 }
    val digits: (String) -> String = { text -> text.filter(Char::isDigit).take(2) }
    AlertDialog(
        onDismissRequest = onDismiss,
        // As the freezer's form: with a text field, a platform-width dialog never goes idle in tests of this screen size.
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("log-time-form"),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Eaten at") },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = hour,
                    onValueChange = { hour = digits(it) },
                    label = { Text("Hour") },
                    isError = h == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1f).testTag("log-hour"),
                )
                OutlinedTextField(
                    value = min,
                    onValueChange = { min = digits(it) },
                    label = { Text("Minute") },
                    isError = m == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    modifier = Modifier.weight(1f).testTag("log-minute"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onPick(h!! * 60 + m!!) },
                enabled = h != null && m != null,
                modifier = Modifier.heightIn(min = 48.dp).testTag("log-time-ok"),
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } },
    )
}

/** How many portions: what the field or the chips say, exactly, or nothing while that is not a number of portions. */
@Stable
internal class PortionsState(
    text: String,
    custom: Boolean,
) {
    var text by mutableStateOf(text)
    var custom by mutableStateOf(custom)
    val value: Exact? get() = PortionCount.parse(text)

    /**
     * What will be logged when there are only [most] to have (null: no such limit). More than that from a chip is all
     * that is left; more than that typed is no number of portions.
     */
    fun held(most: Exact?): Exact? {
        val v = value
        if (v == null || most == null || v <= most) return v
        return most.takeIf { !custom && PortionCount.valid(it) }
    }

    companion object {
        val Saver =
            listSaver<PortionsState, String>(
                save = { listOf(it.text, it.custom.toString()) },
                restore = { PortionsState(it[0], it[1].toBoolean()) },
            )
    }
}

@Composable
internal fun rememberPortions(first: Exact): PortionsState =
    rememberSaveable(saver = PortionsState.Saver) { PortionsState(PortionCount.typed(first), first !in PortionCount.QUICK) }

/**
 * "½ 1 1½ 2 Other": one tap for the usual, a field for the rest ("1.25", "3/4", "1 1/2"). With only [most] to have,
 * the chips for more are off, and where that is less than they go up to it has one of its own ("¾" of a portion left).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PortionsRow(
    state: PortionsState,
    most: Exact? = null,
) {
    val held = state.held(most)
    val rest = most?.takeIf { it < PortionCount.QUICK.last() && it !in PortionCount.QUICK && PortionCount.valid(it) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Portions", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (q in (PortionCount.QUICK + listOfNotNull(rest)).sorted()) {
                FilterChip(
                    selected = !state.custom && held == q,
                    enabled = most == null || q <= most,
                    onClick = {
                        state.custom = false
                        state.text = PortionCount.typed(q)
                    },
                    label = { Text(PortionCount.label(q)) },
                    modifier =
                        Modifier
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = PortionCount.portions(q) }
                            .testTag("eaten-${PortionCount.typed(q)}"),
                )
            }
            FilterChip(
                selected = state.custom,
                enabled = most == null || most.isPositive,
                onClick = {
                    // From what it stands at, which may be less than the chip last tapped.
                    if (!state.custom) held?.let { state.text = PortionCount.typed(it) }
                    state.custom = true
                },
                label = { Text("Other") },
                modifier =
                    Modifier.heightIn(
                        min = 48.dp,
                    ).semantics { contentDescription = "Another number of portions" }.testTag("eaten-other"),
            )
        }
        if (state.custom) {
            val upTo = PortionCount.label(minOf(most ?: PortionCount.MAX, PortionCount.MAX))
            OutlinedTextField(
                value = state.text,
                onValueChange = { state.text = it.take(MAX_TYPED) },
                label = { Text("Portions") },
                supportingText = { Text("1.25, 3/4 or 1 1/2. Up to $upTo.") },
                isError = held == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().testTag("eaten-field"),
            )
        }
    }
}

/** Something that is no recipe: its name, and what was typed of one portion, each field empty or a number. */
@Stable
internal class TypedState(
    name: String,
    values: List<String>,
) {
    var name by mutableStateOf(name)
    val text = mutableStateListOf<String>().apply { addAll(values) }

    /** Each nutrient's number, or null for an empty field; null altogether while a field is not a number in range. */
    fun read(): Map<Nutrient, Exact?>? = TypedFigures.read(Nutrient.entries.associateWith { text[it.ordinal] })

    fun bad(n: Nutrient): Boolean = TypedFigures.read(mapOf(n to text[n.ordinal])) == null

    companion object {
        val Saver = listSaver<TypedState, String>(save = { listOf(it.name) + it.text }, restore = { TypedState(it[0], it.drop(1)) })
    }
}

private val FIELDS =
    listOf(
        Nutrient.ENERGY to "kcal",
        Nutrient.PROTEIN to "Protein, g",
        Nutrient.CARBOHYDRATE to "Carbs, g",
        Nutrient.FAT to "Fat, g",
        Nutrient.FIBRE to "Fibre, g",
    )

/** What you know of one portion. None of it is needed: an empty field is not known, and is never counted as nought. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TypedFields(state: TypedState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "For one portion, if you know. Empty is not known.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Two to a line while the labels fit; one to a line with large text, where "Protein, g" needs the width.
        val across = if (LocalDensity.current.fontScale > LARGE_TEXT) 1 else 2
        for (line in FIELDS.chunked(across)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((n, label) in line) {
                    OutlinedTextField(
                        value = state.text[n.ordinal],
                        onValueChange = { state.text[n.ordinal] = it.take(MAX_TYPED) },
                        label = { Text(label) },
                        isError = state.bad(n),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1f).testTag("log-typed-${n.name}"),
                    )
                }
                // The odd one out keeps its half.
                if (line.size < across) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private const val MS_PER_DAY = 24 * 60 * 60 * 1000L
private const val YEARS_BACK = 10
private const val MAX_TYPED = 10
private const val LARGE_TEXT = 1.3f
