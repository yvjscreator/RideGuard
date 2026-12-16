package dev.rideguard.detection.accessibility

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.Display
import androidx.annotation.RequiresApi
import dev.rideguard.core.model.RawOffer
import dev.rideguard.detection.ocr.MlKitOfferDetector
import dev.rideguard.platforms.didi.DidiOfferParser
import java.io.Closeable
import java.util.concurrent.Executors

/** With image-only cards there may be no accessibility event when a request arrives. */
@RequiresApi(30)
internal class DidiVisualReader(
    private val service: AccessibilityService,
    private val overlayBounds: () -> List<Rect>,
    private val enabled: () -> Boolean,
    private val onResult: (RawOffer?) -> Unit,
) : Closeable {
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val power = service.getSystemService(PowerManager::class.java)
    private val keyguard = service.getSystemService(KeyguardManager::class.java)
    private val parser = DidiOfferParser()
    private var detector: MlKitOfferDetector? = null
    private var closed = false
    private var busy = false
    private var misses = 0
    private val check = Runnable { scan() }

    fun start() = handler.post(check)

    private data class Target(val id: Int, val bounds: Rect?)

    @Suppress("DEPRECATION")
    private fun activeWindow(): Target? {
        if (closed || !power.isInteractive || keyguard.isKeyguardLocked || !enabled()) return null
        val root = service.rootInActiveWindow ?: return null
        val activeId = root.windowId
        val foreground = root.packageName?.toString() in parser.packageNames
        root.recycle()
        if (foreground) return Target(activeId, null)

        // Only inspect a DiDi panel above the active app. Ignore the small launcher bubble.
        val visible = service.windows
        val active = visible.firstOrNull { it.id == activeId } ?: return null
        val minSize = 160 * service.resources.displayMetrics.density
        for (panel in visible) {
            if (panel.layer <= active.layer) continue
            val bounds = Rect().also(panel::getBoundsInScreen)
            if (bounds.width() < minSize || bounds.height() < minSize) continue
            val node = panel.root ?: continue
            val didi = node.packageName?.toString() in parser.packageNames
            node.recycle()
            if (didi) return Target(panel.id, bounds)
        }
        return null
    }

    private fun scan() {
        val window = activeWindow()
        if (window == null) {
            onResult(null)
            releaseDetector()
            handler.postDelayed(check, 3000)
            return
        }
        // Before Android 14 the screenshot also contains our own fares and duration.
        val exclude = if (Build.VERSION.SDK_INT < 34) overlayBounds() else emptyList()
        busy = true
        val callback = object : AccessibilityService.TakeScreenshotCallback {
            override fun onFailure(errorCode: Int) = failed("capture $errorCode")

            override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                val buffer = result.hardwareBuffer
                if (window != activeWindow()) {
                    buffer.close()
                    discardFrame(2500)
                    return
                }
                worker.execute {
                    val image = runCatching {
                        buffer.use {
                            val source = requireNotNull(Bitmap.wrapHardwareBuffer(it, result.colorSpace))
                            try {
                                downsample(source, exclude, window.bounds)
                            } finally {
                                source.recycle()
                            }
                        }
                    }.getOrNull()
                    handler.post {
                        if (image == null) failed("bitmap")
                        else recognize(window, image)
                    }
                }
            }
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) service.takeScreenshotOfWindow(window.id, service.mainExecutor, callback)
            else service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor, callback)
        }.onFailure { failed("permission") }
    }

    private fun downsample(source: Bitmap, exclude: List<Rect>, panel: Rect?): Bitmap {
        // Android 14+ supplies just the requested window. Older devices need a local crop.
        if (panel != null && Build.VERSION.SDK_INT < 34) {
            val area = Rect(panel)
            require(area.intersect(0, 0, source.width, source.height))
            val cropped = Bitmap.createBitmap(source, area.left, area.top, area.width(), area.height())
            try {
                val mask = exclude.map { Rect(it).apply { offset(-area.left, -area.top) } }
                return downsample(cropped, mask, null)
            } finally {
                if (cropped !== source) cropped.recycle()
            }
        }
        val scale = minOf(1f, 1600f / maxOf(source.width, source.height))
        val scaled = Bitmap.createScaledBitmap(source, (source.width * scale).toInt(),
            (source.height * scale).toInt(), true)
        return try {
            requireNotNull(scaled.copy(Bitmap.Config.ARGB_8888, exclude.isNotEmpty())).also { image ->
                if (exclude.isNotEmpty()) {
                    val canvas = Canvas(image)
                    canvas.scale(scale, scale)
                    for (rect in exclude) {
                        canvas.save()
                        canvas.clipRect(rect)
                        canvas.drawColor(Color.BLACK)
                        canvas.restore()
                    }
                }
            }
        } finally {
            if (scaled !== source) scaled.recycle()
        }
    }

    private fun recognize(window: Target, image: Bitmap) {
        if (window != activeWindow()) {
            image.recycle()
            discardFrame(2500)
            return
        }
        runCatching {
            val reader = detector ?: run {
                MlKitOfferDetector.initialize(service)
                MlKitOfferDetector(listOf(parser)).also { detector = it }
            }
            var searching = false
            reader.detect(image, onUnparsed = { text ->
                searching = text.lineSequence().any { it.trim().equals("Buscando", ignoreCase = true) }
            }) { result ->
                image.recycle()
                if (result.isFailure) failed("recognition")
                else if (window != activeWindow()) discardFrame(2500)
                else {
                    val offer = result.getOrNull()
                    if (offer == null) misses++
                    if (offer != null || searching || misses >= 2) {
                        misses = 0
                        onResult(offer)
                    }
                    finishScan(1800)
                }
            }
        }.onFailure {
            image.recycle()
            releaseDetector()
            failed("initialization ${it.javaClass.simpleName}")
        }
    }

    private fun failed(stage: String) {
        if (service.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            Log.d("RideGuardDetector", "DiDi OCR failed: $stage")
        }
        discardFrame(10000)
    }

    private fun discardFrame(delay: Long) {
        if (!closed) onResult(null)
        finishScan(delay)
    }

    private fun finishScan(delay: Long) {
        busy = false
        if (closed) releaseDetector() else handler.postDelayed(check, delay)
    }

    private fun releaseDetector() {
        detector?.close()
        detector = null
    }

    override fun close() {
        closed = true
        handler.removeCallbacks(check)
        worker.shutdown()
        if (!busy) releaseDetector()
    }
}
