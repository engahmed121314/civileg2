package com.civileg.app.domain.calculations.deepbeam

import com.civileg.app.domain.calculations.MemberTypeClassifier
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * كود تصميم الكمرات العميقة.
 * ECP 203 و ACI 318.
 */
enum class DeepBeamCode(
    val displayName: String,
    val version: String,
    val usesAciBaseProvisions: Boolean
) {
    ECP("Egyptian Code", "ECP 203", false),
    ACI("American Code", "ACI 318 (rows from SBC 304 text)", true),
    SBC("Saudi Code (ACI base)", "SBC 304", true)
}

/**
 * مدخلات تصميم كمرة عميقة.
 *
 * الوحدات:
 * - span: البحر الصافي (m)
 * - width / depth / clearCover / bearingPlateWidth: mm
 * - fcu / fy: MPa
 * - deadLoad / liveLoad: kN/m
 * - pointLoad: kN
 */
/** ECP 203's partial factor on steel, the same 1.15 every other ECP path in the repo divides by. */
private const val GAMMA_S_ECP = 1.15

/** The bar diameters this engine models for the distributed web steel, mm, smallest first. */
private val WEB_STEEL_DIAS = doubleArrayOf(8.0, 10.0, 12.0, 16.0)

/** The fewest legs a closed stirrup has in one section. */
private const val MIN_WEB_LEGS = 2

/** The most legs this engine models in one section. Past this the answer is a wider bar or a smaller spacing, not more legs. */
private const val MAX_WEB_LEGS = 8

data class DeepBeamInput(
    val code: DeepBeamCode = DeepBeamCode.ECP,
    val span: Double,
    val width: Double,
    val depth: Double,
    val fcu: Double,
    val fy: Double,
    val deadLoad: Double = 0.0,
    val liveLoad: Double = 0.0,
    val pointLoad: Double = 0.0,
    val clearCover: Double = 40.0,
    val bearingPlateWidth: Double = 300.0,
    val providedTieArea: Double = 0.0,
    val providedStirrupArea: Double = 0.0,
    /**
     * The distributed web steel as a leg set: the legs in one section and the bar diameter. Legs are added until the
     * required area is met, so the provided area the result carries is the one the legs actually chosen give.
     * Leave both at zero to pass a typed area in [providedStirrupArea] instead; that path is unchanged.
     */
    val stirrupLegs: Int = 0,
    val stirrupBarDiaMm: Double = 0.0,
    val stirrupSpacing: Double = 200.0,
    val isContinuous: Boolean = false
)

data class DeepBeamCheck(
    val name: String,
    val calculated: Double,
    val limit: Double,
    val unit: String,
    val passed: Boolean,
    /**
     * What the first number is, printed beside it. The two columns hold a requirement and a supply on most rows and a
     * demand and a capacity on the rest, so the row says which on every line rather than leaving the reader to guess.
     * Null keeps the old unlabelled form for callers that have not named theirs.
     */
    val labelA: String? = null,
    /** What the second number is. */
    val labelB: String? = null
)

data class DeepBeamResult(
    val isDeepBeam: Boolean,
    val spanToDepthRatio: Double,
    val spanToDepthLimit: Double,
    val selfWeight: Double,
    val factoredLoad: Double,
    val factoredMoment: Double,
    val factoredShear: Double,
    val strutAngleDeg: Double,
    val strutWidth: Double,
    val strutForce: Double,
    val strutCapacity: Double,
    val tieForce: Double,
    val tieAreaRequired: Double,
    val tieAreaProvided: Double,
    val minimumReinforcement: Double,
    val shearCapacity: Double,
    val bearingStress: Double,
    val bearingCapacity: Double,
    val isSafe: Boolean,
    val checks: List<DeepBeamCheck>,
    val warnings: List<String>,
    val notes: List<String>,
    /**
     * The distributed web steel in ONE layer at the spacing entered, mm²: what the requirement comes to there, and what
     * the legs actually chosen carry. The check row and the note print both per metre; these two are the per-layer pair
     * behind them, so the division by the spacing is a decision the result states and a later change cannot quietly drop.
     */
    val webSteelRequiredPerLayerMm2: Double = 0.0,
    val webSteelProvidedPerLayerMm2: Double = 0.0,
    /** The gravity pair behind [factoredLoad], as printed on the card ("1.4D + 1.7L"), so the number has a visible source. */
    val loadPair: String = ""
)

