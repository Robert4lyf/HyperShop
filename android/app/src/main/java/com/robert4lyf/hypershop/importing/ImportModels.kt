package com.robert4lyf.hypershop.importing

import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.UnitLocale
import kotlinx.serialization.Serializable

/** DISCARDING: cancelled on review, with "Undo" still showing; not on the ready card, and DONE once Undo has passed. */
enum class JobState { QUEUED, RUNNING, READY, FAILED, DONE, DISCARDING }

/** Why an import could not produce lines; each has its own message and a way out. */
enum class ImportError { BLOCKED, NOT_HTML, TOO_LARGE, HTTP, OFFLINE, NO_RECIPE, NOT_A_RECIPE, PHOTO_NEEDS_KEY }

/** What an import produced, kept in `ImportJob.resultJson` until it is reviewed. */
@Serializable
data class ImportResult(
    val url: String?,
    val title: String?,
    val servings: Int?,
    val locale: UnitLocale,
    val method: String,
    val lines: List<ParsedIngredient> = emptyList(),
    val parsedBy: ParsedBy = ParsedBy.RULES,
    val model: String? = null,
    /** Parsed by rules because Claude was not called (offline, no key, background, failed). */
    val claudePending: Boolean = false,
    /** Raw lines (or page text lines) for "Retry with Claude" and "Select lines manually". */
    val rawLines: List<String> = emptyList(),
    val pageText: String? = null,
    val sourceUrls: List<String> = emptyList(),
    val error: ImportError? = null,
    val claudeNote: String? = null,
    /** False for an edit and the library: nothing pre-ticked, no "add again?". */
    val preTick: Boolean = true,
    /** The servings the review opens at, when not [servings] (the recipe's own). */
    val targetServings: Int? = null,
    /** Claude was already called for this import (and failed or refused); don't call it again on open. */
    val claudeTried: Boolean = false,
    /** The rule parser read every line without doubt, so Claude was not asked (the hybrid gate). */
    val claudeSkipped: Boolean = false,
    /** "Ask Claude" on the review: call it whatever the gate says. */
    val askClaude: Boolean = false,
    /** "Edit" on the Recipes tab: the use this review replaces when saved. */
    val editsUse: Long? = null,
    /** With [editsUse]: the indices of [lines] that were marked in stock. */
    val inStockLines: List<Int> = emptyList(),
    /** A photo of a recipe ([PhotoStore]) for Claude to read, until it has been read. */
    val photo: String? = null,
    /** The recipe-library entry this is a copy of (an edit, or "Add to list" from the library). */
    val libraryKey: String? = null,
    /** The rows marked in stock on the review (merge keys), so reopening it shows the same decisions. */
    val inStockKeys: List<String> = emptyList(),
    /** [inStockKeys] was saved: an empty list then means nothing in stock, not "not decided yet". */
    val decisionsSaved: Boolean = false,
    /** Every row the review had when [inStockKeys] was saved: one that isn't here has not been decided yet. */
    val decidedKeys: List<String> = emptyList(),
    /** The lines of the rows put "At home" by hand: they stay so when Claude's reading gives the row another key. */
    val atHomeLines: List<LineOrigin> = emptyList(),
    /** "Just this time" aisle moves made on the review, by merge key. */
    val aisleMoves: Map<String, AisleCode> = emptyMap(),
    /** A cookbook recipe's book and page, as typed (photo or typed in; editable on review). */
    val book: String? = null,
    val page: String? = null,
    /** Which recipe line each of [lines] is ([LineIdentity]); empty until the review first changes the lines. */
    val origins: List<LineOrigin> = emptyList(),
    /** Lines corrected or removed on the review, by origin: they stand over a later "Ask Claude". */
    val corrections: List<LineCorrection> = emptyList(),
    /** The recipe page's own photo, offered to the library entry when the recipe is saved ([RecipePhotos]). */
    val imageUrl: String? = null,
    /** How the recipe is made, as its page gave it (a step a line, headings as "Heading:"): kept with the library entry when saved. */
    val steps: List<String> = emptyList(),
    /** How many recipes the page holds: this is the first of them, and the review says so. */
    val recipesOnPage: Int = 1,
    /**
     * An answer from Claude saved while [corrections] stood or a row was at home by hand ([atHomeLines]): the lines it
     * was asked about, to lay the corrections over it on opening and to tell which of its lines the ones at home became.
     */
    val claudeBefore: ReviewLines? = null,
    /** Where the page was found, when a redirect took [url] there. */
    val pageUrl: String? = null,
    /** Lines with an amount that Claude's reading has nothing for ([LineIdentity.leftOut]): said on the review. */
    val leftOut: List<String> = emptyList(),
    /** Something was changed on the review: leaving an edit asks first, also when it is opened again after the app was closed. */
    val edited: Boolean = false,
) {
    /** "Added by hand" opened for editing: no recipe, no book, saved back as hand-added items. */
    val byHand: Boolean get() = method == BY_HAND

    /**
     * An edit, or "Add" from the library: a review of something already kept, not an
     * import. Leaving it drops it; it is never "ready to review" afterwards.
     */
    val throwaway: Boolean get() = editsUse != null || method == LIBRARY || method == LIBRARY_EDIT

    /** "Edit" on a saved recipe: saving changes the library's copy, not the list. */
    val savesToLibrary: Boolean get() = method == LIBRARY_EDIT

    companion object {
        const val BY_HAND = "BY_HAND"
        const val LIBRARY = "LIBRARY"
        const val LIBRARY_EDIT = "LIBRARY_EDIT"
    }
}
