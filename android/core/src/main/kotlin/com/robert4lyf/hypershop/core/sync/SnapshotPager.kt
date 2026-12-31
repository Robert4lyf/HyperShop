package com.robert4lyf.hypershop.core.sync

/** One list item as the pager sees it. */
data class PagerItem(
    val id: Int,
    val name: String,
    val sub: String,
    val aisleCode: String,
    val done: Boolean,
    val rev: Int,
    /** When the item was last ticked (epoch ms), for the "ticked in the last 30 minutes" rule. */
    val tickedAt: Long? = null,
)

data class PagerAisle(
    val code: String,
    val name: String,
    val hidden: Boolean,
)

data class SnapshotInput(
    val epoch: Int,
    val listRev: Int,
    val ackedThrough: Int,
    /**
     * Non-ok results for the seqs this reply acks (those after the watch's
     * previous ackedThrough), in seq order. The watch reads a seq it was acked
     * without an exception as ok, so none of these may be dropped silently.
     */
    val ackExceptions: List<Pair<Int, OpResult>>,
    /** Aisles in store order. */
    val aisles: List<PagerAisle>,
    /** Items in store order (aisle order, then position). */
    val items: List<PagerItem>,
    val nowMs: Long,
    /** The aisle the watch was last ticking in, if known. Its DONE items are kept. */
    val currentAisle: String? = null,
    /**
     * A number this build alone carries (never 0 from the app): a page's slice depends
     * on the acks and the moment as well as the list, so the watch assembles pages of
     * one `lr` only from one build. 0 leaves it unsaid (the test vectors).
     */
    val build: Int = 0,
)

/**
 * Builds the paged snapshot (PLAN §3.6).
 *
 * Every page carries the envelope and the ack data — reserved first, so an
 * ack always fits. Aisles then items fill each page up to [PayloadCap.bytes].
 * When everything would need more than [PayloadCap.maxPages] pages, or is more
 * rows than [PayloadCap.maxItems], items are dropped in this order until it fits:
 *  1. DONE items, except those ticked in the last 30 minutes and those in the
 *     current aisle;
 *  2. every name shortened to 16 characters;
 *  3. unticked items, from the end of the store order.
 * Dropped items are counted in `more` ("+N on phone").
 *
 * Shorter names make no fewer rows, so what is over the row budget after step 1
 * goes by step 3's rule before step 2 is tried: the names are cut only for size.
 */
object SnapshotPager {
    const val RECENT_MS = 30 * 60 * 1000L
    const val SHORT_NAME = 16
    private const val MAX_AX = 64

    fun build(
        input: SnapshotInput,
        cap: PayloadCap = PayloadCap(),
    ): List<SnapshotPage> {
        val input = fittingAcks(input, cap)
        var items = input.items
        var dropped = 0
        paginate(input, items, dropped, cap)?.let { return it }

        // 1. Old DONE items outside the current aisle.
        val keep =
            items.filter {
                !it.done ||
                    (it.tickedAt != null && input.nowMs - it.tickedAt <= RECENT_MS) ||
                    it.aisleCode == input.currentAisle
            }
        dropped += items.size - keep.size
        items = keep
        paginate(input, items, dropped, cap)?.let { return it }

        // Rows over the watch's budget: no name is short enough to help, so they go as in step 3.
        if (items.size > cap.maxItems) {
            val within = items.toMutableList()
            while (within.size > maxOf(cap.maxItems, 0)) within.removeAt(lastToGo(within))
            dropped += items.size - within.size
            items = within
            paginate(input, items, dropped, cap)?.let { return it }
        }

        // 2. Short names.
        items = items.map { it.copy(name = it.name.take(SHORT_NAME)) }
        paginate(input, items, dropped, cap)?.let { return it }

        // 3. Unticked items from the end of the store order (DONE ones that
        //    survived step 1 stay: they are recent or in the current aisle).
        val list = items.toMutableList()
        while (list.isNotEmpty()) {
            list.removeAt(lastToGo(list))
            dropped++
            paginate(input, list, dropped, cap)?.let { return it }
        }
        return paginate(input, emptyList(), dropped, cap)
            ?: error("payload cap ${cap.bytes} cannot hold even the envelope and acks")
    }

    /** Step 3's next row to leave off: the last still to buy, or the last of all when none is. */
    private fun lastToGo(items: List<PagerItem>): Int = items.indexOfLast { !it.done }.takeIf { it >= 0 } ?: items.lastIndex

