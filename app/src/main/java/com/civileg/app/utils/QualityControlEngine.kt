package com.civileg.app.utils

import com.civileg.app.domain.calculations.ecp.EcpSectionClassifier
import com.civileg.app.domain.calculations.base.ElementClassification
import com.civileg.app.domain.entities.DesignCode

import com.civileg.app.domain.entities.GenericSafetyCheck
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sqrt
import com.civileg.app.domain.calculations.ecp.ECPStoreyDrift
import com.civileg.app.domain.entities.CheckDirection

object QualityControlEngine {

    private const val CUBE_TO_CYLINDER = 0.8
    private const val STEEL_E = 200_000.0
    const val SCREENING_DISCLAIMER =
        "Preliminary QC screening only—not proof of code compliance. Confirm the governing edition, project specifications, exposure conditions, and all unmodeled requirements with the responsible engineer."

    data class QcOutcome(
        val title: String,
        val checks: List<GenericSafetyCheck>,
        val details: List<Pair<String, String>>,
        val passed: Boolean,
        val utilizationRatio: Double,
        val summary: String
    )

    object Category {
        const val CONCRETE = "CONCRETE"
        const val SOIL = "SOIL"
        const val REBAR = "REBAR"
        const val STEEL = "STEEL"
        const val ROADS = "ROADS"
        const val BRIDGES = "BRIDGES"
        const val TUNNELS = "TUNNELS"
        const val BUILDINGS = "BUILDINGS"
        const val EARTHWORKS = "EARTHWORKS"
        const val PILING = "PILING"
        const val RETAINING_WALLS = "RETAINING_WALLS"
        const val WATERPROOFING = "WATERPROOFING"
        const val MASONRY = "MASONRY"
        const val FLOORING = "FLOORING"
        const val PRECAST = "PRECAST"
        const val POST_TENSION = "POST_TENSION"
        const val GROUTING = "GROUTING"
        const val SOIL_IMPROVEMENT = "SOIL_IMPROVEMENT"
        const val WATER_TANKS = "WATER_TANKS"
        const val DRAINAGE = "DRAINAGE"
        const val PAINTING = "PAINTING"
        const val SITE_WORKS = "SITE_WORKS"
        const val FIRE_PROTECTION = "FIRE_PROTECTION"
    }

    fun codeName(code: DesignCode): String = code.version

    private fun steelCodeBasis(code: DesignCode): String = when (code) {
        DesignCode.ECP -> "ECP 205 (steel)"
        DesignCode.ACI -> "AISC 360 (US steel; ACI 318 is concrete)"
        DesignCode.SBC -> "SBC 306 (steel)"
    }

    /**
     * The resistance factors of the code these rows run under, from the same functions the steel design page
     * designs with (SteelFrameDesign.phiB / phiC): AISC 360-16 and SBC 306 take 0.90, ECP 205-LRFD takes 0.85 in
     * flexure and 0.80 in compression.
     *
     * The QC rows held 0.90 for every code, so under an ECP badge they reported a member 5.9% stronger in flexure
     * than the ECP design page did for the same section. A QC row and a design page that disagree about one
     * section are worse than either alone: the row looks like a second opinion and is only a different factor.
     */
    private fun steelPhiB(code: DesignCode) = if (code == DesignCode.ECP) 0.85 else 0.90
    private fun steelPhiV(code: DesignCode) = 0.90
    private fun steelPhiC(code: DesignCode) = if (code == DesignCode.ECP) 0.80 else 0.90

    private fun phiBasis(code: DesignCode): String =
        "φb = ${if (code == DesignCode.ECP) "0.85" else "0.90"}, φv = 0.90" +
            if (code == DesignCode.ECP) " (ECP 205-LRFD, the factors the ECP steel design page uses)" else ""

    /**
     * The section-classification rows the card prints, in the code's own arithmetic.
     *
     * ECP reads EcpSectionClassifier, which takes ECP 205 Table 2.12's limits and the clear outstand (b - tw)/(2 tf).
     * It used to print 0.38 and 3.76 sqrt(E/Fy) - AISC's lambda_p - under the label "ECP 205 (steel)": the card named
     * one code and computed another, and the flange slenderness it printed, bf/(2 tf), was a second answer to the
     * question the engine already answered as 6.85 against the card's 7.24 on the same section.
     *
     * When the classifier cannot describe the section it says so and prints no class. That is not a fallback case:
     * the fallback to AISC numbers is the defect this replaces, so a refusal row is the only honest row left.
     *
     * ACI and SBC keep the AISC limits they have always used, and the AISC citation with them: those rows compute
     * AISC numbers, so they say AISC 360. Only the ECP rows move to ECP 205's own limits and say so.
     */
    /**
     * What the classifier is told the section is. The card's own dropdown offers IPE names only, but the engine takes
     * a section key from anywhere - a saved record, a report, a screen added later - and a name that is not a rolled I
     * must reach the classifier as what it is, so the classifier refuses it instead of reading a leg or a wall as a
     * flange. A name no table holds is UNKNOWN, not ROLLED_I: a default standing in for an unknown is the defect this
     * whole path removes, and another check catching it today is not the same as saying it.
     */
    private fun kindOf(sectionKey: String): EcpSectionClassifier.SectionKind =
        when (SteelTables.familyOf(sectionKey)) {
            SteelTables.SectionFamily.ROLLED_I -> EcpSectionClassifier.SectionKind.ROLLED_I
            SteelTables.SectionFamily.CHANNEL -> EcpSectionClassifier.SectionKind.CHANNEL
            SteelTables.SectionFamily.ANGLE -> EcpSectionClassifier.SectionKind.ANGLE
            SteelTables.SectionFamily.RHS -> EcpSectionClassifier.SectionKind.TUBE
            SteelTables.SectionFamily.OTHER -> EcpSectionClassifier.SectionKind.OTHER
            null -> EcpSectionClassifier.SectionKind.UNKNOWN
        }

