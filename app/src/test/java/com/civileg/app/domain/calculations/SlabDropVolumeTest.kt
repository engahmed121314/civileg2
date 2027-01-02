package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedSlab
import com.civileg.app.domain.calculations.ecp.ECPAdvancedSlab
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Test
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass

/**
 * ECP 203-2025 Table 4-13, exposure class 1 with the very-dry carbonation row of Table 2-21: 20 mm of cover at fcu
 * above 25 N/mm2, which is the case the old hard-coded 20 mm was silently assuming.
 */
private val EXPOSURE_CLASS = EcpExposureClass.FIRST
private val DURABILITY_ROW = EcpDurabilityRow.CARBONATION_VERY_DRY


/**
 * A flat slab's concrete is its geometry: the panel area times its thickness, plus the drops' own volume.
 * 6.0 x 6.0 m panel, 250 mm slab, a 2.0 m square drop 100 mm thick: drop volume 0.4 m3 over 36.0 m2 is an
 * equivalent 11.111 mm, so the depth is 261.111 mm and the volume is 36.0 x 0.261111 = 9.4 m3.
 * The factors this replaces read 270 mm (ECP, 0.2) and 265 mm (ACI, 0.15), two different numbers for one member.
 */
class SlabDropVolumeTest {

    private val slab = SlabType.FlatSlab(
        thickness = 250.0,
        dropPanelThickness = 100.0,
        dropPanelSize = 2.0,
        panelLength = 6.0,
        panelWidth = 6.0,
        columnSize = 500.0
    )

    @Test
    fun `ECP and ACI print the same drop volume for the same geometry`() {
        val ecp = ECPAdvancedSlab().designSlab(slab, 30.0, 400.0, 4.0, 3.0, null, LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )
        val aci = ACIAdvancedSlab(com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER).designSlab(slab, 30.0, 400.0, 4.0, 3.0, null, LoadCombination.DEAD_LIVE)
        assertEquals("ECP flat slab concrete: actual ${ecp.concreteVolume} against expected 9.4",
            9.4, ecp.concreteVolume, 1e-9)
        assertEquals("ACI flat slab concrete: actual ${aci.concreteVolume} against expected 9.4",
            9.4, aci.concreteVolume, 1e-9)
        assertEquals("the two codes must print the same member: ECP ${ecp.concreteVolume} against ACI ${aci.concreteVolume}",
            ecp.concreteVolume, aci.concreteVolume, 1e-9)
    }
}
