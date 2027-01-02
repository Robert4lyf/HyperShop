package com.robert4lyf.hypershop.ui.recipes

import android.app.Activity
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SoupKitchen
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.robert4lyf.hypershop.core.nutrition.BatchPortions
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.core.nutrition.RecipeNutrition
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.ui.common.EmptyHero
import com.robert4lyf.hypershop.ui.common.PillShape
import com.robert4lyf.hypershop.ui.common.SET_SERVINGS
import com.robert4lyf.hypershop.ui.common.ScreenHeader
import com.robert4lyf.hypershop.ui.common.ServingsDialog
import com.robert4lyf.hypershop.ui.common.ServingsStepper
import com.robert4lyf.hypershop.ui.common.cardLift
import com.robert4lyf.hypershop.ui.common.fieldLift
import com.robert4lyf.hypershop.ui.common.label
import com.robert4lyf.hypershop.ui.common.pillFieldColors
import com.robert4lyf.hypershop.ui.common.rememberOpenLink
import com.robert4lyf.hypershop.ui.common.siteName
import com.robert4lyf.hypershop.ui.common.webLink
import com.robert4lyf.hypershop.ui.freezer.portionsToOffer
import com.robert4lyf.hypershop.ui.list.show
import com.robert4lyf.hypershop.ui.meals.BatchDialog
import com.robert4lyf.hypershop.ui.meals.LogMealHost
import com.robert4lyf.hypershop.ui.meals.LogTarget
import com.robert4lyf.hypershop.ui.meals.MealLogText
import com.robert4lyf.hypershop.ui.meals.rememberLogMeal
import com.robert4lyf.hypershop.ui.review.TitleDialog
import com.robert4lyf.hypershop.ui.theme.card
import com.robert4lyf.hypershop.ui.util.collectOnMain
import com.robert4lyf.hypershop.ui.util.factoryFor
import com.robert4lyf.hypershop.ui.util.onMain
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipesRoute(
    container: AppContainer,
    snackbar: SnackbarHostState,
    onReview: (Long) -> Unit,
    onFreezer: () -> Unit = {},
    onMeals: () -> Unit = {},
) {
    val vm: RecipesViewModel = viewModel(factory = factoryFor { RecipesViewModel(container) })
    // "Log meal" on a recipe: its review opens over the recipe's page or its cooking view, and closes back to it.
    val logging = rememberLogMeal()
    val ui by vm.ui.collectOnMain()
    LaunchedEffect(vm) { onMain { vm.events.collect { show(container, snackbar, it) } } }
    LaunchedEffect(vm) { onMain { vm.openReview.collect(onReview) } }
    val chips by vm.searchChips.collectOnMain()
    val hasKey by container.apiKeyStore.hasKey.collectOnMain()
    val goesWell by vm.goesWell.collectOnMain()
    // Another tab, or a review: the cards settle and the suggestions go. A turn of the phone is not leaving.
    val activity = LocalContext.current as? Activity
    DisposableEffect(vm) { onDispose { if (activity?.isChangingConfigurations != true) vm.settle() } }
    val collections =
        CollectionActions(
            onChoose = vm::showCollection,
            onEdit = { vm.editCollection(it) },
            onNew = { vm.newCollection(it) },
            onPut = { row, g, on -> vm.putInCollection(row, g, on) },
        )
    RecipesScreen(
        ui,
        library =
            LibraryActions(
                onAdd = vm::addToList,
                onRemove = vm::removeFromLibrary,
                onOpen = vm::openDetail,
                onRename = { row, title -> vm.renameSaved(row, title) },
                onEdit = vm::editSaved,
                onSort = vm::sortBy,
                onHighlyRated = vm::showHighlyRated,
                onServings = { row, n -> vm.setServings(row, n) },
                onSetServings = { row, n -> vm.setRecipeServings(row, n) },
                onRemoveFromList = vm::removeFromList,
                onRoll = vm::rollDice,
                onFreezer = onFreezer,
                onMeals = onMeals,
                onReady = { vm.markReady(it) },
                onCooked = { vm.markCooked(it) },
            ),
        search =
            SearchBox(
                text = vm.searchText,
                chips = chips,
                onText = vm::onSearchText,
                onCommit = vm::commitSearch,
                onRemove = vm::removeChip,
                onClear = vm::clearSearch,
            ),
        add =
            AddRecipeActions(
                onLink = vm::addLink,
                onManual = { n, s, l -> vm.addManual(n, s, l) },
                onPhoto = { uri, book, page -> vm.addPhoto(uri, book, page) },
            ),
        hasKey = hasKey,
        collections = collections,
        goesWell = goesWell.added,
        onGoesWell = GoesWellActions(onAdd = { vm.addSuggested(it) }, onOpen = vm::openDetail, onClose = vm::closeGoesWell),
    )
    val detail by vm.detail.collectOnMain()
    val nutrition by vm.nutrition.collectOnMain()
    // Whose batch is open to put right, by key, so it survives a rotation.
    var batchOf by rememberSaveable { mutableStateOf<String?>(null) }
    // The photo picker: the system's, so no permission; the recipe it is for is kept across the trip there.
    var photoFor by rememberSaveable { mutableStateOf<String?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            // By its key: closed behind the picker, the app comes back before its recipes are read.
            val key = photoFor
            if (uri != null && key != null) vm.choosePhoto(key, uri)
            photoFor = null
        }
    detail?.let { snap ->
        // The sheet follows the library as it changes (stars, notes, a photo arriving), not the moment it opened.
        val d = ui.libraryRow(snap.row.key)?.let { snap.copy(row = it, servings = it.writtenFor) } ?: snap
        RecipeDetailSheet(
            d,
            onAdd = {
                vm.closeDetail()
                // As saved, straight on to the list; Edit is the way to change the recipe.
                vm.addToList(d.row)
            },
            onRemove = {
                vm.closeDetail()
                vm.removeFromLibrary(d.row)
            },
            onServings = { vm.setServings(d.row, it) },
            onSetServings = { vm.setRecipeServings(d.row, it) },
            onDismiss = vm::closeDetail,
            notes =
                RecipeNoteActions(
                    onRate = vm::rate,
                    onNotes = vm::saveNotes,
                    onChoosePhoto = { row ->
                        photoFor = row.key
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onPagePhoto = vm::pagePhoto,
                    onRemovePhoto = vm::removePhoto,
                    onFreeze = { row, n, on, from -> vm.putInFreezer(row, n, on, from) },
                    onReady = { vm.markReady(it) },
                    onCooked = { row ->
                        // As Add to list: the message with Undo is under this page.
                        vm.closeDetail()
                        vm.markCooked(row)
                    },
                    onCookedWhileCooking = { row, done -> if (done) vm.markCooked(row, say = false) else vm.undoCooked(row) },
                    onLogMeal = { row, people -> logging.open(LogTarget.Recipe(row.key, people)) },
                    onBatch = { batchOf = it.key },
                ),
            collections = ui.collections,
            onCollections = collections,
            today = container.today(),
            goesWell = goesWell.page?.takeIf { it.key == d.row.key }?.rows.orEmpty(),
            onOpenOther = vm::openDetail,
            nutrition = nutrition?.takeIf { it.first == d.row.key }?.second,
            onNutrition =
                NutritionActions(
                    onLine = { vm.correctNutrition(d.row.key, it) },
                    food = vm::food,
                    onUsualWeight = { was, grams -> vm.changeUsualWeight(was, grams) },
                    onUsualForget = { vm.forgetUsual(it) },
                    onClear = { vm.clearNutrition(d.row.key, it) },
                    onPortions = { vm.setPortionsMade(d.row.key, it) },
                    search = vm::searchFoods,
                    onOmitted = { vm.agreeOmitted(d.row.key, it) },
                ),
        )
    }
    LogMealHost(logging, vm.logging.actions)
    ui.libraryRow(batchOf)?.let { row ->
        row.batch?.let { b -> BatchDialog(row.title, b, vm.logging.actions, onDismiss = { batchOf = null }) }
    }
    val editor by vm.collectionEditor.collectOnMain()
    editor?.let {
        CollectionDialog(
            it,
            onSave = { name, ingredients, chosen -> vm.saveCollection(name, ingredients, chosen) },
            onDelete = { vm.deleteCollection() },
            onClose = vm::closeCollectionEditor,
        )
    }
    val dice by vm.dice.collectOnMain()
    dice?.let { d ->
        val row = ui.libraryRow(d.key)
        // Deleted while it was offered (a restore, an Undo elsewhere): another instead.
        if (d.key != null && row == null) LaunchedEffect(d.key) { vm.passDice() }
        // All of it at once, buttons included: half open, a two-line title put them under the screen's edge.
        ModalBottomSheet(onDismissRequest = vm::closeDice, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            DiceContent(
                row,
                passedAny = d.passed.isNotEmpty(),
                onYes = vm::acceptDice,
                onNo = vm::passDice,
                onStartAgain = vm::restartDice,
            )
        }
    }
}

/** The saved recipe a dialog is about, by its key; null for no dialog (or one whose row has gone). */
private fun RecipesUi.libraryRow(key: String?): LibraryRow? = key?.let { k -> all.firstOrNull { it.key == k } }

/** [goesWell] shows under the card of the recipe it is about, if that is one of [rows]. */
private fun LazyListScope.cards(
    rows: List<LibraryRow>,
    library: LibraryActions,
    goesWell: GoesWellWith?,
    onGoesWell: GoesWellActions,
    /** "ready" in the group at the top: a card that moves there is another, so that the list doesn't follow it. */
    prefix: String = "lib",
    onRename: (LibraryRow) -> Unit,
) {
    for (part in split(rows, goesWell)) {
        items(part, key = { "$prefix-${it.key}" }) { LibraryCard(it, library, onRename = { onRename(it) }) }
        if (goesWell != null && part.lastOrNull()?.key == goesWell.key) {
            item(key = "goes-well") { GoesWellPanel(goesWell, onGoesWell) }
        }
    }
}

/** [rows] up to the recipe [goesWell] is about, and the rest; all of them when it isn't among them. */
private fun split(
    rows: List<LibraryRow>,
    goesWell: GoesWellWith?,
): List<List<LibraryRow>> {
    val upTo = goesWell?.let { g -> rows.indexOfFirst { it.key == g.key } + 1 } ?: 0
    return listOf(rows.subList(0, upTo), rows.subList(upTo, rows.size)).filter { it.isNotEmpty() }
}

/** "Ready to cook · 3": the recipes everything is in for, which open and shut under it. */
@Composable
private fun ReadyTitle(
    count: Int,
    open: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClickLabel = if (open) "Hide" else "Show", role = Role.Button, onClick = onToggle)
            .padding(horizontal = 20.dp)
            .semantics(mergeDescendants = true) {
                heading()
                stateDescription = if (open) "Expanded" else "Collapsed"
            }.testTag("ready-title"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            Icons.Rounded.SoupKitchen,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Text("$READY_TO_COOK · $count", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Icon(
            if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

internal const val READY_TO_COOK = "Ready to cook"
internal const val MARK_COOKED = "Mark as cooked"

/** The Recipes tab, stateless. */
@Composable
fun RecipesScreen(
    ui: RecipesUi,
    add: AddRecipeActions = AddRecipeActions(),
    library: LibraryActions = LibraryActions(),
    search: SearchBox = SearchBox(),
    /** A Claude key is saved: the photo option needs one. */
    hasKey: Boolean = true,
    collections: CollectionActions = CollectionActions(),
    /** What goes well with the recipe just put on the list, under its card; null for nothing. */
    goesWell: GoesWellWith? = null,
    onGoesWell: GoesWellActions = GoesWellActions(),
) {
    val scroll = rememberLazyListState()
    // The card just tapped low on the screen: up enough that what goes well with it is seen.
    LaunchedEffect(goesWell?.key) {
        val key = goesWell?.key ?: return@LaunchedEffect
        val view = scroll.layoutInfo
        val card = view.visibleItemsInfo.firstOrNull { it.key == "lib-$key" || it.key == "ready-$key" } ?: return@LaunchedEffect
        val over = card.offset + card.size - view.viewportEndOffset * ROOM_FOR_CARD
        if (over > 0) scroll.animateScrollBy(over)
    }
    // Which saved recipe a dialog is about, by key, so it survives a rotation.
    var renamingSaved by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var readyOpen by rememberSaveable { mutableStateOf(true) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize().testTag("recipes"),
                state = scroll,
                // Room under the last card's buttons for the + button.
                contentPadding = PaddingValues(bottom = 112.dp),
                // Step AD.5: compact cards, closer together, so four recipes are in view on a small phone.
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // The recipe book (cut 1 of the review): what is in this shop is on the Shopping tab's recipe view
                // and on This week, each with the recipe's own actions.
                item(key = "top") {
                    val n = ui.library.size
                    val subtitle =
                        when {
                            !ui.loaded || n == 0 || ui.terms.isNotEmpty() || ui.highlyRated -> null
                            ui.collection != null -> "$n in ${ui.collection.name}"
                            n == 1 -> "1 saved recipe"
                            else -> "$n saved recipes"
                        }
                    // While loading, the compact row too, so a library does not jump from banner to row.
                    if (!ui.loaded || ui.hasLibrary) {
                        // Step AA: with recipes, one compact row (as the list's), so the cards start high; the mosaic
                        // banner only while there are none.
                        Row(
                            Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).testTag("recipes-title")) {
                                Text(
                                    "Recipes",
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.semantics { heading() },
                                )
                                subtitle?.let {
                                    Text(
                                        it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            ui.collection?.let { g ->
                                IconButton(onClick = { collections.onEdit(g.id) }, modifier = Modifier.testTag("collection-edit")) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit ${g.name}")
                                }
                            }
                            MealLogButton(library.onMeals)
                            FreezerButton(library.onFreezer)
                            if (ui.savedCount >= DICE_FROM) {
                                IconButton(onClick = library.onRoll, modifier = Modifier.testTag("dice")) {
                                    Icon(Icons.Rounded.Casino, contentDescription = "Pick a recipe for me")
                                }
                            }
                            com.robert4lyf.hypershop.ui.common.SettingsButton()
                        }
                    } else {
                        ScreenHeader(
                            title = "Recipes",
                            subtitle = subtitle,
                            actions = {
                                MealLogButton(library.onMeals)
                                FreezerButton(library.onFreezer)
                                com.robert4lyf.hypershop.ui.common.SettingsButton()
                            },
                        )
                    }
                }
                if (ui.loaded && !ui.hasLibrary) {
                    item(key = "empty") {
                        EmptyHero(
                            "No saved recipes yet",
                            body = "Share a recipe link to HyperShop, or tap + to paste a link, type one in or photograph a cookbook page.",
                        )
                    }
                }
                if (ui.hasLibrary) {
                    item(key = "library-search") {
                        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            RecipeSearchBox(search)
                            // Step Z: sorting and the "4★ & up" filter only once there are enough recipes to need them
                            // (or while the filter is on, so it can be turned off).
                            if (ui.collections.isNotEmpty()) CollectionChips(ui.collections, ui.collection, collections)
                            if (ui.savedCount >= SORT_FROM || ui.highlyRated) {
                                LibraryView(ui, library, onNewCollection = { collections.onNew(null) }.takeIf { ui.collections.isEmpty() })
                            }
                            if (ui.library.isEmpty() && (ui.terms.isNotEmpty() || ui.highlyRated || ui.collection != null)) {
                                Text(
                                    nothingShown(ui),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (ui.ready.isNotEmpty()) {
                        item(key = "ready") { ReadyTitle(ui.ready.size, readyOpen) { readyOpen = !readyOpen } }
                        if (readyOpen) cards(ui.ready, library, goesWell, onGoesWell, prefix = "ready") { renamingSaved = it.key }
                        if (ui.ready.size < ui.library.size) {
                            item(key = "others") {
                                Text(
                                    "Other recipes",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp).semantics { heading() },
                                )
                            }
                        }
                    }
                    cards(ui.library - ui.ready.toSet(), library, goesWell, onGoesWell) { renamingSaved = it.key }
                }
            }
            FloatingActionButton(
                onClick = { adding = true },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp).testTag("add-recipe"),
                shape = MaterialTheme.shapes.large,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Rounded.Add, contentDescription = "Add a recipe", modifier = Modifier.size(28.dp)) }
        }
    }
    if (adding) AddRecipeSheet(add, onDismiss = { adding = false }, hasKey = hasKey, lastBook = ui.lastBook)
    ui.libraryRow(renamingSaved)?.let { row ->
        TitleDialog(row.title, onDismiss = { renamingSaved = null }) { library.onRename(row, it) }
    }
}

/** The meal log: what was logged as eaten. */
@Composable
private fun MealLogButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.testTag("meals")) {
        Icon(Icons.Rounded.Restaurant, contentDescription = "Meal log")
    }
}