    /**
     * An ack-only page (`pgs = 0`): the reply to a batch that changed nothing.
     * Its exceptions are fitted like a full page's, so it never exceeds the cap.
     */
    fun ackOnly(
        epoch: Int,
        listRev: Int,
        ackedThrough: Int,
        ackExceptions: List<Pair<Int, OpResult>>,
        cap: PayloadCap = PayloadCap(),
    ): SnapshotPage {
        val fitted = fittingAcks(SnapshotInput(epoch, listRev, ackedThrough, ackExceptions, emptyList(), emptyList(), 0), cap)
        return SnapshotPage(epoch, listRev, fitted.ackedThrough, fitted.ackExceptions, 0, 0, emptyList(), 0, emptyList(), 0)
    }

    /**
     * Ack exceptions take at most half of the room a page has left after the
     * bare envelope, so they can never crowd out the list. When they don't all
     * fit, the oldest that do are sent and ackedThrough is lowered to just before
     * the first one left out: the watch settles what was acked, with the right
     * results, and resends the rest, which the phone acks again from its history.
     * (Dropping an exception instead would make the watch read that op as ok.)
     */
    private fun fittingAcks(
        input: SnapshotInput,
        cap: PayloadCap,
    ): SnapshotInput {
        val ax = input.ackExceptions.sortedBy { it.first }
        if (ax.isEmpty()) return input

        fun envelope(acks: List<Pair<Int, OpResult>>) =
            size(SnapshotPage(input.epoch, input.listRev, input.ackedThrough, acks, 0, cap.maxPages, emptyList(), 0, emptyList(), 0))
        val bare = envelope(emptyList())
        val budget = (cap.bytes - bare) / 2
        var n = minOf(ax.size, MAX_AX)
        while (n > 0 && envelope(ax.take(n)) - bare > budget) n--
        if (n == ax.size) return input.copy(ackExceptions = ax)
        val through = minOf(input.ackedThrough, ax[n].first - 1)
        return input.copy(ackedThrough = through, ackExceptions = ax.take(n))
    }

    /** Pages for exactly these items, or null when more than maxPages would be needed or they are over the row budget. */
    private fun paginate(
        input: SnapshotInput,
        items: List<PagerItem>,
        dropped: Int,
        cap: PayloadCap,
    ): List<SnapshotPage>? {
        if (items.size > cap.maxItems) return null
        // Only aisles with something shown; `left` still counts every unticked
        // item, so the watch can show "+N on phone" for what was left off.
        val left = input.items.filter { !it.done }.groupingBy { it.aisleCode }.eachCount()
        val shownCodes = items.map { it.aisleCode }.toSet()
        val aisles =
            input.aisles.filter { it.code in shownCodes }.map {
                SnapAisle(it.code, it.name, left[it.code] ?: 0, it.hidden)
            }
        val aisleIndex = aisles.withIndex().associate { it.value.code to it.index }
        val snapItems =
            items.mapNotNull { i ->
                aisleIndex[i.aisleCode]?.let { SnapItem(i.id, i.name, i.sub, it, i.done, i.rev) }
            }
        // An item whose aisle the caller left out of `aisles` cannot be shown; it still counts as left off.
        val more = dropped + (items.size - snapItems.size)
        val ax = input.ackExceptions.takeLast(MAX_AX)

        val pages = mutableListOf<SnapshotPage>()
        var ai = 0
        var ii = 0
        while (ai < aisles.size || ii < snapItems.size || pages.isEmpty()) {
            if (pages.size >= cap.maxPages) return null
            var page =
                SnapshotPage(
                    input.epoch, input.listRev, input.ackedThrough, ax, pages.size, 0, emptyList(), ai, emptyList(), more,
                    build = input.build,
                )
            if (size(page) > cap.bytes) return null
            while (ai < aisles.size) {
                val next = page.copy(aisles = page.aisles + aisles[ai])
                if (size(next) > cap.bytes) break
                page = next
                ai++
            }
            if (ai == aisles.size) {
                while (ii < snapItems.size) {
                    val next = page.copy(items = page.items + snapItems[ii])
                    if (size(next) > cap.bytes) break
                    page = next
                    ii++
                }
            }
            if (page.aisles.isEmpty() && page.items.isEmpty() && (ai < aisles.size || ii < snapItems.size)) {
                return null // a single entry is bigger than a page
            }
            pages += page
        }
        val n = pages.size
        // `pgs` is filled in last; it can only grow the page by a digit, so leave headroom.
        return pages.map { it.copy(pages = n) }.takeIf { all -> all.all { size(it) <= cap.bytes } }
    }

    fun size(p: SnapshotPage): Int = PayloadSize.of(WatchCodec.encodePage(p.copy(pages = maxOf(p.pages, 1))))
}
