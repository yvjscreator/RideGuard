package dev.rideguard.overlay

internal class OfferColors private constructor(light: Boolean) {
    val background = if (light) 0xFFFFFFFF.toInt() else 0xFF20242A.toInt()
    val tab = if (light) 0xFFEAF2F8.toInt() else 0xFF292F38.toInt()
    val border = if (light) 0xFF60788D.toInt() else 0xFF59636E.toInt()
    val label = if (light) 0xFF415970.toInt() else 0xFFB7C0C8.toInt()
    val stats = if (light) 0xFF102640.toInt() else 0xFFE1E6EA.toInt()
    val good = if (light) 0xFF00653F.toInt() else 0xFF66D17A.toInt()
    val bad = if (light) 0xFFB31E35.toInt() else 0xFFFF6B6B.toInt()
    val warning = if (light) 0xFF985500.toInt() else 0xFFFFD54F.toInt()
    val pinIcon = if (light) R.drawable.ic_restrict_zone_light else R.drawable.ic_restrict_zone
    val finishIcon = if (light) R.drawable.ic_offer_finish_light else R.drawable.ic_offer_finish
    val warningIcon = if (light) R.drawable.ic_destination_warning_light else R.drawable.ic_destination_warning

    companion object {
        private val day = OfferColors(true)
        private val night = OfferColors(false)
        fun forTheme(light: Boolean) = if (light) day else night
    }
}
