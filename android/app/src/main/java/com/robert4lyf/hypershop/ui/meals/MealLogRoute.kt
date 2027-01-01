package com.robert4lyf.hypershop.ui.meals

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.robert4lyf.hypershop.data.LoggedMeal
import com.robert4lyf.hypershop.data.MealEdit
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.ui.common.ScreenHeader
import com.robert4lyf.hypershop.ui.common.cardLift
import com.robert4lyf.hypershop.ui.common.liftsMessages
import com.robert4lyf.hypershop.ui.list.show
import com.robert4lyf.hypershop.ui.theme.card
import com.robert4lyf.hypershop.ui.util.collectOnMain
import com.robert4lyf.hypershop.ui.util.factoryFor
import com.robert4lyf.hypershop.ui.util.onMain
import java.time.LocalDate

/** What the meal log's screen can do. */
data class MealLogActions(
    val onDay: (LocalDate) -> Unit = {},
    val onEdit: (LoggedMeal, MealEdit) -> Unit = { _, _ -> },
    val onDelete: (LoggedMeal) -> Unit = {},
    /** A meal's open page was closed under it because the meal was changed somewhere else. */
    val onChanged: () -> Unit = {},
)

/** The meal log, from the knife and fork on the Recipes tab. */
@Composable
fun MealLogRoute(
    container: AppContainer,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
) {
    val vm: MealLogViewModel = viewModel(factory = factoryFor { MealLogViewModel(container) })
    val ui by vm.ui.collectOnMain()
    LaunchedEffect(vm) { onMain { vm.events.collect { show(container, snackbar, it) } } }
    MealLogScreen(
        ui,
        actions =
            MealLogActions(
                onDay = vm::show,
                onEdit = { meal, change -> vm.edit(meal, change) },
                onDelete = { vm.delete(it) },
                onChanged = { vm.changed() },
            ),
        meals = vm.logging.actions,
        onBack = onBack,
    )
}

/** One day of what was logged as eaten, stateless. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealLogScreen(
    ui: MealLogUi,
    actions: MealLogActions = MealLogActions(),
    meals: MealActions = MealActions(),
    onBack: () -> Unit = {},
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    var pickingDay by rememberSaveable { mutableStateOf(false) }
    // The meal whose page is open, by id and by the version the page opened on, so it survives a rotation. The page
    // is of that version and no other: changed anywhere else, it closes and says so, and is never saved over the change.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var editingVersion by rememberSaveable { mutableIntStateOf(0) }
    val logging = rememberLogMeal()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize().testTag("meal-log"),
                // Room under the last meal for the + button.
                contentPadding = PaddingValues(bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "top") { ScreenHeader(title = "Meal log", onBack = onBack, backTag = "meals-back") }
                if (ui.loaded) {
                    item(key = "day") { DayBar(ui.day, ui.today, onDay = actions.onDay, onPick = { pickingDay = true }) }
                    item(key = "logged") { Logged(ui) }
                    items(ui.meals, key = { it.id }) { meal ->
                        MealCard(meal, onOpen = {
                            editingVersion = meal.version
                            editing = meal.id
                        })
                    }
                }
            }
            FloatingActionButton(
                onClick = { picking = true },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp).liftsMessages().testTag("meals-add"),
                shape = MaterialTheme.shapes.large,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Rounded.Add, contentDescription = "Log a meal", modifier = Modifier.size(28.dp)) }
        }
    }
    if (pickingDay) {
        DayPicker(ui.day, ui.today, onDismiss = { pickingDay = false }) {
            pickingDay = false
            actions.onDay(it)
        }
    }
    if (picking) {
        ModalBottomSheet(onDismissRequest = { picking = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            MealPicker(ui) {
                picking = false
                logging.open(it)
            }
        }
    }
    LogMealHost(logging, meals)
    val opened = ui.meals.firstOrNull { it.id == editing }
    if (editing != null && ui.loaded && opened?.version != editingVersion) {
        // Not the meal this page opened on any more: deleted, moved to another day, or changed on another screen.
        val changed = opened != null
        LaunchedEffect(editing, editingVersion) {
            editing = null
            if (changed) actions.onChanged()
        }
    }
    opened?.takeIf { it.version == editingVersion }?.let { meal ->
        // What the page's buttons act on is the meal its fields were filled from.
        key(meal.id, meal.version) {
            EditMealDialog(
                meal,
                meals,
                onSave = {
                    editing = null
                    actions.onEdit(meal, it)
                },
                onDelete = {
                    editing = null
                    actions.onDelete(meal)
                },
                onDismiss = { editing = null },
                most = meal.batchId?.let { ui.batches[it] }?.let { it.left + meal.portions },
            )
        }
    }
}

/** "‹ Today · Fri 1 Jan ›": a day back, a day on (never past today), or the date tapped for any day. */
@Composable
private fun DayBar(
    day: LocalDate,
    today: LocalDate,
    onDay: (LocalDate) -> Unit,
    onPick: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onDay(day.minusDays(1)) }, modifier = Modifier.size(48.dp).testTag("day-back")) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "The day before")
        }
        val said = MealLogText.day(day, today)
        val date = MealLogText.date(day, today)
        TextButton(
            onClick = onPick,
            modifier =
                Modifier.weight(
                    1f,
                ).heightIn(min = 48.dp).semantics { contentDescription = "$said, $date. Choose a day" }.testTag("day-pick"),
        ) {
            Text(
                if (said == date) date else "$said · $date",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
        }
        IconButton(onClick = { onDay(day.plusDays(1)) }, enabled = day < today, modifier = Modifier.size(48.dp).testTag("day-on")) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "The day after")
        }
    }
}

