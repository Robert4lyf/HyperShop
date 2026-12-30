package com.robert4lyf.hypershop.ui.review

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Both options of "A or B", and what the review adds, can be read at the text sizes Android offers. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReviewLargeTextTest {
    @get:Rule val compose = createComposeRule()

    /** How its text was laid out. */
    private fun layout(n: SemanticsNode): TextLayoutResult? {
        val out = ArrayList<TextLayoutResult>()
        n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        return out.firstOrNull() ?: n.children.firstNotNullOfOrNull(::layout)
    }

    private fun readable() {
        fun row(
            key: String,
            choice: Choice? = null,
            home: Boolean = false,
        ) = ReviewRow(key, key, "2", home, false, AisleCode.PRODUCE, choice = choice)
        val rows =
            listOf(
                row("onion"),
                row("salt", home = true),
                row("vinegar", Choice(7, "white wine vinegar", "lemon juice")),
                row("stock", Choice(8, "chicken stock", "vegetable stock")),
            )
        val ui = ReviewUi("Weeknight chilli", 8, listOf(AisleCode.PRODUCE to rows), Badge.RULES, originalServings = 4)
        compose.setContent {
            HyperShopTheme(dynamicColor = false) { ReviewScreen(ui, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}, onLater = {}) }
        }
        for (tag in listOf("other-7", "other-8", "chosen-7")) {
            val text = layout(compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode())!!
            val said = text.layoutInput.text.text
            assertEquals("$tag is cut short", said.length, if (text.isLineEllipsized(0)) 0 else text.getLineEnd(0, visibleEnd = true))
        }
        assertTrue(
            "the summary runs down the side",
            layout(compose.onNodeWithTag("summary", useUnmergedTree = true).fetchSemanticsNode())!!.lineCount <= 2,
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi", fontScale = 1.3f)
    fun aSmallPhoneWithLargerText() = readable()

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", fontScale = 1.5f)
    fun largeText() = readable()

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", fontScale = 2f)
    fun theLargestText() = readable()
}