/** The freezer: what was cooked before and is there to eat. */
@Composable
private fun FreezerButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.testTag("freezer")) {
        Icon(Icons.Rounded.AcUnit, contentDescription = "Freezer")
    }
}

/** Why no recipe shows, when some are saved. */
private fun nothingShown(ui: RecipesUi): String =
    when {
        ui.terms.isNotEmpty() -> "No matches"
        ui.highlyRated && ui.collection != null -> "No recipes rated 4★ or 5★ in ${ui.collection.name}"
        ui.highlyRated -> "No recipes rated 4★ or 5★ yet"
        else -> "No recipes in ${ui.collection?.name} yet"
    }

private const val DAY = DateUtils.DAY_IN_MILLIS

/** "yesterday", "3 days ago", but "Nov 14, 2023": a date keeps its month's capital (UX review 21). */
internal fun addedWhen(relative: String): String =
    if (relative.any { it.isDigit() }) relative else relative.replaceFirstChar { it.lowercase() }

/** "Search your recipes": what's typed, the terms already chips, and what changes them. */
data class SearchBox(
    val text: String = "",
    val chips: List<String> = emptyList(),
    val onText: (String) -> Unit = {},
    val onCommit: () -> Unit = {},
    val onRemove: (String) -> Unit = {},
    val onClear: () -> Unit = {},
)

