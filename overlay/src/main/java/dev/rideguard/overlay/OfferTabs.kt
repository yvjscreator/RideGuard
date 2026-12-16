package dev.rideguard.overlay

import android.content.Context
import android.content.pm.PackageManager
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

    private fun surface() = GradientDrawable().apply {
        val r = dp(14).toFloat()
        cornerRadii = floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
        setColor(0xFF292F38.toInt())
        setStroke(dp(2), if (warning) OfferCard.WARNING_YELLOW else OfferCard.CARD_BORDER)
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
            setPadding(dp(6), dp(6), dp(6), dp(6))
        } else TextView(context).apply {
            text = name
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(OfferCard.STATS_TEXT)
            setSingleLine()
            setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        view.contentDescription = "Solicitud de $name"
        view.background = surface()
        return view
    }

    fun action() = ImageButton(context).apply {
        background = surface()
        setImageResource(R.drawable.ic_restrict_zone)
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(dp(8), dp(8), dp(8), dp(8))
        contentDescription = "Restringir zona"
    }

    // The live action occupies its own touchable window over the spacer.
    fun column(platform: RidePlatform, hasAction: Boolean, preview: Boolean) = LinearLayout(context).apply {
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
