package dev.rideguard.core.model

enum class PaymentMethod {
    CASH, ELECTRONIC;

    companion object {
        private val cash = Regex("""\b(?:efectivo|cash)\b""", RegexOption.IGNORE_CASE)
        private val electronic = Regex(
            """\b(?:en (?:la )?app|tarjeta(?: de (?:cr[eé]dito|d[eé]bito))?|pago (?:electr[oó]nico|digital|en l[ií]nea)|prepagado|sin efectivo|cashless|pago con qr|mercado ?pago)\b""",
            RegexOption.IGNORE_CASE,
        )

        fun detect(text: String): PaymentMethod? {
            val normalized = text.replace('\u00a0', ' ').replace('\u202f', ' ')
            val digital = electronic.containsMatchIn(normalized)
            val physical = cash.containsMatchIn(if (digital) electronic.replace(normalized, "") else normalized)
            return when {
                physical == digital -> null
                physical -> CASH
                else -> ELECTRONIC
            }
        }
    }
}