/**
 * One box for both uses: what you have in ("mushrooms", Enter, "spinach") or a
 * dish you fancy ("curry"). Each Enter makes a chip, so several can be combined.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipeSearchBox(s: SearchBox) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = s.text,
            onValueChange = s.onText,
            placeholder = { Text(if (s.chips.isEmpty()) "Search" else "And…") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (s.text.isNotEmpty() || s.chips.isNotEmpty()) {
                    IconButton(onClick = s.onClear) { Icon(Icons.Rounded.Close, contentDescription = "Clear search") }
                }
            },
            singleLine = true,
            shape = PillShape,
            colors = pillFieldColors(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { s.onCommit() }),
            modifier = Modifier.fillMaxWidth().fieldLift().testTag("recipe-search"),
        )
        if (s.chips.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in s.chips) {
                    InputChip(
                        selected = true,
                        onClick = { s.onRemove(c) },
                        label = { Text(c) },
                        trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = "Remove $c", modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("chip-$c"),
                    )
                }
            }
        }
    }
}

/** How "Saved" is ordered, and whether only the highly rated show: two small chips under the search, nothing more. */
@Composable
private fun LibraryView(
    ui: RecipesUi,
    library: LibraryActions,
    /** Until there is a collection, the way to the first one is here rather than on a row of its own. */
    onNewCollection: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        var open by remember { mutableStateOf(false) }
        Box {
            AssistChip(
                onClick = { open = true },
                label = { Text(if (ui.terms.isEmpty()) ui.sort.label else "Best match") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp)) },
                enabled = ui.terms.isEmpty(),
                modifier = Modifier.semantics { contentDescription = "Sort: ${ui.sort.label}" }.testTag("library-sort"),
            )
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                for (s in LibrarySort.entries) {
                    DropdownMenuItem(
                        text = { Text(s.label) },
                        leadingIcon = { if (s == ui.sort) Icon(Icons.Rounded.Check, contentDescription = null) },
                        onClick = {
                            open = false
                            library.onSort(s)
                        },
                        modifier = Modifier.testTag("sort-${s.name}"),
                    )
                }
            }
        }
        FilterChip(
            selected = ui.highlyRated,
            onClick = { library.onHighlyRated(!ui.highlyRated) },
            label = { Text("4★ & up") },
            leadingIcon = { if (ui.highlyRated) Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) },
            modifier = Modifier.testTag("filter-highly-rated"),
        )
        onNewCollection?.let { NewCollectionChip(it) }
    }
}

