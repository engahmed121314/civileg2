package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign

/**
 * Wall opening lintel per ACI 318M-14 (metric). All math lives in
 * [AciSbcWallOpeningCore]; this class only binds the ACI printed pages.
 *
 * Citation copy: ACI 318M-14 PDF whose body was cross-verified clause by
 * clause against SBC 304-CR-18 (adopted from ACI 318-14); provenance caveat
 * noted in the task record. Printed page = PDF page - 2.
 */
class ACIWallOpening : WallOpeningDesign {

    override fun design(inputs: WallOpeningDesign.Inputs): WallOpeningDesign.Result =
        CORE.design(inputs)

    private companion object {
        private val CORE = AciSbcWallOpeningCore(
            AciSbcWallOpeningCore.Lane(
                codeName = "ACI 318M-14",
                sbcShear = false,
                pPhi = "Table 21.2.1, ACI 318M-14 p. 341",
                pTensionControlled = "Table 21.2.2, ACI 318M-14 p. 341",
                pEs = "20.2.2.2, ACI 318M-14 p. 327",
                pStressBlock = "22.2.2.4.1, ACI 318M-14 p. 348",
                pBeta1 = "Table 22.2.2.4.3, ACI 318M-14 p. 349",
                pAsMin = "9.6.1.2, ACI 318M-14 p. 137",
                pShearSection = "9.4.3.2, ACI 318M-14 p. 132",
                pVc = "22.5.5.1, ACI 318M-14 p. 354",
                pVs = "22.5.10.5.3, ACI 318M-14 p. 359",
                pAvMin = "Table 9.6.3.3, ACI 318M-14 p. 139",
                pSmax = "Table 9.7.6.2.2, ACI 318M-14 p. 146",
                pDeepScreen = "9.9.1.1, ACI 318M-14 p. 151",
                pDeepLimit = "9.9.2.1, ACI 318M-14 p. 151",
                pDeepReinf = "9.9.3.1, ACI 318M-14 p. 151-152",
                pDeepSpacing = "9.9.4.3, ACI 318M-14 p. 152",
                pTrim = "11.7.5.1, ACI 318M-14 p. 170-171",
                pTwoLayers = "11.7.2.3, ACI 318M-14 p. 169",
                pWallMin = "Table 11.6.1, ACI 318M-14 p. 169",
                pWallSpacing = "11.7.2.1 / 11.7.3.1, ACI 318M-14 p. 169",
                pLambda = "Table 19.2.4.2, ACI 318M-14 p. 316"
            )
        )
    }
}
