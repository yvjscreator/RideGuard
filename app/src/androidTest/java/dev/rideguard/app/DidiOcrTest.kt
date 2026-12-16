package dev.rideguard.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.platform.app.InstrumentationRegistry
import dev.rideguard.core.model.PaymentMethod
import dev.rideguard.core.model.RawOffer
import dev.rideguard.detection.ocr.MlKitOfferDetector
import dev.rideguard.platforms.didi.DidiOfferParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class DidiOcrTest {
    @Test
    fun readsSyntheticOfferWithCashAndPickupInMeters() {
        // Simulate leaving DiDi and returning without restarting the process.
        repeat(2) { checkOffer() }
    }

    private fun checkOffer() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = Bitmap.createBitmap(720, 640, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 48f }
        listOf("$ 4.300", "Efectivo", "4 min (390 m)", "21 min (5,6 km)").forEachIndexed { i, text ->
            canvas.drawText(text, 50f, 90f + i * 120f, paint)
        }
        MlKitOfferDetector.initialize(context)
        MlKitOfferDetector(listOf(DidiOfferParser())).use { detector ->
            val done = CountDownLatch(1)
            var result: Result<RawOffer?>? = null
            detector.detect(bitmap) {
                result = it
                done.countDown()
            }
            assertTrue(done.await(20, TimeUnit.SECONDS))
            bitmap.recycle()
            val offer = requireNotNull(result!!.getOrThrow())
            assertEquals(4300.0, offer.fareArs, 0.01)
            assertEquals(5.99, offer.totalKm, 0.01)
            assertEquals(25, offer.totalMinutes)
            assertEquals(PaymentMethod.CASH, offer.payment)
        }
    }
}
