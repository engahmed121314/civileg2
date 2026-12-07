package com.civileg.app.ui.compose.screens

import androidx.annotation.StringRes
import com.civileg.app.R

/** Which required steel frame input is missing or invalid. The screen maps each one to a localized string. */
internal enum class WarehouseInputProblem {
    SPAN, BAY_SPACING, EAVE_HEIGHT, TOTAL_LENGTH, ROOF_SLOPE, DEAD_LOAD, LIVE_LOAD
}

@StringRes
internal fun WarehouseInputProblem.messageRes(): Int = when (this) {
    WarehouseInputProblem.SPAN -> R.string.steel_err_warehouse_span
    WarehouseInputProblem.BAY_SPACING -> R.string.steel_err_warehouse_bay_spacing
    WarehouseInputProblem.EAVE_HEIGHT -> R.string.steel_err_warehouse_eave_height
    WarehouseInputProblem.TOTAL_LENGTH -> R.string.steel_err_warehouse_length
    WarehouseInputProblem.ROOF_SLOPE -> R.string.steel_err_warehouse_roof_slope
    WarehouseInputProblem.DEAD_LOAD -> R.string.steel_err_warehouse_dead_load
    WarehouseInputProblem.LIVE_LOAD -> R.string.steel_err_warehouse_live_load
}

/**
 * Required-input check for the steel frame design button.
 *
 * The button used to parse each field with `?: return@AppButton`, so a blank or non-numeric entry made
 * the press do nothing at all: no message, no field marked, nothing on screen. A press that is refused
 * now says which field refused it. This reads the seven inputs the design actually takes; a value is
 * accepted only when it is a real number in the range the field is named for, and no range is invented
 * beyond "the dimension must exist" and "a load cannot be negative".
 */
internal object WarehouseInput {

    data class Values(
        val span: Double,
        val baySpacing: Double,
        val eaveHeight: Double,
        val totalLength: Double,
        val roofSlopeDeg: Double,
        val deadLoad: Double,
        val liveLoad: Double
    )

    sealed interface Read {
        data class Ready(val values: Values) : Read
        data class Rejected(val problem: WarehouseInputProblem) : Read
    }

    private fun number(raw: String): Double? =
        raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

    fun read(
        span: String,
        baySpacing: String,
        eaveHeight: String,
        totalLength: String,
        roofSlope: String,
        deadLoad: String,
        liveLoad: String
    ): Read {
        val s = number(span)?.takeIf { it > 0.0 } ?: return Read.Rejected(WarehouseInputProblem.SPAN)
        val b = number(baySpacing)?.takeIf { it > 0.0 } ?: return Read.Rejected(WarehouseInputProblem.BAY_SPACING)
        val h = number(eaveHeight)?.takeIf { it > 0.0 } ?: return Read.Rejected(WarehouseInputProblem.EAVE_HEIGHT)
        val l = number(totalLength)?.takeIf { it > 0.0 } ?: return Read.Rejected(WarehouseInputProblem.TOTAL_LENGTH)
        // A flat roof is a roof: the slope may be zero, it may not be negative or missing.
        val sl = number(roofSlope)?.takeIf { it >= 0.0 } ?: return Read.Rejected(WarehouseInputProblem.ROOF_SLOPE)
        val dl = number(deadLoad)?.takeIf { it >= 0.0 } ?: return Read.Rejected(WarehouseInputProblem.DEAD_LOAD)
        val ll = number(liveLoad)?.takeIf { it >= 0.0 } ?: return Read.Rejected(WarehouseInputProblem.LIVE_LOAD)
        return Read.Ready(Values(s, b, h, l, sl, dl, ll))
    }
}
