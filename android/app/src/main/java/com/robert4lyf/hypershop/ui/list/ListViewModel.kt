package com.robert4lyf.hypershop.ui.list

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.robert4lyf.hypershop.catalog.EntryEdit
import com.robert4lyf.hypershop.catalog.SaveResult
import com.robert4lyf.hypershop.core.catalog.CatalogEntry
import com.robert4lyf.hypershop.core.catalog.DisplayPolicy
import com.robert4lyf.hypershop.core.merge.Display
import com.robert4lyf.hypershop.core.merge.ShelfOrder
import com.robert4lyf.hypershop.core.merge.ShoppingList
import com.robert4lyf.hypershop.core.merge.UnitsSetting
import com.robert4lyf.hypershop.core.merge.UseKind
import com.robert4lyf.hypershop.core.merge.addEach
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.report.WrongReport
import com.robert4lyf.hypershop.data.Finished
import com.robert4lyf.hypershop.data.HandAdded
import com.robert4lyf.hypershop.data.MANUAL_TITLE
import com.robert4lyf.hypershop.data.Regular
import com.robert4lyf.hypershop.data.UseSummary
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.importing.SharedText
import com.robert4lyf.hypershop.settings.ListView
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.common.webLink
import com.robert4lyf.hypershop.ui.recipes.UseActions
import com.robert4lyf.hypershop.ui.recipes.UseDetail
import com.robert4lyf.hypershop.watch.WatchLinkState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield
import timber.log.Timber

enum class TickState { OPEN, PARTIAL, DONE }

data class ListRow(
    val id: Long,
    val name: String,
    /** What to put in the basket. */
    val main: String,
    /** Context or the pack note. */
    val sub: String?,
    val state: TickState,
    val aisle: AisleCode,
    /** Its group within the aisle ("Herbs"), shown in the categorised view. */
    val group: String? = null,
    /** The recipe it came from, when exactly one recipe put it on the list. */
    val from: String? = null,
    /** X.8: set aside as not available on this trip; still needed, back on the next one. */
    val unavailable: Boolean = false,
    /** Its merge key: what an arranged place ([ShelfOrder]) is kept under. */
    val key: String = "",
) {
    internal fun slot() = ShelfOrder.Slot(aisle, group, key, 0)
}

/** The item sheet (PLAN §3.5). */
data class ItemSheet(
    val id: Long,
    val name: String,
    /** One line per dimension: "2", "300 g". */
    val totals: List<String>,
    /** The recipes (or "Added by hand") that contributed, with how much each. */
    val sources: List<ItemSource>,
    val packNote: String?,
    val aisle: AisleCode,
    /** Names it can be swapped for (from the ingredient library). */
    val swaps: List<String> = emptyList(),
    /** It is a catalogue ingredient, so "Always use instead" can be set on it. */
    val canAlways: Boolean = false,
    /** Ticked when the sheet opened: the sheet's main button is "Untick" then. */
    val done: Boolean = false,
    /** The row as the list shows it ("1 bulb garlic · 3 cloves"), for "This is wrong". */
    val shown: String = "",
    /** The total as text to edit ("400 g"); blank when it is not one amount. */
    val amount: String = "",
    /** Its category within the aisle ("Herbs"), if it has one. */
    val group: String? = null,
    /** The categories each aisle has, to pick from. */
    val groups: Map<AisleCode, List<String>> = emptyMap(),
    val revision: Long = 0,
    val storeId: Long = 1,
    val storeName: String = "My store",
    val preferredPack: String = "",
    val purchaseSuggestion: String? = null,
    val explanation: String = "",
    val saving: Boolean = false,
    val saveError: String? = null,
    /** Step Q: what is still to buy (requirement less what is bought and at home), shown first on the sheet. */
    val toBuy: List<String> = emptyList(),
    /** Set aside with "Can't find it" on this trip: the sheet offers "Found it" instead. */
    val unavailable: Boolean = false,
    /** Step AB: only added by hand (no recipe): a move to another aisle is remembered without asking. */
    val byHand: Boolean = false,
    /** Step AC: the item's other kind of amount in words ("200 g" beside "2"), which the form keeps; null when none. */
    val amountRest: String? = null,
    /** What the row says it comes in ("tin"), when that is the catalogue's word and so can be put right; else null. */
    val soldIn: String? = null,
    /** The catalogue's own name for it, when the row has another: what is kept about it is kept for that too. */
    val filedAs: String? = null,
)

/** One "From" row: "Weeknight chilli · 400 g", linked to the recipe's page when it has one. */
data class ItemSource(
    val title: String,
    val amount: String? = null,
    val url: String? = null,
    /** The recipe's own lines for it, as written ("300g mushrooms, sliced"); none for one added by hand. */
    val lines: List<String> = emptyList(),
)

data class ListUi(
    val aisles: List<Pair<AisleCode, List<ListRow>>> = emptyList(),
    val loaded: Boolean = false,
    /** Imports waiting for review: the "1 recipe ready to review" card. */
    val readyJobs: List<Long> = emptyList(),
    val view: ListView = ListView.STORE,
    /** The recipe view's cards, in the order the recipes were added; empty in the other views. */
    val recipes: List<RecipeSection> = emptyList(),
    /** X.9: putting things in the order they are found, with arrows on every row and group. */
    val arranging: Boolean = false,
    /** "Watch synced" / "Watch updating…" / "Watch not connected", or null with no watch to speak of (UX review 23). */
    val watch: String? = null,
    /** The store whose walking order the list follows, and whether a second store has one (missing 4 of the review). */
    val activeStore: Long = 1,
    val storeName: String = "My store",
    val secondStore: Boolean = false,
) {
    val isEmpty: Boolean get() = loaded && aisles.isEmpty()

    /** Still to find on this trip: what is set aside as not available is not "left". */
    val left: Int get() = aisles.sumOf { (_, r) -> r.count { it.state != TickState.DONE && !it.unavailable } }

    /** X.8: set aside as not available on this trip. */
    val unavailable: Int get() = aisles.sumOf { (_, r) -> r.count { it.unavailable } }
    val doneCount: Int get() = aisles.sumOf { (_, r) -> r.count { it.state == TickState.DONE } }
}

/** What the list offers around its items: the Add field's usual items. */
data class PlanPrep(
    val loaded: Boolean = false,
    /** Has saved recipes or a finished trip: someone who has shopped here before. */
    val returning: Boolean = false,
    /** Step AB: the Add field's chips: regulars not on the list. */
    val usual: UsualItems = UsualItems(),
)

