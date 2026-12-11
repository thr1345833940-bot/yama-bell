package org.yamabell.app

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.yamabell.core.Mode
import org.yamabell.core.RunState

@RunWith(AndroidJUnit4::class)
class BellWidgetTest {

    @Test
    fun defaultWidgetUsesTheSpaceBelowTheResumeButton() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view = render(instrumentation.targetContext, 280, 120, paused)
            assertEquals(View.VISIBLE, view.findViewById<View>(R.id.widget_stop).visibility)
            assertEquals(View.VISIBLE, view.findViewById<View>(R.id.widget_controls).visibility)
            assertEquals(View.GONE, view.findViewById<View>(R.id.widget_extra).visibility)
            val button = view.findViewById<TextView>(R.id.toggle)
            val mode = view.findViewById<TextView>(R.id.widget_mode)
            val tone = view.findViewById<TextView>(R.id.widget_tone)
            assertTrue(mode.top + mode.height > 0)
            assertEquals(tone.height, mode.height)
            assertTrue(tone.text.isNotBlank())
            assertTrue(view.findViewById<View>(R.id.widget_controls).bottom >= view.height - dp(view.context, 6))
            assertEquals(languageContext(view.context).getText(R.string.resume), button.text)
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 31)
    fun aWideShortWidgetKeepsStopAndGivesTheButtonRowTheRemainingHeight() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val sizes = Bundle().apply {
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(260f, 104f)))
            }
            val view = render(context, 260, 104, paused, sizes)
            assertEquals(View.GONE, view.findViewById<View>(R.id.widget_controls).visibility)
            val stop = view.findViewById<TextView>(R.id.widget_stop)
            assertEquals(View.VISIBLE, stop.visibility)
            assertTrue(stop.height >= dp(context, 48))
            assertEquals(view.findViewById<TextView>(R.id.toggle).height, stop.height)
        }
    }

    @Test
    fun compactAndExpandedWidgetsUseTheirOwnControlRows() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val compact = render(context, 108, 86, paused)
            assertEquals(View.GONE, compact.findViewById<View>(R.id.widget_stop).visibility)
            assertEquals(View.GONE, compact.findViewById<View>(R.id.widget_controls).visibility)
            val expanded = render(context, 280, 180, paused)
            assertEquals(View.VISIBLE, expanded.findViewById<View>(R.id.widget_extra).visibility)
            assertTrue(expanded.findViewById<View>(R.id.widget_open).height > 0)
        }
    }

    @Test
    fun widgetButtonsResumeAndStopTheActualService() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            try {
                scenario.onActivity {
                    Control.send(it, BellAction.STOP)
                    Control.change { settings -> settings.copy(mode = Mode.TIMER) }
                    Control.send(it, BellAction.TOGGLE)
                }
                waitFor(RunState.RUNNING)
                scenario.onActivity { Control.send(it, BellAction.TOGGLE) }
                waitFor(RunState.PAUSED)
                scenario.onActivity {
                    val widget = render(it, 280, 120, Control.state)
                    assertTrue(widget.findViewById<View>(R.id.toggle).performClick())
                }
                waitFor(RunState.RUNNING)
                scenario.onActivity {
                    val widget = render(it, 280, 120, Control.state)
                    assertTrue(widget.findViewById<View>(R.id.widget_stop).performClick())
                }
                waitFor(RunState.STOPPED)
            } finally {
                scenario.onActivity { Control.send(it, BellAction.STOP) }
            }
        }
    }

    private fun render(context: Context, width: Int, height: Int, state: BellState, options: Bundle = Bundle().apply {
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
    }): View {
        val view = BellWidget.views(context, 123, options, state).apply(context, FrameLayout(context))
        val pixelsWide = dp(context, width)
        val pixelsTall = dp(context, height)
        view.measure(View.MeasureSpec.makeMeasureSpec(pixelsWide, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(pixelsTall, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, pixelsWide, pixelsTall)
        return view
    }

    private fun waitFor(status: RunState) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (Control.state.status != status && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(100)
        }
        assertEquals(status, Control.state.status)
    }

    private fun dp(context: Context, dp: Int) = (context.resources.displayMetrics.density * dp + .5f).toInt()

    private val paused = BellState(status = RunState.PAUSED, settings = BellSettings(mode = Mode.MELODY))
}