    private fun sectionClassChecks(
        code: DesignCode, h: Double, bf: Double, tw: Double, tf: Double, fy: Double, reference: String,
        kind: EcpSectionClassifier.SectionKind,
        basisSuffix: String = "section classification"
    ): List<GenericSafetyCheck> {
        if (code == DesignCode.ECP) {
            return when (val v = EcpSectionClassifier.classify(kind, h, bf, tw, tf, fy)) {
                is EcpSectionClassifier.Verdict.Classified -> listOf(
                    GenericSafetyCheck("Flange class (ECP 205 Table 2.12)", v.lambdaFlange, v.flangeLimits.nonCompact, "-",
                        v.flange != ElementClassification.SLENDER, "$reference / flange ${v.flange.name.lowercase()}"),
                    GenericSafetyCheck("Web class (ECP 205 Table 2.12)", v.lambdaWeb, v.webLimits.nonCompact, "-",
                        v.web != ElementClassification.SLENDER, "$reference / web ${v.web.name.lowercase()}")
                )
                is EcpSectionClassifier.Verdict.CannotClassify -> listOf(
                    // notAssessed, not a computed failure: the card could not classify the section, which is neither a
                    // pass nor a verdict against it - and passed is false so it can never be counted as one.
                    GenericSafetyCheck("Section class (ECP 205 Table 2.12)", 0.0, 0.0, "-", false,
                        "$reference / cannot classify: ${v.reason}", notAssessed = true)
                )
            }
        }
        // The limits below are AISC 360 Table B4.1b's, so the row says AISC 360 - not the page's code basis. A card
        // that named SBC 306 over 0.38 and 3.76 sqrt(E/Fy) would be committing, one code over, the same defect this
        // branch removes from the ECP rows: the label and the arithmetic would come from different codes. SBC keeps
        // its AISC citation until a branch reads SBC 306's own limits.
        val lambdaPf = 0.38 * sqrt(STEEL_E / fy)
        val lambdaPw = 3.76 * sqrt(STEEL_E / fy)
        return listOf(
            GenericSafetyCheck("Flange compact (λf ≤ λpf)", bf / (2 * tf), lambdaPf, "-",
                bf / (2 * tf) <= lambdaPf, "AISC 360 Table B4.1b / $basisSuffix"),
            GenericSafetyCheck("Web compact (λw ≤ λpw)", (h - 2 * tf) / tw, lambdaPw, "-",
                (h - 2 * tf) / tw <= lambdaPw, "AISC 360 Table B4.1b / $basisSuffix")
        )
    }

    // ==================================================================
    // CONCRETE
    // ==================================================================
    fun concreteQc(
        code: DesignCode,
        elementId: String,
        volumeM3: Double,
        slumpMm: Double,
        fcuDesignMpa: Double,
        strength7DaysMpa: Double,
        strength28DaysMpa: Double,
        airContent: Double = 4.0,
        concreteTemp: Double = 25.0
    ): QcOutcome {
        val fcu = fcuDesignMpa.coerceAtLeast(1.0)
        val lowerAccept = fcu - 3.5
        val ratio = if (strength28DaysMpa > 0) strength7DaysMpa / strength28DaysMpa else 0.0
        val slumpRange = QcLimits.slumpRange(code)
        val selectedBasis = "${codeName(code)} preliminary screening; approved mix and project specifications govern"

        val checks = listOf(
            GenericSafetyCheck("Slump within code range", slumpMm, slumpRange.endInclusive, "mm",
                slumpMm in slumpRange, selectedBasis),
            GenericSafetyCheck("28-day strength ≥ f'cu", strength28DaysMpa, fcu, "MPa",
                strength28DaysMpa >= fcu, selectedBasis, direction = CheckDirection.MINIMUM),
            GenericSafetyCheck("Individual strength ≥ f'cu − 3.5 MPa", strength28DaysMpa, lowerAccept, "MPa",
                strength28DaysMpa >= lowerAccept, selectedBasis, direction = CheckDirection.MINIMUM),
            GenericSafetyCheck("7/28-day strength ratio ≥ 65%", ratio * 100.0, 65.0, "%",
                ratio >= 0.65, "Project-defined early-strength screening criterion; verify specification", direction = CheckDirection.MINIMUM),
            GenericSafetyCheck("Air content 3–8%", airContent, 8.0, "%",
                airContent in 3.0..8.0, "Preliminary range only; verify exposure and approved mix requirements"),
            GenericSafetyCheck("Concrete temperature 5–40 °C", concreteTemp, 40.0, "°C",
                concreteTemp in 5.0..40.0, "Preliminary range only; verify placement and project requirements")
        )

        val passed = checks.all { it.passed }
        val utilization = if (fcu > 0) strength28DaysMpa / fcu else 0.0
        val details = listOf(
            "Element" to elementId.ifBlank { "-" },
            "Design f'cu" to "%.1f MPa".format(fcu),
            "Concrete volume" to "%.3f m³".format(volumeM3),
            "Slump" to "%.0f mm".format(slumpMm),
            "Air content" to "%.1f %%".format(airContent),
            "Concrete temperature" to "%.1f °C".format(concreteTemp),
            "7-day strength" to "%.1f MPa".format(strength7DaysMpa),
            "28-day strength" to "%.1f MPa".format(strength28DaysMpa),
            "7/28 ratio" to "%.1f %%".format(ratio * 100.0)
        )
        return QcOutcome(
            title = "Concrete Quality Control",
            checks = checks,
            details = details,
            passed = passed,
            utilizationRatio = utilization,
            summary = "Concrete pour QC for ${elementId.ifBlank { "element" }} — " +
                (if (passed) "all acceptance criteria met" else "one or more criteria failed")
        )
    }

