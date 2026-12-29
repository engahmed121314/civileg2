package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.LandingSpanDirection
import com.civileg.app.domain.calculations.base.StairAnalysisStatus
import com.civileg.app.domain.calculations.base.StairCheckKind
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.StairResultGate
import org.junit.Assert.*
import org.junit.Test

class StairContractTest {
    // This path does not consult SettingsManager; isolate the production wrapper from Android storage.
 private fun engine(): CalculatorEngine {
  // No SettingsManager field is used by the path under test. Avoid a compile-time
  // dependency on JDK-internal packages that Android's unit-test bootclasspath hides.
  val type=Class.forName("sun.misc.Unsafe")
  val field=type.getDeclaredField("theUnsafe").apply { isAccessible=true }
  return type.getMethod("allocateInstance",Class::class.java)
   .invoke(field.get(null),CalculatorEngine::class.java) as CalculatorEngine
 }

    private fun design(type: CalculatorEngine.StairType = CalculatorEngine.StairType.SINGLE_FLIGHT,
                       width: Double = 1400.0,
                       support: StairSupportCondition = StairSupportCondition.UNSPECIFIED,
                       landing: Double? = null) = engine().designStaircase(
        type, 4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0,
        DesignCode.ECP, width, support, landing, landing, landing)

    /**
     * The case-model row as the result presents it. It is a model-availability flag rather than a
     * code check, so the engine labels it with its kind and the row never reads as a code pass.
     */
    private fun caseModelRow(r: CalculatorEngine.StairResult) =
        r.safetyChecks.first { it.name == StairCheckKind.ASSUMPTION.prefix + "Case model support" }

    @Test fun traceUsesSelectedEngineFormsAndAreaLoadUnits() {
        for (code in DesignCode.entries) {
            val r = engine().designStaircase(CalculatorEngine.StairType.SINGLE_FLIGHT,
                4.0,150.0,300.0,5.0,4.0,25.0,360.0,code,1400.0,
                StairSupportCondition.SIMPLY_SUPPORTED)
            assertEquals("kN/m2",r.calculationSteps[1].unit)
            assertTrue(r.calculationSteps[3].formula.contains(if(code==DesignCode.ECP) "fy/1.15" else "0.9*b*d^2"))
            assertTrue(r.calculationSteps[3].formulaWithValues.contains("mm2/m; dia"))
            assertTrue(r.calculationSteps[4].formula.contains("0.20*As,main"))
            assertTrue(r.calculationSteps[2].formula.contains("0.1250"))
            // Every check on this case is assessed and no landing is part of it, so acceptance follows the checks.
            assertEquals(r.isSafe, r.codeAcceptanceComplete)
        }
    }

    @Test fun invalidFlexuralRootCannotPassAsZeroRequiredRatio() {
        for (designer in listOf(com.civileg.app.domain.calculations.aci.ACIStaircase(),com.civileg.app.domain.calculations.sbc.SBCStaircase())) {
            val result=designer.designStaircase(com.civileg.app.domain.calculations.base.StaircaseInput(
                stairType=com.civileg.app.domain.calculations.base.StairType.STRAIGHT,
                span=8.0,totalRise=3.0,stairWidth=1.2,waistThickness=120.0,
                fcu=25.0,fy=400.0,deadLoad=1000.0,liveLoad=500.0))
            assertFalse(result.safetyChecks.first { it.name.startsWith("Flexure") }.isSafe)
            assertFalse(result.isSafe)
            assertTrue(result.codeNotes.any { it.contains("No singly reinforced") })
        }
    }

