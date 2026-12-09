package org.yamabell.app

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.yamabell.core.Mode
import org.yamabell.core.RunState

@RunWith(AndroidJUnit4::class)
class IntegrationTest {

    @Test
    fun bundledOfficialSnapshotSupportsOfflineAreaQueries() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = BearStore(context)
        assertTrue(store.areas("zh-Hans").any { it.code == "19" && it.title == "山梨县" })

        val yamanashi = store.query("19", null, 5, HistoryWindow.ALL, "ja")
        assertEquals("0.1.0", yamanashi.version)
        assertEquals(Instant.parse("2026-11-30T08:57:17Z"), yamanashi.releasedAt)
        assertEquals(9, yamanashi.count)
        assertEquals(4, yamanashi.meshCount)
        assertEquals("partial", yamanashi.coverage)

        val nagaoka = store.query("15202", null, 5, HistoryWindow.ALL, "en")
        assertEquals(8, nagaoka.count)
        assertTrue(nagaoka.reports.all { it.source.contains("Nagaoka") })
        assertEquals("none", store.query("13", null, 5, HistoryWindow.ALL, "ja").coverage)
    }

    @Test
    fun timerServiceCanShareStartPauseResumeAndStop() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity {
                Control.send(it, BellAction.STOP)
                Control.change { settings -> settings.copy(mode = Mode.TIMER, interval = 2) }
                Control.send(it, BellAction.TOGGLE)
            }
            waitFor(RunState.RUNNING)
            scenario.onActivity { Control.send(it, BellAction.TOGGLE) }
            waitFor(RunState.PAUSED)
            scenario.onActivity { Control.send(it, BellAction.TOGGLE) }
            waitFor(RunState.RUNNING)
            scenario.onActivity { Control.send(it, BellAction.STOP) }
            waitFor(RunState.STOPPED)
        }
    }

    private fun waitFor(status: RunState) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (Control.state.status != status && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(100)
        }
        assertEquals(status, Control.state.status)
    }
}
