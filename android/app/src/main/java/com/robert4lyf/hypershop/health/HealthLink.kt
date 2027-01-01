package com.robert4lyf.hypershop.health

import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import com.robert4lyf.hypershop.data.HealthStore
import com.robert4lyf.hypershop.data.NoHealthStore

/**
 * Health Connect as the app needs it: what the sync uses ([HealthStore]), and the two things only a screen can do,
 * which are to ask for the permission and to open Health Connect's own settings.
 */
interface HealthLink : HealthStore {
    /**
     * Asks Health Connect for the one permission, to write nutrition, and answers whether it is held. Launched only
     * by a tap on the page's own switch or its "Allow again".
     */
    fun askToWrite(): ActivityResultContract<Unit, Boolean>

    /** Health Connect's own page for this app's data, or null where there is none to open. */
    fun manage(context: Context): Intent?
}

/** No Health Connect: what the app has until one is wired (and in most tests). */
object NoHealthLink : HealthLink, HealthStore by NoHealthStore {
    override fun askToWrite(): ActivityResultContract<Unit, Boolean> =
        object : ActivityResultContract<Unit, Boolean>() {
            override fun createIntent(
                context: Context,
                input: Unit,
            ) = Intent()

            override fun parseResult(
                resultCode: Int,
                intent: Intent?,
            ) = false
        }

    override fun manage(context: Context): Intent? = null
}