    @Test fun cantileverIsDesignedAsAStepCantileverOnEveryLane() {
        // The statics follows the case, not the code: a cantilever step is M = wu W^2/2 and V = wu W in
        // every lane, on that lane's own factored load. The lanes differ in resistance and detailing.
        for (code in DesignCode.entries) {
            val result = engine().designStaircase(CalculatorEngine.StairType.CANTILEVER,
                4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, code, 1400.0)
            assertEquals("$code", StairAnalysisStatus.CASE_MODEL_IMPLEMENTED, result.analysisStatus)
            assertTrue("$code: the cantilever carries a design", result.concreteVolume > 0.0)
            assertTrue("$code: the model is a cantilever over the stair width",
                result.qualificationNotes.any { it.contains("cantilever stair") })
            // Derived from the fields, not transcribed: the member spans the stair width, and the moment
            // and shear are the cantilever ones on the lane's own factored load.
            assertEquals("$code: the analysis span is the stair width", 1.4, result.analysisSpanM, 1e-9)
            assertEquals("$code: M = wu W^2/2", result.wu * 1.4 * 1.4 / 2.0, result.mu, 1e-9)
            assertTrue("$code: the case is a design", StairResultGate.isDesignUsable(result))
        }
        // The case that is still refused: a support condition declared on a step model. It is refused, not
        // designed with the declaration unread, and no consumer may take it as a design.
        val declared = engine().designStaircase(CalculatorEngine.StairType.CANTILEVER,
            4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, DesignCode.ECP, 1400.0,
            StairSupportCondition.CONTINUOUS_OVER_LANDING)
        assertEquals(StairAnalysisStatus.UNSUPPORTED_CASE, declared.analysisStatus)
        assertFalse("a declared condition on a step model is not a design", StairResultGate.isDesignUsable(declared))
    }
    @Test fun acceptanceIsDerivedFromTheChecksAndTheInputsTheCaseNeeds() {
        val straight = design(support = StairSupportCondition.SIMPLY_SUPPORTED)
        assertTrue("a straight single flight passes every check it runs", straight.isSafe)
        assertTrue("so its acceptance is complete", straight.codeAcceptanceComplete)
        val summary = com.civileg.app.ui.compose.components.drawings.stairDrawingSummary(straight)
        assertTrue("and the drawing verdict is a pass, not a standing hedge",
            summary.isSafe && summary.codeAcceptanceComplete)

        // A dog-leg with its support declared is an implemented model on every lane now, and every lane
        // designs the landing on the same terms: the three dimensions supplied and the span direction
        // chosen. The gate used to add "and the code is ECP", so an ACI or SBC dog-leg could never complete
        // however well its landing was designed; it now asks the question the lanes ask.
        //
        // Without the span direction the landing is not designed, on any lane: the span decides its steel
        // and none of the three guesses one. So acceptance stays incomplete, and for that reason.
        val aciDogLegNoDirection = engine().designStaircase(CalculatorEngine.StairType.DOUBLE_FLIGHT,
            4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, DesignCode.ACI, 1400.0,
            StairSupportCondition.SIMPLY_SUPPORTED, 1200.0, 1200.0, 150.0)
        assertEquals("the case model is implemented on this lane",
            StairAnalysisStatus.CASE_MODEL_IMPLEMENTED, aciDogLegNoDirection.analysisStatus)
        assertTrue("no landing steel without a span direction",
            aciDogLegNoDirection.landingRebar.isBlank())
        assertFalse("so its acceptance is not complete",
            aciDogLegNoDirection.codeAcceptanceComplete)

        // With the direction chosen the landing is designed, and acceptance follows the checks on every lane:
        // no lane is asked to clear a bar another lane is not.
        for (code in DesignCode.entries) {
            val dogLeg = engine().designStaircase(CalculatorEngine.StairType.DOUBLE_FLIGHT,
                4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, code, 1400.0,
                StairSupportCondition.SIMPLY_SUPPORTED, 1200.0, 1200.0, 150.0,
                LandingSpanDirection.SHORT_SIDE)
            assertTrue("$code: the lane designed the landing", dogLeg.landingRebar.isNotBlank())
            assertEquals("$code: with the landing designed, acceptance follows the checks",
                dogLeg.isSafe, dogLeg.codeAcceptanceComplete)
        }

        // Bars entered by hand are applied on the ECP lane only. On another lane the calculation is
        // refused, not reported as an incomplete design of bars the user did not enter.
        val manualOnAci = engine().designStaircase(CalculatorEngine.StairType.SINGLE_FLIGHT,
            4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, DesignCode.ACI, 1400.0,
            StairSupportCondition.SIMPLY_SUPPORTED, manualMainDia = 16, manualMainSpacing = 150.0)
        assertTrue("the calculation is refused, not turned into a design", manualOnAci.calculationFailed)
        assertFalse("so nothing is reported safe", manualOnAci.isSafe)
        assertFalse("and no acceptance is claimed", manualOnAci.codeAcceptanceComplete)
        assertTrue("and the reader is told which lane applies them",
            manualOnAci.suggestions.any { it.contains("applied on the ECP lane only") })

        // The same bars on the lane that applies them are used, and the design carries them.
        val manualOnEcp = engine().designStaircase(CalculatorEngine.StairType.SINGLE_FLIGHT,
            4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, DesignCode.ECP, 1400.0,
            StairSupportCondition.SIMPLY_SUPPORTED, manualMainDia = 16, manualMainSpacing = 150.0)
        assertFalse("the ECP lane designs with the entered bars", manualOnEcp.calculationFailed)
    }

