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
        // The two axial extremes are kept apart. maxAxial is tension-positive (FrameAnalysisEngine C12), so a member's
        // tension and its compression are separate demands and neither may stand in for the other: a tie designed
        // against a buckling capacity is a member nobody checked in tension.
        val axialTension = envelope?.let { maxOf(0.0, it.maxAxial) } ?: maxOf(0.0, forces?.axialForce ?: 0.0)
        val axialCompression = envelope?.let { maxOf(0.0, -it.minAxial) } ?: maxOf(0.0, -(forces?.axialForce ?: 0.0))
        val Pu = maxOf(axialTension, axialCompression)

        val warnings = mutableListOf<String>()
        if (envelope == null) {
            warnings.add("لم تُطبَّق توافيق أحمال: القوى غير مُعامَلة (حل أساسي) / No load combination applied: forces are unfactored (base solve)")
        }
        // Basis of the capacities below, stated so the page does not imply more than the file knows:
        //  - ECP phi values (0.85 flexure, 0.80 compression) come from a secondary source, not the code text.
        //  - KL = 3 m is an assumed default, not a clause value. Shear Vn = 0.6 Fy d tw has no clause cited in this file.
        warnings.add(
            (if (code == DesignCode.ECP) "معاملات φ لكود ECP مأخوذة من مرجع ثانوي وليست من نص الكود؛ " else "") +
                "طول التحنيب KL=3 م قيمة افتراضية وقص 0.6·Fy·d·tw بلا بند مذكور / " +
                (if (code == DesignCode.ECP) "ECP phi values come from a secondary source, not the code text; " else "") +
                "KL = 3 m is an assumed default and shear 0.6 Fy d tw has no clause cited"
        )
        val codeNotes = mutableListOf<String>()
        codeNotes.add(CodeReference.getReference(code, "STEEL_BEAM_FLEXURE"))
        codeNotes.add(CodeReference.getReference(code, "STEEL_COMBINED_STRESS"))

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
            ?: findOptimalSection(allSections, maxM, maxV, Pu, member.memberType, code, steelFy, warnings)

        if (requestedSection != null) {
            codeNotes.add("تم استخدام القطاع المحدد يدوياً: ${requestedSection.name}")
        }

        if (bestSection == null) {
            // Fallback: pick the largest section and mark as unsafe
            val largest = allSections.maxByOrNull { it.weight } ?: SteelTables.ipeSections.last()
            codeNotes.add("لم يتم العثور على قطاع مناسب - يرجى مراجعة الأحمال")
            return SteelMemberDesignResult(
                memberId = member.id,
                memberName = member.name.ifEmpty { memberLabel(member.id) },
                memberType = member.memberType,
                selectedSection = largest.name,
                sectionIx = largest.iy, sectionSx = largest.effectiveSx, sectionZx = largest.effectiveZx,
                sectionArea = largest.area, sectionWeight = largest.weight,
                maxMoment = maxM, maxShear = maxV, axialForce = Pu,
                flexuralCapacity = 0.0, shearCapacity = 0.0, axialCapacity = 0.0,
                flexuralUtilization = 999.0, shearUtilization = 999.0, axialUtilization = 999.0,
                combinedUtilization = 999.0, isSafe = false,
                warnings = warnings, codeNotes = codeNotes
            )
        }

        // Calculate capacities of selected section
        // SBC 306/AISC 360-16: φb=φv=φc=0.90 (F1/E3/G1)
        // ECP 205-LRFD (2008): φb=0.85، φc=0.80
        val phiB = if (code == DesignCode.ECP) 0.85 else 0.9
        val phiV = 0.9
        val phiC = if (code == DesignCode.ECP) 0.80 else 0.9

        // Flexural capacity: Mn = φ * Fy * Zx (plastic) or φ * Fy * Sx (elastic)
        val Sx_mm3 = bestSection.effectiveSx * 1e3  // cm³ -> mm³
        val Zx_mm3 = bestSection.effectiveZx * 1e3  // cm³ -> mm³
        val flexuralCap = phiB * steelFy * Zx_mm3 / 1e6  // N.mm -> kN.m

        // Shear capacity: Vn = 0.6 * Fy * Aw * φ
        val tw_mm = bestSection.tw
        val d_mm = bestSection.depth
        val shearCap = phiV * 0.6 * steelFy * d_mm * tw_mm / 1e3  // N -> kN

        // Axial capacity, in two branches. A member whose governing axial demand is a tension is designed as a tension
        // member: it has no buckling curve and its capacity is the section's A fy / gamma_s, the same rule the app's
        // tank hoop steel uses. Otherwise the Euler curve below, unchanged.
        val A_mm2 = bestSection.area * 100.0  // cm² -> mm²
        val tensionSteel = if (axialTension > 0.0) TensionMemberDesign.steelArea(axialTension, steelFy) else null
        val tensionCap = if (tensionSteel != null) A_mm2 * tensionSteel.fsMpa / 1e3 else 0.0   // N -> kN
        val tensionUtil = if (tensionCap > 0.0) axialTension / tensionCap else 0.0
        val r_mm = bestSection.ry * 10.0      // cm -> mm
        val Kl = 3.0 // Assume KL = 3m default for preliminary design
        val slenderness = Kl * 1000.0 / r_mm
        val Fe = if (slenderness > 0) PI * PI * 200000.0 / (slenderness * slenderness) else steelFy
        val Fcr = if (Fe < steelFy) {
            val lambdaC = sqrt(steelFy / Fe)
            when {
                lambdaC <= 1.5 -> (0.658.pow(lambdaC.pow(2))) * steelFy
                else -> 0.877 * Fe
            }
        } else steelFy
        val compressionCap = if (axialCompression > 0.0) phiC * Fcr * A_mm2 / 1e3 else 0.0  // N -> kN
        val compressionUtil = if (compressionCap > 0.0) axialCompression / compressionCap else 0.0

        // The governing one is the larger utilisation, not the larger force: a member can see tension under one
        // combination and compression under another, and both have to be satisfied.
        val netTension = tensionUtil > compressionUtil
        val axialCap = if (netTension) tensionCap else compressionCap
        val axialDemand = if (netTension) axialTension else axialCompression

        val flexUtil = if (flexuralCap > 0) maxM / flexuralCap else 0.0
        val shearUtil = if (shearCap > 0) maxV / shearCap else 0.0
        val axialUtil = maxOf(tensionUtil, compressionUtil)

        // AISC interaction formula: Pu/φPn + M/φMn ≤ 1.0 (for axial + bending), with φPn the tension capacity when the
        // member is in net tension. No axial demand at all leaves the flexural term alone.
        val combinedUtil = when {
            axialCap <= 0.0 -> if (flexuralCap > 0) maxM / flexuralCap else 0.0
            axialDemand > 0.2 * axialCap -> axialDemand / axialCap + 8.0 / 9.0 * (maxM / flexuralCap)
            else -> axialDemand / (2.0 * axialCap) + maxM / flexuralCap
        }
        if (netTension) {
            codeNotes.add(
                "Net tension governs: N = ${String.format("%.1f", axialTension)} kN tension, designed at " +
                    "As = T/(fy/gamma_s) with no buckling check (the member is a tie here, not a strut)"
            )
        }

        val isSafe = flexUtil <= 1.0 && shearUtil <= 1.0 && combinedUtil <= 1.0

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
            isSafe = isSafe,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    /**
     * البحث عن القطاع الأمثل (الأخف وزناً) الذي يحقق شروط الأمان
     */
    private fun findOptimalSection(
        sections: List<SteelTables.SectionProperties>,
        maxM: Double, maxV: Double, Pu: Double,
        memberType: FrameMemberType,
        code: DesignCode, fy: Double,
        warnings: MutableList<String>
    ): SteelTables.SectionProperties? {
        // معاملات المقاومة حسب الكود: AISC/SBC 0.90 - ECP 205-LRFD: انحناء 0.85 / ضغط 0.80
        val phiB = if (code == DesignCode.ECP) 0.85 else 0.9
        val phiV = 0.9
        val phiC = if (code == DesignCode.ECP) 0.80 else 0.9

        return sections.sortedBy { it.weight }.firstOrNull { sec ->
            // Flexural check
            val Zx = sec.effectiveZx * 1e3 // cm³ -> mm³
            val Mn = phiB * fy * Zx / 1e6  // kN.m
            val flexOk = maxM <= Mn * 1.0 // utilization ≤ 1.0

            // Shear check
            val Vn = phiV * 0.6 * fy * sec.depth * sec.tw / 1e3 // kN
            val shearOk = maxV <= Vn

            // Simplified axial check (short column)
            val A = sec.area * 100.0 // cm² -> mm²
            val Pn = phiC * fy * A / 1e3 // kN
            val axialOk = Pu <= Pn

            flexOk && shearOk && axialOk
        }
    }
}

/** The label for a member the modeler did not name, in the language the page is in. */
private fun memberLabel(id: Int): String =
    if (LocaleHelper.isArabic()) "عضو $id" else "Member $id"
