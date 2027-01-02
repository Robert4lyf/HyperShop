package com.robert4lyf.hypershop.ui.meals

import com.robert4lyf.hypershop.core.nutrition.BatchPortions
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.core.nutrition.Coverage
import com.robert4lyf.hypershop.core.nutrition.DayFigure
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.FigureSource
import com.robert4lyf.hypershop.core.nutrition.MealKind
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.NoFigures
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.PortionCount
import com.robert4lyf.hypershop.data.LoggedMeal
import com.robert4lyf.hypershop.data.UndoResult
import com.robert4lyf.hypershop.ui.recipes.NutritionText
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the meal log says. Numbers are rounded here, for reading, and nowhere before. */
internal object MealLogText {
    const val LOG_MEAL = "Log meal"
    const val NOT_KNOWN = "Nutrition not known"
    const val CHANGED = "That has changed since. Look again."

    /** Under a day and time that have not happened: nothing is eaten at a time still to come. */
    const val TO_COME = "That time hasn't come yet."

    /** On a logged frozen portion whose figures are the recipe's of the day it was logged: never read as the batch's. */
    const val FROZEN_BY_RECIPE = "From the freezer · by the recipe as it was when logged, not the batch's own figures"

    /** Under the tick that values a batch by today's recipe: what the figures then are, and are not. */
    const val RECIPE_NOT_BATCH = "An estimate from the recipe as it is today. Not what this batch held."

    /** One line under the day's figures, only when one of them is short: what "partial" and "not known" mean here. */
    const val SHORT = "Partial or not known: a logged meal has no figure for it, or an unfinished one."

    private val NAMES =
        listOf(
            Nutrient.ENERGY to "Energy",
            Nutrient.PROTEIN to "Protein",
            Nutrient.CARBOHYDRATE to "Carbohydrate",
            Nutrient.FAT to "Fat",
            Nutrient.FIBRE to "Fibre",
        )

    private fun amount(
        n: Nutrient,
        e: Exact,
    ) = if (n == Nutrient.ENERGY) NutritionText.kcal(e) else NutritionText.grams(e)

    /**
     * What [portions] of [s] come to, as a recipe's card would say it: "About 476 kcal · 37 g protein", "Partial
     * estimate: …", "Estimated so far: …"; what was typed, plainly; or that nothing is known, and why where there is a why.
     */
    fun figures(
        s: MealSnapshot,
        portions: Exact,
    ): String {
        if (!s.any) {
            return when (s.unknown) {
                NoFigures.NO_PORTIONS -> "$NOT_KNOWN: the recipe's portions aren't set"
                NoFigures.OLD_BATCH -> "$NOT_KNOWN: frozen before figures were kept"
                NoFigures.NOT_A_RECIPE, null -> NOT_KNOWN
            }
        }
        val energy = s[Nutrient.ENERGY]
        val protein = s[Nutrient.PROTEIN]
        val shown =
            listOf(
                when {
                    energy.value == null -> "energy not known"
                    energy.trace -> "a trace of energy"
                    else -> NutritionText.kcal(energy.value!! * portions)
                },
                when {
                    protein.value == null -> "protein not known"
                    protein.trace -> "a trace of protein"
                    else -> "${NutritionText.grams(protein.value!! * portions)} protein"
                },
            ).joinToString(" · ")
        // What you typed is what you typed: not an estimate of anything.
        if (s.source == FigureSource.TYPED) return shown
        return when (minOf(energy.coverage, protein.coverage)) {
            Coverage.NONE, Coverage.PARTIAL -> "Partial estimate: $shown"
            Coverage.SO_FAR -> "Estimated so far: $shown"
            Coverage.COMPLETE -> "About $shown"
        }
    }

    /** "1½ portions · About 714 kcal · 55 g protein", under a meal's name. */
    fun line(meal: LoggedMeal): String = "${PortionCount.portions(meal.portions)} · ${figures(meal.snapshot, meal.portions)}"

