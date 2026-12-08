package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Test

class ECPColumnTest {
    
    private val column = ECPColumn()
    
    @Test
    fun `calculateAxialCapacity returns correct value for basic case`() {
        val capacity = column.calculateAxialCapacity(
            fcu = 25.0,
            fy = 420.0,
            width = 300.0,
            depth = 300.0,
            reinforcementArea = 1200.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        
        // Hand case, ECP 203-2020 Eq. [4-12-a]:
        // 0.35*25*(90000-1200) + 0.67*420*1200 = 777000 + 337680 = 1114680 N
        val expected = 1114.68 // kN
        
        assertEquals(expected, capacity, 0.1)
    }
    
    @Test
    fun `calculateReinforcement returns safe result for reasonable loads`() {
        val result = column.calculateReinforcement(
            fcu = 25.0,
            fy = 420.0,
            width = 400.0,
            depth = 400.0,
            axialLoad = 1500.0,
            momentX = 80.0,
            momentY = 40.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        
        assertTrue("Steel area should be positive", result.astRequired > 0)
        assertTrue("Provided steel should meet required", result.astProvided >= result.astRequired)
        assertTrue("Utilization should be calculated", result.utilizationRatio >= 0)
    }
    
    @Test
    fun `min and max reinforcement ratios are within code limits`() {
        val minRatio = column.getMinReinforcementRatio()
        val maxRatio = column.getMaxReinforcementRatio()
        
        assertEquals(0.008, minRatio, 0.0001) // 0.8%
        assertEquals(0.04, maxRatio, 0.0001)   // ECP 203-2025: 4% middle column
        assertTrue("Min should be less than max", minRatio < maxRatio)
    }
    
    @Test
    fun `ties spacing respects code limits`() {
        val result = column.calculateReinforcement(
            fcu = 30.0, fy = 420.0,
            width = 300.0, depth = 300.0,
            axialLoad = 1000.0, momentX = 0.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        
        assertTrue("Ties spacing >= min", result.tiesSpacing >= column.getMinSpacing())
        assertTrue("Ties spacing <= max", result.tiesSpacing <= column.getMaxSpacing())
    }
}

/**
 * Steel from the P-M interaction at the design moment Pu x max(e, e_min) (ECP 203-2025 4-1, Table 4-1).
 * Section 300 x 300, fcu 25, fy 420, d' = 50 mm. Before: Eq 4-12-a domain flag made every column with
 * e > max(0.05 t, 20 mm) fail, and steel was scaled by the unsourced factor 1 + Mu/(Pu 0.1 h).
 */
class ECPColumnEq412DomainTest {
    private val column = ECPColumn()

    @org.junit.Test
    fun `interaction point for c 150 is reproduced by hand`() {
        // b = h = 300, d = 250, As = 2000 (1000 per face), fc = 0.67 x 25 / 1.5 = 11.1667, a = 0.8 x 150 = 120
        // Cc = 11.1667 x 300 x 120 = 402 000 N; eps_s1 = eps_s2 = 0.003 x 100 / 150 = 0.002 -> fs = 365.22 MPa (fy/gs, below 400)
        // Fs1 = 365 217 N tension; Fs2 = 1000 x (365.22 - 11.17) = 354 058 N compression (concrete displaced)
        // Pu = 402 000 + 354 058 - 365 217 = 390.84 kN
        // Mu = 402 000 x 90 + 354 058 x 100 + 365 217 x 100 = 108.11 kN.m (tension steel moment adds; the old code subtracted it)
        val pts = column.generateInteractionDiagram(25.0, 420.0, 300.0, 300.0, 2000.0, 50.0, 24)
        org.junit.Assert.assertEquals(108.11, pts[10].first, 0.05)
        org.junit.Assert.assertEquals(390.84, pts[10].second, 0.05)
    }

    @org.junit.Test
    fun `eccentric column is sized by the interaction and passes`() {
        // Pu 500 kN, M 100 kN.m: capacity at 1935 mm2 is 100.4 kN.m (hand-checked point above scales the same way)
        val r = column.calculateReinforcement(25.0, 420.0, 300.0, 300.0, 500.0, 100.0, 0.0,
            com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE)
        org.junit.Assert.assertTrue(r.isSafe)
        org.junit.Assert.assertEquals(1935.0, r.astRequired, 50.0)
        org.junit.Assert.assertTrue(r.astProvided >= r.astRequired)
    }

    @org.junit.Test
    fun `small moment keeps the minimum steel`() {
        val r = column.calculateReinforcement(25.0, 420.0, 300.0, 300.0, 500.0, 5.0, 0.0,
            com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE)
        org.junit.Assert.assertTrue(r.isSafe)
        org.junit.Assert.assertEquals(720.0, r.astRequired, 1.0) // 0.8 % of 90 000
    }

    @org.junit.Test
    fun `section too small for the demand fails`() {
        val r = column.calculateReinforcement(25.0, 420.0, 300.0, 300.0, 1000.0, 200.0, 0.0,
            com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE)
        org.junit.Assert.assertFalse(r.isSafe)
    }

    @Test
    fun `purely axial column is not reported unsafe by the interaction screen`() {
        // Regression: with Mx = My = 0 the old scan found no diagram point at M = 0 and returned capacity 0.
        val result = column.calculateReinforcement(
            fcu = 25.0, fy = 400.0, width = 300.0, depth = 300.0,
            axialLoad = 1000.0, momentX = 0.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue("axial only, inside Eq 4-12-a domain: ${result.codeNotes}", result.isSafe)
    }

    @Test
    fun `interaction screen still fails an overloaded column`() {
        val result = column.calculateReinforcement(
            fcu = 25.0, fy = 400.0, width = 300.0, depth = 300.0,
            axialLoad = 1000.0, momentX = 150.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertFalse(result.isSafe)
    }

    @Test
    fun `an axially loaded column names the ties clause beside the other three references`() {
        // The ties reference was the one column clause the engine never named, so the note that translates it
        // (LocalizedEngineNotes, note_col_ties_ref) never fired on a column run. An axial column is the run where
        // all four references are in scope at once.
        val result = column.calculateReinforcement(
            fcu = 30.0, fy = 420.0, width = 400.0, depth = 400.0,
            axialLoad = 800.0, momentX = 0.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        val references = listOf(
            CodeReference.ECP.COLUMN_AXIAL,
            CodeReference.ECP.COLUMN_REINFORCEMENT_MIN,
            CodeReference.ECP.COLUMN_REINFORCEMENT_MAX,
            CodeReference.ECP.COLUMN_TIES,
        )
        references.forEach { reference ->
            assertTrue("codeNotes does not name \"$reference\": ${result.codeNotes}", reference in result.codeNotes)
        }
    }
}
