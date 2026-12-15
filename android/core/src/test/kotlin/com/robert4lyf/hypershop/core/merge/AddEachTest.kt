package com.robert4lyf.hypershop.core.merge

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.coroutines.cancellation.CancellationException

/** The typed Add field's lines, one write each: a failed write keeps the rest for a retry and repeats nothing. */
class AddEachTest {
    @Test
    fun everyLineIsAddedInOrder() {
        val run = addEach(listOf("2 lemons", "milk", "???")) { if (it == "???") null else it.length }
        assertEquals(listOf(8, 4), run.added)
        assertNull(run.failure)
        assertTrue(run.left.isEmpty())
    }

    @Test
    fun aFailedWriteKeepsTheLineAndTheRestForARetry() {
        val written = mutableListOf<String>()
        var fail = true

        fun write(line: String): String {
            if (line == "milk" && fail) throw IllegalStateException("database or disk is full")
            written += line
            return line
        }
        val lines = listOf("2 lemons", "milk", "3 eggs")
        val first = addEach(lines, ::write)
        assertEquals(listOf("2 lemons"), first.added)
        assertEquals(listOf("milk", "3 eggs"), first.left)
        assertEquals("database or disk is full", first.failure?.message)

        // The retry adds only what is left: nothing is written twice.
        fail = false
        val retry = addEach(first.left, ::write)
        assertNull(retry.failure)
        assertEquals(listOf("2 lemons", "milk", "3 eggs"), written)
    }

    @Test
    fun aFailureOnTheOnlyLineLeavesItWhole() {
        val run = addEach(listOf("2 lemons")) { _: String -> throw java.io.IOException("no space left") }
        assertTrue(run.added.isEmpty())
        assertEquals(listOf("2 lemons"), run.left)
    }

    @Test
    fun cancellationIsNotACaughtFailure() {
        assertThrows(CancellationException::class.java) {
            addEach(listOf("a", "b")) { _: String -> throw CancellationException("cancelled") }
        }
    }
}
