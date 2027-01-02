package com.robert4lyf.hypershop.ui.recipes

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.robert4lyf.hypershop.core.merge.GoesWell
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.core.nutrition.Food
import com.robert4lyf.hypershop.core.nutrition.LineEdit
import com.robert4lyf.hypershop.core.nutrition.LineKey
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionReferenceLoader
import com.robert4lyf.hypershop.core.nutrition.PortionsEdit
import com.robert4lyf.hypershop.core.nutrition.RecipeIdentity
import com.robert4lyf.hypershop.core.nutrition.RecipeNutrition
import com.robert4lyf.hypershop.core.nutrition.UsualEntry
import com.robert4lyf.hypershop.core.search.CollectionRule
import com.robert4lyf.hypershop.core.search.RecipeSearch
import com.robert4lyf.hypershop.data.AddedToList
import com.robert4lyf.hypershop.data.BeforeCooked
import com.robert4lyf.hypershop.data.FrozenFood
import com.robert4lyf.hypershop.data.LibraryRecipe
import com.robert4lyf.hypershop.data.ListRepository
import com.robert4lyf.hypershop.data.NutritionKept
import com.robert4lyf.hypershop.data.NutritionSource
import com.robert4lyf.hypershop.data.NutritionWrite
import com.robert4lyf.hypershop.data.RecipeCollection
import com.robert4lyf.hypershop.data.UseSummary
import com.robert4lyf.hypershop.data.bookRef
import com.robert4lyf.hypershop.data.current
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.importing.ImportInput
import com.robert4lyf.hypershop.importing.ImportResult
import com.robert4lyf.hypershop.importing.LineIdentity
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.freezer.putInFreezer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.random.Random

data class RecipesUi(
    val uses: List<UseSummary> = emptyList(),
    val loaded: Boolean = false,
    /** Every saved recipe, in the chosen order (Most used by default); when searching, the matches, best first. */
    val library: List<LibraryRow> = emptyList(),
    /** The library has recipes (the search box shows even when nothing matches). */
    val hasLibrary: Boolean = library.isNotEmpty(),
    /** How many recipes are saved, whatever the search or filter shows. */
    val savedCount: Int = library.size,
    /** What is being searched for (chips, then the text being typed); empty when not searching. */
    val terms: List<String> = emptyList(),
    /** The book of the cookbook recipe added most recently: the photo form starts with it. */
    val lastBook: String? = null,
    /** Each saved recipe's photo, by library key: a card on the list shows its recipe's. */
    val photos: Map<String, String> = emptyMap(),
    /** Each saved recipe's cooking notes, by library key: shown with it wherever it is on the list. */
    val notes: Map<String, String> = emptyMap(),
    /** How "Saved" is ordered (while not searching: then it is best match first). */
    val sort: LibrarySort = LibrarySort.MOST_USED,
    /** Only 4★ and 5★ recipes. */
    val highlyRated: Boolean = false,
    /** Every saved recipe, whatever is searched for or filtered: what an open recipe's page follows. */
    val all: List<LibraryRow> = library,
    val collections: List<CollectionRow> = emptyList(),
    /** The collection [library] is narrowed to, or null. */
    val collection: CollectionRow? = null,
) {
    /** "Ready to cook", at the top of the recipes shown: the one bought for longest ago first. None while searching: best match first. */
    val ready: List<LibraryRow> = if (terms.isEmpty()) library.filter { it.ready }.sortedBy { it.readySince } else emptyList()
}

/** A saved recipe opened from "Your recipes": its ingredients, under their headings. */
data class RecipeDetail(
    val row: LibraryRow,
    val servings: Int?,
    /** Heading (null for none) and its lines as written, in recipe order. */
    val sections: List<Pair<String?, List<String>>>,
)

/** A recipe on the list, opened from its card: its lines as written, the in-stock ones marked. */
data class UseDetail(
    val use: UseSummary,
    /** What the recipe is written for, when the list holds it at a different size. */
    val writtenFor: Int?,
    /** Heading (null for none) and its lines. */
    val sections: List<Pair<String?, List<UseLine>>>,
)

/** A line of a recipe on the list, as written, and whether it was left out as in stock. */
data class UseLine(
    val text: String,
    val inStock: Boolean = false,
    /** Of a line read as several ingredients, the ones in stock when not all are: "salt" of "salt and pepper". */
    val partInStock: List<String> = emptyList(),
)

/** A recipe's lines under their headings: a heading (null for none) and what follows it, in recipe order. */
internal fun <T> bySection(
    lines: List<LineIdentity.WrittenLine>,
    line: (LineIdentity.WrittenLine) -> T,
): List<Pair<String?, List<T>>> {
    val out = ArrayList<Pair<String?, MutableList<T>>>()
    for (l in lines) {
        if (out.isEmpty() || out.last().first != l.section) out += l.section to mutableListOf()
        out.last().second += line(l)
    }
    return out
}

