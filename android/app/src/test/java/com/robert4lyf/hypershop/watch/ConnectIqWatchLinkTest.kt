package com.robert4lyf.hypershop.watch

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [hunt-23] What coming back to the app does to the watch link. The link itself talks to Garmin's SDK and has no
 * tests; this is the decision it makes, on its own.
 */
class ConnectIqWatchLinkTest {
    private fun resume(
        state: WatchLinkState,
        started: Boolean = true,
        sdkReady: Boolean = true,
        asking: Boolean = false,
    ) = retriesOnResume(started, sdkReady, state, asking)

    /**
     * [hunt-23] Garmin Connect did not say whether the watch has the app: the link stayed "connected" until the
     * process died. Coming back to the app asks again.
     */
    @Test
    fun aWatchWhoseAppNeverAnsweredIsAskedAgain() {
        assertTrue(resume(WatchLinkState.CONNECTED))
        // The app may have been installed on the watch in between.
        assertTrue(resume(WatchLinkState.NOT_INSTALLED))
    }

    /** [hunt-23] One question at a time: turning the screen on and off must not pile them up. */
    @Test
    fun notWhileTheQuestionIsStillOut() {
        assertFalse(resume(WatchLinkState.CONNECTED, asking = true))
        assertFalse(resume(WatchLinkState.NOT_INSTALLED, asking = true))
    }

    /** [hunt-23] A working link is left alone, and a watch that is away comes back by the SDK's own events. */
    @Test
    fun nothingForAWorkingLinkOrAWatchThatIsAway() {
        assertFalse(resume(WatchLinkState.APP_READY))
        assertFalse(resume(WatchLinkState.DISCONNECTED))
        // The SDK is still starting: it attaches when it is ready.
        for (state in WatchLinkState.entries) assertFalse("$state", resume(state, sdkReady = false))
    }

    /** As before: an SDK that failed or shut down is started again, whatever the state says. */
    @Test
    fun aLinkThatIsDownStartsOver() {
        for (state in WatchLinkState.entries) {
            assertTrue("$state", resume(state, started = false, sdkReady = false))
            assertTrue("$state", resume(state, started = false, sdkReady = false, asking = true))
        }
    }
}
