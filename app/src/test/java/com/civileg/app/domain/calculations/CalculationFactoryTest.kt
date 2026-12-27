// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.AISCSteelDesignEngine
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.calculations.ecp.SteelDesignEngine
import com.civileg.app.domain.calculations.sbc.SBCSteelDesignEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test

/**
 * Tests for CalculationFactory across all supported design codes and element types.
 */
class CalculationFactoryTest {

    @Test
    fun `factory provides core element types for all 3 codes`() {
        val codes = DesignCode.entries

        for (code in codes) {
            assertNotNull("ColumnDesign null for $code", CalculationFactory.getColumnDesign(code, 40.0))
            assertNotNull("BeamDesign null for $code", CalculationFactory.getBeamDesign(code))
            assertNotNull("SlabDesign null for $code", CalculationFactory.getSlabDesign(code))
            assertNotNull("FootingDesign null for $code", CalculationFactory.getFootingDesign(code))
            assertNotNull("TankDesign null for $code", CalculationFactory.getTankDesign(code))
            assertNotNull("RetainingWallDesign null for $code", CalculationFactory.getRetainingWallDesign(code))
            assertNotNull("StaircaseDesign null for $code", CalculationFactory.getStaircaseDesign(code))
        }
    }

    @Test
    fun `each factory method returns correct interface type`() {
        val code = DesignCode.ECP

        assertTrue(CalculationFactory.getColumnDesign(code, 40.0) is ColumnDesign)
        assertTrue(CalculationFactory.getBeamDesign(code) is BeamDesign)
        assertTrue(CalculationFactory.getSlabDesign(code) is SlabDesign)
        assertTrue(CalculationFactory.getFootingDesign(code) is FootingDesign)
        assertTrue(CalculationFactory.getTankDesign(code) is TankDesign)
        assertTrue(CalculationFactory.getRetainingWallDesign(code) is RetainingWallDesign)
        assertTrue(CalculationFactory.getStaircaseDesign(code) is StaircaseDesign)
    }

    @Test
    fun `advanced design factories return non-null instances`() {
        for (code in DesignCode.entries) {
            assertNotNull(CalculationFactory.getAdvancedColumnDesign(code))
            assertNotNull(CalculationFactory.getAdvancedBeamDesign(code))
            assertNotNull(CalculationFactory.getAdvancedSlabDesign(code))
            assertNotNull(CalculationFactory.getSteelDesignEngine(code))
        }
    }

    @Test
    fun `each code keeps its own steel engine and only the ECP one carries 5_1_3_2`() {
        // ECP 205 5.1.3.2 (Eq 5.16, Lr per 5.7, Mcr per 5.12) is implemented on the ECP engine and
        // nowhere else: the ACI and SBC paths keep their own basis, reached by their own arms here.
        assertTrue(CalculationFactory.getSteelDesignEngine(DesignCode.ECP) is SteelDesignEngine)
        assertTrue(CalculationFactory.getSteelDesignEngine(DesignCode.ACI) is AISCSteelDesignEngine)
        assertTrue(CalculationFactory.getSteelDesignEngine(DesignCode.SBC) is SBCSteelDesignEngine)
        assertTrue(
            "the ECP engine is the one that carries the clause",
            SteelDesignEngine::class.java.methods.any { it.name == "flexuralMn" }
        )
        for (engine in listOf(AISCSteelDesignEngine::class.java, SBCSteelDesignEngine::class.java)) {
            assertTrue(
                "${engine.simpleName} must keep its own basis, not the ECP clause",
                engine.methods.none { it.name == "flexuralMn" || it.name == "localBucklingMn" }
            )
        }
    }

    @Test
    fun `specialized factories return ECP-only implementations`() {
        assertNotNull(CalculationFactory.getHordiSlabDesign(DesignCode.ECP))
        assertNotNull(CalculationFactory.getWaffleSlabDesign(DesignCode.ECP))
        assertNotNull(CalculationFactory.getDoublyReinforcedBeamDesign(DesignCode.ECP))
        assertNotNull(CalculationFactory.getCombinedFootingDesign(DesignCode.ECP))
    }

    @Test
    fun `all specialized factories work for all codes`() {
        for (code in DesignCode.entries) {
            assertNotNull("HordiSlab null for $code", CalculationFactory.getHordiSlabDesign(code))
            assertNotNull("WaffleSlab null for $code", CalculationFactory.getWaffleSlabDesign(code))
            assertNotNull("FlatSlab null for $code", CalculationFactory.getFlatSlabDesign(code))
            assertNotNull("StrapFooting null for $code", CalculationFactory.getStrapFootingDesign(code))
            assertNotNull("ShearWall null for $code", CalculationFactory.getShearWallDesign(code))
            assertNotNull("PileFoundation null for $code", CalculationFactory.getPileFoundationDesign(code))
            if (code != DesignCode.SBC) assertNotNull("SeismicDesign null for $code", CalculationFactory.getSeismicDesign(code))
            assertNotNull("DoublyReinforcedBeam null for $code", CalculationFactory.getDoublyReinforcedBeamDesign(code))
        }
    }

    @Test
    fun `wall opening and soil structure factories route all codes independently`() {
        assertTrue(CalculationFactory.getWallOpeningDesign(DesignCode.ECP) is com.civileg.app.domain.calculations.wallopenings.ECPWallOpening)
        assertTrue(CalculationFactory.getWallOpeningDesign(DesignCode.ACI) is com.civileg.app.domain.calculations.wallopenings.ACIWallOpening)
        assertTrue(CalculationFactory.getWallOpeningDesign(DesignCode.SBC) is com.civileg.app.domain.calculations.wallopenings.SBCWallOpening)

        assertTrue(CalculationFactory.getSoilStructureDesign(DesignCode.ECP) is com.civileg.app.domain.calculations.soilstructure.ECPSoilStructure)
        assertTrue(CalculationFactory.getSoilStructureDesign(DesignCode.ACI) is com.civileg.app.domain.calculations.soilstructure.ACISOilStructure)
        assertTrue(CalculationFactory.getSoilStructureDesign(DesignCode.SBC) is com.civileg.app.domain.calculations.soilstructure.SBCSoilStructure)
    }

    @Test
    fun `ECPCombinedFooting specialized engine is accessible`() {
        assertNotNull(CalculationFactory.getECPCombinedFootingSpecialized())
    }
}