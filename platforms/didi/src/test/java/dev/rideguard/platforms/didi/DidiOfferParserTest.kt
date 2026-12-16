package dev.rideguard.platforms.didi

import org.junit.Assert.assertEquals
import org.junit.Test

class DidiOfferParserTest {
    @Test
    fun `handles a dynamic surcharge before the total and nonbreaking spaces`() {
        val offer = DidiOfferParser().parse(
            "$1.500 de tarifa base dinámica\n$4.300\n4\u00a0min (390 m)\n21 min (5,6\u202fkm)",
        )!!

        assertEquals(4_300.0, offer.fareArs, 0.001)
        assertEquals(5.99, offer.totalKm, 0.001)
    }

    @Test
    fun `rejects incomplete or ambiguous cards`() {
        val parser = DidiOfferParser()
        val legs = "4 min (390 m)\n21 min (5,6 km)"
        assertEquals(null, parser.parse("$1.500 de tarifa base dinámica\n$legs"))
        assertEquals(null, parser.parse("$4.300\n4 min (390 m)"))
        assertEquals(null, parser.parse("$4.300\n$legs\n10 min (3 km)"))
        assertEquals(null, parser.parse("$4.300\n$legs\n$5.000\nRecoger: 3 min (100 m)\nViaje: 20 min (4 km)"))
    }

    @Test
    fun `parses observed pickup in meters without labels`() {
        val offer = DidiOfferParser().parse(
            "$4.300\n$1.500 de tarifa base dinámica\n4 min (390 m)\n21 min (5,6 km)",
        )!!

        assertEquals(4_300.0, offer.fareArs, 0.001)
        assertEquals(4, offer.pickupMinutes)
        assertEquals(0.390, offer.pickupKm, 0.001)
        assertEquals(21, offer.tripMinutes)
        assertEquals(5.6, offer.tripKm, 0.001)
    }

    @Test
    fun `parses pickup and trip`() {
        val offer = DidiOfferParser().parse(
            "$ 4.850\nRecoger: 4 min (1,0 km)\nViaje: 15 min (5,5 km)",
        )!!

        assertEquals(4_850.0, offer.fareArs, 0.001)
        assertEquals(19, offer.totalMinutes)
        assertEquals(6.5, offer.totalKm, 0.001)
    }
}
