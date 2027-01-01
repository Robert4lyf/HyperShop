package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.robert4lyf.hypershop.core.nutrition.Food
import com.robert4lyf.hypershop.core.nutrition.FoodState
import com.robert4lyf.hypershop.core.nutrition.Gap
import com.robert4lyf.hypershop.core.nutrition.LabelBasis
import com.robert4lyf.hypershop.core.nutrition.LabelEdit
import com.robert4lyf.hypershop.core.nutrition.LineEdit
import com.robert4lyf.hypershop.core.nutrition.LineKey
import com.robert4lyf.hypershop.core.nutrition.LineNutrition
import com.robert4lyf.hypershop.core.nutrition.Outcome
import com.robert4lyf.hypershop.core.nutrition.PortionsEdit
import com.robert4lyf.hypershop.core.nutrition.PortionsFrom
import com.robert4lyf.hypershop.core.nutrition.RecipeNutrition
import com.robert4lyf.hypershop.core.nutrition.Usual
import com.robert4lyf.hypershop.core.nutrition.UsualChange
import com.robert4lyf.hypershop.core.nutrition.UsualEntry

/**
 * What was said on a line's page, with what the page showed when it was opened: which recipe ([recipe], its
 * [RecipeNutrition.recipe]), what was then kept about the line ([was]), and, for each thing ticked "Remember for other
 * recipes", what was then remembered for the same thing ([UsualChange.was]). It is kept only against exactly that.
 */
data class LineSaid(
    val recipe: String,
    val was: LineEdit?,
    val edit: LineEdit,
    val remember: List<UsualChange> = emptyList(),
)

/** What the nutrition card and its review can change: what you say about a line, and how many portions it makes. */
data class NutritionActions(
    /** What was said about a line, for this recipe, and with it what was ticked "Remember for other recipes" (nothing unless ticked). */
    val onLine: (LineSaid) -> Unit = {},
    /** The table's food by its id, for saying what would be remembered of it. */
    val food: (String) -> Food? = { null },
    /** What one of something usually weighs, changed for every recipe; and one remembered thing forgotten. */
    val onUsualWeight: (UsualEntry, String) -> Unit = { _, _ -> },
    val onUsualForget: (UsualEntry) -> Unit = {},
    /** Back to what the app works out by itself for that line. */
    val onClear: (LineKey) -> Unit = {},
    /** How many portions it really makes; null for the recipe's own number again. */
    val onPortions: (String?) -> Unit = {},
    /** Foods in the table for what was typed. */
    val search: (String) -> List<Food> = { emptyList() },
    /**
     * "These are fine to leave out": the list that was on the screen when it was tapped, by what it is known by
     * ([RecipeNutrition.omittedToken]), so that a list which changed underneath is not agreed to unseen. Null takes it back.
     */
    val onOmitted: (String?) -> Unit = {},
)