    /** Where a meal's figures are from, when that is worth a word: the freezer. */
    fun from(meal: LoggedMeal): String? =
        when {
            meal.kind != MealKind.FROZEN -> null
            meal.snapshot.source == FigureSource.RECIPE -> FROZEN_BY_RECIPE
            else -> "From the freezer"
        }

    /** "Logged 1½ portions of Chilli", and what that leaves of its batch: " · 2½ of 4 left". */
    fun logged(
        meal: LoggedMeal,
        takenOut: Int = 0,
        batch: CookedBatch? = null,
    ): String =
        "Logged ${PortionCount.portions(meal.portions)} of ${meal.name}" +
            (if (takenOut > 0) " · $takenOut out of the freezer" else "") + batch?.let { " · ${BatchPortions.label(it)}" }.orEmpty()

    /** "Chilli · 2 of 4 left". */
    fun batch(
        name: String,
        b: CookedBatch,
    ): String = "$name · ${BatchPortions.label(b)}"

    /** One nutrient of a day's logged meals: its name, what is known of it, and whether that is short. */
    data class DayLine(
        val name: String,
        val value: String,
        val short: Boolean,
    )

    /**
     * A day's five figures. Of what was logged, and said so by the card's heading: never a total for the day. A
     * nutrient no logged meal has a figure for is "Not known", never 0; one with a meal missing or unfinished says so.
     */
    fun day(totals: Map<Nutrient, DayFigure>): List<DayLine> =
        NAMES.map { (n, name) ->
            val f = totals.getValue(n)
            when {
                f.notKnown -> DayLine(name, "Not known", short = true)
                f.traceOnly -> DayLine(name, if (f.incomplete) "A trace, partial" else "A trace", f.incomplete)
                else -> DayLine(name, amount(n, f.amount) + if (f.incomplete) ", partial" else "", f.incomplete)
            }
        }

    fun meals(n: Int) = if (n == 1) "1 meal" else "$n meals"

    /** Why an Undo of a logged or a deleted meal did nothing, where there is something to say. Undone, or undone already: nothing. */
    fun notUndone(result: UndoResult): String? =
        when (result) {
            UndoResult.UNDONE, UndoResult.ALREADY -> null
            UndoResult.CHANGED -> "Not undone: the meal was changed since"
            UndoResult.FREEZER_CHANGED -> "Not undone: that freezer line has changed"
            UndoResult.BATCH_CHANGED -> "Not undone: that batch has changed"
            UndoResult.NO_ROOM -> "Not undone: no room on that freezer line"
            UndoResult.NONE_LEFT -> "Not undone: not enough left in that batch"
            UndoResult.RESTORED -> "Not undone: a backup was restored since"
        }

    /**
     * "13:05"; and on the night the clocks go back, where that wall time came twice, which of the two: "01:30 (UTC+1)",
     * "01:30 (UTC)".
     */
    fun time(
        at: EatenAt,
        zone: java.time.ZoneId,
    ): String {
        val twice = zone.rules.getValidOffsets(java.time.LocalDateTime.of(at.date, at.time)).size > 1
        return if (twice) "${time(at)} (${offset(at.offsetSeconds)})" else time(at)
    }

    private fun offset(seconds: Int): String {
        if (seconds == 0) return "UTC"
        val sign = if (seconds < 0) "−" else "+"
        val minutes = kotlin.math.abs(seconds) / 60
        return "UTC$sign${minutes / 60}" + if (minutes % 60 != 0) ":%02d".format(minutes % 60) else ""
    }

    fun time(at: EatenAt): String = String.format(Locale.UK, "%02d:%02d", at.minute / 60, at.minute % 60)

    fun time(minute: Int): String = String.format(Locale.UK, "%02d:%02d", minute / 60, minute % 60)

    /** "Today", "Yesterday", else "Wed 30 Dec" (with its year when that is not this one). */
    fun day(
        day: LocalDate,
        today: LocalDate,
    ): String =
        when (day) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> date(day, today)
        }

    fun date(
        day: LocalDate,
        today: LocalDate,
    ): String = DateTimeFormatter.ofPattern(if (day.year == today.year) "EEE d MMM" else "EEE d MMM yyyy", Locale.UK).format(day)
}
