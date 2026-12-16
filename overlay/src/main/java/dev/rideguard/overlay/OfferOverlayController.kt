package dev.rideguard.overlay

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.Toast
import dev.rideguard.core.model.DestinationAlert
import dev.rideguard.core.model.OfferEvaluation
import dev.rideguard.core.settings.RateUnitStyle

class OfferOverlayController(
    private val service: AccessibilityService,
) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: View? = null
    private var quickButton: ImageButton? = null
    private var quickZone: String? = null
    private var hideGeneration = 0

    fun isShowing(): Boolean = overlay != null

    fun screenBounds(): Rect? = overlay?.let { panel ->
        val position = IntArray(2)
        panel.getLocationOnScreen(position)
        Rect(position[0], position[1], position[0] + panel.width, position[1] + panel.height)
    }

    fun show(evaluation: OfferEvaluation, destinationAlert: DestinationAlert?, quickAddZone: String? = null,
        rateUnitStyle: RateUnitStyle = RateUnitStyle.ICONS,
        onQuickAdd: (String) -> Unit = {}) {
        hide()
        val panel = OfferCard(service).create(evaluation, rateUnitStyle, destinationAlert, quickAddZone != null)
        val maxPanelWidth = service.resources.displayMetrics.widthPixels - dp(32)
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(maxPanelWidth, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val params = WindowManager.LayoutParams(
            panel.measuredWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(16)
            y = dp(90)
        }

        windowManager.addView(panel, params)
        overlay = panel
        if (quickAddZone != null) {
            quickZone = quickAddZone
            val tabs = OfferTabs(service, destinationAlert != null)
            val button = tabs.action().apply {
                contentDescription = "Restringir zona de destino, $quickAddZone"
                tooltipText = contentDescription
                setOnClickListener {
                    isEnabled = false
                    alpha = 0.55f
                    contentDescription = "Restringiendo zona"
                    onQuickAdd(quickAddZone)
                }
            }
            val buttonParams = WindowManager.LayoutParams(
                tabs.size, tabs.size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = dp(16)
                y = dp(90)
            }
            panel.post {
                if (overlay === panel) {
                    buttonParams.x += panel.width - tabs.size
                    buttonParams.y += (panel.height - 2 * tabs.size - tabs.gap) / 2 + tabs.size + tabs.gap
                    runCatching { windowManager.addView(button, buttonParams) }
                        .onSuccess { quickButton = button }
                }
            }
        }
        val generation = ++hideGeneration
        handler.postDelayed({
            if (generation == hideGeneration) hide()
        }, DISPLAY_DURATION_MS)
    }

    fun hide() {
        hideGeneration++
        quickButton?.let { runCatching { windowManager.removeView(it) } }
        quickButton = null
        quickZone = null
        overlay?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        overlay = null
    }

    fun resolveQuickAdd(zone: String, saved: Boolean) {
        if (quickZone != zone) return
        quickButton?.apply {
            alpha = 1f
            if (saved) setImageResource(R.drawable.ic_zone_saved)
            contentDescription = if (saved) "Zona restringida, $zone" else "Volver a restringir $zone"
            tooltipText = contentDescription
            Toast.makeText(service, if (saved) "Zona restringida · $zone" else
                "No se pudo restringir $zone. Volvé a intentarlo.", Toast.LENGTH_SHORT).show()
            isEnabled = !saved
        }
    }

    private fun dp(value: Int): Int = (value * service.resources.displayMetrics.density).toInt()

    private companion object {
        const val DISPLAY_DURATION_MS = 18_000L
    }
}
