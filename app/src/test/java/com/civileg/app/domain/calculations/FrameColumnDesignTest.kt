package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ConcreteMemberDesignResult
import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.ConcurrentEndForces
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.FrameVerdict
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

    // ── A check that carries no band is refused, not stamped Short ─────────────────────────────────────────────

    /**
     * The frame path filled a missing band in with Short, the mildest verdict on the scale, so a column the classifier
     * never classified was designed as a short column. A band is a verdict and needs a check that produced one.
     */
    @Test
    fun `an assessed check with no band is refused, not stamped Short`() {
        val member = columnMember()
        val env = envelope(pair("1.4DL + 1.6LL", m = 40.0, compression = 800.0))
        val noBand = SlendernessCheck(
            memberId = 1, assessed = true, bracing = ColumnBracing.Braced,
            hoMm = 3000.0, alphaI = 2.0, alphaJ = 2.0,
            heFormulaAMm = 3000.0, heFormulaBMm = 3000.0, heMm = 3000.0,
            tMm = 300.0, lambda = 10.0, shortLimit = 15.0, maxLimit = 30.0,
            slendernessClass = null
        )
        val r = FrameColumnDesigner.design(
            member, nodes(), env, noBand, DesignCode.ECP, ColumnBracing.Braced
        )!!
        assertFalse("no band, so the member is not designed", r.assessed)
        assertTrue("and the reason names the missing band", r.reason!!.contains("no band"))
        assertNull("and no band word is invented", r.slendernessClass)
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
        val relaxation = r.warnings.single { it.contains("6-4-5-b") }
        assertTrue(relaxation.contains("Table 6-9-a"))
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
        val member = columnMember(outOfPlaneHeMm = null)
        val env = envelope(pair("1.4DL + 1.6LL", m = 40.0, compression = 800.0))
        val aci = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.NotPermitted, lambda = 34.0), DesignCode.ACI, ColumnBracing.Braced
        )!!
        val ecp = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.NotPermitted, lambda = 34.0), DesignCode.ECP, ColumnBracing.Braced
        )!!
        // The control, on the code that has the clause: same member, same envelope, same classifier verdict.
        assertTrue(
            "the ECP run must carry the relaxation before its absence on ACI means anything",
            ecp.warnings.any { it.contains("6-4-5-b") }
        )
        // The ACI path does not read the ECP classifier's verdict: for a non-ECP code the class is formed inside the
        // designer, from lambda = He/(t/root12) against 6.2.5's limit of 22, so SlendernessClass.NotPermitted cannot be
        // reached on ACI and the Table 6-8 sentence - an ECP table number - is never printed in an ACI run. That makes
        // the design itself, not a warning count, what the absence rests on: the member was assessed, its class and its
        // basis are its own, and no ECP clause appears anywhere in what it says.
        assertTrue("the ACI run must assess the member before its silence means anything", aci.assessed)
        assertEquals(SlendernessClass.Slender, aci.slendernessClass)
        assertEquals(3000.0 / (300.0 / sqrt(12.0)), aci.lambda, 1e-9)
        assertTrue("basis was '${aci.slendernessBasis}'", aci.slendernessBasis.contains("6.2.5"))
        assertTrue(aci.warnings.none { it.contains("6-4-5-b") })
        assertTrue(aci.warnings.none { it.contains("Table 6-8") })
        // A slender ACI member is designed with the second-order magnifier (6.6.4.5.2) rather than refused, so what this
        // run says is the column engine's own: the minimum-reinforcement note (ACI 318-10.6.1) and its shear note. Neither
        // is a slenderness sentence and the ECP relaxation is not among them - the old count of one read that as a miss.
        assertTrue(
            "the ACI run must speak before its silence about the relaxation means anything",
            aci.warnings.isNotEmpty()
        )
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
        // Was `col.warnings.any { it.contains("tension") }`: `warnings` is now the Arabic display list the card prints,
        // and the English twin lives in `warningsEn` for the sheet.
        assertTrue(col.warningsEn.any { it.contains("tension") })
        assertTrue("the card side is Arabic: '${col.warnings}'", col.warnings.any { it.contains("شد") })
        assertEquals("1.2DL + 1.0WL", col.governingCombination)
    }

    @Test
    fun `a shear on a net-tension pair is assessed with Eq 4-32's factor, not refused`() {
        // This replaces a test that pinned the opposite: the page used to refuse a tension-pair shear and say the
        // Eq 4-32 factor was not implemented, while EcpColumnShear had implemented it. A check the app can pass and
        // does not is the same defect as a column designed as a beam, so the clause-backed behaviour is the one pinned.
        //
        // 300 x 300, fcu 30, cover 50: Ac = 90000 mm2, and d = 300 - 50 - tie - bar/2, so d is 232 to 242 mm.
        // N = +150 kN tension is 150000 / 90000 = 1.667 N/mm2, and Eq 4-32 gives 1 - 0.3 x 1.667 = 0.5.
        // q_cu(cracked) = 0.12 sqrt(30/1.5) = 0.5367 MPa, so q_cu = 0.5 x 0.5367 = 0.2683 MPa and the concrete's
        // capacity Vc = 0.2683 x 300 x d / 1000 is 18.7 to 19.5 kN. The zero-compression clamp this replaces would have
        // used delta = 1.0 and given 37.4 to 38.9 kN, so a capacity near 19 kN is the proof that the factor was applied.
        val member = columnMember()
        val env = envelope(
            pair("1.4DL + 1.6LL", m = 10.0, compression = 300.0, v = 12.0),
            ConcurrentEndForces("1.2DL + 1.0WL", true, 30.0, +150.0, 15.0)
        )
        val col = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.Short), DesignCode.ECP, ColumnBracing.Braced
        )
        assertNotNull(col)
        val c = col!!
        assertTrue("the tension-pair shear is assessed now, not refused", c.shearComputed)
        assertTrue(
            "the concrete capacity is the tension-reduced one (18.7 to 19.5 kN), not the 37.4 kN the clamp gave; " +
                "was ${c.shearCapacityKn} kN",
            c.shearCapacityKn in 18.0..20.0
        )
        assertTrue("15 kN is inside that capacity", c.shearUtilization <= 1.0 + 1e-9)
        assertFalse(
            "nothing says the factor is unimplemented any more",
            c.warningsEn.any { it.contains("not implemented") }
        )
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
        // The engine used to name the beam chapter's minimum here - max(0.4/420, 0.0010) x 400 = 0.40 mm2/mm, cited to
        // Eq 4-40 and 4-2-2-1-6. A column is not governed by that item, so the notes now carry 6-4-7's two detailing
        // rules and name the volume minimum the print does not let us compute. The old number stays so the change reads
        // as deliberate in the diff rather than as a number that quietly disappeared.
        val removedBeamMinimumMm2PerMm = 0.0010 * 400.0
        assertFalse("the beam item must not be cited on a column: ${col.codeNotes}",
            col.codeNotes.any { it.contains("Eq 4-40") || it.contains("4-2-2-1-6") })
        assertTrue("the 6-4-7 link diameter rule must be named: ${col.codeNotes}",
            col.codeNotes.any { it.contains("minimum link diameter") && it.contains("6-4-7") })
        assertTrue("the 6-4-7 link spacing rule must be named: ${col.codeNotes}",
            col.codeNotes.any { it.contains("maximum link spacing") && it.contains("6-4-7") })
        // The volume minimum was named as "not computed yet" here until 6-4-7 (ح) was read properly: the length the two
        // volumes are measured over cancels, so the rule is a minimum on A_st/s and this section's own link perimeter
        // forms it - 0.0025 x 240000 / (2 x ((400 - 80) + (600 - 80))) = 0.357 mm2/mm. The assertion now pins the
        // computed requirement, its clause and the value the design provides, so a regression to "not computed" fails
        // on the number and not only on the wording.
        val linkPerimeterMm = 2.0 * ((400.0 - 2.0 * 40.0) + (600.0 - 2.0 * 40.0))
        val volumeMinimumMm2PerMm = 0.0025 * 400.0 * 600.0 / linkPerimeterMm
        assertEquals("0.357 mm2/mm from 0.25 per cent of 240000 mm2 over 1680 mm", 0.357, volumeMinimumMm2PerMm, 1e-3)
        assertTrue("the volume minimum must be computed on this section's link perimeter, with its clause: ${col.codeNotes}",
            col.codeNotes.any {
                it.contains("6-4-7 (ح)") && it.contains("0.357 mm2/mm") && it.contains("0.25%") &&
                    it.contains("provides") && it.contains("length cancelling")
            })
        assertTrue("and it must no longer read as not computed: ${col.codeNotes}",
            col.codeNotes.none { it.contains("not computed") })
        assertTrue("the removed minimum was $removedBeamMinimumMm2PerMm mm2/mm and must not still print: ${col.codeNotes}",
            col.codeNotes.none { it.contains("minimum A_st/s") })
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

    // ── 4a. A slender minor axis is designed biaxially, not refused ─────────────────────────────────────────────
    //
    // The page used to refuse: the column was designed in one plane and the other direction had a second-order moment
    // with no check to put it through. It now takes a capacity from the steel in each axis's own extreme layers and
    // decides on Eq 6-47 with the alpha-c of Table 6-12-ج.

    @Test
    fun `a slender minor axis is checked by Eq 6-47 instead of being refused`() {
        val env = envelope(pair("1.4DL + 1.6LL", m = 20.0, compression = 400.0))
        val col = FrameColumnDesigner.design(
            columnMember(outOfPlaneHeMm = 4800.0), nodes(), env,
            slenderness(SlendernessClass.Short, lambda = 9.0, he = 2700.0), DesignCode.ECP,
            ColumnBracing.Braced, ColumnBracing.Unbraced
        )!!
        assertTrue("the minor axis is slender, which is what used to trigger the refusal", col.outOfPlaneSlender)
        val b = col.biaxial
        assertNotNull("the biaxial check must run for a slender minor axis", b)
        assertTrue(b!!.assessed)
        // Pu/Pu = 0.336 takes the table's 1.20 row. The factor used to be pinned to 0.4233 with a comment that could
        // not produce it - (20/141.7)^1.2 + (14.4/141.7)^1.2 is 0.16, and 141.7 is not a capacity on this section at
        // this load - so it was a snapshot nobody had read since it landed. It is now the property it was trying to
        // state, in two parts: the factor IS Eq 6-47 on the result's own numbers, and each capacity is the chain's
        // number for this section at the steel centroid the diagram is drawn with - 59.10 kN.m either way, on 6 bars of
        // 12 (678.58 mm2 in the two extreme layers), flat 1.5/1.15 factors, and the member's own cover of 50 mm, which
        // is what ConcreteSectionProps(300, 300, 30, 420, 50.0) enters. The same chain at the old 40 mm cover gives
        // 61.54, which is what this test pinned before the biaxial check was formed at the member's cover: d' goes from
        // 56 to 66 mm on a 300 mm depth, so the lever arm goes from 244 to 234 - a fall of 4.10 per cent, against the
        // 4.01 per cent the capacity falls.
        assertEquals(1.20, b.alphaC, 1e-9)
        assertEquals(
            Math.pow(b.momentXKnM / b.capacityXKnM, b.alphaC) + Math.pow(b.momentYKnM / b.capacityYKnM, b.alphaC),
            b.factor, 1e-9
        )
        assertEquals(
            "x capacity at steel ${b.steelXTwoLayerMm2} mm2, y at ${b.steelYTwoLayerMm2} mm2",
            59.10, b.capacityXKnM, 1e-2
        )
        assertEquals(
            "x capacity at steel ${b.steelXTwoLayerMm2} mm2, y at ${b.steelYTwoLayerMm2} mm2",
            59.10, b.capacityYKnM, 1e-2
        )
        assertTrue("the factor at this demand is below one", b.factor < 1.0)
        assertEquals("x", b.governingAxis)
        assertEquals("the verdict is the interaction check, not a refusal", b.passes, col.isSafe)
        assertTrue("a member the code can design must come back designed", col.isSafe)
    }

    @Test
    fun `a biaxial interaction above one still refuses the member, with the factor named`() {
        // The same section at 800 kN: Pu/Pu = 0.672 takes the 1.25 row and the factor is 1.069, so Eq 6-47 fails and the
        // member is refused on the check rather than on the absence of one.
        val env = envelope(pair("1.4DL + 1.6LL", m = 40.0, compression = 800.0))
        val col = FrameColumnDesigner.design(
            columnMember(outOfPlaneHeMm = 4800.0), nodes(), env,
            slenderness(SlendernessClass.Short, lambda = 9.0, he = 2700.0), DesignCode.ECP,
            ColumnBracing.Braced, ColumnBracing.Unbraced
        )!!
        val b = col.biaxial!!
        assertTrue(b.assessed)
        assertEquals(1.25, b.alphaC, 1e-9)
        // Same shape as the test above: the equation on the result's own numbers, then the capacities it uses.
        assertEquals(
            Math.pow(b.momentXKnM / b.capacityXKnM, b.alphaC) + Math.pow(b.momentYKnM / b.capacityYKnM, b.alphaC),
            b.factor, 1e-9
        )
        assertTrue("the factor at this demand is above one", b.factor > 1.0)
        assertFalse(b.passes)
        assertFalse(col.isSafe)
        assertTrue(
            "the sheet names the equation and the factor: '${col.warningsEn}'",
            col.warningsEn.any { it.contains("Eq 6-47") && it.contains("1.0") }
        )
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
        // Was `unbracedMinor.warnings.any { it.contains("Table 6-7") }`: same move, English to warningsEn.
        assertTrue(unbracedMinor.warningsEn.any { it.contains("Table 6-7") })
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
            "the sheet's English twin names the missing input",
            col.warningsEn.any { it.contains("no out-of-plane buckling length is entered") }
        )
        // The card side is Arabic, and it states the gap rather than sending the engineer to a field this page does not
        // offer: was `col.warnings.any { it.contains("He_b is not entered") }`, and the old English sentence ended
        // "Enter its out-of-plane effective length to complete the check", which is an instruction the page cannot honour.
        assertTrue("the card side is Arabic: '${col.warnings}'", col.warnings.any { it.contains("لم يُقيَّم") })
        assertFalse(
            "no imperative on either side: '${col.warnings}' / '${col.warningsEn}'",
            (col.warnings + col.warningsEn).any { it.contains("Enter") || it.contains("أدخل") }
        )
        assertEquals(0.0, col.lambdaOutOfPlane, 1e-9)
        // The axial row states what failed against which limit: e = M / N = 40000 / 800 = 50 mm, e_min = 0.05 x 300 with
        // a 20 mm floor = 20 mm (Eq 4-11 / 4-12-a domain).
        assertEquals(50.0, col.axialEccentricityMm, 1e-6)
        assertEquals(20.0, col.axialEccentricityLimitMm, 1e-9)
    }

    @Test
    fun `missing minor axis does not hide an in plane failure confirmed by the engine`() {
        val member = columnMember(outOfPlaneHeMm = null)
        val short = slenderness(SlendernessClass.Short, lambda = 9.0, he = 2700.0)
        fun run(compression: Double) = FrameColumnDesigner.design(
            member, nodes(), envelope(pair("Gravity", m = 10.0, compression = compression)), short, DesignCode.ECP,
            ColumnBracing.Braced, ColumnBracing.Braced
        )!!
        val incomplete = run(800.0)
        assertTrue(incomplete.assessed)
        assertFalse(incomplete.outOfPlaneEvaluated)
        assertFalse(incomplete.confirmedInPlaneFailure)
        assertEquals(FrameVerdict.NOT_ASSESSED, incomplete.verdict)
        val failed = run(6000.0)
        assertTrue(failed.assessed)
        assertFalse(failed.outOfPlaneEvaluated)
        assertTrue(failed.confirmedInPlaneFailure)
        assertEquals(FrameVerdict.UNSAFE, failed.verdict)
        assertEquals("UNSAFE IN PLANE", DesignVerdict.column(failed, null))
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

    /**
     * ECP 203-2025 6-4-7 (أ) allows 4 per cent of Ag at an interior column, 5 at an edge and 6 at a corner. A plane frame
     * carries x and y in elevation and no plan, so this page cannot be told which one a member is; the interior limit
     * therefore applies to every member, which is the strictest of the three. What the note must not do is print 4 per
     * cent as if it were the only limit in the code: it names the ceiling as the interior column's and says why.
     */
    /**
     * ECP 203 6-4-6-3, Eq 6-40 and 6-41: an unbraced column's additional moment is a STOREY quantity. Madd = Pu x
     * delta_av with delta_av = sum(delta)/n over the storey's n columns, each column's Eq 6-37 delta taken at twice its
     * magnitude. The frame designer holds one member, so it formed that member's own delta for every column, braced or
     * unbraced, which is the laterally-restrained method on a frame that sways.
     */
    @Test
    fun `the storey sway is one value per storey, doubled per the print, and shared by its columns`() {
        val members = portalMembers()
        val checks = listOf(
            SlendernessCheck(
                memberId = 1, assessed = true, bracing = ColumnBracing.Unbraced,
                hoMm = 3000.0, alphaI = 2.0, alphaJ = 2.0, heFormulaAMm = 3000.0, heFormulaBMm = 3000.0, heMm = 3000.0,
                tMm = 300.0, lambda = 20.0, shortLimit = 10.0, maxLimit = 30.0, slendernessClass = SlendernessClass.Slender
            ),
            SlendernessCheck(
                memberId = 2, assessed = true, bracing = ColumnBracing.Unbraced,
                hoMm = 3000.0, alphaI = 2.0, alphaJ = 2.0, heFormulaAMm = 3000.0, heFormulaBMm = 3000.0, heMm = 3000.0,
                tMm = 300.0, lambda = 20.0, shortLimit = 10.0, maxLimit = 30.0, slendernessClass = SlendernessClass.Slender
            )
        )
        val sway = ConcreteFrameDesign.storeySwayByMember(members, nodes(), checks)
        // delta = lambda^2 t / 2000 = 400 x 300 / 2000 = 60 mm, taken at twice its magnitude = 120 mm; both columns of
        // the storey are identical, so delta_av = 120 mm and both take it.
        assertEquals(120.0, sway.getValue(1), 1e-9)
        assertEquals(120.0, sway.getValue(2), 1e-9)
        assertNull("the beam of the frame is not a column of the storey", sway[3])
    }

    @Test
    fun `an unbraced column takes Madd from the storey sway, and a braced one from its own delta`() {
        val member = columnMember()
        val env = envelope(pair("1.4DL + 1.6LL", m = 40.0, compression = 800.0))
        val own = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.Slender, lambda = 20.0), DesignCode.ECP, ColumnBracing.Unbraced
        )!!
        val storey = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.Slender, lambda = 20.0), DesignCode.ECP, ColumnBracing.Unbraced,
            storeySwayMm = 120.0
        )!!
        assertEquals("the member's own Eq 6-37 delta is 60 mm", 60.0, own.maddKnM / own.axialKn * 1000.0, 1e-6)
        assertEquals("the storey value is twice it here", 120.0, storey.maddKnM / storey.axialKn * 1000.0, 1e-6)
        assertTrue("Madd follows", storey.maddKnM > own.maddKnM)
        assertTrue(
            "the note names delta_av and Eq 6-41: ${storey.codeNotes}",
            storey.codeNotes.any { it.contains("delta_av") && it.contains("6-41") }
        )
        assertTrue(
            "the member path's note says no storey sway was supplied: ${own.codeNotes}",
            own.codeNotes.any { it.contains("no storey sway was supplied") }
        )
    }

    @Test
    fun `the steel ceiling names the interior column limit and says a plane frame cannot supply a position`() {
        val member = columnMember()
        val env = envelope(pair("1.4DL + 1.6LL", m = 40.0, compression = 800.0))
        val col = FrameColumnDesigner.design(
            member, nodes(), env, slenderness(SlendernessClass.Short), DesignCode.ECP, ColumnBracing.Braced
        )!!
        val note = col.codeNotes.firstOrNull { it.startsWith("Steel limits") }
        assertNotNull("the ceiling is printed on the member", note)
        assertTrue(
            "the note names the interior column ceiling of 6-4-7 (أ), was: $note",
            note!!.contains("interior column ceiling of ECP 203 6-4-7")
        )
        assertTrue(
            "and it names the two limits an edge or corner member may use, was: $note",
            note.contains("5%") && note.contains("6%")
        )
        assertTrue(
            "and it says the page has no plan position, was: $note",
            note.contains("no plan position")
        )
    }
    /**
     * A net-tension shear is tension-reduced on ACI and SBC too, not only on ECP.
     *
     * The two net-tension tests above run under ECP and never leave it, so a clamp at zero compression put back into
     * the ACI or SBC path would fail nothing. This pins both codes against a hand number.
     *
     * The envelope carries a compression pair as well as the tension pair on purpose: a member whose every pair is in
     * tension is returned before the shear is computed, which is a different behaviour with its own test above. The
     * pair carrying the larger shear here is the tension one, and the factor is computed from that same pair's axial.
     *
     * 300 x 300 gives Ag = 90000 mm2 and the axial is 150 kN:
     *   in tension, ACI 22.5.7.1:     factor = 1 - 150000/(3.5 x 90000) = 0.523810
     *   in compression, 22.5.6.1:     factor = 1 + 150000/(14 x 90000) = 1.119048
     * Both codes compute Vc = 0.17 x factor x sqrt(0.8 fcu) x b x d / 1000 and report phi Vc with phi = 0.75, so at
     * d between 220 and 232 mm the tension capacity is 0.75 x 0.17 x 0.523810 x sqrt(24) x 300 x d / 1000 = 21.6 to
     * 22.8 kN, and the compression capacity is 46.1 to 48.6 kN. A clamp at zero compression would use factor 1.0 and
     * read 41.2 to 43.5 kN, so the band is the proof; the compression run is the direction, so that a factor applied
     * with the wrong sign cannot pass either.
     *
     * Test-only: no production change. CI is this test's first run. The frames designer pulls CalculationFactory and
     * through it the whole calculation layer, which does not compile in this lane, so nothing here is verified - the
     * call shape is copied from the ECP test above, which CI compiles today, and only the code enum and the numbers
     * change.
     */
    @Test
    fun `a net-tension shear is tension-reduced on ACI and SBC too, not only on ECP`() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            // The same two pairs in both runs: a compression pair that carries the section, and the shear pair whose
            // axial is the only thing that changes. +150 is tension, because ConcurrentEndForces takes it
            // tension-positive (FrameAnalysisEngine C12), which is why pair() negates its compression argument.
            //
            // No out-of-plane length, on purpose. ACI and SBC cap the minor axis at 22, and columnMember()'s default
            // He_b = 2700 mm on a 300 square is lambda_b = 2700/(300/root12) = 31.2, so the designer refuses the member
            // with assessed = false before any shear is computed - the behaviour the minor-axis test below already
            // pins, and a different gate from the one under test here. The ACI test above leaves the length null for
            // the same reason. This test is about the axial the shear factor is computed from, so the member declares
            // the in-plane axis only.
            val tension = FrameColumnDesigner.design(
                columnMember(outOfPlaneHeMm = null), nodes(),
                envelope(
                    pair("1.4DL + 1.6LL", m = 10.0, compression = 300.0, v = 12.0),
                    ConcurrentEndForces("1.2DL + 1.0WL", true, 30.0, +150.0, 15.0)
                ),
                slenderness(SlendernessClass.Short), code, ColumnBracing.Braced
            )
            val compression = FrameColumnDesigner.design(
                columnMember(outOfPlaneHeMm = null), nodes(),
                envelope(
                    pair("1.4DL + 1.6LL", m = 10.0, compression = 300.0, v = 12.0),
                    pair("1.2DL + 1.0WL", m = 30.0, compression = 150.0, v = 15.0)
                ),
                slenderness(SlendernessClass.Short), code, ColumnBracing.Braced
            )
            assertNotNull("$code: the tension-pair member is designed, not dropped", tension)
            assertNotNull("$code: the compression-pair member is designed", compression)
            assertTrue("$code: the tension-pair shear is assessed", tension!!.shearComputed)
            assertTrue("$code: the compression-pair shear is assessed", compression!!.shearComputed)
            // The band is the clause's own value, not the output: phi Vc at d = 220 to 232 mm is 21.6 to 22.8 kN,
            // and the clamp at zero compression this replaces would use factor 1.0 and read 41.2 to 43.5 kN. The two
            // are 1.8x apart, so the band separates them; it was not widened to fit what the code produced.
            assertTrue(
                "$code: the tension-reduced capacity is 21.6 to 22.8 kN and a clamp at zero axial reads 41.2 to " +
                    "43.5 kN; was ${tension.shearCapacityKn} kN",
                tension.shearCapacityKn in 21.5..23.0
            )
            assertTrue(
                "$code: the tension capacity is the lower of the two; tension ${tension.shearCapacityKn} kN against " +
                    "compression ${compression.shearCapacityKn} kN",
                tension.shearCapacityKn < compression.shearCapacityKn
            )
        }
    }

}