    @Test fun absentLandingIsNotInvented() {
        val result = design()
        assertNull(result.landingLengthMm)
        assertNull(result.landingWidthMm)
        assertNull(result.landingThicknessMm)
        assertEquals(StairSupportCondition.UNSPECIFIED, result.supportCondition)
        assertFalse(result.codeAcceptanceComplete)
        assertEquals(1400.0, result.stairWidthMm, 0.0)
    }
    @Test fun declaredGeometryAndSupportStayInSnapshot() {
        val result = design(support = StairSupportCondition.SIMPLY_SUPPORTED, landing = 1600.0)
        assertEquals(StairSupportCondition.SIMPLY_SUPPORTED, result.supportCondition)
        assertEquals(1600.0, result.landingLengthMm!!, 0.0)
        assertEquals(1600.0, result.landingWidthMm!!, 0.0)
        assertEquals(1600.0, result.landingThicknessMm!!, 0.0)
        // A single flight does not use a landing: acceptance follows the checks.
        assertEquals(result.isSafe, result.codeAcceptanceComplete)
    }
    @Test fun widthScalesConcreteWithoutLiveFormAccess() {
        val narrow = design(width = 1000.0)
        val wide = design(width = 2000.0)
        assertTrue(narrow.concreteVolume > 0.0)
        assertEquals(2.0 * narrow.concreteVolume, wide.concreteVolume, 1e-8)
        assertEquals(1000.0, narrow.stairWidthMm, 0.0)
    }
    @Test fun quantitySnapshotDoesNotInventFinalCuttingLengths() {
        val r = design()
        val q = r.quantityReview!!
        assertNull(q.finalSteelKg)
        // The schedule is issued with the sheet's own bar shapes; one final steel figure is still not produced.
        assertTrue(q.fabricationScheduleAvailable)
        // The engine's steel figure is the schedule's total, not the net flight segments: the schedule bills
        // the designed support top steel, so a net figure was short of what the drawing shows.
        assertEquals(BbsGenerator.generateStairBbs("ST1", r, r.stairWidthMm).sumOf { it.totalWeightKg }, r.steelWeight, 1e-8)
        assertTrue(r.steelWeight > q.main.totalNetWeightKg + q.distribution.totalNetWeightKg)
        assertTrue(q.distribution.totalNetWeightKg > 1.0)
        assertEquals(StairFlightGeometry.from(r.span, r.riser, r.tread).let {
            kotlin.math.sqrt(it.runMm * it.runMm + it.riseMm * it.riseMm)
        }, q.main.netFlightLengthMm, 1e-8)
    }
    @Test fun quantityReviewUsesCeilingAndCoverToBarSurface() {
        val q = StairQuantityReviewer.review(1200.0,3900.0,2100.0,25.0,12,125.0,8,250.0)
        assertEquals(11,q.main.count)
        assertEquals(1150.0,q.distribution.netFlightLengthMm,0.0)
        assertTrue((1200.0 - 50.0 - 12.0) / (q.main.count - 1) <= 125.0)
        assertNull(q.finalSteelKg)
    }
    @Test fun cantileverStepSpansTheStairWidthNotTheFlightRun() {
        fun cantilever(width: Double, span: Double) = engine().designStaircase(CalculatorEngine.StairType.CANTILEVER,
            span, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, DesignCode.ECP, width)
        val narrow = cantilever(1000.0, 4.0)
        val wide = cantilever(2000.0, 4.0)
        // Table 4-10 cantilever row, Ln/t <= 10 / (0.40 + fy/700): the waist follows the width.
        assertEquals(StairAnalysisStatus.CASE_MODEL_IMPLEMENTED, wide.analysisStatus)
        assertTrue("the case model is implemented for the cantilever", caseModelRow(wide).isSafe)
        assertTrue(wide.thickness > narrow.thickness)
        // Hand calc: 2000 x (0.40 + 360/700) / 10 = 182.9 mm -> the next 10 mm multiple, 190 mm.
        assertEquals(190.0, wide.thickness, 0.0)
        // 1000 mm needs 91.4 mm from the table, below the lane's practical minimum waist: 120 mm.
        assertEquals(120.0, narrow.thickness, 0.0)
        // The flight run does not drive the design: same width, same waist.
        assertEquals(cantilever(1400.0, 3.0).thickness, cantilever(1400.0, 5.0).thickness, 0.0)
    }

