package com.robert4lyf.hypershop.importing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Share payloads in the shapes each app sends (EXTRA_TEXT, EXTRA_SUBJECT).
 * Reconstructed from the apps' documented behaviour; Hand-off A checks real ones.
 */
class SharedTextTest {
    private fun url(
        text: String?,
        subject: String? = null,
    ) = SharedText.parse(text, subject)?.url

    @Test
    fun chromeSendsTheBareUrlAndTheTitleAsSubject() {
        val i = SharedText.parse("https://www.bbcgoodfood.com/recipes/chilli-con-carne-recipe", "Chilli con carne recipe | BBC Good Food")
        assertEquals("https://www.bbcgoodfood.com/recipes/chilli-con-carne-recipe", i!!.url)
        assertEquals("Chilli con carne recipe | BBC Good Food", i.subject)
    }

    @Test
    fun firefoxAndSamsungPutTheTitleBeforeTheUrl() {
        assertEquals(
            "https://www.recipetineats.com/chicken-chow-mein/",
            url("Chicken Chow Mein | RecipeTin Eats\nhttps://www.recipetineats.com/chicken-chow-mein/"),
        )
        assertEquals(
            "https://www.allrecipes.com/recipe/24074/alysias-basic-meat-lasagna/",
            url("Alysia's Basic Meat Lasagna https://www.allrecipes.com/recipe/24074/alysias-basic-meat-lasagna/?utm_source=share"),
        )
    }

    @Test
    fun instagramAndYouTubeTrackingIsStrippedButOtherParamsKept() {
        assertEquals("https://www.instagram.com/reel/C9xYz/", url("https://www.instagram.com/reel/C9xYz/?igsh=MWQ1ZGUxMzBkMA=="))
        assertEquals("https://www.instagram.com/p/AbC/", url("https://www.instagram.com/p/AbC/?igshid=abc&utm_medium=copy_link"))
        assertEquals("https://youtu.be/dQw4w9WgXcQ?si=Xy12", url("https://youtu.be/dQw4w9WgXcQ?si=Xy12"))
        assertEquals(
            "https://www.youtube.com/watch?v=abc&t=30#comments",
            url("Watch this https://www.youtube.com/watch?utm_campaign=x&v=abc&t=30#comments"),
        )
    }

    @Test
    fun prosePunctuationAndBracketsAroundTheUrl() {
        assertEquals("https://example.com/cake", url("Try this (https://example.com/cake)."))
        assertEquals("https://en.wikipedia.org/wiki/Bread_(food)", url("See https://en.wikipedia.org/wiki/Bread_(food), it's good"))
        assertEquals("https://a.example/x", url("first https://a.example/x then https://b.example/y"))
    }

    @Test
    fun httpIsTriedAsHttpsOtherSchemesIgnoredAndASubjectThatIsJustTheUrlIsNoTitle() {
        assertEquals("https://example.com/recipe", url("http://example.com/recipe"))
        assertNull(url("content://media/1 or file:///sdcard/x.html"))
        assertNull(url("no link here"))
        assertNull(url(null))
        assertNull(SharedText.parse("https://example.com/r", "https://example.com/r")!!.subject)
        assertEquals("Https for beginners", SharedText.parse("https://example.com/r", "Https for beginners")!!.subject)
    }

    @Test
    fun textWithNoLinkButSeveralLinesIsTheIngredientsThemselves() {
        assertEquals(listOf("2 eggs", "100 g flour"), SharedText.lines(" 2 eggs \n\n100 g flour\n"))
        assertNull("one line is a search, not a recipe", SharedText.lines("just some words"))
        assertNull("a link wins", SharedText.lines("Pancakes\nhttps://example.com/pancakes"))
        assertNull(SharedText.lines(null))
    }

    @Test
    fun linesBesideALinkGoWithIt() {
        assertEquals(listOf("2 eggs", "100g flour"), SharedText.parse("2 eggs\n100g flour https://a.example/x\n")!!.lines)
        assertEquals(emptyList<String>(), SharedText.parse("Chicken Chow Mein | RecipeTin Eats\nhttps://a.example/x")!!.lines)
    }

    /** [hunt-23] A soft hyphen, a zero-width space or a byte order mark in shared lines is no part of an ingredient's name. */
    @Test
    fun whatNobodySeesInSharedLinesIsNoPartOfThem() {
        assertEquals(listOf("100 g butter", "2 eggs"), SharedText.lines("100 g but\u00ADter\n\uFEFF2\u200B eggs\n\u200B"))
        assertEquals(
            listOf("Nan's cake", "100 g butter"),
            SharedText.parse("Nan's cake\n100 g but\u00ADter\nhttps://example.com/cake")!!.lines,
        )
        // A letter and its accent apart are the letter; a fraction stays a fraction.
        assertEquals(
            listOf("200 ml cr\u00e8me fra\u00eeche", "\u00bd tsp salt"),
            SharedText.lines("200 ml cre\u0300me frai\u0302che\n\u00bd tsp salt"),
        )
    }

    /** [hunt-23] Lines pasted or typed are cleaned and capped as shared ones are: 300 of them, 500 characters each. */
    @Test
    fun pastedAndTypedLinesAreCleanedAndCappedAsSharedOnesAre() {
        assertEquals(listOf("100 g butter", "2 eggs"), SharedText.tidy(listOf("  100 g but\u00ADter ", "\u200B", "", "2 eggs")))
        val many = SharedText.tidy((1..400).map { "$it ${"x".repeat(600)}" })
        assertEquals(300, many.size)
        assertTrue(many.all { it.length == 500 })
        // One line is a recipe when it is typed, though not when it is shared.
        assertEquals(listOf("2 eggs"), SharedText.tidy(listOf("2 eggs")))
        assertNull(SharedText.lines("2 eggs"))
    }
}