/** One recipe in "Your recipes". */
data class LibraryRow(
    val recipeId: Long,
    val key: String,
    val title: String,
    val url: String?,
    val lines: Int,
    val lastAddedAt: Long,
    /** A use of it is on the list now. */
    val onList: Boolean,
    /** Searching: the ingredients that matched ("chestnut mushroom, spinach"). */
    val uses: String? = null,
    /** "Ottolenghi Simple · p. 142" for a cookbook recipe. */
    val bookRef: String? = null,
    /** Your stars out of 5, or null. */
    val rating: Int? = null,
    /** Your cooking notes ("10 min longer, half the chilli"), or null. */
    val notes: String? = null,
    /** How it is made, as its page gave it: a step a line, a section heading ending in a colon. Empty when not kept. */
    val method: List<String> = emptyList(),
    /** The recipe's photo on this phone, or null. */
    val photo: String? = null,
    /** Step AA: how many times it has gone on the list, and when it last did (null: never). */
    val timesAdded: Int = 0,
    val lastAddedToList: Long? = null,
    /** What the recipe is written for, when it says ("Serves 4" on its card). */
    val writtenFor: Int? = null,
    /** Step AA: while it is on the list, the servings it is on the list for (null: the recipe does not say). */
    val servings: Int? = null,
    /** How many times it is on the list now (a share added again makes two). */
    val listCount: Int = 0,
    /** How many it is on the list for altogether, when it is on it more than once; null when one of them doesn't say. */
    val listServings: Int? = null,
    /** What it was last shopped for, while that is likely what is being cooked; null: the recipe's own servings. */
    val cookingFor: Int? = null,
    /** Portions of it in the freezer, and when the oldest of them was frozen (null: none); [frozenSince]: others later. */
    val frozen: Int = 0,
    val frozenOn: LocalDate? = null,
    val frozenSince: Boolean = false,
    /** Since when it has been ready to cook: all of it bought, or marked so by hand. Null: it isn't. */
    val readySince: Long? = null,
    /** The batch of it there is to eat from: the one begun last, however much is left. Null: none was begun. */
    val batch: CookedBatch? = null,
) {
    val ready get() = readySince != null
    val facts get() = RecipeFacts(key, title, lastAddedAt, rating, timesAdded, lastAddedToList)
}