    @Test fun cantileverStepIsScheduledWithTopBarsAcrossTheWidth() {
        val r = engine().designStaircase(CalculatorEngine.StairType.CANTILEVER,
            4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, DesignCode.ECP, 1400.0)
        val rows = BbsGenerator.generateStairBbs("ST1", r, r.stairWidthMm)
        assertEquals(listOf("01", "02"), rows.map { it.barMark })
        // Main bar: the cantilever length (width less cover) plus the 4-2-5-1 development length into the wall.
        assertEquals(1400.0 - 25.0, rows[0].lengthA, 0.0)
        assertTrue(rows[0].lengthB > 0.0)
        assertEquals(rows[0].lengthA + rows[0].lengthB, rows[0].totalLengthPerBar, 0.01)
        // Distribution bars run along the flight, one line per spacing across the width.
        assertTrue(rows[1].totalLengthPerBar > 0.0)
        assertTrue(rows[1].count > 1)
    }

    @Test fun spiralStepCantileversFromTheCentralColumn() {
        fun spiral() = engine().designStaircase(CalculatorEngine.StairType.SPIRAL,
            4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, DesignCode.ECP, 1400.0)
        val r = spiral()
        assertEquals(StairAnalysisStatus.CASE_MODEL_IMPLEMENTED, r.analysisStatus)
        assertTrue("the case model is implemented for the spiral", caseModelRow(r).isSafe)
        // Same statics as a cantilever step of the same width: the design span is the stair width.
        val cant = engine().designStaircase(CalculatorEngine.StairType.CANTILEVER,
            4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, DesignCode.ECP, 1400.0)
        assertEquals(cant.thickness, r.thickness, 0.0)
        assertEquals(cant.reinforcement.barString, r.reinforcement.barString)
        assertEquals(listOf("01", "02"), BbsGenerator.generateStairBbs("ST1", r, r.stairWidthMm).map { it.barMark })
    }