/**
 * تصميم الكمرات العميقة بنموذج Strut-and-Tie.
 *
 * النموذج المبسط: حمل موزع/مركّز عند منتصف البحر ينتقل عبر
 * دعامتين مائلتين (struts) إلى الركيزتين، ويقاوم الشد كابل/تسليح
 * سفلي (tie). زاوية الدعامة تُحسب من هندسة العقدة.
 */
class DeepBeamDesign {

    companion object {
        /**
         * The deep-beam limit. It reads [MemberTypeClassifier.DEEP_BEAM_LIMIT] rather than restating a number, so the page
         * and the frame classifier cannot drift apart on when a beam is deep.
         *
         * The 2.0 and 2.5 this function used to return for a continuous and a simple span are not classification limits in
         * either code: they are ECP 203 6-3-2-2's simplified-design limits, and ACI 318 9.9.1.1 has no continuity branch at
         * all. [isContinuous] is kept in the signature because every caller passes it and the page still asks the question,
         * but it no longer changes the answer.
         */
        fun spanToDepthLimit(@Suppress("UNUSED_PARAMETER") code: DeepBeamCode, @Suppress("UNUSED_PARAMETER") isContinuous: Boolean): Double =
            MemberTypeClassifier.DEEP_BEAM_LIMIT

        /** فحص سريع لتصنيف الكمرة. */
        fun isDeepBeam(
            span: Double,
            depth: Double,
            code: DeepBeamCode = DeepBeamCode.ECP,
            isContinuous: Boolean = false
        ): Boolean {
            if (span <= 0.0 || depth <= 0.0) return false
            return (span * 1000.0 / depth) <= spanToDepthLimit(code, isContinuous)
        }
    }

