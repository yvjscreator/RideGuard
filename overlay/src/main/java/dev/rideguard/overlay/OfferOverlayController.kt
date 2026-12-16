package dev.rideguard.overlay

import android.content.Context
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
import dev.rideguard.core.settings.CardSize
import dev.rideguard.core.model.RidePlatform

class OfferOverlayController(
    private val service: Context,
    private val windowManager: WindowManager = service.getSystemService(WindowManager::class.java),
) {
    private val handler = Handler(Looper.getMainLooper())
    private class Entry(val panel: View, val zone: String?, val colors: OfferColors) {
        var button: ImageButton? = null
    }

    private val cards = linkedMapOf<RidePlatform, Entry>()

    fun isShowing(platform: RidePlatform) = platform in cards

    fun screenBounds(): List<Rect> = cards.values.map { entry ->
        val panel = entry.panel
        val position = IntArray(2)
        panel.getLocationOnScreen(position)
        Rect(position[0], position[1], position[0] + panel.width, position[1] + panel.height)
    }

    fun show(evaluation: OfferEvaluation, destinationAlert: DestinationAlert?, quickAddZone: String?,
        rateUnitStyle: RateUnitStyle, size: CardSize, light: Boolean = false, onQuickAdd: (String) -> Unit) {
        val platform = evaluation.offer.platform
        val panel = OfferCard(service, size, light).create(evaluation, rateUnitStyle, destinationAlert, quickAddZone != null)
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

        val entry = Entry(panel, quickAddZone, OfferColors.forTheme(light))
        windowManager.addView(panel, params)
        cards.put(platform, entry)?.let(::remove)
        arrange(platform)
        if (quickAddZone != null) {
            val tabs = OfferTabs(service, destinationAlert != null, entry.colors)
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
            buttonParams.x = params.x + panel.measuredWidth - tabs.size
            buttonParams.y = (panel.layoutParams as WindowManager.LayoutParams).y + (panel.measuredHeight + tabs.gap) / 2
            runCatching { windowManager.addView(button, buttonParams) }
                .onSuccess { entry.button = button }
        }
        handler.postAtTime({
            if (cards[platform] === entry) hide(platform)
        }, entry, android.os.SystemClock.uptimeMillis() + DISPLAY_DURATION_MS)
    }

    // Preserve the positions of existing offers. Only retire an older card if
    // there is no space left for the incoming one, even at the highest position.
    private fun arrange(incoming: RidePlatform? = null) {
        val gap = dp(8)
        val bottom = service.resources.displayMetrics.heightPixels - dp(48)
        fun height() = cards.values.sumOf { it.panel.measuredHeight + gap } - gap
        while (cards.size > 1 && height() > bottom - dp(32)) {
            val oldest = cards.keys.first { it != incoming }
            remove(cards.remove(oldest)!!)
        }
        var top = (bottom - height()).coerceIn(dp(32), dp(90))
        for (entry in cards.values) {
            val panel = entry.panel
            val params = panel.layoutParams as WindowManager.LayoutParams
            val delta = top - params.y
            if (delta != 0) {
                params.y = top
                windowManager.updateViewLayout(panel, params)
                entry.button?.let { button ->
                    val action = button.layoutParams as WindowManager.LayoutParams
                    action.y += delta
                    windowManager.updateViewLayout(button, action)
                }
            }
            top += panel.measuredHeight + gap
        }
    }

    private fun remove(entry: Entry) {
        handler.removeCallbacksAndMessages(entry)
        entry.button?.let { runCatching { windowManager.removeView(it) } }
        runCatching { windowManager.removeView(entry.panel) }
    }

    fun hide(platform: RidePlatform) {
        remove(cards.remove(platform) ?: return)
        arrange()
    }

    fun hideAll() {
        cards.values.forEach(::remove)
        cards.clear()
    }

    fun resolveQuickAdd(zone: String, saved: Boolean) {
        val buttons = cards.values.filter { it.zone == zone && it.button != null }
        if (buttons.isEmpty()) return
        Toast.makeText(service, if (saved) "Zona restringida · $zone" else
            "No se pudo restringir $zone. Volvé a intentarlo.", Toast.LENGTH_SHORT).show()
        for (entry in buttons) entry.button?.apply {
            alpha = 1f
            if (saved) {
                setImageResource(R.drawable.ic_zone_saved)
                setColorFilter(entry.colors.good)
            }
            contentDescription = if (saved) "Zona restringida, $zone" else "Volver a restringir $zone"
            tooltipText = contentDescription
            isEnabled = !saved
        }
    }

    private fun dp(value: Int): Int = (value * service.resources.displayMetrics.density).toInt()

    private companion object {
        const val DISPLAY_DURATION_MS = 18_000L
    }
}
