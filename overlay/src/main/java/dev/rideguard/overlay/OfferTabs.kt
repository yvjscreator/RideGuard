package dev.rideguard.overlay

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import dev.rideguard.core.model.RidePlatform

internal class OfferTabs(private val context: Context, private val warning: Boolean) {
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
    val size = dp(48)
    val gap = dp(3)
    // The closed end of the background must be fully behind the rounded card.
    val overlap = dp(OfferCard.RADIUS_DP) + OfferCard.borderWidth(context, warning)

    private fun surface() = GradientDrawable().apply {
        val r = dp(14).toFloat()
        cornerRadii = floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
        setColor(0xFF292F38.toInt())
        setStroke(OfferCard.borderWidth(context, warning), if (warning) OfferCard.WARNING_YELLOW else OfferCard.CARD_BORDER)
    }

    // Only the left border takes space inside the slot. Shift the artwork
    // without changing its size or moving the touch target.
    private val centerOffset = OfferCard.borderWidth(context, warning) / 2

    private fun View.centerArtwork(padding: Int, offset: Int) {
        setPadding(padding + offset, padding, padding - offset, padding)
    }

    private fun platformIcon(platform: RidePlatform): View {
        val (name, appId) = when (platform) {
            RidePlatform.UBER -> "Uber" to "com.ubercab.driver"
            RidePlatform.CABIFY -> "Cabify" to "com.cabify.driver"
            RidePlatform.DIDI -> "DiDi" to "com.didiglobal.driver"
            RidePlatform.UNKNOWN -> "Viaje" to null
        }
        val icon = try {
            appId?.let { context.packageManager.getApplicationIcon(it) }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
        val view = if (icon != null) ImageView(context).apply {
            setImageDrawable(icon)
            centerArtwork(dp(6), centerOffset)
        } else TextView(context).apply {
            centerArtwork(dp(2), centerOffset)
            text = name
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(OfferCard.STATS_TEXT)
            setSingleLine()
            setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        view.contentDescription = "Solicitud de $name"
        return view
    }

    fun action() = ImageButton(context).apply {
        background = null
        setImageResource(R.drawable.ic_restrict_zone)
        scaleType = ImageView.ScaleType.FIT_CENTER
        // The red badge already shifts the pin slightly to the right.
        centerArtwork(dp(8), centerOffset / 2)
        contentDescription = "Restringir zona"
    }

    // Both backgrounds belong to the lower, non-touchable layer. The live
    // button draws only the pin over the second slot in its own window.
    fun column(platform: RidePlatform, hasAction: Boolean, preview: Boolean): LinearLayout =
        object : LinearLayout(context) {
            private val tab = surface()

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                for (index in 0 until childCount) {
                    val slot = getChildAt(index)
                    tab.setBounds(0, slot.top, width, slot.bottom)
                    tab.draw(canvas)
                }
            }
        }.apply {
            setWillNotDraw(false)
            orientation = LinearLayout.VERTICAL
            addView(platformIcon(platform), size, size)
            if (hasAction) {
                val slot = if (preview) action().apply {
                    isClickable = false
                    isFocusable = false
                } else Space(context)
                addView(slot, LinearLayout.LayoutParams(size, size).apply { topMargin = gap })
            }
        }
}
