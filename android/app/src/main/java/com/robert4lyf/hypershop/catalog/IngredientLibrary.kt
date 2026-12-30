package com.robert4lyf.hypershop.catalog

import com.robert4lyf.hypershop.backup.BackupFileValidator
import com.robert4lyf.hypershop.core.catalog.Catalog
import com.robert4lyf.hypershop.core.catalog.CatalogEntry
import com.robert4lyf.hypershop.core.catalog.CatalogKey
import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.catalog.DisplayPolicy
import com.robert4lyf.hypershop.core.catalog.Retired
import com.robert4lyf.hypershop.core.merge.Display
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.Rational
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/** One ingredient as you edited or added it: it replaces the bundled entry with the same id. */
@Serializable
data class EntryEdit(
    val id: String,
    val name: String,
    val plural: String,
    val synonyms: List<String> = emptyList(),
    val aisle: String,
    val shoppingUnit: String = "",
    val displayPolicy: String = DisplayPolicy.COUNT.name,
    val gramsPerCup: Double? = null,
    val packNote: String? = null,
    /** Added by you rather than an edit of a bundled ingredient. */
    val custom: Boolean = false,
    /** Ingredient ids it can be swapped for. */
    val swaps: List<String> = emptyList(),
    /** Always use this ingredient id instead. */
    val replaceWith: String? = null,
    /** Its group within the aisle ("Herbs"), or none. */
    val group: String? = null,
    /** "Grams per cup" was cleared: the bundled weight is not wanted (an edit from before there was one says nothing). */
    val noCupWeight: Boolean = false,
) {
    fun toEntry(): CatalogEntry =
        CatalogEntry(
            id = id,
            name = name,
            plural = plural,
            synonyms = synonyms,
            aisle = runCatching { AisleCode.valueOf(aisle) }.getOrDefault(AisleCode.OTHER),
            staple = false,
            shoppingUnit = shoppingUnit,
            displayPolicy = runCatching { DisplayPolicy.valueOf(displayPolicy) }.getOrDefault(DisplayPolicy.COUNT),
            // Never nothing: a list row with cups and grams to add up divides by it.
            gramsPerCup = gramsPerCup?.takeIf { weighs(it) }?.let { Rational.fromDouble(it) },
            packNote = packNote?.takeIf { it.isNotBlank() },
            swaps = swaps,
            replaceWith = replaceWith,
            group = group?.trim()?.takeIf { it.isNotEmpty() },
        )

    companion object {
        /**
         * Whether [gramsPerCup] is a weight at all. Amounts are kept to the thousandth ([Rational.fromDouble]), so
         * 0.0004 is nothing: it passed as "more than 0", and the list then divided by zero every time it was drawn.
         */
        fun weighs(gramsPerCup: Double): Boolean = gramsPerCup.isFinite() && Rational.fromDouble(gramsPerCup) > Rational.ZERO

        fun of(
            e: CatalogEntry,
            custom: Boolean = false,
        ) = EntryEdit(
            e.id,
            e.name,
            e.plural,
            e.synonyms,
            e.aisle.name,
            e.shoppingUnit,
            e.displayPolicy.name,
            e.gramsPerCup?.toDouble(),
            e.packNote,
            custom,
            e.swaps,
            e.replaceWith,
            e.group,
        )
    }
}

/** Why an edit was refused. */
sealed interface SaveResult {
    data class Saved(
        val id: String,
    ) : SaveResult

    data object NoName : SaveResult

    /** A name or synonym already belongs to another ingredient. */
    data class Taken(
        val name: String,
        val by: String,
    ) : SaveResult
}

/**
 * Your edits to the ingredient catalogue: kept in a small JSON file (backed up
 * with the app's data) and applied on top of the bundled catalogue in [catalog],
 * which every parser and the list read. The file is read once, at start-up, before
 * anything uses the catalogue. The effective catalogue's version changes with the
 * edits, so the list's re-key (ListRepository.rekeyIfCatalogChanged) picks them up.
 */
