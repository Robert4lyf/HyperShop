package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.core.parse.LineScaler
import com.robert4lyf.hypershop.ui.common.ServingsStepper
import com.robert4lyf.hypershop.ui.common.rememberOpenLink
import com.robert4lyf.hypershop.ui.common.webLink
import com.robert4lyf.hypershop.ui.freezer.portionsToOffer
import java.time.LocalDate

/**
 * Saved text only: the ingredients, the method and your notes, with the original recipe a tap away; nothing is generated.
 *
 * "Cooking for N" changes the amounts shown and nothing else: not the list, not the recipe. It opens at the size last
 * shopped for ([LibraryRow.cookingFor]). A line [LineScaler] can't be sure of stays as written and says so, and so do the
 * steps, whose amounts are never touched.
 */
@Composable
internal fun CookingView(
    detail: RecipeDetail,
    today: LocalDate,
    onFreeze: (Int, LocalDate, CookedBatch?) -> Unit,
    /** "Mark as cooked" (true), offered while it is ready to cook, and its Undo (false). */
    onCooked: (Boolean) -> Unit = {},
    /** "Log meal": the review of a portion eaten, of what is being cooked for that many. Nothing else here logs one. */
    onLog: (Int?) -> Unit = {},
    onClose: () -> Unit,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val view = LocalView.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(view, lifecycle) {
            val previous = view.keepScreenOn
            val observer = LifecycleEventObserver { _, _ -> view.keepScreenOn = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
            lifecycle.addObserver(observer)
            view.keepScreenOn = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            onDispose {
                lifecycle.removeObserver(observer)
                view.keepScreenOn = previous
            }
        }
        val open = rememberOpenLink()
        val written = detail.servings?.takeIf { it > 0 }
        var people by rememberSaveable(detail.row.key) { mutableStateOf(detail.row.cookingFor ?: written ?: 0) }
        val by = if (written == null) Rational.ONE else Rational.of(people.toLong(), written.toLong())
        val scaled = by != Rational.ONE
        var freezing by rememberSaveable(detail.row.key) { mutableStateOf(false) }
        if (freezing) {
            FreezeRecipeDialog(detail.row, portionsToOffer(people.takeIf { it > 0 }, written), today, onFreeze) { freezing = false }
        }
        val scaler = remember { LineScaler() }
        val sections = remember(detail.sections, by) { detail.sections.map { (h, lines) -> h to lines.map { scaler.scale(it, by) } } }
        Surface(Modifier.fillMaxSize().testTag("cooking-view"), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                TextButton(onClick = onClose) { Text("Back to recipe") }
                Text(detail.row.title, style = MaterialTheme.typography.headlineMedium)
                Text(
                    when {
                        written == null -> "Saved recipe · servings not recorded"
                        scaled -> "The recipe is written for $written"
                        else -> "Saved recipe · serves $written"
                    },
                )
                if (written != null) {
                    ServingsStepper(
                        people,
                        onChange = { people = it },
                        tag = "cooking-for",
                        // In line with the text: the button's own padding hangs outside.
                        modifier = Modifier.offset(x = (-12).dp),
                        label = { "Cooking for $it" },
                        fewer = "Cook for fewer",
                        more = "Cook for more",
                    )
                }
                val url = webLink(detail.row.url)
                url?.let {
                    FilledTonalButton(
                        onClick = { open(it) },
                        modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp).testTag("cooking-original"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Open original recipe")
                    }
                }
                LazyColumn(contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    item {
                        Text(if (scaled) "Ingredients for $people" else "Ingredients as saved", style = MaterialTheme.typography.titleLarge)
                    }
                    sections.forEachIndexed { index, (heading, lines) ->
                        heading?.let { item(key = "h-$index") { Text(it, style = MaterialTheme.typography.titleMedium) } }
                        items(lines) { line ->
                            // One thing to hear: the line, and that its amount is not for this many.
                            Column(Modifier.semantics(mergeDescendants = true) {}) {
                                Text(line.text, style = MaterialTheme.typography.bodyLarge)
                                if (line.asWritten) {
                                    Text(
                                        "As written, for $written",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                }
                            }
                        }
                    }
                    methodSteps(
                        detail.row.method,
                        large = true,
                        note = if (scaled) "As written, for $written: amounts in the steps haven't changed" else null,
                    )
                    item {
                        Text("Your cooking notes", style = MaterialTheme.typography.titleLarge)
                        Text(
                            detail.row.notes ?: "No cooking notes saved yet.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    // Last, for when it is cooked: what isn't eaten today.
                    item(key = "freeze") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            var cooked by rememberSaveable(detail.row.key) { mutableStateOf(false) }
                            if (detail.row.ready || cooked) {
                                Cooked(cooked, onCooked = {
                                    cooked = it
                                    onCooked(it)
                                })
                            }
                            InTheFreezer(detail.row, today)
                            FilledTonalButton(
                                onClick = { freezing = true },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("cooking-freeze"),
                            ) {
                                Icon(Icons.Rounded.AcUnit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text(PUT_IN_FREEZER)
                            }
                            // Eaten is its own thing to say: cooked, or frozen, is neither.
                            FilledTonalButton(
                                onClick = { onLog(people.takeIf { it > 0 }) },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("cooking-log"),
                            ) {
                                Text(com.robert4lyf.hypershop.ui.meals.MealLogText.LOG_MEAL)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "Mark as cooked", and once tapped that it is, with Undo: the message below is behind this screen. */
@Composable
private fun Cooked(
    cooked: Boolean,
    onCooked: (Boolean) -> Unit,
) {
    if (!cooked) {
        Button(onClick = { onCooked(true) }, modifier = Modifier.heightIn(min = 48.dp).testTag("cooking-cooked")) {
            Text(MARK_COOKED)
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("✓ Cooked", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = { onCooked(false) }, modifier = Modifier.testTag("cooking-cooked-undo")) { Text("Undo") }
        }
    }
}