    @Test fun openWellIsDesignedPerFlight() {
        // A three-flight stair is a flight type: its statics is a strip per flight, and whether that
        // flight is simply supported or continuous over its landings is what the declared support says.
        // With nothing declared it is the conservative flight, exactly as a single flight with nothing
        // declared already was - the fixture used to assert an implemented model without a declaration,
        // which was the pre-refactor branch ignoring the support condition altogether.
        val undeclared = engine().designStaircase(CalculatorEngine.StairType.TRIPLE_FLIGHT,
            4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, DesignCode.ECP, 1400.0,
            StairSupportCondition.UNSPECIFIED)
        assertEquals(StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED, undeclared.analysisStatus)
        assertFalse("an undeclared flight does not claim an implemented model", caseModelRow(undeclared).isSafe)

        val openWell = engine().designStaircase(CalculatorEngine.StairType.TRIPLE_FLIGHT,
            4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, DesignCode.ECP, 1400.0,
            StairSupportCondition.SIMPLY_SUPPORTED)
        assertEquals(StairAnalysisStatus.CASE_MODEL_IMPLEMENTED, openWell.analysisStatus)
        assertTrue("the case model is implemented for the open well", caseModelRow(openWell).isSafe)
        // One flight of the open well is the same strip as a single flight of the same geometry:
        // the flight count changes how many strips are built, not the per-flight design.
        val oneFlight = engine().designStaircase(CalculatorEngine.StairType.SINGLE_FLIGHT,
            4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, DesignCode.ECP, 1400.0,
            StairSupportCondition.SIMPLY_SUPPORTED)
        assertEquals(oneFlight.reinforcement.barString, openWell.reinforcement.barString)
        assertEquals(oneFlight.distributionReinforcement.barString, openWell.distributionReinforcement.barString)
        assertEquals(oneFlight.wu, openWell.wu, 1e-8)
    }

    @Test fun scheduleRowsAreTheBarShapesTheSheetDraws() {
        val r = design()
        val rows = BbsGenerator.generateStairBbs("ST1", r, r.stairWidthMm)
        assertTrue(rows.map { it.barMark }.containsAll(listOf("01", "03")))
        val g = StairFlightGeometry.from(r.span, r.riser, r.tread)
        val incline = kotlin.math.hypot(g.runMm, g.riseMm)
        // Shape 1 is the inclined bar with a 100 mm hook at each end (waist 150 less cover 25 top and bottom),
        // less one 90 degree bend per hook at inside bend dia 6 db: 2 x (3 db + db) - pi/2 x 3.5 db = 2.502 db.
        // No 9 db hook allowance is added on top: that would put the row 2 x 9 db above the drawn shape.
        val row1 = rows.first { it.barMark == "01" }
        val db = row1.diameter.toDouble()
        val bend = 2.0 * (3.0 * db + db) - Math.PI / 2.0 * 3.5 * db
        assertEquals(incline + 2 * 100.0 - 2 * bend, row1.totalLengthPerBar, 0.05)
        // Shape 3 is straight across the width, no hooks.
        val row3 = rows.first { it.barMark == "03" }
        assertEquals(r.stairWidthMm - 2 * 25.0, row3.totalLengthPerBar, 0.05)
        // The quantity is the schedule's total, not the net flight segments: the same rows the report prints.
        // Pinned to those rows and to the marks they carry, so a change that moves the quantity and the rows
        // together still fails here, and pinned above the net figure the row used to bill.
        val steel = BoqEstimator.stairRows(r, r.stairWidthMm / 1000.0, "ST1")[1]
        val scheduledKg = rows.sumOf { it.totalWeightKg }
        // Three claims, not one: what the quantity is, what it leaves out, and how it relates to the schedule
        // in the same report. The third is the one that flipped - a schedule is now issued, it counts cut
        // lengths, and it is larger for that reason - so pinning only the first sentence would leave the
        // reversal unguarded and the denial could come back with no test to notice.
        assertEquals(scheduledKg, steel.quantity, 1e-8)
        assertTrue("the quantity bills more than the net flight segments",
            steel.quantity > r.quantityReview!!.netFlightSteelKg)
        // The marks the total carries, by number: the flight's own rows and the designed support top steel.
        assertEquals(listOf("01", "02", "03"), rows.map { it.barMark })
        // The description names what is outside the number and stops there: it does not explain the size of a gap.
        assertTrue(steel.description.contains("the bar schedule's total for this stair"))
        assertTrue(steel.description.contains("Excluded: lap splices, stock-length splices"))
        assertTrue(steel.description.contains("anchorage beyond the lengths those shapes carry"))
        assertFalse(steel.description.contains("the difference of"))
    }