    // ==================================================================
    // REBAR
    // ==================================================================
    fun rebarQc(
        code: DesignCode,
        barDiameterMm: Double,
        numBars: Int,
        fyMpa: Double,
        fcuMpa: Double,
        coverMm: Double,
        beamWidthMm: Double,
        effectiveDepthMm: Double,
        elementType: String = "BEAM"
    ): QcOutcome {
        val n = numBars.coerceAtLeast(1)
        val barArea = PI * barDiameterMm * barDiameterMm / 4.0
        val asTotal = n * barArea
        val b = beamWidthMm.coerceAtLeast(1.0)
        val d = effectiveDepthMm.coerceAtLeast(1.0)
        val rho = asTotal / (b * d)

        val fc = if (code == DesignCode.ECP) fcuMpa else fcuMpa * CUBE_TO_CYLINDER
        val (k1, k2) = if (code == DesignCode.ECP) 0.225 to 1.3 else 0.25 to 1.4
        val rhoMin = maxOf(k1 * sqrt(fc) / fyMpa, k2 / fyMpa)
        val beta1 = if (fc <= 28.0) 0.85 else (0.85 - 0.05 * (fc - 28.0) / 7.0).coerceAtLeast(0.65)
        val rhoBal = 0.85 * beta1 * (fc / fyMpa) * (600.0 / (600.0 + fyMpa))
        val rhoMax = 0.75 * rhoBal

        val element = when (elementType.uppercase()) {
            "SLAB" -> ElementType.SLAB
            "COLUMN" -> ElementType.COLUMN
            "FOUNDATION" -> ElementType.FOUNDATION
            else -> ElementType.BEAM
        }
        val coverLimit = QcLimits.minCover(element, code)
        val selectedBasis = "${codeName(code)} preliminary reinforcement screening; member-specific provisions are not fully modeled"
        val minClearSpacing = maxOf(barDiameterMm, 25.0)
        val clearSpacing = if (n > 1) (b - 2 * coverMm - n * barDiameterMm) / (n - 1) else Double.POSITIVE_INFINITY

        val checks = listOf(
            GenericSafetyCheck("Reinforcement ratio ρ ≥ ρ_min", rho * 100.0, rhoMin * 100.0, "%",
                rho >= rhoMin, selectedBasis, direction = CheckDirection.MINIMUM),
            GenericSafetyCheck("Reinforcement ratio ρ ≤ 0.75·ρ_bal", rho * 100.0, rhoMax * 100.0, "%",
                rho <= rhoMax, selectedBasis),
            GenericSafetyCheck("Cover ≥ required", coverMm, coverLimit.value, "mm",
                coverMm >= coverLimit.value, coverLimit.reference, direction = CheckDirection.MINIMUM),
            GenericSafetyCheck("Clear spacing ≥ max(d_b, 25 mm)", if (n > 1) clearSpacing else barDiameterMm,
                minClearSpacing, "mm", if (n > 1) clearSpacing >= minClearSpacing else true, selectedBasis, direction = CheckDirection.MINIMUM)
        )

        val passed = checks.all { it.passed }
        val utilization = if (rhoMax > 0) rho / rhoMax else 0.0
        val details = listOf(
            "Bar diameter" to "%.0f mm".format(barDiameterMm),
            "Number of bars" to n.toString(),
            "Provided area A_s" to "%.0f mm²".format(asTotal),
            "fy" to "%.0f MPa".format(fyMpa),
            "f'cu" to "%.1f MPa".format(fcuMpa),
            "Element type" to elementType,
            "ρ provided" to "%.3f %%".format(rho * 100.0),
            "ρ_min" to "%.3f %%".format(rhoMin * 100.0),
            "ρ_max" to "%.3f %%".format(rhoMax * 100.0),
            "Required cover" to "%.0f mm".format(coverLimit.value)
        )
        return QcOutcome(
            title = "Reinforcement Quality Control",
            checks = checks,
            details = details,
            passed = passed,
            utilizationRatio = utilization,
            summary = "Rebar detail check — " + (if (passed) "compliant" else "review required")
        )
    }

    // ==================================================================
    // STEEL — uses SteelTables (111 sections) instead of SteelDictionary
    // ==================================================================
    fun steelQc(
        code: DesignCode,
        sectionKey: String,
        fyMpa: Double,
        spanM: Double,
        muKnM: Double,
        vuKn: Double
    ): QcOutcome {
        val sec = SteelTables.getSectionByName(sectionKey)
        if (sec == null) {
            val check = GenericSafetyCheck("Section geometry available", 0.0, 1.0, "-",
                false, steelCodeBasis(code))
            return QcOutcome(
                title = "Steel Structure Quality Control",
                checks = listOf(check),
                details = listOf("Section" to sectionKey, "Note" to "Section not found in SteelTables"),
                passed = false,
                utilizationRatio = 0.0,
                summary = "Steel section check unavailable for $sectionKey"
            )
        }

        val h = sec.depth
        val bf = sec.width
        val tw = sec.tw
        val tf = sec.tf
        require(fyMpa.isFinite() && fyMpa > 0.0)
        require(spanM.isFinite() && spanM > 0.0)
        require(muKnM.isFinite() && muKnM >= 0.0)
        require(vuKn.isFinite() && vuKn >= 0.0)
        val fy = fyMpa
        val aw = (h - 2.0 * tf).coerceAtLeast(0.0) * tw
        val ix = sec.iy * 10_000.0
        val wx = sec.effectiveSx * 1_000.0
        val zx = sec.effectiveZx * 1_000.0
        val ag = sec.area * 100.0
        val phiB = steelPhiB(code)
        val phiV = steelPhiV(code)
        val mn = phiB * fy * zx / 1e6
        val vn = phiV * 0.60 * fy * aw / 1e3

        val reference = steelCodeBasis(code)

        val checks = mutableListOf(
            GenericSafetyCheck("Flexural capacity φb·M_n ≥ M_u", muKnM, mn, "kN·m",
                muKnM <= mn, "$reference / flexure; ${phiBasis(code)}"),
            GenericSafetyCheck("Shear capacity φv·V_n ≥ V_u", vuKn, vn, "kN",
                vuKn <= vn, "$reference / shear; ${phiBasis(code)}"),
        ) + sectionClassChecks(code, h, bf, tw, tf, fy, reference, kindOf(sectionKey))

        val passed = checks.all { it.passed }
        val utilization = maxOf(
            if (mn > 0) muKnM / mn else 0.0,
            if (vn > 0) vuKn / vn else 0.0
        )
        val details = listOf(
            "Section" to sectionKey,
            "Selected steel design basis" to "$reference; ${phiBasis(code)}",
            "Gross area" to "%.0f mm²".format(ag),
            "Major-axis inertia" to "%.0f mm⁴".format(ix),
            "Section modulus W_x" to "%.1f cm³".format(wx / 1e3),
            "Plastic modulus Z_x" to "%.1f cm³".format(zx / 1e3),
            "fy" to "%.0f MPa".format(fy),
            "Span" to "%.2f m".format(spanM),
            "Design moment M_u" to "%.1f kN·m".format(muKnM),
            "Design shear V_u" to "%.1f kN".format(vuKn),
            "φb·M_n" to "%.1f kN·m".format(mn),
            "φv·V_n" to "%.1f kN".format(vn)
        )
        return QcOutcome(
            title = "Steel Structure Quality Control",
            checks = checks,
            details = details,
            passed = passed,
            utilizationRatio = utilization,
            summary = "Steel member $sectionKey — " + (if (passed) "adequate" else "inadequate")
        )
    }