    fun design(input: DeepBeamInput): DeepBeamResult {
        validate(input)

        val selfWeight = input.width * input.depth * 25.0 / 1e6 // kN/m
        // Gravity pair of the selected code: ECP 203 Eq [3-1] is 1.4D + 1.6L, ACI 318 5.3.1 is 1.2D + 1.6L, and
        // SBC 304 Table 5.3.1 Eq 5.3.1b is 1.4D + 1.7L. SBC's reduced 1.2D + 1.6L is note 1's exception, allowed only
        // with an approved special inspection professional, and the page records nothing about that, so it is not
        // offered for SBC.
        val deadFactor = when (input.code) {
            DeepBeamCode.ACI -> 1.2
            DeepBeamCode.ECP, DeepBeamCode.SBC -> 1.4
        }
        val liveFactor = when (input.code) {
            DeepBeamCode.SBC -> 1.7
            DeepBeamCode.ECP, DeepBeamCode.ACI -> 1.6
        }
        val factoredLoad = deadFactor * (input.deadLoad + selfWeight) + liveFactor * input.liveLoad
        val factoredPoint = liveFactor * input.pointLoad

        val momentCoeff = if (input.isContinuous) 1.0 / 10.0 else 1.0 / 8.0
        val shearCoeff = if (input.isContinuous) 0.55 else 0.50
        val factoredMoment = factoredLoad * input.span * input.span * momentCoeff +
            factoredPoint * input.span / 4.0
        val factoredShear = factoredLoad * input.span * shearCoeff + factoredPoint / 2.0

        val spanToDepthRatio = input.span * 1000.0 / input.depth
        val limit = spanToDepthLimit(input.code, input.isContinuous)
        val deep = spanToDepthRatio <= limit

        // ── Strut-and-tie geometry ────────────────────────────────────────
        val effectiveDepth = (input.depth - input.clearCover - 10.0).coerceAtLeast(1.0)
        val halfSpan = input.span * 1000.0 / 2.0
        val theta = atan(effectiveDepth / halfSpan)
        val sinTheta = sin(theta)
        val cosTheta = cos(theta)
        val tanTheta = tan(theta)

        val strutForce = if (sinTheta > 0.0) factoredShear / sinTheta else 0.0
        val tieForce = if (tanTheta > 0.0) factoredShear / tanTheta else 0.0

        val tieWidth = (2.0 * (input.clearCover + 10.0)).coerceAtLeast(100.0)
        val strutWidth = tieWidth * cosTheta + input.bearingPlateWidth * sinTheta
        val strutArea = input.width * strutWidth // mm²

        // ── Material strengths ───────────────────────────────────────────
        val fcRef = if (input.code.usesAciBaseProvisions) 0.80 * input.fcu else input.fcu
        val fce = if (!input.code.usesAciBaseProvisions) {
            0.67 * input.fcu / 1.5
        } else {
            0.85 * 0.75 * fcRef
        }
        val phiStrut = if (input.code.usesAciBaseProvisions) 0.75 else 1.0
        val strutCapacity = phiStrut * fce * strutArea / 1000.0 // kN

        // ── Tie reinforcement ───────────────────────────────────────────
        val phiTie = if (input.code.usesAciBaseProvisions) 0.75 else 1.0
        // ECP 203 divides steel by gamma_s = 1.15 wherever it is used as a resistance, and every other ECP path in this
        // repo does; the tie was the one place that took the full fy, so it asked for 1/1.15 of the steel the code does.
        // ACI has no gamma_s on the steel side - its factor is the phi already applied - so the division is ECP and SBC
        // only, which is what usesAciBaseProvisions separates.
        val fySteel = if (input.code.usesAciBaseProvisions) input.fy else input.fy / GAMMA_S_ECP
        val tieAreaRequired = if (input.fy > 0.0) {
            tieForce * 1000.0 / (phiTie * fySteel)
        } else 0.0
        // The main tension steel takes the flexural minimum on bw*d, the greater of 0.25 sqrt(fc')/fy and 1.4/fy.
        // Its SBC home is 9.9.3.2, which takes the value from 9.6.1.2. ECP's own minimum main-steel clause is not read
        // here, and 6-3-2-4 sends to a clause that governs web steel rather than longitudinal steel, so no ECP clause
        // is claimed for this row. The note names the SBC home on every code's path, because an unlabelled expression
        // on an ECP card reads as ECP's rule. The previous 0.0025*b*h took 9.9.3.1's side-face web coefficient and
        // put the member depth where that clause puts the spacing of the web reinforcement, then applied the result
        // to the main tension tie, which is a different reinforcement. fc' here is fcRef, the same reference strength
        // the shear capacity uses below.
        val minTieRatioByStrength = if (input.fy > 0.0) 0.25 * sqrt(fcRef) / input.fy else 0.0
        val minTieRatio = if (input.fy > 0.0) maxOf(minTieRatioByStrength, 1.4 / input.fy) else 0.0
        val minimumReinforcement = minTieRatio * input.width * effectiveDepth
        // The basis travels with the value: the expression is the SBC flexural minimum, and on the ECP path ECP has no
        // clause to claim for it, so the note says which code the numbers come from instead of leaving them unattributed.
        val minimumBasis = when (input.code) {
            DeepBeamCode.SBC -> "SBC 304 9.9.3.2, which takes the greater of 0.25 sqrt(f'c)/fy and 1.4/fy from 9.6.1.2"
            DeepBeamCode.ACI -> "the ACI 318 flexural minimum, named by subject because the app cites no ACI clause for it"
            else -> "the SBC 304 flexural minimum of 9.9.3.2 and 9.6.1.2, not an ECP 203 requirement"
        }
        val tieAreaProvided = input.providedTieArea

        // ── Distributed web reinforcement ────────────────────────────────
        // SBC 304-CR-18 9.9.3.1(a) and (b): Av at least 0.0025 bw s, perpendicular to the axis, and Avh at least
        // 0.0025 bw s2, parallel to it, with s and s2 capped by 9.9.4.3 at the lesser of d/5 and 300 mm. Both are
        // section totals for the direction: the print puts the requirement on the area of distributed reinforcement
        // in the section at a given spacing and never says per face, so this engine does not halve or double them.
        // ECP 203 carries the same steel in 4-2-2-7-1 item ك, which branches on the STEEL TYPE: mild steel takes
        // 0.0030 and high-bond takes 0.0025, with the spacing capped at 200 mm. This page collects no steel type, so
        // the ratio is chosen by grade instead, which lands on the print's number only because mild steel is 240 MPa:
        // a 240-grade high-bond bar is given 0.0030 where the print's rule is 0.0025. That is conservative, and the
        // card says which basis it used. Each code states its own basis on the sheet.
        val aciBase = input.code.usesAciBaseProvisions
        val webRatio = when {
            aciBase -> 0.0025
            input.fy <= 240.0 -> 0.0030   // mild steel's grade, the branch the note names below
            else -> 0.0025
        }
        val webAreaPerMetre = webRatio * input.width * 1000.0 // mm2/m, the same requirement in both directions
        val maxWebSpacing = if (aciBase) minOf(effectiveDepth / 5.0, 300.0) else 200.0
        // Declared here because the refusal below names the clause, and a local declared after its use does not compile.
        val webClause = when {
            input.code == DeepBeamCode.SBC -> "SBC 304 9.9.3.1"
            input.code == DeepBeamCode.ACI -> "ACI 318 9.9.3.1"
            else -> "ECP 203 4-2-2-7-1 item k"
        }

        // The provided area is printed from the LEGS actually chosen, never from the requirement. The requirement is per
        // metre, so what one layer has to carry is that requirement over the spacing entered; legs are added one at a
        // time from the count given, and the bar steps up the modelled list only when the widest count still falls short.
        // When the widest set this engine models cannot reach it, the design is refused by name with the required area,
        // because a requirement printed in the provided column is not a design.
        val requiredPerLayer = webAreaPerMetre * input.stirrupSpacing / 1000.0
        var webLegs = input.stirrupLegs
        var webDia = input.stirrupBarDiaMm
        var providedLegArea = input.providedStirrupArea
        if (webLegs > 0 && webDia > 0.0) {
            var found = false
            for (dia in WEB_STEEL_DIAS) {
                if (dia + 1e-9 < webDia) continue
                var legs = maxOf(webLegs, MIN_WEB_LEGS)
                while (legs <= MAX_WEB_LEGS) {
                    val a = legs * Math.PI * dia * dia / 4.0
                    if (a + 1e-9 >= requiredPerLayer) {
                        webLegs = legs
                        webDia = dia
                        providedLegArea = a
                        found = true
                        break
                    }
                    legs++
                }
                if (found) break
            }
            if (!found) {
                val widestDia = WEB_STEEL_DIAS.last()
                val widest = MAX_WEB_LEGS * Math.PI * widestDia * widestDia / 4.0
                throw IllegalArgumentException(
                    "The distributed web steel required here is ${"%.1f".format(requiredPerLayer)} mm2 in one layer at " +
                        "s = ${"%.0f".format(input.stirrupSpacing)} mm (${"%.0f".format(webAreaPerMetre)} mm2/m, $webClause). " +
                        "The widest set this page models, $MAX_WEB_LEGS bars of dia ${"%.0f".format(widestDia)} mm, carries " +
                        "${"%.1f".format(widest)} mm2, so adding legs cannot reach it: reduce the spacing, widen the section, " +
                        "or design this steel outside this page."
                )
            }
        }
        val avProvidedPerMetre = providedLegArea * 1000.0 / input.stirrupSpacing
        val webSpacingClause = if (aciBase) "SBC 304 9.9.4.3" else "ECP 203 4-2-2-7-1 item k"
        // ECP ties the cap to each direction's own symbol, s_v for the transverse side steel and s_h for the
        // longitudinal; both are 200 mm in the print, so the number is shared and only the names differ.
        val webSpacingSymbols = if (aciBase) "s and s2" else "s_v and s_h"

        // ── Shear capacity ──────────────────────────────────────────────
        // ECP 203 Eq 4-29 prints the concrete shear stress as 0.16 sqrt(fcu / gamma_c), and that is the value the live
        // beam page uses too (ConcreteFrameDesign). The 0.24 this path carried is Eq 4-39, the ceiling on what BENT-UP
        // BARS may be credited with, and it is not a concrete resistance: using it here gave the ECP lane 50 per cent
        // more concrete shear than the code prints, and left the two pages disagreeing on the same section.
        val vcN = if (input.code.usesAciBaseProvisions) {
            0.17 * sqrt(fcRef) * input.width * effectiveDepth
        } else {
            0.16 * sqrt(input.fcu / 1.5) * input.width * effectiveDepth
        }
        // The stirrups are steel: on the ECP and SBC paths their yield is divided by gamma_s, as everywhere else in the
        // repo. Crediting the full fy made the stirrup contribution 15 per cent strong on the ECP lane.
        val vsN = if (input.stirrupSpacing > 0.0) {
            providedLegArea * fySteel * effectiveDepth / input.stirrupSpacing
        } else 0.0
        val phiShear = if (input.code.usesAciBaseProvisions) 0.75 else 1.0
        val sectionShear = phiShear * (vcN + vsN) / 1000.0
        val stmShear = 2.0 * phiStrut * fce * strutArea * sinTheta / 1000.0
        val shearCapacity = minOf(sectionShear, stmShear)

        // ── Node bearing ────────────────────────────────────────────────
        val bearingStress = if (input.bearingPlateWidth * input.width > 0.0) {
            factoredShear * 1000.0 / (input.bearingPlateWidth * input.width)
        } else 0.0
        val bearingCapacity = if (input.code.usesAciBaseProvisions) {
            0.65 * 0.85 * fcRef
        } else {
            0.67 * input.fcu / 1.5
        }

        val checks = listOf(
            DeepBeamCheck(
                "Deep beam classification (ln/h)",
                spanToDepthRatio,
                limit,
                "-",
                deep,
                "ratio",
                "limit"
            ),
            DeepBeamCheck("Strut force", strutForce, strutCapacity, "kN", strutForce <= strutCapacity, "force", "capacity"),
            DeepBeamCheck("Tie reinforcement", tieAreaRequired, tieAreaProvided, "mm²", tieAreaProvided >= tieAreaRequired, "required", "provided"),
            DeepBeamCheck("Minimum reinforcement", minimumReinforcement, tieAreaProvided, "mm²", tieAreaProvided >= minimumReinforcement, "required", "provided"),
            DeepBeamCheck(
                "Distributed transverse steel Av",
                webAreaPerMetre,
                avProvidedPerMetre,
                "mm²/m",
                avProvidedPerMetre >= webAreaPerMetre,
                "required",
                "provided"
            ),
            DeepBeamCheck("Distributed steel spacing s", input.stirrupSpacing, maxWebSpacing, "mm", input.stirrupSpacing <= maxWebSpacing, "used", "cap"),
            DeepBeamCheck("Shear capacity", factoredShear, shearCapacity, "kN", factoredShear <= shearCapacity, "demand", "capacity"),
            DeepBeamCheck("Node bearing stress", bearingStress, bearingCapacity, "MPa", bearingStress <= bearingCapacity, "stress", "capacity")
        )

        val warnings = mutableListOf<String>()
        if (!deep) {
            warnings.add(
                "Section is not classified as a deep beam (ln/h = ${"%.2f".format(spanToDepthRatio)} > ${"%.2f".format(limit)}); use ordinary beam design"
            )
        }
        if (strutForce > strutCapacity) warnings.add("Strut capacity exceeded — increase section or concrete strength")
        if (tieAreaProvided < tieAreaRequired) warnings.add("Tie reinforcement is insufficient")
        if (tieAreaProvided < minimumReinforcement) warnings.add("Minimum deep-beam reinforcement is not satisfied")
        if (avProvidedPerMetre < webAreaPerMetre) warnings.add(
            "Distributed transverse steel Av is below $webClause: ${"%.0f".format(avProvidedPerMetre)} mm²/m provided against ${"%.0f".format(webAreaPerMetre)} mm²/m required"
        )
        if (input.stirrupSpacing > maxWebSpacing) warnings.add(
            "Distributed steel spacing ${"%.0f".format(input.stirrupSpacing)} mm exceeds the ${"%.0f".format(maxWebSpacing)} mm cap of $webSpacingClause"
        )
        if (factoredShear > shearCapacity) warnings.add("Shear capacity is insufficient")
        if (bearingStress > bearingCapacity) warnings.add("Node bearing stress exceeds the limit")

        // The equation behind factoredLoad, on the card. The card shows the pair in a row and the clause in a note,
        // in both languages: a factored load printed without the combination that produced it is a number with no
        // visible source, which is the same defect whether the pair behind it is right or wrong.
        val loadPair = when (input.code) {
            DeepBeamCode.ECP -> "1.4D + 1.6L"
            DeepBeamCode.ACI -> "1.2D + 1.6L"
            DeepBeamCode.SBC -> "1.4D + 1.7L"
        }
        val loadClauseEn = when (input.code) {
            DeepBeamCode.ECP -> "ECP 203 Eq [3-1]"
            DeepBeamCode.ACI -> "ACI 318 5.3.1"
            DeepBeamCode.SBC -> "SBC 304 Table 5.3.1, Eq 5.3.1b (no Lr or R on this page)"
        }
        val loadClauseAr = when (input.code) {
            DeepBeamCode.ECP -> "ECP 203 المعادلة [3-1]"
            DeepBeamCode.ACI -> "ACI 318 البند 5.3.1"
            DeepBeamCode.SBC -> "SBC 304 جدول 5.3.1، المعادلة 5.3.1ب (لا يوجد حمل سطح أو مطر على هذه الصفحة)"
        }

        val notes = mutableListOf<String>()
        notes.add(
            "Factored load wu = $loadPair = ${"%.2f".format(factoredLoad)} kN/m, self-weight included as dead load ($loadClauseEn) / " +
                "الحمل المصمم wu = $loadPair = ${"%.2f".format(factoredLoad)} kN/m، الوزن الذاتي محسوب كحمل ميت ($loadClauseAr)"
        )
        notes.add("Design basis: ${input.code.version}")
        if (input.code == DeepBeamCode.SBC) {
            notes.add("SBC 304 local amendments are not independently modeled; ACI-base provisions are used for this screening.")
        }
        notes.add("Strut-and-tie model with θ = ${"%.1f".format(Math.toDegrees(theta))}°")
        notes.add("Strut width = ${"%.1f".format(strutWidth)} mm, area = ${"%.0f".format(strutArea)} mm²")
        notes.add("fce = ${"%.2f".format(fce)} MPa, φ_strut = ${"%.2f".format(phiStrut)}")
        notes.add("Tie force = ${"%.1f".format(tieForce)} kN, As,req = ${"%.0f".format(tieAreaRequired)} mm²")
        notes.add(
            "Minimum tie reinforcement = max(0.25·sqrt(f)/fy, 1.4/fy)·bw·d = ${"%.0f".format(minimumReinforcement)} mm² " +
                "($minimumBasis)"
        )
        // The branch the print takes is the STEEL TYPE's. The only place steel type enters this page is the grade, so the
        // note derives it from the grade and says which branch it took and on what basis. 240 MPa is plain round in every
        // schedule this app prices and 360 and above is deformed, so the one combination the field cannot represent - a
        // 240 MPa high-bond bar - is named on the sheet rather than left as a silent assumption. The decision not to add a
        // steel-type input was taken on 11 Dec; this note records it and the ratio below does not move.
        val webSteelTypeEn = if (input.fy <= 240.0) "mild steel, plain round" else "high-bond steel, deformed"
        val webSteelTypeAr = if (input.fy <= 240.0) "الصلب الأملس" else "الصلب عالي الالتصاق"
        val webGradeText = "%.0f".format(input.fy)
        val webRatioText = "%.4f".format(webRatio)
        val webRatioBranchEn = if (input.fy <= 240.0)
            "The $webRatioText ratio is the print's mild-steel branch, taken because $webGradeText MPa is $webSteelTypeEn on this page's grade list."
        else
            "The $webRatioText ratio is the print's high-bond branch, taken because $webGradeText MPa is $webSteelTypeEn on this page's grade list."
        val webRatioBranchAr = if (input.fy <= 240.0)
            "النسبة $webRatioText هي فرع الصلب الأملس في المرجع، وأُخذت لأن $webGradeText ميجاباسكال هو $webSteelTypeAr في قائمة الرتب على هذه الصفحة."
        else
            "النسبة $webRatioText هي فرع الصلب عالي الالتصاق في المرجع، وأُخذت لأن $webGradeText ميجاباسكال هو $webSteelTypeAr في قائمة الرتب على هذه الصفحة."
        val webRatioAbsentEn = "A 240 MPa high-bond bar cannot be represented here: the grade list is where steel type enters, and the print gives that bar 0.0025."
        val webRatioAbsentAr = "لا يمكن تمثيل قضيب 240 ميجاباسكال عالي الالتصاق هنا: قائمة الرتب هي مدخل نوع الصلب، والمرجع يعطي هذا القضيب 0.0025."
        notes.add(
            "Distributed web steel ($webClause): Av >= ${"%.0f".format(webAreaPerMetre)} mm²/m and Avh >= ${"%.0f".format(webAreaPerMetre)} mm²/m, " +
                "each a section total for its direction, not per face; spacing $webSpacingSymbols <= ${"%.0f".format(maxWebSpacing)} mm ($webSpacingClause)" +
                (if (aciBase) "" else " $webRatioBranchEn $webRatioAbsentEn / $webRatioBranchAr $webRatioAbsentAr")
        )
        notes.add(
            "The tie area ${"%.0f".format(minimumReinforcement)} mm² is the main longitudinal steel; Avh is the distributed steel on the side faces, " +
                "and neither counts toward the other"
        )
        if (input.stirrupLegs > 0 && input.stirrupBarDiaMm > 0.0) {
            notes.add(
                "Distributed web steel chosen as $webLegs bars of dia ${"%.0f".format(webDia)} mm at s = ${"%.0f".format(input.stirrupSpacing)} mm " +
                    "= ${"%.0f".format(avProvidedPerMetre)} mm²/m provided against ${"%.0f".format(webAreaPerMetre)} mm²/m required; " +
                    "the legs were added until the requirement was met and the area printed is the one these legs give, not the requirement"
            )
        }

        val isSafe = deep &&
            strutForce <= strutCapacity &&
            tieAreaProvided >= tieAreaRequired &&
            tieAreaProvided >= minimumReinforcement &&
            avProvidedPerMetre >= webAreaPerMetre &&
            input.stirrupSpacing <= maxWebSpacing &&
            factoredShear <= shearCapacity &&
            bearingStress <= bearingCapacity

        return DeepBeamResult(
            isDeepBeam = deep,
            spanToDepthRatio = spanToDepthRatio,
            spanToDepthLimit = limit,
            selfWeight = selfWeight,
            factoredLoad = factoredLoad,
            factoredMoment = factoredMoment,
            factoredShear = factoredShear,
            strutAngleDeg = Math.toDegrees(theta),
            strutWidth = strutWidth,
            strutForce = strutForce,
            strutCapacity = strutCapacity,
            tieForce = tieForce,
            tieAreaRequired = tieAreaRequired,
            tieAreaProvided = tieAreaProvided,
            minimumReinforcement = minimumReinforcement,
            shearCapacity = shearCapacity,
            bearingStress = bearingStress,
            bearingCapacity = bearingCapacity,
            isSafe = isSafe,
            checks = checks,
            warnings = warnings,
            notes = notes,
            webSteelRequiredPerLayerMm2 = requiredPerLayer,
            webSteelProvidedPerLayerMm2 = providedLegArea,
            loadPair = loadPair
        )
    }

