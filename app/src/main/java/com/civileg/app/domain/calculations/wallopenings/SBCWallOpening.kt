package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign

/**
 * Wall opening lintel per SBC 304-CR-2018. All math lives in
 * [AciSbcWallOpeningCore]; this class only binds the SBC printed pages.
 *
 * Shear follows the Saudi text: Vc from the detailed Table 22.5.5.1
 * (p. 182) with the row (c) cap; SBC 22.5.5.1 (p. 174) is quoted as
 * printed and the ACI 0.17*sqrt(fc') equation is not used.
 *
 * Citation copy: Ahmed's SBC 304-CR-2018 PDF (text layer). Printed page =
 * PDF page - 19, verified from footers.
 */
class SBCWallOpening : WallOpeningDesign {

    override fun design(inputs: WallOpeningDesign.Inputs): WallOpeningDesign.Result =
        CORE.design(inputs)

    private companion object {
        private val CORE = AciSbcWallOpeningCore(
            AciSbcWallOpeningCore.Lane(
                codeName = "SBC 304-CR-2018",
                sbcShear = true,
                pPhi = "Table 21.2.1, SBC 304-CR-18 p. 169",
                pTensionControlled = "Table 21.2.2, SBC 304-CR-18 p. 168-169",
                pEs = "20.2.2.2, SBC 304-CR-18 p. 158",
                pStressBlock = "22.2.2.4.1, SBC 304-CR-18 p. 172",
                pBeta1 = "Table 22.2.2.4.3, SBC 304-CR-18 p. 172",
                pAsMin = "9.6.1.2, SBC 304-CR-18 p. 68",
                pShearSection = "9.4.3.2, SBC 304-CR-18 p. 67",
                pVc = "Table 22.5.5.1, SBC 304-CR-18 p. 182",
                pVs = "22.5.10.5.3, SBC 304-CR-18 p. 176",
                pAvMin = "Table 9.6.3.3, SBC 304-CR-18 p. 69",
                pSmax = "Table 9.7.6.2.2, SBC 304-CR-18 p. 71",
                pDeepScreen = "9.9.1.1, SBC 304-CR-18 p. 72",
                pDeepLimit = "9.9.2.1, SBC 304-CR-18 p. 72",
                pDeepReinf = "9.9.3.1, SBC 304-CR-18 p. 72",
                pDeepSpacing = "9.9.4.3, SBC 304-CR-18 p. 73",
                pTrim = "11.7.5.1, SBC 304-CR-18 p. 85",
                pTwoLayers = "11.7.2.3, SBC 304-CR-18 p. 85",
                pWallMin = "Table 11.6.1, SBC 304-CR-18 p. 88",
                pWallSpacing = "11.7.2.1 / 11.7.3.1, SBC 304-CR-18 p. 85",
                pLambda = "Table 19.2.4.2, SBC 304-CR-18 p. 152"
            )
        )
    }
}