/** What "Your recipes" can do. */
data class LibraryActions(
    val onAdd: (LibraryRow) -> Unit = {},
    val onRemove: (LibraryRow) -> Unit = {},
    /** Tap: see its ingredients. */
    val onOpen: (LibraryRow) -> Unit = {},
    val onRename: (LibraryRow, String) -> Unit = { _, _ -> },
    /** The review screen, saving back to the library only. */
    val onEdit: (LibraryRow) -> Unit = {},
    val onSort: (LibrarySort) -> Unit = {},
    val onHighlyRated: (Boolean) -> Unit = {},
    /** Step AA: "Serves N" on a recipe that is on the list, and taking it off. */
    val onServings: (LibraryRow, Int) -> Unit = { _, _ -> },
    /** "Set servings" on one on the list that doesn't say how many it serves. */
    val onSetServings: (LibraryRow, Int) -> Unit = { _, _ -> },
    val onRemoveFromList: (LibraryRow) -> Unit = {},
    /** "Pick for me": the dice. */
    val onRoll: () -> Unit = {},
    val onFreezer: () -> Unit = {},
    /** The meal log: what was logged as eaten. */
    val onMeals: () -> Unit = {},
    /** "Mark ready to cook", and "Mark as cooked". */
    val onReady: (LibraryRow) -> Unit = {},
    val onCooked: (LibraryRow) -> Unit = {},
)

