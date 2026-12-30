package com.robert4lyf.hypershop.core.sync

/**
 * A conservative estimate of a payload's size on the Connect IQ wire.
 *
 * The real serialiser is not documented, so this over-counts: a type tag per
 * value, 4 bytes per Int, 8 per Long, a length prefix and terminator per
 * string, a count per container, plus a fixed envelope overhead. The true
 * limit for the Forerunner 245 is measured by the payload probe at Hand-off B
 * and fed back in as [PayloadCap.bytes].
 */
object PayloadSize {
    const val ENVELOPE_OVERHEAD = 16

    fun of(payload: Any?): Int = ENVELOPE_OVERHEAD + value(payload)

    private fun value(v: Any?): Int =
        1 +
            when (v) {
                null -> 0
                is Boolean -> 1
                is Int, is Short, is Byte, is Float -> 4
                is Long, is Double -> 8
                is String -> 2 + v.toByteArray(Charsets.UTF_8).size + 1
                is List<*> -> 4 + v.sumOf { value(it) }
                is Map<*, *> -> 4 + v.entries.sumOf { value(it.key) + value(it.value) }
                else -> throw IllegalArgumentException("not a Connect IQ type: ${v::class}")
            }
}

/**
 * The largest payload the phone will send, how many pages a snapshot may use, and how many
 * rows it may show: the bytes are what one message can carry, the rows what the watch can
 * hold of the whole list at once.
 */
data class PayloadCap(
    val bytes: Int = DEFAULT_BYTES,
    val maxPages: Int = DEFAULT_MAX_PAGES,
    val maxItems: Int = NO_ROW_BUDGET,
) {
    companion object {
        /** "Low hundreds of bytes" (BangGym's notes); replaced by the probe's measurement. */
        const val DEFAULT_BYTES = 384

        /**
         * The Forerunner 245, measured by the payload probe at Hand-off B: 4096 B
         * arrived both ways, the probe's largest size, so the true limit is higher.
         * Half of that, for headroom on the watch's heap while it parses a page.
         */
        const val FR245_BYTES = 2048
        const val DEFAULT_MAX_PAGES = 16

        /** No row budget: the pages alone bound the list (the test vectors, and anything that is not a 245). */
        const val NO_ROW_BUDGET = Int.MAX_VALUE

        /**
         * The Forerunner 245's rows. An estimate, not measured on a watch: its app gets 128 KB
         * in all (garmin/README.md), it holds the list on screen while the next one is put
         * together from its pages, and 16 pages of 2048 B would otherwise let several hundred
         * rows through. A shop longer than this shows "+N on phone" for the rest.
         */
        const val FR245_ITEMS = 120
    }
}
