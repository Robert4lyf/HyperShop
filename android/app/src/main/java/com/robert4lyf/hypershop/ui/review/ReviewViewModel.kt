package com.robert4lyf.hypershop.ui.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.robert4lyf.hypershop.core.catalog.CatalogEntry
import com.robert4lyf.hypershop.core.merge.ApplyResult
import com.robert4lyf.hypershop.core.merge.Display
import com.robert4lyf.hypershop.core.merge.Incoming
import com.robert4lyf.hypershop.core.merge.IncomingLine
import com.robert4lyf.hypershop.core.merge.NewItem
import com.robert4lyf.hypershop.core.merge.Preview
import com.robert4lyf.hypershop.core.merge.PreviewRow
import com.robert4lyf.hypershop.core.merge.RowDecision
import com.robert4lyf.hypershop.core.merge.UnitsSetting
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.Alternatives
import com.robert4lyf.hypershop.core.parse.ClaudeAlignment
import com.robert4lyf.hypershop.core.parse.Meaning
import com.robert4lyf.hypershop.core.parse.QuantityInput
import com.robert4lyf.hypershop.core.report.WrongReport
import com.robert4lyf.hypershop.data.ListRepository
import com.robert4lyf.hypershop.data.StoredRecipe
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.extract.Method
import com.robert4lyf.hypershop.importing.ImportError
import com.robert4lyf.hypershop.importing.ImportInput
import com.robert4lyf.hypershop.importing.ImportResult
import com.robert4lyf.hypershop.importing.Importer
import com.robert4lyf.hypershop.importing.JobState
import com.robert4lyf.hypershop.importing.LineCorrection
import com.robert4lyf.hypershop.importing.LineIdentity
import com.robert4lyf.hypershop.importing.LineOrigin
import com.robert4lyf.hypershop.importing.PhotoStore
import com.robert4lyf.hypershop.importing.Reconciled
import com.robert4lyf.hypershop.importing.ReviewLines
import com.robert4lyf.hypershop.importing.SharedText
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.common.webLink
import com.robert4lyf.hypershop.ui.list.sizedAmount
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One review row: name, one quantity, "in stock" (PLAN §3.1 default view). */
data class ReviewRow(
    val key: String,
    val name: String,
    val quantity: String?,
    val inStock: Boolean,
    /** A rule-parsed line that matched an unhandled pattern (R7), highlighted. */
    val check: Boolean,
    val aisle: AisleCode,
    /** False when everything this row needs is already covered, so nothing is added. */
    val adds: Boolean = true,
    /** Why [check] is set ("\"A or B\": one of two"). */
    val checkReason: String? = null,
    /** The line as the recipe wrote it, shown with the reason when [check] is set. */
    val raw: String? = null,
    /** Every line for it is optional or a garnish ("to serve"): said on the row, one tap to leave it out. */
    val optional: Boolean = false,
    /** Step AA: an "A or B" line, shown as two buttons; choosing the other is [ReviewViewModel.swap]. */
    val choice: Choice? = null,
    /** Step AC: a range that reads backwards ("3–2"): a button for each reading, each the line's amount. */
    val range: RangeChoice? = null,
    /**
     * Step AA: for an item on the list already, what this adds and what the list will then hold, in words ("200ml ·
     * 700ml with what's on your list"); null otherwise, when the row shows [quantity].
     */
    val withList: String? = null,
)

/** Step AC: a backwards range's readings ("3 cloves", "2 cloves") for the line [lineId], and the recipe's own "3–2". */
data class RangeChoice(
    val lineId: Long,
    val said: String,
    val readings: List<String>,
    /** Step AD.4: the reading the line uses now (the parser takes the first number of a backwards range). */
    val chosen: Int = 0,
)

/** The two sides of an "A or B" line: [chosen] is what the line reads now. */
data class Choice(
    val lineId: Long,
    val chosen: String,
    val other: String,
)

enum class Badge { CLAUDE, CLAUDE_PENDING, RULES }

data class SheetLine(
    val id: Long,
    val raw: String,
    /** How the line was read: "2 tbsp olive oil (or butter)". */
    val parsed: String,
    /** B in "A or B", when the line has one. */
    val alternative: String?,
    /** Why the line is flagged to check, when it is. */
    val checkReason: String? = null,
    /** The amount as read ("2 tbsp"), to start the Amount field from (the recipe's amount, before servings). */
    val amount: String? = null,
    /**
     * Which line of the recipe this is ([LineOrigin]): what the sheet's editors are keyed by, since every edit
     * stores the recipe again with new line [id]s and a draft in another line must not be lost to that (review B.15).
     */
    val origin: LineOrigin? = null,
    /** The ingredient the line reads now: A in "A or B". */
    val name: String = "",
)

/** The review row's detail sheet (PLAN §3.1). */
data class RowSheet(
    val key: String,
    val name: String,
    /** "Milk: 200 ml · 700 ml with what's on your list" */
    val effect: String,
    val packNote: String?,
    val lines: List<SheetLine>,
    val aisle: AisleCode,
    val inStock: Boolean,
    /** False when the recipe has one line: it can't be removed. */
    val canRemove: Boolean = true,
    /** The catalogue's usual swaps ("Swap for" on the list's sheet), offered here before anything is bought. */
    val swaps: List<String> = emptyList(),
)

data class ReviewUi(
    val title: String,
    val servings: Int?,
    val aisles: List<Pair<AisleCode, List<ReviewRow>>>,
    val badge: Badge,
    val busy: Boolean = false,
    /** "List changed — review updated" */
    val notice: String? = null,
    /** The recipe's page, to open in the browser. */
    val url: String? = null,
    /** Editing a recipe already on the list ("Save changes" rather than "Add"). */
    val editing: Boolean = false,
    /** Something was changed here (a row, the servings, the name): Cancel asks first. */
    val changed: Boolean = false,
    /** Why Claude didn't read this recipe, in plain words, when it didn't. */
    val claudeNote: String? = null,
    /** The servings the recipe gives, shown when the stepper has moved away from it; null: it gives none, so [servings] is. */
    val originalServings: Int? = null,
    /** "Retry with Claude" is running (a [busy] that can be stopped). */
    val retrying: Boolean = false,
    /** "Added by hand" being edited: no name or book to change. */
    val byHand: Boolean = false,
    /** A saved recipe being edited: nothing goes on the list, so no in-stock, and [servings] is what the recipe serves. */
    val savedOnly: Boolean = false,
    /** A key is saved and Claude hasn't read this recipe: "Ask Claude" is offered. */
    val canAskClaude: Boolean = false,
    /** No web page: a cookbook recipe, which can carry its book and page. */
    val cookbook: Boolean = false,
    val book: String? = null,
    val page: String? = null,
    /** The saved recipe's photo on this phone, or null (its mosaic is drawn). */
    val photo: String? = null,
) {
    private val rows: List<ReviewRow> get() = aisles.flatMap { it.second }
    val addCount: Int get() = rows.count { !it.inStock && it.adds }
    val inStockCount: Int get() = rows.count { it.inStock }

    /** Step Z: "4 to add · 2 at home", without the zero parts ("12 ingredients" for a saved recipe); a line to check is marked on its row. */
    val summary: String
        get() =
            if (savedOnly) {
                if (rows.size == 1) "1 ingredient" else "${rows.size} ingredients"
            } else {
                summaryForList
            }

    private val summaryForList: String
        get() =
            listOfNotNull(
                // Said here in full contrast, not only by the disabled button at the bottom.
                "Nothing to add".takeIf { addCount == 0 && rows.isNotEmpty() && !editing },
                addCount.takeIf { it > 0 }?.let { "$it to add" },
                inStockCount.takeIf { it > 0 }?.let { "$it at home" },
            ).joinToString(" · ")
}

sealed interface ReviewState {
    data class Loading(
        /** "Fetching the page…", "Reading with Claude…" */
        val stage: String,
        /** The page has taken over [ReviewViewModel.SLOW_MS]: offer pasting the ingredients instead. */
        val slow: Boolean = false,
    ) : ReviewState

    data class Ready(
        val ui: ReviewUi,
    ) : ReviewState

    data class Failed(
        val error: ImportError,
        /** Lines to pick from on "Select lines manually": the recipe's, else the page's text. */
        val candidates: List<String>,
        /** A photo of a recipe: the words say "photo", not "page". */
        val photo: Boolean = false,
        /** Why Claude could not read it ("Claude is busy"), when it was asked and failed: then "Try again" asks again. */
        val reason: String? = null,
    ) : ReviewState

    data class Added(
        val count: Int,
        val useId: Long,
        /** An edit was saved: no Undo, "Saved changes to <title>". */
        val edited: String? = null,
        /** X.11: kept in your recipes without planning it or adding anything: "Saved <title> for later". */
        val savedForLater: String? = null,
    ) : ReviewState

    data object Cancelled : ReviewState

