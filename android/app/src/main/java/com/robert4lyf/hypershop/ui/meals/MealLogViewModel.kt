package com.robert4lyf.hypershop.ui.meals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.robert4lyf.hypershop.core.nutrition.BatchPortions
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.core.nutrition.DayFigure
import com.robert4lyf.hypershop.core.nutrition.DayLog
import com.robert4lyf.hypershop.core.nutrition.LoggedPortions
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.data.LoggedMeal
import com.robert4lyf.hypershop.data.MealEdit
import com.robert4lyf.hypershop.data.current
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.freezer.frozenLine
import com.robert4lyf.hypershop.ui.freezer.portions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Something that can be logged, as the picker offers it. */
data class MealPick(
    val title: String,
    val sub: String?,
    val target: LogTarget,
)

data class MealLogUi(
    val loaded: Boolean = false,
    val day: LocalDate = LocalDate.EPOCH,
    val today: LocalDate = LocalDate.EPOCH,
    /** The day's meals, earliest first. */
    val meals: List<LoggedMeal> = emptyList(),
    /** Each nutrient over [meals]; only read when there are some. */
    val totals: Map<Nutrient, DayFigure> = emptyMap(),
    /** This week's planned meals, a recipe once. */
    val week: List<MealPick> = emptyList(),
    val frozen: List<MealPick> = emptyList(),
    /** Every saved recipe, the latest put on the list first. */
    val saved: List<MealPick> = emptyList(),
    /** Every batch cooked of a saved recipe, by its id: how much more a meal logged from one could be. */
    val batches: Map<String, CookedBatch> = emptyMap(),
)

/**
 * The meal log: one day of what was logged as eaten, and the ways to log more. It reads the plan, the freezer and the
 * saved recipes only to offer them; logging one changes none of them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MealLogViewModel(
    private val c: AppContainer,
) : ViewModel() {
    val today: LocalDate get() = c.today()

    private val day = MutableStateFlow(c.today())

    private val messages = Channel<UiMessage>(Channel.BUFFERED)
    val events: Flow<UiMessage> = messages.receiveAsFlow()

    val logging = MealLogging(c) { messages.send(it) }

    /** This week's meals, read again whenever the list moves (a meal planned by "Add to list" moves it). */
    private val week: Flow<List<MealPick>> =
        c.repository.observe().map { thisWeek() }.onStart { emit(thisWeek()) }

    private suspend fun thisWeek(): List<MealPick> =
        c.planner.week(c.planner.currentWeek())
            .filter { it.saved }
            .distinctBy { it.libraryKey }
            .map { MealPick(it.title, null, LogTarget.Recipe(it.libraryKey)) }

    val ui: StateFlow<MealLogUi> =
        day.flatMapLatest { d ->
            combine(
                c.meals.observe(d.toEpochDay()),
                week,
                c.repository.observeFreezer(),
                c.repository.observeLibrary(),
                c.batches.observe(),
            ) { meals, week, frozen, saved, batches ->
                val today = c.today()
                val left = batches.current()
                val sub = { key: String -> left[key]?.let(BatchPortions::label) }
                MealLogUi(
                    loaded = true,
                    day = d,
                    today = today,
                    meals = meals,
                    totals = DayLog.totals(meals.map { LoggedPortions(it.snapshot, it.portions) }),
                    week = week.map { it.copy(sub = (it.target as? LogTarget.Recipe)?.let { r -> sub(r.libraryKey) }) },
                    frozen =
                        frozen.map {
                            MealPick(
                                it.name,
                                "${portions(it.portions)} · ${frozenLine(it.frozenOn, today)}",
                                LogTarget.Frozen(it.id),
                            )
                        },
                    saved = saved.sortedByDescending { it.lastAddedAt }.map { MealPick(it.title, sub(it.key), LogTarget.Recipe(it.key)) },
                    batches = batches.associateBy { it.id },
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MealLogUi())

    /** Another day: any day up to today. */
    fun show(d: LocalDate) {
        day.value = minOf(d, c.today())
    }

    /** A change to a meal as the screen shows it. Changed or deleted meanwhile, nothing is written and it says so. */
    fun edit(
        meal: LoggedMeal,
        change: MealEdit,
    ) = c.applicationScope.launch {
        c.awaitReady()
        if (c.meals.edit(meal.id, meal.version, change) == null) messages.send(UiMessage(MealLogText.CHANGED))
    }

    /** A meal's page was closed under it because the meal changed elsewhere: say so, once. */
    fun changed() = viewModelScope.launch { messages.send(UiMessage(MealLogText.CHANGED)) }

    /** Off the log, with Undo. */
    fun delete(meal: LoggedMeal) =
        c.applicationScope.launch {
            c.awaitReady()
            val gone = c.meals.delete(meal.id, meal.version)
            if (gone == null) {
                messages.send(UiMessage(MealLogText.CHANGED))
            } else {
                messages.send(
                    UiMessage(
                        "Deleted ${meal.name} from the log",
                        undo = { MealLogText.notUndone(c.meals.restore(gone))?.let { messages.send(UiMessage(it)) } },
                    ),
                )
            }
        }
}
