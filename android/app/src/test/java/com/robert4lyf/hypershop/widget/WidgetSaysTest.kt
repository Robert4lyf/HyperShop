package com.robert4lyf.hypershop.widget

import android.appwidget.AppWidgetManager
import android.os.Looper
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.HyperShopApplication
import com.robert4lyf.hypershop.R
import com.robert4lyf.hypershop.core.merge.UnitsSetting
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/** The widget says what the list does: its units, bought is not empty, and what couldn't be found is not to buy. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = HyperShopApplication::class)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class WidgetSaysTest {
    private fun <T> run(b: suspend () -> T): T {
        var r: Result<T>? = null
        CoroutineScope(Dispatchers.IO).launch { r = runCatching { b() } }
        val end = System.currentTimeMillis() + 10_000
        while (r == null && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        return r!!.getOrThrow()
    }

    @Test
    fun whatTheListSays() {
        val app = ApplicationProvider.getApplicationContext<HyperShopApplication>()
        val c = app.container
        val manager = shadowOf(AppWidgetManager.getInstance(app))
        val widget = manager.createWidget(ShoppingWidget::class.java, R.layout.shopping_widget)

        fun says(): Pair<String, String> {
            run { ShoppingWidget.refresh(c) }
            shadowOf(Looper.getMainLooper()).idle()
            return manager.getViewFor(widget).findViewById<TextView>(R.id.widget_items).let { "${it.text}" to "${it.contentDescription}" }
        }
        run { c.awaitReady() }
        assertEquals("Your list is empty. Tap Add item to start." to "Shopping list is empty. Open HyperShop", says())
        val (mince, rice) =
            run {
                val half = QtyBase.of(Rational.of(500), QtyUnit.G, UnitLocale.UK)
                c.repository.manualAdd("beef mince", half, QtyUnit.G) to c.repository.manualAdd("rice", half, QtyUnit.G)
            }
        assertEquals("Open the shopping list, 2 to buy", says().second)
        run {
            c.settings.setUnits(UnitsSetting.IMPERIAL)
            c.repository.unitsChanged()
        }
        assertTrue(says().first, "lb" in says().first)
        run { c.repository.markUnavailable(rice) }
        assertEquals("Open the shopping list, 1 to buy", says().second)
        assertTrue(says().first, "rice" !in says().first)
        run { c.repository.tick(mince) }
        val nothing = "Nothing left to buy · 1 not found"
        assertEquals("$nothing\nTap to open the list" to "Open the shopping list. $nothing", says())
        run { c.repository.tick(rice) }
        assertEquals("All bought\nTap to open the list" to "Open the shopping list. All bought", says())
    }
}
