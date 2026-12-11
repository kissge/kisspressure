package do_.eki.yo.kisspressure

import do_.eki.yo.kisspressure.ScreenTimeAccumulator.Companion.ACTIVITY_PAUSED
import do_.eki.yo.kisspressure.ScreenTimeAccumulator.Companion.ACTIVITY_RESUMED
import do_.eki.yo.kisspressure.ScreenTimeAccumulator.Companion.SCREEN_NON_INTERACTIVE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenTimeAccumulatorTest {
    private val day = 1_000_000L
    private val x = "com.twitter.android"
    private val yt = "com.google.android.youtube"

    private fun acc(vararg events: AppEvent) = ScreenTimeAccumulator(day).apply { events.forEach(::process) }

    @Test
    fun sumsSessionsPerApp() {
        val a =
            acc(
                AppEvent(x, ACTIVITY_RESUMED, day + 0),
                AppEvent(x, ACTIVITY_PAUSED, day + 100),
                AppEvent(yt, ACTIVITY_RESUMED, day + 100),
                AppEvent(yt, ACTIVITY_PAUSED, day + 300),
                AppEvent(x, ACTIVITY_RESUMED, day + 300),
                AppEvent(x, ACTIVITY_PAUSED, day + 350),
            )
        assertEquals(150L, a.usageOf(x, day + 1000))
        assertEquals(200L, a.usageOf(yt, day + 1000))
        assertNull(a.current)
    }

    @Test
    fun countsRunningSessionUpToNow() {
        val a = acc(AppEvent(x, ACTIVITY_RESUMED, day + 10))
        assertEquals(x, a.current)
        assertEquals(90L, a.usageOf(x, day + 100))
    }

    @Test
    fun activitySwitchInsideSameAppKeepsCounting() {
        // 新しい画面の RESUMED が古い画面の PAUSED より先に来ても途切れない
        val a =
            acc(
                AppEvent(x, ACTIVITY_RESUMED, day + 0, "Home"),
                AppEvent(x, ACTIVITY_RESUMED, day + 50, "Detail"),
                AppEvent(x, ACTIVITY_PAUSED, day + 50, "Home"),
            )
        assertEquals(x, a.current)
        assertEquals(100L, a.usageOf(x, day + 100))
    }

    @Test
    fun leavingAfterInAppNavigationStopsCounting() {
        val a =
            acc(
                AppEvent(x, ACTIVITY_RESUMED, day + 0, "Home"),
                AppEvent(x, ACTIVITY_PAUSED, day + 50, "Home"),
                AppEvent(x, ACTIVITY_RESUMED, day + 50, "Detail"),
                AppEvent(x, ACTIVITY_PAUSED, day + 80, "Detail"),
                AppEvent("launcher", ACTIVITY_RESUMED, day + 80, "Launcher"),
            )
        assertEquals("launcher", a.current)
        assertEquals(80L, a.usageOf(x, day + 100))
    }

    @Test
    fun screenOffStopsCounting() {
        val a =
            acc(
                AppEvent(x, ACTIVITY_RESUMED, day + 0),
                AppEvent(null, SCREEN_NON_INTERACTIVE, day + 40),
            )
        assertNull(a.current)
        assertEquals(40L, a.usageOf(x, day + 100))
    }

    @Test
    fun onlyCountsTimeAfterMidnight() {
        val a =
            acc(
                AppEvent(x, ACTIVITY_RESUMED, day - 500),
                AppEvent(x, ACTIVITY_PAUSED, day + 30),
            )
        assertEquals(30L, a.usageOf(x, day + 100))
    }
}
