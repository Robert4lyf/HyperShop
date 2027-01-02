package com.robert4lyf.hypershop.ui.freezer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.data.UndoResult
import com.robert4lyf.hypershop.data.current
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.meals.MealLogText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** One line of the freezer: portions of one thing, frozen on one day. */
data class FrozenRow(
    val id: Long,
    val name: String,
    val portions: Int,
    val frozenOn: LocalDate,
    /** A saved recipe's: it has the recipe's name and photo. */
    val fromRecipe: Boolean = false,
    val photo: String? = null,
)

data class FreezerUi(
    val loaded: Boolean = false,
    /** Frozen longest ago first. */
    val food: List<FrozenRow> = emptyList(),
    /** Saved recipes' titles, offered as a name is typed. */
    val saved: List<String> = emptyList(),
    /** The batch there is of a saved recipe, by [batchName] of its title. */
    val batches: Map<String, CookedBatch> = emptyMap(),
)

/** What is in the freezer. Its own list: nothing here is on the shopping list, or counts as in stock for it. */
class FreezerViewModel(
    private val c: AppContainer,
) : ViewModel() {
    val today: LocalDate get() = c.today()

    val ui: StateFlow<FreezerUi> =
        combine(
            c.repository.observeFreezer(),
            c.repository.observeLibrary(),
            c.recipePhotos.paths(),
            c.batches.observe().map { it.current() },
        ) { food, lib, photos, batches ->
            FreezerUi(
                loaded = true,
                food =
                    food.map {
                        val photo = it.libraryKey?.let { key -> photos[key] }
                        FrozenRow(it.id, it.name, it.portions, it.frozenOn, it.libraryKey != null, photo)
                    },
                saved = lib.map { it.title }.distinct().sortedBy { it.lowercase() },
                // As [put] reads a name: of two saved under one title, the one saved last.
                batches =
                    lib.sortedBy { it.lastAddedAt }.associate { batchName(it.title) to batches[it.key] }
                        .mapNotNull { (name, b) -> b?.let { name to it } }.toMap(),
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FreezerUi())

    /** Into the freezer. A saved recipe's title, typed or picked, is that recipe. */
    fun put(
        name: String,
        portions: Int,
        frozenOn: LocalDate,
        from: CookedBatch? = null,
    ) = viewModelScope.launch {
        c.awaitReady()
        val saved = c.repository.observeLibrary().first()
        // Two saved under one title: the one saved last.
        val recipe = saved.filter { it.title.equals(name, ignoreCase = true) }.maxByOrNull { it.lastAddedAt }
        messages.send(c.putInFreezer(recipe?.title ?: name, portions, frozenOn, recipe?.key, from) { messages.send(it) })
    }

    /** "− N portions +"; the last one out takes the line with it, with Undo. */
    fun setPortions(
        row: FrozenRow,
        portions: Int,
    ) = take(row, portions, "Took out the last of ${row.name}")

    fun remove(row: FrozenRow) = take(row, 0, "Removed ${row.name} from the freezer")

    private fun take(
        row: FrozenRow,
        left: Int,
        said: String,
    ) = viewModelScope.launch {
        c.awaitReady()
        val was = c.repository.setPortions(row.id, left) ?: return@launch
        if (left < 1) messages.send(UiMessage(said, undo = { sayNotUndone(c.repository.restoreFrozen(was)) { messages.send(it) } }))
    }

    fun edit(
        row: FrozenRow,
        name: String,
        portions: Int,
        frozenOn: LocalDate,
    ) = viewModelScope.launch {
        c.awaitReady()
        if (!c.repository.editFrozen(row.id, name, portions, frozenOn)) messages.send(UiMessage("Couldn't change ${row.name}"))
    }

    private val messages = Channel<UiMessage>(Channel.BUFFERED)
    val events: Flow<UiMessage> = messages.receiveAsFlow()

    /** "Log meal" on a line: a portion of that batch eaten. Taking a portion out with the stepper logs nothing. */
    val logging = com.robert4lyf.hypershop.ui.meals.MealLogging(c) { messages.send(it) }
}

/** Portions into the freezer from any screen, out of the batch [from] if they come from one, and what to say about it, with Undo. */
internal suspend fun AppContainer.putInFreezer(
    name: String,
    portions: Int,
    frozenOn: LocalDate,
    libraryKey: String?,
    from: CookedBatch?,
    say: suspend (UiMessage) -> Unit,
): UiMessage {
    awaitReady()
    val done = "${portions(portions)} of $name in the freezer"
    val not = UiMessage("Couldn't put $name in the freezer")
    if (from != null) {
        if (from.libraryKey != libraryKey) return not
        val moved = batches.freeze(from, name, portions, frozenOn) ?: return not
        return UiMessage(done, undo = { sayNotUndone(batches.takeBack(moved), say) })
    }
    val epoch = repository.listEpoch()
    val id = repository.putInFreezer(name, portions, frozenOn, libraryKey) ?: return not
    return UiMessage(done, undo = { sayNotUndone(repository.takeBackFrozen(id, portions, epoch), say) })
}

/** An Undo that did nothing says why. */
private suspend fun sayNotUndone(
    result: UndoResult,
    say: suspend (UiMessage) -> Unit,
) {
    MealLogText.notUndone(result)?.let { say(UiMessage(it)) }
}