/** What the open recipe's sheet can change about it: stars, cooking notes, its photo. */
data class RecipeNoteActions(
    val onRate: (LibraryRow, Int) -> Unit = { _, _ -> },
    val onNotes: (LibraryRow, String) -> Unit = { _, _ -> },
    val onChoosePhoto: (LibraryRow) -> Unit = {},
    val onPagePhoto: (LibraryRow) -> Unit = {},
    val onRemovePhoto: (LibraryRow) -> Unit = {},
    /** "Put in the freezer": how many portions, when they were frozen, and the batch they come out of, if they do. */
    val onFreeze: (LibraryRow, Int, LocalDate, CookedBatch?) -> Unit = { _, _, _, _ -> },
    val onReady: (LibraryRow) -> Unit = {},
    val onCooked: (LibraryRow) -> Unit = {},
    /** "Mark as cooked" at the end of the cooking view (true), and its Undo there (false). */
    val onCookedWhileCooking: (LibraryRow, Boolean) -> Unit = { _, _ -> },
    /**
     * "Log meal": the review of a portion eaten, from the cooking view with how many it is being cooked for. Cooking it,
     * freezing it and marking it cooked log nothing.
     */
    val onLogMeal: (LibraryRow, Int?) -> Unit = { _, _ -> },
    /** "3 of 4 left": how many are left of the batch put right, or another begun. */
    val onBatch: (LibraryRow) -> Unit = {},
)

/**
 * One saved recipe, as one compact card (Step AD.5): a square thumbnail (its photo cropped, or its art), the title, one
 * status line that never wraps (the site, else "Serves N"; "Uses …" while searching), then "Add to list", or the
 * "On your list" tick with the servings stepper ("Set servings" when it doesn't say), or "Mark as cooked" while it is
 * ready to cook; ⋮ for the rest. "Last added" is
 * on the recipe's own page.
 */
