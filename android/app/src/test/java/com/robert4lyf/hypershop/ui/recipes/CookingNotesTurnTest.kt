package com.robert4lyf.hypershop.ui.recipes

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Cooking notes half typed when the phone is turned: not left, so not saved over what was there. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CookingNotesTurnTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val got = mutableListOf<String>()

    private fun type() {
        compose.setContent { HyperShopTheme(dynamicColor = false) { CookingNotes("Simmer", onSave = { got += it }) } }
        compose.onNodeWithTag("cooking-notes").performTextReplacement("Simmer, then")
        compose.waitForIdle()
    }

    @Test
    fun turningThePhoneSavesNothing() {
        type()
        compose.activityRule.scenario.recreate()
        assertEquals(emptyList<String>(), got)
    }

    /** Android may close an app in the background without a word to it. */
    @Test
    fun anotherAppOverItSavesThemOnce() {
        type()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertEquals(listOf("Simmer, then"), got)
    }

    @Test
    fun closingThePageSavesThem() {
        type()
        compose.activityRule.scenario.moveToState(Lifecycle.State.DESTROYED)
        assertEquals(listOf("Simmer, then"), got)
    }
}