/** One card of the recipe view: a recipe's items, or those several recipes share, or those added by hand. */
data class RecipeSection(
    val key: String,
    val title: String,
    val kind: Kind,
    val rows: List<ListRow>,
    /** A recipe's library entry ([com.robert4lyf.hypershop.data.LibraryRecipe.key]), for its photo. */
    val libraryKey: String? = null,
    /** The recipe's photo on this phone, or null (its mosaic is drawn). */
    val photo: String? = null,
    /** How many the recipe is on the list for (a recipe's card only). */
    val servings: Int? = null,
    /** Taken off the list with some of it bought: only what was bought is still here, so there is nothing to edit or remove. */
    val removed: Boolean = false,
) {
    enum class Kind { RECIPE, SHARED, BY_HAND }
}

/** The shopping list (PLAN §3.5): grouped by aisle in store order. What is bought is under one "Bought" at the end. */
@OptIn(ExperimentalCoroutinesApi::class)
class ListViewModel(
    private val c: AppContainer,
    private val savedState: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    /** Re-read on every list change, so a new walking order from Settings (or an arrangement) shows straight away. */
    private val order = c.settings.activeStore.flatMapLatest { c.repository.observeWalkingOrder(it) }

    /** Which store is walked, and whether a second one has an order to choose (missing 4 of the review). */
    private val stores =
        combine(c.settings.activeStore, c.repository.observeStores()) { s, profiles -> s to profiles }
            .distinctUntilChanged()

    /** Step Z: "Change store" in the list's menu, with two or more stores. */
    fun changeStore() = viewModelScope.launch { c.shopStart.change() }

    private val arranging = MutableStateFlow(false)
    private val messages = Channel<UiMessage>(Channel.BUFFERED)
    val events: Flow<UiMessage> = messages.receiveAsFlow()

    /** Job ids to open on the review screen: "Edit" on a recipe's card (cut 1 of the review). */
    private val reviewsOut = Channel<Long>(Channel.BUFFERED)
    val reviews: Flow<Long> = reviewsOut.receiveAsFlow()

    /** The recipe's own actions on its card in the recipe view, shared with the Recipes tab's model. */
    private val useActions by lazy { UseActions(c, viewModelScope, messages, reviewsOut) }

    /** The recipe whose ingredients are open in a sheet, or null. */
    val useDetail: StateFlow<UseDetail?> get() = useActions.detail

    fun closeUse() = useActions.closeDetail()

    /** The use a card of the recipe view stands for: the recipe's, or the hand-added one. */
    private suspend fun useOf(section: RecipeSection): UseSummary? {
        val uses = c.repository.usesOnList(c.repository.snapshot())
        return if (section.kind == RecipeSection.Kind.BY_HAND) {
            uses.firstOrNull { it.recipeId == null }
        } else {
            val id = section.key.removePrefix("use-").toLongOrNull()
            uses.firstOrNull { it.useId == id }
        }
    }

    fun openUse(section: RecipeSection) = viewModelScope.launch { useOf(section)?.let { useActions.open(it) } }

    fun editUse(section: RecipeSection) = viewModelScope.launch { useOf(section)?.let { useActions.edit(it) } }

    fun editUse(use: UseSummary) = useActions.edit(use)

    fun renameUse(
        section: RecipeSection,
        title: String,
    ) = viewModelScope.launch { useOf(section)?.let { useActions.rename(it, title) } }

    fun removeUse(section: RecipeSection) = viewModelScope.launch { useOf(section)?.let { useActions.remove(it) } }

    /**
     * Step AA "− Serves N +" on a recipe's card: the meal and its items on the list follow at once, what was bought
     * stays bought. The number is on screen, so a press says nothing unless it could not be done.
     */
    fun setServings(
        section: RecipeSection,
        servings: Int,
    ) = viewModelScope.launch {
        val use = useOf(section) ?: return@launch
        if (!c.planner.setUseServings(use.useId, servings)) messages.send(UiMessage("${section.title} doesn't say how many it serves"))
    }

    fun removeUse(use: UseSummary) = useActions.remove(use)

    private val committedSaves = mutableSetOf<Long>().apply { savedState.get<Long>("committedSave")?.let(::add) }
    private val _sheet = MutableStateFlow<ItemSheet?>(null)
    val sheet: StateFlow<ItemSheet?> = _sheet

    // The list and units behind the latest [ui], written off the main thread.
    @Volatile private var lastList: ShoppingList = ShoppingList()

    @Volatile private var lastUnits: UnitsSetting? = null

    /** The item sheet being loaded: a newer open, or a close, cancels it. */
    private var openJob: Job? = null

    /** The walking order and the layout, and whether the list is being arranged. */
    private val view =
        combine(order, c.settings.listView, arranging) { o, v, a -> View(o.first, o.second, v, a) }

    private data class View(
        val aisles: List<AisleCode>,
        val shelf: ShelfOrder,
        val layout: ListView,
        val arranging: Boolean,
    )

    /** The list with the recipe titles behind its rows, read together on every list change: one emission per change. */
    private val listWithSources = c.repository.list.map { it to sources(it) }

    /** The watch link's state and the listRev it last got, for the shop header's word. */
    private val watchSent = combine(c.watchLink.state, c.watchSync.sent) { st, rev -> st to rev }

    val ui: StateFlow<ListUi> =
        combine(
            listWithSources,
            c.settings.units,
            view,
            combine(c.importJobs.ready, watchSent, stores) { r, w, s -> Triple(r, w, s) },
            c.recipePhotos.paths(),
        ) { (list, src), units, v, (ready, watch, store), photos ->
            lastList = list
            lastUnits = units
            build(
                list,
                units,
                v.aisles,
                v.layout,
                src,
                v.shelf,
            ).let { ui ->
                ui.copy(
                    readyJobs = ready.map { it.id },
                    arranging = v.arranging && v.layout != ListView.RECIPE,
                    recipes = ui.recipes.map { r -> r.libraryKey?.let { r.copy(photo = photos[it]) } ?: r },
                    watch = watchWord(watch.first),
                    activeStore = store.first,
                    secondStore = store.second.size > 1,
                    storeName = store.second.firstOrNull { it.id == store.first }?.name ?: "My store",
                )
            }
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, ListUi())

    /**
     * The "This week" card above the list: how far this week's shop is prepared.
     * Its own flow, so the list's main one (the one a tick waits on) carries none of it.
     */
    val prep: StateFlow<PlanPrep> =
        prepFlow()
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanPrep())

    private fun prepFlow(): Flow<PlanPrep> =
        combine(
            c.buyAgain.observe(),
            c.repository.observeLibrary().map { it.isNotEmpty() },
        ) { buy, saved ->
            PlanPrep(
                loaded = true,
                returning = saved || buy.hasHistory,
                usual = UsualItems(buy.regulars.filter { !it.onList }),
            )
        }

    /** Step AB: a usual item's chip: on the list by hand at its usual amount (never doubled), with Undo. */
    fun addUsual(r: Regular) =
        viewModelScope.launch {
            val added = adding.withLock { c.buyAgain.add(listOf(r)) }
            if (added.isEmpty()) {
                messages.send(UiMessage("${r.name.replaceFirstChar { it.uppercase() }} is already on your list"))
                return@launch
            }
            val item = c.repository.snapshot().itemByKey(c.repository.target(r.name).mergeKey)
            item?.let { flash(setOf(it.id)) }
            messages.send(UiMessage(addedTo(item?.aisle), undo = { c.buyAgain.undo(added) }))
        }

    /**
     * Step AB: the rows a hand add just put on or changed, lit for a moment where they are (the list is not scrolled
     * to them, so the Add field stays in view).
     */
    private val _flash = MutableStateFlow<Set<Long>>(emptySet())
    val flash: StateFlow<Set<Long>> = _flash

    private fun flash(ids: Set<Long>) {
        _flash.value = ids
        viewModelScope.launch {
            delay(FLASH_MS)
            if (_flash.value == ids) _flash.value = emptySet()
        }
    }

    /** "Added to Dairy & Eggs": where a hand add went. */
    private fun addedTo(aisle: AisleCode?) = aisle?.let { "Added to ${it.displayName}" } ?: "Added"

    private fun addedItems(n: Int) = if (n == 1) "Added 1 item" else "Added $n items"

    /** Step AB: "Don't suggest" on a chip: Buy again's hide; Undo gives back what there was (a pin, or the rules). */
    fun dontSuggest(r: Regular) =
        viewModelScope.launch {
            c.buyAgain.hide(r)
            messages.send(UiMessage("Won't suggest ${r.name}", undo = { if (r.pinned) c.buyAgain.pin(r) else c.buyAgain.reset(r) }))
        }

    /** Which uses put each live item on the list, and every use's title: one query. */
    private suspend fun sources(list: ShoppingList): Sources {
        val byItem = list.liveItems.associate { item -> item.id to list.contributionsOf(item.id).map { it.useId }.distinct().sorted() }
        val ids = byItem.values.flatten().toSet()
        if (ids.isEmpty()) return Sources(byItem, emptyMap(), emptyMap())
        val links = c.repository.useLinks(list, ids)
        return Sources(
            byItem,
            links.mapValues { it.value.title },
            links.mapNotNull { (id, l) -> l.libraryKey?.let { id to it } }.toMap(),
            links.filterValues { it.serves }.keys,
        )
    }

    /** The recipe title for each live item that exactly one use put on the list, when that use is a recipe. */
    private fun fromTitles(
        list: ShoppingList,
        src: Sources,
    ): Map<Long, String> =
        src.uses.mapNotNull { (item, uses) ->
            val use = uses.singleOrNull() ?: return@mapNotNull null
            if (list.uses[use]?.kind != UseKind.RECIPE) return@mapNotNull null
            src.titles[use]?.let { item to it }
        }.toMap()

    /**
     * The recipe view: a card per recipe in the order they were added, then the
     * items more than one recipe needs (each naming them), then those added by
     * hand. Within a card, aisles in walking order.
     */
    private fun recipeSections(
        list: ShoppingList,
        rows: List<Pair<ListRow, Int>>,
        ord: List<AisleCode>,
        src: Sources,
    ): List<RecipeSection> {
        fun aisleRank(a: AisleCode) = ord.indexOf(a).let { if (it < 0) Int.MAX_VALUE else it }
        val order = compareBy<Pair<ListRow, Int>>({ aisleRank(it.first.aisle) }, { it.second })
        val recipe = { use: Long -> list.uses[use]?.kind == UseKind.RECIPE }
        val byKey =
            rows.groupBy { (row, _) ->
                val uses = src.uses[row.id].orEmpty()
                when {
                    uses.size > 1 -> SHARED
                    uses.size == 1 && recipe(uses.single()) -> "use-${uses.single()}"
                    else -> BY_HAND
                }
            }
        val recipeKeys = list.uses.keys.filter(recipe).sorted().map { "use-$it" }.filter { it in byKey }
        return (recipeKeys + listOf(SHARED, BY_HAND).filter { it in byKey }).map { key ->
            val sorted = byKey.getValue(key).sortedWith(order).map { it.first }
            when (key) {
                SHARED ->
                    RecipeSection(
                        key,
                        "In more than one recipe",
                        RecipeSection.Kind.SHARED,
                        sorted.map { r -> r.copy(from = src.uses[r.id].orEmpty().mapNotNull { src.titles[it] }.joinToString(", ")) },
                    )
                BY_HAND -> {
                    // Named as the Recipes tab names it ("Household" once renamed).
                    val manual = list.uses.values.firstOrNull { it.kind == UseKind.MANUAL && it.archivedAt == null }
                    RecipeSection(key, manual?.let { src.titles[it.id] } ?: MANUAL_TITLE, RecipeSection.Kind.BY_HAND, sorted)
                }
                // The card already names the recipe.
                else -> {
                    val id = key.removePrefix("use-").toLong()
                    RecipeSection(
                        key,
                        src.titles[id] ?: "Recipe",
                        RecipeSection.Kind.RECIPE,
                        sorted.map {
                            it.copy(from = null)
                        },
                        libraryKey = src.keys[id],
                        servings = list.uses[id]?.servings?.takeIf { id in src.serves },
                        removed = list.uses[id]?.archivedAt != null,
                    )
                }
            }
        }
    }

    private fun build(
        list: ShoppingList,
        units: UnitsSetting,
        ord: List<AisleCode>,
        view: ListView = ListView.STORE,
        src: Sources = Sources(emptyMap(), emptyMap(), emptyMap()),
        shelf: ShelfOrder = ShelfOrder(),
    ): ListUi {
        val from = fromTitles(list, src)
        val rows =
            list.liveItems.map { item ->
                val entry = item.catalogId?.let { c.catalog.byId[it] }
                val text = Display.row(list, item, entry, units)
                val state =
                    when {
                        list.isDone(item.id) -> TickState.DONE
                        list.isPartial(item.id) -> TickState.PARTIAL
                        else -> TickState.OPEN
                    }
                ListRow(
                    item.id,
                    item.displayName,
                    text.main,
                    leanSub(text.main, text.sub, entry?.packNote, state),
                    state,
                    item.aisle,
                    entry?.group,
                    from[item.id],
                    unavailable = list.isUnavailable(item.id),
                    key = item.mergeKey,
                ) to item.position
            }
        // X.9: groups keep together in every view (the herbs, the salad), as arranged or in the catalogue's
        // order; within a group what was arranged first, then the rest as added. A bought row keeps its place: the
        // screen shows it under "Bought", and one just ticked must not move from under the finger that may untick it.
        val order =
            compareBy<Pair<ListRow, Int>>(
                { shelf.groupSort(it.first.aisle, it.first.group, c.catalog.groupRank(it.first.aisle, it.first.group)) },
                { shelf.itemSort(it.first.slot()) },
                { it.second },
            )
        val grouped =
            rows.groupBy { it.first.aisle }
                .toList()
                .sortedBy { (a, _) -> ord.indexOf(a).let { if (it < 0) Int.MAX_VALUE else it } }
                .map { (a, rs) -> a to rs.sortedWith(order).map { it.first } }
        val recipes = if (view == ListView.RECIPE) recipeSections(list, rows, ord, src) else emptyList()
        return ListUi(grouped, loaded = true, view = view, recipes = recipes)
    }

    /** The menu's choice of layout. */
    fun setView(v: ListView) =
        viewModelScope.launch {
            // Group by recipe has no arranging: left on, it came back by itself with the next change of view.
            if (v == ListView.RECIPE) arranging.value = false
            c.settings.setListView(v)
        }

    /** After Finish with rows unbought: how many, while the "keep or drop?" prompt is up; null otherwise. */
    val carryOver = MutableStateFlow<Int?>(null)

    /** The finish the prompt is about: its message's few seconds run out behind the question. */
    private var asked: Pair<Finished, UiMessage>? = null

    /** "Keep them": the prompt goes, the rows stay for the next trip. Finish can be undone from here, however long it took. */
    fun keepLeftovers() {
        carryOver.value = null
        asked?.let { (_, said) -> messages.trySend(said) }
        asked = null
    }

    /**
     * "Remove them": what the finish left goes, and nothing put on the list since (the question waits, however long).
     * One message, one Undo, for that and the finish.
     */
    fun dropLeftovers() {
        carryOver.value = null
        val finished = asked?.first ?: return
        asked = null
        viewModelScope.launch {
            val (gone, ready) = c.repository.takeOffLeft(finished)
            val rows = gone?.contributions.orEmpty().distinctBy { it.itemId }.size
            messages.send(
                UiMessage(finishedText(finished.removed, "$rows taken off", ready), undo = {
                    gone?.let { c.repository.undoRemoveUnbought(it) }
                    c.repository.undoFinish(finished)
                }),
            )
        }
    }

    init {
        savedState.get<Long>("openItem")?.let { id ->
            viewModelScope.launch {
                c.awaitReady()
                openItem(id)
            }
        }
    }

    /** The round tick: tick, or untick a DONE row. */
    fun toggle(row: ListRow) = toggle(row.id)

    /** Tick, or untick a DONE item. No snackbar: tapping again is the undo. */
    fun toggle(id: Long) = viewModelScope.launch { c.repository.toggle(id) }

    /** The sheet's button: what it said when it was tapped, not the other way about because the watch ticked it meanwhile. */
    fun setBought(
        id: Long,
        bought: Boolean,
    ) = viewModelScope.launch { c.repository.setBought(id, bought) }

    /** "Can't find it" on the item's sheet: set aside for this trip, back on the next, with Undo. The sheet closes. */
    fun cantFind(
        id: Long,
        name: String,
    ) = viewModelScope.launch {
        closeSheetOf(id)
        if (!c.repository.markUnavailable(id)) return@launch
        messages.send(
            UiMessage("${name.replaceFirstChar { it.uppercase() }} set aside for next time", undo = {
                c.repository.markAvailable(id)
            }),
        )
    }

    /** X.9: "Arrange items" from the menu, and "Done". */
    fun arrange(on: Boolean) {
        arranging.value = on
    }

    /** Moves [row] one place up ([by] -1) or down (+1) among its group's rows, for this trip and the next. */
    fun moveItem(
        row: ListRow,
        by: Int,
    ) = viewModelScope.launch {
        val rows = ui.value.aisles.firstOrNull { it.first == row.aisle }?.second.orEmpty().filter { it.group == row.group }
        c.repository.arrangeWith(c.settings.activeStore.first()) { it.movedItem(rows.map { r -> r.slot() }, row.slot(), by) }
    }

    /** UX review 17: a row to the top or bottom of its group, as shown. */
    fun moveItemToEnd(
        row: ListRow,
        top: Boolean,
    ) = viewModelScope.launch {
        val rows = ui.value.aisles.firstOrNull { it.first == row.aisle }?.second.orEmpty().filter { it.group == row.group }
        c.repository.arrangeWith(c.settings.activeStore.first()) { it.movedItemToEnd(rows.map { r -> r.slot() }, row.slot(), top) }
    }

    /** Moves the group [group] one place up or down within [aisle], past the group shown next to it. */
    fun moveGroup(
        aisle: AisleCode,
        group: String?,
        by: Int,
    ) = viewModelScope.launch {
        val present = ui.value.aisles.firstOrNull { it.first == aisle }?.second.orEmpty().map { it.group }.distinct()
        val known: List<String?> = c.catalog.groupsIn(aisle) + null
        c.repository.arrangeWith(c.settings.activeStore.first()) {
            it.movedGroup(aisle, present, known, group, by) { g -> c.catalog.groupRank(aisle, g) }
        }
    }

    /** "Found it" on the sheet of an item set aside: back among what is left. */
    fun found(id: Long) =
        viewModelScope.launch {
            closeSheetOf(id)
            c.repository.markAvailable(id)
        }

    /**
     * Step AD.10: a row swiped away (or TalkBack's "Remove"): what is still to buy comes off, with Undo; what was
     * bought stays bought.
     */
    fun removeRow(
        id: Long,
        name: String,
    ) = viewModelScope.launch {
        val w = c.repository.removeUnbought(id) ?: return@launch
        val stays = w.items.none { it.id == id }
        val label = name.replaceFirstChar { it.uppercase() }
        messages.send(
            UiMessage(
                if (stays) "$label: the rest taken off, what's bought stays" else "Removed $label",
                undo = { c.repository.undoRemoveUnbought(w) },
            ),
        )
    }

    /** "Delete" on the item card: closes it, with Undo on the list. */
    fun delete(
        id: Long,
        name: String,
    ) = viewModelScope.launch {
        closeItem()
        val stamp = c.repository.softDelete(id)
        messages.send(UiMessage("Deleted $name", undo = { c.repository.undoDelete(stamp) }))
    }

    /** A Finish under way (main thread): a second tap before the button has gone does nothing. */
    private var finishing = false

    fun finishShopping() =
        viewModelScope.launch {
            // Review 2026-11-23, G: a double tap finished twice; the second found nothing ticked and its message
            // took the place of the first, whose Undo was the one that could bring the trip back.
            if (finishing) return@launch
            finishing = true
            try {
                finishOnce()
            } finally {
                finishing = false
            }
        }

    /** "Shopping finished: 43 bought · 1 to buy · 3 recipes ready to cook". */
    private fun finishedText(
        bought: Int,
        rest: String?,
        ready: Int,
    ): String {
        val recipes = (if (ready == 1) "1 recipe ready to cook" else "$ready recipes ready to cook").takeIf { ready > 0 }
        return "Shopping finished: " + listOfNotNull("$bought bought", rest, recipes).joinToString(" · ")
    }

    private suspend fun finishOnce() {
        // Counted inside the write: a tick still on its way to the screen is included.
        val finished = c.repository.finish()
        val n = finished.removed
        // Nothing was ticked: nothing finished, and no message to take the place of one that can still be undone.
        if (n == 0) return
        val left = finished.left
        // Step Q: what Finish did, in plain words: the bought things recorded, the rest still on the list.
        val text = finishedText(n, "$left to buy".takeIf { left > 0 }, finished.ready)
        val said = UiMessage(text, undo = { c.repository.undoFinish(finished) })
        messages.send(said)
        // Missing 3: what was not bought is asked about once, rather than carried over unnoticed.
        if (left > 0) {
            asked = finished to said
            carryOver.value = left
        }
    }

    /** Plain text contains only outstanding shopping, grouped in the selected store's aisle order. */
    suspend fun shoppingText(): String {
        val list = c.repository.snapshot()
        val store = c.settings.activeStore.first()
        val order = c.repository.aisleOrder(store)
        val units = c.settings.units.first()
        val rows = list.liveItems.filter { !list.isDone(it.id) }
        if (rows.isEmpty()) return "HyperShop — nothing to buy"
        // Step AC: within an aisle, its groups as arranged and then the arranged items, as on the list.
        val walking = c.repository.inWalkingOrder(rows, store)
        return order.mapNotNull { aisle ->
            val items = walking.filter { it.aisle == aisle }
            if (items.isEmpty()) {
                null
            } else {
                aisle.displayName + "\n" +
                    items.joinToString("\n") { item ->
                        "• " + Display.row(list, item, item.catalogId?.let { c.catalog.byId[it] }, units).main +
                            if (item.unavailableAt != null) " (not available this trip)" else ""
                    }
            }
        }.joinToString("\n\n")
    }

    // ---- the item sheet (5.7) ---------------------------------------------------------------

    /** Opens the sheet for [id]. Opening another, or closing, before it loads wins. */
    fun openItem(id: Long): Job {
        savedState["openItem"] = id
        openJob?.cancel()
        return viewModelScope.launch {
            // Let a tap that lands with this one (or a close) come first: started inline on the main thread, a load
            // whose reads return at once would otherwise show this row before the one tapped after it.
            yield()
            // Read, not the list on screen: a tap right after a tick would otherwise show the sheet as still open.
            val list = c.repository.snapshot()
            val item = list.items[id]?.takeIf { it.deletedAt == null }
            if (item == null) {
                // Deleted or finished since (a sheet asked for again after a restart): there is nothing to show.
                if (savedState.get<Long>("openItem") == id) savedState["openItem"] = null
                return@launch
            }
            val entry = item.catalogId?.let { c.catalog.byId[it] }
            val units = lastUnits ?: c.settings.units.first()
            val produce = item.aisle == AisleCode.PRODUCE
            val hint = Display.hintOf(list.contributionsOf(id).map { it.unitHint })
            val totals =
                Display.shown(list.total(id)).parts.filterValues { it > Rational.ZERO }.mapNotNull { (k, v) ->
                    Display.amount(QtyBase(mapOf(k to v)), units, produce, hint, entry?.gramsPerCup, entry?.displayPolicy)
                }
            val byUse = list.contributionsOf(id).groupBy { it.useId }
            val links = c.repository.useLinks(list, byUse.keys)
            val raws = c.repository.rawLines(list.contributionsOf(id).mapNotNull { it.recipeLineId })
            val sources =
                byUse.mapNotNull { (u, cs) ->
                    val link = links[u] ?: return@mapNotNull null
                    val useHint = Display.hintOf(cs.map { it.unitHint })
                    val qty = cs.fold(QtyBase.PRESENCE) { acc, x -> acc + x.qty }
                    val amount = Display.amount(qty, units, produce, useHint, entry?.gramsPerCup, entry?.displayPolicy)
                    ItemSource(link.title, amount, webLink(link.url), cs.mapNotNull { x -> x.recipeLineId?.let(raws::get) }.distinct())
                }
            // Main thread from here on: a cancel (newer open, close) can't slip in after this check.
            ensureActive()
            val swaps = entry?.swaps.orEmpty().mapNotNull { c.catalog.byId[it]?.name }
            val pack = entry?.packNote?.let(Display::compactUnits)
            val row = Display.row(list, item, entry, units)
            val storeId = c.settings.activeStore.first()
            val packSize = c.repository.packPreference(storeId, item.mergeKey)
            val suggestion = packSize?.let { com.robert4lyf.hypershop.core.merge.PackSuggestion.forNeed(list.toBuy(id), it) }
            val toBuy =
                Display.shown(list.toBuy(id)).parts.filterValues { it > Rational.ZERO }.mapNotNull { (k, v) ->
                    Display.amount(QtyBase(mapOf(k to v)), units, produce, hint, entry?.gramsPerCup, entry?.displayPolicy)
                }
            // Cancelling an earlier load only takes effect at a suspension point; past its last one, it would still
            // show its row over the one tapped since, or reopen a sheet closed meanwhile. Only the latest request
            // ("openItem", set as it is made and cleared by closeItem) may show its sheet.
            if (savedState.get<Long>("openItem") != id) return@launch
            _sheet.value =
                ItemSheet(
                    id,
                    item.displayName,
                    totals,
                    sources,
                    pack,
                    item.aisle,
                    swaps,
                    entry != null,
                    list.isDone(id),
                    listOfNotNull(row.main, row.sub).joinToString(" · "),
                    // Step AC: the amount bought by, never empty for an item that has one; the rest said in words.
                    ItemEdit.text(ItemEdit.buyBy(Display.shown(list.total(id))).first),
                    entry?.group,
                    AisleCode.entries.associateWith { c.catalog.groupsIn(it) },
                    revision = item.rev,
                    storeId = storeId,
                    storeName = c.repository.storeProfiles().firstOrNull { it.id == storeId }?.name ?: "My store",
                    preferredPack = packSize?.let(ItemEdit::text).orEmpty(),
                    purchaseSuggestion =
                        suggestion?.let {
                            "Suggested purchase: ${it.packs} × ${ItemEdit.text(it.size)} packs. " +
                                "Requirement unchanged; tick only what you buy."
                        } ?: packSize?.let { "Usual pack saved; no purchase suggestion is possible in a different measure." },
                    byHand = byUse.keys.all { list.uses[it]?.kind == com.robert4lyf.hypershop.core.merge.UseKind.MANUAL },
                    amountRest =
                        ItemEdit.buyBy(Display.shown(list.total(id))).second.parts.mapNotNull { (k, v) ->
                            Display.amount(QtyBase(mapOf(k to v)), units, produce, hint, entry?.gramsPerCup, entry?.displayPolicy)
                        }.joinToString(" + ").ifEmpty { null },
                    explanation = itemExplanation(list, id, item.onHand),
                    toBuy = toBuy,
                    unavailable = list.isUnavailable(id),
                    soldIn = Display.buy(if (list.isDone(id)) list.purchased(id) else list.toBuy(id), entry, units, hint)?.container,
                    filedAs = entry?.name?.takeIf { !it.equals(item.displayName, ignoreCase = true) },
                )
        }.also { openJob = it }
    }

    /** W.4: "This is wrong" on the open sheet, saved on the phone; the note's text, for a share. */
    suspend fun wrongNote(
        sheet: ItemSheet,
        expected: String,
    ): String =
        c.wrongReports.save(
            WrongReport(
                "List",
                sheet.name,
                sheet.sources.map { it.title to (it.amount ?: "no amount") },
                sheet.shown,
                expected,
                c.catalog.version,
                java.time.Instant.ofEpochMilli(c.clock()).toString(),
            ),
        )

    /**
     * "Swap for": the item becomes [to] (merging into it if it's on the list).
     * [always] also sets "always use instead" on the ingredient in the library,
     * so later recipes ask for [to] straight away. [to] is taken as it is, whatever it is itself "always" swapped for.
     */
    fun swapItem(
        id: Long,
        to: String,
        always: Boolean,
    ) = viewModelScope.launch {
        val item = lastList.items[id] ?: c.repository.snapshot().items[id] ?: return@launch
        val from = item.catalogId?.let { c.catalog.byId[it] }
        val name = c.repository.swapItem(id, to, follow = false) ?: return@launch
        closeSheetOf(id)
        val target = c.catalog.lookup(to)
        var kept = false
        if (always && from != null && target != null) {
            // The newest wish wins: an older one leading from the new ingredient back to this one would make a ring,
            // which no backup takes.
            if (c.catalog.replacementsLead(target.id, from.id)) {
                c.library.save(EntryEdit.of(target).copy(replaceWith = null), typed = false)
            }
            kept = c.library.save(EntryEdit.of(from).copy(replaceWith = target.id), typed = false) is SaveResult.Saved
            c.repository.rekeyIfCatalogChanged()
        }
        val was = from?.name ?: item.displayName
        messages.send(UiMessage(if (kept) "Swapped $was for $name, from now on" else "Swapped $was for $name"))
    }

    fun closeItem() {
        // A save that was written but whose ingredient file wasn't: its sheet is shut now, and the edit waits in the
        // outbox. Kept, the mark made the next Save of this item, of something else, say "Saved" and save nothing.
        committedSaves.clear()
        savedState["committedSave"] = null
        savedState["openItem"] = null
        openJob?.cancel()
        _sheet.value = null
    }

    /** After a change made from [id]'s sheet: closes it, unless another item's sheet is open by now. */
    private fun closeSheetOf(id: Long) {
        if (_sheet.value?.id == id) savedState["openItem"] = null
        _sheet.update { if (it?.id == id) null else it }
    }

    /** The name of the row on the list that renaming item [id] to [name] would merge it into, or null. */
    fun mergesWith(
        id: Long,
        name: String,
    ): String? = lastList.itemByKey(c.repository.target(name).mergeKey)?.takeIf { it.id != id }?.displayName

    /**
     * The sheet's Save: every change at once, then the sheet closes. False, and nothing
     * saved, when the amount has no number in it.
     *
     * The rename goes first, because a name can be another ingredient's, with its own
     * aisle: the aisle on the form (as it was, or as picked) is then laid over that. A category belongs to
     * the ingredient, so it is kept in the library and applies from now on; a name the
     * library does not know becomes one of yours there, in the aisle it is in.
     */
    fun saveItem(
        id: Long,
        ch: ItemChanges,
    ): Boolean {
        if (_sheet.value?.saving == true) return false
        val typed = ch.amount?.let { com.robert4lyf.hypershop.core.parse.QuantityInput.parse(it) ?: return false }
        val pack = ch.pack?.takeIf { it.isNotBlank() }?.let { ItemEdit.pack(it) ?: return false }
        val opened = _sheet.value?.takeIf { it.id == id }
        _sheet.update { it?.copy(saving = true, saveError = null) }
        viewModelScope.launch {
            try {
                c.awaitReady()
                if (id in committedSaves) {
                    c.flushLibraryEdits()
                    committedSaves.remove(id)
                    savedState["committedSave"] = null
                    closeSheetOf(id)
                    messages.send(UiMessage("Saved"))
                    return@launch
                }
                val list = c.repository.snapshot()
                val before = list.items[id] ?: error("This item is no longer on the list")
                // "2 x 250 g" of mince is 500 g, not two packs.
                val asks = typed?.let { c.sizedAmount(ch.amount, ch.name ?: before.displayName) ?: it }
                // Step AC: the form edits the amount bought by; the item's other kind of amount (a recipe's 200 g beside
                // "2") is kept as it is unless the new amount is in that unit. A bare number is of what it is counted in:
                // "3" over 2 tins and 200 g is 3 tins, not 3 more things beside them.
                val total =
                    asks?.let { t ->
                        val had = list.total(id)
                        val (part, rest) = ItemEdit.buyBy(Display.shown(had))
                        val read = list.sameCountUnit(part, t)
                        Display.unshown(QtyBase(read.parts + rest.parts.filterKeys { it !in read.parts }), had)
                    }
                // Step AB: a hand-added item moved to another aisle (its name unchanged) is remembered without asking.
                val remember = opened?.byHand == true && ch.aisle != null && ch.aisle != before.aisle && ch.name == null
                val previous = if (remember) c.repository.overrideOf(before.mergeKey) else null
                val target = ch.name?.let { c.repository.target(it) }
                val targetId = if (ch.name != null) target?.catalogId else before.catalogId
                val entry = targetId?.let { c.catalog.byId[it] }
                val pending =
                    if (ch.groupChanged || ch.soldIn != null) {
                        // An id of its own: the row's is reused when the row is renamed to something else.
                        val key = java.util.UUID.randomUUID().toString()
                        val edit =
                            entry?.let { e ->
                                EntryEdit.of(ch.soldIn?.let(e::soldIn) ?: e).let { if (ch.groupChanged) it.copy(group = ch.group) else it }
                            } ?: EntryEdit(
                                "user_item_${key.replace("-", "")}", ch.name ?: before.displayName, ch.name ?: before.displayName,
                                aisle = (ch.aisle ?: before.aisle).name, custom = true, group = ch.group.takeIf { ch.groupChanged },
                                shoppingUnit = ch.soldIn.orEmpty(),
                                // One jar of it, however little the recipe uses.
                                displayPolicy = (if (ch.soldIn != null) DisplayPolicy.PRESENCE else DisplayPolicy.COUNT).name,
                            )
                        com.robert4lyf.hypershop.data.PendingLibraryEditEntity(
                            key,
                            kotlinx.serialization.json.Json.encodeToString(EntryEdit.serializer(), edit),
                        )
                    } else {
                        null
                    }
                c.repository.editItem(
                    id, opened?.revision?.takeIf { it > 0 } ?: before.rev,
                    ch.name, total, ch.aisle, ch.alwaysAisle || remember, pending, ch.packChanged, pack,
                    opened?.storeId ?: c.settings.activeStore.first(),
                )
                committedSaves.add(id)
                savedState["committedSave"] = id
                c.flushLibraryEdits()
                committedSaves.remove(id)
                savedState["committedSave"] = null
                closeSheetOf(id)
                if (remember) {
                    val to = ch.aisle!!
                    messages.send(
                        UiMessage(
                            "Moved to ${to.displayName}. HyperShop will remember.",
                            undo = { c.repository.undoRememberedMove(id, before.aisle, before.mergeKey, previous, before.position) },
                        ),
                    )
                } else {
                    messages.send(UiMessage("Saved"))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val text = e.message ?: "Could not save. Your draft is still here."
                _sheet.update { if (it?.id == id) it.copy(saveError = text) else it }
                messages.send(UiMessage(text))
            } finally {
                _sheet.update { if (it?.id == id) it.copy(saving = false) else it }
            }
        }
        return true
    }

    // ---- the "Add item" field (5.6b) ----------------------------------------------------

    /** The catalogue's names, mapped once per catalogue state (a library edit swaps the entries list). */
    @Volatile private var catalogueNames: Pair<List<CatalogEntry>, List<String>>? = null

    private fun catalogueNames(): List<String> {
        val entries = c.catalog.entries
        catalogueNames?.let { (e, names) -> if (e === entries) return names }
        return entries.map { it.name }.also { catalogueNames = entries to it }
    }

    /** Autocomplete on the name typed (a leading amount is skipped): recent items first, then catalogue names; at most 6. */
    fun suggestions(query: String): List<String> {
        val q = nameOf(query).lowercase()
        if (q.length < 2) return emptyList()
        val recent = lastList.items.values.sortedByDescending { it.id }.map { it.displayName }
        return (recent + catalogueNames())
            .distinct()
            .filter { it.lowercase().startsWith(q) || it.lowercase().contains(" $q") }
            .take(6)
    }

    /** The name part of a typed line: "2 oni" is a search for "oni". */
    private fun nameOf(typed: String): String {
        val t = typed.trim()
        val p = c.ruleParser.parse(t)
        return if (p.quantity != null && p.name.isNotBlank()) p.name.trim() else t
    }

    /** The amount typed before the name, as typed ("200 g", "1 1/2"), or null when there was none. */
    private fun amountOf(p: ParsedIngredient): String? {
        if (p.quantity == null) return null
        // "1 loaf": counted in a word the app has no unit for, so the number alone. "fl_oz" is no way to say it.
        val unit = p.unit?.takeIf { it != QtyUnit.OTHER }?.serial?.replace('_', ' ')
        return listOfNotNull(p.quantityText ?: p.quantity.toString(), unit).joinToString(" ")
    }

    /** A suggestion tapped: the amount typed in front of it stays, so "2 oni" + "onion" adds "2 onions". */
    fun addSuggested(
        typed: String,
        suggestion: String,
    ) = addTyped(withAmount(typed.trim(), suggestion))

    /** What was typed with its name made [suggestion]: "1 loaf bre" is "1 loaf bread", "half a cucum" half a cucumber. */
    private fun withAmount(
        typed: String,
        suggestion: String,
    ): String {
        val p = c.ruleParser.parse(typed)
        val amount = amountOf(p) ?: return suggestion
        val named = p.name.isNotBlank() && typed.endsWith(p.name, ignoreCase = true)
        return if (named) typed.dropLast(p.name.length) + suggestion else "$amount $suggestion"
    }

    /**
     * Enter in the field. Typed items are rule-parsed (no Claude) and skip
     * review. Several lines (a paste) add one item per line. A single item
     * already on the list is not doubled: a message says so, with "Add 1 more"
     * (or the typed amount) one tap away, and typing carries on.
     */
    fun addTyped(text: String) =
        viewModelScope.launch {
            // One add at a time, against the list as it is, not as last shown: two quick Enters of one item must
            // not add it twice (review B.17); the second finds the first's row and says so.
            adding.withLock { addTypedNow(text) }
        }

    /** Adds in tap order. */
    private val adding = Mutex()

    private suspend fun addTypedNow(text: String) {
        run {
            // Step AD.9: a line that is a link (the share's own rule: https, tracking stripped) is a recipe to import,
            // never an item named after a URL. It is queued and its review opens, as "Paste a link" does; Claude is
            // called only once that review is on screen. The other lines are added as before.
            // A line that is only a link, that is (KNOWN_ISSUES #50): "Olive oil https://shop.example/oil" is the item
            // "Olive oil", where it used to open a recipe import and add nothing.
            val (links, items) =
                text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.partition { SharedText.isOnlyALink(it) }
            for (link in links) c.applicationScope.launch { c.importShared(link, null) }
            val lines = items.map { SharedText.withoutLinks(it) }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) return@run
            if (lines.size == 1) {
                val p = typed(lines.single())
                // Not one that is bought: that is out of sight under "Bought", with nothing of it left to buy. Typed
                // again it is wanted again, and goes on as any add does (what is bought stays bought).
                val existing =
                    try {
                        val list = c.repository.snapshot()
                        list.itemByKey(c.repository.target(p.name).mergeKey)?.takeUnless { list.isDone(it.id) }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Nothing was written: the line is offered again, not lost with the emptied field.
                        addFailed(lines, 0, e)
                        return@run
                    }
                if (existing != null) {
                    val amount = amountOf(p)
                    val line = lines.single()
                    messages.send(
                        UiMessage(
                            "${existing.displayName.replaceFirstChar { it.uppercase() }} is already on your list",
                            undo = { addMore(line) },
                            action = if (amount == null) "Add 1 more" else "Add $amount",
                        ),
                    )
                    flash(setOf(existing.id))
                    return@run
                }
            }
            // Step AB: one message per add (one for a whole paste), naming where it went, with Undo.
            val result = addEach(lines) { addLine(it) }
            val added = result.added
            result.failure?.let { e ->
                // Lines before the failed one are on the list, lit like any add; the failed one and the rest wait.
                flash(added.map { it.itemId }.toSet())
                addFailed(result.left, added.size, e)
                return@run
            }
            if (added.isEmpty()) {
                // Nothing in it could be read as an item: said, not dropped (the field is already empty).
                val what = if (lines.size == 1) "“${lines.single().take(40)}”" else "those lines"
                messages.send(UiMessage("Couldn't read $what as something to buy"))
                return@run
            }
            flash(added.map { it.itemId }.toSet())
            val undo: suspend () -> Unit = { c.repository.takeBackHandAdds(added.map { it.contributionId }.toSet()) }
            messages.send(UiMessage(if (lines.size == 1) addedTo(added.single().aisle) else addedItems(added.size), undo = undo))
        }
    }

    /**
     * A write for the Add field failed (the database, not the line): the lines [left] are named in a message whose
     * "Try again" adds them, once, as typed. [added] lines went on before the failure and stay on the list.
     */
    private suspend fun addFailed(
        left: List<String>,
        added: Int,
        e: Exception,
    ) {
        Timber.e(e, "Adding typed items failed")
        val what = "“${left.first().take(40)}”" + if (left.size > 1) " and ${left.size - 1} more" else ""
        val text = if (added > 0) "Added $added. Couldn't add $what" else "Couldn't add $what"
        messages.send(
            UiMessage(
                text,
                undo = { adding.withLock { addTypedNow(left.joinToString("\n")) } },
                seconds = 10,
                action = "Try again",
            ),
        )
    }

    /**
     * A typed line read as a recipe's would be on its way to the list: "lime juice" is limes (V.2), whoever
     * typed it. Typed here, a pint is a British one (568 ml).
     */
    private fun typed(line: String) = c.repository.merger.let { it.juiceAsFruit(it.oneCountUnit(c.ruleParser.parse(line)), UnitLocale.UK) }

    /** What [p] asks to buy, as a recipe's line would: "1 bag potatoes" is a bag of them, not one potato. */
    private fun asked(p: ParsedIngredient) = c.repository.merger.let { it.bought(p, it.catalogEntry(p.name), UnitLocale.UK) }

    private suspend fun addLine(line: String): HandAdded? {
        val p = typed(line)
        if (p.name.isBlank()) return null
        return c.repository.addByHand(p.name, asked(p), p.shopUnit)
    }

    /** "Add 1 more" tapped: the typed amount (or one more) goes on as a manual contribution. */
    private suspend fun addMore(line: String) {
        val parsed = typed(line)
        // As a typed add would: grams over spoons, the top of a range; one more when no amount was typed.
        val amount = asked(parsed)
        val q = if (parsed.quantity == null || amount.isPresence) QtyBase.of(Rational.ONE, null, UnitLocale.UK) else amount
        val added = c.repository.addByHand(parsed.name, q, parsed.shopUnit.takeIf { parsed.quantity != null })
        flash(setOf(added.itemId))
        // Step AB: what happened, in words: "Milk: now 2 pints on your list".
        val l = c.repository.snapshot()
        val item = l.items.getValue(added.itemId)
        val now = Display.row(l, item, item.catalogId?.let { c.catalog.byId[it] }, c.settings.units.first()).main
        messages.send(
            UiMessage(
                "${item.displayName.replaceFirstChar { it.uppercase() }}: now $now on your list",
                undo = { c.repository.takeBackHandAdds(setOf(added.contributionId)) },
            ),
        )
    }

    /** "Try a sample list". */
    fun addSample() =
        viewModelScope.launch {
            for (l in SAMPLE) addLine(l)
        }

    /** "Share list as text": what is left, by aisle. */
    fun shareText(): String {
        val ui = ui.value
        return buildString {
            append("Shopping list\n")
            for ((aisle, rows) in ui.aisles) {
                val open = rows.filter { it.state != TickState.DONE }
                if (open.isEmpty()) continue
                append("\n").append(aisle.displayName).append('\n')
                for (r in open) append("- ").append(r.main.replaceFirstChar { it.uppercase() }).append('\n')
            }
        }.trimEnd()
    }

    fun clearAll() =
        viewModelScope.launch {
            val stamp = c.repository.clearAll()
            messages.send(UiMessage("List cleared", undo = { c.repository.undoDelete(stamp) }))
        }

    companion object {
        /** How long a row a hand add put on stays lit. */
        const val FLASH_MS = 1_500L

        val SAMPLE =
            listOf(
                "2 onions",
                "1 bulb garlic",
                "500g beef mince",
                "400g tin chopped tomatoes",
                "1 pint milk",
                "6 eggs",
                "1 loaf bread",
                "250g butter",
            )
    }
}

