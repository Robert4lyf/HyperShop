package com.robert4lyf.hypershop.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.work.WorkManager
import com.robert4lyf.hypershop.BuildConfig
import com.robert4lyf.hypershop.backup.BackupManager
import com.robert4lyf.hypershop.catalog.IngredientLibrary
import com.robert4lyf.hypershop.claude.ClaudeClient
import com.robert4lyf.hypershop.claude.GuardedClaude
import com.robert4lyf.hypershop.claude.RingLog
import com.robert4lyf.hypershop.claude.Usage
import com.robert4lyf.hypershop.claude.UsageRecord
import com.robert4lyf.hypershop.core.catalog.Catalog
import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.parse.RuleParser
import com.robert4lyf.hypershop.core.sync.PayloadCap
import com.robert4lyf.hypershop.data.EpochMarker
import com.robert4lyf.hypershop.data.HyperShopDatabase
import com.robert4lyf.hypershop.data.ListRepository
import com.robert4lyf.hypershop.extract.FetchPolicy
import com.robert4lyf.hypershop.extract.SafeFetcher
import com.robert4lyf.hypershop.importing.HyperShopWorkerFactory
import com.robert4lyf.hypershop.importing.ImportInput
import com.robert4lyf.hypershop.importing.ImportJobs
import com.robert4lyf.hypershop.importing.ImportResult
import com.robert4lyf.hypershop.importing.Importer
import com.robert4lyf.hypershop.importing.ReviewGate
import com.robert4lyf.hypershop.importing.SharedText
import com.robert4lyf.hypershop.secrets.ApiKeyStore
import com.robert4lyf.hypershop.secrets.InMemoryApiKeyStore
import com.robert4lyf.hypershop.settings.Settings
import com.robert4lyf.hypershop.settings.settingsDataStore
import com.robert4lyf.hypershop.watch.NoWatchLink
import com.robert4lyf.hypershop.watch.WatchLink
import com.robert4lyf.hypershop.watch.WatchSyncCoordinator
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Start-up, as the UI and the background work wait on it ([AppContainer.startup]). */
enum class Startup { Starting, Recovering, Ready, Stuck }

sealed interface ShareOutcome {
    data class Review(
        val jobId: Long,
    ) : ShareOutcome

    /** [seq] tells two "no link" shares in a row apart (a StateFlow drops an equal value). */
    data class NoLink(
        val seq: Long,
    ) : ShareOutcome
}

/**
 * Hand-rolled dependency graph (the BangGym pattern): one object on the
 * Application, no Hilt. Tests build their own with an in-memory database, a
 * loosened fetch policy pointed at MockWebServer, and fakes.
 */
