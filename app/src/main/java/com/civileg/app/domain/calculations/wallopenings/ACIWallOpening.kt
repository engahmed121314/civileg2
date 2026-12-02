package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign

/**
 * Wall opening lintel per ACI 318M-14 (metric). All math lives in
 * [AciSbcWallOpeningCore]; this class only binds the lane identity.
 *
 * Clause mapping cross-verified against SBC 304-CR-18 (adopted from
 * ACI 318-14); provenance caveat noted in the task record.
 */
class ACIWallOpening : WallOpeningDesign {

    override fun design(inputs: WallOpeningDesign.Inputs): WallOpeningDesign.Result =
        CORE.design(inputs)

    private companion object {
        private val CORE = AciSbcWallOpeningCore(
            AciSbcWallOpeningCore.Lane(
                codeName = "ACI 318M-14",
                sbcShear = false
            )
        )
    }
}
