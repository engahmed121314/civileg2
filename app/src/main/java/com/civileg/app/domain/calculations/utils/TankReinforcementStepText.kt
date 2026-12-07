package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode

/**
 * The reinforcement formula a tank step prints, taken from the method the selected engine runs.
 *
 * Read from the three tank engines on this path, not from the generic slab list:
 *  - ECPTank.designRectangularWall and ECPTank.designRectBase both design through designWaterFlexure:
 *    K = Mu/(fcu b d^2), z from the K method, As = Mu/(beta_cr fy/gamma_s z), floored at As,min. beta_cr is the
 *    crack-control factor of Tables 4-14/4-15 and appears in no other engine's formula on this page.
 *  - ECPTank.designBase (circular) uses the same K method WITHOUT beta_cr.
 *  - ECPTank.designCircularWall reports hoop steel: As = T gamma_Q/(fy/gamma_s) with T = gamma_w h R, floored at
 *    rho_min b t. It is a tension area, not a flexural one, and the vertical flexural steel is not what the row prints.
 *  - ACITank/SBCTank walls and base design by Rn-rho with f'c = 0.8 fcu, floored at the gross-area minimum.
 *  - ACITank/SBCTank designCircularWall report hoop steel: As = T/(phi fy), floored at the transverse minimum.
 */
object TankReinforcementStepText {

    private const val ECP_FLEXURE_RECT =
        "K = Mu/(fcu·b·d²), z from the K method, As = Mu/(βcr·fy/γs·z), As = max(As, As,min)"
    private const val ECP_FLEXURE_CIRCULAR =
        "K = Mu/(fcu·b·d²), z from the K method, As = Mu/(fy/γs·z), As = max(As, As,min)"
    private const val ECP_HOOP =
        "Hoop tension: T = γw·hw·R, As = T·γQ/(fy/γs), As = max(As, ρmin·b·t)"
    private const val ACI_SBC_FLEXURE =
        "Rn = Mu/(φ·b·d²), ρ = (0.85f'c/fy)·(1 - √(1 - 2Rn/(0.85f'c))), f'c = 0.8fcu, As = max(ρ·b·d, As,min)"
    private const val ACI_SBC_HOOP =
        "Hoop tension: T = γw·hw·R·γF, As = T/(φ·fy), As = max(As, As,min)"

    /** Step 4, Wall Reinforcement: the wall steel the engine reported as the wall reinforcement. */
    fun wall(code: DesignCode, circular: Boolean): String = when (code) {
        DesignCode.ECP -> if (circular) ECP_HOOP else ECP_FLEXURE_RECT
        DesignCode.ACI, DesignCode.SBC -> if (circular) ACI_SBC_HOOP else ACI_SBC_FLEXURE
    }

    /** Step 5, Base Reinforcement: the base steel the engine reported as the base reinforcement. */
    fun base(code: DesignCode, circular: Boolean): String = when (code) {
        DesignCode.ECP -> if (circular) ECP_FLEXURE_CIRCULAR else ECP_FLEXURE_RECT
        DesignCode.ACI, DesignCode.SBC -> ACI_SBC_FLEXURE
    }
}