/**
 * A saved recipe's nutrition, small: an estimate of the energy and protein in a portion, more behind "Details", and
 * "Review N ingredients" only while some of them aren't counted. A figure short of an ingredient is a "Partial
 * estimate"; one with lines left out and not agreed is "Estimated so far"; one nobody has is not known, never nought.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NutritionCard(
    title: String,
    n: RecipeNutrition,
    actions: NutritionActions,
    modifier: Modifier = Modifier,
) {
    val s = remember(n) { NutritionText.summary(n) }
    var details by rememberSaveable { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var portions by rememberSaveable { mutableStateOf(false) }
    if (reviewing) NutritionReview(title, n, actions, onPortions = { portions = true }) { reviewing = false }
    if (portions) PortionsDialog(n, onSet = actions.onPortions) { portions = false }
    Surface(
        modifier = modifier.fillMaxWidth().testTag("nutrition-card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
            // One thing to hear: what it is an estimate of, the figures, and what is still to do.
            Column(Modifier.fillMaxWidth().testTag("nutrition-figures").clearAndSetSemantics { contentDescription = s.spoken }) {
                Text(s.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(s.figures ?: NutritionText.NOT_YET, style = MaterialTheme.typography.titleMedium)
            }
            if (details) {
                Column(Modifier.padding(top = 8.dp).testTag("nutrition-more"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((name, value) in s.details) {
                        // Side by side where there is room; at the largest text the figure goes under its name.
                        FlowRow(
                            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.Start),
                        ) {
                            Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = true))
                            Text(value, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    val small = MaterialTheme.typography.bodySmall
                    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
                    Text(s.basis, style = small, color = quiet)
                    s.leftOut?.let { Text(it, style = small, color = quiet) }
                    s.settled?.let { Text(it, style = small, color = quiet) }
                    s.estimated?.let { Text(it, style = small, color = quiet) }
                    Text(NutritionText.SOURCE, style = small, color = quiet)
                }
            }
            // In line with the text: a text button's own padding hangs outside.
            FlowRow(Modifier.offset(x = (-12).dp)) {
                if (s.review > 0) {
                    TextButton(onClick = { reviewing = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("nutrition-review")) {
                        Text("Review ${NutritionText.ingredients(s.review)}")
                    }
                }
                if (s.omitted > 0) {
                    TextButton(onClick = { reviewing = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("nutrition-omitted")) {
                        Text("${s.omitted} left out")
                    }
                }
                if (s.needsPortions) {
                    TextButton(onClick = {
                        portions = true
                    }, modifier = Modifier.heightIn(min = 48.dp).testTag("nutrition-set-portions")) { Text("Set portions") }
                }
                TextButton(onClick = { details = !details }, modifier = Modifier.heightIn(min = 48.dp).testTag("nutrition-details")) {
                    Text(if (details) "Hide details" else "Details")
                }
                if (details && s.review == 0 && s.omitted == 0) {
                    TextButton(onClick = {
                        reviewing = true
                    }, modifier = Modifier.heightIn(min = 48.dp).testTag("nutrition-ingredients")) { Text("Ingredients") }
                }
            }
        }
    }
}

/** Every line of the recipe and what the estimate makes of it: what to review first, then what is counted, then what isn't. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NutritionReview(
    title: String,
    n: RecipeNutrition,
    actions: NutritionActions,
    onPortions: () -> Unit,
    onClose: () -> Unit,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // By what the line is known by, not its place: if the recipe changes underneath, the page is of the line that was
        // opened or it closes, and what was typed on it is never said of whichever line took its place.
        var editing by rememberSaveable { mutableStateOf<String?>(null) }
        val open = editing?.let { key -> n.lines.firstOrNull { lineTag(it.key) == key } }
        SideEffect { if (editing != null && open == null) editing = null }
        open?.let { l -> key(editing) { LineEditor(l, n.recipe, n.remembered, actions) { editing = null } } }
        val s = remember(n) { NutritionText.summary(n) }
        Surface(Modifier.fillMaxSize().testTag("nutrition-review-screen"), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                TextButton(onClick = onClose, modifier = Modifier.offset(x = (-12).dp).heightIn(min = 48.dp).testTag("nutrition-back")) {
                    Text("Back to recipe")
                }
                Text("Nutrition", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // The button beside the words where there is room, and under them at the largest text.
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        s.basis,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.align(Alignment.CenterVertically).testTag("nutrition-basis"),
                    )
                    TextButton(
                        onClick = onPortions,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("nutrition-portions"),
                    ) { Text("Portions made") }
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.testTag("nutrition-review-list")) {
                    val leftOut = n.notCounted.filter { !(it.outcome as Outcome.NotCounted).why.settled }
                    section("To review", n.toReview) { editing = it }
                    section("Counted", n.counted) { editing = it }
                    // Left out by the app, listed, and agreed to once for all of them: never one by one, never unseen.
                    // The agreement comes after the lines it is an agreement to.
                    section("Left out", leftOut, after = { OmittedAgreement(n, actions.onOmitted) }) { editing = it }
                    section("Not eaten, or nothing in it", n.notCounted - leftOut.toSet()) { editing = it }
                }
            }
        }
    }
}

/** One tap for every line the app left out, under those lines: "These are fine to leave out", and its Undo. */
@Composable
private fun OmittedAgreement(
    n: RecipeNutrition,
    onOmitted: (String?) -> Unit,
) {
    if (n.omittedConfirmed) {
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("You agreed to leave these out", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { onOmitted(null) }, modifier = Modifier.heightIn(min = 48.dp).testTag("nutrition-omitted-undo")) {
                Text("Undo")
            }
        }
    } else {
        FilledTonalButton(
            onClick = { onOmitted(n.omittedToken) },
            modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp).testTag("nutrition-omitted-ok"),
        ) { Text("These are fine to leave out") }
    }
}

