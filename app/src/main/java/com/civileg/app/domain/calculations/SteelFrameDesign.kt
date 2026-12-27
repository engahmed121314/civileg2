// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.utils.LocaleHelper
import com.civileg.app.domain.entities.*
import com.civileg.app.utils.SteelTables
import com.civileg.app.domain.calculations.InputGuard
import kotlin.math.*

/**
 * تصميم العناصر المعدنية في الإطار - اختيار القطاع الأمثل من المكتبة
 * يدعم ECP 205, AISC 360-16, SBC 306
 */
object SteelFrameDesign {

    const val AUTO_SECTION = "Auto"

    /**
     * AISC 360-16 H1-1b: above 0.2 phi Pn a member is designed as a beam-column, and this page has no beam-column route.
     * A steel member carrying more than this is refused rather than designed as a beam.
     */
    const val BEAM_COLUMN_AXIAL_RATIO = 0.2

    fun isAutoSection(name: String?): Boolean {
        val trimmed = name?.trim().orEmpty()
        return trimmed.isEmpty() ||
            trimmed.equals(AUTO_SECTION, ignoreCase = true) ||
            trimmed.equals("تلقائي", ignoreCase = true)
    }

    /**
     * تصميم جميع الأعضاء المعدنية في الإطار
     */
    fun designAllSteelMembers(
        members: List<FrameMember>,
        memberForces: List<MemberEndForces>,
        memberDiagrams: List<MemberDiagram>,
        code: DesignCode,
        steelFy: Double = 355.0,
        envelopes: List<MemberForceEnvelope> = emptyList()
    ): List<SteelMemberDesignResult> {
        InputGuard.atLeastOne("members" to members.size.toDouble())
        InputGuard.inRange("steelFy", steelFy, 200.0, 700.0)
        return members.filter { it.materialType == FrameMaterialType.Steel }.map { member ->
            val forces = memberForces.find { it.memberId == member.id }
            val diagram = memberDiagrams.find { it.memberId == member.id }
            designSingleMember(member, forces, diagram, code, steelFy, envelopes.find { it.memberId == member.id })
        }
    }

