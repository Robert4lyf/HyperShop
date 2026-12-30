package com.robert4lyf.hypershop.importing

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.robert4lyf.hypershop.data.ImportJobEntity
import com.robert4lyf.hypershop.data.ListDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class ImportInput(
    val url: String,
    val subject: String? = null,
    /** What else the share said, when it was more than a link: offered to pick from if the page gives nothing. */
    val lines: List<String> = emptyList(),
)

data class Job(
    val id: Long,
    val state: JobState,
    val input: ImportInput,
    val result: ImportResult?,
    val createdAt: Long,
)

/**
 * `ImportJob` rows: an import survives the process being killed between the
 * share and the review (PLAN §3.1). The "1 recipe ready to review" card reads
 * [ready].
 */
class ImportJobs(
    private val dao: ListDao,
    private val workManager: () -> WorkManager,
    private val clock: () -> Long,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun enqueue(input: ImportInput): Long {
        val id =
            dao.insertJob(
                ImportJobEntity(0, JobState.QUEUED.name, json.encodeToString(ImportInput.serializer(), input), null, null, clock()),
            )
        schedule(id)
        return id
    }

    /** Unique per job, so calling it again (see [ensureScheduled]) never runs a job twice. */
    private fun schedule(id: Long) {
        val req = OneTimeWorkRequestBuilder<ImportWorker>().setInputData(ImportWorker.input(id)).build()
        workManager().enqueueUniqueWork("import-$id", ExistingWorkPolicy.KEEP, req)
    }

    /**
     * A job still QUEUED when its review opens is scheduled again: the process may
     * have died between saving the job and handing it to WorkManager.
     */
    suspend fun ensureScheduled(id: Long) {
        if (dao.job(id)?.state == JobState.QUEUED.name) schedule(id)
    }

    /** The worker's claim; false when the job is already finished (a WorkManager re-run). */
    suspend fun claim(id: Long): Boolean = dao.claimJob(id) > 0

    /** A job that needs no fetch, straight to review (an edit, a typed or photographed recipe, the library). */
    suspend fun enqueueReady(
        input: ImportInput,
        result: ImportResult,
    ): Long =
        dao.insertJob(
            ImportJobEntity(
                0,
                JobState.READY.name,
                json.encodeToString(ImportInput.serializer(), input),
                stored(result).second,
                null,
                clock(),
            ),
        )

    suspend fun get(id: Long): Job? = dao.job(id)?.let(::map)

    /** The job once the worker is done with it (or null when there is no such job). */
    suspend fun awaitFinished(id: Long): Job? =
        dao.observeJob(id).first { it == null || (it.state != JobState.QUEUED.name && it.state != JobState.RUNNING.name) }?.let(::map)

    suspend fun setState(
        id: Long,
        state: JobState,
    ) {
        dao.setJobState(id, state.name)
    }

    suspend fun finish(
        id: Long,
        result: ImportResult,
    ) {
        val (kept, text) = stored(result)
        // One UPDATE, not a read then a write that could undo a concurrent change.
        dao.finishJob(id, stateFor(kept).name, text, kept.error?.name)
    }

    /**
     * [result] as the job keeps it, and as it reads back: never more than Android can read ([MAX_STORED_BYTES]). A
     * row over that can't be read at all, not even to say what is wrong with it, and [dropUnreadable] lets the whole
     * import go at the next start. So what a recipe can do without goes first: the method, which is only shown; then
     * lines from the end, half at a time. A recipe that long is no recipe, and what is left can be reviewed.
     */
    private fun stored(result: ImportResult): Pair<ImportResult, String> {
        fun text(r: ImportResult) = json.encodeToString(ImportResult.serializer(), r)
        var r = result
        var s = text(r)
        if (fits(s)) return r to s
        r = r.copy(steps = emptyList())
        s = text(r)
        var keep = maxOf(r.lines.size, r.rawLines.size, r.corrections.size, r.claudeBefore?.lines?.size ?: 0, r.leftOut.size)
        while (!fits(s) && keep > 0) {
            keep /= 2
            r =
                r.copy(
                    lines = r.lines.take(keep),
                    rawLines = r.rawLines.take(keep),
                    origins = r.origins.take(keep),
                    inStockLines = r.inStockLines.filter { it < keep },
                    corrections = r.corrections.take(keep),
                    leftOut = r.leftOut.take(keep),
                    claudeBefore = r.claudeBefore?.let { ReviewLines(it.lines.take(keep), it.origins.take(keep)) },
                )
            s = text(r)
        }
        if (fits(s)) return r to s
        // Something else is that long (nothing the app makes is): only what says which import this was.
        r = ImportResult(r.url?.take(MAX_KEPT), r.title?.take(MAX_KEPT), null, r.locale, r.method, error = ImportError.TOO_LARGE)
        return r to text(r)
    }

    /** In bytes as SQLite counts them (UTF-8): at most three for each of a string's chars, so most need no counting. */
    private fun fits(text: String): Boolean = text.length <= MAX_STORED_BYTES / 3 || text.toByteArray().size <= MAX_STORED_BYTES

    /**
     * Failed: nothing to come back for. A photo Claude still has to read (offline, busy) is ready: it may be the only copy.
     * So is a page that could not be had, or had no recipe: the review may have been left while it loaded, and a share
     * that then failed went without a word. Opened from the card it says why, and offers to try again or take the lines.
     */
    private fun stateFor(result: ImportResult): JobState {
        val waits = result.lines.isNotEmpty() || result.pageText != null || (result.photo != null && result.claudePending)
        return if (result.error in FOR_GOOD && !waits) JobState.FAILED else JobState.READY
    }

    /** The photos of recipes still to be read, by file name: [PhotoStore] keeps those however old they are. */
    suspend fun photosHeld(): Set<String> =
        listOf(JobState.READY, JobState.DISCARDING)
            .flatMap { dao.observeJobs(it.name).first() }
            .mapNotNull { j -> j.resultJson?.let(::read)?.photo?.let { File(it).name } }
            .toSet()

    /**
     * The worker's result: kept only while the job is still its to finish. A fetch
     * the review gave up on ([cancel]) has already moved on to pasted lines, and a
     * late result must not replace them.
     */
    suspend fun finishRun(
        id: Long,
        result: ImportResult,
    ) {
        val (kept, text) = stored(result)
        // One guarded UPDATE: a job the review has already moved on from (READY, DONE) is left alone, and one being
        // discarded takes the result, for Undo, and stays discarded.
        dao.finishRunningJob(id, stateFor(kept).name, text, kept.error?.name)
    }

    /** "Paste the ingredients" on a slow page: the fetch is stopped and the job waits, ready, for the lines. */
    suspend fun cancel(id: Long) {
        workManager().cancelUniqueWork("import-$id")
        setState(id, JobState.READY)
    }

    suspend fun done(id: Long) = setState(id, JobState.DONE)

    /** Cancelled on review, Undo still showing: off the ready card until Undo has passed or been tapped. */
    suspend fun discarding(id: Long) {
        val state = dao.job(id)?.state
        if (state == JobState.QUEUED.name || state == JobState.RUNNING.name) cutShort += id
        setState(id, JobState.DISCARDING)
    }

    /**
     * Undo: back on the ready card. A job cancelled while its page was still being fetched, and not fetched since,
     * has nothing to show, and came back as "No ingredient list found" (KNOWN_ISSUES #50): it is fetched again instead.
     */
    suspend fun restore(id: Long) {
        if (cutShort.remove(id) && dao.job(id)?.resultJson == null) {
            setState(id, JobState.QUEUED)
            val req = OneTimeWorkRequestBuilder<ImportWorker>().setInputData(ImportWorker.input(id)).build()
            workManager().enqueueUniqueWork("import-$id", ExistingWorkPolicy.REPLACE, req)
        } else {
            setState(id, JobState.READY)
        }
    }

    /** Jobs cancelled before the worker had finished, while their Undo shows (this process only). */
    private val cutShort = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

    /** At start-up: a discard whose Undo window the process did not live to see out is done with. */
    suspend fun finishDiscards() {
        for (j in dao.observeJobs(JobState.DISCARDING.name).first()) done(j.id)
    }

    /** Keeps the review screen's edits with the job, so Back and coming back shows them again. */
    suspend fun update(
        id: Long,
        result: ImportResult,
    ) = dao.updateJobResult(id, stored(result).second)

    /** [change] made to the result the job holds, with nothing landing in between. */
    suspend fun change(
        id: Long,
        change: (ImportResult?) -> ImportResult,
    ) = dao.changeJobResult(id) { held -> stored(change(held?.let(::read))).second }

    private fun read(resultJson: String): ImportResult? =
        runCatching { json.decodeFromString(ImportResult.serializer(), resultJson) }.getOrNull()

    /**
     * Before anything reads the jobs: one too big for Android to read back (a page whose title was megabytes long) is
     * let go. Reading it threw, and the Shopping tab, which lists what is ready to review, closed the app at every start.
     */
    suspend fun dropUnreadable() = dao.dropJobsOver(MAX_STORED_BYTES)

    /**
     * Start-up: edits and library re-adds left with Back before this was caught
     * (or by a process killed mid-review) leave the "ready to review" card.
     */
    suspend fun finishThrowaways() {
        for (e in dao.observeJobs(JobState.READY.name).first()) {
            val r = e.resultJson?.let(::read)
            if (r?.throwaway == true) done(e.id)
        }
    }

    /**
     * Jobs ready to review, for the list's card: their results are not decoded (a
     * page's text can be tens of KB and this re-emits with every job change).
     */
    val ready: Flow<List<Job>> = dao.observeJobs(JobState.READY.name).map { rows -> rows.map { map(it, withResult = false) } }

    private fun map(
        e: ImportJobEntity,
        withResult: Boolean = true,
    ) = Job(
        e.id,
        JobState.valueOf(e.state),
        json.decodeFromString(ImportInput.serializer(), e.inputRefs),
        e.resultJson?.takeIf { withResult }?.let { json.decodeFromString(ImportResult.serializer(), it) },
        e.createdAt,
    )

    companion object {
        /** Trying again, or later, changes nothing. */
        private val FOR_GOOD = setOf(ImportError.BLOCKED, ImportError.NOT_A_RECIPE, ImportError.PHOTO_NEEDS_KEY)

        /** Android reads a row into a window of 2 MB; an import is at most a few hundred KB. */
        const val MAX_STORED_BYTES = 1_500_000

        /** A title or an address of an import cut down to nothing else ([stored]). */
        private const val MAX_KEPT = 2_000
    }
}