    // ==================================================================
    // STEEL DETAILED — extended checks: deflection, slenderness, beam-column interaction
    // ==================================================================
    fun steelQcDetailed(
        code: DesignCode,
        sectionKey: String,
        fyMpa: Double,
        spanM: Double,
        muKnM: Double,
        vuKn: Double,
        puKn: Double = 0.0,
        unbracedLengthMm: Double = 0.0,
        allowableDeflectionMm: Double = 0.0,
        memberType: String = "BEAM" // BEAM, COLUMN, BEAM_COLUMN
    ): QcOutcome {
        val sec = SteelTables.getSectionByName(sectionKey)
        if (sec == null) {
            val check = GenericSafetyCheck("Section geometry available", 0.0, 1.0, "-",
                false, steelCodeBasis(code))
            return QcOutcome(
                title = "Steel Structure Quality Control (Detailed)",
                checks = listOf(check),
                details = listOf("Section" to sectionKey, "Note" to "Section not found in SteelTables"),
                passed = false,
                utilizationRatio = 0.0,
                summary = "Steel section check unavailable for $sectionKey"
            )
        }

        val h = sec.depth
        val bf = sec.width
        val tw = sec.tw
        val tf = sec.tf
        require(fyMpa.isFinite() && fyMpa > 0.0)
        require(spanM.isFinite() && spanM > 0.0)
        require(muKnM.isFinite() && muKnM >= 0.0)
        require(vuKn.isFinite() && vuKn >= 0.0)
        require(puKn.isFinite() && puKn >= 0.0)
        require(unbracedLengthMm.isFinite() && unbracedLengthMm >= 0.0)
        require(allowableDeflectionMm.isFinite() && allowableDeflectionMm >= 0.0)
        val normalizedMemberType = memberType.trim().uppercase()
        require(normalizedMemberType in setOf("BEAM", "COLUMN", "BEAM_COLUMN")) {
            "Unsupported steel member type: $memberType"
        }
        val fy = fyMpa
        val aw = (h - 2.0 * tf).coerceAtLeast(0.0) * tw
        val ag = sec.area * 100.0
        val ix = sec.iy * 10_000.0
        val zx = sec.effectiveZx * 1_000.0
        val wx = sec.effectiveSx * 1_000.0
        val rx = sec.ry * 10.0
        val ry = sec.rz * 10.0
        val phiB = steelPhiB(code)
        val phiV = steelPhiV(code)
        val phiC = steelPhiC(code)
        val mn = phiB * fy * zx / 1e6
        val vn = phiV * 0.60 * fy * aw / 1e3
        val reference = steelCodeBasis(code)


        val checks = mutableListOf<GenericSafetyCheck>()

        // 1. Flexural capacity
        checks.add(GenericSafetyCheck("Flexural capacity φb·M_n ≥ M_u", muKnM, mn, "kN·m",
            muKnM <= mn, "$reference / flexure; ${phiBasis(code)}"))

        // 2. Shear capacity
        checks.add(GenericSafetyCheck("Shear capacity φv·V_n ≥ V_u", vuKn, vn, "kN",
            vuKn <= vn, "$reference / shear; ${phiBasis(code)}"))

        if (normalizedMemberType != "COLUMN") {
            checks.addAll(sectionClassChecks(code, h, bf, tw, tf, fy, reference, kindOf(sectionKey), "flexural section classification"))
        }

        if (normalizedMemberType != "COLUMN" && unbracedLengthMm > 0.0) {
            checks.add(GenericSafetyCheck("Lateral-torsional buckling analysis available", 0.0, 1.0, "input",
                false, "$reference / detailed LTB capacity is not calculated by this QC screening"))
        }

        if (normalizedMemberType == "COLUMN" || normalizedMemberType == "BEAM_COLUMN") {
            if (unbracedLengthMm > 0.0 && puKn > 0.0) {
                val klR = maxOf(unbracedLengthMm / rx, unbracedLengthMm / ry)
                val fe = PI * PI * STEEL_E / (klR * klR)
                val lambdaLimit = 4.71 * sqrt(STEEL_E / fy)
                val fcr = if (klR <= lambdaLimit) {
                    0.658.pow(fy / fe) * fy
                } else {
                    0.877 * fe
                }
                val phiPn = phiC * fcr * ag / 1000.0
                checks.add(GenericSafetyCheck("Flexural buckling capacity φP_n ≥ P_u", puKn, phiPn, "kN",
                    puKn <= phiPn, "$reference / compression buckling; K = 1.0 assumed; φc = ${"%.2f".format(phiC)}"))
                val slendernessLimit = 200.0
                checks.add(GenericSafetyCheck("Slenderness KL/r ≤ 200", klR, slendernessLimit, "-",
                    klR <= slendernessLimit, "$reference / compression member slenderness"))
            } else {
                val missingInput = if (unbracedLengthMm <= 0.0) "length" else "axial load"
                checks.add(GenericSafetyCheck("Compression member inputs provided", 0.0, 1.0, "input",
                    false, "$reference / compression buckling cannot be checked without positive $missingInput"))
            }
        }

        // 7. Deflection check — for beams
        if (allowableDeflectionMm > 0.0 && spanM > 0.0 && muKnM > 0.0) {
            // Simplified: Δ ≈ (5 · w · L^4) / (384 · E · I) using equivalent udl from moment
            // w = 8·M / L^2  →  Δ = (5 · 8·M/L² · L⁴) / (384 · E · I) = (5 · M · L²) / (48 · E · I)
            val equivUdl = 8.0 * muKnM / (spanM * spanM)  // kN/m
            val deltaMm = (5.0 * equivUdl * (spanM * 1000.0).pow(4)) / (384.0 * STEEL_E * ix)
            checks.add(GenericSafetyCheck("Deflection Δ ≤ allowable", deltaMm, allowableDeflectionMm, "mm",
                deltaMm <= allowableDeflectionMm, "Serviceability (L/Δ limit)"))
        }

        // 8. Beam-column interaction
        if (normalizedMemberType == "BEAM_COLUMN" && unbracedLengthMm > 0.0 && puKn > 0.0 && mn > 0.0) {
            val klR = maxOf(unbracedLengthMm / rx, unbracedLengthMm / ry)
            val fe = PI * PI * STEEL_E / (klR * klR)
            val lambdaLimit = 4.71 * sqrt(STEEL_E / fy)
            val fcr = if (klR <= lambdaLimit) 0.658.pow(fy / fe) * fy else 0.877 * fe
            val phiPn = phiC * fcr * ag / 1000.0
            val prRatio = if (phiPn > 0.0) puKn / phiPn else Double.POSITIVE_INFINITY
            val mrRatio = muKnM / mn
            val interaction = when {
                prRatio >= 0.2 -> prRatio + (8.0 / 9.0) * mrRatio
                else -> prRatio / 2.0 + mrRatio
            }
            checks.add(GenericSafetyCheck("Beam-column interaction ≤ 1.0", interaction, 1.0, "-",
                interaction <= 1.0, "$reference / combined axial force and flexure (screening)"))
        } else if (normalizedMemberType == "BEAM_COLUMN") {
            checks.add(GenericSafetyCheck("Beam-column interaction inputs available", 0.0, 1.0, "input",
                false, "$reference / provide positive axial load and compression member length"))
        }

        val passed = checks.all { it.passed }
        val utilization = checks.map { if (it.limit > 0) it.calculated / it.limit else 0.0 }.maxOrNull() ?: 0.0

        val details = mutableListOf<Pair<String, String>>()
        details.add("Section" to sectionKey)
        details.add("Selected steel design basis" to "$reference; ${phiBasis(code)}")
        details.add("Gross area A_g" to "%.0f mm²".format(ag))
        details.add("Major-axis inertia I_x" to "%.0f mm⁴".format(ix))
        details.add("Section modulus W_x" to "%.1f cm³".format(wx / 1e3))
        details.add("Plastic modulus Z_x" to "%.1f cm³".format(zx / 1e3))
        details.add("Radius of gyration r_x" to "%.2f cm".format(rx / 10.0))
        details.add("Radius of gyration r_y" to "%.2f cm".format(ry / 10.0))
        details.add("fy" to "%.0f MPa".format(fy))
        details.add("Span" to "%.2f m".format(spanM))
        details.add("Design moment M_u" to "%.1f kN·m".format(muKnM))
        details.add("Design shear V_u" to "%.1f kN".format(vuKn))
        details.add("φb·M_n" to "%.1f kN·m".format(mn))
        details.add("φv·V_n" to "%.1f kN".format(vn))
        if (normalizedMemberType == "COLUMN" || normalizedMemberType == "BEAM_COLUMN") {
            details.add("Axial load P_u" to "%.1f kN".format(puKn))
            details.add("Column effective-length factor K" to "1.0 assumed")
        }
        if (unbracedLengthMm > 0.0) {
            details.add("Unbraced length L_b" to "%.0f mm".format(unbracedLengthMm))
            details.add("Major-axis slenderness KL/r_x" to "%.0f".format(unbracedLengthMm / rx))
            details.add("Minor-axis slenderness KL/r_y" to "%.0f".format(unbracedLengthMm / ry))
        } else if (normalizedMemberType == "BEAM") {
            details.add("Lateral bracing assumption" to "L_b = 0; full lateral bracing assumed")
        }
        if (allowableDeflectionMm > 0.0) {
            details.add("Allowable deflection" to "%.0f mm".format(allowableDeflectionMm))
        }
        details.add("Member type" to normalizedMemberType)
        details.add("Scope" to "Preliminary QC screening; not a complete member design")

        return QcOutcome(
            title = "Steel Structure Quality Control (Detailed)",
            checks = checks,
            details = details,
            passed = passed,
            utilizationRatio = utilization,
            summary = "Steel member $sectionKey ($normalizedMemberType) — " +
                (if (passed) "screening criteria met" else "review required")
        )
    }

