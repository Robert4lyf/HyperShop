package com.robert4lyf.hypershop.data

import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.NewBatch

/**
 * [source] as the review would ask for it: a recipe with no batch yet begins one, of as many as the review offers, or
 * of four typed where it has to ask.
 */
internal suspend fun MealLog.asReviewed(source: MealSource): MealSource {
    if (source !is MealSource.Recipe || source.starts != null) return source
    val shown = preview(source) ?: return source
    return if (shown.cooked != null) source else source.copy(starts = NewBatch(shown.makes ?: Exact.of(4)))
}
