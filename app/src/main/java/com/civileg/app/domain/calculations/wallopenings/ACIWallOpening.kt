// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign

/**
 * Wall opening lintel per ACI 318M (metric). All math lives in
 * [AciSbcWallOpeningCore]; this class only binds the ACI clause references.
 *
 * Citation copy: ACI 318M PDF whose body was cross-verified clause by
 * clause against SBC 304 (adopted from ACI 318); provenance caveat
 * noted in the task record.
 */
class ACIWallOpening : WallOpeningDesign {

    override fun design(inputs: WallOpeningDesign.Inputs): WallOpeningDesign.Result =
        CORE.design(inputs)

    private companion object {
        private val CORE = AciSbcWallOpeningCore(
            AciSbcWallOpeningCore.Lane(
                codeName = "ACI 318",
                sbcShear = false,
                pPhi = "Table 21.2.1, ACI 318M",
                pTensionControlled = "Table 21.2.2, ACI 318M",
                pEs = "20.2.2.2, ACI 318M",
                pStressBlock = "22.2.2.4.1, ACI 318M",
                pBeta1 = "Table 22.2.2.4.3, ACI 318M",
                pAsMin = "9.6.1.2, ACI 318M",
                pShearSection = "9.4.3.2, ACI 318M",
                pVc = "22.5.5.1, ACI 318M",
                pVs = "22.5.10.5.3, ACI 318M",
                pAvMin = "Table 9.6.3.3, ACI 318M",
                pSmax = "Table 9.7.6.2.2, ACI 318M",
                pDeepScreen = "9.9.1.1, ACI 318M",
                pDeepLimit = "9.9.2.1, ACI 318M",
                pDeepReinf = "9.9.3.1, ACI 318M",
                pDeepSpacing = "9.9.4.3, ACI 318M",
                pTwoLayers = "11.7.2.3, ACI 318M",
                pWallMin = "Table 11.6.1, ACI 318M",
                pWallSpacing = "11.7.2.1 / 11.7.3.1, ACI 318M",
                pLambda = "Table 19.2.4.2, ACI 318M"
            )
        )
    }
}
