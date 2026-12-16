package dev.rideguard.platforms.cabify

import dev.rideguard.core.model.OfferParser
import dev.rideguard.core.model.OfferTextFields
import dev.rideguard.core.model.DestinationTextFields
import dev.rideguard.core.model.RawOffer
import dev.rideguard.core.model.RidePlatform

class CabifyOfferParser : OfferParser {
    override val platform = RidePlatform.CABIFY
    override val packageNames = setOf("com.cabify.driver")

    override fun parse(rawText: String): RawOffer? {
        // A single marketplace card can have exactly two legs just like a direct request.
        if (marketplace.containsMatchIn(rawText)) return null
        val fare = OfferTextFields.fareArs(rawText) ?: return null
        val labeledPickup = OfferTextFields.leg(
            rawText,
            listOf("Recogida", "Hasta recogida", "Pasajero"),
        )
        val labeledTrip = OfferTextFields.leg(rawText, listOf("Viaje", "Trayecto", "Destino"))
        val (pickup, trip) = if (labeledPickup != null && labeledTrip != null) {
            labeledPickup to labeledTrip
        } else {
            val legs = OfferTextFields.legsInOrder(rawText)
            if (legs.size != 2) return null
            legs[0] to legs[1]
        }
        return RawOffer(
            platform = platform,
            fareArs = fare,
            pickupMinutes = pickup.minutes,
            pickupKm = pickup.km,
            tripMinutes = trip.minutes,
            tripKm = trip.km,
            sourceText = rawText,
            destination = DestinationTextFields.afterSecondLeg(rawText),
        )
    }

    private companion object {
        val marketplace = Regex(
            """\b(?:viajes?\s+disponibles?\s+para\s+ti|[0-9][\d.,]*\s*para\s+ti|posibles\s+ofertas\s+de\s+viaje)\b""",
            RegexOption.IGNORE_CASE,
        )
    }
}
