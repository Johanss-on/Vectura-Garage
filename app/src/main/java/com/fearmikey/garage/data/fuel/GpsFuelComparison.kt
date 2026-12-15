package com.fearmikey.garage.data.fuel

import com.fearmikey.garage.data.local.entity.TripRecord

/**
 * Comparison using only the actual recorded GPS distance, never a manually entered trip distance.
 * This is not proof of complete coverage: unrecorded journeys cannot be detected from trip logs.
 * The odometer-based fuel economy remains the authoritative existing calculation.
 */
data class GpsFuelComparison(
    val gpsMiles: Double,
    val gpsMpg: Double,
    /** Signed distance difference relative to the odometer segment. */
    val deviationPercent: Double,
)

object GpsFuelComparisonCalculator {
    private const val METERS_PER_MILE = 1609.344

    fun compare(segment: FuelEconomyEntry, trips: List<TripRecord>): GpsFuelComparison? {
        val start = segment.startRecord ?: return null
        val end = segment.record
        if (start.vehicleId != end.vehicleId || start.date >= end.date ||
            !segment.milesDriven.isFinite() || segment.milesDriven <= 0 ||
            !segment.gallonsUsed.isFinite() || segment.gallonsUsed <= 0) return null

        val relevant = trips.filter {
            it.vehicleId == end.vehicleId && it.gpsDistanceMeters != null &&
                it.startDate < end.date && it.endDate > start.date
        }.sortedBy { it.startDate }
        if (relevant.isEmpty()) return null

        // Totals have no point-by-point history, so a trip crossing a fill-up cannot be split.
        // Overlapping GPS trips might be duplicates; don't double count.
        if (relevant.any {
                it.startDate < start.date || it.endDate > end.date ||
                    it.endDate <= it.startDate ||
                    it.gpsDistanceMeters?.let { value -> !value.isFinite() || value <= 0.0 } != false
            } || relevant.zipWithNext().any { (a, b) -> a.endDate > b.startDate }) return null

        val miles = relevant.sumOf { it.gpsDistanceMeters ?: 0.0 } / METERS_PER_MILE
        if (!miles.isFinite() || miles <= 0) return null
        val mpg = miles / segment.gallonsUsed
        val delta = (miles - segment.milesDriven) / segment.milesDriven * 100.0
        if (!mpg.isFinite() || !delta.isFinite()) return null

        return GpsFuelComparison(miles, mpg, delta)
    }
}
