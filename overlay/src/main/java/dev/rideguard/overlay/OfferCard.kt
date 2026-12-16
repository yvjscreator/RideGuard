package dev.rideguard.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.TextView
import dev.rideguard.core.model.DestinationAlert
import dev.rideguard.core.model.DurationDisplay
import dev.rideguard.core.model.OfferEvaluation
import dev.rideguard.core.model.TargetFailure
import dev.rideguard.core.model.PaymentMethod
import dev.rideguard.core.settings.RateUnitStyle
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/** Shared by the live overlay and the settings preview. */
class OfferCard(private val context: Context) {
    fun create(
        evaluation: OfferEvaluation,
        rateUnitStyle: RateUnitStyle,
        destinationAlert: DestinationAlert? = null,
        hasZoneAction: Boolean = false,
        preview: Boolean = false,
    ): LinearLayout {
        val hourlyColor = if (TargetFailure.HOURLY_RATE in evaluation.unmetTargets) METRIC_BAD else METRIC_GOOD
        val perKmColor = if (TargetFailure.PER_KM in evaluation.unmetTargets) METRIC_BAD else METRIC_GOOD

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
            val tabs = OfferTabs(context, destinationAlert != null)
            addView(tabs.column(evaluation.offer.platform, hasZoneAction, preview),
                LinearLayout.LayoutParams(tabs.size + tabs.overlap, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { rightMargin = -tabs.overlap })
        }
        val metrics = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(CARD_BACKGROUND)
                cornerRadius = dp(RADIUS_DP).toFloat()
                setStroke(
                    borderWidth(context, destinationAlert != null),
                    if (destinationAlert == null) CARD_BORDER else WARNING_YELLOW,
                )
            }

            addView(metricRow(
                value = money(evaluation.metrics.arsPerHour),
                unit = "/h",
                valueColor = hourlyColor,
                rateUnitStyle = rateUnitStyle,
                destinationAlert = destinationAlert,
            ), LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
            addView(metricRow(
                value = money(evaluation.metrics.arsPerKm),
                unit = "/km",
                valueColor = perKmColor,
                rateUnitStyle = rateUnitStyle,
            ), LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(1) })

            addView(statRow(
                R.drawable.ic_offer_clock,
                "${DurationDisplay.clock(evaluation.metrics.totalMinutes)} min",
                "Tiempo total estimado",
            ), LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(5) })
            addView(statRow(
                R.drawable.ic_offer_finish,
                "${decimal(evaluation.metrics.totalKm)} km",
                "Distancia total estimada",
            ).apply {
                evaluation.offer.payment?.let { method ->
                    addView(paymentIcon(method), LinearLayout.LayoutParams(dp(28), dp(22)).apply {
                        marginStart = dp(8)
                    })
                }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(2) })
        }
        panel.addView(metrics, LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        return panel
    }

    private fun metricRow(
        value: String,
        unit: String,
        valueColor: Int,
        rateUnitStyle: RateUnitStyle,
        destinationAlert: DestinationAlert? = null,
    ) =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            val text: CharSequence = if (rateUnitStyle == RateUnitStyle.TEXT) {
                SpannableStringBuilder(value).append(" ").append(unit).apply {
                    val unitStart = length - unit.length
                    setSpan(
                        ForegroundColorSpan(LABEL_TEXT), unitStart, length,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                    setSpan(
                        RelativeSizeSpan(0.58f), unitStart, length,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
            } else value
            addView(metricText(text, 25f, Typeface.BOLD, valueColor).apply {
                gravity = Gravity.START
                setSingleLine(true)
                maxWidth = context.resources.displayMetrics.widthPixels -
                    dp(48 + 56 + (if (destinationAlert == null) 0 else 22) +
                        (if (rateUnitStyle == RateUnitStyle.ICONS) 20 else 0))
                setAutoSizeTextTypeUniformWithConfiguration(18, 25, 1, TypedValue.COMPLEX_UNIT_SP)
                contentDescription = "${if (unit == "/h") "Por hora" else "Por kilómetro"}: $value"
            })
            if (rateUnitStyle == RateUnitStyle.ICONS) {
                addView(ImageView(context).apply {
                    setImageResource(if (unit == "/h") R.drawable.ic_offer_clock else R.drawable.ic_rate_road)
                    setColorFilter(LABEL_TEXT)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(4) })
            }
            if (destinationAlert != null) {
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_destination_warning)
                    contentDescription = when (destinationAlert.kind) {
                        DestinationAlert.Kind.ZONE -> "Zona a evitar: ${destinationAlert.matchedName}"
                        DestinationAlert.Kind.STREET -> "Calle a evitar: ${destinationAlert.matchedName}"
                    }
                }, LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(6) })
            }
        }

    private fun paymentIcon(method: PaymentMethod) = ImageView(context).apply {
        val cash = method == PaymentMethod.CASH
        setImageResource(if (cash) R.drawable.ic_payment_cash else R.drawable.ic_payment_card)
        contentDescription = if (cash) "Efectivo" else "Pago electrónico"
        setPadding(dp(3), dp(1), dp(3), dp(1))
        background = GradientDrawable().apply {
            cornerRadius = dp(6).toFloat()
            setColor(if (cash) 0xFF087E45.toInt() else 0xFF1565C0.toInt())
        }
    }

    private fun statRow(icon: Int, value: String, description: String) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        addView(ImageView(context).apply {
            setImageResource(icon)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(6) })
        addView(metricText(value, 13f, Typeface.NORMAL, STATS_TEXT).apply {
            gravity = Gravity.START
            setSingleLine(true)
            contentDescription = "$description: $value"
        })
    }

    private fun metricText(text: CharSequence, sizeSp: Float, style: Int, color: Int = Color.WHITE) = TextView(context).apply {
        this.text = text
        textSize = sizeSp
        setTextColor(color)
        setTypeface(typeface, style)
        setIncludeFontPadding(false)
        gravity = Gravity.END
    }

    private fun money(value: Double): String = NumberFormat
        .getCurrencyInstance(Locale.forLanguageTag("es-AR"))
        .apply { maximumFractionDigits = 0 }
        .format(value)

    private fun decimal(value: Double): String = String.format(Locale.US, "%.1f", value)

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    internal companion object {
        const val RADIUS_DP = 18
        fun borderWidth(context: Context, warning: Boolean) =
            ((if (warning) 4 else 2) * context.resources.displayMetrics.density).roundToInt()

        val WARNING_YELLOW = 0xFFFFD54F.toInt()
        val CARD_BACKGROUND = 0xFF20242A.toInt()
        val CARD_BORDER = 0xFF59636E.toInt()
        val LABEL_TEXT = 0xFFB7C0C8.toInt()
        val STATS_TEXT = 0xFFE1E6EA.toInt()
        val METRIC_GOOD = 0xFF66D17A.toInt()
        val METRIC_BAD = 0xFFFF6B6B.toInt()
    }
}
