package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ConcreteMemberDesignResult
import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.calculations.column.ColumnStatus
import com.civileg.app.domain.calculations.column.ColumnVerdictText
import com.civileg.app.domain.entities.ConcurrentEndForces
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.MemberEndForces
import com.civileg.app.domain.entities.MemberForceEnvelope
import com.civileg.app.domain.entities.SlendernessCheck
import com.civileg.app.domain.entities.SlendernessClass
import com.civileg.app.domain.entities.SupportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * The frames page designed every concrete member as a beam, so a 300 x 300 column under N = 1200 kN and M = 10 kN.m came out
 * as 3T12 (339 mm2, a beam rho_min on b*d) with a green card, while the same section's axial capacity by Eq 4-12-a is 1037 kN
 * and the column minimum is 0.8% Ag = 720 mm2. These tests pin the column route that replaced it.
 */
class FrameColumnDesignTest {

    // A portal frame, because the ECP end-stiffness ratio of Eq 6-35 needs a beam at the column ends: a lone column has no
    // alpha and is refused rather than guessed. Columns 1-3 and 2-4 (300 x 300), beam 3-4 (250 x 500).
    private fun nodes() = listOf(
        FrameNode(1, 0.0, 0.0, SupportType.Fixed),
        FrameNode(2, 6.0, 0.0, SupportType.Fixed),
        FrameNode(3, 0.0, 3.0, SupportType.Free),
        FrameNode(4, 6.0, 3.0, SupportType.Free)
    )

    private fun portalMembers() = listOf(
        FrameMember(1, 1, 3, FrameMaterialType.Concrete, FrameMemberType.Column, ConcreteSectionProps(300.0, 300.0, 30.0, 420.0, 50.0), name = "C1"),
        FrameMember(2, 2, 4, FrameMaterialType.Concrete, FrameMemberType.Column, ConcreteSectionProps(300.0, 300.0, 30.0, 420.0, 50.0), name = "C2"),
        FrameMember(3, 3, 4, FrameMaterialType.Concrete, FrameMemberType.Beam, ConcreteSectionProps(250.0, 500.0, 30.0, 420.0, 50.0), name = "B1")
    )

    private fun columnMember(
        section: ConcreteSectionProps? = ConcreteSectionProps(300.0, 300.0, 30.0, 420.0, 50.0),
        // The out-of-plane effective length is a declared input. Most tests here are about the in-plane axis, so they
        // declare one; the tests that are about the second direction declare their own or leave it blank on purpose.
        outOfPlaneHeMm: Double? = 2700.0
    ) =
        FrameMember(
            id = 1,
            nodeI = 1,
            nodeJ = 3,
            materialType = FrameMaterialType.Concrete,
            memberType = FrameMemberType.Column,
            concreteSection = section,
            name = "C1",
            outOfPlaneHeMm = outOfPlaneHeMm
        )

    private fun pair(combo: String, m: Double, compression: Double, v: Double = 20.0, atJ: Boolean = true) =
        ConcurrentEndForces(combo, atJ, m, -compression, v)

    /** One concurrent (M, N, V) pair per combination per end, the shape FrameAnalysisEngine.endSetsFromDiagram fills. */
    private fun envelope(vararg pairs: ConcurrentEndForces) = MemberForceEnvelope(
        memberId = 1,
        maxMoment = pairs.maxOf { it.momentKnM },
        minMoment = pairs.minOf { it.momentKnM },
        maxShear = pairs.maxOf { it.shearKn },
        minShear = pairs.minOf { it.shearKn },
        maxAxial = pairs.maxOf { it.axialKn },
        minAxial = pairs.minOf { it.axialKn },
        governingCombination = pairs.first().combinationName,
        endForceSets = pairs.toList()
    )

    private fun slenderness(
        klass: SlendernessClass,
        lambda: Double = 12.0,
        he: Double = 3000.0
    ) = SlendernessCheck(
        memberId = 1, assessed = true, bracing = ColumnBracing.Braced,
        hoMm = 3000.0, alphaI = 2.0, alphaJ = 2.0,
        heFormulaAMm = he, heFormulaBMm = he, heMm = he,
        tMm = 300.0, lambda = lambda, shortLimit = 15.0, maxLimit = 30.0,
        slendernessClass = klass
    )

    /** Designs the whole portal and returns member 1's result; the column envelope is the one under test. */
    private fun designAll(
        member: FrameMember,
        env: MemberForceEnvelope?,
        bracing: ColumnBracing = ColumnBracing.Braced,
        // The minor axis is a second input. Tests about the in-plane axis declare it braced so they keep pinning the
        // in-plane behaviour; the out-of-plane verdicts have their own tests below.
        bracingMinor: ColumnBracing = ColumnBracing.Braced
    ): ConcreteMemberDesignResult {
        val members = if (member.id == 1) portalMembers().map { if (it.id == 1) member else it } else listOf(member)
        val zero = MemberForceEnvelope(
            memberId = 0, maxMoment = 1.0, minMoment = 0.0, maxShear = 1.0, minShear = 0.0,
            maxAxial = 0.0, minAxial = 0.0, governingCombination = "1.4DL + 1.6LL",
            endForceSets = listOf(ConcurrentEndForces("1.4DL + 1.6LL", true, 1.0, -10.0, 1.0))
        )
        val envelopes = members.map { m ->
            when (m.id) {
                1 -> env
                else -> zero.copy(memberId = m.id)
            }
        }.filterNotNull()
        return ConcreteFrameDesign.designAllConcreteMembers(
            members = members,
            memberForces = members.map { MemberEndForces(memberId = it.id, mi_z = 1.0) },
            memberDiagrams = emptyList(),
            code = DesignCode.ECP,
            envelopes = envelopes,
            nodes = nodes(),
            bracingMinor = bracingMinor,
            bracing = bracing
        ).first { it.memberId == member.id }
    }

