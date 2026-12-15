package com.fearmikey.garage.data.remote.lubelogger

import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName

/**
 * Updates overwrite every field, so [tags], [extraFields] and [files] are sent back unchanged.
 * For fuel fill-ups, [missedFuelUp] and [notes] sync both ways with FuelRecord; charging sessions
 * send the server's [missedFuelUp] back and use [notes] for the charging vendor.
 */
data class LubeLoggerGasRecordDto(
    @SerializedName("id") val id: Int? = null,
    @SerializedName("vehicleId") val vehicleId: Int? = null,
    @SerializedName("date") val date: String,
    @SerializedName("odometer") val odometer: String? = null, // Used for PUT/POST (string in LubeLogger Export models)
    @SerializedName("mileage") val mileage: Int? = null, // Used for GET (int in LubeLogger GasRecord models)
    @SerializedName("fuelConsumed") val fuelConsumed: String? = null, // Used for PUT/POST
    @SerializedName("gallons") val gallons: Double? = null, // Used for GET
    @SerializedName("cost") val cost: String? = null, // Used for PUT/POST
    @SerializedName("costDouble") val costDouble: Double? = null, // Some GETs might return double, we can rely on String for export/import models usually
    // LubeLogger's GasRecordExportModel declares these as *strings* and runs bool.Parse on them.
    // A JSON boolean (true) can't bind to a string property, so the whole add/update request is
    // rejected -- they must be sent as "True"/"False". GET returns them as strings too.
    @SerializedName("isFillToFull") val isFillToFull: String? = null,
    @SerializedName("missedFuelUp") val missedFuelUp: String? = null,
    // State of charge, only meaningful for EV charging records. Optional in LubeLogger's API: a
    // blank value is stored as 20/80, so gas fill-ups leave them out (null is never sent).
    @SerializedName("startingSoc") val startingSoc: String? = null,
    @SerializedName("endingSoc") val endingSoc: String? = null,
    @SerializedName("notes") val notes: String? = "",
    @SerializedName("tags") val tags: String? = null,
    @SerializedName("extraFields") val extraFields: List<LubeLoggerExtraFieldDto>? = null,
    @SerializedName("files") val files: List<JsonObject>? = null,
)