/** The Recipes tab (PLAN §3.5): the uses on the list. */
class RecipesViewModel(
    private val c: AppContainer,
    /** What "Pick for me" rolls with (a seeded one in tests). */
    private val random: Random = Random.Default,
) : ViewModel() {
    /** The search box's text: Compose state, read straight back by the field. */
    var searchText by mutableStateOf("")
        private set

    /** Terms already turned into chips. */
    private val chips = MutableStateFlow<List<String>>(emptyList())

    val searchChips: StateFlow<List<String>> = chips

    /** The chips and the term being typed, and whether there is one being typed (it matches word starts). */
    private val terms =
        // Compose state is read on the main thread: each read takes a snapshot, which can advance the global one, and
        // done on a worker that sent recomposition there under the Compose test clock (CalledFromWrongThread on CI).
        combine(chips, snapshotFlow { searchText }.flowOn(Dispatchers.Main.immediate)) { cs, t ->
            val typed = t.trim().takeIf { it.isNotEmpty() }
            (cs + listOfNotNull(typed)) to (typed != null)
        }

    /** What is kept about the saved recipes, besides their notes. */
    private data class Kept(
        val library: List<LibraryRecipe>,
        val added: Map<String, AddedToList>,
        val collections: List<RecipeCollection>,
        val freezer: List<FrozenFood>,
        val batches: Map<String, CookedBatch>,
    )

    /** What narrows and orders the saved recipes. */
    private data class View(
        val search: Pair<List<String>, Boolean>,
        val order: Pair<LibrarySort, Boolean>,
        val collection: Long?,
        val places: Map<String, RecipeFacts>,
    )

    /** What the search index was built from: the library's recipes as they are named, and the catalogue (its synonyms are in it). */
    private data class IndexKey(
        val recipeIds: List<Long>,
        /** Title and book: a rename keeps the recipe's id. */
        val names: List<Pair<String, String?>>,
        val catalogVersion: String,
    )

    private val order = MutableStateFlow(LibrarySort.MOST_USED to false)

    /** A sort picked on this screen: the stored one, read once, no longer applies. */
    @Volatile private var picked = false

    init {
        // The sort last picked, kept between visits: "Recently added to list" is for this week's recipes, every time.
        viewModelScope.launch {
            val stored = c.settings.librarySort.first()?.let { n -> LibrarySort.entries.firstOrNull { it.name == n } }
            if (stored != null && !picked) order.update { it.copy(first = stored) }
        }
    }

    /** "Sort": the order of "Saved", remembered for next time. Nothing planned or bought changes. */
    fun sortBy(sort: LibrarySort) {
        picked = true
        placed.value = emptyMap()
        order.update { it.copy(first = sort) }
        viewModelScope.launch { c.settings.setLibrarySort(sort.name) }
    }

    /** "4★ & up" on or off. */
    fun showHighlyRated(on: Boolean) = order.update { it.copy(second = on) }

    private val shownCollection = MutableStateFlow<Long?>(null)

    /**
     * Where the recipes put on the list since the tab opened stood before: "Most used" moved a card out from under the
     * finger the moment it was added, and with it the servings and what goes well with it. They move when the tab is
     * next opened, or another sort is picked.
     */
    private val placed = MutableStateFlow<Map<String, RecipeFacts>>(emptyMap())

    /** The recipe last put on the list from its card or page: what goes well with it shows under its card. */
    private val justAdded = MutableStateFlow<String?>(null)

    /** Times the tab has been left (main thread): an add still under way then shows no suggestions on the next visit. */
    private var visits = 0

    /** The tab is left: its cards settle into their order, and the suggestions go. */
    fun settle() {
        visits++
        placed.value = emptyMap()
        justAdded.value = null
    }

    fun closeGoesWell() {
        justAdded.value = null
    }

    /** Only the recipes of the collection [id]; null shows them all. */
    fun showCollection(id: Long?) {
        shownCollection.value = id
    }

    /** The search index, rebuilt when the library's recipes or the catalogue change. */
    @Volatile private var index: Pair<IndexKey, List<RecipeSearch.Recipe>>? = null

    init {
        // Photos known but not on this phone (after a restore onto another one, or an offer made offline):
        // fetched once, quietly, when the recipes are first shown.
        viewModelScope.launch {
            val missing =
                c.repository.observeRecipeNotes().first().values.filter { it.photoUrl != null && c.recipePhotos.file(it.photo) == null }
            if (missing.isNotEmpty()) c.applicationScope.launch { c.recipePhotos.fill(missing) }
        }
    }

    /** From the shared list read; only while the tab is shown (and 5 s after, across a rotation). */
    val ui: StateFlow<RecipesUi> =
        combine(
            c.repository.list.map { c.repository.usesOnList(it) },
            combine(
                c.repository.observeLibrary(),
                c.repository.observeAddedToList(),
                c.repository.observeCollections(),
                c.repository.observeFreezer(),
                c.batches.observe().map { it.current() },
                ::Kept,
            ),
            c.repository.observeRecipeNotes(),
            c.recipePhotos.paths(),
            combine(terms, order, shownCollection, placed, ::View),
        ) { uses, (lib, added, groups, freezer, batches), notes, photos, (search, view, chosenId, places) ->
            val (q, typing) = search
            val (sort, highly) = view
            // "On the shopping list" until the shop is finished: a recipe bought stays a use for a week, and the badge said
            // so long after. Not only while something is to buy: "make it for six" in the shop would add it all again.
            val live = uses.filter { it.onList && it.libraryKey != null }.groupBy { it.libraryKey!! }
            val onList = live.keys
            val frozen = freezer.filter { it.libraryKey != null }.groupBy { it.libraryKey!! }
            val rows =
                lib.map {
                    LibraryRow(
                        it.recipeId,
                        it.key,
                        it.title,
                        it.url,
                        it.lines,
                        it.lastAddedAt,
                        it.key in onList,
                        bookRef = bookRef(it.book, it.page),
                        rating = notes[it.key]?.rating,
                        notes = notes[it.key]?.notes,
                        method = notes[it.key]?.method?.split('\n')?.filter { m -> m.isNotBlank() }.orEmpty(),
                        photo = photos[it.key],
                        timesAdded = added[it.key]?.times ?: 0,
                        lastAddedToList = added[it.key]?.lastAt,
                        writtenFor = it.servings,
                        // On the list more than once: the stepper shows and changes the latest (AA.1).
                        servings = live[it.key]?.maxByOrNull { u -> u.useId }?.servings,
                        listCount = live[it.key]?.size ?: 0,
                        listServings = live[it.key]?.map { u -> u.servings }?.takeIf { null !in it }?.sumOf { n -> n!! },
                        cookingFor = added[it.key]?.takeIf { a -> c.clock() - a.lastAt < ListRepository.COOKED_WITHIN_MS }?.servings,
                        frozen = frozen[it.key]?.sumOf { f -> f.portions } ?: 0,
                        frozenOn = frozen[it.key]?.minOf { f -> f.frozenOn },
                        frozenSince = frozen[it.key].orEmpty().distinctBy { f -> f.frozenOn }.size > 1,
                        readySince = notes[it.key]?.readySince,
                        batch = batches[it.key],
                    )
                }
            val collections = groups.map { collectionRow(it, lib) }
            val collection = collections.firstOrNull { it.id == chosenId }
            val shown =
                if (q.isEmpty()) {
                    LibraryOrder.sort(rows, sort) { r ->
                        places[r.key]?.let {
                            r.facts.copy(addedAt = it.addedAt, timesAdded = it.timesAdded, lastAddedToList = it.lastAddedToList)
                        } ?: r.facts
                    }
                } else {
                    // Searching: best match first, whatever the sort.
                    val byId = rows.associateBy { it.recipeId }
                    RecipeSearch.search(indexFor(lib), q, typing).mapNotNull { h ->
                        byId[h.id]?.copy(uses = h.uses.takeIf { it.isNotEmpty() }?.joinToString(", "))
                    }
                }.filter { (!highly || LibraryOrder.highlyRated(it.rating)) && (collection == null || it.key in collection.recipes) }
            val lastBook = lib.filter { it.book != null }.maxByOrNull { it.lastAddedAt }?.book
            RecipesUi(
                uses,
                loaded = true,
                library = shown,
                hasLibrary = rows.isNotEmpty(),
                savedCount = rows.size,
                terms = q,
                lastBook = lastBook,
                photos = photos,
                notes = notes.mapNotNull { (k, n) -> n.notes?.let { k to it } }.toMap(),
                sort = sort,
                highlyRated = highly,
                all = rows,
                collections = collections,
                collection = collection,
            )
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecipesUi())

    /** What each saved recipe takes of the catalogue's ingredients (and the catalogue it was read with), by recipe id. */
    @Volatile private var kitchen: Pair<String, Map<Long, Map<String, GoesWell.Use>>>? = null

    /** Read once per copy of a recipe, as an add or an edit makes one new copy and leaves the rest. */
    private suspend fun kitchenOf(rows: List<LibraryRow>): Map<Long, Map<String, GoesWell.Use>> {
        val version = c.catalog.version
        val ids = rows.map { it.recipeId }.toSet()
        val known = kitchen?.takeIf { it.first == version }?.second.orEmpty().filterKeys { it in ids }
        val missing = ids - known.keys
        if (missing.isEmpty()) return known
        return (known + c.repository.usesOf(missing.toList())).also { kitchen = version to it }
    }

    /** "Goes well with": for the open recipe's page, and for the recipe just put on the list while it is on it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val goesWell: StateFlow<GoesWellUi> by lazy {
        combine(ui.map { it.all }.distinctUntilChanged(), justAdded, _detail.map { it?.row?.key }.distinctUntilChanged(), ::Triple)
            .mapLatest { (all, added, open) ->
                val stillOn = added?.takeIf { k -> all.any { it.key == k && it.onList } }
                GoesWellUi(
                    page = open?.let { goesWellWith(it, all, PAGE_SUGGESTIONS) },
                    added = stillOn?.let { suggestions(it, all) }.also { panel = it },
                )
            }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GoesWellUi())
    }

    /** What the panel under a card last showed (the flow above only). */
    @Volatile private var panel: GoesWellWith? = null

    /**
     * Under [key]'s card: something new to add, so nothing that was on the list already. Once shown, the same recipes in
     * the same places until it is closed: with an added one gone the next took its place, under a finger that had just
     * tapped "Add to list".
     */
    private suspend fun suggestions(
        key: String,
        all: List<LibraryRow>,
    ): GoesWellWith? {
        val shown = panel?.takeIf { it.key == key }?.rows?.map { it.row.key }
        if (shown == null) return goesWellWith(key, all, CARD_SUGGESTIONS) { !it.onList && !it.ready }
        val now = goesWellWith(key, all, shown.size) { it.key in shown } ?: return null
        return now.copy(rows = now.rows.sortedBy { shown.indexOf(it.row.key) })
    }

    private suspend fun goesWellWith(
        key: String,
        all: List<LibraryRow>,
        limit: Int,
        offered: (LibraryRow) -> Boolean = { true },
    ): GoesWellWith? {
        val row = all.firstOrNull { it.key == key } ?: return null
        val kitchen = kitchenOf(all)

        // On the list, for as many as it is on the list for.
        fun recipe(r: LibraryRow): GoesWell.Recipe {
            val written = GoesWell.Recipe(r.key, kitchen[r.recipeId].orEmpty())
            if (!r.onList) return written
            if (r.listServings == null || r.writtenFor == null) return written.times(Rational.of(r.listCount.coerceAtLeast(1).toLong()))
            return written.times(Rational.of(r.listServings.toLong(), r.writtenFor.toLong()))
        }
        val byKey = all.associateBy { it.key }
        // Most used first among equals, whatever the tab is sorted by.
        val others = LibraryOrder.sort(all.filter(offered), LibrarySort.MOST_USED) { it.facts }.map(::recipe)
        val onList = all.filter { it.onList }.map { it.key }.toSet()
        val matches = GoesWell.matches(recipe(row), others, c.repository.staples(), first = onList, limit = limit)
        return GoesWellWith(key, row.title, matches.map { GoesWellRow(byKey.getValue(it.key), it.why) }).takeIf { it.rows.isNotEmpty() }
    }

    /** Which saved recipes are in [g]: what its ingredients take in, then what was put in or kept out by hand. */
    private suspend fun collectionRow(
        g: RecipeCollection,
        lib: List<LibraryRecipe>,
    ): CollectionRow {
        val terms = CollectionRule.terms(g.ingredients)
        val byRule =
            if (terms.isEmpty()) {
                emptySet()
            } else {
                val lines = indexFor(lib).associate { it.id to it.ingredients }
                lib.filter { CollectionRule.match(lines[it.recipeId].orEmpty(), terms) != null }.map { it.key }.toSet()
            }
        val recipes = lib.map { it.key }.filter { g.chosen[it] ?: (it in byRule) }.toSet()
        return CollectionRow(g.id, g.name, recipes, byRule)
    }

    private suspend fun indexFor(lib: List<LibraryRecipe>): List<RecipeSearch.Recipe> {
        val key = IndexKey(lib.map { it.recipeId }, lib.map { it.title to it.book }, c.catalog.version)
        index?.takeIf { it.first == key }?.let { return it.second }
        val lines = c.repository.ingredientsOf(key.recipeIds)
        val known = RecipeSearch.knownNames(c.catalog.entries.flatMap { listOf(it.name, it.plural) })
        val built =
            lib.map { r ->
                RecipeSearch.Recipe(
                    r.recipeId,
                    // The book's name too: "Ottolenghi" finds everything from it.
                    listOfNotNull(r.title, r.book).joinToString(" "),
                    lines[r.recipeId].orEmpty().map { p ->
                        val entry = c.repository.catalogEntry(p.name)
                        RecipeSearch.Ingredient(
                            entry?.name ?: p.name,
                            RecipeSearch.namesOf(p.name, entry?.name, entry?.plural, entry?.synonyms.orEmpty(), known),
                        )
                    },
                )
            }
        index = key to built
        return built
    }

    /** Typing in the search box; a comma ends a term, as Enter does. */
    fun onSearchText(text: String) {
        if (',' in text) {
            text.split(',').dropLast(1).forEach { addChip(it) }
            searchText = text.substringAfterLast(',')
        } else {
            searchText = text
        }
    }

    /** Enter: what was typed becomes a chip, so another can be added ("mushrooms" + "spinach"). */
    fun commitSearch() {
        addChip(searchText)
        searchText = ""
    }

    private fun addChip(t: String) {
        val term = t.trim()
        if (term.isNotEmpty() && chips.value.none { it.equals(term, ignoreCase = true) }) chips.value = chips.value + term
    }

    fun removeChip(term: String) {
        chips.value = chips.value - term
    }

    fun clearSearch() {
        chips.value = emptyList()
        searchText = ""
    }

    /**
     * "Add to list" in Your recipes: the recipe on the review screen as it was saved,
     * at its own servings, staples ticked as usual. It then becomes the newest.
     */
    fun addFromLibrary(row: LibraryRow) = openSaved(row, ImportResult.LIBRARY)

    /**
     * Step Z "Add to list" on a saved recipe: its ingredients on the list at once, as saved and corrected, with Undo.
     * Step AA: an add made while the last add's message is still up joins it ("3 recipes added · 12 to buy"), and that
     * one Undo takes them all back, latest first, through [com.robert4lyf.hypershop.data.Planner.takeBack] (only what
     * is still unbought).
     */
    fun addToList(row: LibraryRow) = addToList(row, suggest = true)

    /** "Add to list" in the "Goes well with" panel, which stays as it is. */
    fun addSuggested(row: LibraryRow) = addToList(row, suggest = false)

    private fun addToList(
        row: LibraryRow,
        suggest: Boolean,
    ) = viewModelScope.launch {
        // Review 2026-11-23, G: a double tap added the recipe twice, every ingredient doubled. The card only
        // changes once the list has told it so, a moment after the add itself, so the key is held a little longer.
        if (!addingToList.add(row.key)) return@launch
        val visit = visits
        placed.update { if (row.key in it) it else it + (row.key to row.facts) }
        val added =
            try {
                c.putRecipeOnList(row.key)
            } finally {
                viewModelScope.launch {
                    kotlinx.coroutines.delay(ADD_GUARD_MS)
                    addingToList.remove(row.key)
                }
            } ?: return@launch messages.send(UiMessage("Couldn't add ${row.title} to the list"))
        if (suggest && visit == visits) justAdded.value = row.key
        val now = android.os.SystemClock.uptimeMillis()
        val joined = adds?.takeIf { it.message === lastShown && now - it.at < it.message.seconds * 1000L }
        val uses = joined?.uses.orEmpty() + added.useId
        val undo: suspend () -> Unit = {
            // Taken back: the next add's message is its own, not "2 recipes added".
            adds = null
            for (u in uses.asReversed()) c.planner.takeBack(u)
        }
        val m =
            if (uses.size == 1) {
                UiMessage("Added ${row.title} · ${added.toBuy} to buy", undo = undo)
            } else {
                UiMessage("${uses.size} recipes added · ${added.toBuy} to buy", undo = undo)
            }
        adds = AddBatch(uses, now, m)
        messages.send(m)
    }

    /** The adds the latest add's message speaks for, and when it was sent. */
    private class AddBatch(
        val uses: List<Long>,
        val at: Long,
        val message: UiMessage,
    )

    private var adds: AddBatch? = null

    /** Recipes whose Add to list is under way (main thread). */
    private val addingToList = HashSet<String>()

    private val _dice = MutableStateFlow<DiceRoll?>(null)

    /** "Pick for me": the recipe the dice offers, or null while the dice is put away. */
    val dice: StateFlow<DiceRoll?> = _dice

    /** Said no to since the tab opened: kept when the dice is put away, so a "No" does not come straight back. */
    private var passed = emptySet<String>()

    /**
     * "Pick for me": a recipe at random from those shown (a search or "4★ & up" narrows it), never one on the list now
     * or bought for already ([RecipeDice]). Nothing changes until "Yes".
     */
    fun rollDice() {
        val offered = ui.value.library.filter { !it.onList && !it.ready }
        _dice.value = DiceRoll(RecipeDice.pick(offered.map { it.facts }, passed, c.clock(), random), passed)
    }

    /** "No": another, and not this one again. */
    fun passDice() {
        _dice.value?.key?.let { passed = passed + it }
        rollDice()
    }

    /** "Start again", once every recipe has had a "No": they can all come up again. */
    fun restartDice() {
        passed = emptySet()
        rollDice()
    }

    /** "Yes": on the list as its card's Add to list puts it (planned, with Undo), and the dice is put away. */
    fun acceptDice(row: LibraryRow) {
        _dice.value = null
        addToList(row)
    }

    fun closeDice() {
        _dice.value = null
    }

    /**
     * Step AA "Serves N" on a recipe that is on the list: the latest time it went on is rescaled (the meal and its items
     * together; bought stays bought). On the list twice, the earlier one keeps its servings: the card says "on the list
     * twice", and the list's Group by recipe has a card for each.
     */
    fun setServings(
        row: LibraryRow,
        servings: Int,
    ) = viewModelScope.launch {
        c.awaitReady()
        val use = latestOnList(row.key) ?: return@launch
        if (!c.planner.setUseServings(use.useId, servings)) messages.send(UiMessage("${row.title} doesn't say how many it serves"))
    }

    /** "Set servings" on a recipe that doesn't say: how many it serves as written. What is on the list keeps its amounts. */
    fun setRecipeServings(
        row: LibraryRow,
        servings: Int,
    ) = viewModelScope.launch {
        c.awaitReady()
        if (!c.repository.setRecipeServings(row.key, servings)) messages.send(UiMessage("${row.title} isn't saved any more"))
    }

    /**
     * Step AA "Remove from list" on a recipe's card: every time it is on the list comes off, each through
     * `removeFromList` (only what is unbought goes). One message, one Undo for all of them.
     */
    fun removeFromList(row: LibraryRow) =
        viewModelScope.launch {
            c.awaitReady()
            val uses = onListNow(row.key)
            val removed = uses.mapNotNull { c.repository.removeFromList(it.useId) }
            if (removed.isEmpty()) return@launch
            messages.send(
                UiMessage("Removed ${row.title} from the list", undo = {
                    if (removed.reversed().map { c.repository.undoRemoveFromList(it) }.any { !it }) {
                        messages.send(UiMessage("Can't undo: the shopping list has changed since"))
                    }
                }),
            )
        }

    private suspend fun onListNow(key: String) = c.repository.usesOnList().filter { it.libraryKey == key && it.onList }

    private suspend fun latestOnList(key: String) = onListNow(key).maxByOrNull { it.useId }

    /** "Edit" on a saved recipe: the review screen, saving back to the library and leaving the list alone. */
    fun editSaved(row: LibraryRow) = openSaved(row, ImportResult.LIBRARY_EDIT)

    private fun openSaved(
        row: LibraryRow,
        method: String,
    ) = viewModelScope.launch {
        val (r, stored) = c.repository.librarySource(row.recipeId) ?: return@launch
        if (stored.isEmpty()) return@launch
        val (lines, raw) = LineIdentity.reread(stored)
        val result =
            ImportResult(
                url = r.url,
                title = r.title,
                servings = r.servingsOriginal,
                locale = UnitLocale.valueOf(r.unitLocale),
                method = method,
                lines = lines,
                // An edit adds nothing, so no "already on your list?" and nothing ticked as a staple.
                preTick = method != ImportResult.LIBRARY_EDIT,
                parsedBy = runCatching { ParsedBy.valueOf(r.parsedBy) }.getOrDefault(ParsedBy.RULES),
                model = r.model,
                rawLines = raw,
                libraryKey = row.key,
                book = r.book,
                page = r.page,
            )
        reviews.send(c.importJobs.enqueueReady(ImportInput(r.url ?: "", r.title), result))
    }

    private val _detail = MutableStateFlow<RecipeDetail?>(null)

    /** The saved recipe being looked at, or null. */
    val detail: StateFlow<RecipeDetail?> = _detail

    /** Tap on a saved recipe: its ingredients. */
    fun openDetail(row: LibraryRow) =
        viewModelScope.launch {
            val (r, lines) = c.repository.librarySource(row.recipeId) ?: return@launch
            _detail.value = RecipeDetail(row, r.servingsOriginal, bySection(LineIdentity.written(lines)) { it.text })
        }

    /** Stars out of 5; the same star again takes the rating away. */
    fun rate(
        row: LibraryRow,
        stars: Int,
    ) = viewModelScope.launch { c.repository.setRating(row.key, stars.takeIf { it != row.rating }) }

    /** Cooking notes for the recipe; blank clears them. */
    fun saveNotes(
        row: LibraryRow,
        notes: String,
    ) = c.applicationScope.launch { c.repository.setCookingNotes(row.key, notes) }

    /** A photo chosen from the phone's photos for the recipe saved under [key]: the app may have been closed meanwhile. */
    fun choosePhoto(
        key: String,
        uri: Uri,
    ) = c.applicationScope.launch {
        c.awaitReady()
        if (!c.recipePhotos.pick(key, uri)) messages.send(UiMessage("Couldn't use that photo"))
    }

    /** The recipe page's own photo, for a recipe saved before photos were kept (or after one was removed). */
    fun pagePhoto(row: LibraryRow) =
        c.applicationScope.launch {
            val url = row.url ?: return@launch
            if (!c.recipePhotos.fromPage(row.key, url)) messages.send(UiMessage("Couldn't get a photo from the recipe's page"))
        }

    fun removePhoto(row: LibraryRow) = c.applicationScope.launch { c.recipePhotos.remove(row.key) }

    fun closeDetail() {
        _detail.value = null
    }

    // ---- nutrition (Stage 4A) -------------------------------------------------------------

    private val nutritionCalculator by lazy { NutritionCalculator() }

    /**
     * The open recipe's nutrition, by its key: worked out from the recipe as saved and what you said about it, and again
     * whenever either changes (a correction, "Set servings", an edit). Nothing is kept of the result, and nothing of the
     * list is read for it.
     */
    val nutrition: StateFlow<Pair<String, RecipeNutrition>?> =
        combine(
            _detail.map {
                it?.row?.key
            }.distinctUntilChanged(),
            c.repository.observeRecipeNotes(),
            c.repository.observeLibrary(),
            // What is remembered for every recipe: changed or forgotten anywhere, the open recipe is worked out again.
            c.repository.observeUsual(),
        ) { key, _, _, _ -> key }
            .mapLatest { key -> key?.let { k -> estimate(k)?.let { k to it } } }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private suspend fun estimate(key: String): RecipeNutrition? =
        c.repository.nutritionSource(key)?.let { nutritionCalculator.estimate(it.lines, it.locale, it.servings, it.edits, it.usual) }

    /** Foods in the table for what was typed into the correction's search. */
    fun searchFoods(query: String): List<Food> = NutritionReferenceLoader.default.search(query)

    fun food(id: String): Food? = NutritionReferenceLoader.default.food(id)

    /**
     * What you say about one line: for nutrition only. Neither the recipe nor the list changes.
     *
     * [said] is what the line's page showed when it was opened and what was said on it. It is read against what is kept
     * and written in one transaction ([ListRepository.changeNutrition]): if something else was said about the line
     * meanwhile, nothing is kept. What was ticked "Remember for other recipes" is kept only if the recipe is still the
     * one the page showed, the line with this correction still lets exactly that be remembered, and what is remembered
     * for the same thing is still what the page saw (or still nothing). Otherwise nothing at all is kept, the correction
     * included, and it says so.
     */
    fun correctNutrition(
        key: String,
        said: LineSaid,
    ) = c.applicationScope.launch {
        keepNutrition(key) { source ->
            val edit = said.edit
            if (source.edits.lines.firstOrNull { it.problem() == null && it.key == edit.key } != said.was) return@keepNutrition null
            if (said.remember.isNotEmpty()) {
                if (RecipeIdentity.recipeHash(source.lines, source.locale) != said.recipe) return@keepNutrition null
                val with = nutritionCalculator.estimate(source.lines, source.locale, source.servings, source.edits.with(edit), source.usual)
                val line = with.lines.firstOrNull { it.key == edit.key } ?: return@keepNutrition null
                if (said.remember.any { !nutritionCalculator.mayRemember(line, it.entry) }) return@keepNutrition null
            }
            NutritionWrite(source.edits.with(edit), said.remember)
        }
    }

    /** What one of something usually weighs, changed for every recipe; [was] is the entry the screen showed. */
    fun changeUsualWeight(
        was: UsualEntry,
        grams: String,
    ) = c.applicationScope.launch { UsualFoods.change(c, messages, was, grams) }

    /** One remembered thing forgotten: lines that say it go by the table's own rules again. Each recipe's own corrections stay. */
    fun forgetUsual(was: UsualEntry) = c.applicationScope.launch { UsualFoods.forget(c, messages, was) }

    /** Back to what the app works out by itself for that line. */
    fun clearNutrition(
        key: String,
        line: LineKey,
    ) = c.applicationScope.launch { keepNutrition(key) { NutritionWrite(it.edits.without(line)) } }

    /** How many portions it really makes ([portions] as typed), or null for what the recipe says again. */
    fun setPortionsMade(
        key: String,
        portions: String?,
    ) = c.applicationScope.launch {
        keepNutrition(key) { source ->
            val recipe = RecipeIdentity.recipeHash(source.lines, source.locale)
            NutritionWrite(source.edits.copy(portions = portions?.let { p -> PortionsEdit(recipe, p) }))
        }
    }

    /**
     * "These are fine to leave out": the lines the app left out, agreed to at once. [shown] is the list that was on the
     * screen ([RecipeNutrition.omittedToken]). If what is left out is no longer that list (a correction, an edit, a new
     * food table, something remembered since), nothing is agreed to and it says so: an agreement is only ever to what
     * was seen. Null takes the agreement back.
     */
    fun agreeOmitted(
        key: String,
        shown: String?,
    ) = c.applicationScope.launch {
        keepNutrition(key, stale = "What is left out has changed. Look again.") { source ->
            val now = nutritionCalculator.estimate(source.lines, source.locale, source.servings, source.edits, source.usual)
            if (shown != null && now.omittedToken != shown) null else NutritionWrite(source.edits.copy(agreed = shown))
        }
    }

    /**
     * One change to what is kept about a recipe's nutrition, decided from what is kept at the moment it is written, so
     * that two changes made close together are both kept. What was said about lines the recipe no longer has as they
     * were is kept, unused: an edit put back finds it again. Only past what a recipe can hold do the unused ones go,
     * oldest first.
     */
    private suspend fun keepNutrition(
        key: String,
        stale: String = UsualFoods.CHANGED,
        change: (NutritionSource) -> NutritionWrite?,
    ) {
        val kept =
            c.repository.changeNutrition(key) { source ->
                change(source)?.let { write ->
                    var next = write.edits
                    if (next.lines.size > LineEdit.MAX_LINES) {
                        val live = RecipeIdentity.keys(source.lines, source.locale).toSet()
                        val (used, unused) = next.lines.partition { it.key in live }
                        next = next.copy(lines = used + unused.takeLast((LineEdit.MAX_LINES - used.size).coerceAtLeast(0)))
                    }
                    write.copy(edits = next)
                }
            }
        when (kept) {
            NutritionKept.KEPT -> Unit
            NutritionKept.STALE -> messages.send(UiMessage(stale))
            NutritionKept.REFUSED -> messages.send(UiMessage("Couldn't keep that"))
        }
    }

    /** The recipe's own actions, shared with the Shopping tab's recipe view ([UseActions]). */
    private val useActions by lazy { UseActions(c, viewModelScope, messages, reviews) }

    /** The recipe on the list whose ingredients are open, or null. */
    val useDetail: StateFlow<UseDetail?> get() = useActions.detail

    fun openUse(use: UseSummary) = useActions.open(use)

    fun remove(use: UseSummary) = useActions.remove(use)

    fun edit(use: UseSummary) = useActions.edit(use)

    fun closeUse() = useActions.closeDetail()

    private val _collectionEditor = MutableStateFlow<CollectionEditor?>(null)

    /** The collection being made or changed, or null. */
    val collectionEditor: StateFlow<CollectionEditor?> = _collectionEditor

    /** Main thread only. */
    private var savingCollection = false

    /** "New collection", with [first] in it when made from a recipe's page. */
    fun newCollection(first: LibraryRow? = null) =
        viewModelScope.launch {
            openEditor(CollectionEditor(null, chosen = first?.let { mapOf(it.key to true) }.orEmpty()))
        }

    fun editCollection(id: Long) =
        viewModelScope.launch {
            val g = c.repository.observeCollections().first().firstOrNull { it.id == id } ?: return@launch
            openEditor(CollectionEditor(id, g.name, g.ingredients.orEmpty(), g.chosen))
        }

    private suspend fun openEditor(e: CollectionEditor) {
        val lib = c.repository.observeLibrary().first()
        val lines = withContext(Dispatchers.Default) { indexFor(lib) }.associate { it.id to it.ingredients }
        val terms = CollectionRule.terms(e.ingredients)
        val recipes =
            lib.map { EditorRecipe(it.key, it.title, lines[it.recipeId].orEmpty()) }
                .sortedWith(
                    compareByDescending<EditorRecipe> { e.chosen[it.key] ?: (CollectionRule.match(it.ingredients, terms) != null) }
                        .thenBy { it.title.lowercase() }.thenBy { it.key },
                )
        val taken = c.repository.observeCollections().first().filter { it.id != e.id }.map { it.name }
        _collectionEditor.value = e.copy(recipes = recipes, taken = taken)
    }

    fun closeCollectionEditor() {
        _collectionEditor.value = null
    }

    fun saveCollection(
        name: String,
        ingredients: String,
        chosen: Map<String, Boolean>,
    ) = viewModelScope.launch {
        val e = _collectionEditor.value ?: return@launch
        // A second tap on Save while the first is written: its name would then be taken, by itself.
        if (savingCollection) return@launch
        savingCollection = true
        try {
            if (c.repository.saveCollection(e.id, name, ingredients, chosen) == null) {
                messages.send(UiMessage("Couldn't save $name"))
            } else {
                closeCollectionEditor()
            }
        } finally {
            savingCollection = false
        }
    }

    /** The collection open in the form goes; its recipes stay saved. */
    fun deleteCollection() =
        viewModelScope.launch {
            val id = _collectionEditor.value?.id ?: return@launch
            closeCollectionEditor()
            val was = c.repository.observeCollections().first().firstOrNull { it.id == id } ?: return@launch
            c.repository.deleteCollection(id)
            messages.send(
                UiMessage("Deleted ${was.name}. Its recipes are still saved", undo = {
                    if (!c.repository.restoreCollection(was)) messages.send(UiMessage("Can't undo: ${was.name} is the name of another now"))
                }),
            )
        }

    /** On a recipe's page: into a collection or out of it. As its ingredients would have it anyway, nothing is remembered. */
    fun putInCollection(
        row: LibraryRow,
        collection: CollectionRow,
        isIn: Boolean,
    ) = viewModelScope.launch {
        c.repository.setInCollection(collection.id, row.key, isIn.takeIf { it != row.key in collection.byRule })
    }

    /** "Mark ready to cook": what it needs is in, however it got there. Finishing a shop does it for what was bought. */
    fun markReady(row: LibraryRow) =
        viewModelScope.launch {
            c.awaitReady()
            if (!c.repository.markReady(row.key)) return@launch
            messages.send(UiMessage("${row.title} is ready to cook", undo = { c.repository.unmarkReady(row.key) }))
        }

    /** What the last "Mark as cooked" changed, and on which recipe, for the cooking view's own Undo (main thread). */
    private var cooked: Pair<String, BeforeCooked>? = null

    /** "Mark as cooked": the recipe is no longer ready to cook. [say] false in the cooking view, which covers the message: it says so itself. */
    fun markCooked(
        row: LibraryRow,
        say: Boolean = true,
    ) = viewModelScope.launch {
        c.awaitReady()
        // Null at the second of two taps: the first one's Undo stands.
        val before = c.repository.markCooked(row.key) ?: return@launch
        cooked = row.key to before
        if (say) messages.send(UiMessage("Cooked ${row.title}", undo = { c.repository.undoCooked(row.key, before) }))
    }

    /** Undo of [markCooked] in the cooking view. */
    fun undoCooked(row: LibraryRow) =
        viewModelScope.launch {
            val (key, before) = cooked ?: return@launch
            if (key == row.key) c.repository.undoCooked(key, before)
            cooked = null
        }

    /** "Log meal" on a recipe's page or its cooking view: the review's own doing, and what it says afterwards. */
    val logging = com.robert4lyf.hypershop.ui.meals.MealLogging(c) { messages.send(it) }

    /** "Put in the freezer" on a recipe's page or its cooking view. */
    fun putInFreezer(
        row: LibraryRow,
        portions: Int,
        frozenOn: LocalDate,
        from: CookedBatch? = null,
    ) = viewModelScope.launch { messages.send(c.putInFreezer(row.title, portions, frozenOn, row.key, from) { messages.send(it) }) }

    /** "Delete recipe" (what's on the list stays); Undo brings it back. */
    fun removeFromLibrary(row: LibraryRow) =
        viewModelScope.launch {
            // Null: deleted already (a second tap), and the first message's Undo is the one that works.
            val removed = c.repository.removeFromLibrary(row.key) ?: return@launch
            messages.send(UiMessage("Deleted ${row.title}", undo = { c.repository.restoreToLibrary(removed) }))
        }

    private val messages = Channel<UiMessage>(Channel.BUFFERED)

    /** The message the screen took last: an add joins the previous one's message only while that is still the latest. */
    @Volatile private var lastShown: UiMessage? = null
    val events: Flow<UiMessage> = messages.receiveAsFlow().onEach { lastShown = it }

    private val reviews = Channel<Long>(Channel.BUFFERED)

    /** Job ids to open on the review screen. */
    val openReview: Flow<Long> = reviews.receiveAsFlow()

    /** The pencil on a card: the recipe everywhere it shows, or "Added by hand" itself. */
    fun rename(
        use: UseSummary,
        title: String,
    ) = useActions.rename(use, title)

    /** "Rename" on a saved recipe, and any copy of it on the list. */
    fun renameSaved(
        row: LibraryRow,
        title: String,
    ) = viewModelScope.launch { c.repository.renameLibrary(row.key, title) }

    private val newRecipe = NewRecipe(c)

    /** "+ › Photo of a recipe". */
    fun addPhoto(
        uri: Uri,
        book: String = "",
        page: String = "",
    ) = viewModelScope.launch {
        val job = newRecipe.photo(uri, book, page)
        if (job == null) messages.send(UiMessage("Couldn't open that photo")) else reviews.send(job)
    }

    /** "+ › Paste a link": the review screen opens when it is ready. */
    fun addLink(text: String) = newRecipe.link(text)

    /** "+ › Type it in". */
    fun addManual(
        title: String,
        servings: Int?,
        ingredients: String,
    ) = viewModelScope.launch { newRecipe.manual(title, servings, ingredients)?.let { reviews.send(it) } }
}

/** How long after an add its card may still show "Add to list": taps in that time are the same tap. */
private const val ADD_GUARD_MS = 800L

/** How many recipes "Goes well with" names on a page, and under a card, where they push the rest down. */
private const val PAGE_SUGGESTIONS = 3
private const val CARD_SUGGESTIONS = 2
