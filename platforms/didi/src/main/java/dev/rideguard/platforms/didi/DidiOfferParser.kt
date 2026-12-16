package dev.rideguard.platforms.didi

import dev.rideguard.core.model.OfferParser
import dev.rideguard.core.model.OfferTextFields
import dev.rideguard.core.model.RawOffer
import dev.rideguard.core.model.RidePlatform

class DidiOfferParser : OfferParser {
    override val platform = RidePlatform.DIDI
    override val packageNames = setOf("com.didiglobal.driver")

    override fun parse(rawText: String): RawOffer? {
        if (!rawText.contains("min", ignoreCase = true)) return null
        val text = rawText.replace('\u00A0', ' ').replace('\u202F', ' ')
        val fare = OfferTextFields.fareArs(text.replace(dynamicFare, " "))
            ?.takeIf { it.isFinite() && it > 0 } ?: return null
        val legs = OfferTextFields.legsInOrder(text)
        if (legs.size != 2) return null
        val labeledPickup = OfferTextFields.leg(
            text,
            listOf("Recoger", "Recogida", "Hasta el pasajero"),
        )
        val labeledTrip = OfferTextFields.leg(text, listOf("Viaje", "Destino", "Recorrido"))
        val (pickup, trip) = if (labeledPickup != null && labeledTrip != null) {
            labeledPickup to labeledTrip
        } else {
            if (labeledPickup != null && labeledPickup != legs.first()) return null
            if (labeledTrip != null && labeledTrip != legs.last()) return null
            legs.first() to legs.last()
        }
        if (trip.minutes <= 0 || trip.km <= 0 || !trip.km.isFinite() || !pickup.km.isFinite()) return null
        return RawOffer(
            platform = platform,
            fareArs = fare,
            pickupMinutes = pickup.minutes,
            pickupKm = pickup.km,
            tripMinutes = trip.minutes,
            tripKm = trip.km,
            sourceText = rawText,
        )
    }

    private companion object {
        val dynamicFare = Regex(
            """(?:ARS|\x24)\s*[\d.,]+\s+(?:de\s+)?tarifa base din[áa]mica""",
            RegexOption.IGNORE_CASE,
        )
    }
}