    /**
     * تصميم عضو معدني واحد - اختيار القطاع الأمثل
     */
    fun designSingleMember(
        member: FrameMember,
        forces: MemberEndForces?,
        diagram: MemberDiagram?,
        code: DesignCode,
        steelFy: Double,
        envelope: MemberForceEnvelope? = null
    ): SteelMemberDesignResult {
        InputGuard.inRange("steelFy", steelFy, 200.0, 700.0)
        InputGuard.notNull("member", member)
        // Design forces are the governing extremes of the factored load combinations (the envelope).
        // Without an envelope the unfactored base solve is used and the result says so.
        val maxM = envelope?.let { maxOf(abs(it.maxMoment), abs(it.minMoment)) }
            ?: diagram?.maxMoment ?: forces?.maxMoment ?: 0.0
        val maxV = envelope?.let { maxOf(abs(it.maxShear), abs(it.minShear)) }
            ?: diagram?.maxShear ?: forces?.maxShear ?: 0.0
        val Pu = envelope?.let { maxOf(abs(it.maxAxial), abs(it.minAxial)) } ?: forces?.axialForce ?: 0.0

        val warnings = mutableListOf<String>()
        if (envelope == null) {
            warnings.add("لم تُطبَّق توافيق أحمال: القوى غير مُعامَلة (حل أساسي) / No load combination applied: forces are unfactored (base solve)")
        }
        // Basis of the capacities below, stated so the page does not imply more than the file knows:
        //  - ECP's phi values are the print's own: phi_b = 0.85 (5.1.2), phi_v = 0.85 (5.2.2), phi_c = 0.80.
        //  - Shear is 5.2.2 Eq 5.22, Vn = 0.6 Fy Aw with Aw = d tw (5.2.1), applied here without the h/tw
        //    reductions of Eq 5.23 and 5.24, so a web above 112/sqrt(Fyw) is credited the unreduced strength.
        warnings.add(
            (if (code == DesignCode.ECP)
                "معاملات φ من نص ECP 205: φb = 0.85 (5.1.2)، φv = 0.85 (5.2.2)، φc = 0.80؛ والقص 5.2.2 معادلة 5.22 بلا تخفيض h/tw؛ " else "") +
                "قص 0.6·Fy·d·tw / " +
                (if (code == DesignCode.ECP)
                    "ECP 205: phi_b = 0.85 (5.1.2), phi_v = 0.85 (5.2.2), phi_c = 0.80; shear is 5.2.2 Eq 5.22 without the h/tw reduction; " else "") +
                "shear 0.6 Fy d tw"
        )
        val codeNotes = mutableListOf<String>()
        codeNotes.add(CodeReference.getReference(code, "STEEL_BEAM_FLEXURE"))
        codeNotes.add(CodeReference.getReference(code, "STEEL_COMBINED_STRESS"))

        // ── What this member's type requires, and what this route can answer ───────────────────────────────────
        //
        // The route used to run one check set for every steel member: flexure, shear and a compression capacity at a
        // buckling length hardcoded to 3 m. A steel column was therefore credited the buckling strength of a 3 m member
        // whatever its real length, a brace in tension was checked as if compressed, and a beam was judged on a
        // beam-column interaction it does not need. The type now decides the check set, the buckling length is the
        // member's own declared one, and a type this route cannot check is refused with a reason instead of falling
        // through to the beam route.
        val type = member.memberType
        // Compression is negative axial in this app (the envelope stores compression negative), so a positive governing
        // axial is a member in tension and needs no buckling length.
        val puSigned = envelope?.let { e ->
            val a = e.minAxial; val b = e.maxAxial
            if (abs(a) >= abs(b)) a else b
        } ?: forces?.axialForce ?: 0.0
        val inTension = puSigned > 0.0
        val klMm = member.outOfPlaneHeMm?.takeIf { it > 0.0 }
        val needsBucklingLength = when (type) {
            FrameMemberType.Beam -> false
            FrameMemberType.Column -> true
            FrameMemberType.Brace -> !inTension
        }
        if (needsBucklingLength && klMm == null) {
            // A number the user did not enter never reaches a check: no default KL, no factor.
            // The message says what to enter and where, in the page's own words, not only that something is missing.
            val why = if (type == FrameMemberType.Column)
                "لا يوجد طول تحنيب لهذا العمود: أدخل الطول الفعّال خارج المستوى (KL) في خصائص العضو — وهو الطول الذي " +
                    "يتحنب عليه العضو، لا طوله المرسوم. لا يُفترض أي طول بدلًا من المُدخل / " +
                    "no buckling length for this column: enter its out-of-plane effective length (KL) in the member's " +
                    "properties - the length the member buckles over, not its drawn length. No length is assumed in " +
                    "place of the one you enter"
            else
                "هذا العنصر المائل تحت ضغط، وتحقّق الضغط يحتاج طول التحنيب الفعّال (KL): أدخله في خصائص العضو — وهو " +
                    "الطول الذي يتحنب عليه العضو، لا طوله المرسوم / " +
                    "this brace carries compression and its compression check needs the effective buckling length (KL): " +
                    "enter it in the member's properties - the length the member buckles over, not its drawn length"
            return SteelMemberDesignResult(
                memberId = member.id,
                memberName = member.name.ifEmpty { memberLabel(member.id) },
                memberType = type,
                selectedSection = member.steelSectionName?.trim().orEmpty().ifEmpty { SteelFrameDesign.AUTO_SECTION },
                sectionIx = 0.0, sectionSx = 0.0, sectionZx = 0.0, sectionArea = 0.0, sectionWeight = 0.0,
                maxMoment = maxM, maxShear = maxV, axialForce = puSigned,
                flexuralCapacity = 0.0, shearCapacity = 0.0, axialCapacity = 0.0,
                flexuralUtilization = 0.0, shearUtilization = 0.0, axialUtilization = 0.0,
                combinedUtilization = 0.0,
                forcesFromEnvelope = envelope != null,
                isSafe = false, assessed = false, reason = why,
                warnings = warnings, codeNotes = codeNotes
            )
        }

        val requestedName = member.steelSectionName?.trim().orEmpty()
        val requestedSection = if (isAutoSection(requestedName)) {
            null
        } else {
            SteelTables.getSectionByName(requestedName).also {
                if (it == null) {
                    warnings.add("القطاع المحدد \"$requestedName\" غير موجود في مكتبة القطاعات - تم الاختيار التلقائي")
                }
            }
        }

        val allSections = SteelTables.getAllSections()

        val bestSection = requestedSection
            ?: findOptimalSection(allSections) { sec ->
                check(sec, type, code, steelFy, maxM, maxV, puSigned, klMm).passes
            }

        if (requestedSection != null) {
            codeNotes.add("تم استخدام القطاع المحدد يدوياً: ${requestedSection.name}")
        }

        if (bestSection == null) {
            // No section in the tables carries the demand. Report the largest section's own ratios rather than a
            // 999.0 sentinel: the card then shows how far past the biggest section the demand is, and the basis says
            // the tables ran out. Same check function the search used, so nothing is computed twice or differently.
            val largest = allSections.maxByOrNull { it.weight } ?: SteelTables.ipeSections.last()
            codeNotes.add("لم يتم العثور على قطاع مناسب - يرجى مراجعة الأحمال")
            val exhausted = check(largest, type, code, steelFy, maxM, maxV, puSigned, klMm)
            return SteelMemberDesignResult(
                memberId = member.id,
                memberName = member.name.ifEmpty { memberLabel(member.id) },
                memberType = member.memberType,
                selectedSection = largest.name,
                sectionIx = largest.iy, sectionSx = largest.effectiveSx, sectionZx = largest.effectiveZx,
                sectionArea = largest.area, sectionWeight = largest.weight,
                maxMoment = maxM, maxShear = maxV, axialForce = Pu,
                flexuralCapacity = exhausted.flexuralCapacity,
                shearCapacity = exhausted.shearCapacity,
                axialCapacity = exhausted.axialCapacity,
                flexuralUtilization = exhausted.flexuralUtilization,
                shearUtilization = exhausted.shearUtilization,
                axialUtilization = exhausted.axialUtilization,
                combinedUtilization = exhausted.combinedUtilization,
                isSafe = false, assessed = true,
                basis = "no section in the app's tables carries the demand; the ratios are the largest section in the " +
                    "tables (${largest.name}) against this member's forces",
                klMm = klMm ?: 0.0,
                warnings = warnings, codeNotes = codeNotes
            )
        }

        // ECP 205-LRFD 5.2.2 stops at h/tw = 260 and hands the web to chapter 6, plate girders, which this route
        // does not implement. A web above that is refused, not credited 5.24's strength: a capacity with a warning
        // beside it is still a capacity a card can print.
        if (code == DesignCode.ECP) {
            val refusal = shearRefusalReason(bestSection, steelFy)
            if (refusal != null) {
                return SteelMemberDesignResult(
                    memberId = member.id,
                    memberName = member.name.ifEmpty { memberLabel(member.id) },
                    memberType = member.memberType,
                    selectedSection = bestSection.name,
                    sectionIx = 0.0, sectionSx = 0.0, sectionZx = 0.0, sectionArea = 0.0, sectionWeight = 0.0,
                    maxMoment = maxM, maxShear = maxV, axialForce = Pu,
                    flexuralCapacity = 0.0, shearCapacity = 0.0, axialCapacity = 0.0,
                    flexuralUtilization = 0.0, shearUtilization = 0.0, axialUtilization = 0.0,
                    combinedUtilization = 0.0,
                    forcesFromEnvelope = envelope != null,
                    isSafe = false, assessed = false, reason = refusal,
                    warnings = warnings, codeNotes = codeNotes
                )
            }
        }

        // One check function, called by the section search and by the verdict, so a section cannot be chosen by one
        // criterion and judged by another. It was: selection used a squash check (phi Fy A, no buckling) while the
        // reported capacity used the buckling curve at KL = 3 m.
        val chosen = check(bestSection, type, code, steelFy, maxM, maxV, puSigned, klMm)
        val flexuralCap = chosen.flexuralCapacity
        val shearCap = chosen.shearCapacity
        val axialCap = chosen.axialCapacity
        val flexUtil = chosen.flexuralUtilization
        val shearUtil = chosen.shearUtilization
        val axialUtil = chosen.axialUtilization
        val combinedUtil = chosen.combinedUtilization
        val isSafe = chosen.passes

        // A beam whose axial demand passes the beam-column threshold is not a beam. The page does not design a
        // beam-column, so the member is refused and told so, rather than designed as a beam with a note or silently
        // redesigned as a column.
        if (type == FrameMemberType.Beam && axialCap > 0.0 &&
            abs(puSigned) > BEAM_COLUMN_AXIAL_RATIO * axialCap
        ) {
            return SteelMemberDesignResult(
                memberId = member.id,
                memberName = member.name.ifEmpty { memberLabel(member.id) },
                memberType = type,
                selectedSection = bestSection.name,
                sectionIx = bestSection.iy, sectionSx = bestSection.effectiveSx, sectionZx = bestSection.effectiveZx,
                sectionArea = bestSection.area, sectionWeight = bestSection.weight,
                maxMoment = maxM, maxShear = maxV, axialForce = puSigned,
                flexuralCapacity = flexuralCap, shearCapacity = shearCap, axialCapacity = axialCap,
                flexuralUtilization = flexUtil, shearUtilization = shearUtil, axialUtilization = axialUtil,
                combinedUtilization = combinedUtil,
                forcesFromEnvelope = envelope != null,
                isSafe = false, assessed = false,
                reason = "axial demand N = ${fmt1(abs(puSigned))} kN is above 0.2 phi Pn = " +
                    "${fmt1(BEAM_COLUMN_AXIAL_RATIO * axialCap)} kN on ${bestSection.name}, the AISC 360-16 H1-1b " +
                    "threshold: this member is a beam-column, and this page designs a beam as a beam",
                warnings = warnings, codeNotes = codeNotes
            )
        }

        if (requestedSection != null && !isSafe) {
            warnings.add("القطاع المحدد يدوياً لا يحقق جميع شروط الأمان - راجع نسب الاستغلال")
        }

        // One steel reference per selection, and the combined-forces basis is AISC H1 whatever the selection:
        // the engine implements H1-1a/H1-1b, so that is what the note says.
        if (code == DesignCode.SBC) codeNotes.add("SBC 306 - Chapter H (AISC H1 interaction, adopted basis)")
        else if (code == DesignCode.ECP) codeNotes.add("ECP 205 - البند 6 (AISC H1 interaction, adopted basis)")
        else codeNotes.add("AISC 360-16 - Chapter H")

        return SteelMemberDesignResult(
            memberId = member.id,
            memberName = member.name.ifEmpty { memberLabel(member.id) },
            memberType = member.memberType,
            selectedSection = bestSection.name,
            sectionIx = bestSection.iy,
            sectionSx = bestSection.effectiveSx,
            sectionZx = bestSection.effectiveZx,
            sectionArea = bestSection.area,
            sectionWeight = bestSection.weight,
            maxMoment = maxM,
            maxShear = maxV,
            axialForce = Pu,
            flexuralCapacity = flexuralCap,
            shearCapacity = shearCap,
            axialCapacity = axialCap,
            flexuralUtilization = flexUtil,
            shearUtilization = shearUtil,
            axialUtilization = axialUtil,
            combinedUtilization = combinedUtil,
            governingMomentCombination = envelope?.governingMomentCombination ?: "",
            governingShearCombination = envelope?.governingShearCombination ?: "",
            governingAxialCombination = envelope?.governingAxialCombination ?: "",
            forcesFromEnvelope = envelope != null,
            isSafe = isSafe, assessed = true,
            basis = "section capacities from the app's steel tables; the steel code edition is not verified",
            klMm = klMm ?: 0.0,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    /**
     * البحث عن القطاع الأمثل (الأخف وزناً) الذي يحقق شروط الأمان
     */
    /** The lightest section that passes this member's own checks; the predicate is [check], so the two cannot drift. */
    private fun findOptimalSection(
        sections: List<SteelTables.SectionProperties>,
        qualifies: (SteelTables.SectionProperties) -> Boolean
    ): SteelTables.SectionProperties? = sections.sortedBy { it.weight }.firstOrNull(qualifies)

    /**
     * phi values per code, each from its own print: AISC 360-16 and SBC 306 take 0.90; ECP 205-LRFD prints
     * phi_b = 0.85 (5.1.2), phi_v = 0.85 (5.2.2) and phi_c = 0.80 (chapter 4, beside Eq 4.1).
     *
     * phiV took the code as a parameter and ignored it, returning 0.90 for every code, so every ECP shear
     * capacity on the page was 0.90/0.85 = 5.9 per cent high while the flexural and compression factors
     * beside it were right.
     */
    private fun phiB(code: DesignCode) = if (code == DesignCode.ECP) 0.85 else 0.9
    private fun phiV(code: DesignCode) = if (code == DesignCode.ECP) 0.85 else 0.9
    private fun phiC(code: DesignCode) = if (code == DesignCode.ECP) 0.80 else 0.9

    /**
     * Shear capacity, kN. ECP 205-LRFD 5.2.2 for ECP; 0.6 Fy Aw for the other codes, which is what this route
     * has always used for them.
     *
     * 5.2.1 takes Aw as the overall depth d times the web thickness tw. 5.2.2 then gives Vn in three ranges of
     * h/tw, with Fyw in t/cm2, h and tw in cm and Vn in tons:
     *   h/tw <= 112/sqrt(Fyw)                   Vn = 0.6 Fyw Aw                                   5.22
     *   112/sqrt(Fyw) < h/tw <= 139/sqrt(Fyw)   Vn = 0.6 Fyw Aw (112/sqrt(Fyw))/(h/tw)            5.23
     *   139/sqrt(Fyw) < h/tw <= 260             Vn = Aw 9500/(h/tw)^2                            5.24
     *
     * h is the clear distance between the flanges, less the fillet radius for a rolled shape. The section table
     * carries no fillet radius, so h is taken as d - 2 tf, which overstates h and therefore h/tw: the
     * conservative direction. Above h/tw = 260 the clause hands the web to chapter 6, plate girders, which this
     * route does not implement; 5.24 is still applied there, which understates the capacity, and the result's
     * warnings say the web is outside 5.2.2.
     *
     * Before this, every ECP web was credited 0.6 Fy Aw whatever its h/tw, so a web in the 5.23 or 5.24 range
     * was given more shear strength than the clause allows.
     */
    internal fun shearCapacityKn(sec: SteelTables.SectionProperties, fyMpa: Double, code: DesignCode): Double {
        val phi = phiV(code)
        val webAreaN = 0.6 * fyMpa * sec.depth * sec.tw
        if (code != DesignCode.ECP) return phi * webAreaN / 1e3
        val fyTcm2 = fyMpa / 98.0665
        if (fyTcm2 <= 0.0 || sec.tw <= 0.0) return phi * webAreaN / 1e3
        val lambda1 = 112.0 / sqrt(fyTcm2)
        val lambda2 = 139.0 / sqrt(fyTcm2)
        val hOverTw = (sec.depth - 2.0 * sec.tf).coerceAtLeast(0.0) / sec.tw
        val vnN = when {
            hOverTw <= lambda1 -> webAreaN
            hOverTw <= lambda2 -> webAreaN * (lambda1 / hOverTw)
            // 5.24 prints Vn in tons with Aw in cm2: Aw/100 * 9500/(h/tw)^2 tons, at 9.80665 kN per ton.
            else -> (sec.depth * sec.tw) / 100.0 * 9500.0 / (hOverTw * hOverTw) * 9806.65
        }
        return phi * vnN / 1e3
    }

    /** True where an ECP web is above the h/tw = 260 that 5.2.2 covers. */
    internal fun outsideShearHtwRange(sec: SteelTables.SectionProperties, fyMpa: Double): Boolean {
        val fyTcm2 = fyMpa / 98.0665
        if (fyTcm2 <= 0.0 || sec.tw <= 0.0) return false
        return (sec.depth - 2.0 * sec.tf) / sec.tw > 260.0
    }

    /**
     * The refusal a web above 5.2.2's h/tw = 260 gets, or null where the web is inside the clause. It names the
     * measured h/tw, the limit and the chapter that governs above it, and it comes back before any capacity is
     * computed, so a refused web has none to print.
     */
    internal fun shearRefusalReason(sec: SteelTables.SectionProperties, fyMpa: Double): String? {
        if (!outsideShearHtwRange(sec, fyMpa)) return null
        val hOverTw = (sec.depth - 2.0 * sec.tf) / sec.tw
        val ratio = "%.1f".format(hOverTw)
        return "جذع فوق حد h/tw = 260 في البند 5.2.2 من ECP 205 LRFD: h/tw = $ratio محسوباً من d - 2tf، " +
            "والفصل السادس (كمرات اللوح) يحكم فوق هذا الحد ولا ينفذه هذا المحرك، فلا تُحسب قدرة / " +
            "web above the h/tw = 260 limit of ECP 205-LRFD 5.2.2: h/tw = $ratio measured on d - 2tf, and chapter 6 " +
            "(plate girders) governs above it, which this engine does not implement, so no capacity is computed"
    }

    /**
     * AISC 360-16 E3 compression: Fe = pi^2 E / (KL/r)^2, lambda_c = sqrt(Fy/Fe), Fcr = 0.658^(lambda_c^2) Fy at
     * lambda_c <= 1.5 and 0.877 Fe above it. r is the minor-axis radius of gyration and KL is the member's own declared
     * effective length; there is no default, and a member without one is refused rather than credited a made-up length.
     */
    private fun fcr(fy: Double, klMm: Double, rMm: Double): Double {
        if (klMm <= 0.0 || rMm <= 0.0) return 0.0
        val lambda = klMm / rMm
        val fe = PI * PI * 200000.0 / (lambda * lambda)
        if (fe <= 0.0) return 0.0
        val lc = sqrt(fy / fe)
        return if (lc <= 1.5) 0.658.pow(lc * lc) * fy else 0.877 * fe
    }

    /** One section's capacities and utilizations for one member's type and demands. */
    private data class SteelCheck(
        val flexuralCapacity: Double, val shearCapacity: Double, val axialCapacity: Double,
        val flexuralUtilization: Double, val shearUtilization: Double, val axialUtilization: Double,
        val combinedUtilization: Double, val passes: Boolean
    )

    private fun check(
        sec: SteelTables.SectionProperties,
        type: FrameMemberType,
        code: DesignCode,
        fy: Double,
        maxM: Double,
        maxV: Double,
        puSigned: Double,
        klMm: Double?
    ): SteelCheck {
        val flexuralCap = phiB(code) * fy * sec.effectiveZx * 1e3 / 1e6          // kN.m, Mn = Fy Zx
        val shearCap = shearCapacityKn(sec, fy, code)                             // kN
        val aMm2 = sec.area * 100.0
        // The weak axis: the declared length is the member's out-of-plane effective length, and that is the axis it buckles
        // about. The route used the strong-axis radius (ry), which credited the member with a slenderness it does not have.
        val rMm = sec.rz * 10.0
        val compression = puSigned <= 0.0
        // A beam is not checked in compression; its squash capacity is used only for the H1 beam-column threshold.
        // A tension member yields on the gross area (AISC D2), which needs no length.
        val axialCap = when {
            type == FrameMemberType.Beam -> phiC(code) * fy * aMm2 / 1e3
            compression -> phiC(code) * fcr(fy, klMm ?: 0.0, rMm) * aMm2 / 1e3
            else -> phiC(code) * fy * aMm2 / 1e3
        }
        val flexU = if (flexuralCap > 0) maxM / flexuralCap else 0.0
        val shearU = if (shearCap > 0) maxV / shearCap else 0.0
        val axialU = if (axialCap > 0) abs(puSigned) / axialCap else 0.0
        // AISC 360-16 H1-1a/H1-1b interaction. For a beam with no axial it reduces to M / phi Mn.
        val combined = when {
            axialCap <= 0.0 || flexuralCap <= 0.0 -> 0.0
            abs(puSigned) > BEAM_COLUMN_AXIAL_RATIO * axialCap -> axialU + 8.0 / 9.0 * flexU
            else -> axialU / 2.0 + flexU
        }
        return SteelCheck(
            flexuralCapacity = flexuralCap, shearCapacity = shearCap, axialCapacity = axialCap,
            flexuralUtilization = flexU, shearUtilization = shearU, axialUtilization = axialU,
            combinedUtilization = combined,
            passes = flexU <= 1.0 + 1e-9 && shearU <= 1.0 + 1e-9 && combined <= 1.0 + 1e-9
        )
    }

    private fun fmt1(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)
}

/** The label for a member the modeler did not name, in the language the page is in. */
private fun memberLabel(id: Int): String =
    if (LocaleHelper.isArabic()) "عضو $id" else "Member $id"