@Composable
private fun LibraryCard(
    row: LibraryRow,
    library: LibraryActions,
    onRename: () -> Unit,
) {
    Surface(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .cardLift(MaterialTheme.shapes.large)
            .clip(MaterialTheme.shapes.large)
            .clickable(onClickLabel = "Show ingredients", onClick = { library.onOpen(row) })
            .testTag("lib-${row.key}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.card,
    ) {
        Column(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val thumb = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).testTag("lib-thumb-${row.key}")
                RecipeArt(row.title, row.photo, thumb)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        row.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("lib-title-${row.key}"),
                    )
                    Text(
                        statusLine(row),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("lib-status-${row.key}"),
                    )
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More for ${row.title}") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        val choice: @Composable (String, String, () -> Unit) -> Unit = { label, tag, act ->
                            DropdownMenuItem(text = { Text(label) }, modifier = Modifier.testTag("lib-$tag-${row.key}"), onClick = {
                                menu = false
                                act()
                            })
                        }
                        when {
                            !row.ready -> choice("Mark ready to cook", "ready") { library.onReady(row) }
                            // Its button is the other of the two.
                            row.onList -> choice(MARK_COOKED, "cooked") { library.onCooked(row) }
                            else -> choice("Add to list", "add") { library.onAdd(row) }
                        }
                        if (row.onList) choice("Remove from list", "remove-from-list") { library.onRemoveFromList(row) }
                        choice("Rename", "rename", onRename)
                        choice("Edit", "edit") { library.onEdit(row) }
                        choice("Delete recipe", "delete") { library.onRemove(row) }
                    }
                }
            }
            // Step AA/AC: on the list, the tick and how many it is for, changed in place; off it, "Add to list".
            // As tall whichever it holds, so every card is.
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                when {
                    row.onList -> {
                        OnYourList(row.listCount, Modifier.weight(1f).testTag("lib-on-list-${row.key}"))
                        ServingsOnList(
                            row,
                            onServings = { library.onServings(row, it) },
                            onSetServings = { library.onSetServings(row, it) },
                            tag = "lib-serves-${row.key}",
                        )
                    }
                    row.ready ->
                        FilledTonalButton(onClick = { library.onCooked(row) }, modifier = Modifier.testTag("lib-cooked-${row.key}")) {
                            Text(MARK_COOKED)
                        }
                    else ->
                        FilledTonalButton(onClick = { library.onAdd(row) }, modifier = Modifier.testTag("lib-add-${row.key}")) {
                            Text("Add to list")
                        }
                }
            }
        }
    }
}

/** Step AD.5: a card's one status line: what a search matched, else the site (or book), else what it serves. */
internal fun statusLine(row: LibraryRow): String =
    // Found by a search, away from the others that are.
    row.uses?.let { if (row.ready) "$READY_TO_COOK · uses $it" else "Uses $it" }
        ?: listOfNotNull(
            // First, so a long site name never hides it: there is some to eat already.
            row.frozen.takeIf { it > 0 }?.let { "$it in the freezer" },
            webLink(row.url)?.let { siteName(it) }
                ?: row.bookRef
                ?: row.writtenFor?.let { "Serves $it" }
                ?: if (row.lines == 1) "1 ingredient" else "${row.lines} ingredients",
        ).joinToString(" · ")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipeDetailSheet(
    detail: RecipeDetail,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
    notes: RecipeNoteActions,
    onServings: (Int) -> Unit = {},
    onSetServings: (Int) -> Unit = {},
    collections: List<CollectionRow> = emptyList(),
    onCollections: CollectionActions = CollectionActions(),
    today: LocalDate = LocalDate.now(),
    goesWell: List<GoesWellRow> = emptyList(),
    onOpenOther: (LibraryRow) -> Unit = {},
    nutrition: RecipeNutrition? = null,
    onNutrition: NutritionActions = NutritionActions(),
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        // Another recipe from "Goes well with" starts at its own top.
        key(detail.row.key) {
            RecipeDetailContent(
                detail,
                onAdd,
                onRemove,
                notes,
                onServings,
                onSetServings,
                collections,
                onCollections,
                today,
                goesWell,
                onOpenOther,
                nutrition,
                onNutrition,
            )
        }
    }
}