    /**
     * The steel note is printed from [StairSteelBasis.NOTE] in the PDF and from `R.string.stair_steel_basis` on
     * the screen, so the same three claims have to hold in both resource files. The English file carries the
     * same sentence as the constant; the Arabic twin is a translation of it, and nothing else pins it.
     */
    @Test fun theSteelNoteCarriesTheSameThreeClaimsInBothLanguages() {
        val enNote = Regex("name=\"stair_steel_basis\"[^>]*>([^<]*)<")
            .find(res("main/res/values/strings.xml").readText())!!.groupValues[1]
        val arNote = Regex("name=\"stair_steel_basis\"[^>]*>([^<]*)<")
            .find(res("main/res/values-ar/strings.xml").readText())!!.groupValues[1]
        for (phrase in listOf(
            "total for this stair",
            "Excluded: lap splices, stock-length splices",
            "anchorage beyond the lengths those shapes carry"
        )) assertTrue("values/strings.xml stair_steel_basis lost: $phrase", enNote.contains(phrase))
        // The apostrophe in "schedule's" is escaped for AAPT. A bare one fails the resource compile, which
        // costs a CI slot to discover; this pins the escape so it cannot come back unescaped.
        assertTrue("values/strings.xml stair_steel_basis lost its escaped apostrophe",
            enNote.contains("schedule\\'s total for this stair"))
        for (phrase in listOf(
            "إجمالي جدول تسليح هذه الدرجة",
            "غير مشمول: أوصال التراكب، وأوصال أطوال التوريد",
            "التماسك الزائد عن الأطوال التي تحملها هذه الأشكال"
        )) assertTrue("values-ar/strings.xml stair_steel_basis lost: $phrase", arNote.contains(phrase))
    }

    /** [rel] is relative to the src folder, e.g. "main/res/values/x.xml". The failure names every path tried. */
    private fun res(rel: String): java.io.File {
        val tried = listOf(java.io.File("src/$rel"), java.io.File("app/src/$rel"))
        return tried.firstOrNull { it.exists() }
            ?: error("resource $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    @Test fun persistedResultRetainsGeometryAndPartialQuantityScope() {
        val original = design(support = StairSupportCondition.SIMPLY_SUPPORTED, landing = 1600.0)
        val gson = com.google.gson.Gson()
        val saved = gson.toJson(original)
        val restored = gson.fromJson(saved, CalculatorEngine.StairResult::class.java)
        assertEquals(original.stairWidthMm, restored.stairWidthMm, 0.0)
        assertEquals(original.supportCondition, restored.supportCondition)
        assertEquals(original.landingLengthMm, restored.landingLengthMm)
        assertEquals(original.quantityReview, restored.quantityReview)
        assertNull(restored.quantityReview!!.finalSteelKg)
        assertEquals(original.codeAcceptanceComplete, restored.codeAcceptanceComplete)
        assertTrue(restored.quantityReview!!.fabricationScheduleAvailable)
    }

    @Test fun `a calculation that throws is marked failed and refused by every consumer`() {
        // A 20 mm landing leaves no effective depth, so the landing design throws inside the engine.
        val failed = engine().designStaircase(CalculatorEngine.StairType.DOUBLE_FLIGHT,
            4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, DesignCode.ECP, 1400.0,
            StairSupportCondition.SIMPLY_SUPPORTED, 1200.0, 1200.0, 20.0,
            LandingSpanDirection.SHORT_SIDE)
        assertTrue("the catch-all must mark the result failed", failed.calculationFailed)
        assertEquals(0.0, failed.concreteVolume, 0.0)
        assertEquals(0.0, failed.steelWeight, 0.0)
        assertTrue(failed.suggestions.any { it.contains("Calculation failed") })
        assertFalse(com.civileg.app.utils.StairResultGate.isDesignUsable(failed))
        // The marker alone refuses it, even if the status ever came back usable.
        assertFalse(com.civileg.app.utils.StairResultGate.isDesignUsable(
            failed.copy(analysisStatus = StairAnalysisStatus.CASE_MODEL_IMPLEMENTED)))
    }

    @Test fun `a designed result is not marked failed`() {
        val ok = design()
        assertFalse(ok.calculationFailed)
        assertTrue(com.civileg.app.utils.StairResultGate.isDesignUsable(ok))
    }
}
