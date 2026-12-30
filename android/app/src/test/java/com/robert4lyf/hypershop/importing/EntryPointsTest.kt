package com.robert4lyf.hypershop.importing

import android.content.Context
import android.content.Intent
import android.text.SpannableString
import android.util.Xml
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class EntryPointsTest {
    @Test
    fun aShareWithStyledTextIsRead() {
        val link = "https://example.com/recipe"
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, SpannableString(link) as CharSequence)
        assertEquals(link, SharedText.extra(share, Intent.EXTRA_TEXT))
        assertNull(SharedText.extra(share, Intent.EXTRA_SUBJECT))
    }

    /** The build that is published is the debug one, whose package has a suffix: its "Add item" shortcut must open it. */
    @Test
    fun theLauncherShortcutOpensThisApp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val x = ctx.resources.getXml(R.xml.shortcuts)
        while (x.next() != XmlPullParser.END_DOCUMENT) {
            if (x.eventType != XmlPullParser.START_TAG || x.name != "intent") continue
            val opens = Intent.parseIntent(ctx.resources, x, Xml.asAttributeSet(x)).component
            assertEquals(ctx.packageName, opens?.packageName)
            assertEquals("com.robert4lyf.hypershop.MainActivity", opens?.className)
            return
        }
        throw AssertionError("no shortcut")
    }
}