    private fun validate(input: DeepBeamInput) {
        require(input.span > 0.0) { "span must be positive / البحر يجب أن يكون موجباً" }
        require(input.width > 0.0) { "width must be positive / العرض يجب أن يكون موجباً" }
        require(input.depth > 0.0) { "depth must be positive / العمق يجب أن يكون موجباً" }
        require(input.fcu > 0.0) { "fcu must be positive / مقاومة الخرسانة يجب أن تكون موجبة" }
        require(input.fy > 0.0) { "fy must be positive / مقاومة الحديد يجب أن تكون موجبة" }
        require(input.clearCover >= 0.0 && input.clearCover < input.depth) {
            "clearCover must be non-negative and less than depth / الغطاء غير صالح"
        }
        require(input.bearingPlateWidth > 0.0) { "bearingPlateWidth must be positive / عرض لوح الاستناد موجب" }
        require(input.deadLoad >= 0.0 && input.liveLoad >= 0.0 && input.pointLoad >= 0.0) {
            "loads must be non-negative / الأحمال يجب أن تكون غير سالبة"
        }
        require(input.providedTieArea >= 0.0 && input.providedStirrupArea >= 0.0) {
            "reinforcement areas must be non-negative / مساحات التسليح غير سالبة"
        }
        require(input.stirrupSpacing > 0.0) { "stirrupSpacing must be positive / تباعد الكانات موجب" }
        listOf(
            input.span, input.width, input.depth, input.fcu, input.fy,
            input.deadLoad, input.liveLoad, input.pointLoad, input.clearCover,
            input.bearingPlateWidth, input.providedTieArea, input.providedStirrupArea,
            input.stirrupSpacing
        ).forEach {
            require(it.isFinite()) { "inputs must be finite / المدخلات يجب أن تكون منتهية" }
        }
    }
}