/** Each live item's uses (by id), and every use's title. */
private class Sources(
    val uses: Map<Long, List<Long>>,
    val titles: Map<Long, String>,
    /** Every recipe use's library key. */
    val keys: Map<Long, String>,
    /** The uses whose recipe says how many it serves. */
    val serves: Set<Long> = emptySet(),
)

private const val SHARED = "shared"
private const val BY_HAND = "by-hand"

/**
 * Step AD.6: the row's second line, only when it adds something. The usual pack is left out when it is the amount
 * already shown ("500g beef mince" over "500g pack"); it stays when it differs ("700ml milk" over "4 pint bottle"). What
 * is partly bought, what a pack count stands for ("150ml needed") and what is at home always stay.
 */
internal fun leanSub(
    main: String,
    sub: String?,
    packNote: String?,
    state: TickState,
): String? {
    if (sub == null || packNote == null || state == TickState.PARTIAL) return sub
    val pack = Display.compactUnits(packNote.removePrefix("1 × "))
    if (sub != pack) return sub
    val shown = LEADING_AMOUNT.find(Display.compactUnits(main))?.value ?: return sub
    val packAmount = LEADING_AMOUNT.find(pack)?.value ?: return sub
    return if (shown == packAmount) null else sub
}

private val LEADING_AMOUNT = Regex("""^(\d+(?:[.,/]\d+)?|[½¼¾⅓⅔⅛])(kg|g|ml|l|cl|oz|lb)?(?=\s|$)""")

