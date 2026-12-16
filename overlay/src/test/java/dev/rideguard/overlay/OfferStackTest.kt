package dev.rideguard.overlay

import android.content.res.Configuration
import android.os.Looper
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import dev.rideguard.core.calculator.OfferCalculator
import dev.rideguard.core.model.DriverGoals
import dev.rideguard.core.model.RawOffer
import dev.rideguard.core.model.RidePlatform
import dev.rideguard.core.settings.CardSize
import dev.rideguard.core.settings.RateUnitStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfferStackTest {
    private val context get() = RuntimeEnvironment.getApplication()

    // Exercise actual panel and button geometry without putting offers over other apps.
    private class TestWindows(real: WindowManager) : WindowManager by real {
        val views = mutableListOf<View>()
        override fun addView(view: View, params: ViewGroup.LayoutParams) {
            views.add(view)
            view.layoutParams = params
        }
        override fun updateViewLayout(view: View, params: ViewGroup.LayoutParams) {
            assertTrue(view in views)
            view.layoutParams = params
        }
        override fun removeView(view: View) {
            views.remove(view)
        }
    }

    private fun offer(platform: RidePlatform, fare: Double) = OfferCalculator.evaluate(
        RawOffer(platform, fare, 6, 1.2, 35, 5.7, "en app"), DriverGoals())

    @Test
    fun replaceAndRemoveOnlyOnePlatform() {
        val windows = TestWindows(context.getSystemService(WindowManager::class.java))
        val controller = OfferOverlayController(context, windows)
        fun show(platform: RidePlatform, fare: Double) {
            controller.show(offer(platform, fare), null, platform.name, RateUnitStyle.ICONS, CardSize.STANDARD) {}
        }
        fun View.topOffset() = (layoutParams as WindowManager.LayoutParams).y
        try {
            show(RidePlatform.UBER, 10000.0)
            val first = windows.views.first()
            show(RidePlatform.CABIFY, 12000.0)
            val second = windows.views.filterIsInstance<LinearLayout>().last()
            val button = windows.views.filterIsInstance<ImageButton>().last()
            assertEquals(4, windows.views.size)
            assertTrue(second.topOffset() >= first.topOffset() + first.measuredHeight)
            val relative = button.topOffset() - second.topOffset()
            assertTrue(relative in 1 until second.measuredHeight)
            show(RidePlatform.UBER, 11000.0)
            assertEquals(4, windows.views.size)
            assertTrue(first !in windows.views && second in windows.views)
            controller.hide(RidePlatform.UBER)
            assertEquals(2, windows.views.size)
            assertEquals(first.topOffset(), second.topOffset())
            assertEquals(relative, button.topOffset() - second.topOffset())
            assertTrue(controller.isShowing(RidePlatform.CABIFY))
        } finally {
            controller.hideAll()
        }
        assertTrue(windows.views.isEmpty())
    }

    @Test
    fun threePlatformsFitAndMoveTogetherAfterMiddleRemoval() {
        val windows = TestWindows(context.getSystemService(WindowManager::class.java))
        val controller = OfferOverlayController(context, windows)
        val platforms = listOf(RidePlatform.CABIFY, RidePlatform.DIDI, RidePlatform.UBER)
        try {
            for (platform in platforms) {
                controller.show(offer(platform, 9000.0), null, null, RateUnitStyle.ICONS, CardSize.WIDE) {}
            }
            assertEquals(3, windows.views.size)
            fun View.offset() = (layoutParams as WindowManager.LayoutParams).y
            val middle = windows.views[1].offset()
            val last = windows.views.last()
            assertTrue(last.offset() >= middle + windows.views[1].measuredHeight)
            controller.hide(RidePlatform.DIDI)
            assertEquals(middle, last.offset())
            assertTrue(controller.isShowing(RidePlatform.CABIFY))
            assertTrue(controller.isShowing(RidePlatform.UBER))
        } finally {
            controller.hideAll()
        }
    }

    @Test
    fun eachPlatformExpiresOnItsOwnClock() {
        val windows = TestWindows(context.getSystemService(WindowManager::class.java))
        val controller = OfferOverlayController(context, windows)
        val clock = shadowOf(Looper.getMainLooper())
        controller.show(offer(RidePlatform.DIDI, 6000.0), null, null, RateUnitStyle.TEXT, CardSize.LARGE) {}
        clock.idleFor(5, TimeUnit.SECONDS)
        controller.show(offer(RidePlatform.CABIFY, 7500.0), null, null, RateUnitStyle.TEXT, CardSize.LARGE) {}
        clock.idleFor(13, TimeUnit.SECONDS)
        assertTrue(!controller.isShowing(RidePlatform.DIDI))
        assertTrue(controller.isShowing(RidePlatform.CABIFY))
        clock.idleFor(5, TimeUnit.SECONDS)
        assertTrue(windows.views.isEmpty())
    }

    @Test
    fun sizesFitNarrowScreensAndLargerAndroidText() {
        for (scale in listOf(1f, 1.5f, 2f)) {
            val local = context.createConfigurationContext(Configuration().apply { fontScale = scale })
            val width = (288 * local.resources.displayMetrics.density).toInt()
            for (style in RateUnitStyle.entries) {
                var previous = 0
                for (size in CardSize.entries) {
                    val panel = OfferCard(local, size).create(offer(RidePlatform.CABIFY, 12960.0),
                        style, hasZoneAction = true, preview = true)
                    panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                    panel.layout(0, 0, panel.measuredWidth, panel.measuredHeight)
                    assertTrue(panel.height >= previous)
                    previous = panel.height
                    val metrics = panel.getChildAt(1) as LinearLayout
                    assertTrue(metrics.right <= width)
                    for (i in 0 until metrics.childCount) {
                        val row = metrics.getChildAt(i) as LinearLayout
                        for (j in 0 until row.childCount) {
                            val child = row.getChildAt(j)
                            if (child !is android.widget.Space) assertTrue(child.right <= row.width && child.width > 0)
                            if (child is TextView) {
                                assertEquals(child.text.length, child.layout.getLineEnd(0))
                            }
                        }
                    }
                }
            }
        }
    }
}