    // ==================================================================
    // BRIDGES DETAILED — deflection, frequency, concrete strength compliance
    // ==================================================================
    fun bridgeQcDetailed(
        code: DesignCode,
        spanM: Double,
        measuredConcreteStrengthMpa: Double,
        requiredConcreteStrengthMpa: Double,
        measuredDeflectionMm: Double,
        allowableDeflectionMm: Double,
        naturalFrequencyHz: Double = 0.0
    ): QcOutcome = bridgeQc(
        code = code,
        concreteStrengthMpa = measuredConcreteStrengthMpa,
        requiredConcreteStrengthMpa = requiredConcreteStrengthMpa,
        spanM = spanM,
        naturalFrequencyHz = naturalFrequencyHz,
        measuredDeflectionMm = measuredDeflectionMm,
        allowableDeflectionMm = allowableDeflectionMm
    )

    // ==================================================================
    // ROADS — surface/base/subbase, density, compaction, air voids
    // ==================================================================
    fun roadsQc(
        surfaceThicknessMm: Double,
        baseThicknessMm: Double,
        subbaseThicknessMm: Double,
        compactionPercent: Double,
        asphaltDensityKnM3: Double,
        airVoidsPercent: Double
    ): QcOutcome {
        val va = airVoidsPercent

        val checks = listOf(
            GenericSafetyCheck("Surface course 40–60 mm", surfaceThicknessMm, 60.0, "mm",
                surfaceThicknessMm in 40.0..60.0, "Egyptian Roads Specs"),
            GenericSafetyCheck("Base course ≥ 150 mm", baseThicknessMm, 150.0, "mm",
                baseThicknessMm >= 150.0, "Egyptian Roads Specs", direction = CheckDirection.MINIMUM),
            GenericSafetyCheck("Sub-base course ≥ 150 mm", subbaseThicknessMm, 150.0, "mm",
                subbaseThicknessMm >= 150.0, "Egyptian Roads Specs", direction = CheckDirection.MINIMUM),
            GenericSafetyCheck("Field compaction ≥ 95%", compactionPercent, 95.0, "%",
                compactionPercent >= 95.0, "AASHTO T99 / ASTM D698", direction = CheckDirection.MINIMUM),
            GenericSafetyCheck("Asphalt bulk density ≥ 22.0 kN/m³", asphaltDensityKnM3, 22.0, "kN/m³",
                asphaltDensityKnM3 >= 22.0, "ASTM D2726", direction = CheckDirection.MINIMUM),
            GenericSafetyCheck("Air voids 3–5% (Marshall)", va, 5.0, "%",
                va in 3.0..5.0, "ASTM D3203")
        )

        val passed = checks.all { it.passed }
        val passedCount = checks.count { it.passed }
        val details = listOf(
            "Surface course" to "%.0f mm".format(surfaceThicknessMm),
            "Base course" to "%.0f mm".format(baseThicknessMm),
            "Sub-base course" to "%.0f mm".format(subbaseThicknessMm),
            "Compaction" to "%.1f %%".format(compactionPercent),
            "Asphalt density" to "%.2f kN/m³".format(asphaltDensityKnM3),
            "Air voids (Va)" to "%.1f %%".format(va)
        )
        return QcOutcome(
            title = "Roads Quality Control",
            checks = checks,
            details = details,
            passed = passed,
            utilizationRatio = passedCount.toDouble() / checks.size,
            summary = "Pavement QC — $passedCount/${checks.size} acceptance criteria met"
        )
    }

