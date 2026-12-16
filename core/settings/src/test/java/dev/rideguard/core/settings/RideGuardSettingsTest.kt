package dev.rideguard.core.settings

import dev.rideguard.core.model.WeeklySchedule
import dev.rideguard.core.model.WorkDaySchedule
import java.time.DayOfWeek
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class RideGuardSettingsTest {
    @Test
    fun themePreservesOldSettingsAndOnlyFollowsSystemWhenRequested() {
        assertEquals(ThemeMode.DARK, RideGuardSettings().themeMode)
        assertEquals(ThemeMode.DARK, ThemeMode.fromStored(null))
        assertEquals(ThemeMode.DARK, ThemeMode.fromStored("unknown"))
        ThemeMode.entries.forEach { assertEquals(it, ThemeMode.fromStored(it.name)) }
        for (dark in listOf(true, false)) {
            assertEquals(!dark, ThemeMode.SYSTEM.isLight(dark))
            assertEquals(true, ThemeMode.LIGHT.isLight(dark))
            assertEquals(false, ThemeMode.DARK.isLight(dark))
        }
    }

    @Test
    fun cardSizesRoundTripAndPreserveLegacyDefault() {
        assertEquals(CardSize.STANDARD, RideGuardSettings().cardSize)
        assertEquals(CardSize.STANDARD, CardSize.fromStored(null))
        assertEquals(CardSize.STANDARD, CardSize.fromStored("unknown"))
        CardSize.entries.forEach { assertEquals(it, CardSize.fromStored(it.name)) }
    }

    @Test
    fun alwaysOnUsesCalendarDayAndPreservesDisabledSchedule() {
        val settings = RideGuardSettings(alwaysOn = true)
        val wednesday = LocalDateTime.of(2026, 12, 16, 23, 59)
        assertEquals(settings.regularGoals, settings.goalsFor(wednesday))
        assertEquals(settings.busyDaysGoals, settings.goalsFor(wednesday.plusMinutes(1)))
        assertEquals(null, settings.copy(alwaysOn = false).goalsFor(wednesday))
    }

    @Test
    fun `rate unit style supports both choices and a safe fallback`() {
        assertEquals(RateUnitStyle.ICONS, RideGuardSettings().rateUnitStyle)
        assertEquals(RateUnitStyle.ICONS, RateUnitStyle.fromStored("ICONS"))
        assertEquals(RateUnitStyle.TEXT, RateUnitStyle.fromStored("TEXT"))
        assertEquals(RateUnitStyle.ICONS, RateUnitStyle.fromStored("unknown"))
    }

    @Test
    fun `overnight shift uses the goals of its starting day`() {
        val schedule = WeeklySchedule(DayOfWeek.values().map { day ->
            if (day == DayOfWeek.WEDNESDAY) WorkDaySchedule(day, true, 22 * 60, 2 * 60)
            else WorkDaySchedule(day)
        })
        val settings = RideGuardSettings(schedule = schedule)

        val goals = settings.goalsFor(LocalDateTime.of(2026, 9, 24, 1, 0))

        assertEquals(15_000.0, goals?.targetArsPerHour ?: 0.0, 0.001)
        assertEquals(650.0, goals?.minimumArsPerKm ?: 0.0, 0.001)
    }
}