/**
 * The watch, in a word for the list's header, only when it needs attention (Step AD.7): "Watch not connected" when the
 * watch app is there but out of reach. Updating and synced say nothing here; Settings › Watch keeps the full state.
 * Null with no watch to speak of.
 */
internal fun watchWord(state: WatchLinkState): String? =
    when (state) {
        WatchLinkState.NO_SDK, WatchLinkState.NOT_INSTALLED, WatchLinkState.APP_READY -> null
        WatchLinkState.DISCONNECTED, WatchLinkState.CONNECTED -> "Watch not connected"
    }

/**
 * The item sheet's breakdown, only when it says more than its "Buy …" heading: what the recipes need, what is at
 * home and what is bought. Blank when nothing is either: "Required as shown above · Bought 0 · Buy 0 / see
 * requirement" said nothing the heading didn't.
 */
internal fun itemExplanation(
    list: ShoppingList,
    id: Long,
    onHand: QtyBase?,
): String {
    val bought = ItemEdit.text(Display.shown(list.purchased(id)))
    val home = onHand?.let(ItemEdit::text).orEmpty()
    if (bought.isBlank() && home.isBlank()) return ""
    return listOf(
        "Needed" to ItemEdit.text(Display.shown(list.total(id))),
        "At home" to home,
        "Bought" to bought,
    ).filter { it.second.isNotBlank() }.joinToString(" · ") { "${it.first} ${it.second}" }
}