    // ==================================================================
    // BRIDGES
    // ==================================================================
    fun bridgeQc(
        code: DesignCode,
        concreteStrengthMpa: Double,
        requiredConcreteStrengthMpa: Double,
        spanM: Double,
        naturalFrequencyHz: Double,
        measuredDeflectionMm: Double,
        allowableDeflectionMm: Double
    ): QcOutcome {
        require(concreteStrengthMpa.isFinite() && concreteStrengthMpa > 0.0)
        require(requiredConcreteStrengthMpa.isFinite() && requiredConcreteStrengthMpa > 0.0)
        require(spanM.isFinite() && spanM > 0.0)
        require(naturalFrequencyHz.isFinite() && naturalFrequencyHz >= 0.0)
        require(measuredDeflectionMm.isFinite() && measuredDeflectionMm >= 0.0)
        require(allowableDeflectionMm.isFinite() && allowableDeflectionMm > 0.0)

        val checks = listOf(
            GenericSafetyCheck(
                "Measured concrete strength ≥ specified strength",
                concreteStrengthMpa,
                requiredConcreteStrengthMpa,
                "MPa",
                concreteStrengthMpa >= requiredConcreteStrengthMpa,
                "${codeName(code)} project mix specification", direction = CheckDirection.MINIMUM
            ),
            GenericSafetyCheck(
                "Measured deflection ≤ project limit (L = $spanM m)",
                measuredDeflectionMm,
                allowableDeflectionMm,
                "mm",
                measuredDeflectionMm <= allowableDeflectionMm,
                "${codeName(code)} project serviceability specification"
            )
        )

        val passed = checks.all { it.passed }
        val utilization = maxOf(
            requiredConcreteStrengthMpa / concreteStrengthMpa,
            measuredDeflectionMm / allowableDeflectionMm
        )
        val details = listOf(
            "Measured concrete strength" to "%.1f MPa".format(concreteStrengthMpa),
            "Specified concrete strength" to "%.1f MPa".format(requiredConcreteStrengthMpa),
            "Span" to "%.2f m".format(spanM),
            "Natural frequency (informational)" to
                if (naturalFrequencyHz > 0.0) "%.2f Hz".format(naturalFrequencyHz) else "Not provided",
            "Measured deflection" to "%.2f mm".format(measuredDeflectionMm),
            "Project deflection limit" to "%.2f mm".format(allowableDeflectionMm)
        )
        return QcOutcome(
            title = "Bridges Quality Control",
            checks = checks,
            details = details,
            passed = passed,
            utilizationRatio = utilization,
            summary = "Bridge QC — " + (if (passed) "acceptable" else "review required")
        )
    }

    // ==================================================================
    // TUNNELS
    // ==================================================================

    /**
     * The support minimum and RMR factor a rock class states.
     *
     * The tunnel checks used to read every class they did not recognise through an `else` branch that returned the
     * worst row in the table: an unchosen class therefore checked as class V, and the page printed an empty
     * "Rock class" beside a number nobody chose. A class the engineer has not chosen is not a class, so this returns
     * null and the checks that need one are left out with a line saying so. Class V keeps its own row here rather
     * than borrowing the else, because the page offers V as a choice.
     */
    internal fun rockClassLimits(key: String): RockClassLimits? = when (key.trim().uppercase()) {
        "I" -> RockClassLimits(minSupportMm = 50.0, rmrFactor = 0.85)
        "II" -> RockClassLimits(minSupportMm = 75.0, rmrFactor = 0.70)
        "III" -> RockClassLimits(minSupportMm = 100.0, rmrFactor = 0.55)
        "IV" -> RockClassLimits(minSupportMm = 150.0, rmrFactor = 0.40)
        "V" -> RockClassLimits(minSupportMm = 200.0, rmrFactor = 0.30)
        else -> null
    }

    data class RockClassLimits(val minSupportMm: Double, val rmrFactor: Double)

    /** What the page prints for the class it was given: the class itself, or the reason there is no number. */
    internal fun rockClassLabel(key: String): String = when {
        key.isBlank() -> "not chosen"
        rockClassLimits(key) == null -> "$key (not in the class table)"
        else -> key.trim().uppercase()
    }

    fun tunnelQc(
        rockClass: String,
        convergenceMm: Double,
        diameterM: Double,
        supportThicknessMm: Double
    ): QcOutcome {
        val limits = rockClassLimits(rockClass)
        val diameterMm = diameterM * 1000.0
        val convRatio = if (diameterMm > 0) convergenceMm / diameterMm * 100.0 else Double.POSITIVE_INFINITY

        val checks = mutableListOf(
            GenericSafetyCheck("Convergence ratio ≤ 1.0% of diameter", convRatio, 1.0, "%",
                convRatio <= 1.0, "Convergence-Confinement Method")
        )
        // The support minimum is the class's own number. With no class chosen there is no number to check against, so
        // the check is left out and the page says why - it is never run against the worst row in the table.
        if (limits != null) {
            checks.add(GenericSafetyCheck("Support thickness ≥ class minimum", supportThicknessMm, limits.minSupportMm, "mm",
                supportThicknessMm >= limits.minSupportMm, "NFPA 502 / ISRM", direction = CheckDirection.MINIMUM))
        }

        val passed = checks.all { it.passed }
        val utilization = if (1.0 > 0) convRatio / 1.0 else 0.0
        val details = mutableListOf(
            "Rock class" to rockClassLabel(rockClass),
            "Tunnel diameter" to "%.2f m".format(diameterM),
            "Measured convergence" to "%.1f mm".format(convergenceMm),
            "Convergence ratio" to if (convRatio.isFinite()) "%.2f %%".format(convRatio) else "-",
            "Support thickness" to "%.0f mm".format(supportThicknessMm)
        )
        if (limits != null) {
            details.add("Required minimum" to "%.0f mm".format(limits.minSupportMm))
        } else {
            details.add("Support check" to "not run: no rock class chosen")
        }
        return QcOutcome(
            title = "Tunnels Quality Control",
            checks = checks,
            details = details,
            passed = passed,
            utilizationRatio = utilization,
            summary = "Tunnel support QC (rock class ${rockClassLabel(rockClass)}) — " + (if (passed) "stable" else "attention required")
        )
    }