class IngredientLibrary(
    private val file: File,
    private val catalog: Catalog,
    private val base: Catalog = CatalogLoader.default,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private val _edits = MutableStateFlow(read())

    /** By id: edited bundled ingredients and the ones you added. */
    val edits: StateFlow<Map<String, EntryEdit>> = _edits

    init {
        apply(_edits.value)
    }

    fun isBundled(id: String): Boolean = base.byId.containsKey(id)

    /** The bundled version of an ingredient, for "Reset". */
    fun original(id: String): CatalogEntry? = base.byId[id]

    /**
     * Saves [edit] (a new ingredient when its id is blank). [typed] false: made from an entry to change one thing about
     * it (its category, how it is sold), so another word of it that has since become an ingredient of yours is left to
     * that one, not a reason to refuse.
     */
    suspend fun save(
        edit: EntryEdit,
        typed: Boolean = true,
    ): SaveResult =
        lock.withLock {
            val name = edit.name.trim().take(BackupFileValidator.MAX_NAME).trim()
            if (name.isEmpty()) return@withLock SaveResult.NoName
            val id = edit.id.ifBlank { newId(name) }
            val custom = !isBundled(id)
            val clean =
                edit.copy(
                    id = id,
                    name = name,
                    plural = edit.plural.trim().take(BackupFileValidator.MAX_NAME).ifEmpty { name },
                    synonyms =
                        edit.synonyms.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { CatalogKey.of(it) }
                            .filter { n -> typed || catalog.lookup(n).let { it == null || it.id == id } },
                    shoppingUnit = edit.shoppingUnit.trim().take(BackupFileValidator.MAX_UNIT),
                    packNote = edit.packNote?.trim()?.take(BackupFileValidator.MAX_NOTE)?.takeIf { it.isNotEmpty() },
                    custom = custom,
                    // The form shows the weight in use, so none there means none is wanted.
                    noCupWeight = edit.gramsPerCup == null && base.byId[id]?.gramsPerCup != null,
                )
            for (n in listOf(clean.name, clean.plural) + clean.synonyms) {
                val other = catalog.lookup(n)
                if (other != null && other.id != id) return@withLock SaveResult.Taken(n, other.name)
            }
            val next = _edits.value + (id to clean)
            write(next)
            SaveResult.Saved(id)
        }

    /**
     * A backup restore: these edits and no others. Each is cleaned as [save]
     * would clean it, but nothing is refused: the backup was written by this
     * code from a library that passed those checks.
     */
    suspend fun replaceAll(edits: List<EntryEdit>) =
        lock.withLock {
            val next =
                edits
                    .filter { it.id.isNotBlank() && it.name.isNotBlank() }
                    .associateBy { it.id }
                    .mapValues {
                            (id, e) ->
                        e.copy(custom = !isBundled(id), name = e.name.trim(), plural = e.plural.trim().ifEmpty { e.name.trim() })
                    }
            write(next)
        }

    /**
     * Back to the bundled version, or gone if you added it. An ingredient you added
     * that other edits swap for or use instead is forgotten by them too: a backup
     * must not name an ingredient that is no longer there.
     */
    suspend fun reset(id: String) =
        lock.withLock {
            if (id !in _edits.value) return@withLock
            val rest = _edits.value - id
            val gone = !isBundled(id)
            write(
                if (!gone) {
                    rest
                } else {
                    rest.mapValues { (_, e) ->
                        if (id !in e.swaps && e.replaceWith != id) {
                            e
                        } else {
                            e.copy(swaps = e.swaps - id, replaceWith = e.replaceWith?.takeIf { it != id })
                        }
                    }
                },
            )
        }

    /**
     * Undo of deleting an ingredient you added: the edits in [was] (as they were before [reset]) swap for [id], or use
     * it instead, again. Only what [reset] took from them: an edit changed since keeps its changes, one that has gone
     * stays gone. Nothing unless [id] is there again (an edit must not name an ingredient that isn't), and no "use
     * instead" that would now go round in a circle.
     */
    suspend fun pointBackTo(
        id: String,
        was: List<EntryEdit>,
    ) = lock.withLock {
        val now = _edits.value
        if (id !in now) return@withLock
        val next = now.toMutableMap()
        for (w in was) {
            val cur = now[w.id] ?: continue
            val swaps =
                when {
                    id !in w.swaps || id in cur.swaps -> cur.swaps
                    // Untouched since: in its old place.
                    cur.swaps == w.swaps - id -> w.swaps
                    else -> cur.swaps + id
                }
            val instead = cur.replaceWith ?: id.takeIf { w.replaceWith == id && !catalog.replacementsLead(id, w.id) }
            next[w.id] = cur.copy(swaps = swaps, replaceWith = instead)
        }
        if (next != now) write(next)
    }

    private suspend fun write(next: Map<String, EntryEdit>) {
        withContext(Dispatchers.IO) {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            // Flushed to disk before it takes the file's place: a rename alone can
            // survive a power cut while the new contents don't, leaving an empty file.
            FileOutputStream(tmp).use { out ->
                out.write(json.encodeToString(ListSerializer(EntryEdit.serializer()), next.values.sortedBy { it.id }).toByteArray())
                out.fd.sync()
            }
            if (!tmp.renameTo(file)) {
                throw IOException("Could not replace the ingredient library; the original was kept")
            }
        }
        // The catalogue first: anything reacting to [edits] then reads the new entries.
        apply(next)
        _edits.value = next
    }

    /** At start-up, on the main thread (the file is small). Never throws: an unreadable library is an empty one. */
    private fun read(): Map<String, EntryEdit> {
        if (!file.exists()) return emptyMap()
        val text =
            try {
                file.readText()
            } catch (e: IOException) {
                Timber.w(e, "Could not read the ingredient library")
                return emptyMap()
            }
        return try {
            mended(json.decodeFromString(ListSerializer(EntryEdit.serializer()), text), base).associateBy { it.id }
        } catch (e: SerializationException) {
            // Kept aside rather than overwritten by the next save, so the edits aren't lost without a trace.
            val kept = File(file.parentFile, file.name + ".corrupt")
            val moved = file.renameTo(kept)
            Timber.e(e, "Ingredient library unreadable; %s", if (moved) "kept as ${kept.name}" else "could not move it aside")
            emptyMap()
        }
    }

    private fun apply(edits: Map<String, EntryEdit>) {
        val entries =
            base.entries.map { b -> edits[b.id]?.let { edited(b, it) } ?: b } +
                edits.values.filter { !isBundled(it.id) }.map { it.toEntry() }
        catalog.replace(versionFor(edits), entries)
    }

    /**
     * The bundled entry [b] as [edit] has it. What one weighs is not on the form, so an edit doesn't hold it: the bundled
     * weight still counts 450 g of onions, and where one is the pack (a halloumi) it is the pack the edit says. Nor does
     * an edit made before the bundled entry had a cup weight: that one is used until it has its own, or is cleared.
     */
    private fun edited(
        b: CatalogEntry,
        edit: EntryEdit,
    ): CatalogEntry {
        val e = edit.toEntry()
        val bundledPack = b.packNote?.let(Display::packSize)
        val onePack = b.gramsEach != null && bundledPack == b.gramsEach to BaseKey.MASS
        return e.copy(
            gramsEach = if (onePack) e.packNote?.let(Display::packSize)?.takeIf { it.second == BaseKey.MASS }?.first else b.gramsEach,
            gramsPerCup = e.gramsPerCup ?: b.gramsPerCup.takeIf { !edit.noCupWeight },
        )
    }

    private fun versionFor(edits: Map<String, EntryEdit>): String {
        if (edits.isEmpty()) return base.version
        val text = json.encodeToString(ListSerializer(EntryEdit.serializer()), edits.values.sortedBy { it.id })
        val hash = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        return "${base.version}+${hash.take(12)}"
    }

    private fun newId(name: String): String {
        val slug = CatalogKey.of(name).replace(Regex("[^a-z0-9]+"), "_").take(MAX_SLUG).trim('_').ifEmpty { "item" }
        var id = "user_$slug"
        var n = 2
        while (catalog.byId.containsKey(id) || id in _edits.value) id = "user_${slug}_${n++}"
        return id
    }

    companion object {
        private const val MAX_SLUG = 60

        /** Edits as an older version could have left them, put right the one way each can be. */
        fun mended(
            edits: List<EntryEdit>,
            base: Catalog = CatalogLoader.default,
        ): List<EntryEdit> = withoutRings(withoutSplitNames(withoutRetired(edits), base), base).map { withARealCupWeight(it) }

        /**
         * "Grams per cup" above nothing but too small to be a weight (0.0004) was taken until December 2026, and no
         * backup takes it now: it is none given.
         */
        private fun withARealCupWeight(e: EntryEdit): EntryEdit =
            if (e.gramsPerCup == null || e.gramsPerCup <= 0 || !e.gramsPerCup.isFinite() || EntryEdit.weighs(e.gramsPerCup)) {
                e
            } else {
                e.copy(gramsPerCup = null)
            }

        /**
         * An edit of an ingredient the catalogue has retired ([Retired]) goes with it, and one that swaps for it, or uses it
         * instead, means what is bought now. An edit of that one answers to the words that came with it.
         */
        fun withoutRetired(edits: List<EntryEdit>): List<EntryEdit> {
            val kept = edits.filterNot { it.id in Retired.into }
            return kept.map { e ->
                val taken = kept.filter { it.id != e.id }.flatMap { listOf(it.name, it.plural) + it.synonyms }
                val has = (taken + e.name + e.plural + e.synonyms).map(CatalogKey::of).toSet()
                e.copy(
                    synonyms = e.synonyms + Retired.words[e.id].orEmpty().filter { CatalogKey.of(it) !in has },
                    swaps = e.swaps.map { Retired.into[it] ?: it }.filter { it != e.id }.distinct(),
                    replaceWith = e.replaceWith?.let { Retired.into[it] ?: it }?.takeIf { it != e.id },
                )
            }
        }

        /**
         * "Always use instead" that comes round to where it started (three "Always" swaps, before that was caught) names
         * nothing to use, and no backup takes it. The first of each ring is let go; the rest then end somewhere.
         */
        fun withoutRings(
            edits: List<EntryEdit>,
            base: Catalog = CatalogLoader.default,
        ): List<EntryEdit> {
            val to = edits.associateTo(HashMap()) { it.id to it.replaceWith }

            fun next(id: String): String? = to[id] ?: base.byId[id]?.replaceWith
            return edits.map { e ->
                val seen = HashSet<String>()
                var at: String? = next(e.id)
                while (at != null && at != e.id && seen.add(at)) at = next(at)
                if (at != e.id) return@map e
                to[e.id] = null
                e.copy(replaceWith = null)
            }
        }

        /**
         * An edit holds every other word its ingredient had when it was made. One the catalogue has since given an
         * entry of its own ("chipotle paste", once chipotle in adobo's) is dropped from the edit: a word belongs to one
         * ingredient, and a backup holding both would be refused.
         */
        fun withoutSplitNames(
            edits: List<EntryEdit>,
            base: Catalog = CatalogLoader.default,
        ): List<EntryEdit> {
            val ids = edits.map { it.id }.toSet()
            return edits.map { e ->
                e.copy(synonyms = e.synonyms.filter { n -> base.lookup(n).let { it == null || it.id == e.id || it.id in ids } })
            }
        }
    }
}