private fun LazyListScope.section(
    heading: String,
    lines: List<LineNutrition>,
    after: (@Composable () -> Unit)? = null,
    onOpen: (String) -> Unit,
) {
    if (lines.isEmpty()) return
    item(key = "h-$heading") {
        Text(
            "$heading (${lines.size})",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
        )
    }
    items(lines, key = { "l-${it.index}" }) { l ->
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(onClickLabel = "Correct", role = Role.Button) { onOpen(lineTag(l.key)) }
                .padding(vertical = 8.dp)
                .testTag("nutrition-line-${l.index}"),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(l.line.raw.trim(), style = MaterialTheme.typography.bodyLarge)
            Text(
                NutritionText.status(l),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.run { if (l.outcome is Outcome.Unresolved) tertiary else onSurfaceVariant },
            )
        }
        HorizontalDivider()
    }
    after?.let { item(key = "after-$heading") { it() } }
}

private fun lineTag(k: LineKey) = "${k.hash}:${k.nth}:${k.of}"

/** A weight, a figure from a label: digits and one point, as [Exact.parseDecimal] reads them. A comma typed for the point is one. */
private fun decimal(text: String): String {
    val t = text.replace(',', '.').filter { it.isDigit() || it == '.' }
    val whole = t.substringBefore('.').take(6)
    return if ('.' in t) "$whole.${t.substringAfter('.').replace(".", "").take(2)}" else whole
}

@Composable
internal fun NumberField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    tag: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
) = OutlinedTextField(
    value = value,
    onValueChange = { onChange(decimal(it)) },
    label = { Text(label) },
    supportingText = supporting?.let { { Text(it) } },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    modifier = modifier.fillMaxWidth().testTag(tag),
)