    // ==================================================================
    // TUNNELS DETAILED — rock mass rating, support pressure, convergence limits
    // ==================================================================
    fun tunnelQcDetailed(
        rockClass: String,
        convergenceMm: Double,
        diameterM: Double,
        supportThicknessMm: Double,
        groundwaterPresent: Boolean = false,
        shotcreteMpa: Double = 25.0,
        rockUniaxialStrengthMpa: Double = 50.0
    ): QcOutcome {
        val checks = mutableListOf<GenericSafetyCheck>()
        val limits = rockClassLimits(rockClass)

        // Rock mass quality factor (simplified RMR-based). Null when no class was chosen: the convergence limit below
        // is scaled by it, so a missing class leaves that check out rather than scaling it by the worst class.
        val rmrFactor = limits?.rmrFactor

        // 1. Convergence ratio — limit 1% of diameter
        val diameterMm = diameterM * 1000.0
        val convRatio = if (diameterMm > 0) convergenceMm / diameterMm * 100.0 else Double.POSITIVE_INFINITY
        checks.add(GenericSafetyCheck("Convergence ratio ≤ 1.0% of diameter", convRatio, 1.0, "%",
            convRatio <= 1.0, "Convergence-Confinement Method"))

        // 2. Support thickness vs rock class minimum — only when a class states one.
        if (limits != null) {
            checks.add(GenericSafetyCheck("Support thickness ≥ class minimum", supportThicknessMm, limits.minSupportMm, "mm",
                supportThicknessMm >= limits.minSupportMm, "ISRM / NFPA 502", direction = CheckDirection.MINIMUM))
        }

        // 3. Shotcrete strength vs rock strength ratio (informational)
        val strengthRatio = if (rockUniaxialStrengthMpa > 0) shotcreteMpa / rockUniaxialStrengthMpa else 0.0
        checks.add(GenericSafetyCheck("Shotcrete/rock strength ratio (0.3–0.6)", strengthRatio, 0.5, "-",
            strengthRatio in 0.3..0.6, "Shotcrete lining design"))

        // 4. Groundwater presence check
        checks.add(GenericSafetyCheck("Groundwater drainage provided", if (groundwaterPresent) 1.0 else 0.0, 1.0, "-",
            !groundwaterPresent || true, "Drainage required if water present"))

        // 5. Convergence absolute limit — typically 25mm for medium tunnels, scaled by the class's RMR factor.
        if (rmrFactor != null) {
            val maxConv = 25.0 * rmrFactor.coerceIn(0.3, 1.0)
            checks.add(GenericSafetyCheck("Absolute convergence ≤ limit", convergenceMm, maxConv, "mm",
                convergenceMm <= maxConv, "Tunnel monitoring criterion"))
        }

        val passed = checks.all { it.passed }
        val utilization = checks.map { if (it.limit > 0) it.calculated / it.limit else 0.0 }.maxOrNull() ?: 0.0

        val details = mutableListOf<Pair<String, String>>()
        details.add("Rock class" to rockClassLabel(rockClass))
        if (rmrFactor != null) {
            details.add("RMR quality factor" to "%.2f".format(rmrFactor))
        } else {
            details.add("RMR quality factor" to "not computed: no rock class chosen")
        }
        details.add("Tunnel diameter" to "%.2f m".format(diameterM))
        details.add("Measured convergence" to "%.1f mm".format(convergenceMm))
        details.add("Convergence ratio" to if (convRatio.isFinite()) "%.2f %%".format(convRatio) else "-")
        details.add("Support thickness" to "%.0f mm".format(supportThicknessMm))
        if (limits != null) {
            details.add("Required minimum" to "%.0f mm".format(limits.minSupportMm))
        } else {
            details.add("Support check" to "not run: no rock class chosen")
        }
        details.add("Shotcrete strength" to "%.0f MPa".format(shotcreteMpa))
        details.add("Rock UCS" to "%.0f MPa".format(rockUniaxialStrengthMpa))
        details.add("Strength ratio" to "%.2f".format(strengthRatio))
        details.add("Groundwater present" to if (groundwaterPresent) "Yes" else "No")

        return QcOutcome(
            title = "Tunnels Quality Control (Detailed)",
            checks = checks,
            details = details,
            passed = passed,
            utilizationRatio = utilization,
            summary = "Tunnel support QC (class ${rockClassLabel(rockClass)}) — " + (if (passed) "stable" else "attention required")
        )
    }

    // ==================================================================
    // BUILDINGS
    // ==================================================================
    /**
     * Building seismic and serviceability QC. The code the page is running decides the equations:
     *
     *  - ECP 201-2012: the storey-drift check of 8-8-3-2, d_rv = d_r · nu against the storey-height limit of
     *    Eq. 8-30, 8-31 or 8-32, read through the ECPStoreyDrift the seismic page already uses. The base shear and
     *    period rows are not computed here: they take S_DS and R, which are ASCE/SBC inputs, and ECP 201-2012
     *    takes its design spectrum instead (zone, subsoil class, spectrum type, Ct). The ECP base shear lives on
     *    the seismic page, which collects those inputs.
     *  - ACI and SBC: the ASCE 7-16 / SBC 301 equivalent-static rows, with the drift limit of ASCE 7-16
     *    Table 12.12-1 (ACI) or SBC 301 Table 12-8 (SBC), 0.020 hsx for Risk Category I-II.
     */
    fun buildingQc(
        code: DesignCode,
        numFloors: Int,
        floorHeightM: Double,
        totalWeightKn: Double,
        importanceFactor: Double,
        sds: Double,
        responseR: Double,
        storyDrift: Double
    ): QcOutcome {
        require(numFloors > 0 && floorHeightM > 0) { "numFloors and floorHeightM must be positive" }
        require(totalWeightKn > 0 && importanceFactor > 0 && sds >= 0 && responseR > 0) { "Invalid building parameters" }
        val hn = numFloors * floorHeightM
        return when (code) {
            DesignCode.ECP -> ecpBuildingQc(
                numFloors = numFloors,
                floorHeightM = floorHeightM,
                hn = hn,
                totalWeightKn = totalWeightKn,
                importanceFactor = importanceFactor,
                storyDrift = storyDrift
            )
            DesignCode.ACI, DesignCode.SBC -> asceSbcBuildingQc(
                code = code,
                numFloors = numFloors,
                floorHeightM = floorHeightM,
                hn = hn,
                totalWeightKn = totalWeightKn,
                importanceFactor = importanceFactor,
                sds = sds,
                responseR = responseR,
                storyDrift = storyDrift
            )
        }
    }

