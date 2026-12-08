package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign

/**
 * Wall opening lintel per SBC 304-CR-2018. All math lives in
 * [AciSbcWallOpeningCore]; this class only binds the SBC clause references.
 *
 * Shear follows the Saudi text: Vc from the detailed Table 22.5.5.1
 * with the row (c) cap; SBC 22.5.5.1 is quoted as
 * printed and the ACI 0.17*sqrt(fc') equation is not used.
 *
 * Citation copy: the SBC 304-CR-2018 PDF (text layer), verified from footers.
 */
class SBCWallOpening : WallOpeningDesign {

    override fun design(inputs: WallOpeningDesign.Inputs): WallOpeningDesign.Result =
        CORE.design(inputs)

    private companion object {
        private val CORE = AciSbcWallOpeningCore(
            AciSbcWallOpeningCore.Lane(
                codeName = "SBC 304-CR-2018",
                sbcShear = true,
                pPhi = "Table 21.2.1, SBC 304-CR-18",
                pTensionControlled = "Table 21.2.2, SBC 304-CR-18",
                pEs = "20.2.2.2, SBC 304-CR-18",
                pStressBlock = "22.2.2.4.1, SBC 304-CR-18",
                pBeta1 = "Table 22.2.2.4.3, SBC 304-CR-18",
                pAsMin = "9.6.1.2, SBC 304-CR-18",
                pShearSection = "9.4.3.2, SBC 304-CR-18",
                pVc = "Table 22.5.5.1, SBC 304-CR-18",
                pVs = "22.5.10.5.3, SBC 304-CR-18",
                pAvMin = "Table 9.6.3.3, SBC 304-CR-18",
                pSmax = "Table 9.7.6.2.2, SBC 304-CR-18",
                pDeepScreen = "9.9.1.1, SBC 304-CR-18",
                pDeepLimit = "9.9.2.1, SBC 304-CR-18",
                pDeepReinf = "9.9.3.1, SBC 304-CR-18",
                pDeepSpacing = "9.9.4.3, SBC 304-CR-18",
                pTrim = "11.7.5.1, SBC 304-CR-18",
                pTwoLayers = "11.7.2.3, SBC 304-CR-18",
                twoLayerMinThicknessMm = 250.0,   // 11.7.2.3 as printed: h greater than 250 mm
                twoLayerThresholdText = "250 mm",
                pWallMin = "Table 11.6.1, SBC 304-CR-18",
                pWallSpacing = "11.7.2.1 / 11.7.3.1, SBC 304-CR-18",
                pLambda = "Table 19.2.4.2, SBC 304-CR-18"
            )
        )
    }
}
