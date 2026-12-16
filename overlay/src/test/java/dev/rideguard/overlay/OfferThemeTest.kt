package dev.rideguard.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import dev.rideguard.core.calculator.OfferCalculator
import dev.rideguard.core.model.DestinationAlert
import dev.rideguard.core.model.DriverGoals
import dev.rideguard.core.model.RawOffer
import dev.rideguard.core.model.RidePlatform
import dev.rideguard.core.settings.CardSize
import dev.rideguard.core.settings.RateUnitStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfferThemeTest {
    @Test
    fun bothThemesKeepReadableMetricsAndWarnings() {
        for (light in listOf(true, false)) {
            val palette = OfferColors.forTheme(light)
            val bg = Color.luminance(palette.background) + 0.05
            for (ink in listOf(palette.stats, palette.label, palette.good, palette.bad, palette.warning)) {
                val fg = Color.luminance(ink) + 0.05
                assertTrue(maxOf(bg, fg) / minOf(bg, fg) >= 4.5)
            }
        }
    }

    @Test
    fun appearanceChangesColorsWithoutMovingControls() {
        val context = RuntimeEnvironment.getApplication()
        val example = OfferCalculator.evaluate(
            RawOffer(RidePlatform.CABIFY, 6000.0, 4, 1.0, 14, 7.0, "Pago en efectivo"),
            DriverGoals(15000.0, 800.0),
        )
        val warning = DestinationAlert(DestinationAlert.Kind.STREET, "Ejemplo")
        for (size in CardSize.entries) for (style in RateUnitStyle.entries) for (alert in listOf(null, warning)) {
            val dimensions = listOf(false, true).map { light ->
                val card = OfferCard(context, size, light).create(example, style, alert, true, true)
                card.measure(View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                card.layout(0, 0, card.measuredWidth, card.measuredHeight)
                val tab = (card.getChildAt(0) as android.widget.LinearLayout).getChildAt(0)
                assertEquals("Cabify", (tab as android.widget.TextView).text.toString())
                val bitmap = Bitmap.createBitmap(card.width, card.height, Bitmap.Config.ARGB_8888)
                card.draw(Canvas(bitmap))
                val palette = OfferColors.forTheme(light)
                assertEquals(palette.background, bitmap.getPixel(card.width - 26, card.height / 2))
                assertEquals(if (alert == null) palette.border else palette.warning,
                    bitmap.getPixel(card.width - 3, card.height / 2))
                System.getenv("RIDEGUARD_PREVIEW_DIR")?.let { dir ->
                    File(dir, "offer-$size-$style-$light-${alert != null}.png").outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                bitmap.recycle()
                card.width to card.height
            }
            assertEquals(dimensions.first(), dimensions.last())
        }
    }
}
