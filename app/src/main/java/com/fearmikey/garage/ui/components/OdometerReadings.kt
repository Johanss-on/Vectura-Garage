package com.fearmikey.garage.ui.components

/** Pure rules for odometer readings shared by the odometer dialogs and the dashboard. */
object OdometerReadings {

    /** Readings within this many miles count as equal (km input is rounded when converted). */
    private const val TOLERANCE_MILES = 1.0

    /**
     * The vehicle's known odometer: its highest logged reading, or the initial mileage entered
     * on the vehicle when nothing has been logged yet (null when neither exists).
     */
    fun knownMileage(latestReading: Double?, initialMileage: Double?): Double? =
        latestReading?.takeIf { it > 0 } ?: initialMileage?.takeIf { it > 0 }

    /** True when [newMiles] is lower than [latestMiles], which odometers don't normally do. */
    fun isBelowLatest(newMiles: Double, latestMiles: Double?): Boolean =
        latestMiles != null && newMiles < latestMiles - TOLERANCE_MILES
}