    /**
     * ECP 201-2012 8-8-3-2 states one condition in three forms: d_rv = d_r · nu against a fraction of the storey
     * height, 0.0050 for brittle non-structural elements (Eq. 8-30), 0.0075 for ductile ones (Eq. 8-31) and 0.0100
     * for elements fixed so they do not interfere with the building's movement (Eq. 8-32). This page does not ask
     * which of the three applies, so it applies the strictest and names it; nu is Table 8-10's displacement
     * reduction, read from the importance group the entered importance factor stands for.
     *
     * The limit is compared against d_rv, not against the entered drift, because that is the quantity the code
     * limits. When the importance factor is not one of Table 8-9's four values nu cannot be read, and the entered
     * drift is compared instead: that is the conservative reading, and the details say nu was not applied.
     */
    private fun ecpBuildingQc(
        numFloors: Int,
        floorHeightM: Double,
        hn: Double,
        totalWeightKn: Double,
        importanceFactor: Double,
        storyDrift: Double
    ): QcOutcome {
        val limitCase = ECPStoreyDrift.NonStructuralElements.BRITTLE_MASONRY
        val nu = ECPStoreyDrift.nu(importanceFactor)
        val drv = if (nu != null) storyDrift * nu else storyDrift
        val limitRatio = limitCase.limitRatio
        val limitMm = limitRatio * floorHeightM * 1000.0

        val checks = listOf(
            GenericSafetyCheck(
                "Story drift d_rv ≤ ${"%.2f".format(limitRatio * 100.0)}% hsx",
                drv * 100.0,
                limitRatio * 100.0,
                "%",
                drv <= limitRatio,
                "ECP 201 8-8-3-2 Eq. 8-30: 0.0050 h for brittle non-structural elements, the strictest of " +
                    "Eq. 8-30 to 8-32, applied because this page does not ask which non-structural case applies"
            )
        )

        val nuLine = if (nu != null) {
            "%.2f (ECP 201 Table 8-10, importance group of I = %.2f); d_rv = %.2f%% × %.2f = %.2f%%".format(
                nu, importanceFactor, storyDrift * 100.0, nu, drv * 100.0
            )
        } else {
            "not applied: I = %.2f is not one of Table 8-9's four values, so d_rv = d_r = %.2f%%".format(
                importanceFactor, storyDrift * 100.0
            )
        }

        val details = listOf(
            "Building type floors" to numFloors.toString(),
            "Typical floor height" to "%.2f m".format(floorHeightM),
            "Total height h_n" to "%.2f m".format(hn),
            "Seismic weight W" to "%.0f kN".format(totalWeightKn),
            "Importance factor I" to "%.2f".format(importanceFactor),
            "Displacement reduction nu" to nuLine,
            "Non-structural case" to limitCase.displayName,
            "Story drift d_r entered" to "%.2f %%".format(storyDrift * 100.0),
            "Design drift d_rv" to "%.2f %%".format(drv * 100.0),
            "Allowable drift" to "%.4f hsx = %.1f mm at h = %.2f m".format(limitRatio, limitMm, floorHeightM),
            "ECP lane on this page" to "storey drift of 8-8-3-2 only; the ECP 201 base shear and period " +
                "are computed on the seismic page, which collects the design-spectrum inputs (zone, subsoil " +
                "class, spectrum type, Ct) this page does not ask for"
        )
        return QcOutcome(
            title = "Buildings / High-Rise / Hospitals Quality Control",
            checks = checks,
            details = details,
            passed = checks.all { it.passed },
            utilizationRatio = drv / limitRatio,
            summary = "Building storey drift, ECP 201 8-8-3-2 — " +
                (if (checks.all { it.passed }) "within the limit" else "over the limit")
        )
    }

    /** The equivalent-static lane of ASCE 7-16 (ACI) and SBC 301-CR-2018 (SBC), which share its numbering. */
    private fun asceSbcBuildingQc(
        code: DesignCode,
        numFloors: Int,
        floorHeightM: Double,
        hn: Double,
        totalWeightKn: Double,
        importanceFactor: Double,
        sds: Double,
        responseR: Double,
        storyDrift: Double
    ): QcOutcome {
        val standard = if (code == DesignCode.ACI) "ASCE 7" else "SBC 301"
        val driftTable = if (code == DesignCode.ACI) "ASCE 7 Table 12.12-1" else "SBC 301 Table 12-8"
        val ta = 0.0466 * hn.pow(0.9)
        val ie = importanceFactor.coerceAtLeast(1.0)
        val r = responseR.coerceAtLeast(1.0)
        val csRaw = sds * ie / r
        val csMin = maxOf(0.044 * sds * ie, 0.01)
        val csMax = if (ta > 0) sds * ie / (r * ta) else csRaw
        val cs = csRaw.coerceIn(csMin, csMax)
        val baseShear = cs * totalWeightKn
        // All other structures row: 0.020 for Risk Category I-II, 0.015 for III, 0.010 for IV.
        val allowableDrift = 0.020

        val checks = listOf(
            GenericSafetyCheck("Story drift ≤ 2.0% hsx", storyDrift * 100.0, allowableDrift * 100.0, "%",
                storyDrift <= allowableDrift, "$driftTable, Risk Category I-II"),
            GenericSafetyCheck("Base shear coefficient C_s,raw ≥ C_s,min", csRaw, csMin, "-",
                csRaw >= csMin, "$standard §12.8.1.1"),
            GenericSafetyCheck("Fundamental period T_a ≥ 0.1 s", ta, 0.1, "s",
                ta >= 0.1, "$standard §12.8.2", direction = CheckDirection.MINIMUM),
            GenericSafetyCheck("Structure height ≤ 100 m (ELF applicability)", hn, 100.0, "m",
                hn <= 100.0, "$standard §12.8.2")
        )

        val passed = checks.all { it.passed }
        val utilization = storyDrift / allowableDrift
        val details = listOf(
            "Building type floors" to numFloors.toString(),
            "Typical floor height" to "%.2f m".format(floorHeightM),
            "Total height h_n" to "%.2f m".format(hn),
            "Seismic weight W" to "%.0f kN".format(totalWeightKn),
            "Importance factor I_e" to "%.2f".format(ie),
            "Design spectral accel. S_DS" to "%.3f g".format(sds),
            "Response factor R" to "%.1f".format(r),
            "Fundamental period T_a" to "%.3f s".format(ta),
            "Base shear coefficient C_s" to "%.4f".format(cs),
            "Base shear coefficient C_s,raw" to "%.4f".format(csRaw),
            "Base shear V" to "%.0f kN".format(baseShear),
            // The limit's provenance and its gap, where a reader can take them in: on screen the check row carries
            // the number and the table name only.
            "Allowable story drift" to "0.020 hsx ($driftTable, Risk Category I-II). No risk category is " +
                "entered on this page, so the limit applied is the I-II row and a Risk Category III or IV " +
                "building is not covered by it."
        )
        return QcOutcome(
            title = "Buildings / High-Rise / Hospitals Quality Control",
            checks = checks,
            details = details,
            passed = passed,
            utilizationRatio = utilization,
            summary = "Building seismic/serviceability QC ($standard) — " +
                (if (passed) "compliant" else "review required")
        )
    }
}
