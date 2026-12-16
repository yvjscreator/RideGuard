package dev.rideguard.core.calculator

import dev.rideguard.core.model.DriverGoals
import dev.rideguard.core.model.OfferEvaluation
import dev.rideguard.core.model.OfferGrade
import dev.rideguard.core.model.OfferMetrics
import dev.rideguard.core.model.PickupWaitEstimate
import dev.rideguard.core.model.PaymentMethod
import dev.rideguard.core.model.RawOffer
import dev.rideguard.core.model.TargetFailure
import kotlin.math.min

object OfferCalculator {
    fun evaluate(
        offer: RawOffer,
        goals: DriverGoals,
        dropoffSeconds: Int = 0,
        cashSeconds: Int = 0,
    ): OfferEvaluation {
        require(offer.totalMinutes > 0) { "Total offer time must be positive" }
        require(offer.totalKm > 0.0) { "Total offer distance must be positive" }

        require(dropoffSeconds >= 0 && cashSeconds >= 0)
        val paymentSeconds = if (offer.payment == PaymentMethod.CASH) cashSeconds else 0
        val estimatedTotalMinutes = offer.totalMinutes + PickupWaitEstimate.MINUTES +
            dropoffSeconds / 60.0 + paymentSeconds / 60.0
        val metrics = OfferMetrics(
            totalMinutes = estimatedTotalMinutes,
            totalKm = offer.totalKm,
            arsPerKm = offer.fareArs / offer.totalKm,
            arsPerMinute = offer.fareArs / estimatedTotalMinutes,
            arsPerHour = offer.fareArs * 60.0 / estimatedTotalMinutes,
        )
        val requiredHourlyRate = goals.requiredArsPerHour()
        val hourlyRatio = ratio(metrics.arsPerHour, requiredHourlyRate)
        val kmRatio = ratio(metrics.arsPerKm, goals.minimumArsPerKm)
        val scoreRatio = min(hourlyRatio, kmRatio)
        val unmetTargets = buildSet {
            if (hourlyRatio < 1.0 - ROUNDING_TOLERANCE) add(TargetFailure.HOURLY_RATE)
            if (kmRatio < 1.0 - ROUNDING_TOLERANCE) add(TargetFailure.PER_KM)
        }
        val grade = when {
            unmetTargets.isEmpty() -> OfferGrade.GOOD
            scoreRatio >= NEAR_MINIMUM_RATIO - ROUNDING_TOLERANCE -> OfferGrade.NEAR
            else -> OfferGrade.BAD
        }

        return OfferEvaluation(
            offer = offer,
            metrics = metrics,
            requiredArsPerHour = requiredHourlyRate,
            scoreRatio = scoreRatio,
            grade = grade,
            unmetTargets = unmetTargets,
        )
    }

    private fun ratio(actual: Double, target: Double): Double =
        if (target <= 0.0) Double.POSITIVE_INFINITY else actual / target

    private const val NEAR_MINIMUM_RATIO = 0.95
    private const val ROUNDING_TOLERANCE = 1e-12
}
