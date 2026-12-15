package com.robert4lyf.hypershop.core.merge

import kotlin.coroutines.cancellation.CancellationException

/**
 * What adding typed lines one at a time did: what [added] (the results of the lines that went on), and, when a write
 * failed, the lines still to add ([left], the failed one first) and the [failure]. A failed line wrote nothing (each
 * hand add is one transaction), so adding [left] again can never double what [added] holds.
 */
class AddRun<T>(
    val added: List<T>,
    val left: List<String>,
    val failure: Exception?,
)

/**
 * Adds [lines] in order with [add], which answers null for a line that is no item. A write that throws stops the run
 * where it is: the rest are kept for a retry. Cancellation is never caught.
 */
inline fun <T : Any> addEach(
    lines: List<String>,
    add: (String) -> T?,
): AddRun<T> {
    val added = ArrayList<T>()
    for ((i, line) in lines.withIndex()) {
        try {
            add(line)?.let { added += it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return AddRun(added, lines.drop(i), e)
        }
    }
    return AddRun(added, emptyList(), null)
}
