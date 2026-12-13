package com.fearmikey.garage.ui.vehicle

import com.fearmikey.garage.data.local.entity.Vehicle
import com.fearmikey.garage.data.local.entity.VehicleSpecs
import com.fearmikey.garage.util.VinValidator

/**
 * Pure rules behind the Add/Edit Vehicle form: what a VIN decode may overwrite, which specs get
 * saved after the VIN changed, and the non-blocking checks shown before saving.
 */
internal object VehicleFormRules {

    /**
     * Whether a successful decode of [decodedVin] replaces values that came from another VIN, i.e.
     * the form already holds data for a different, non-blank VIN ([baselineVin]: the last decoded
     * VIN, or the vehicle's stored VIN when nothing was decoded yet). Then a blank decoded field
     * clears the old value instead of keeping the previous vehicle's trim/drivetrain/fuel type.
     */
    fun replacesStaleValues(baselineVin: String, decodedVin: String): Boolean =
        baselineVin.isNotBlank() && baselineVin != decodedVin

    /** The form value after a decode: the decoded value, or (when blank) [current] unless it's stale. */
    fun decodedText(decoded: String?, current: String, replaceStale: Boolean): String = when {
        !decoded.isNullOrBlank() -> decoded
        replaceStale -> ""
        else -> current
    }

    /**
     * The specs row to store on save.
     *
     * - A decode for the VIN being saved ([pendingVin] == [currentVin]) wins when the vehicle is
     *   new, has no specs yet, or its VIN changed.
     * - A changed (or cleared) VIN without a matching decode drops the old decoded specs.
     * - An unchanged VIN keeps the stored specs (the user may have edited them on the Specs tab).
     *
     * The user's custom spec rows and the sync key (uuid) of an existing row always survive.
     */
    fun specsToSave(
        vehicleId: Long,
        existing: VehicleSpecs?,
        pending: VehicleSpecs?,
        pendingVin: String?,
        originalVin: String,
        currentVin: String,
        fuelType: String?,
    ): VehicleSpecs {
        val decodedForCurrent = pending?.takeIf { pendingVin != null && pendingVin == currentVin }
        val vinChanged = currentVin != originalVin
        val base = when {
            existing == null -> decodedForCurrent ?: VehicleSpecs(vehicleId = vehicleId)
            !vinChanged -> existing
            else -> (decodedForCurrent ?: VehicleSpecs(vehicleId = vehicleId)).copy(
                customSpecs = existing.customSpecs,
                uuid = existing.uuid,
                updatedAt = existing.updatedAt,
            )
        }
        return base.copy(vehicleId = vehicleId, fuelType = fuelType?.trim()?.takeIf { it.isNotBlank() })
    }

    /** True for a VIN that isn't the standard 17-character format (older cars and bikes may have shorter ones). */
    fun isNonStandardVin(vin: String): Boolean = vin.isNotBlank() && !VinValidator.isValidVin(vin)

    /** Another vehicle (not [selfId]) that already uses [vin], or null. */
    fun duplicateVinVehicle(vin: String, vehicles: List<Vehicle>, selfId: Long): Vehicle? {
        if (vin.isBlank()) return null
        val wanted = VinValidator.normalize(vin)
        return vehicles.firstOrNull { it.id != selfId && it.vin.isNotBlank() && VinValidator.normalize(it.vin) == wanted }
    }

    /**
     * Checks shown before saving (null = nothing to confirm). Only run when the VIN is new or
     * changed, so a vehicle saved once with a short VIN isn't questioned on every edit.
     */
    fun saveCheckFor(
        vin: String,
        originalVin: String,
        vehicles: List<Vehicle>,
        selfId: Long,
    ): VehicleSaveCheck? {
        if (vin.isBlank() || vin == originalVin) return null
        val nonStandardLength = vin.length.takeIf { isNonStandardVin(vin) }
        val duplicate = duplicateVinVehicle(vin, vehicles, selfId)
        if (nonStandardLength == null && duplicate == null) return null
        return VehicleSaveCheck(
            nonStandardVinLength = nonStandardLength,
            duplicateVehicleName = duplicate?.let { v ->
                listOfNotNull(v.year?.toString(), v.make, v.model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { v.vin }
            },
        )
    }
}

/** What the "Check before saving" dialog lists; saving after confirming is always allowed. */
data class VehicleSaveCheck(
    /** Length of a VIN that isn't 17 characters, or null when the format is fine. */
    val nonStandardVinLength: Int? = null,
    /** Display name of another vehicle with the same VIN, or null. */
    val duplicateVehicleName: String? = null,
)