    // ── 1. The defect: a column is not a beam standing up ─────────────────────────────────────────────────────

    @Test
    fun `column with heavy axial load is not designed by beam flexure`() {
        val member = columnMember()
        val env = envelope(pair("1.4DL + 1.6LL", m = 10.0, compression = 1200.0))

        // The beam route, for the record: 339 mm2 of rho_min steel is what the page used to print as SAFE.
        val asBeam = ConcreteFrameDesign.designSingleMember(
            member = member,
            forces = MemberEndForces(memberId = 1, mi_z = 10.0),
            diagram = null,
            code = DesignCode.ECP,
            envelope = env
        )
        assertTrue("the beam route still gives a rho_min area", asBeam.asProvided > 0.0)
        assertTrue("the beam route stays well under the column minimum", asBeam.asProvided < 720.0)

        val cr = designAll(member, env)
        val col = cr.column
        assertNotNull("a column member must carry the column design", col)
        assertEquals(true, col!!.assessed)
        assertTrue(
            "column steel ${col.asProvidedMm2} mm2 must reach the 0.8% Ag minimum of 720 mm2",
            col.asProvidedMm2 >= 0.008 * 300.0 * 300.0 - 1.0
        )
        assertTrue(
            "the column route (${col.asProvidedMm2}) must exceed the beam route (${asBeam.asProvided})",
            col.asProvidedMm2 > asBeam.asProvided * 1.5
        )
        if (col.axialAssessed) {
            assertTrue("axial capacity ${col.axialCapacityKn} kN must cover 1200 kN", col.axialCapacityKn >= 1200.0)
            assertTrue(col.axialUtilization <= 1.0 + 1e-9)
        }
        assertTrue("P-M utilization ${col.pmUtilization} must be within 1.0", col.pmUtilization <= 1.0 + 1e-9)
        assertTrue(col.isSafe)
        assertEquals("1.4DL + 1.6LL", col.governingCombination)
        assertEquals("J", col.governingEnd)
        assertTrue("ties must be detailed", col.tiesDia > 0.0 && col.tiesSpacingMm > 0.0)
    }

    // ── 2. The P-M check uses a concurrent pair, never max M beside max N ─────────────────────────────────────

    @Test
    fun `governing pair is a concurrent pair from one combination`() {
        val member = columnMember()
        val env = envelope(
            pair("A", m = 20.0, compression = 1000.0, atJ = false),
            pair("B", m = 90.0, compression = 900.0, atJ = true)
        )
        val col = designAll(member, env).column!!
        assertTrue(
            "governing combination was ${col.governingCombination}",
            col.governingCombination == "A" || col.governingCombination == "B"
        )
        if (col.governingCombination == "A") {
            assertEquals(20.0, col.momentKnM, 1e-6)
            assertEquals(1000.0, col.axialKn, 1e-6)
            assertEquals("I", col.governingEnd)
        } else {
            assertEquals(90.0, col.momentKnM, 1e-6)
            assertEquals(900.0, col.axialKn, 1e-6)
            assertEquals("J", col.governingEnd)
        }
        assertTrue(col.asProvidedMm2 >= col.asRequiredMm2 - 1e-6)
    }

    // ── 3. Slenderness: the added moment enters the design moment ──────────────────────────────────────────────