class AppContainer(
    val context: Context,
    val db: HyperShopDatabase = HyperShopDatabase.build(context),
    dataStore: DataStore<Preferences> = context.settingsDataStore,
    val apiKeyStore: ApiKeyStore = InMemoryApiKeyStore(),
    fetchPolicy: FetchPolicy = FetchPolicy.STRICT,
    claudeBaseUrl: String = "https://api.anthropic.com",
    val watchLink: WatchLink = NoWatchLink,
    /** Health Connect (Stage 4C); none unless the application wires the real one. */
    val healthLink: com.robert4lyf.hypershop.health.HealthLink = com.robert4lyf.hypershop.health.NoHealthLink,
    val clock: () -> Long = System::currentTimeMillis,
    val workManager: () -> WorkManager = { WorkManager.getInstance(context) },
) {
    val applicationScope: CoroutineScope =
        CoroutineScope(
            SupervisorJob() + Dispatchers.Default +
                CoroutineExceptionHandler { _, error -> Timber.e(error, "Uncaught in applicationScope") },
        )

    /** The bundled catalogue with your library edits applied (see [library]). */
    val catalog: Catalog = CatalogLoader.default.copy()

    /** Read before the repository and parsers are built, so they never see the catalogue without your edits. */
    val library = IngredientLibrary(File(context.filesDir, "library/edits.json"), catalog)

    /** The list epoch's restore guard (never backed up); [startUp] checks it, a backup restore rewrites it. */
    val epochMarker: EpochMarker = EpochMarker(context.noBackupFilesDir)

    // The shared list flow lives in the app's scope: the same lifetime as before, and an error in it is
    // logged by the scope's handler rather than lost on a bare one.
    val repository = ListRepository(db, catalog, clock, applicationScope)

    private val libraryWrites = kotlinx.coroutines.sync.Mutex()

    /**
     * Idempotent outbox replay. A failed file write stays queued, including across process death. An edit that is refused
     * (its name is another ingredient's now) always will be: it is dropped and said, never kept to fail at every start.
     */
    suspend fun flushLibraryEdits() {
        libraryWrites.lock()
        try {
            for (pending in repository.pendingLibraryEdits()) {
                val edit =
                    try {
                        kotlinx.serialization.json.Json.decodeFromString(
                            com.robert4lyf.hypershop.catalog.EntryEdit.serializer(),
                            pending.payload,
                        )
                    } catch (e: kotlinx.serialization.SerializationException) {
                        Timber.e(e, "An ingredient edit could not be read")
                        null
                    }
                val result = edit?.let { library.save(it, typed = false) }
                if (result is com.robert4lyf.hypershop.catalog.SaveResult.Taken) {
                    notice.value = "${result.name} is already ${result.by} in your ingredients, so its category wasn't changed"
                }
                repository.rekeyIfCatalogChanged()
                repository.completeLibraryEdit(pending.id)
            }
        } finally {
            libraryWrites.unlock()
        }
    }

    /** The weekly meal plan and Buy again (Release B): all writes through [repository]. */
    val planner = com.robert4lyf.hypershop.data.Planner(repository)
    val buyAgain = com.robert4lyf.hypershop.data.BuyAgain(repository)

    /** The meal log (Stage 4B): written only when a meal is logged, and read by its own screen. */
    val meals = com.robert4lyf.hypershop.data.MealLog(repository)

    /** The batches cooked of saved recipes (Stage 4F): begun only by logging a meal from one, or by hand. */
    val batches = com.robert4lyf.hypershop.data.CookedBatches(repository)

    /** Whether the app is on the screen ([com.robert4lyf.hypershop.ui.HyperShopApp] says). Nothing is sent to Health Connect otherwise. */
    val foreground = MutableStateFlow(false)

    /**
     * Sharing logged meals with Health Connect (Stage 4C, docs/design/health-connect.md): off until turned on in
     * Settings. It reads the meal log and writes none of it.
     */
    val health = com.robert4lyf.hypershop.data.HealthShare(repository, healthLink) { foreground.value }
    val settings = Settings(dataStore)
    val shopStart = com.robert4lyf.hypershop.shopping.ShopStart(this)
    val log = RingLog()
    val reviewGate = ReviewGate()
    val ruleParser = RuleParser(catalog)

    val claudeClient =
        ClaudeClient(
            apiKey = { apiKeyStore.get() },
            baseUrl = claudeBaseUrl,
            usageSink = { model, usage -> recordUsage(model, usage) },
            log = log,
        )

    val claude =
        GuardedClaude(
            client = claudeClient,
            guard = { settings.guard() },
            history = { usageHistory() },
            today = { today() },
        )

    /** Pages and recipe photos: the app's only fetches, both through the same checks. */
    val fetcher = SafeFetcher(fetchPolicy)

    /** W.4: "This is wrong" notes, on the phone until shared. */
    val wrongReports = com.robert4lyf.hypershop.importing.WrongReports(File(context.filesDir, "reports/wrong.txt"))

    /** Saved recipes' photos (the page's own, or one chosen), kept on the phone. */
    val recipePhotos by lazy { com.robert4lyf.hypershop.importing.RecipePhotos(context, fetcher, repository) }

    val importer =
        Importer(
            fetcher = fetcher,
            rules = ruleParser,
            claude = claude,
            hasKey = { apiKeyStore.get() != null },
            alwaysClaude = { settings.claudeAlways.first() },
        )

    val importJobs = ImportJobs(db.dao(), workManager, clock)

    val workerFactory = HyperShopWorkerFactory { this }

    /** Answers the watch and keeps it up to date (step 7.2). */
    val watchSync =
        WatchSyncCoordinator(
            link = watchLink,
            repository = repository,
            catalog = catalog,
            units = { settings.units.first() },
            scope = applicationScope,
            store = { settings.activeStore.first() },
            log = log::log,
            clock = clock,
            cap = PayloadCap(bytes = PayloadCap.FR245_BYTES, maxItems = PayloadCap.FR245_ITEMS),
            ready = { awaitReady() },
        )

    /**
     * Shares waiting for their review, in order. Held here, not in the UI, so a
     * rotation loses none; the UI opens the head when no review is showing and
     * then calls [reviewOpened].
     */
    val pendingReviews = MutableStateFlow<List<Long>>(emptyList())

    /**
     * The widget or the launcher shortcut asked for the shopping list, or its Add field (missing 7 of the review).
     * Kept (the latest only) until the app shell, composed once start-up is ready, takes it.
     */
    val entryRequests = MutableSharedFlow<com.robert4lyf.hypershop.EntryRequest>(replay = 1, extraBufferCapacity = 1)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun entryRequestHandled() = entryRequests.resetReplayCache()

    /** Backups and restores, one at a time ([BackupManager.recover] runs in [startUp]). */
    val backups by lazy { BackupManager(this, BuildConfig.VERSION_NAME) }

    /** A one-off app-wide notice (an interrupted restore's outcome); the UI shows it and clears it. */
    val notice = MutableStateFlow<String?>(null)

    fun queueReview(jobId: Long) {
        pendingReviews.update { if (jobId in it) it else it + jobId }
    }

    fun reviewOpened(jobId: Long) {
        pendingReviews.update { it - jobId }
    }

    /**
     * A share's outcome the UI has to show: "no link", or (from the debug screen)
     * a job to review. One at a time: the UI calls [shareHandled] once it has
     * acted on it, and the next that arrived meanwhile takes its place.
     */
    val shares = MutableStateFlow<ShareOutcome?>(null)
    private val waitingShares = ArrayDeque<ShareOutcome>()
    private var shareSeq = 0L

    private fun offer(outcome: ShareOutcome) {
        synchronized(waitingShares) { if (!shares.compareAndSet(null, outcome)) waitingShares.addLast(outcome) }
    }

    /** The UI has acted on [outcome]: the next waiting share, if any, is offered. */
    fun shareHandled(outcome: ShareOutcome) {
        synchronized(waitingShares) {
            if (shares.compareAndSet(outcome, null)) waitingShares.removeFirstOrNull()?.let { shares.value = it }
        }
    }

    /** Claude parses in flight, by job: a review reopened mid-call joins it rather than paying for a second. */
    private val parsesInFlight = HashMap<Long, Parse>()

    /** A call under way, and what it was asked to read when that is not the job's own recipe (lines pasted in its place). */
    private class Parse(
        val of: Any?,
        val answer: Deferred<ImportResult>,
    )

    /**
     * Runs [parse] in [applicationScope] (leaving the screen mid-call still records
     * the usage and keeps the answer), unless one is already running for [jobId] and the
     * same [of], which is returned instead: other lines pasted meanwhile are read for
     * themselves, and take the job over. [parse] is told whether it still has the job,
     * to ask before it saves. Cancelling a waiter never cancels the call.
     */
    fun claudeParse(
        jobId: Long,
        of: Any? = null,
        parse: suspend (current: () -> Boolean) -> ImportResult,
    ): Deferred<ImportResult> =
        synchronized(parsesInFlight) {
            parsesInFlight[jobId]?.takeIf { it.answer.isActive && it.of == of }?.answer ?: run {
                val mine = java.util.concurrent.atomic.AtomicReference<Parse>()
                val d = applicationScope.async(start = CoroutineStart.LAZY) { parse { parseInFlight(jobId) === mine.get()?.answer } }
                mine.set(Parse(of, d))
                parsesInFlight[jobId] = mine.get()
                d.invokeOnCompletion {
                    synchronized(parsesInFlight) { if (parsesInFlight[jobId]?.answer === d) parsesInFlight.remove(jobId) }
                }
                d.start()
                d
            }
        }

    /** The call reading [jobId]'s recipe now, if there is one. */
    fun parseInFlight(jobId: Long): Deferred<ImportResult>? = synchronized(parsesInFlight) { parsesInFlight[jobId]?.answer }

    /**
     * A share or a paste: queue the import, or say there was no link. Text with no
     * link but several lines is read as the ingredients themselves, offline here
     * (Claude runs on the review screen, as for a page). Returns the job, if any.
     */
    suspend fun importShared(
        text: String?,
        subject: String?,
    ): Long? {
        // A share that opens the app lands before start-up has finished: it waits, never writes into a restore.
        awaitReady()
        // Another app's words: a title that long is none, and is kept with the import.
        val title = subject?.trim()?.take(MAX_SUBJECT)?.takeIf { it.isNotEmpty() }
        val input = SharedText.parse(text, title)
        val id =
            if (input != null) {
                importJobs.enqueue(input)
            } else {
                val lines = SharedText.lines(text)
                if (lines == null) {
                    offer(ShareOutcome.NoLink(synchronized(waitingShares) { ++shareSeq }))
                    return null
                }
                val parsed = importer.fromLines(lines, title, allowClaude = false, model = settings.model.first())
                importJobs.enqueueReady(ImportInput("", title), parsed)
            }
        queueReview(id)
        return id
    }

    /** Now, as the clock on the wall here says it: the day, the minute and the zone a meal eaten now is logged under. */
    fun now(): com.robert4lyf.hypershop.core.nutrition.EatenAt =
        com.robert4lyf.hypershop.core.nutrition.EatenAt.at(clock(), ZoneId.systemDefault())

    /** The local calendar day, so "today" resets at your midnight. */
    fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(ZoneId.systemDefault()).toLocalDate()

    private suspend fun recordUsage(
        model: String,
        u: Usage,
    ) = repository.recordUsage(
        today().toString(),
        model,
        u.inputTokens,
        u.outputTokens,
        u.cacheWriteTokens,
        u.cacheReadTokens,
    )

    suspend fun usageHistory(): List<UsageRecord> =
        db.dao().usage().mapNotNull {
            // A row that names no day (a damaged backup, restored before they were checked) must not lock Settings.
            val day = runCatching { LocalDate.parse(it.date) }.getOrNull() ?: return@mapNotNull null
            UsageRecord(day, it.model, Usage(it.inputTokens, it.outputTokens, it.cacheWrite, it.cacheRead), it.calls)
        }

    /**
     * Where start-up is. Nothing reads or writes the list before [Startup.Ready]:
     * the UI shows a holding screen, the watch's messages wait in its inbox, and
     * shares and import workers wait in [awaitReady].
     */
    val startup = MutableStateFlow<Startup>(Startup.Starting)

    /** Suspends until start-up has finished; a stuck recovery keeps it waiting until the user decides. */
    suspend fun awaitReady() {
        startup.first { it == Startup.Ready }
    }

    fun startUp(marker: EpochMarker = epochMarker) {
        // The first frame waits for the theme setting; start reading the settings file now,
        // while the activity is still being created, rather than when it first asks.
        applicationScope.launch { settings.theme.first() }
        // The receiver first, so nothing the link hears is missed; it holds what it hears until ready.
        watchSync.start()
        watchLink.start()
        applicationScope.launch { prepare(marker) }
    }

    /**
     * In order: a restore the process died in (it decides what everything after
     * reads), the watch epoch the restore may have replaced, then the catalogue
     * re-key. Only then is the app ready; the tidying after it can run alongside use.
     */
    private suspend fun prepare(marker: EpochMarker) {
        try {
            startup.value = Startup.Recovering
            when (backups.recover()) {
                BackupManager.Recovery.FINISHED -> notice.value = "A restore was interrupted; it has been finished"
                BackupManager.Recovery.ROLLED_BACK -> notice.value = "A restore was interrupted; your data is as it was before it"
                BackupManager.Recovery.STUCK -> {
                    startup.value = Startup.Stuck
                    return
                }
                null -> Unit
            }
            // Still queued if the file can't be written now: no reason to keep the list from its owner.
            try {
                flushLibraryEdits()
            } catch (e: java.io.IOException) {
                Timber.e(e, "Ingredient edits wait for the next start")
            }
            repository.checkEpoch(marker)
            repository.rekeyIfCatalogChanged()
            importJobs.dropUnreadable()
            // Only now: an interrupted restore is resolved, so the photos it brought are named by the database
            // (or are not needed); and before Ready, so no restore (whose Undo needs the old photos) has started.
            runCatching {
                repository.retireOrphanNotes(clock())
                recipePhotos.sweep()
                backups.discardAllStaged()
            }.onFailure { Timber.w(it, "Photo sweep failed") }
        } catch (e: Exception) {
            Timber.e(e, "Start-up failed")
            startup.value = Startup.Stuck
            return
        }
        startup.value = Startup.Ready
        applicationScope.launch {
            repository.observeListRev().collect {
                runCatching { com.robert4lyf.hypershop.widget.ShoppingWidget.refresh(this@AppContainer) }
                    .onFailure { Timber.w(it, "Widget refresh failed") }
            }
        }
        applicationScope.launch { shareMeals() }
        repository.purgeDeleted()
        importJobs.finishDiscards()
        importJobs.finishThrowaways()
        repository.purgeOldJobs(clock() - JOB_KEEP_MS)
    }

    /**
     * Sends what is marked to Health Connect whenever a meal is marked (logged, changed, deleted, undone: each marks in
     * its own transaction) and whenever the app comes to the foreground, and at no other time: no timer, no worker.
     * A sync with nothing due does not call Health Connect, so a failure that is waiting its turn is not tried here.
     * Only started once start-up is ready. What is logged of a failure is its kind, never a meal.
     */
    private suspend fun shareMeals() {
        kotlinx.coroutines.flow.combine(health.marks, foreground) { marked, shown -> shown && marked > 0 }.collect { due ->
            if (due) {
                try {
                    health.sync()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w("Health Connect sync failed: %s", e.javaClass.simpleName)
                }
            }
        }
    }

    /** "Try again" on the stuck screen. */
    fun retryStartUp(marker: EpochMarker = epochMarker) {
        if (startup.value != Startup.Stuck) return
        applicationScope.launch { prepare(marker) }
    }

    /**
     * "Keep my data as it is": the interrupted restore is given up and the app
     * starts on what is there. The database was restored in one transaction, so
     * it is whole; only settings or ingredient edits may be from the other side.
     */
    fun abandonStuckRestore(marker: EpochMarker = epochMarker) {
        if (startup.value != Startup.Stuck) return
        applicationScope.launch {
            backups.abandonInterruptedRestore()
            prepare(marker)
        }
    }

    companion object {
        const val MAX_SUBJECT = 500

        /** Finished and failed jobs are purged after this. */
        private const val JOB_KEEP_MS = 7 * 24 * 60 * 60 * 1000L
    }
}
