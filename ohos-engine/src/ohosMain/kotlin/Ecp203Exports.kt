package eg.civil.core

import com.civileg.core.engine.rc.ecp.ECP203Engine
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.CName

/**
 * C entry points for the ECP 203 (Egyptian code) engine, called from the
 * HarmonyOS NAPI shell (ohos-shell/entry/src/main/cpp/napi_init.cpp).
 *
 * Convention: scalar inputs, scalar output. Invalid input returns NaN
 * (engines throw IllegalArgumentException via require(); exceptions must
 * never cross the NAPI boundary).
 */

/** ECP 203 Cl. 4-2-4-1: max axial load of a tied short column, in kN. */
@OptIn(ExperimentalNativeApi::class)
@CName("civileg_ecp203_short_column_capacity_kn")
fun civilegEcp203ShortColumnCapacityKn(
    acMm2: Double,
    astMm2: Double,
    fcuMpa: Double,
    fyMpa: Double,
): Double = try {
    ECP203Engine.calculateShortColumnCapacityKn(
        ECP203Engine.ShortColumnInput(
            acMm2 = acMm2,
            astMm2 = astMm2,
            fcuMpa = fcuMpa,
            fyMpa = fyMpa,
        )
    )
} catch (e: IllegalArgumentException) {
    Double.NaN
}

/**
 * ECP 203 Cl. 4-2-1: required tension steel As (mm2) for a singly-reinforced
 * rectangular beam. NaN on invalid input or an unsafe section.
 * A richer multi-field variant (bar count, spacing, lever arm) can be added
 * with a caller-supplied Float64Array out-buffer once this path is proven.
 */
@OptIn(ExperimentalNativeApi::class)
@CName("civileg_ecp203_beam_flexure_as_mm2")
fun civilegEcp203BeamFlexureAsMm2(
    muKnM: Double,
    fcuMpa: Double,
    fyMpa: Double,
    widthMm: Double,
    depthMm: Double,
    coverMm: Double,
    barDiameterMm: Double,
    stirrupDiameterMm: Double,
): Double = try {
    val r = ECP203Engine.designBeamFlexure(
        ECP203Engine.BeamFlexureInput(
            muKnM = muKnM,
            fcuMpa = fcuMpa,
            fyMpa = fyMpa,
            widthMm = widthMm,
            depthMm = depthMm,
            coverMm = coverMm,
            barDiameterMm = barDiameterMm,
            stirrupDiameterMm = stirrupDiameterMm,
        )
    )
    if (r.isSafe) r.asRequiredMm2 else Double.NaN
} catch (e: IllegalArgumentException) {
    Double.NaN
}
