package com.robert4lyf.hypershop.core.parse

import java.text.Normalizer

/**
 * What a page, a paste or a keyboard puts in a line that nobody sees: a soft hyphen or a zero-width space inside a word
 * (where "butter" may break at the end of a line), a byte order mark, a direction mark, a stray control character; and
 * a letter written as two, its accent apart. Left in, the name is one no catalogue has, and on the screen it looks
 * exactly like the one it does have. One place for every way a line comes in: a page, a share, a paste, typed.
 */
object Unseen {
    /**
     * [s] without them, and composed (NFC: "e" and a grave accent are "è"; "½" stays "½"). Whitespace is kept as it
     * is, a tab or a line break too: what parts lines and words is the caller's.
     */
    fun without(s: String): String {
        var t = s
        if (t.any(::unseen)) t = t.filterNot(::unseen)
        return if (Normalizer.isNormalized(t, Normalizer.Form.NFC)) t else Normalizer.normalize(t, Normalizer.Form.NFC)
    }

    private fun unseen(c: Char): Boolean =
        when (Character.getType(c).toByte()) {
            // U+00AD, U+200B to U+200F, U+2060, U+FEFF and the rest of them.
            Character.FORMAT -> true
            Character.CONTROL -> !c.isWhitespace()
            else -> false
        }
}
