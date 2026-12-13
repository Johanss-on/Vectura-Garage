package com.fearmikey.garage.ui.vehicle

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.fearmikey.garage.R

/**
 * Charging instead of fuel wording for electric vehicles: the Fuel tab of a pure EV only holds
 * charging sessions, so its tab and the Expenses card say "Charging" rather than "Fuel"/"fill-ups".
 */
object EvWording {

    /** Tab title: "Charging" for the Fuel tab of a pure EV, the tab's own title otherwise. */
    @StringRes
    fun tabTitleRes(tab: VehicleTab, isPureEv: Boolean): Int =
        if (tab == VehicleTab.FUEL && isPureEv) R.string.tab_charging else tab.titleRes

    /**
     * Whether the Expenses energy card talks about charging: no fuel fill-ups in the period and
     * either a pure EV or only charging sessions logged. A plug-in hybrid with both keeps "Fuel".
     */
    fun usesChargingWording(isPureEv: Boolean, fuelFillUps: Int, chargingSessions: Int): Boolean =
        fuelFillUps == 0 && (isPureEv || chargingSessions > 0)

    @StringRes
    fun energySpentTitleRes(charging: Boolean): Int =
        if (charging) R.string.cost_charging_spent else R.string.cost_fuel_spent

    @PluralsRes
    fun energyCountRes(charging: Boolean): Int =
        if (charging) R.plurals.cost_charging_sessions else R.plurals.cost_fillups
}
