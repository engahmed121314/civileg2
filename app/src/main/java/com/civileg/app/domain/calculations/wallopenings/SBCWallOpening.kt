package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign

/**
 * Wall opening lintel per SBC 304-CR-2018. All math lives in
 * [AciSbcWallOpeningCore]; this class only binds the lane identity.
 *
 * Shear follows the Saudi text: Vc from the detailed Table 22.5.5.1
 * with the row (c) cap; SBC 22.5.5.1 is quoted as printed and the
 * ACI 0.17*sqrt(fc') equation is not used.
 */
class SBCWallOpening : WallOpeningDesign {

    override fun design(inputs: WallOpeningDesign.Inputs): WallOpeningDesign.Result =
        CORE.design(inputs)

    private companion object {
        private val CORE = AciSbcWallOpeningCore(
            AciSbcWallOpeningCore.Lane(
                codeName = "SBC 304-CR-2018",
                sbcShear = true
            )
        )
    }
}