    @Test
    fun `slender column carries the added moment of Eq 6-36`() {
        val member = columnMember()
        val env = envelope(pair("1.4DL + 1.6LL", m = 40.0, compression = 800.0))

        val short = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.Short), DesignCode.ECP, ColumnBracing.Braced
        )!!
        val slender = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.Slender, lambda = 20.0), DesignCode.ECP, ColumnBracing.Braced
        )!!

        assertEquals(0.0, short.maddKnM, 1e-9)
        // Madd = Pu lambda^2 t / 2000 (Eq 6-36 with Eq 6-37): 800 x 20^2 x 300 / 2000 = 48.0 kN.m
        assertEquals(48.0, slender.maddKnM, 0.5)
        assertEquals(40.0 + slender.maddKnM, slender.designMomentKnM, 1e-6)
        assertTrue(slender.asProvidedMm2 >= short.asProvidedMm2)
        assertTrue("the basis must name the effective-length clause", slender.slendernessBasis.contains("6-33"))
        assertTrue(slender.codeNotes.any { it.contains("6-36") })
    }

    @Test
    fun `a column above the Table 6-8 limit is told the 6-4-5-ب relaxation exists and was not taken`() {
        val member = columnMember()
        val env = envelope(pair("1.4DL + 1.6LL", m = 40.0, compression = 800.0))
        val r = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.NotPermitted, lambda = 34.0), DesignCode.ECP, ColumnBracing.Braced
        )!!
        // The limit itself is still the reason the member has no pass.
        assertTrue(r.warnings.any { it.contains("Table 6-8") })
        // The route the code offers past the limit is named, with what it requires, and no number is offered for it:
        // this page computes no relief, so a number here would be a relief presented as taken.
        val relaxation = r.warnings.single { it.contains("6-4-5-ب") }
        assertTrue(relaxation.contains("Table 6-9-أ"))
        assertTrue(relaxation.contains("primary moments from external loads"))
        assertTrue(relaxation.contains("e/t not above 0.05"))
        assertTrue(relaxation.contains("Pu,applied/Pu"))
        assertTrue("the sentence says the relief was not applied", relaxation.contains("Not applied here"))
        assertFalse(
            "no computed relief is printed for a relief not taken: $relaxation",
            relaxation.contains("=") || relaxation.contains("kN")
        )
        assertFalse(r.isSafe)
    }

    @Test
    fun `the ECP relaxation is not offered on a code that has no such clause`() {
        val member = columnMember()
        val env = envelope(pair("1.4DL + 1.6LL", m = 40.0, compression = 800.0))
        val r = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.NotPermitted, lambda = 34.0), DesignCode.ACI, ColumnBracing.Braced
        )!!
        assertTrue(r.warnings.none { it.contains("6-4-5-ب") })
    }

    @Test
    fun `slenderness above the Table 6-8 limit fails the member`() {
        val member = columnMember()
        val env = envelope(pair("1.4DL + 1.6LL", m = 40.0, compression = 800.0))
        val r = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.NotPermitted, lambda = 34.0), DesignCode.ECP, ColumnBracing.Braced
        )!!
        assertEquals(true, r.assessed)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("Table 6-8") })
        assertEquals(0.0, r.pmUtilization, 1e-9)
        assertEquals(0.0, r.asProvidedMm2, 1e-9)
    }

    // ── 4. A check that cannot run names its missing input and shows no result ────────────────────────────────

    @Test
    fun `no concurrent pairs means no design and the input is named`() {
        val col = designAll(columnMember(), env = null).column
        assertNotNull(col)
        assertFalse(col!!.assessed)
        assertTrue("reason was '${col.reason}'", col.reason.contains("load combination"))
        assertEquals(0.0, col.pmUtilization, 1e-9)
        assertFalse(col.isSafe)
    }

    @Test
    fun `a concrete member with no section is refused rather than defaulted`() {
        val col = designAll(columnMember(section = null), envelope(pair("1.4DL + 1.6LL", 10.0, 1200.0))).column
        assertNotNull(col)
        assertFalse(col!!.assessed)
        assertTrue(col.reason.contains("section"))
    }

    @Test
    fun `a net tension pair is not passed as a compression design`() {
        val member = columnMember()
        val env = envelope(ConcurrentEndForces("1.2DL + 1.0WL", true, 30.0, +150.0, 25.0))
        val col = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.Short), DesignCode.ECP, ColumnBracing.Braced
        )
        assertNotNull(col)
        assertFalse(col!!.isSafe)
        assertTrue(col.warnings.any { it.contains("tension") })
        assertEquals("1.2DL + 1.0WL", col.governingCombination)
    }


    // ── A tension pair beside a compression pair ────────────────────────────────────────────────────────────────
    //
    // The gap the two tests above leave: there the tension pair carries the largest shear, so the shear path forces the
    // verdict down. Here the compression pair carries the largest shear and the tension pair carries a smaller one, so
    // nothing in the verdict knows the tension combination exists. A leeward column under 1.2DL + 1.0WL beside
    // 1.4DL + 1.6LL is exactly this shape.

    private fun compressionOnly() = envelope(pair("1.4DL + 1.6LL", m = 10.0, compression = 300.0, v = 20.0))

    private fun mixedEnvelope() = envelope(
        pair("1.4DL + 1.6LL", m = 10.0, compression = 300.0, v = 20.0),
        ConcurrentEndForces("1.2DL + 1.0WL", true, 30.0, +150.0, 12.0)
    )

    private fun design(env: MemberForceEnvelope) = FrameColumnDesigner.design(
        columnMember(), nodes(), env, slenderness(SlendernessClass.Short), DesignCode.ECP, ColumnBracing.Braced
    )

    @Test
    fun `a compression pair alone is accepted`() {
        val col = design(compressionOnly())
        assertNotNull(col)
        assertTrue("a member with no tension combination must still pass", col!!.isSafe)
    }

    @Test
    fun `a tension pair beside a compression pair is not accepted`() {
        val col = design(mixedEnvelope())
        assertNotNull(col)
        assertFalse("a member in net tension under one combination cannot come back accepted", col!!.isSafe)
        assertTrue(
            "the tension combination must be named",
            col.warnings.any { it.contains("1.2DL + 1.0WL") && it.contains("net tension") }
        )
        // Not a computed tension failure: the member was designed on its compression pairs, and the tension is named as a
        // check this page does not do.
        assertTrue(
            "the verdict must read as an incomplete assessment, not a tension failure",
            col.warnings.any { it.contains("tension check this page does not do") }
        )
    }

    // ── The verdict in words: a skipped check is not a failure ──────────────────────────────────────────────────
    //
    // isSafe is one boolean, so the card and the sheet had only SAFE and UNSAFE to print and a member whose tension
    // combination was never checked came out UNSAFE. The status carries the third case; these tests pin the mapping and
    // the containment rule (a computed failure outranks a skipped check).

    @Test
    fun `a compression-only design is safe, not merely not-unsafe`() {
        val col = design(compressionOnly())
        assertNotNull(col)
        assertEquals(ColumnStatus.SAFE, col!!.status)
        assertEquals("SAFE", ColumnVerdictText.label(col.status))
    }

    @Test
    fun `a mixed envelope with no computed failure reads as incomplete, not as a failure`() {
        val col = design(mixedEnvelope())
        assertNotNull(col)
        assertEquals(
            "a skipped check with nothing failed is an incomplete assessment",
            ColumnStatus.PRELIMINARY, col!!.status
        )
        assertEquals("PRELIMINARY - UNVERIFIED", ColumnVerdictText.label(col.status))
    }

    @Test
    fun `a mixed envelope with a computed failure stays a failure and still discloses the skipped tension`() {
        // 5000 kN on a 300 x 300 / fcu 30 section is far past the axial capacity, so the P-M check fails on its own
        // numbers; the tension combination is a separate, skipped check and must not be swallowed by that failure.
        val env = envelope(
            pair("1.4DL + 1.6LL", m = 200.0, compression = 5000.0, v = 20.0),
            ConcurrentEndForces("1.2DL + 1.0WL", true, 30.0, +150.0, 12.0)
        )
        val col = design(env)
        assertNotNull(col)
        assertFalse("a computed failure must not be softened by the skipped check", col!!.isSafe)
        assertEquals("a computed failure outranks a skipped check", ColumnStatus.FAIL, col.status)
        assertEquals("UNSAFE", ColumnVerdictText.label(col.status))
        assertTrue(
            "the skipped tension combination must still be disclosed beside the failure",
            col.warnings.any { it.contains("1.2DL + 1.0WL") && it.contains("net tension") }
        )
    }

    @Test
    fun `a result saved before the status existed is not printed as a pass`() {
        assertEquals("PRELIMINARY - NOT RECORDED", ColumnVerdictText.label(null))
        assertEquals("SAFE", ColumnVerdictText.label(ColumnStatus.SAFE))
        assertEquals("UNSAFE", ColumnVerdictText.label(ColumnStatus.FAIL))
    }

    @Test
    fun `an unevaluated out-of-plane direction reads as incomplete, not as a failure`() {
        // He_b is blank on this member, so the minor axis never ran. The in-plane design is still issued, and nothing
        // that ran failed: the verdict is an unfinished assessment, not a computed failure.
        val col = FrameColumnDesigner.design(
            columnMember(outOfPlaneHeMm = null), nodes(), compressionOnly(),
            slenderness(SlendernessClass.Short), DesignCode.ECP, ColumnBracing.Braced
        )
        assertNotNull(col)
        assertTrue("the in-plane design is still issued", col!!.assessed)
        assertFalse("a check that never ran is not a pass", col.isSafe)
        assertEquals(ColumnStatus.PRELIMINARY, col.status)
        assertEquals("PRELIMINARY - UNVERIFIED", ColumnVerdictText.label(col.status))
    }

    @Test
    fun `a computed out-of-plane failure stays a failure`() {
        // lambda_b = He_b / b = 20000 / 300 is far above the Table 6-8 limit, so the section is not permitted on that
        // axis. That is a check that ran and failed, and it must not be softened into an incomplete assessment.
        val col = FrameColumnDesigner.design(
            columnMember(outOfPlaneHeMm = 20000.0), nodes(), compressionOnly(),
            slenderness(SlendernessClass.Short), DesignCode.ECP, ColumnBracing.Braced
        )
        assertNotNull(col)
        assertEquals(ColumnStatus.FAIL, col!!.status)
        assertEquals("UNSAFE", ColumnVerdictText.label(col.status))
    }

    @Test
    fun `the compression design is unchanged by the tension pair`() {
        val control = design(compressionOnly())!!
        val mixed = design(mixedEnvelope())!!
        assertEquals(control.governingCombination, mixed.governingCombination)
        assertEquals(control.numBars, mixed.numBars)
        assertEquals(control.barDia, mixed.barDia, 1e-9)
        assertEquals(control.asProvidedMm2, mixed.asProvidedMm2, 1e-9)
        assertEquals(control.pmUtilization, mixed.pmUtilization, 1e-9)
        assertEquals(control.designMomentKnM, mixed.designMomentKnM, 1e-9)
    }

    @Test
    fun `a column whose largest shear sits on a tension pair has no pass`() {
        val member = columnMember()
        // The compression pair is designed and passes on P-M; the tension pair carries the largest shear, and Eq 4-32 (the
        // tension shear factor) is not implemented, so that shear is never assessed. A green verdict would state a shear
        // check the page did not do, which is the same defect as a column designed as a beam.
        val env = envelope(
            pair("1.4DL + 1.6LL", m = 10.0, compression = 300.0, v = 12.0),
            ConcurrentEndForces("1.2DL + 1.0WL", true, 30.0, +150.0, 60.0)
        )
        val col = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.Short), DesignCode.ECP, ColumnBracing.Braced
        )
        assertNotNull(col)
        assertTrue(
            "the largest shear is on a tension pair and was never assessed, so the column cannot pass",
            !col!!.isSafe
        )
        assertTrue(col.warnings.any { it.contains("shear is not assessed") })
    }

    // ── 4b. An inclined column runs the same method and keeps the envelope's shear ────────────────────────────

    @Test
    fun `inclined column is designed by the vertical-column method and keeps the envelope shear`() {
        // Column from (0,0) to (1,3): 3.162 m along its axis, leaning 18.4 degrees in the frame plane.
        val inclinedNodes = listOf(
            FrameNode(1, 0.0, 0.0, SupportType.Fixed),
            FrameNode(2, 1.0, 3.0, SupportType.Free)
        )
        val member = FrameMember(
            id = 1, nodeI = 1, nodeJ = 2,
            materialType = FrameMaterialType.Concrete,
            memberType = FrameMemberType.Column,
            concreteSection = ConcreteSectionProps(300.0, 300.0, 30.0, 420.0, 50.0),
            name = "C1"
        )
        val env = envelope(pair("1.4DL + 1.6LL", m = 20.0, compression = 800.0, v = 25.0))
        // Ho is the axis length, t the section side in the plane of the lean: the same method a vertical column gets.
        val check = SlendernessCheck(
            memberId = 1, assessed = true, bracing = ColumnBracing.Braced,
            hoMm = 3162.3, alphaI = 1.0, alphaJ = 2.0, heFormulaAMm = 3162.3, heFormulaBMm = 3162.3,
            heMm = 3162.3, tMm = 300.0, lambda = 10.5, shortLimit = 15.0, maxLimit = 30.0,
            slendernessClass = SlendernessClass.Short
        )
        val col = FrameColumnDesigner.design(member, inclinedNodes, env, check, DesignCode.ECP, ColumnBracing.Braced)
        assertNotNull("an inclined column must be designed, not skipped", col)
        assertTrue(col!!.assessed)
        assertTrue("steel must be designed", col.asProvidedMm2 > 0.0)
        // The shear is the envelope's own shear for the member, not a horizontal member's shear.
        assertEquals(25.0, col.shearKn, 1e-6)
        assertTrue("the basis must say the member is inclined", col.slendernessBasis.contains("inclined"))
        assertEquals(3162.3, col.heMm, 1e-6)
    }

    // ── 4c. The standalone entry point classifies with the same limits as the frame path ──────────────────────

    @Test
    fun `standalone slenderness uses the frame limits and class boundaries`() {
        // lambda = He/t. Braced: short to 15, slender to 30, above that not permitted.
        val short = SlendernessClassifier.classifyStandalone(hoMm = 3000.0, heMm = 3000.0, tMm = 300.0, braced = true)
        assertEquals(10.0, short.lambda, 1e-9)
        assertEquals(SlendernessClass.Short, short.slendernessClass)
        assertEquals(15.0, short.shortLimit, 1e-9)
        assertEquals(30.0, short.maxLimit, 1e-9)

        val slender = SlendernessClassifier.classifyStandalone(hoMm = 3000.0, heMm = 4800.0, tMm = 300.0, braced = true)
        assertEquals(SlendernessClass.Slender, slender.slendernessClass)

        val notPermitted = SlendernessClassifier.classifyStandalone(hoMm = 3000.0, heMm = 9300.0, tMm = 300.0, braced = true)
        assertEquals(SlendernessClass.NotPermitted, notPermitted.slendernessClass)

        // Unbraced: 10 and 23.
        val unbraced = SlendernessClassifier.classifyStandalone(hoMm = 3000.0, heMm = 3300.0, tMm = 300.0, braced = false)
        assertEquals(10.0, unbraced.shortLimit, 1e-9)
        assertEquals(23.0, unbraced.maxLimit, 1e-9)
        assertEquals(SlendernessClass.Slender, unbraced.slendernessClass)
        val unbracedOver = SlendernessClassifier.classifyStandalone(hoMm = 3000.0, heMm = 7200.0, tMm = 300.0, braced = false)
        assertEquals(SlendernessClass.NotPermitted, unbracedOver.slendernessClass)

        // The basis the page prints comes from the check, not from the page.
        assertEquals(4800.0, slender.heMm, 1e-9)
        assertEquals(3000.0, slender.hoMm, 1e-9)
        assertEquals(300.0, slender.tMm, 1e-9)
    }

    @Test
    fun `standalone slenderness with no side or no length does not classify`() {
        val r = SlendernessClassifier.classifyStandalone(hoMm = 3000.0, heMm = 3000.0, tMm = 0.0, braced = true)
        assertFalse(r.assessed)
        assertEquals(0.0, r.lambda, 1e-9)
    }

    // ── 4d. An inclined column is classified by the same rule, with Ho along its axis ─────────────────────────

    @Test
    fun `inclined column is classified with Ho along its axis, not refused`() {
        val n = listOf(
            FrameNode(1, 0.0, 0.0, SupportType.Fixed),
            FrameNode(2, 6.0, 0.0, SupportType.Fixed),
            FrameNode(3, 1.0, 3.0, SupportType.Free),
            FrameNode(4, 6.0, 3.0, SupportType.Free)
        )
        val members = listOf(
            FrameMember(1, 1, 3, FrameMaterialType.Concrete, FrameMemberType.Column, ConcreteSectionProps(300.0, 300.0, 30.0, 420.0, 50.0), name = "C1"),
            FrameMember(2, 2, 4, FrameMaterialType.Concrete, FrameMemberType.Column, ConcreteSectionProps(300.0, 300.0, 30.0, 420.0, 50.0), name = "C2"),
            FrameMember(3, 3, 4, FrameMaterialType.Concrete, FrameMemberType.Beam, ConcreteSectionProps(250.0, 500.0, 30.0, 420.0, 50.0), name = "B1")
        )
        val zero = MemberForceEnvelope(
            memberId = 0, maxMoment = 1.0, minMoment = 0.0, maxShear = 1.0, minShear = 0.0,
            maxAxial = 0.0, minAxial = 0.0, governingCombination = "1.4DL + 1.6LL",
            endForceSets = listOf(ConcurrentEndForces("1.4DL + 1.6LL", true, 1.0, -10.0, 1.0))
        )
        val envelopes = members.map { zero.copy(memberId = it.id) }
        val checks = SlendernessClassifier.classifyAll(n, members, envelopes, ColumnBracing.Braced, DesignCode.ECP)
        val c1 = checks.first { it.memberId == 1 }
        assertTrue("an inclined column must be classified, not refused: ${c1.reason}", c1.assessed)
        // Ho is the CLEAR length along the axis (6-4-5-1), not the node-to-node distance. Axis length of (0,0)-(1,3) is
        // sqrt(1 + 9) = 3162.3 mm; the node sits on the beam 3-4 centreline, so half its 500 mm depth is deducted measured
        // perpendicular to the beam and projected along the axis: 250 / cos(theta) = 250 / 0.94868 = 263.5 mm.
        assertEquals(3162.3 - 250.0 / (3.0 / 3.16227766), c1.hoMm, 0.2)
        assertEquals(2898.8, c1.hoMm, 0.2)
        assertEquals(300.0, c1.tMm, 1e-9)
        // lambda = He / t with He = K Ho, and the limits are the shared ones.
        assertEquals(c1.heMm / 300.0, c1.lambda, 1e-9)
        assertEquals(15.0, c1.shortLimit, 1e-9)
        assertEquals(30.0, c1.maxLimit, 1e-9)
        assertNotNull(c1.slendernessClass)
        // The vertical column in the same frame is unchanged by the inclined one.
        // The vertical column beside it: 3000 node to node, less half the same 500 mm beam at its top node = 2750 mm.
        val c2 = checks.first { it.memberId == 2 }
        assertTrue(c2.assessed)
        assertEquals(2750.0, c2.hoMm, 0.2)
    }

    // ── 5. The beam route is untouched for a beam member ──────────────────────────────────────────────────────

    @Test
    fun `beam member keeps the beam design and carries no column result`() {
        val beam = FrameMember(
            id = 2, nodeI = 1, nodeJ = 2,
            materialType = FrameMaterialType.Concrete,
            memberType = FrameMemberType.Beam,
            concreteSection = ConcreteSectionProps(250.0, 500.0, 30.0, 420.0, 50.0)
        )
        val env = MemberForceEnvelope(
            memberId = 2, maxMoment = 100.0, minMoment = 0.0, maxShear = 60.0, minShear = 0.0,
            maxAxial = 0.0, minAxial = 0.0, governingCombination = "1.4DL + 1.6LL",
            endForceSets = listOf(ConcurrentEndForces("1.4DL + 1.6LL", true, 100.0, 0.0, 60.0))
        )
        val cr = ConcreteFrameDesign.designAllConcreteMembers(
            members = listOf(beam),
            memberForces = listOf(MemberEndForces(memberId = 2, mi_z = 100.0, fi_y = 60.0)),
            memberDiagrams = emptyList(),
            code = DesignCode.ECP,
            envelopes = listOf(env),
            nodes = nodes(),
            bracing = ColumnBracing.Braced
        ).single()
        assertNull(cr.column)
        assertTrue(cr.numBarsTop > 0)
    }

    // ── 6. Each code reaches its own column engine ────────────────────────────────────────────────────────────

    // ── 4e. ECP shear follows 4-2-2-1 through EcpColumnShear ───────────────────────────────────────────────────────

    @Test
    fun `ECP shear uses the cracked concrete term and the axial factor of the shear pair`() {
        // The frames page's old shear object pinned delta_c at its 1.5 ceiling and used the uncracked q_cu = 0.16:
        // on this column that reported Vc = 240.4 kN where the clause gives 150.2 kN.
        val member = columnMember(ConcreteSectionProps(400.0, 600.0, 30.0, 420.0, 40.0))
        val env = envelope(pair("1.4DL + 1.6LL", m = 60.0, compression = 1000.0, v = 100.0))
        val col = designAll(member, env).column!!
        assertTrue(col.shearComputed)
        // Eq 4-31 on the shear pair: delta_c = 1 + 0.07 x 1000e3 / 240000 = 1.2917. Eq 4-30: 0.12 sqrt(30/1.5).
        // d is the clause's effective depth: h - cover - tie - half bar.
        val d = 600.0 - 40.0 - col.tiesDia - col.barDia / 2.0
        val deltaC = 1.0 + 0.07 * 1000e3 / (400.0 * 600.0)
        val vcKn = 0.12 * sqrt(30.0 / 1.5) * deltaC * 400.0 * d / 1000.0
        assertEquals("concrete alone carries 100 kN, so the capacity is the concrete term", vcKn, col.shearCapacityKn, 0.5)
        assertTrue(col.isSafe)
        assertTrue("the basis must name Eq 4-31", col.codeNotes.any { it.contains("Eq 4-31") })
        assertTrue("the basis must name Eq 4-30", col.codeNotes.any { it.contains("Eq 4-30") })
    }

    @Test
    fun `ECP shear above the concrete term requires shear reinforcement per Eq 4-34`() {
        // Same column, Vu = 200 kN > Vc ~ 150 kN: the page used to report concrete alone sufficient up to 240.4 kN.
        val member = columnMember(ConcreteSectionProps(400.0, 600.0, 30.0, 420.0, 40.0))
        val env = envelope(pair("1.4DL + 1.6LL", m = 60.0, compression = 1000.0, v = 200.0))
        val col = designAll(member, env).column!!
        assertTrue(col.shearComputed)
        val d = 600.0 - 40.0 - col.tiesDia - col.barDia / 2.0
        val deltaC = 1.0 + 0.07 * 1000e3 / (400.0 * 600.0)
        val vcKn = 0.12 * sqrt(30.0 / 1.5) * deltaC * 400.0 * d / 1000.0
        assertTrue("stirrups now add to the capacity: ${col.shearCapacityKn} must be above $vcKn",
            col.shearCapacityKn > vcKn + 1.0)
        assertTrue("the minimum of Eq 4-40 must be named", col.codeNotes.any { it.contains("Eq 4-40") })
        assertTrue("the reinforcement requirement must be named", col.codeNotes.any { it.contains("Eq 4-34") })
        assertTrue(col.isSafe)
    }

    @Test
    fun `every code designs the column through its own engine`() {
        // 500 x 500: on a 3 m storey lambda_b = 3000 / (500 / root12) = 20.8, inside the 22 that the American and Saudi
        // routes allow before the page, which magnifies one axis, refuses to design the other one.
        val member = columnMember(ConcreteSectionProps(500.0, 500.0, 30.0, 420.0, 50.0))
        val env = envelope(pair("1.2DL + 1.6LL", m = 60.0, compression = 900.0))
        for (code in DesignCode.values()) {
            val col = FrameColumnDesigner.design(
                member, nodes(), env, slenderness(SlendernessClass.Short), code, ColumnBracing.Braced
            )!!
            assertTrue("$code must design the column", col.assessed)
            assertTrue("$code must produce steel", col.asProvidedMm2 > 0.0)
            assertTrue("$code must produce ties", col.tiesDia > 0.0)
            assertTrue("$code must reach a verdict", col.isSafe || col.warnings.isNotEmpty())
        }
    }

    // ── 4. The out-of-plane direction is declared, checked, or the member carries no verdict ───────────────────

    @Test
    fun `the out-of-plane direction uses the declared effective length and its own bracing limits`() {
        val env = envelope(pair("1.4DL + 1.6LL", m = 40.0, compression = 800.0))
        // He_b is declared, not derived: the frame's end-stiffness ratios are the plane's and say nothing about the other
        // axis. 4800 mm on a 300 mm width is lambda_b = 16.0; 2700 mm is 9.0.
        val unbracedMinor = FrameColumnDesigner.design(
            columnMember(outOfPlaneHeMm = 4800.0), nodes(), env,
            slenderness(SlendernessClass.Short, lambda = 9.0, he = 2700.0), DesignCode.ECP,
            ColumnBracing.Braced, ColumnBracing.Unbraced
        )!!
        val braced = FrameColumnDesigner.design(
            columnMember(outOfPlaneHeMm = 2700.0), nodes(), env,
            slenderness(SlendernessClass.Short, lambda = 9.0, he = 2700.0), DesignCode.ECP,
            ColumnBracing.Braced, ColumnBracing.Braced
        )!!

        assertEquals(4800.0, unbracedMinor.heOutOfPlaneMm, 1e-6)
        assertEquals(16.0, unbracedMinor.lambdaOutOfPlane, 1e-6)
        assertEquals(10.0, unbracedMinor.outOfPlaneShortLimit, 1e-9)
        assertEquals(23.0, unbracedMinor.outOfPlaneMaxLimit, 1e-9)
        assertTrue(unbracedMinor.outOfPlaneSlender)
        // Madd_b = 800 x 16^2 x 300 / 2000 / 1000 = 30.72 kN.m (Eq 6-36 with Eq 6-37 on the section width)
        assertEquals(30.72, unbracedMinor.maddOutOfPlaneKnM, 0.01)
        assertEquals(ColumnBracing.Unbraced, unbracedMinor.outOfPlaneBracing)
        assertEquals(ColumnBracing.Braced, unbracedMinor.inPlaneBracing)
        assertTrue(unbracedMinor.warnings.any { it.contains("Table 6-7") })
        assertFalse("a slender minor axis may not leave a green card", unbracedMinor.isSafe)
        assertEquals("the in-plane design moment is not the minor-axis one", unbracedMinor.maddKnM, 0.0, 1e-9)

        assertEquals(2700.0, braced.heOutOfPlaneMm, 1e-6)
        assertEquals(9.0, braced.lambdaOutOfPlane, 1e-6)
        assertEquals(15.0, braced.outOfPlaneShortLimit, 1e-9)
        assertFalse(braced.outOfPlaneSlender)
        assertEquals(0.0, braced.maddOutOfPlaneKnM, 1e-9)
        assertEquals("the in-plane axis does not move with the other declaration", braced.lambda, unbracedMinor.lambda, 1e-9)
        assertTrue("the declared length is what the note prints", braced.codeNotes.any { it.contains("He_b") })
    }

    @Test
    fun `a column with no declared out-of-plane length keeps its in-plane design and loses the verdict`() {
        val member = columnMember(outOfPlaneHeMm = null)
        val env = envelope(pair("1.4DL + 1.6LL", m = 40.0, compression = 800.0))
        val col = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.Short, lambda = 9.0, he = 2700.0), DesignCode.ECP,
            ColumnBracing.Braced, ColumnBracing.Unbraced
        )!!
        assertTrue("the in-plane design is still issued", col.assessed)
        assertTrue("and it carries steel", col.asProvidedMm2 > 0.0)
        assertFalse("but an unevaluated direction is not a passed one", col.outOfPlaneEvaluated)
        assertFalse(col.isSafe)
        assertTrue(
            "the reason names the missing input",
            col.warnings.any { it.contains("He_b is not entered") }
        )
        assertEquals(0.0, col.lambdaOutOfPlane, 1e-9)
    }

    @Test
    fun `a minor axis above 22 issues no design where the page magnifies one axis`() {
        val member = columnMember()
        val env = envelope(pair("1.2DL + 1.6LL", m = 60.0, compression = 900.0))
        // 3 m storey, 300 x 300: lambda_b = 3000 / (300 / root12) = 34.6, above the 22 of 6.2.5.
        val col = FrameColumnDesigner.design(member, nodes(), env, null, DesignCode.ACI, ColumnBracing.Braced)!!
        assertFalse("an uncheckable direction may not read as a passed one", col.assessed)
        assertTrue(col.reason.contains("22"))
        assertEquals(0.0, col.asProvidedMm2, 1e-9)
        assertEquals(0.0, col.maddOutOfPlaneKnM, 1e-9)
    }

    // ── fy above the ECP cap ──────────────────────────────────────────────────────────────────────────

    @Test
    fun `a frame column section of 500 grade is refused with the clause that caps it`() {
        val member = columnMember(section = ConcreteSectionProps(300.0, 300.0, 30.0, 500.0, 50.0))
        val env = envelope(pair("1.4DL + 1.6LL", m = 10.0, compression = 1200.0))
        val col = designAll(member, env).column
        assertNotNull("the refusal is a column row, not a missing one", col)
        assertFalse("a 500 grade is above the ECP cap of 420", col!!.assessed)
        assertTrue("the reason must name the clause, was: ${col.reason}", col.reason.contains("4-2-1-5"))
        assertTrue("the reason must carry the limit, was: ${col.reason}", col.reason.contains("420"))
        assertTrue("the reason must carry the grade entered, was: ${col.reason}", col.reason.contains("500"))
    }

    @Test
    fun `the same frame column at 420 grade still designs`() {
        val member = columnMember(section = ConcreteSectionProps(300.0, 300.0, 30.0, 420.0, 50.0))
        val env = envelope(pair("1.4DL + 1.6LL", m = 10.0, compression = 1200.0))
        val col = designAll(member, env).column
        assertNotNull(col)
        assertTrue("a grade at the limit is still designed", col!!.assessed)
    }
}