    /** The list and everything with it was replaced by a restore while this was open: it closes, with nothing to undo. */
    data object Gone : ReviewState

    /** "Already on your list — add again?" */
    data class AlreadyOnList(
        val title: String,
    ) : ReviewState
}

/**
 * Review before adding (PLAN §3.1). Claude runs here, in the foreground, when
 * the background import left the recipe "Claude pending" and a key is set.
 */
class ReviewViewModel(
    private val c: AppContainer,
    private val jobId: Long,
) : ViewModel() {
    private val _state = MutableStateFlow<ReviewState>(ReviewState.Loading(STAGE_OPENING))
    val state: StateFlow<ReviewState> = _state

    private val _events = Channel<UiMessage>(Channel.BUFFERED)

    /** Snackbars: "Cleared in stock · Undo", "Added honey to Baking". */
    val events: Flow<UiMessage> = _events.receiveAsFlow()

    private var result: ImportResult? = null
    private var stored: StoredRecipe? = null

    /**
     * The list this review was opened on. A restore replaces it, the recipe stored here and the job with it: there is
     * nothing left to add this to, and the ids held here are other rows' now.
     */
    private var epoch: Long? = null
    private var preview: Preview? = null
    private var decisions: MutableMap<String, RowDecision> = mutableMapOf()

    /** What is always at home, for a review that pre-ticks it ([ImportResult.preTick]); else nothing. Before init, as [ops]. */
    private var staples: Set<String> = emptySet()
    private var servings: Int? = null
    private var units = UnitsSetting.METRIC
    private val aisleMoves = mutableMapOf<String, AisleCode>()

    /** The other side of an "A or B" line, with its own amount. */
    private val alternatives by lazy { Alternatives(c.ruleParser, c.catalog) }

    /** Set by every change made here; Cancel asks before discarding it. */
    private var changed = false

    /**
     * Lines the user corrected and lines removed, by which recipe line they are
     * ([LineOrigin], never the text alone: a recipe can say "100 g sugar" twice):
     * "Ask Claude" reads the recipe again, and these stand over whatever it says.
     * Kept with the job, so they outlive leaving the review.
     */
    private val corrections = LinkedHashMap<LineOrigin, LineCorrection>()

    /**
     * Applying or retrying with Claude. [recompute] carries it into the UI, so a
     * row change meanwhile can't re-enable "Add", and neither can start twice.
     */
    private var busy = false
    private var retrying = false
    private var retryJob: Job? = null

    /** The import as it failed, for the lines picked or pasted in its place. */
    private var failedFrom: ImportResult? = null

    /** What the share said beside its link ([ImportInput.lines]), to pick from when the page gives nothing. */
    private var shared: List<String> = emptyList()

    /** The use an edit replaces ([ImportResult.editsUse]). */
    private val replacing: Long? get() = result?.editsUse

    /** An edit or a library re-add: leaving it changes nothing, so there's nothing to undo or come back to. */
    val isThrowaway: Boolean get() = result?.throwaway == true

    /** The Claude call in flight, or the last one: an answer that lands after Stop is laid over by [stopRetry]. */
    private var pendingAnswer: Deferred<ImportResult>? = null

    /** See [act]. Declared before init, which uses it. */
    private val ops = Mutex()

    /** The load, so Cancel and "paste instead" need not wait for a slow page behind [ops]. */
    private val loadJob: Job

    /** Pasted lines or a photo being read ([useLines], [retryRead]): for Cancel, as [loadJob]. */
    private var readJob: Job? = null

    init {
        loadJob = act { load() }
    }

    /**
     * Every action on this screen runs under [ops], one at a time, so a row toggle
     * can't interleave with Add, Retry, Cancel or a line edit (each reads and writes
     * the preview, the stored recipe and the decisions across suspensions). Once
     * Added or Cancelled, later actions do nothing.
     */
    private fun act(block: suspend () -> Unit): Job =
        viewModelScope.launch {
            ops.withLock {
                if (finished()) return@withLock
                if (listReplaced()) {
                    stored = null
                    _state.value = ReviewState.Gone
                    return@withLock
                }
                block()
            }
        }

    private suspend fun listReplaced(): Boolean {
        val now = c.repository.listEpoch()
        if (epoch == null) epoch = now
        return epoch != now
    }

    private fun finished() = _state.value.let { it is ReviewState.Added || it == ReviewState.Cancelled || it == ReviewState.Gone }

    /**
     * Claude, and saving its answer on the job, run in the app's scope: leaving the
     * screen mid-call (the request is billed whether or not anyone waits) still
     * records the usage and keeps the answer, so reopening doesn't pay again; a
     * review reopened mid-call joins the call ([AppContainer.claudeParse]).
     */
    private fun claudeCall(
        r: ImportResult,
        keep: (ImportResult) -> Boolean = { true },
    ): Deferred<ImportResult> =
        c
            .claudeParse(jobId) { current ->
                // Answered already, by a call that ended just as this review opened: that is the answer, and paid for.
                val held = c.importJobs.get(jobId)?.result
                if (held?.parsedBy == ParsedBy.CLAUDE && r.parsedBy != ParsedBy.CLAUDE) return@claudeParse held
                c.importer
                    .parse(
                        r,
                        allowClaude = true,
                        model = c.settings.model.first(),
                    ).also { if (keep(it) && current()) c.importJobs.finish(jobId, withReviewOf(it, c.importJobs.get(jobId)?.result)) }
            }.also { pendingAnswer = it }

    private suspend fun parseWithClaude(
        r: ImportResult,
        keep: (ImportResult) -> Boolean = { true },
    ): ImportResult = claudeCall(r, keep).await()

    /**
     * The answer as it is kept on the job: with the review's state *as the job holds it when the answer
     * arrives*, not when the call started — a Stop, then edits, then Back mid-call must not lose those
     * edits — and the lines they were made on, to lay the corrections over the answer on opening.
     */
    private fun withReviewOf(
        answer: ImportResult,
        now: ImportResult?,
    ): ImportResult {
        if (now == null) return answer
        if (answer.parsedBy != ParsedBy.CLAUDE) {
            // It failed, and [answer] is the request as it was sent: the review as edited since stands, with why.
            if (now.lines.isEmpty()) return answer
            return if (now.parsedBy == ParsedBy.CLAUDE) now else notRead(now, answer)
        }
        return answer.copy(
            title = now.title ?: answer.title,
            servings = servesOf(now, answer),
            book = now.book,
            page = now.page,
            targetServings = now.targetServings,
            inStockKeys = now.inStockKeys,
            decisionsSaved = now.decisionsSaved,
            decidedKeys = now.decidedKeys,
            atHomeLines = now.atHomeLines,
            aisleMoves = now.aisleMoves,
            corrections = now.corrections,
            edited = now.edited,
            // For the rows at home by hand as well: which of Claude's lines theirs became is told from these.
            claudeBefore =
                ReviewLines(now.lines, LineIdentity.originsOf(now)).takeIf { now.corrections.isNotEmpty() || now.atHomeLines.isNotEmpty() },
        )
    }

    /** The review as it is ([now]) after Claude was asked and gave no reading: only why. */
    private fun notRead(
        now: ImportResult,
        answer: ImportResult,
    ) = now.copy(
        claudePending = answer.claudePending,
        claudeTried = answer.claudeTried,
        claudeSkipped = answer.claudeSkipped,
        claudeNote = answer.claudeNote,
        error = answer.error,
    )

    private suspend fun load() {
        units = c.settings.units.first()
        c.importJobs.ensureScheduled(jobId)
        val waiting = c.importJobs.get(jobId)?.state.let { it == JobState.QUEUED || it == JobState.RUNNING }
        if (waiting) _state.value = ReviewState.Loading(STAGE_FETCHING)
        // Woken by the row changing, not by polling it ten times a second while the page is
        // fetched. A parallel timer offers pasting the lines once the fetch has taken a while;
        // the wait itself goes on.
        val slowTimer =
            viewModelScope.launch {
                delay(SLOW_MS)
                (_state.value as? ReviewState.Loading)?.let { _state.value = it.copy(slow = true) }
            }
        var job =
            try {
                c.importJobs.awaitFinished(jobId)
            } finally {
                slowTimer.cancel()
            }
        if (job?.result?.lines.isNullOrEmpty()) {
            // Lines pasted before the review was left, still being read: waited for, not asked for (and paid for) again.
            c.parseInFlight(jobId)?.let {
                _state.value = ReviewState.Loading(STAGE_CLAUDE)
                it.join()
                job = c.importJobs.get(jobId)
            }
        }
        shared = job?.input?.lines.orEmpty()
        var r = job?.result
        if (r == null) {
            // No result: a fetch given up on for pasted lines ([pasteInstead]), opened again before any were.
            failedFrom = manualFrom(job?.input)
            return fail(ImportError.NO_RECIPE, shared)
        }
        failedFrom = r
        // Once per import: a failure or refusal in the worker isn't retried on open ("Retry with Claude" is).
        val unread = r.lines.isEmpty() && r.claudePending && !r.claudeTried
        // Asked before it is read: "Don't add" to a page Claude had just been paid to read wasted that.
        if ((unread || r.lines.isNotEmpty()) && onListAlready(r)) {
            result = r
            _state.value = ReviewState.AlreadyOnList(r.title ?: "This recipe")
            return
        }
        if (unread) r = readFirst(r)
        // Not [unread] too: with lines now, it was asked, and paid for, a second time below.
        val pending = !unread && r.claudePending && !r.claudeTried && c.reviewGate.visible.value
        if (r.lines.isEmpty()) return failRead(r)
        begin(r)
        // UX review 1: the rules' reading is on screen at once, with "Asking Claude…" and Stop in the hero; Claude's
        // is laid over when it lands (as "Ask Claude" does), and Stop keeps the import as read offline.
        if (pending && r.lines.isNotEmpty()) askClaude({ it.copy(askClaude = true) }) { true }
        // The page arrived while the app was in the background (review 2026-11-23, F): Claude is asked only with
        // the review in front, so it was not asked then, and nothing asked it later. It is asked when the review
        // is next in front.
        if (!pending && r.claudePending && !r.claudeTried && r.lines.isNotEmpty()) {
            viewModelScope.launch {
                c.reviewGate.visible.first { it }
                val now = result ?: return@launch
                if (now.claudePending && !now.claudeTried && now.parsedBy != ParsedBy.CLAUDE) {
                    askClaude({ it.copy(askClaude = true) }) { true }
                }
            }
        }
    }

    private suspend fun onListAlready(r: ImportResult): Boolean {
        val url = r.url ?: return false
        return r.preTick && c.repository.alreadyOnList(url, r.pageUrl ?: url)
    }

    /**
     * A photo, or a page of nothing but text, has nothing to show until Claude reads it, and Claude waits for this screen to
     * be in front: it can open a moment before it counts as in front, or have been left while the page loaded, and failed at
     * once as "No ingredient list found". Kept on the job, so reopening this review neither pays for Claude again nor
     * retries a failure (claudeTried is set on those). Pending means the worker already found it worth asking about: the
     * gate is not asked twice.
     */
    private suspend fun readFirst(r: ImportResult): ImportResult {
        // The recipe came with the link, and the page has none that shows: the lines are offered, not the page paid for.
        if (shared.count(::isIngredient) >= 2) return r.copy(claudePending = false)
        _state.value = ReviewState.Loading(STAGE_CLAUDE)
        c.reviewGate.visible.first { it }
        return parseWithClaude(r.copy(askClaude = true))
    }

    /** "500g beef mince", "1 onion"; not "10 minute garlic noodles" or "5 ingredients, one pan". */
    private fun isIngredient(line: String): Boolean {
        val p = c.ruleParser.parse(line)
        return p.quantity != null && (p.unit != null || c.repository.merger.catalogEntry(p.name) != null)
    }

    /** "Add again" on [ReviewState.AlreadyOnList]. */
    fun addAgain() {
        readJob =
            act {
                if (_state.value !is ReviewState.AlreadyOnList) return@act
                val r = result ?: return@act
                if (r.lines.isEmpty()) {
                    val read = readFirst(r)
                    return@act if (read.lines.isEmpty()) failRead(read) else begin(read)
                }
                begin(r)
                if (r.claudePending && !r.claudeTried && c.reviewGate.visible.value) askClaude({ it.copy(askClaude = true) }) { true }
            }
    }

    private suspend fun begin(from: ImportResult) {
        corrections.clear()
        for (c in from.corrections) corrections[c.origin] = c
        // An answer from Claude saved while corrections stood: they are laid over it here.
        val before = from.claudeBefore
        var atHome = from.atHomeLines
        val r =
            if (before != null && before.lines.size == before.origins.size) {
                val rec = LineIdentity.reconcile(from.lines, before.lines, before.origins, corrections.toMap(), atHome.toSet())
                atHome = rec.atHomeWithParts(atHome)
                from.copy(lines = rec.lines, origins = rec.origins, claudeBefore = null)
            } else {
                from.copy(origins = LineIdentity.originsOf(from), claudeBefore = null)
            }
        result = r
        // An edit changed before Android closed the app: Back asks, as it would have.
        if (r.edited && r.throwaway) changed = true
        servings = r.targetServings ?: r.servings
        if (r.decisionsSaved) aisleMoves.putAll(r.aisleMoves)
        store(r)
        staples = if (r.preTick) c.repository.staples() else emptySet()
        decisions = c.repository.merger.defaultDecisions(preview!!.incoming, staples).toMutableMap()
        if (r.editsUse != null) {
            // As it went on the list: a row is in stock when its lines were (and none was added).
            val lines = preview!!.incoming.lines
            val (inStock, added) = lines.indices.partition { it in r.inStockLines }
            val keys = inStock.map { lines[it].target.mergeKey }.toSet() - added.map { lines[it].target.mergeKey }.toSet()
            for (k in keys) decisions[k] = (decisions[k] ?: RowDecision()).copy(inStock = true)
        }
        if (r.decisionsSaved) {
            // Back here after leaving (or Undo after Cancel): the decisions as they were left. A row that was not there
            // yet (Claude's reading arrived meanwhile) starts as [decideNewRows] has it.
            val saved = r.inStockKeys.toSet()
            val decided = r.decidedKeys.toSet()
            for (row in preview!!.rows) {
                val k = row.target.mergeKey
                if (decided.isEmpty() || k in decided) {
                    decisions[k] = (decisions[k] ?: RowDecision()).copy(inStock = k in saved)
                } else {
                    decisions.remove(k)
                }
            }
            decideNewRows(r, atHome)
        }
        recompute()
    }

    /**
     * Claude can read a line as other items than the rules did: "Salt and pepper" was one, and becomes salt and black
     * pepper. A row nothing was decided for starts as on any import (always at home, or to add), or at home when all of
     * its lines were in rows put there by hand ([atHome]; every part of a line Claude split is that line's,
     * [com.robert4lyf.hypershop.importing.Reconciled.atHomeWithParts]).
     */
    private fun decideNewRows(
        r: ImportResult,
        atHome: List<LineOrigin>,
    ) {
        val origins = LineIdentity.originsOf(r)
        val byHand = atHome.toSet()
        val lines = preview!!.incoming.lines
        for ((key, at) in lines.indices.groupBy { lines[it].target.mergeKey }) {
            if (key !in decisions) decisions[key] = RowDecision(inStock = key in staples || at.all { origins.getOrNull(it) in byHand })
        }
    }

    /** The lines of the rows that are "At home" because they were put there on this review. */
    private fun atHomeByHand(r: ImportResult): List<LineOrigin> {
        val origins = LineIdentity.originsOf(r)
        return preview?.incoming?.lines.orEmpty().withIndex()
            .filter { (_, l) -> l.target.mergeKey.let { decisions[it]?.inStock == true && it !in staples } }
            .mapNotNull { (i, _) -> origins.getOrNull(i) }
    }

    // Not cancellable part-way: a cancel between storing the recipe and taking it as [stored] would leak the row.
    private suspend fun store(r: ImportResult) =
        withContext(NonCancellable) {
            val old = stored
            // Claude's reading can say how many it serves where the page's own did not.
            servings = servings ?: r.servings
            val s =
                c.repository.storeRecipe(
                    r.url,
                    r.title,
                    if (setsOwnServings(r)) servings else r.servings,
                    r.locale,
                    "WEB",
                    r.parsedBy,
                    r.model,
                    r.claudePending,
                    r.lines,
                    r.libraryKey,
                    r.book,
                    r.page,
                )
            preview = c.repository.preview(s, servings, emptyMap(), aisleMoves, r.editsUse)
            stored = s
            old?.let { c.repository.discardRecipe(it.recipe.id) }
        }

    /**
     * The number set here is how many the recipe serves as written, not how many to shop for: editing a saved recipe, or
     * where the recipe doesn't say. It is kept with the recipe and scales nothing.
     */
    private fun setsOwnServings(r: ImportResult) = r.savesToLibrary || r.servings == null

    /** What the recipe serves once Claude has read it again: a number typed where it gave none stands over Claude's. */
    private fun servesOf(
        before: ImportResult,
        answer: ImportResult,
    ) = before.servings ?: before.targetServings ?: answer.servings

    /**
     * The review's edits (lines, name, servings, in-stock rows, aisle moves) go
     * with the job, so Back and coming back, or Undo after Cancel, shows them again.
     */
    private suspend fun persist() {
        val r = result ?: return
        val edited =
            r.copy(
                targetServings = servings,
                inStockKeys = decisions.filterValues { it.inStock }.keys.sorted(),
                decisionsSaved = true,
                decidedKeys = decisions.keys.sorted(),
                atHomeLines = atHomeByHand(r),
                aisleMoves = aisleMoves.toMap(),
                corrections = corrections.values.toList(),
                edited = changed,
            )
        result = edited
        // Claude's reading can have landed on the job since this review read it: the edits are kept with it, not over it.
        c.importJobs.change(jobId) { held ->
            if (held?.parsedBy == ParsedBy.CLAUDE && edited.parsedBy != ParsedBy.CLAUDE) withReviewOf(held, edited) else edited
        }
    }

    private fun candidates(r: ImportResult): List<String> {
        val page = r.rawLines.ifEmpty { r.pageText.orEmpty().lines().map { it.trim() }.filter { it.length in 2..500 } }
        // What came with the link first: the page may be nothing but a log-in form.
        return (shared + page).distinct().take(300)
    }

    /** "Taking a while": stop waiting for the page (and the fetch itself) and paste the ingredients instead. */
    fun pasteInstead() {
        loadJob.cancel()
        act {
            if (_state.value !is ReviewState.Loading) return@act
            // The job is ready for the pasted lines; a fetch that still finishes finds it so and keeps out.
            c.importJobs.cancel(jobId)
            val input = c.importJobs.get(jobId)?.input
            failedFrom = manualFrom(input)
            shared = input?.lines.orEmpty()
            fail(ImportError.NO_RECIPE, shared)
        }
    }

    /** The page's title and address, kept for the lines pasted in its place. */
    private fun manualFrom(input: ImportInput?) =
        ImportResult(input?.url, input?.subject, null, Importer.localeFor(input?.url, emptyList()), Method.MANUAL.name)

    /** "Select lines manually": the picked or pasted lines, parsed as a recipe and reviewed as usual. */
    fun useLines(lines: List<String>) {
        readJob = act { readLines(lines) }
    }

    private suspend fun readLines(lines: List<String>) {
        // Pasted from anywhere: cleaned and capped as a share's lines are, and as a page's.
        val picked = SharedText.tidy(lines.flatMap { it.lines() })
        if (picked.isEmpty()) return
        val claude = c.reviewGate.visible.value && c.apiKeyStore.get() != null
        _state.value = ReviewState.Loading(if (claude) STAGE_CLAUDE else STAGE_LINES)
        val from = failedFrom
        // In the app's scope, as [parseWithClaude]: Back mid-call must not drop a billed answer. Saved on the job as
        // soon as it is read, which also makes a job whose page could not be had one that is ready to review: it was
        // left as failed, and "Review later" lost it.
        val r =
            c
                .claudeParse(jobId, of = picked) { current ->
                    val allow = c.reviewGate.visible.value
                    c.importer
                        .fromLines(picked, from?.title, allowClaude = allow, model = c.settings.model.first(), from = from)
                        .also { if (it.lines.isNotEmpty() && current()) c.importJobs.finish(jobId, it) }
                }.await()
        if (r.lines.isEmpty()) return fail(ImportError.NO_RECIPE, picked)
        result = r
        begin(r)
    }

    private fun fail(
        e: ImportError,
        raw: List<String>,
    ) {
        _state.value = ReviewState.Failed(e, raw)
    }

    /** Nothing read: why, and whether it was Claude that failed to read it (then [retryRead] can ask again). */
    private fun failRead(r: ImportResult) {
        failedFrom = r
        _state.value =
            ReviewState.Failed(
                r.error ?: ImportError.NO_RECIPE,
                candidates(r),
                photo = r.photo != null,
                reason = if (r.claudePending && unread(r)) Importer.claudeNoteText(r.claudeNote) else null,
            )
    }

    /** Something only Claude can read: a photo, or a page of nothing but text. */
    private fun unread(r: ImportResult) = r.lines.isEmpty() && (r.photo != null || !r.pageText.isNullOrBlank())

    /** "Try again" on a photo or a page's text Claude could not read: the same (kept until it is read), asked again. */
    fun retryRead() {
        readJob =
            act {
                val r = failedFrom?.takeIf(::unread) ?: return@act
                _state.value = ReviewState.Loading(STAGE_CLAUDE)
                val asked = r.copy(askClaude = true, claudePending = true, claudeTried = false, claudeNote = null, error = null)
                val again = parseWithClaude(asked)
                failedFrom = again
                if (again.lines.isEmpty()) return@act failRead(again)
                result = again
                begin(again)
            }
    }

    private suspend fun recompute(notice: String? = null) {
        if (finished()) return
        val s = stored ?: return
        // Re-targeting every line and building the rows is the heavy part: off the main
        // thread. (Under [ops], so nothing else touches these fields meanwhile.)
        val grouped =
            withContext(Dispatchers.Default) {
                val p = c.repository.preview(s, servings, decisions.toMap(), aisleMoves.toMap(), replacing)
                preview = p
                // What was decided for a row is the row's, and goes with its last line: butter put at home, its line
                // removed and "100g butter" typed in later is a new row, to add like anything typed here. Kept, it came
                // back at home, and was never bought. ([restoreLine] puts a removed line's back with it.)
                val here = p.rows.mapTo(HashSet()) { it.target.mergeKey }
                decisions.keys.retainAll(here)
                aisleMoves.keys.retainAll(here)
                // Decided by being there to see: an ingredient typed here is to add, also when it is always at home, and
                // stays so when the review is opened again or Claude's reading lands ([decideNewRows]).
                for (row in p.rows) decisions.putIfAbsent(row.target.mergeKey, RowDecision())
                val order = c.repository.aisleOrder(c.settings.activeStore.first())
                p.rows.map { row(it) }.groupBy { it.aisle }.toList().sortedBy { (a, _) ->
                    order.indexOf(a).let { i -> if (i < 0) Int.MAX_VALUE else i }
                }
            }
        persist()
        val r = result!!
        _state.value =
            ReviewState.Ready(
                ReviewUi(
                    title = r.title ?: "Recipe",
                    servings = servings,
                    aisles = grouped,
                    badge =
                        when {
                            r.parsedBy == ParsedBy.CLAUDE -> Badge.CLAUDE
                            // Only while a call is in flight: a reading Claude never got to is "Read offline", with why (UX review 5).
                            retrying -> Badge.CLAUDE_PENDING
                            else -> Badge.RULES
                        },
                    notice =
                        notice ?: leftOut(r)
                            ?: r.recipesOnPage.takeIf { it > 1 }?.let { "This page has $it recipes. This is the first one." },
                    url = webLink(r.url),
                    busy = busy,
                    editing = r.editsUse != null || r.savesToLibrary,
                    changed = changed,
                    claudeNote = claudeNote(r),
                    originalServings = r.servings,
                    retrying = retrying,
                    cookbook = webLink(r.url) == null && !r.byHand,
                    byHand = r.byHand,
                    savedOnly = r.savesToLibrary,
                    canAskClaude = r.parsedBy != ParsedBy.CLAUDE && !r.byHand && c.apiKeyStore.hasKey.value,
                    book = r.book,
                    page = r.page,
                    photo = c.recipePhotos.pathOf(s.recipe.libraryKey ?: s.recipe.url ?: "r:${s.recipe.id}"),
                ),
            )
    }

    /** Lines of the recipe Claude's reading has nothing for, unless they are here all the same (corrected, or typed in since). */
    private fun leftOut(r: ImportResult): String? {
        val here = r.lines.map { LineIdentity.normal(it.raw) }.toSet()
        // One corrected ("4 eggs" now) or taken off by hand is settled, though its own words are not here.
        val settled = corrections.keys.map { LineIdentity.normal(it.source) }.toMutableList()
        val gone =
            r.leftOut.filter {
                    l ->
                LineIdentity.normal(l).let { it !in here && !settled.remove(it) }
            }.map { if (it.length > 60) it.take(57).trimEnd() + "…" else it }
        if (gone.isEmpty()) return null
        val more = (gone.size - LEFT_OUT_SHOWN).takeIf { it > 0 }?.let { " and $it more" }.orEmpty()
        return "Claude left out ${gone.take(LEFT_OUT_SHOWN).joinToString("; ")}$more. Add what you need."
    }

    /** Why the badge isn't "Parsed by Claude", when it isn't. */
    private fun claudeNote(r: ImportResult): String? =
        when {
            r.parsedBy == ParsedBy.CLAUDE -> null
            r.claudeNote != null -> Importer.claudeNoteText(r.claudeNote)
            // Claude answered that there was nothing to read; the rule parser's lines stand.
            r.claudeTried && !r.claudePending -> "Claude found no ingredient list here; the lines were read offline"
            r.claudeSkipped -> "Every line was clear, so Claude wasn't needed"
            else -> null
        }

    private fun row(r: PreviewRow): ReviewRow {
        val d = r.decision
        val lines = preview!!.incoming.lines.filter { it.target.mergeKey == r.target.mergeKey }
        // In stock rows show what the recipe needs; others what will be added.
        val inc = preview!!.incoming
        val needed = if (d.inStock) lines.fold(QtyBase.PRESENCE) { acc, l -> acc + lineQty(l, inc) } else r.adding
        val produce = r.target.aisle == AisleCode.PRODUCE
        val hint = Display.hintOf(lines.map { it.parsed.shopUnit })
        val afterHint = Display.hintOf(r.listHints + lines.map { it.parsed.shopUnit })
        val entry = c.catalog.byId[r.target.catalogId ?: ""]
        // Step AA: an "A or B" line is shown as its two options, not flagged to check.
        val check = lines.firstOrNull { it.parsed.check && !isChoice(it.parsed) }
        val choice =
            lines.firstNotNullOfOrNull { l ->
                alternatives.nameOf(l.parsed)?.let { Choice(l.recipeLineId, l.parsed.name, it) }
            }
        val name = entry?.name ?: r.target.displayName
        val range =
            check?.takeIf { it.parsed.checkReason == "a range that goes down" }?.let { l ->
                // The two numbers as the recipe wrote them ("3-2"): the parser keeps only the first of a backwards range.
                val m = BACKWARDS.find(l.parsed.raw) ?: return@let null
                val (lo, hi) = m.destructured
                val unit = l.parsed.unit?.serial?.replace('_', ' ')
                val readings = listOf(lo, hi).map { q -> listOfNotNull(q, unit).joinToString(" ") }.distinct()
                // The one in use: the line's own amount, whichever number that is now.
                val chosen = listOf(lo, hi).indexOfFirst { q -> c.ruleParser.parse("$q x").quantity == l.parsed.quantity }
                RangeChoice(l.recipeLineId, "$lo–$hi", readings, chosen.coerceIn(0, readings.lastIndex))
            }
        return ReviewRow(
            key = r.target.mergeKey,
            name = entry?.name ?: r.target.displayName,
            // What the list row will say: "2" bananas rather than "200g", "1 jar" of jam.
            quantity = Display.brief(needed, entry, name, units, produce, hint).first,
            inStock = d.inStock,
            check = check != null,
            aisle = r.target.aisle,
            adds = preview!!.contributions.any { it.mergeKey == r.target.mergeKey },
            checkReason = check?.parsed?.checkReason,
            raw = check?.parsed?.raw,
            optional = lines.isNotEmpty() && lines.all { it.parsed.optional || it.parsed.garnish },
            choice = choice,
            range = range,
            withList = r.existing?.let { withList(r, entry, produce, hint, afterHint) },
        )
    }

    /**
     * "200ml · 700ml with what's on your list": exact amounts, as the sheet says, since a pack count may not change.
     * In the units the rows use: [hint] this recipe's, [afterHint] the list's with it, so spoons stay spoons ("1tbsp",
     * not "15ml", of garlic).
     */
    private fun withList(
        r: PreviewRow,
        entry: CatalogEntry?,
        produce: Boolean,
        hint: QtyUnit?,
        afterHint: QtyUnit?,
    ): String? {
        val a = Display.amount(r.adding, units, produce, hint, entry?.gramsPerCup, entry?.displayPolicy) ?: return null
        val b = Display.amount(r.onListAfter, units, produce, afterHint, entry?.gramsPerCup, entry?.displayPolicy) ?: return null
        return "$a · $b with what's on your list"
    }

    private fun lineQty(
        l: IncomingLine,
        inc: Incoming,
    ): QtyBase = l.parsed.shopBase(inc.locale).let { if (l.noScale) it else it.times(inc.scale) }

    fun setInStock(
        key: String,
        inStock: Boolean,
    ) = act {
        decisions[key] = (decisions[key] ?: RowDecision()).copy(inStock = inStock)
        changed = true
        recompute()
    }

    /** Overflow menu: mark this aisle in stock (with Undo). */
    fun aisleInStock(aisle: AisleCode) =
        act {
            val rows = preview?.rows?.filter { it.target.aisle == aisle && !it.decision.inStock }.orEmpty()
            if (rows.isEmpty()) return@act
            // Only the rows this changes: a row set after the aisle action keeps its setting through the Undo (review B.16).
            val before = rows.associate { it.target.mergeKey to it.decision }
            for (r in rows) decisions[r.target.mergeKey] = r.decision.copy(inStock = true)
            changed = true
            recompute()
            _events.send(UiMessage("${aisle.displayName} marked as at home", undo = { restoreDecisions(before) }))
        }

    /** Overflow menu: clear in stock (with Undo). */
    fun clearInStock() =
        act {
            val before = decisions.filterValues { it.inStock }
            if (before.isEmpty()) return@act
            decisions.replaceAll { _, d -> d.copy(inStock = false) }
            changed = true
            recompute()
            _events.send(UiMessage("Cleared \"at home\"", undo = { restoreDecisions(before) }))
        }

    /** Undo of [clearInStock] and [aisleInStock]: the rows they changed, as they were; any other row stays as it is now. */
    fun restoreDecisions(decisions: Map<String, RowDecision>) =
        act {
            this.decisions.putAll(decisions)
            changed = true
            recompute()
        }

    fun setServings(n: Int) =
        act {
            if (n in 1..ListRepository.MAX_SERVINGS) {
                servings = n
                changed = true
                if (result?.let(::setsOwnServings) == true) stored = stored?.let { c.repository.withServings(it, n) }
                recompute()
            }
        }

    /** "Retry with Claude" / "Ask Claude": called whatever the hybrid gate says. */
    fun retryWithClaude() = askClaude({ it.copy(claudePending = true, askClaude = true) }) { it.parsedBy == ParsedBy.CLAUDE }

    /**
     * Claude's reading, laid over the review when it lands, with "Asking Claude…" and Stop meanwhile. [ask] shapes
     * the request from the review as it is; [keep] says whether the answer is saved on the job (a retry keeps only
     * an answer, the first read keeps a failure too, as "tried").
     */
    private fun askClaude(
        ask: (ImportResult) -> ImportResult,
        keep: (ImportResult) -> Boolean,
    ) {
        // A second tap while the first is still queued behind the lock would ask twice.
        if (retryJob?.isActive == true) return
        retryJob =
            viewModelScope.launch {
                // The lock is held to start and to lay the answer over the review, never across the call itself
                // (review 2026-11-23, A): held for the whole call, every tap on a row or the servings waited
                // unseen until Claude answered, then all landed at once.
                var request: ImportResult? = null
                ops.withLock {
                    if (finished()) return@withLock
                    val r = result ?: return@withLock
                    if (busy) return@withLock
                    // Set under the lock: a Stop while this waited for it then has nothing to undo.
                    busy = true
                    retrying = true
                    (state.value as? ReviewState.Ready)?.let { _state.value = it.copy(ui = it.ui.copy(busy = true, retrying = true)) }
                    request = ask(r)
                }
                val asked = request ?: return@launch
                val again =
                    try {
                        parseWithClaude(asked, keep)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        // Stop ([stopRetry]) or the screen gone: Stop puts the flags back itself.
                        throw e
                    } catch (e: Exception) {
                        ops.withLock {
                            busy = false
                            retrying = false
                            if (!finished()) recompute()
                        }
                        throw e
                    }
                ops.withLock {
                    try {
                        if (!finished() && !listReplaced()) {
                            // Laid over the review as it is now, not as it was when the call started: rows ticked
                            // and lines corrected meanwhile stand, and a second Ask Claude after Stop and an edit
                            // joins the first call (AppContainer.claudeParse).
                            lay(again, result ?: asked)
                        }
                    } finally {
                        busy = false
                        retrying = false
                    }
                    // Why it didn't work shows under the badge (ReviewUi.claudeNote).
                    if (!finished()) recompute()
                }
            }
    }

    /**
     * Claude's reading [again] in place of the review's lines ([before]), with what was corrected and decided on them.
     * When it gave none, [again] is the recipe's text read by the rules, and the lines stay as they are: a saved
     * recipe's were corrected before this review, which knows nothing of it.
     */
    private suspend fun lay(
        again: ImportResult,
        before: ImportResult,
    ) {
        var atHome = atHomeByHand(before)
        val read = again.parsedBy == ParsedBy.CLAUDE || before.lines.isEmpty()
        val kept =
            if (read) {
                val fixed = corrections.toMap()
                val r = LineIdentity.reconcile(again.lines, before.lines, LineIdentity.originsOf(before), fixed, atHome.toSet())
                atHome = r.atHomeWithParts(atHome)
                keepCorrections(again, before, fixed, r)
            } else {
                notRead(before, again)
            }
        store(kept)
        result = kept
        decideNewRows(kept, atHome)
    }

    /** Claude's reading with the user's corrections laid over it, line by line ([r], from [LineIdentity.reconcile]). */
    private fun keepCorrections(
        again: ImportResult,
        before: ImportResult,
        fixed: Map<LineOrigin, LineCorrection>,
        r: Reconciled,
    ): ImportResult =
        again.copy(
            // Named, or its book said, while Claude was reading.
            title = before.title ?: again.title,
            book = before.book,
            page = before.page,
            servings = servesOf(before, again),
            lines = r.lines,
            origins = r.origins,
            corrections = fixed.values.toList(),
            claudeBefore = null,
        )

    /**
     * "Stop" while asking Claude. The call goes on (it is billed either way): its answer is laid over the review
     * when it lands, so a second "Ask Claude" is not paid for (review B.10); gone from the screen, the job keeps
     * it for next time ([withReviewOf]).
     */
    fun stopRetry() {
        val j = retryJob?.takeIf { it.isActive } ?: return
        val answer = pendingAnswer
        j.cancel()
        act {
            busy = false
            retrying = false
            recompute()
        }
        if (answer == null) return
        viewModelScope.launch {
            val again = runCatching { answer.await() }.getOrNull() ?: return@launch
            if (again.parsedBy != ParsedBy.CLAUDE) return@launch
            act {
                val r = result ?: return@act
                if (r.parsedBy == ParsedBy.CLAUDE || busy) return@act
                lay(again, r)
                recompute("Claude's reading arrived")
            }
        }
    }

    /** "Add N items": one transaction re-checking every rev shown. Runs once at a time. */
    fun confirm() {
        val ready = _state.value as? ReviewState.Ready ?: return
        if (busy) return
        busy = true
        _state.value = ready.copy(ui = ready.ui.copy(busy = true))
        act {
            try {
                if (result?.savesToLibrary == true) {
                    val s = stored ?: return@act
                    c.repository.saveToLibrary(s.recipe.id, jobId, edit = true)
                    offerPhoto(s.recipe.id)
                    // Kept now: leaving the screen must not discard it.
                    stored = null
                    _state.value = ReviewState.Added(0, 0, result?.title ?: "Recipe")
                    return@act
                }
                val p = preview ?: return@act
                when (
                    val r =
                        c.repository.apply(
                            p,
                            jobId,
                            replacing,
                            manual = result?.byHand == true,
                        )
                ) {
                    is ApplyResult.Applied -> {
                        offerPhoto(stored?.recipe?.id)
                        _state.value = ReviewState.Added(r.added, r.useId, replacing?.let { result?.title ?: "Recipe" })
                    }
                    ApplyResult.Stale -> {
                        busy = false
                        recompute(notice = "Shopping list changed — review updated")
                    }
                }
            } finally {
                busy = false
            }
        }
    }

    /**
     * X.11 "Save for later": the recipe goes into your recipes as reviewed, and nothing
     * is planned or put on the shopping list. For a recipe kept for another week.
     */
    fun saveForLater() {
        val ready = _state.value as? ReviewState.Ready ?: return
        if (busy || stored == null) return
        busy = true
        _state.value = ready.copy(ui = ready.ui.copy(busy = true))
        act {
            try {
                // Read here: an ingredient typed just before is stored first, as another copy.
                val s = stored ?: return@act
                c.repository.saveToLibrary(s.recipe.id, jobId)
                offerPhoto(s.recipe.id)
                stored = null
                _state.value = ReviewState.Added(0, 0, savedForLater = result?.title ?: "Recipe")
            } finally {
                busy = false
            }
        }
    }

    /**
     * The page's own photo goes to the recipe's library entry once it is saved, and is fetched in the
     * app's scope: leaving the screen straight after Add must not stop it. Never replaces a photo chosen.
     */
    private fun offerPhoto(recipeId: Long?) {
        val id = recipeId ?: return
        val url = result?.imageUrl
        // The page's method goes the same way: kept with the library entry, so the recipe outlives its page.
        val steps = result?.steps.orEmpty()
        if (url == null && steps.isEmpty()) return
        c.applicationScope.launch {
            val key = c.repository.libraryKeyOf(id) ?: return@launch
            if (steps.isNotEmpty()) c.repository.offerRecipeMethod(key, steps)
            if (url != null) c.recipePhotos.offer(key, url)
        }
    }

    /** [then] once what was done here is kept with the recipe: an ingredient typed as the screen is left. */
    fun afterEdits(then: () -> Unit) = act { then() }

    /**
     * Back or swipe away without Add or Cancel: the job stays ready to review, and
     * the recipe stored for this preview goes (it is kept if Add made a use of it).
     */
    override fun onCleared() {
        val s = stored ?: return
        c.applicationScope.launch { c.repository.discardRecipe(s.recipe.id) }
    }

    /**
     * Cancel: the screen closes at once; the job is only done for good once the
     * "Import discarded" snackbar has gone without Undo ([discardForGood]). Not
     * queued behind a slow page or Claude.
     */
    fun cancel() {
        loadJob.cancel()
        retryJob?.cancel()
        readJob?.cancel()
        act {
            stored?.let { c.repository.discardRecipe(it.recipe.id) }
            // Off the ready card while Undo shows: opening it from there meanwhile would be undone by the timer.
            c.importJobs.discarding(jobId)
            _state.value = ReviewState.Cancelled
        }
    }

    /** Undo wasn't tapped: the job is done and its photo, if any, goes. Nothing happens to a job Undo already put back. */
    suspend fun discardForGood() {
        val job = c.importJobs.get(jobId) ?: return
        if (job.state != JobState.DISCARDING) return
        PhotoStore.delete(job.result?.photo)
        c.importJobs.done(jobId)
    }

    // ---- the row sheet (Step 5.5) ----------------------------------------------------

    fun sheet(key: String): RowSheet? {
        val p = preview ?: return null
        val row = p.rows.firstOrNull { it.target.mergeKey == key } ?: return null
        val entry = c.catalog.byId[row.target.catalogId ?: ""]
        val name = entry?.name ?: row.target.displayName
        val produce = row.target.aisle == AisleCode.PRODUCE
        // Each amount in the units its rows use: spoons stay spoons.
        val written = p.incoming.lines.filter { it.target.mergeKey == key }.map { it.parsed.shopUnit }
        val before =
            row.existing?.let {
                Display.amount(
                    row.onListAfter.minusClamped(row.adding),
                    units,
                    produce,
                    Display.hintOf(row.listHints),
                    entry?.gramsPerCup,
                    entry?.displayPolicy,
                )
            }
        val adding = Display.amount(row.adding, units, produce, Display.hintOf(written), entry?.gramsPerCup, entry?.displayPolicy)
        val after =
            Display.amount(
                row.onListAfter,
                units,
                produce,
                Display.hintOf(row.listHints + written),
                entry?.gramsPerCup,
                entry?.displayPolicy,
            )
        val effect =
            when {
                row.decision.inStock -> "$name: at home, nothing added"
                adding == null && row.existing != null -> "$name: already on the shopping list"
                adding == null -> "$name: added to the shopping list"
                row.existing == null || before == null -> "$name: $adding"
                else -> "$name: $adding · $after with what's on your list"
            }
        val stored = stored?.lines.orEmpty()
        val origins = result?.let { LineIdentity.originsOf(it) }.orEmpty()
        val lines =
            p.incoming.lines.filter { it.target.mergeKey == key }.map { l ->
                SheetLine(
                    l.recipeLineId,
                    l.parsed.raw,
                    summary(l.parsed),
                    alternatives.nameOf(l.parsed),
                    l.parsed.checkReason?.takeIf { l.parsed.check && !isChoice(l.parsed) },
                    amount =
                        l.parsed.quantity?.let { q ->
                            // A unit word with no unit of its own ("jar", "pot") reads as typed, not as "other".
                            l.parsed.quantityText?.takeIf { l.parsed.unit == QtyUnit.OTHER }
                                ?: listOfNotNull(
                                    Display.fraction(q) + (l.parsed.quantityMax?.let { "–" + Display.fraction(it) } ?: ""),
                                    l.parsed.unit?.serial?.replace('_', ' '),
                                ).joinToString(" ")
                        },
                    origin = origins.getOrNull(stored.indexOfFirst { it.first.id == l.recipeLineId }),
                    name = l.parsed.name,
                )
            }
        return RowSheet(
            key,
            name,
            effect,
            entry?.packNote?.removePrefix("1 × ")?.let(Display::compactUnits),
            lines,
            row.target.aisle,
            row.decision.inStock,
            canRemove = p.incoming.lines.size > 1,
            swaps = entry?.swaps.orEmpty().mapNotNull { c.catalog.byId[it]?.name },
        )
    }

    /** W.4: "This is wrong" on the row [key], saved on the phone; the note's text, for a share, or null when the row is gone. */
    suspend fun wrongNote(
        key: String,
        expected: String,
    ): String? {
        val sheet = sheet(key) ?: return null
        return c.wrongReports.save(
            WrongReport(
                "Review",
                sheet.name,
                sheet.lines.map { it.raw to it.parsed },
                sheet.effect,
                expected,
                c.catalog.version,
                java.time.Instant.ofEpochMilli(c.clock()).toString(),
            ),
        )
    }

    /** Live re-parse of an edited line. */
    fun reparse(text: String): String = summary(c.ruleParser.parse(text))

    /**
     * Under the rename field: "Joins maple syrup in Baking" or "A new item in Other"; with [key], a name the
     * catalogue reads as the row's own item says so, since renaming to it changes nothing on the list.
     */
    fun renamePreview(
        name: String,
        key: String? = null,
    ): String? {
        val n = name.trim().lowercase()
        if (n.isEmpty()) return null
        val t = c.repository.target(n)
        val entry = c.catalog.byId[t.catalogId ?: ""]
        if (key != null && t.mergeKey == key) {
            return "That is ${entry?.name ?: t.displayName} already, so the list keeps calling it that"
        }
        return if (entry != null) "Joins ${entry.name} in ${t.aisle.displayName}" else "A new item in ${t.aisle.displayName}"
    }

    /** False when [name] is the row's own item under another word ("salted butter" for butter): Rename would do nothing. */
    fun renameChanges(
        key: String,
        name: String,
    ): Boolean = name.isNotBlank() && c.repository.target(name.trim().lowercase()).mergeKey != key

    private fun summary(p: ParsedIngredient): String =
        listOfNotNull(
            p.quantity?.let { q -> Display.fraction(q) + (p.quantityMax?.let { "–" + Display.fraction(it) } ?: "") },
            p.unit?.serial,
            p.name,
            p.note?.let { "($it)" },
        ).joinToString(" ")

    /** "Move aisle": always (a CategoryOverride) or just this time. */
    fun moveAisle(
        key: String,
        aisle: AisleCode,
        always: Boolean,
    ) = act {
        val name = preview?.rows?.firstOrNull { it.target.mergeKey == key }?.let { displayName(it.target) } ?: "It"
        val wasMoved = aisleMoves[key]
        if (always) {
            aisleMoves.remove(key)
            c.repository.setOverride(key, aisle)
        } else {
            aisleMoves[key] = aisle
        }
        changed = true
        recompute()
        // The sheet closes on a move and the row may leave the screen: say where it went.
        val text = "${name.replaceFirstChar { it.uppercase() }} moved to ${aisle.displayName}" + if (always) ", from now on" else ""
        _events.send(
            UiMessage(
                text,
                undo =
                    if (always) {
                        null
                    } else {
                        {
                            act {
                                if (wasMoved == null) aisleMoves.remove(key) else aisleMoves[key] = wasMoved
                                recompute()
                            }
                        }
                    },
            ),
        )
    }

    /** "A or B" swap: the line becomes B, in B's own amount when the recipe gives one ([Alternatives]). [onKey] gets the row's new key. */
    fun swap(
        lineId: Long,
        onKey: (String) -> Unit = {},
    ) = act {
        // Chosen, not typed: what is always at home starts there, as it does on an import that says it first.
        val to =
            stored?.lines?.firstOrNull { it.first.id == lineId }?.let {
                c.repository.target(
                    alternatives.swap(it.second).name,
                ).mergeKey
            }
        if (to != null && to in staples) decisions.putIfAbsent(to, RowDecision(inStock = true))
        replaceLine(lineId, alternatives::swap)?.let(onKey)
    }

    /**
     * "Amount" on the sheet: the line's quantity and unit from [text] ("2 tbsp", "500 g",
     * "3"), its name and note unchanged. A bare number is of what the field showed: "4" over "2 cloves" is 4 cloves
     * ([QuantityInput.keptUnit]), and "2" over the one lemon that "2 tbsp lemon juice" takes is 2 lemons. False when
     * [text] holds no amount.
     */
    fun setAmount(
        lineId: Long,
        text: String,
    ): Boolean {
        val probe = c.ruleParser.parse("${text.trim()} item")
        if (probe.quantity == null) return false
        val bare = text.none { it.isLetter() }
        act {
            val shown = preview?.incoming?.lines?.firstOrNull { it.recipeLineId == lineId }?.parsed.takeIf { bare }
            replaceLine(lineId) { old ->
                // "2 x 250 g" of mince is 500 g, not two packs.
                val sized = c.sizedAmount(text, old.name)?.parts?.entries?.singleOrNull()
                val measure =
                    when (sized?.let { BaseKey.decode(it.key) }) {
                        BaseKey.MASS -> QtyUnit.G
                        BaseKey.VOLUME -> QtyUnit.ML
                        else -> null
                    }
                val asFruit = shown != null && c.repository.merger.juiceAsFruit(old, UnitLocale.UK) !== old
                old.copy(
                    name = if (asFruit) shown.name else old.name,
                    quantity = if (measure != null) sized!!.value else probe.quantity,
                    quantityMax = probe.quantityMax.takeIf { measure == null },
                    quantityText = text.trim(),
                    unit = measure ?: if (bare) QuantityInput.keptUnit(shown?.unit) else probe.unit,
                    altQuantity = null,
                    altUnit = null,
                    // "(250g)" was what the amount before came to.
                    note = old.noteWithoutAmount,
                    // An amount the user typed settles any doubt about the amount (an unknown unit,
                    // a count times a count, a range, a number left in the name); a choice ("A or B") stays.
                    check = old.check && !aboutTheAmount(old.checkReason),
                    checkReason = old.checkReason?.takeIf { !aboutTheAmount(it) },
                )
            }
        }
        return true
    }

    /** A line flagged only for its choice, which the row shows as two buttons rather than "Check". */
    private fun isChoice(p: ParsedIngredient): Boolean = p.checkReason?.startsWith("\"A or B\"") == true && alternatives.nameOf(p) != null

    private fun aboutTheAmount(reason: String?): Boolean =
        reason != null && listOf("amount", "unit", "count", "range", "the fruit is listed").any { reason.contains(it) }

    /** Edit the source line; it is parsed again with the rule parser. [onKey] gets the row's new key. */
    fun editLine(
        lineId: Long,
        text: String,
        onKey: (String) -> Unit = {},
    ) = act {
        if (text.isBlank()) return@act
        replaceLine(lineId) { old -> c.ruleParser.parse(text).copy(section = old.section) }?.let(onKey)
    }

    /**
     * "Rename": the row's lines are read as [name] for this recipe only; the
     * ingredient library is unchanged. A name the library knows joins that
     * ingredient ("maple syrup"); any other becomes an item of its own. What was
     * decided for the row (in stock, an aisle move) goes with it. [onKey] gets the
     * row's new key.
     */
    fun rename(
        key: String,
        name: String,
        onKey: (String) -> Unit = {},
    ) = act {
        val n = name.trim().lowercase()
        val ids = preview?.incoming?.lines?.filter { it.target.mergeKey == key }?.map { it.recipeLineId }?.toSet()
        if (n.isEmpty() || ids.isNullOrEmpty()) return@act
        val to = c.repository.target(n).mergeKey
        if (to != key) {
            decisions.remove(key)?.let { decisions.putIfAbsent(to, it) }
            aisleMoves.remove(key)?.let { aisleMoves.putIfAbsent(to, it) }
        }
        // Claude's aisle was for the old name; and a named line needs no more checking.
        replaceLines(ids) { it.copy(name = n, aisleSuggestion = null, check = false, checkReason = null) }?.let(onKey)
    }

    private suspend fun replaceLine(
        lineId: Long,
        f: (ParsedIngredient) -> ParsedIngredient,
    ) = replaceLines(setOf(lineId), f)

    /** Returns the key of the row the first changed line now belongs to (it can change with the name). */
    private suspend fun replaceLines(
        lineIds: Set<Long>,
        f: (ParsedIngredient) -> ParsedIngredient,
    ): String? {
        val s = stored ?: return null
        val r = result ?: return null
        val lines = r.lines.toMutableList()
        val indices = s.lines.indices.filter { s.lines[it].first.id in lineIds && it in lines.indices }
        if (indices.isEmpty()) return null
        val origins = LineIdentity.originsOf(r)
        for (i in indices) {
            lines[i] = f(lines[i])
            // Claude goes on reading the recipe as written; this reading of the line stands over its.
            corrections[origins[i]] = LineCorrection(origins[i], lines[i])
        }
        val edited = r.copy(lines = lines, origins = origins)
        store(edited)
        result = edited
        changed = true
        recompute()
        // The recipe is stored again (new line ids) in the same order, so the line is found by index.
        return preview?.incoming?.lines?.getOrNull(indices.first())?.target?.mergeKey
    }

    /** The recipe's name, as shown on the Recipes tab. */
    fun setTitle(title: String) =
        act {
            val t = title.trim().take(200)
            val r = result ?: return@act
            if (t.isEmpty() || t == r.title) return@act
            val edited = r.copy(title = t)
            store(edited)
            result = edited
            changed = true
            recompute()
        }

    /** The cookbook it came from: book and page, either may be blank. */
    fun setBook(
        book: String,
        page: String,
    ) = act {
        val r = result ?: return@act
        val b = book.trim().take(ListRepository.MAX_BOOK).ifEmpty { null }
        val p = page.trim().take(ListRepository.MAX_PAGE).ifEmpty { null }
        if (b == r.book && p == r.page) return@act
        val edited = r.copy(book = b, page = p)
        store(edited)
        result = edited
        changed = true
        recompute()
    }

    /** "Add an ingredient": a line typed in, rule-parsed, at the end of the recipe. False when it names nothing ("250g"): said, not added. */
    fun addLine(text: String): Boolean {
        val t = text.trim()
        if (c.ruleParser.parse(t).name.isBlank()) {
            viewModelScope.launch { _events.send(UiMessage("Couldn't read “${t.take(40)}” as something to buy")) }
            return false
        }
        act {
            val r = result ?: return@act
            val origins = LineIdentity.originsOf(r)
            val origin = LineIdentity.next(t, origins + corrections.keys)
            // Its own source line, the next one: it is never a part of a line above it, however it reads.
            val line = c.ruleParser.parse(t).copy(sourceLine = r.rawLines.size)
            // A line the user typed is their reading of it, like an edit: it stands over Claude's, and is kept if
            // Claude's answer leaves it out (an answer to a call made before it was typed does).
            corrections[origin] = LineCorrection(origin, line)
            val edited = r.copy(lines = r.lines + line, rawLines = r.rawLines + t, origins = origins + origin)
            store(edited)
            result = edited
            changed = true
            recompute()
            preview?.incoming?.lines?.lastOrNull()?.target?.let { added ->
                _events.send(UiMessage("Added ${displayName(added).replaceFirstChar { it.uppercase() }} to ${added.aisle.displayName}"))
            }
        }
        return true
    }

    private fun displayName(t: NewItem): String = c.catalog.byId[t.catalogId ?: ""]?.name ?: t.displayName

    /** "Remove from recipe": the line goes from this recipe (the last one stays), with Undo. */
    fun removeLine(lineId: Long) =
        act {
            val s = stored ?: return@act
            val r = result ?: return@act
            val index = s.lines.indexOfFirst { it.first.id == lineId }
            if (index !in r.lines.indices || r.lines.size < 2) return@act
            val line = r.lines[index]
            val origins = LineIdentity.originsOf(r)
            val origin = origins[index]
            val was = corrections[origin]
            // What was decided for its row goes with the row if this is its last line ([recompute]): kept for Undo.
            val key = preview?.incoming?.lines?.firstOrNull { it.recipeLineId == lineId }?.target?.mergeKey
            val row = key?.let { RowChoice(it, decisions[it], aisleMoves[it]) }
            // The source line stays for Claude to read; the removal stands over its reading of this one only.
            corrections[origin] = LineCorrection(origin, line, removed = true)
            val edited =
                r.copy(
                    lines = r.lines.filterIndexed { i, _ -> i != index },
                    origins = origins.filterIndexed { i, _ -> i != index },
                )
            store(edited)
            result = edited
            changed = true
            recompute()
            val name = c.catalog.byId[c.repository.target(line.name).catalogId ?: ""]?.name ?: line.name
            _events.send(
                UiMessage(
                    "Removed ${name.replaceFirstChar { it.uppercase() }} from this recipe",
                    undo = { restoreLine(index, line, origin, was, row) },
                ),
            )
        }

    /** What was decided for the row [key] when a line of it was removed: at home or not, and an aisle for this time. */
    private class RowChoice(
        val key: String,
        val decision: RowDecision?,
        val aisle: AisleCode?,
    )

    /**
     * Undo of [removeLine]: that line (not another with the same text) back where it was, as it was, and its row as it
     * was decided ([row]) unless the row is here again and decided since.
     */
    private fun restoreLine(
        index: Int,
        line: ParsedIngredient,
        origin: LineOrigin,
        was: LineCorrection?,
        row: RowChoice?,
    ) = act {
        val r = result ?: return@act
        val origins = LineIdentity.originsOf(r)
        // Already back (a second Undo), or Claude has since returned it: nothing to restore.
        if (origin in origins || corrections[origin]?.removed != true) return@act
        if (was != null) corrections[origin] = was else corrections.remove(origin)
        if (row != null && row.key !in decisions) {
            row.decision?.let { decisions[row.key] = it }
            row.aisle?.let { aisleMoves.putIfAbsent(row.key, it) }
        }
        val at = index.coerceIn(0, r.lines.size)
        val lines = r.lines.toMutableList().also { it.add(at, line) }
        val edited = r.copy(lines = lines, origins = origins.toMutableList().also { it.add(at, origin) })
        store(edited)
        result = edited
        changed = true
        recompute()
    }

    /** The row's parse. */
    fun previewRow(key: String): PreviewRow? = preview?.rows?.firstOrNull { it.target.mergeKey == key }

    internal fun currentPreview(): Preview? = preview

    companion object {
        /**
         * Step AC: every reason a line is flagged ([com.robert4lyf.hypershop.core.parse.RuleParser],
         * [com.robert4lyf.hypershop.core.parse.Uncertainty], Claude's post-processing, [Meaning],
         * [com.robert4lyf.hypershop.core.parse.ClaudeAlignment], [com.robert4lyf.hypershop.importing.LineIdentity]) as
         * one plain sentence: what was assumed, and where to change it. Reasons it doesn't know (a new one) are shown
         * as they are. The table is in docs/design/simple-ux.md.
         */
        fun plainReason(reason: String): String =
            when {
                reason.startsWith("\"X and Y\"") -> "Read as one item; it may be two. Fix the recipe's text to split it"
                reason.startsWith("\"A or B\"") -> "The recipe offers a choice"
                reason.contains(" of\": the fruit is listed") -> "The whole fruit is listed for its ${reason.substringAfterLast("the ")}"
                reason == "an unknown unit" -> "A measure the app doesn't know: the amount may be off"
                reason == "a number after a name the catalogue does not know" -> "A number after the name was read as the amount"
                reason == "a zero amount" -> "No amount found"
                reason == "made from another recipe" -> "Made from another recipe: buy what that recipe needs"
                reason == "a count times a count" -> "Two amounts multiplied (like 2 × 400 g) into one total"
                reason.startsWith("Extra amount uses a different measure") -> "A second amount in another measure was left out"
                reason == "several items on one line" -> "Several items on one line, read as one"
                reason == "a range that goes down" -> "The recipe's range reads backwards"
                reason == "an amount left in the name" -> "A number stayed in the name"
                reason == "\"plus\" an amount of something else" -> "\"Plus\" another amount, added in"
                reason == "no ingredient name" -> "No ingredient name found"
                reason == "an amount it couldn't read" || reason == "an amount that made no sense" -> "No amount found"
                reason == "a name that reads like a sentence" -> "The name reads like a sentence"
                reason == Meaning.PART -> "Counted as one more to buy for the part asked for (like a yolk)"
                reason == Meaning.HEAPED -> "A heaped measure: the level amount is shown"
                reason == ClaudeAlignment.DISAGREE -> "The amount was read two ways; the one shown is a guess"
                reason == LineIdentity.CHECK_ALIGN -> "Your correction is kept; Claude read the line differently"
                else -> reason
            }

        /** "3-2", "3 – 2", "3 to 2": a range's two numbers as written. */
        private val BACKWARDS = Regex("""(\d+(?:[.,/]\d+)?)\s*(?:-|–|—|to|or)\s*(\d+(?:[.,/]\d+)?)""")

        /** No amount could be read: the row says so and offers the amount field (its sheet) one tap away. */
        fun noAmount(reason: String?): Boolean =
            reason == "an amount it couldn't read" || reason == "an amount that made no sense" || reason == "a zero amount"

        /** The recipe's own words help choose: quoted on the row only for these. */
        fun quoteHelps(reason: String?): Boolean =
            reason != null &&
                (
                    reason.startsWith("\"X and Y\"") || reason == "several items on one line" || reason == "an amount left in the name" ||
                        reason == "a number after a name the catalogue does not know" || reason == "a count times a count" ||
                        reason == "\"plus\" an amount of something else" || reason.startsWith("Extra amount uses")
                )

        const val STAGE_OPENING = "Opening…"

        const val STAGE_FETCHING = "Fetching the page…"
        const val STAGE_CLAUDE = "Reading with Claude…"
        const val STAGE_LINES = "Reading the lines…"

        /** How long a fetch may take before the screen offers pasting the lines instead. */
        const val SLOW_MS = 25_000L

        /** How many of the lines Claude left out are named. */
        private const val LEFT_OUT_SHOWN = 3
    }
}
