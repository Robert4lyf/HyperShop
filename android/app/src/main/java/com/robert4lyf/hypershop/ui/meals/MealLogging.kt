package com.robert4lyf.hypershop.ui.meals

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.NewBatch
import com.robert4lyf.hypershop.data.LogRequest
import com.robert4lyf.hypershop.data.LogResult
import com.robert4lyf.hypershop.data.MealPreview
import com.robert4lyf.hypershop.data.MealSource
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.ui.common.UiMessage
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** What a review is of: a saved recipe's portion, a portion of a freezer line, or something else by name. */
sealed interface LogTarget {
    /** [cookingFor]: how many it is being cooked for, when the screen it is logged from says. */
    data class Recipe(
        val libraryKey: String,
        val cookingFor: Int? = null,
    ) : LogTarget

    data class Frozen(
        val freezerId: Long,
    ) : LogTarget

    data object Other : LogTarget

    fun encode(): String =
        when (this) {
            is Recipe -> "r${cookingFor ?: ""}:$libraryKey"
            is Frozen -> "f:$freezerId"
            Other -> "o"
        }

    companion object {
        fun decode(text: String?): LogTarget? =
            when {
                text == null -> null
                text == "o" -> Other
                text.startsWith("f:") -> text.drop(2).toLongOrNull()?.let(::Frozen)
                text.startsWith("r") && ':' in text -> {
                    val (people, key) = text.drop(1).split(':', limit = 2)
                    Recipe(key, people.toIntOrNull())
                }
                else -> null
            }
    }
}

/**
 * The "Log meal" review that is open, if one is: what it is of, and the id its meal will have. The id is made once,
 * when the review opens, and kept with it across a rotation and a restart: however often "Log" then reaches the
 * database, it is one meal. Opening the review again is another id, and another meal.
 */
@Stable
class LogMealState internal constructor(
    target: String?,
    id: String?,
) {
    var target by mutableStateOf(target)
        private set
    var id by mutableStateOf(id)
        private set

    val open: LogTarget? get() = LogTarget.decode(target)

    fun open(t: LogTarget) {
        id = UUID.randomUUID().toString()
        target = t.encode()
    }

    fun close() {
        target = null
        id = null
    }

    companion object {
        val Saver: Saver<LogMealState, Any> =
            Saver(save = { listOf(it.target.orEmpty(), it.id.orEmpty()) }, restore = { v ->
                val (t, i) = (v as List<*>).map { (it as String).ifEmpty { null } }
                LogMealState(t, i)
            })
    }
}

@Composable
fun rememberLogMeal(): LogMealState = rememberSaveable(saver = LogMealState.Saver) { LogMealState(null, null) }

/**
 * What a "Log meal" review needs from the app: what would be logged, the clock on the wall, and the logging itself; and
 * for a recipe's batch, its other two doings, each with the recipe's name to say it by.
 */
class MealActions(
    val preview: suspend (MealSource) -> MealPreview? = { null },
    val log: (LogRequest) -> Unit = {},
    val now: () -> EatenAt = { EatenAt.at(System.currentTimeMillis(), ZoneId.systemDefault()) },
    val zone: () -> ZoneId = { ZoneId.systemDefault() },
    /** Another batch after the one shown, with no meal logged. */
    val startBatch: (String, CookedBatch, NewBatch) -> Unit = { _, _, _ -> },
    /** How many are left of the batch shown, put right. */
    val setLeft: (String, CookedBatch, Exact) -> Unit = { _, _, _ -> },
) {
    val today: LocalDate get() = now().date
}

/**
 * Logging a meal from any screen, and what to say about it. A view model holds one, with its own way to [say] things.
 * The write is the app's, not the screen's: a review closed or a screen left behind does not stop it.
 */
class MealLogging(
    private val c: AppContainer,
    private val say: suspend (UiMessage) -> Unit,
) {
    val actions =
        MealActions(
            preview = {
                c.awaitReady()
                c.meals.preview(it)
            },
            log = { request -> c.applicationScope.launch { log(request) } },
            now = { c.now() },
            zone = { ZoneId.systemDefault() },
            startBatch = { name, was, new -> c.applicationScope.launch { startBatch(name, was, new) } },
            setLeft = { name, shown, left -> c.applicationScope.launch { setLeft(name, shown, left) } },
        )

    private suspend fun startBatch(
        name: String,
        was: CookedBatch,
        new: NewBatch,
    ) {
        c.awaitReady()
        val begun = c.batches.start(was.libraryKey, was, new) ?: return say(UiMessage(MealLogText.CHANGED))
        say(
            UiMessage(
                MealLogText.batch(name, begun),
                undo = { if (!c.batches.undoStart(begun)) say(UiMessage(MealLogText.CHANGED)) },
            ),
        )
    }

    private suspend fun setLeft(
        name: String,
        shown: CookedBatch,
        left: Exact,
    ) {
        c.awaitReady()
        val now = c.batches.setLeft(shown, left) ?: return say(UiMessage(MealLogText.CHANGED))
        say(
            UiMessage(
                MealLogText.batch(name, now),
                undo = { if (c.batches.setLeft(now, shown.left) == null) say(UiMessage(MealLogText.CHANGED)) },
            ),
        )
    }

    /** One meal, or none and why. A request already answered ([LogResult.Already]) says nothing twice. */
    suspend fun log(request: LogRequest): LogResult {
        c.awaitReady()
        val result = c.meals.log(request)
        when (result) {
            is LogResult.Logged ->
                say(
                    UiMessage(
                        MealLogText.logged(result.meal, result.takenOut, result.cooked),
                        // Whole, or nothing and why: an Undo that could only half undo does neither half.
                        undo = { MealLogText.notUndone(c.meals.undo(result))?.let { say(UiMessage(it)) } },
                    ),
                )
            LogResult.Already -> Unit
            LogResult.Stale -> say(UiMessage(MealLogText.CHANGED))
            LogResult.Refused -> say(UiMessage("Couldn't log that"))
        }
        return result
    }
}