/** A saved recipe's ingredients, as written, with "Add to list", its page and "Delete recipe". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailContent(
    detail: RecipeDetail,
    onAdd: () -> Unit,
    onRemove: () -> Unit = {},
    notes: RecipeNoteActions = RecipeNoteActions(),
    /** Step AA: "Serves N" while it is on the list, in place of Add to list. */
    onServings: (Int) -> Unit = {},
    onSetServings: (Int) -> Unit = {},
    collections: List<CollectionRow> = emptyList(),
    onCollections: CollectionActions = CollectionActions(),
    today: LocalDate = LocalDate.now(),
    goesWell: List<GoesWellRow> = emptyList(),
    onOpenOther: (LibraryRow) -> Unit = {},
    /** Stage 4A: an estimate of what is in a portion, or null while it is being worked out. */
    nutrition: RecipeNutrition? = null,
    onNutrition: NutritionActions = NutritionActions(),
) {
    var cooking by rememberSaveable(detail.row.key) { mutableStateOf(false) }
    var freezing by rememberSaveable(detail.row.key) { mutableStateOf(false) }
    val freeze: (Int, LocalDate, CookedBatch?) -> Unit = { n, on, from -> notes.onFreeze(detail.row, n, on, from) }
    if (cooking) {
        CookingView(
            detail,
            today,
            onFreeze = freeze,
            onCooked = { notes.onCookedWhileCooking(detail.row, it) },
            onLog = { notes.onLogMeal(detail.row, it) },
        ) { cooking = false }
    }
    if (freezing) {
        FreezeRecipeDialog(detail.row, portionsToOffer(detail.row.cookingFor, detail.servings), today, freeze) { freezing = false }
    }
    val open = rememberOpenLink()
    val url = webLink(detail.row.url)
    val row = detail.row
    LazyColumn(
        Modifier.fillMaxWidth().testTag("recipe-detail"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Step Z: the ingredients first, then Add to list, then what you keep about it (rating, notes, photo).
        item(key = "title") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(detail.row.title, style = MaterialTheme.typography.headlineSmall)
                val bits =
                    listOfNotNull(
                        url?.let { siteName(it) } ?: detail.row.bookRef,
                        detail.servings?.let { "Serves $it" },
                        if (detail.row.lines == 1) "1 ingredient" else "${detail.row.lines} ingredients",
                        // Step AD.5: when it last went on the list, moved here from its card.
                        detail.row.lastAddedToList?.let {
                            "last added " +
                                addedWhen(DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DAY).toString())
                        },
                    )
                Text(
                    bits.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        detail.sections.forEachIndexed { i, (heading, lines) ->
            heading?.let { h ->
                item(key = "h-$i") {
                    Text(h, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                }
            }
            items(lines.size, key = { j -> "l-$i-$j" }) { j ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("•", color = MaterialTheme.colorScheme.primary)
                    Text(lines[j], style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        item(key = "buttons") {
            Column {
                DetailButtons(
                    onAdd,
                    url?.let { { open(it) } },
                    row = detail.row,
                    onServings = onServings,
                    onSetServings = onSetServings,
                    onCooked = { notes.onCooked(detail.row) },
                )
                FlowRow {
                    TextButton(onClick = { cooking = true }, modifier = Modifier.testTag("cook-recipe")) { Text("Cooking view") }
                    TextButton(onClick = { freezing = true }, modifier = Modifier.testTag("freeze-recipe")) { Text(PUT_IN_FREEZER) }
                    TextButton(onClick = { notes.onLogMeal(row, null) }, modifier = Modifier.testTag("log-meal")) {
                        Text(MealLogText.LOG_MEAL)
                    }
                    row.batch?.let { b ->
                        AssistChip(
                            onClick = { notes.onBatch(row) },
                            label = { Text(BatchPortions.label(b)) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("batch-left"),
                        )
                    }
                    if (!row.ready) {
                        TextButton(onClick = { notes.onReady(row) }, modifier = Modifier.testTag("detail-ready")) {
                            Text("Mark ready to cook")
                        }
                    }
                }
                InTheFreezer(detail.row, today)
            }
        }
        // What a portion holds, after what goes in it and what to do with it. Nothing here is on the list or the watch.
        nutrition?.let { n -> item(key = "nutrition") { NutritionCard(row.title, n, onNutrition, Modifier.padding(top = 8.dp)) } }
        if (goesWell.isNotEmpty()) item(key = "goes-well") { GoesWellSection(goesWell, onOpenOther) }
        // The method, kept from the page when it was imported: there even if the page has gone.
        methodSteps(row.method)
        item(key = "yours") {
            // What you keep about it: stars, notes for next time, its photo.
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Your rating", style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                StarRating(row.rating, onRate = { notes.onRate(row, it) })
                RecipeCollections(row, collections, onCollections)
                key(row.key) { CookingNotes(row.notes, onSave = { notes.onNotes(row, it) }, modifier = Modifier.padding(top = 4.dp)) }
                row.photo?.let { path ->
                    RecipePhoto(
                        path,
                        contentDescription = "Photo of ${row.title}",
                        modifier =
                            Modifier.padding(top = 8.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.large)
                                .testTag("recipe-photo"),
                    )
                }
                PhotoButtons(
                    hasPhoto = row.photo != null,
                    fromPage = url != null,
                    onChoose = { notes.onChoosePhoto(row) },
                    onPage = { notes.onPagePhoto(row) },
                    onRemove = { notes.onRemovePhoto(row) },
                )
            }
        }
        // Last, away from Add to list: a destructive button under the primary one invited the wrong tap (UX review 15).
        item(key = "remove") {
            TextButton(
                onClick = onRemove,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.padding(top = 16.dp).testTag("detail-remove"),
            ) { Text("Delete recipe") }
        }
    }
}

/**
 * Step AC: "✓ On your list", one TalkBack node, so a recipe on the list reads differently from one with "Add to list".
 * On it more than once (added again from a share), "On your list twice".
 */
@Composable
internal fun OnYourList(
    count: Int = 1,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    Row(
        modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Rounded.Check, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Text(
            when {
                count <= 1 -> "On your list"
                count == 2 -> "On your list twice"
                else -> "On your list $count times"
            },
            style = MaterialTheme.typography.labelLarge,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A recipe on the list: "− Serves N +", or "Set servings" when it doesn't say, since nothing can be scaled until it does. */
@Composable
private fun ServingsOnList(
    row: LibraryRow,
    onServings: (Int) -> Unit,
    onSetServings: (Int) -> Unit,
    tag: String,
) {
    var asking by rememberSaveable(row.key) { mutableStateOf(false) }
    if (asking) ServingsDialog(row.writtenFor, asWritten = true, onDismiss = { asking = false }, onSet = onSetServings)
    if (row.servings != null) {
        ServingsStepper(row.servings, onServings, tag = tag)
    } else {
        TextButton(onClick = { asking = true }, modifier = Modifier.testTag("$tag-set")) { Text(SET_SERVINGS) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailButtons(
    onAdd: () -> Unit,
    onOpen: (() -> Unit)?,
    row: LibraryRow,
    onServings: (Int) -> Unit,
    onSetServings: (Int) -> Unit,
    onCooked: () -> Unit,
) {
    if (row.ready) {
        FlowRow(
            Modifier.padding(top = 8.dp).testTag("detail-is-ready"),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                READY_TO_COOK,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            Button(onClick = onCooked, modifier = Modifier.testTag("detail-cooked")) { Text(MARK_COOKED) }
        }
    }
    FlowRow(
        Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when {
            !row.onList -> {
                val add: @Composable RowScope.() -> Unit = {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Add to list")
                }
                // Bought for already, it is "Mark as cooked" that is wanted next.
                if (row.ready) {
                    OutlinedButton(onClick = onAdd, modifier = Modifier.testTag("detail-add"), content = add)
                } else {
                    Button(onClick = onAdd, modifier = Modifier.testTag("detail-add"), content = add)
                }
            }
            else ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OnYourList(modifier = Modifier.testTag("detail-on-list"))
                    ServingsOnList(row, onServings, onSetServings, tag = "detail-serves")
                }
        }
        onOpen?.let {
            OutlinedButton(onClick = it) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Open recipe")
            }
        }
    }
}

/**
 * A recipe on the list: its ingredients as written, the ones left out as in
 * stock marked so, with Edit (the review screen, where it changes), "Open
 * recipe" and "Remove from list". Hand-added items are listed as they are.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UseDetailContent(
    detail: UseDetail,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    photo: String? = null,
    /** Your cooking notes for it: read here, written on the saved recipe's sheet. */
    notes: String? = null,
) {
    val open = rememberOpenLink()
    val use = detail.use
    val url = webLink(use.url)
    LazyColumn(
        Modifier.fillMaxWidth().testTag("use-detail"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Its photo heads it, as it heads the saved recipe's sheet.
        photo?.let { path ->
            item(key = "photo") {
                RecipePhoto(
                    path,
                    contentDescription = "Photo of ${use.title}",
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.large).testTag("use-photo"),
                )
            }
        }
        item(key = "title") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(use.title, style = MaterialTheme.typography.headlineSmall)
                val bits =
                    listOfNotNull(
                        url?.let { siteName(it) } ?: use.bookRef,
                        use.servings?.let { s -> "Serves $s" + (detail.writtenFor?.let { " (written for $it)" } ?: "") },
                        use.progress.label(),
                    )
                Text(
                    bits.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = onEdit, modifier = Modifier.testTag("use-detail-edit")) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Edit")
                    }
                    url?.let { u ->
                        OutlinedButton(onClick = { open(u) }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("Open recipe")
                        }
                    }
                    OutlinedButton(onClick = onRemove, modifier = Modifier.testTag("use-detail-remove")) { Text("Remove from list") }
                }
            }
        }
        notes?.let { n ->
            item(key = "notes") {
                Column(Modifier.padding(top = 8.dp).testTag("use-notes"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Your notes", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(n, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        detail.sections.forEachIndexed { i, (heading, lines) ->
            heading?.let { h ->
                item(key = "h-$i") {
                    Text(h, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                }
            }
            items(lines.size, key = { j -> "l-$i-$j" }) { j ->
                val (text, inStock, partInStock) = lines[j]
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("•", color = if (inStock) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f, fill = false)) {
                        Text(
                            text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (inStock) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                        if (partInStock.isNotEmpty()) {
                            Text(
                                "At home: ${partInStock.joinToString(", ")}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                    if (inStock) {
                        Text("At home", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
        }
    }
}

/** How far down the screen the card just added may end, for what goes well with it to be in view under it. */
private const val ROOM_FOR_CARD = 0.55f

/** Saved recipes from which "Pick for me" shows: with one, there is nothing to pick between. */
internal const val DICE_FROM = 2

/** Saved recipes from which the sort control and the "4★ & up" filter show. */
internal const val SORT_FROM = 10
