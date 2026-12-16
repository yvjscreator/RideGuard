package dev.rideguard.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import dev.rideguard.core.calculator.OfferCalculator
import dev.rideguard.core.model.DriverGoals
import dev.rideguard.core.model.RawOffer
import dev.rideguard.core.model.RidePlatform
import dev.rideguard.core.settings.RateUnitStyle
import dev.rideguard.overlay.OfferCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferTabsTest {
    @Test
    fun previewAndLiveCardReserveTheSameSpace() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val width = (320 * context.resources.displayMetrics.density).toInt()
        instrumentation.runOnMainSync {
            for ((platform, name) in listOf(RidePlatform.CABIFY to "Cabify",
                RidePlatform.UBER to "Uber", RidePlatform.DIDI to "DiDi")) {
                val evaluation = OfferCalculator.evaluate(
                    RawOffer(platform, 12960.0, 6, 1.2, 35, 5.7, "en app"), DriverGoals())
                val hasZone = platform != RidePlatform.DIDI
                for (style in RateUnitStyle.entries) {
                    fun card(preview: Boolean) = OfferCard(context).create(evaluation, style,
                        hasZoneAction = hasZone, preview = preview).apply {
                        measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                        layout(0, 0, measuredWidth, measuredHeight)
                    }
                    val preview = card(true)
                    val live = card(false)
                    assertEquals(preview.width, live.width)
                    assertEquals(preview.height, live.height)
                    val tabs = preview.getChildAt(0) as android.widget.LinearLayout
                    assertEquals(if (hasZone) 2 else 1, tabs.childCount)
                    assertEquals("Solicitud de $name", tabs.getChildAt(0).contentDescription)
                    assertTrue(tabs.right <= preview.getChildAt(1).left)
                    if (hasZone) assertTrue(!tabs.getChildAt(1).isClickable)
                    if (InstrumentationRegistry.getArguments().getString("render") == "true") {
                        val bitmap = Bitmap.createBitmap(preview.width, preview.height, Bitmap.Config.ARGB_8888)
                        preview.draw(Canvas(bitmap))
                        context.cacheDir.resolve("$name-$style.png").outputStream().use {
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                        bitmap.recycle()
                    }
                }
            }
        }
    }
}
