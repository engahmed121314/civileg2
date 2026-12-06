package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode

/**
 * The formula a shear wall step prints, taken from the method the selected engine runs.
 *
 * Read from the three wall engines, not from the generic slab list:
 *  - ECPShearWall.designWall assesses flexure by strain compatibility (0.67 fcu/gamma_c stress block, steel fy/gamma_s)
 *    and compares Mu directly with Mn: ECP applies material factors inside the strengths, not a phi on the resistance.
 *    Its vertical steel is a MINIMUM-STEEL LAYOUT, As = rho_min bw Lw over two curtains (designVerticalReinforcement),
 *    and the flexure capacity is a separate check: the vertical bars are not the flexural steel.
 *  - ACIShearWall solves As from moment equilibrium with the axial term,
 *    As = (Mu/phi - Pu (d - Lw/2)) / (fy (d - a/2)), a from 0.85 f'c bw a = As fy + Pu.
 *  - SBCShearWall chooses the smallest two-curtain layout with rho_l >= 0.0025 (11.6.2 a) and then checks it as
 *    Mu <= phi Mn by a P-M interaction; the required area it reports is that minimum.
 *
 * None of the three uses a lever arm of the form j d, which is what the page printed for every code.
 */
object ShearWallStepText {

    private const val ECP_FLEXURE =
        "Mu ≤ Mn (strain compatibility: 0.67fcu/γc stress block, steel fy/γs; this code applies no φ factor)"
    private const val PHI_FLEXURE =
        "Mu ≤ φMn (φ from the flexure strength-reduction table)"

    private const val ECP_VERTICAL =
        "As = ρmin·bw·Lw over two curtains (minimum-steel layout); flexure is assessed separately by strain compatibility"
    private const val ACI_VERTICAL =
        "As = (Mu/φ − Pu·(d − Lw/2))/(fy·(d − a/2)), a from 0.85f'c·bw·a = As·fy + Pu"
    private const val ACI_VERTICAL_MIN =
        "As = ρv,min·bw·Lw, distributed minimum (the flexural solution did not run)"
    private const val SBC_VERTICAL =
        "As = ρl,min·h·Lw over two curtains (minimum layout); that layout is then checked as Mu ≤ φMn"

    /** Step 2, Flexural Demand: how the engine compares the demand with its resistance. */
    fun flexuralDemand(code: DesignCode): String = when (code) {
        DesignCode.ECP -> ECP_FLEXURE
        DesignCode.ACI, DesignCode.SBC -> PHI_FLEXURE
    }

    /** Step 3, Vertical Reinforcement: how the engine obtained the area the row reports. */
    fun verticalSteel(code: DesignCode, flexureAssessed: Boolean): String = when (code) {
        DesignCode.ECP -> ECP_VERTICAL
        DesignCode.ACI -> if (flexureAssessed) ACI_VERTICAL else ACI_VERTICAL_MIN
        DesignCode.SBC -> SBC_VERTICAL
    }
}