/**
 * What was logged for the day: the five figures over its meals, each said to be partial or not known where it is.
 * "Logged", and how many meals: never a total for the day, and with no meals no figure at all.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Logged(ui: MealLogUi) {
    if (ui.meals.isEmpty()) {
        Text(
            "Nothing logged",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp).testTag("nothing-logged"),
        )
        return
    }
    val lines = MealLogText.day(ui.totals)
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).cardLift(MaterialTheme.shapes.large).testTag("logged"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.card,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Logged · ${MealLogText.meals(ui.meals.size)}",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            for (line in lines) {
                // One thing to hear: "Protein, 82 g, partial". The figure goes under its name when the two don't fit.
                FlowRow(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.testTag("logged-${line.name}"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(line.name, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        line.value,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (line.short) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (lines.any { it.short }) {
                Text(
                    MealLogText.SHORT,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp).testTag("logged-short"),
                )
            }
        }
    }
}

@Composable
private fun MealCard(
    meal: LoggedMeal,
    onOpen: () -> Unit,
) {
    Surface(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .cardLift(MaterialTheme.shapes.large)
            .clip(MaterialTheme.shapes.large)
            .clickable(onClickLabel = "Change", role = Role.Button, onClick = onOpen)
            .testTag("meal-${meal.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.card,
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(MealLogText.time(meal.at), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(meal.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(MealLogText.line(meal), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MealLogText.from(meal)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** What to log: this week's meals, what is in the freezer, a saved recipe by name, or something else. */
@Composable
private fun MealPicker(
    ui: MealLogUi,
    onPick: (LogTarget) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val typed = query.trim()
    val saved =
        if (typed.isEmpty()) {
            ui.saved.take(
                RECENT,
            )
        } else {
            ui.saved.filter { it.title.contains(typed, ignoreCase = true) }.take(MATCHES)
        }
    LazyColumn(Modifier.fillMaxWidth().testTag("meal-picker"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "title") {
            Text(
                "What did you eat?",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() },
            )
        }
        item(key = "other") {
            PickRow(MealPick("Something else", "A snack, a takeaway, a meal out", LogTarget.Other), "pick-other", onPick)
        }
        if (typed.isEmpty()) {
            picks("This week", ui.week, "week", onPick)
            picks("In the freezer", ui.frozen, "frozen", onPick)
        }
        if (ui.saved.isNotEmpty()) {
            item(key = "search") {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(MAX_QUERY) },
                    label = { Text("Find a saved recipe") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("pick-search"),
                )
            }
            picks(if (typed.isEmpty()) "Saved recipes" else null, saved, "saved", onPick)
            if (typed.isNotEmpty() && saved.isEmpty()) {
                item(key = "none") {
                    Text("No matches", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp))
                }
            }
        }
    }
}

private fun LazyListScope.picks(
    heading: String?,
    picks: List<MealPick>,
    tag: String,
    onPick: (LogTarget) -> Unit,
) {
    if (picks.isEmpty()) return
    heading?.let {
        item(key = "h-$tag") {
            Text(
                it,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
            )
        }
    }
    items(picks.size, key = { i -> "$tag-${picks[i].target.encode()}" }) { i -> PickRow(picks[i], "pick-$tag-$i", onPick) }
}

@Composable
private fun PickRow(
    pick: MealPick,
    tag: String,
    onPick: (LogTarget) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClickLabel = MealLogText.LOG_MEAL, role = Role.Button) { onPick(pick.target) }
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) {}
            .testTag(tag),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(pick.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        pick.sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

private const val RECENT = 30
private const val MATCHES = 50
private const val MAX_QUERY = 60
