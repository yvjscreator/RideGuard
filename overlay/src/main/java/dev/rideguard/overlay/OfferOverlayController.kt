package dev.rideguard.overlay

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import dev.rideguard.core.model.DestinationAlert
import dev.rideguard.core.model.OfferEvaluation
import dev.rideguard.core.settings.RateUnitStyle

class OfferOverlayController(
    private val service: AccessibilityService,
) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: View? = null
    private var quickButton: Button? = null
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
            val button = Button(service).apply {
                text = "Restringir zona"
                textSize = 13f
                isAllCaps = false
                minWidth = 0
                minHeight = dp(42)
                setPadding(dp(12), 0, dp(12), 0)
                setTextColor(OfferCard.STATS_TEXT)
                background = GradientDrawable().apply {
                    setColor(TAB_BACKGROUND)
                    val radius = dp(18).toFloat()
                    cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, radius, radius, radius, radius)
                    setStroke(
                        dp(if (destinationAlert == null) 2 else 4),
                        if (destinationAlert == null) OfferCard.CARD_BORDER else OfferCard.WARNING_YELLOW,
                    )
                }
                setOnClickListener {
                    isEnabled = false
                    text = "Restringiendo…"
                    onQuickAdd(quickAddZone)
                }
            }
            val buttonParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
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
                    buttonParams.width = panel.width
                    buttonParams.y += panel.height - dp(2)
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
            text = if (saved) "Zona restringida" else "No se pudo restringir · Reintentar"
            isEnabled = !saved
        }
    }

    private fun dp(value: Int): Int = (value * service.resources.displayMetrics.density).toInt()

    private companion object {
        const val DISPLAY_DURATION_MS = 18_000L
        val TAB_BACKGROUND = 0xFF2B3037.toInt()
    }
}
