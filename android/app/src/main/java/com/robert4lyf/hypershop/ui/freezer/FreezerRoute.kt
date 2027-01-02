package com.robert4lyf.hypershop.ui.freezer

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.ui.common.EmptyHero
import com.robert4lyf.hypershop.ui.common.ScreenHeader
import com.robert4lyf.hypershop.ui.common.cardLift
import com.robert4lyf.hypershop.ui.common.liftsMessages
import com.robert4lyf.hypershop.ui.list.show
import com.robert4lyf.hypershop.ui.meals.LogMealHost
import com.robert4lyf.hypershop.ui.meals.LogTarget
import com.robert4lyf.hypershop.ui.meals.MealLogText
import com.robert4lyf.hypershop.ui.meals.rememberLogMeal
import com.robert4lyf.hypershop.ui.recipes.RecipeArt
import com.robert4lyf.hypershop.ui.theme.card
import com.robert4lyf.hypershop.ui.util.collectOnMain
import com.robert4lyf.hypershop.ui.util.factoryFor
import com.robert4lyf.hypershop.ui.util.onMain
import java.time.LocalDate

/** What the freezer's screen can do. */
data class FreezerActions(
    /** What, how many, when, and the batch of the recipe they come out of, if they do. */
    val onPut: (String, Int, LocalDate, CookedBatch?) -> Unit = { _, _, _, _ -> },
    val onPortions: (FrozenRow, Int) -> Unit = { _, _ -> },
    val onEdit: (FrozenRow, String, Int, LocalDate) -> Unit = { _, _, _, _ -> },
    val onRemove: (FrozenRow) -> Unit = {},
    /** "Log meal": the review of a portion of this line eaten. */
    val onLog: (FrozenRow) -> Unit = {},
)

/** The freezer, from the snowflake on the Recipes tab. */
@Composable
fun FreezerRoute(
    container: AppContainer,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
) {
    val vm: FreezerViewModel = viewModel(factory = factoryFor { FreezerViewModel(container) })
    val ui by vm.ui.collectOnMain()
    LaunchedEffect(vm) { onMain { vm.events.collect { show(container, snackbar, it) } } }
    val logging = rememberLogMeal()
    LogMealHost(logging, vm.logging.actions)
    FreezerScreen(
        ui,
        today = vm.today,
        actions =
            FreezerActions(
                onPut = { name, n, on, from -> vm.put(name, n, on, from) },
                onPortions = { row, n -> vm.setPortions(row, n) },
                onEdit = { row, name, n, on -> vm.edit(row, name, n, on) },
                onRemove = { vm.remove(it) },
                onLog = { logging.open(LogTarget.Frozen(it.id)) },
            ),
        onBack = onBack,
    )
}

/** What is in the freezer, frozen longest ago first, stateless. */
@Composable
fun FreezerScreen(
    ui: FreezerUi,
    today: LocalDate,
    actions: FreezerActions = FreezerActions(),
    onBack: () -> Unit = {},
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    // By id, so it survives a rotation.
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize().testTag("freezer-list"),
                // Room under the last line for the + button.
                contentPadding = PaddingValues(bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "top") {
                    val total = ui.food.sumOf { it.portions }
                    ScreenHeader(
                        title = "Freezer",
                        subtitle = if (total > 0) "${portions(total)}, oldest first" else null,
                        onBack = onBack,
                        backTag = "freezer-back",
                    )
                }
                if (ui.loaded && ui.food.isEmpty()) {
                    item(key = "empty") {
                        EmptyHero(
                            "Nothing in the freezer yet",
                            body = "Tap + to add what you have, or \"Put in the freezer\" on a recipe's page after cooking it.",
                        )
                    }
                }
                items(ui.food, key = { it.id }) { row ->
                    FrozenCard(
                        row,
                        today,
                        onOpen = { editing = row.id },
                        onPortions = { actions.onPortions(row, it) },
                        onLog = { actions.onLog(row) },
                    )
                }
            }
            FloatingActionButton(
                onClick = { adding = true },
                // A message stays clear of it: going through a freezer is one + after another.
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp).liftsMessages().testTag("freezer-add"),
                shape = MaterialTheme.shapes.large,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Rounded.Add, contentDescription = "Put something in the freezer", modifier = Modifier.size(28.dp)) }
        }
    }
    if (adding) {
        FreezerDialog(
            FreezerForm(saved = ui.saved, batches = ui.batches),
            today,
            onSave = { name, n, on, from ->
                adding = false
                actions.onPut(name, n, on, from)
            },
            onDismiss = { adding = false },
        )
    }
    ui.food.firstOrNull { it.id == editing }?.let { row ->
        FreezerDialog(
            FreezerForm(row.name, row.fromRecipe, row.portions, row.frozenOn, editing = true),
            today,
            onSave = { name, n, on, _ ->
                editing = null
                actions.onEdit(row, name, n, on)
            },
            onDismiss = { editing = null },
            onRemove = {
                editing = null
                actions.onRemove(row)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FrozenCard(
    row: FrozenRow,
    today: LocalDate,
    onOpen: () -> Unit,
    onPortions: (Int) -> Unit,
    onLog: () -> Unit,
) {
    Surface(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .cardLift(MaterialTheme.shapes.large)
            .clip(MaterialTheme.shapes.large)
            .clickable(onClickLabel = "Change", onClick = onOpen)
            .testTag("frozen-${row.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.card,
    ) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RecipeArt(row.name, row.photo, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(row.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        frozenLine(row.frozenOn, today),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // Under the name: the button's own padding makes up the rest. "Log meal" wraps under it when there is no room.
            FlowRow(Modifier.padding(start = 46.dp), verticalArrangement = Arrangement.Center) {
                PortionsStepper(row.portions, onPortions, tag = "portions-${row.id}", least = 0)
                TextButton(onClick = onLog, modifier = Modifier.heightIn(min = 48.dp).testTag("log-${row.id}")) {
                    Text(MealLogText.LOG_MEAL)
                }
            }
        }
    }
}
