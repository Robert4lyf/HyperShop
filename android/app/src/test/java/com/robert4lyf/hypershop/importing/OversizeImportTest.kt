package com.robert4lyf.hypershop.importing

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.data.ImportJobEntity
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.awaitJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A row over 2 MB can't be read on Android, and the Shopping tab reads the imports at every start. (The throw itself
 * needs Robolectric's native SQLite, which can't run beside the other tests: KNOWN_ISSUES 4.)
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class OversizeImportTest {
    @Test
    fun aPageWithAHugeTitleIsAnImportLikeAnyOther() {
        val pages = MockWebServer().apply { start() }
        try {
            val c = TestContainer.create(pages)
            val html =
                """<html><head><title>${"a".repeat(2_500_000)}</title><script type="application/ld+json">{"@type":"Recipe",""" +
                    """"recipeIngredient":["200g sugar","2 eggs"]}</script></head><body></body></html>"""
            pages.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody(html))
            val job = runBlocking { c.awaitJob(c.importJobs.enqueue(ImportInput(pages.url("/r").toString()))) }
            assertEquals(500, job.result!!.title!!.length)
        } finally {
            pages.shutdown()
        }
    }

    @Test
    fun oneStoredBeforeTitlesWereCutIsLetGoAtStartUp() =
        runBlocking {
            val c = TestContainer.create()
            val lines = c.ruleParser.parseLines(listOf("2 eggs"))
            val fine =
                c.importJobs.enqueueReady(
                    ImportInput("", "Fine"),
                    ImportResult(null, "Fine", null, UnitLocale.METRIC, "MANUAL", lines),
                )
            val huge = ImportResult(null, "a".repeat(2_500_000), null, UnitLocale.METRIC, "MANUAL", lines)
            // Written as it was then, past [ImportJobs], which keeps nothing that big now.
            val json = Json.encodeToString(ImportResult.serializer(), huge)
            c.db.dao().insertJob(ImportJobEntity(0, JobState.READY.name, """{"url":""}""", json, null, c.clock()))
            assertEquals(2, c.importJobs.ready.first().size)
            c.importJobs.dropUnreadable()
            assertEquals(listOf(fine), c.importJobs.ready.first().map { it.id })
        }
}
