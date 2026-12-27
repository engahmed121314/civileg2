// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign

/**
 * Wall opening lintel per SBC 304. All math lives in
 * [AciSbcWallOpeningCore]; this class only binds the SBC clause references.
 *
 * Shear follows the Saudi text: Vc from the detailed Table 22.5.5.1
 * with the row (c) cap; SBC 22.5.5.1 is quoted as
 * printed and the ACI 0.17*sqrt(fc') equation is not used.
 *
 * Citation copy: the SBC 304 PDF (text layer), verified from footers.
 */
class SBCWallOpening : WallOpeningDesign {

    override fun design(inputs: WallOpeningDesign.Inputs): WallOpeningDesign.Result =
        CORE.design(inputs)

    private companion object {
        private val CORE = AciSbcWallOpeningCore(
            AciSbcWallOpeningCore.Lane(
                codeName = "SBC 304-CR",
                sbcShear = true,
                pPhi = "Table 21.2.1, SBC 304",
                pTensionControlled = "Table 21.2.2, SBC 304",
                pEs = "20.2.2.2, SBC 304",
                pStressBlock = "22.2.2.4.1, SBC 304",
                pBeta1 = "Table 22.2.2.4.3, SBC 304",
                pAsMin = "9.6.1.2, SBC 304",
                pShearSection = "9.4.3.2, SBC 304",
                pVc = "Table 22.5.5.1, SBC 304",
                pVs = "22.5.10.5.3, SBC 304",
                pAvMin = "Table 9.6.3.3, SBC 304",
                pSmax = "Table 9.7.6.2.2, SBC 304",
                pDeepScreen = "9.9.1.1, SBC 304",
                pDeepLimit = "9.9.2.1, SBC 304",
                pDeepReinf = "9.9.3.1, SBC 304",
                pDeepSpacing = "9.9.4.3, SBC 304",
                pTwoLayers = "11.7.2.3, SBC 304",
                pWallMin = "Table 11.6.1, SBC 304",
                pWallSpacing = "11.7.2.1 / 11.7.3.1, SBC 304",
                pLambda = "Table 19.2.4.2, SBC 304"
            )
        )
    }
}
