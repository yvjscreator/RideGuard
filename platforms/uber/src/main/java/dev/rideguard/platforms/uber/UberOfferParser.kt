package dev.rideguard.platforms.uber

import dev.rideguard.core.model.OfferParser
import dev.rideguard.core.model.OfferTextFields
import dev.rideguard.core.model.DestinationTextFields
import dev.rideguard.core.model.LocaleNumbers
import dev.rideguard.core.model.RawOffer
import dev.rideguard.core.model.RidePlatform
import kotlin.math.abs

class UberOfferParser : OfferParser {
    override val platform = RidePlatform.UBER
    override val packageNames = setOf("com.ubercab.driver")

    override fun parse(rawText: String): RawOffer? {
        val text = rawText.replace('\u00A0', ' ').replace('\u202F', ' ')
        val rate = displayedRate(text)
        val labeledPickup = OfferTextFields.leg(text, listOf("A", "Recogida", "Retiro"))
        val labeledTrip = OfferTextFields.leg(text, listOf("Viaje", "Trayecto"))
        val labeledLegs = if (labeledPickup != null && labeledTrip != null) {
            labeledPickup to labeledTrip
        } else {
            null
        }
        val (pickup, trip) = labeledLegs ?: run {
            // New cards present pickup and trip in order without announcing their labels.
            if (rate == null) return null
            val legs = OfferTextFields.legsInOrder(text)
            if (legs.size != 2) return null
            legs[0] to legs[1]
        }
        val totalKm = pickup.km + trip.km
        if (totalKm <= 0.0) return null
        val fare = if (rate != null) OfferTextFields.fareClosestTo(text, rate * totalKm)
            else OfferTextFields.fareArs(text)
        if (fare == null) return null
        rate?.let {
            val calculatedRate = fare / totalKm
            val tolerance = maxOf(25.0, it * 0.08)
            if (abs(calculatedRate - it) > tolerance) return null
        }
        return RawOffer(
            platform = platform,
            fareArs = fare,
            pickupMinutes = pickup.minutes,
            pickupKm = pickup.km,
            tripMinutes = trip.minutes,
            tripKm = trip.km,
            sourceText = rawText,
            destination = if (labeledLegs != null) {
                DestinationTextFields.afterLabeledTrip(text)
            } else {
                DestinationTextFields.afterSecondLeg(text)
            },
        )
    }

    private fun displayedRate(text: String): Double? = PER_KM_PATTERN
        .find(text)
        ?.groupValues
        ?.get(1)
        ?.let(LocaleNumbers::parseMoney)

    private companion object {
        val PER_KM_PATTERN = Regex(
            "(?:ARS|\\$)\\s*([0-9][0-9.,]*)\\s*/\\s*km",
            RegexOption.IGNORE_CASE,
        )
    }
}