/**
 * One line, corrected: which food it is, what the part eaten weighs, that it isn't eaten at all, or the figures off
 * its pack. For nutrition only: the recipe's line and the shopping list are not touched.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LineEditor(
    l: LineNutrition,
    /** The recipe the line is of, and what was remembered for every recipe, as the review showed them. */
    recipe: String,
    kept: Usual,
    actions: NutritionActions,
    onDismiss: () -> Unit,
) {
    // What was kept about the line when its page was opened: what the fields start from, and what a Save is a change of.
    val shown by rememberSaveable { mutableStateOf(l.edit?.encode()) }
    val was = LineEdit.decode(shown)
    // What the fields start from. Nothing of a side this line no longer has: that was said of something else.
    val from = was.takeUnless { l.choiceGone }
    val counted = l.outcome as? Outcome.Counted
    val asked = l.outcome as? Outcome.Unresolved
    val candidates = asked?.candidates.orEmpty()
    val known = counted?.food ?: asked?.food
    var food by rememberSaveable { mutableStateOf(from?.food) }
    var foodLabel by rememberSaveable { mutableStateOf(counted?.food?.takeIf { it.id == from?.food }?.label) }
    var query by rememberSaveable { mutableStateOf("") }
    var grams by rememberSaveable { mutableStateOf(from?.grams.orEmpty()) }
    var excluded by rememberSaveable { mutableStateOf(from?.excluded == true) }
    var include by rememberSaveable { mutableStateOf(from?.include == true) }
    // Which side of an "A or B" line it is, once chosen: everything else on the page is then about that side alone.
    val option = l.option?.text
    // Not chosen yet: the page asks only that. A food or a weight here would be of one side without saying which.
    val choosing = l.options.size > 1 && option == null && counted == null
    val needsDrained = (asked?.food ?: counted?.food)?.state == FoodState.CANNED_DRAINED && asked?.why == Gap.NEEDS_EDIBLE_WEIGHT
    var label by rememberSaveable { mutableStateOf(from?.label != null) }
    var perPortion by rememberSaveable { mutableStateOf(from?.label?.per == LabelBasis.PER_PORTION) }
    var kcal by rememberSaveable { mutableStateOf(from?.label?.kcal.orEmpty()) }
    var protein by rememberSaveable { mutableStateOf(from?.label?.protein.orEmpty()) }
    var fat by rememberSaveable { mutableStateOf(from?.label?.fat.orEmpty()) }
    var carbohydrate by rememberSaveable { mutableStateOf(from?.label?.carbohydrate.orEmpty()) }
    var fibre by rememberSaveable { mutableStateOf(from?.label?.fibre.orEmpty()) }
    var used by rememberSaveable { mutableStateOf(from?.label?.portions ?: "1") }
    // Off unless it is ticked, each time: a correction is of this recipe, and nothing is learnt from saving one.
    var remember by rememberSaveable { mutableStateOf(false) }
    // What one weighs, once it is typed over; until then, the weight above shared among as many as the line says.
    var eachTyped by rememberSaveable { mutableStateOf<String?>(null) }
    // The entry itself, as it was when its page was opened: not whatever is kept under its key by the time Save is tapped.
    var changing by rememberSaveable { mutableStateOf<String?>(null) }
    // A weight the "Use your usual" shortcut put in, while it is still what is in the field.
    var offered by rememberSaveable { mutableStateOf<String?>(null) }
    val memory = l.memory
    UsualEntry.decode(changing)?.let { e ->
        UsualDialog(e, onChange = { actions.onUsualWeight(e, it) }, onForget = { actions.onUsualForget(e) }) { changing = null }
    }

    /** Another food: a weight the shortcut put in was of the other one, and what was ticked to be remembered was too. */
    fun choose(
        id: String?,
        name: String?,
    ) {
        if (id != food) {
            if (offered != null && grams == offered) grams = ""
            offered = null
            remember = false
            eachTyped = null
        }
        food = id
        foodLabel = name
    }
    val edit =
        LineEdit(
            line = l.key.hash,
            nth = l.key.nth,
            of = l.key.of,
            excluded = excluded,
            include = include && !excluded,
            food = food.takeIf { !excluded && !label },
            grams = grams.ifBlank { null }.takeIf { !excluded && !(label && perPortion) },
            // With a label too: its figures are for that side's own weight.
            option = option.takeIf { !excluded },
            label =
                if (label && !excluded) {
                    LabelEdit(
                        if (perPortion) LabelBasis.PER_PORTION else LabelBasis.PER_100G,
                        kcal,
                        protein,
                        fat.ifBlank { null },
                        carbohydrate.ifBlank { null },
                        fibre.ifBlank { null },
                        used.takeIf { perPortion },
                    )
                } else {
                    null
                },
        )
    // A label half typed isn't wrong yet: say what is, once both figures it needs are there.
    val per100 = label && !perPortion
    // What a tin's label is per 100 g of is what is left in it drained: never the tin.
    val drained = needsDrained || (per100 && l.tinDrained)
    val noWeight = per100 && grams.isBlank() && l.writtenGrams == null
    val unfinished = label && !excluded && (kcal.isBlank() || protein.isBlank() || noWeight)
    val problem = if (unfinished) null else edit.problem()
    val leftOut = l.outcome is Outcome.NotCounted && !excluded
    // What could be remembered of what is being said: the food chosen here, for a name the table doesn't know; and
    // what one weighs, for so many of a thing. Only what the line itself allows ([LineMemory]), and only if ticked.
    val plain = !excluded && !label && !include
    val chosen = food?.takeIf { plain }?.let(actions.food)
    val foodEntry = chosen?.let { f -> memory.food?.let { UsualEntry.food(it, f) } }
    val weighs = chosen ?: known?.takeIf { plain && food == null }
    val weightScope = memory.weight?.takeIf { plain && it.learnable && grams.isNotBlank() && weighs?.let(UsualEntry::weighable) == true }
    val each = eachTyped ?: weightScope?.let { NutritionText.each(grams, it.count) }.orEmpty()
    val weightEntry = weightScope?.let { UsualEntry.weight(it, weighs!!, each) }
    val canRemember = foodEntry != null || weightScope != null
    // Each with what the review saw kept for the same thing, or that it saw nothing: kept only against that.
    val remembered =
        if (remember && canRemember) listOfNotNull(foodEntry, weightEntry).map { UsualChange(it, kept.under(it.key)) } else emptyList()
    // The food the page now stands at: chosen here, or the one the line was read as.
    val effective = food ?: known?.id
    val eachProblem = "What one weighs is out of range".takeIf { remember && weightScope != null && weightEntry == null }
    val countedAs = counted?.grams?.let { "Counted as ${NutritionText.plain(it)} g. " }.orEmpty()
    val typical = counted?.portion?.let(NutritionText::source)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().testTag("nutrition-editor"), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().imePadding().padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column {
                    Text(l.line.raw.trim(), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    // Where a typical weight came from, so that it can be checked and overruled.
                    typical?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("nutrition-typical"),
                        )
                    }
                    Text(
                        NutritionText.status(l),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Whose figures, and which row of theirs: CoFID's, or FoodData Central's where CoFID has none.
                    counted?.food?.let(NutritionText::foodSource)?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("nutrition-food-source"),
                        )
                    }
                }
                // "A or B": one tap says which. Its own amount and its own food are then what is counted; never both, and
                // never the first for being first.
                if (l.options.size > 1 && !excluded) {
                    Column(Modifier.testTag("nutrition-options")) {
                        Text("Which one?", style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                        l.options.forEachIndexed { i, o ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .selectable(selected = o.text == option, role = Role.RadioButton) {
                                        if (o.text != option) {
                                            // Another side is another thing: what was said of the first does not go with it.
                                            val chosen = LineEdit(line = l.key.hash, nth = l.key.nth, of = l.key.of, option = o.text)
                                            actions.onLine(LineSaid(recipe, was, chosen, emptyList()))
                                            onDismiss()
                                        }
                                    }
                                    .testTag("nutrition-option-$i"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = o.text == option, onClick = null)
                                Text(o.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                }
                // Counted by something remembered: whose it is, that nothing was weighed today, and the way to change it
                // for every recipe. A weight typed below is for this recipe only.
                for (e in listOfNotNull(memory.usedFood, memory.usedWeight)) {
                    val kind = e.kind.name.lowercase()
                    Column(Modifier.testTag("nutrition-usual-$kind")) {
                        Text(NutritionText.usualUsed(e), style = MaterialTheme.typography.bodyMedium)
                        TextButton(
                            onClick = { changing = e.encode() },
                            modifier = Modifier.offset(x = (-12).dp).heightIn(min = 48.dp).testTag("nutrition-usual-change-$kind"),
                        ) { Text("Change for every recipe") }
                    }
                }
                // Remembered for a line that says this, and not used by itself because something about this line is in
                // doubt: one tap puts it in, for this recipe, to be looked at and saved.
                if (!excluded && !(label && perPortion)) {
                    memory.offeredFood?.takeIf { !label && food != it.food }?.let { e ->
                        FilledTonalButton(
                            onClick = { choose(e.food, e.foodName) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("nutrition-offer-food"),
                        ) { Text("Use your usual: ${e.foodName}") }
                    }
                    // One of a food weighs what one of that food weighs: with another food chosen here, it is not offered.
                    // With a label per 100 g, only what was left of this tin drained: that is what its figures go by.
                    memory.offeredWeight?.takeIf { it.food == effective && (!label || it.tin != null) }?.let { e ->
                        val total = memory.weight?.count?.let { n -> e.gramsValue?.let { NutritionText.plain(n * it) } }
                        if (total != null && grams != total) {
                            FilledTonalButton(
                                onClick = {
                                    grams = total
                                    offered = total
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("nutrition-offer-weight"),
                            ) { Text("Use your usual: ${NutritionText.usualEach(e)}, $total g") }
                        }
                    }
                }
                if (!excluded && !choosing) {
                    // The food and its weight first: most lines that are asked about only need the weight.
                    if (!label) {
                        FoodChooser(food, foodLabel ?: known?.label, candidates, query, { query = it }, actions.search) {
                            choose(it?.id, it?.label)
                        }
                    }
                    if (!(label && perPortion)) {
                        NumberField(
                            grams,
                            { grams = it },
                            if (drained) "Drained weight, g" else "Weight eaten, g",
                            "nutrition-grams",
                            supporting =
                                when {
                                    // What figures per 100 g go by: the line's own weight, or one that is needed.
                                    drained -> "From the tin's label"
                                    per100 && grams.isBlank() ->
                                        l.writtenGrams?.let { "${NutritionText.plain(it)} g in the recipe" } ?: "Needed"
                                    else -> countedAs + "Without bone, skin or peel"
                                },
                        )
                    }
                    // One tap, and off by default: this recipe only unless it is ticked. Ticked, it says exactly what will be
                    // remembered, and what one weighs is there to be looked at and put right before it is.
                    if (canRemember) {
                        Toggle("Remember for other recipes", remember, "nutrition-remember") { remember = it }
                        if (remember) {
                            val tin = weightScope?.tin != null
                            if (weightScope != null) {
                                NumberField(
                                    each,
                                    { eachTyped = it },
                                    if (tin) "One tin, drained, g" else "One weighs, g",
                                    "nutrition-each",
                                    supporting = if (tin) "From the tin's label" else "Without shell, bone, skin or peel",
                                )
                            }
                            Column(Modifier.testTag("nutrition-remember-preview")) {
                                for ((e, before) in remembered) {
                                    Text(NutritionText.usualTitle(e), style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        NutritionText.usualDetail(e),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    // Something else is remembered for the same thing: said, so that it is not replaced unseen.
                                    if (before != null && before != e) {
                                        Text(
                                            "In place of ${NutritionText.usualTitle(before)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.testTag("nutrition-remember-replaces"),
                                        )
                                    }
                                }
                                Text(
                                    weightEntry?.let(NutritionText::usualScope) ?: NutritionText.USUAL_SCOPE,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Toggle("Use the figures on its pack", label, "nutrition-label") { label = it }
                    if (label) {
                        // One under the other at the largest text, rather than either cut short.
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                !perPortion,
                                onClick = { perPortion = false },
                                label = { Text("Per 100 g") },
                                modifier = Modifier.testTag("label-100g"),
                            )
                            FilterChip(
                                perPortion,
                                onClick = { perPortion = true },
                                label = { Text("Per portion") },
                                modifier = Modifier.testTag("label-portion"),
                            )
                        }
                        NumberField(kcal, { kcal = it }, "Energy, kcal", "label-kcal")
                        NumberField(protein, { protein = it }, "Protein, g", "label-protein")
                        NumberField(fat, { fat = it }, "Fat, g (if you have it)", "label-fat")
                        NumberField(carbohydrate, { carbohydrate = it }, "Carbohydrate, g (if you have it)", "label-carbohydrate")
                        NumberField(fibre, { fibre = it }, "Fibre, g (if you have it)", "label-fibre")
                        if (perPortion) {
                            NumberField(
                                used,
                                { used = it },
                                "Portions of it used",
                                "label-portions",
                                supporting = "As the pack counts them",
                            )
                        }
                    }
                    if (leftOut) Toggle("Count it", include, "nutrition-include") { include = it }
                }
                Toggle("Not eaten: leave it out", excluded, "nutrition-exclude") { excluded = it }
                (problem ?: eachProblem)?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("nutrition-problem"))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        enabled = problem == null && eachProblem == null && !unfinished,
                        onClick = {
                            if (edit.isEmpty) actions.onClear(l.key) else actions.onLine(LineSaid(recipe, was, edit, remembered))
                            onDismiss()
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("nutrition-save"),
                    ) { Text("Save") }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("nutrition-cancel"),
                    ) { Text("Cancel") }
                    if (was != null) {
                        TextButton(
                            onClick = {
                                actions.onClear(l.key)
                                onDismiss()
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("nutrition-clear"),
                        ) { Text("Undo my changes") }
                    }
                }
            }
        }
    }
}

/** A switch with its words, one thing to tap and to hear. */
@Composable
private fun Toggle(
    text: String,
    on: Boolean,
    tag: String,
    onChange: (Boolean) -> Unit,
) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Switch, onValueChange = onChange).testTag(tag),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    Switch(checked = on, onCheckedChange = null)
}

/** Which food of the table the line is: the one it is counted as, the ones it might be, or one searched for by name. */
@Composable
private fun FoodChooser(
    chosen: String?,
    /** What it is counted as now, or was chosen to be. */
    now: String?,
    candidates: List<Food>,
    query: String,
    onQuery: (String) -> Unit,
    search: (String) -> List<Food>,
    onChoose: (Food?) -> Unit,
) {
    val found = remember(query) { if (query.isBlank()) emptyList() else search(query) }
    val offered = (if (query.isBlank()) candidates else found).take(MAX_OFFERED)
    Column {
        Text("Food", style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        now?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 4.dp).testTag("nutrition-food-now"))
        }
        OutlinedTextField(
            value = query,
            onValueChange = { onQuery(it.take(MAX_QUERY)) },
            label = { Text(if (now == null) "Find the food" else "Find another food") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("nutrition-food-search"),
        )
        if (query.isNotBlank() && offered.isEmpty()) {
            Text("Not in the table. Its pack's figures can be typed instead.", style = MaterialTheme.typography.bodyMedium)
        }
        for (f in offered) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(selected = f.id == chosen, role = Role.RadioButton) { onChoose(f.takeUnless { it.id == chosen }) }
                    .testTag("nutrition-food-${f.id}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = f.id == chosen, onClick = null)
                Text(f.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}

/** How many portions the recipe really makes, for nutrition only: the recipe's own "Serves" is left as it is. */
@Composable
private fun PortionsDialog(
    n: RecipeNutrition,
    onSet: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(n.portions?.let(NutritionText::plain).orEmpty()) }
    val ok = PortionsEdit(n.recipe, text).problem() == null
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Portions made") },
        text = {
            NumberField(text, {
                text = it
            }, "Portions", "portions-field", supporting = "How many it really makes. The recipe and your list stay as they are.")
        },
        confirmButton = {
            TextButton(
                enabled = ok,
                onClick = {
                    onSet(text)
                    onDismiss()
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("portions-save"),
            ) { Text("Set") }
        },
        dismissButton = {
            Row {
                if (n.portionsFrom == PortionsFrom.CONFIRMED) {
                    TextButton(
                        onClick = {
                            onSet(null)
                            onDismiss()
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("portions-clear"),
                    ) { Text("Use the recipe's") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

private const val MAX_OFFERED = 8
private const val MAX_QUERY = 60
