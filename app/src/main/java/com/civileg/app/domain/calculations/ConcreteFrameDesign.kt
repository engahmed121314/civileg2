package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.RebarSubsets

import com.civileg.app.utils.LocaleHelper
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.ecp.EcpMinSteel
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * تصميم العناصر الخرسانية في الإطار (تسليح الانحناء + القص)
 *
 * ── P4-4 (§9.38): ثلاثي الأكواد فعلياً عبر CodeProvisions ──
 * يدعم ECP 203 و ACI 318 و SBC 304:
 *  - ECP: معاملات جزئية (γc=1.5، γs=1.15) وطريقة K بذراع العزم — §4-2-1/§4-2-2
 *  - ACI: معامل اختزال φ (0.9 انحناء / 0.75 قص) مع كتلة إجهاد Whitney — Ch.9/Ch.22
 *  - SBC: منهجية ACI (SBC 304 يتبع ACI 318-14) مع الأغطية السعودية §20.6.1.3.1
 * كل ملاحظة كود تُستخرج من CodeReference حسب الكود المختار — لم يعد SBC
 * يُعرض بملاحظات ACI.
 */
object ConcreteFrameDesign {

    // Standard rebar areas (mm²)
    private val REBAR_AREAS = mapOf(
        10.0 to 78.5, 12.0 to 113.1, 13.0 to 132.7, 14.0 to 153.9,
        16.0 to 201.1, 18.0 to 254.5, 20.0 to 314.2, 22.0 to 380.1,
        25.0 to 490.9, 28.0 to 615.8, 32.0 to 804.2, 36.0 to 1017.9, 40.0 to 1256.6
    )

    /**
     * تصميم جميع الأعضاء الخرسانية في الإطار
     *
     * A member whose declared type is Column goes to the column route (FrameColumnDesigner): the code's column engine at the
     * concurrent (M, N) pairs the analysis produced, with the frame's own effective length and second-order moment. Every
     * other member keeps the beam route. A column is never designed as a beam standing up.
     */
    fun designAllConcreteMembers(
        members: List<FrameMember>,
        memberForces: List<MemberEndForces>,
        memberDiagrams: List<MemberDiagram>,
        code: DesignCode,
        envelopes: List<MemberForceEnvelope> = emptyList(),
        nodes: List<FrameNode> = emptyList(),
        bracing: ColumnBracing = ColumnBracing.Unbraced,
        bracingMinor: ColumnBracing = ColumnBracing.Unbraced
    ): List<ConcreteMemberDesignResult> {
        // ── InputGuard (ADR-010) ──
        InputGuard.notEmpty("members", members)
        InputGuard.notEmpty("memberForces", memberForces)
        val slenderness = if (nodes.isNotEmpty()) {
            SlendernessClassifier.classifyAll(nodes, members, envelopes, bracing, code)
        } else emptyList()
        // The storey sway of ECP 203 6-4-6-3, one value per storey, for a frame that sways. Eq 6-41 averages over the
        // columns of the storey, so it is formed here where every column is visible and handed to the member design;
        // a braced frame takes the member's own delta and this map is empty.
        val storeySway = if (code == DesignCode.ECP && bracing == ColumnBracing.Unbraced) {
            storeySwayByMember(members, nodes, slenderness)
        } else emptyMap()
        return members.filter { it.materialType == FrameMaterialType.Concrete }.map { member ->
            val forces = memberForces.find { it.memberId == member.id }
            val diagram = memberDiagrams.find { it.memberId == member.id }
            val envelope = envelopes.find { it.memberId == member.id }
            if (member.memberType == FrameMemberType.Column) {
                designColumnMember(member, nodes, envelope, slenderness.find { it.memberId == member.id }, code, bracing,
                    bracingMinor, storeySway[member.id])
            } else if (member.memberType == FrameMemberType.Brace) {
                // A brace is not designed here, and the reason is geometry rather than an equation that is missing: the
                // model carries the member's two ends and nothing about the restraint at them, so there is no effective
                // length to form a slenderness ratio or a compression capacity on. What the beam route would do is
                // design flexural steel for a brace's secondary moment and print a moment-and-shear verdict - a "safe"
                // about the two actions a brace does not govern by. Refused instead, in the third state: no steel, no
                // ratios, no verdict, one sentence naming what is not formed.
                notDesignedBrace(member, forces, envelope)
            } else {
                designSingleMember(member, forces, diagram, code, envelope)
            }
        }
    }

    /**
     * delta_av of Eq 6-41 per column, mm: the storey's columns each contribute their own Eq 6-37 delta at twice its
     * magnitude, the sum is divided by the number of columns in the storey, and every column of that storey takes the
     * same value.
     *
     * A storey is the set of columns whose tops sit at the same height, which the plane model does hold (the node y).
     * A column whose slenderness was not assessed carries no lambda, so it is left out of the average rather than
     * contributing a fabricated one, and the member design reports its own refusal for that column.
     */
    internal fun storeySwayByMember(
        members: List<FrameMember>,
        nodes: List<FrameNode>,
        slenderness: List<SlendernessCheck>
    ): Map<Int, Double> {
        val byId = nodes.associateBy { it.id }
        val columns = members.filter { it.memberType == FrameMemberType.Column }
        val topY = columns.associate { m ->
            val yi = byId[m.nodeI]?.y ?: 0.0
            val yj = byId[m.nodeJ]?.y ?: 0.0
            m.id to max(yi, yj)
        }
        val lambdaOf = slenderness.associateBy { it.memberId }
        val out = mutableMapOf<Int, Double>()
        // A millimetre of tolerance: two columns of one storey share a top height exactly in the model, and a rounded
        // grouping must not split them.
        for ((_, group) in columns.groupBy { (topY[it.id] ?: 0.0).let { y -> Math.round(y * 1000.0) / 1000.0 } }) {
            val deltas = group.mapNotNull { m ->
                val check = lambdaOf[m.id] ?: return@mapNotNull null
                if (!check.assessed) return@mapNotNull null
                val t = check.tMm.takeIf { it > 0.0 } ?: return@mapNotNull null
                2.0 * (check.lambda * check.lambda * t / 2000.0)
            }
            if (deltas.isEmpty()) continue
            val average = deltas.sum() / deltas.size
            group.forEach { out[it.id] = average }
        }
        return out
    }

    /**
     * A column member, designed from the analysis. When the column design cannot run, the result says which input is missing
     * and carries no verdict: the card prints that line instead of a row, and nothing here is a zero that reads as a result.
     */
    private fun designColumnMember(
        member: FrameMember,
        nodes: List<FrameNode>,
        envelope: MemberForceEnvelope?,
        slenderness: SlendernessCheck?,
        code: DesignCode,
        bracing: ColumnBracing,
        bracingMinor: ColumnBracing,
        storeySwayMm: Double? = null
    ): ConcreteMemberDesignResult {
        val designed = FrameColumnDesigner.design(member, nodes, envelope, slenderness, code, bracing, bracingMinor, storeySwayMm)
        val column = designed ?: FrameColumnDesign(
            memberId = member.id,
            assessed = false,
            reason = when {
                member.concreteSection == null -> "member ${member.id}: no concrete section entered"
                envelope == null || envelope.endForceSets.isEmpty() ->
                    "member ${member.id}: no load combination produced forces for it"
                else -> "member ${member.id}: the member has no length"
            }
        )
        val section = member.concreteSection ?: ConcreteSectionProps(0.0, 0.0, cover = 0.0)
        return ConcreteMemberDesignResult(
            memberId = member.id,
            memberName = member.name.ifEmpty { memberLabel(member.id) },
            memberType = member.memberType,
            section = section,
            maxMoment = column.designMomentKnM,
            maxShear = column.shearKn,
            axialForce = column.axialKn,
            asRequired = column.asRequiredMm2,
            asProvided = column.asProvidedMm2,
            barDia = column.barDia,
            // A column's steel is a perimeter cage, not a top and a bottom row. Writing the cage into both fields
            // doubled it for every consumer that adds them: FrameRebarSectionDrawing sums numBarsTop + numBarsBot,
            // and a BOQ that adds top + bottom would price twice the steel. The cage is stated once, in numBarsBot
            // and asBot, which is the row the screen and the drawing read for it; top stays 0 because a column has
            // no top row to report.
            numBarsTop = 0,
            numBarsBot = column.numBars,
            asTop = 0.0,
            asBot = column.asProvidedMm2,
            stirrupDia = column.tiesDia,
            stirrupSpacing = column.tiesSpacingMm,
            stirrupLegs = 2,
            vuCapacity = column.shearCapacityKn,
            momentUtilization = column.pmUtilization,
            shearUtilization = column.shearUtilization,
            governingMomentCombination = column.governingCombination,
            governingShearCombination = column.governingCombination,
            governingAxialCombination = column.governingCombination,
            forcesFromEnvelope = envelope != null,
            isSafe = column.isSafe,
            warnings = column.warnings,
            warningsEn = column.warningsEn,
            codeNotes = column.codeNotes,
            column = column
        )
    }

    /**
     * تصميم عضو خرساني واحد
     */
    /**
     * A brace, refused: no moment design, no shear design, no verdict, and one sentence that says what this app does
     * not form for it. The sentence names the three things in the order they are missing - a slenderness ratio about
     * the member's own axis, a compression capacity at its effective length, and a connection assumption - and it names
     * them as things this app does not form, not as things it will form.
     */
    internal fun notDesignedBrace(
        member: FrameMember,
        forces: MemberEndForces?,
        envelope: MemberForceEnvelope?
    ): ConcreteMemberDesignResult = ConcreteMemberDesignResult(
        memberId = member.id,
        memberName = member.name,
        memberType = member.memberType,
        // A brace without a section cannot even be described, so it is refused the same way the beam route refuses one.
        section = InputGuard.notNull("concreteSection", member.concreteSection),
        maxMoment = envelope?.let { maxOf(abs(it.maxMoment), abs(it.minMoment)) } ?: forces?.maxMoment ?: 0.0,
        maxShear = envelope?.let { maxOf(abs(it.maxShear), abs(it.minShear)) } ?: forces?.maxShear ?: 0.0,
        axialForce = envelope?.let { maxOf(abs(it.maxAxial), abs(it.minAxial)) } ?: forces?.axialForce ?: 0.0,
        isSafe = false,
        notDesignedReason =
            "A brace is not designed here: this app forms no slenderness ratio about the member's own axis, no " +
                "compression capacity at its effective length, and no connection assumption. Design this member " +
                "outside the app. / " +
                "لا يصمم هذا التطبيق العنصر المائل: لا يكوّن نسبة نحافة حول محور العنصر نفسه، ولا قدرة ضغط عند طوله " +
                "الفعال، ولا افتراضاً للوصلة. صمّم هذا العنصر خارج التطبيق."
    )

    fun designSingleMember(
        member: FrameMember,
        forces: MemberEndForces?,
        diagram: MemberDiagram?,
        code: DesignCode,
        envelope: MemberForceEnvelope? = null
    ): ConcreteMemberDesignResult {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("member", member)
        val p = CodeProvisions.forCode(code)
        // A concrete member without a section has nothing to design against: refuse it instead of inventing a default section.
        val section = InputGuard.notNull("concreteSection", member.concreteSection)
        val b = section.width
        val d = section.effectiveDepth
        val fcu = section.fcu
        val fy = section.fy

        // Design forces are the governing extremes of the factored load combinations (the envelope).
        // Without an envelope (no combination defined) the unfactored base solve is used and the result says so.
        val maxM = envelope?.let { maxOf(abs(it.maxMoment), abs(it.minMoment)) }
            ?: diagram?.maxMoment ?: forces?.maxMoment ?: 0.0
        val maxV = envelope?.let { maxOf(abs(it.maxShear), abs(it.minShear)) }
            ?: diagram?.maxShear ?: forces?.maxShear ?: 0.0
        val Pu = envelope?.let { maxOf(abs(it.maxAxial), abs(it.minAxial)) } ?: forces?.axialForce ?: 0.0

        val warnings = mutableListOf<String>()
        if (envelope == null) {
            warnings.add("لم تُطبَّق توافيق أحمال: القوى غير مُعامَلة (حل أساسي) / No load combination applied: forces are unfactored (base solve)")
        }
        val codeNotes = mutableListOf<String>()

        // ── ملاحظات البنود حسب الكود المختار (لم تعد ثابتة على كود واحد) ──
        codeNotes.add(CodeReference.getReference(code, "FRAME_FLEXURE"))
        codeNotes.add(CodeReference.getReference(code, "FRAME_SHEAR"))
        codeNotes.add(p.refLoadCombination)
        when (p.flexureApproach) {
            CodeProvisions.FlexureApproach.PARTIAL_FACTORS ->
                codeNotes.add("ECP: γc=${p.gammaC}، γs=${p.gammaS} (معاملات جزئية) — ${p.refBeamFlexure}")
            CodeProvisions.FlexureApproach.PHI_STRENGTH ->
                codeNotes.add("${if (code == DesignCode.SBC) "SBC" else "ACI"}: φflexure=${p.phiFlexure}، φshear=${p.phiShear} — ${p.refBeamShear}")
        }
        codeNotes.add("الغطاء الخرساني: ${p.coverBeam.toInt()}mm — ${p.refBeamCover}")

        // === FLEXURE DESIGN ===
        val (asReq, _, singlyOk) = designFlexure(maxM, b, d, fcu, fy, code, codeNotes)
        if (!singlyOk) {
            warnings.add("القسم يحتاج تسليح مضغوط (معادلة من درجتين) — زد العمق أو السماكة")
        }

        // Select bars (top and bottom for beams)
        // Top steel of a beam is sized for the support (end) moment with the same flexure routine as the bottom steel,
        // not from invented fractions of the bottom steel (the old 0.4·As and 0.2·Asmin had no clause behind them).
        val endMoment = envelope?.maxEndMoment ?: forces?.maxMoment ?: maxM
        val asReqTop = CodeProvisions.requiredFlexuralSteel(code, endMoment, b, d, fcu, fy).first
        val (barDia, numTop, numBot, asTop, asBot) = selectBars(
            member.memberType, asReq, asReqTop, b, d, section.depth, fcu, fy, code, warnings, codeNotes
        )

        // === SHEAR DESIGN ===
        if (Pu > 0.0) {
            codeNotes.add("القوة المحورية (${String.format("%.1f", Pu)} kN) لا تدخل في تصميم القص: لا يوجد في التطبيق معادلة مرجعية لأثرها على Vc")
        }
        val shear = designShear(
            maxV, b, section.depth, section.cover, d, fcu, fy, code, warnings, codeNotes
        )
        val stirrupDia = shear.dia
        val stirrupSpacing = shear.spacing
        val vuCap = shear.capacity

        // === CHECKS ===
        val muCapacity = CodeProvisions.momentCapacity(code, b, d, asBot, fcu, fy)
        // A moment capacity of zero is not a capacity, and 999.0 standing in for it printed as 99900% - a ratio over a
        // section the page had already said it could not design. The check is not a failed check and not a ratio: it
        // could not be formed, so it travels as a sentence and the verdict stops reading safe by arithmetic.
        val momentNotAssessed = when {
            asBot <= 0.0 ->
                "لم يُشكَّل فحص انحناء لهذا العضو: لم يصدر ترتيب تسليح، فلا حديد تُشكَّل به سعة — " +
                    "no moment check is formed for this member: no reinforcement layout was issued, so there is no " +
                    "steel to form a capacity with"
            muCapacity <= 0.0 ->
                "لم تُشكَّل نسبة انحناء لهذا المقطع: العزم يحتاج تسليح ضغط (معادلة من درجتين)، فسعة المقطع أحادي " +
                    "التسليح مستنفدة — no moment ratio is formed: the section needs compression steel for this moment, " +
                    "so the singly-reinforced capacity is exhausted and demand over capacity is not a number to print"
            else -> null
        }
        val momentUtil = if (momentNotAssessed == null && muCapacity > 0) maxM / muCapacity else Double.NaN
        // A member whose analysis shear is zero has no shear check to run: demand 0 over no capacity is not a failed
        // check and not a ratio. designShear returns capacity 0.0 for Vu <= 0, so the old line printed 99900%. The
        // reason travels with the result and the card prints it in place of the row.
        val shearNotAssessed = when {
            maxV <= 0.0 ->
                "لا يوجد قص تصميمي على هذا العضو: القوة القصوى من التحليل صفر، فلا فحص قص / no shear demand on this " +
                    "member (the analysis gives zero shear), so no shear check runs and there is no ratio to show"
            // The same rule one case over, and the case the 999.0 stood in for: a design shear above zero with no
            // capacity to divide it by is not a ratio of 99900 per cent, it is a ratio that was not formed. The reason
            // travels with the result and the card prints it in place of the bar, as the moment half already does.
            vuCap <= 0.0 ->
                "لم تُشكَّل نسبة قص لهذا العضو: سعة القص صفر عند قوة قص تصميمية موجبة، فالقسمة ليست رقماً / no shear " +
                    "ratio is formed for this member: the shear capacity is zero at a non-zero design shear, so demand " +
                    "over capacity is not a number to print"
            else -> null
        }
        // NaN, not a number: a ratio that was not formed must not read as zero (which a reader takes for a pass) and
        // must not read as 999.0 (which the card printed as 99900%). The reason above is what the surface shows.
        val shearUtil = if (shearNotAssessed != null) Double.NaN else maxV / vuCap

        return ConcreteMemberDesignResult(
            memberId = member.id,
            memberName = member.name.ifEmpty { memberLabel(member.id) },
            memberType = member.memberType,
            section = section,
            maxMoment = maxM,
            maxShear = maxV,
            axialForce = Pu,
            asRequired = asReq,
            asProvided = asBot,
            barDia = barDia,
            numBarsTop = numTop,
            numBarsBot = numBot,
            asTop = asTop,
            asBot = asBot,
            stirrupDia = stirrupDia,
            stirrupSpacing = stirrupSpacing,
            stirrupLegs = shear.legs,
            vuCapacity = vuCap,
            basis = "${code.version}; flexure and shear only, deflection and crack width not checked",
            momentUtilization = momentUtil,
            momentNotAssessedReason = momentNotAssessed,
            shearUtilization = shearUtil,
            shearNotAssessedReason = shearNotAssessed,
            governingMomentCombination = envelope?.governingMomentCombination ?: "",
            governingShearCombination = envelope?.governingShearCombination ?: "",
            governingAxialCombination = envelope?.governingAxialCombination ?: "",
            forcesFromEnvelope = envelope != null,
            // A check that could not be formed is not a pass: NaN compares false either way, and naming the reason
            // keeps the verdict out of SAFE on purpose rather than by the accident of a NaN comparison.
            isSafe = momentNotAssessed == null && shearNotAssessed == null &&
                momentUtil <= 1.0 && shearUtil <= 1.0,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    /**
     * تصميم الانحناء — عبر CodeProvisions.requiredFlexuralSteel
     * (ECP: طريقة K / ACI,SBC: Whitney مع φ — الصيغة تتغير كلياً حسب الكود)
     * @return (As required mm², Kbal/ρbal, singly-reinforced sufficient)
     */
    private fun designFlexure(
        Mu: Double, b: Double, d: Double, fcu: Double, fy: Double,
        code: DesignCode, codeNotes: MutableList<String>
    ): Triple<Double, Double, Boolean> {
        if (Mu <= 0) return Triple(0.0, 0.0, true)

        val (asReq, limitParam, singlyOk) = CodeProvisions.requiredFlexuralSteel(code, Mu, b, d, fcu, fy)

        if (code == DesignCode.ECP) {
            codeNotes.add("ECP §4-2-1: K_bal = ${String.format("%.4f", limitParam)}")
        } else {
            codeNotes.add("${if (code == DesignCode.SBC) "SBC 304" else "ACI 318"}: ρ_max = ${String.format("%.4f", limitParam)} (tension-controlled)")
        }

        return Triple(asReq, limitParam, singlyOk)
    }

    /**
     * اختيار التسليح (عدد وأقطار الأسياخ) — ρmin والغطاء حسب الكود
     */
    private fun selectBars(
        memberType: FrameMemberType,
        asRequired: Double,
        asRequiredTop: Double,
        b: Double, d: Double, h: Double, fcu: Double, fy: Double,
        code: DesignCode, warnings: MutableList<String>, codeNotes: MutableList<String>
    ): Tuple4<Double, Int, Int, Double, Double> {
        val p = CodeProvisions.forCode(code)

        // ── التسليح الأدنى حسب الكود (ECP ≠ ACI/SBC — صيغتان مختلفتان) ──
        // ECP 203-2025 4-2-1-2-ح item 1 through [EcpMinSteel.minimumArea]: Eq 4-9 is a threshold, so on the frame path
        // too the minimum depends on the steel this member actually needs - 1.3 x the calculated steel where that is
        // below Eq 4-9, capped by it, with the clause's floors under both. ACI and SBC keep their own ratio below.
        val rhoMin = CodeProvisions.beamRhoMin(code, fcu, fy)
        // The percentage floors are stated on the actual concrete area Ac, which for a frame beam is b x h; Eq 4-9 is
        // stated on b x d. Passing d for both read the floors on the effective depth, under them by h/d.
        val asMin = if (code == DesignCode.ECP) EcpMinSteel.minimumArea(asRequired, b, d, h, fcu, fy) else rhoMin * b * d

        val targetAs = max(asRequired, asMin)
        if (asRequired < asMin && asRequired > 0) {
            // The ratio printed is the one actually applied to this member, not a code ratio computed before the design.
            // The area, not a ratio: with the floors on b x h and Eq 4-9 on b x d there is no single ratio that
            // describes whichever of the two governed, and printing one of them would name a rule the design did not use.
            codeNotes.add("التسليح الأدنى حكم التصميم: As,min=${String.format("%.0f", asMin)} مم² — ${p.refBeamRhoMin}")
        }

        // Try bars from 12mm to 25mm — الخلوص يقاس من الغطاء الخرساني لكل كود
        val barDias = RebarSubsets.FRAME_BARS.diameters
        val areaPerBar = REBAR_AREAS

        var selectedDia = 16.0
        var numBars = ceil(targetAs / (areaPerBar[selectedDia] ?: 201.1)).toInt()
        if (numBars < 2) numBars = 2 // minimum 2 bars
        var fits = false

        // The clear distance between two adjacent bars in one layer is ECP 203-2025 7-3-3-1 item b:
        // the greater of the largest single-bar diameter, the equivalent bundle diameter and 1.5 x the nominal
        // maximum aggregate. This path has no aggregate input, so 20 mm is assumed and the result says so, in the
        // same words the strap footing prints; no bundle arises here, one bar to a position.
        val assumedAggregateMm = 20.0
        codeNotes.add(
            "المسافة الصافية بين الأسياخ: ECP 203 7-3-3-1 بند b، بمقاس اعتباري أكبر للركام 20 مم مفترض — " +
                "Clear distance between bars: ECP 203 7-3-3-1 item b, 20 mm nominal maximum aggregate assumed"
        )

        for (dia in barDias) {
            val areaOne = areaPerBar[dia] ?: continue
            val n = ceil(targetAs / areaOne).toInt().coerceAtLeast(2)
            // The width test is the geometric precondition and not a cap on the count: n bars of this size, each
            // clear of the next by the clause's distance, have to sit inside the cover, n x dia + (n - 1) x clear
            // <= b - 2c. There is no maximum count in the code, so there is none here: a wide section that holds
            // nine bars gets nine.
            val clearMm = max(dia, 1.5 * assumedAggregateMm)
            val maxForDia = floor((b - 2 * p.coverBeam + clearMm) / (dia + clearMm)).toInt()
            if (n <= maxForDia) {
                selectedDia = dia
                numBars = n
                fits = true
                break
            }
        }

        // No diameter in 12..25 mm puts the required steel inside the section width in one layer. The old fallback kept the
        // 16 mm arrangement it started from, so a 250 mm beam came out as 13T16 - more bars across the width than the width
        // holds - and the card and the section drawing printed it as a design. Say the section is too small instead.
        if (!fits) {
            warnings.add(
                "لا يوجد ترتيب للأسياخ المطلوبة (${targetAs.toInt()} مم²) داخل عرض ${b.toInt()} مم في صف واحد: " +
                    "زد عرض المقطع أو عمقه — لم يُصدر ترتيب تسليح لهذا العضو / " +
                    "No arrangement of the required ${targetAs.toInt()} mm2 fits the ${b.toInt()} mm section width in " +
                    "one layer: increase the width or the depth. No reinforcement layout is issued for this member"
            )
            return Tuple4(0.0, 0, 0, 0.0, 0.0)
        }

        val asProvided = numBars * (areaPerBar[selectedDia] ?: 201.1)

        // For beams: top and bottom reinforcement
        val numTop = if (memberType == FrameMemberType.Beam) {
            // الحد الأدنى لنسبة التسليح (ρmin) كحد أدنى لحديد الشد، والعزم عند الركيزة للمطلوب
            val asTopTarget = maxOf(asMin, asRequiredTop)
            ceil(asTopTarget / (areaPerBar[selectedDia] ?: 201.1)).toInt().coerceAtLeast(2)
        } else numBars

        val numBot = numBars
        val asTop = numTop * (areaPerBar[selectedDia] ?: 201.1)
        val asBot = asProvided

        if (asBot < asMin) warnings.add("مساحة التسليح أقل من الحد الأدنى (${asMin.toInt()} mm²) — ${p.refBeamRhoMin}")
        // الحد الأقصى: ECP 4% من b·d (§4-2-1-2) / ACI,SBC حد عملي 2.5% (tension-controlled)
        val asMax = if (code == DesignCode.ECP) 0.04 * b * d else 0.025 * b * d
        if (asBot > asMax) warnings.add("مساحة التسليح تتجاوز الحد الأقصى (${asMax.toInt()} mm²)")

        return Tuple4(selectedDia, numTop, numBot, asTop, asBot)
    }

    /**
     * تصميم القص — السعة الخرسانية وصيغة الكانات حسب الكود:
     *  - ECP 203-2025 معادلات (4-29) و(4-30) و(4-33): qcu = 0.16·√(fcu/γc) ثم 0.12·√(fcu/γc) مع الكانات — بدون φ إضافي
     *  - ACI §22.5.5.1 / SBC: φVc = 0.75·0.17·√f'c·b·d
     */
    private fun designShear(
        Vu: Double, b: Double, h: Double, cover: Double, d: Double, fcu: Double, fy: Double,
        code: DesignCode,
        warnings: MutableList<String>, codeNotes: MutableList<String>
    ): ShearDesign {
        if (Vu <= 0) return ShearDesign(0.0, 0.0, 0.0, 0)

        // عدد فروع الكانة: ECP 203-2025 البند 4-2-2-1-6 (ب) — إذا كان عرض الكمرة
        // 400 مم أو أكثر أو كان عرضها أكبر من عمقها الكلي: 4 فروع على الأقل والمسافة بين الفروع
        // لا تزيد عن 250 مم. لا يوجد بند مماثل في ACI 318 / SBC 304، فيبقى فرعان في فرعيهما.
        val legs = stirrupLegs(code, b, h, cover)
        if (code == DesignCode.ECP && legs > 2) {
            codeNotes.add("ECP 203 البند 4-2-2-1-6 (ب): عرض الكمرة ${b.toInt()} مم (400 مم أو أكثر، أو أكبر من العمق ${h.toInt()} مم) — كانات $legs فروع على الأقل، والمسافة بين الفروع لا تزيد عن 250 مم")
        }

        val p = CodeProvisions.forCode(code)

        // ── السعة الخرسانية حسب الكود ──
        // ECP 203-2025: الخرسانة وحدها حتى qcu = 0.16·√(fcu/γc) — معادلة (4-29)؛ ومع الكانات يكون نصيب الخرسانة
        // 0.12·√(fcu/γc) — معادلة (4-30)؛ qsu = qu − 0.12·√(fcu/γc) — معادلة (4-33). كان الكود يستعمل 0.24
        // وهي المعادلة (4-39) سقف نصيب الأسياخ المكسّحة وليست مقاومة خرسانة (docs/CLAUSE_LOG.md بند 2).
        // ACI/SBC: φVc = 0.75·0.17·√f'c·b·d (دالة CodeProvisions).
        // تأثير القوة المحورية على Vc: أُزيلت الزيادة السابقة (+25% لأي قوة محورية، بوحدات خاطئة بمعامل 1000،
        // والإشارة مفقودة لأن axialForce = |fi_x|) — لا توجد صيغة مرجعية في المشروع، فلا يُحتسب أثر محوري.
        val ecp = code == DesignCode.ECP
        val root = sqrt(fcu / 1.5)
        // One path for the uncracked concrete share: the function states the code's coefficient, and the ECP branch
        // used to restate it here. Two expressions for one clause is how the 0.24 in the function went unnoticed.
        val vcUncracked = CodeProvisions.concreteShearCapacity(code, b, d, fcu) // kN
        val vcWithStirrups = if (ecp) 0.12 * root * b * d / 1000.0 else vcUncracked // kN
        // Stirrup yield: one expression per code family, because the two families buy their safety differently.
        // ECP: fy is capped at 420 MPa and then divided by γs = 1.15 (4-2-2-1-6 (هـ)); the concrete
        // share already carries γc, and the ECP branch applies no φ.
        // ACI and SBC: fy is capped at 420 MPa (SBC 304-CR-18 Table 20.2.2.4a, the stirrups, ties,
        // hoops row for a deformed bar) and is NOT divided by γs. Their safety is φ = 0.75 on both Vc and Vs
        // (Table 21.2.1 row (b) Shear), and p.phiShear is 0.75 for ACI and SBC against 1.0 for ECP.
        // Dividing fy here as well would stack a material factor on top of φ and tighten the stirrups 15 per cent
        // below what the code asks for, so γs stays on the ECP branch only.
        val fyStirrup = if (ecp) min(fy, 420.0) / 1.15 else min(fy, 420.0)

        codeNotes.add(
            if (ecp)
                "ECP 203 معادلة (4-29): qcu = 0.16·√(fcu/γc) = ${String.format("%.3f", 0.16 * root)} MPa → Vc = ${String.format("%.1f", vcUncracked)} kN؛ ومع الكانات 0.12·√(fcu/γc) = ${String.format("%.3f", 0.12 * root)} MPa — معادلة (4-30)، qsu = qu − qcu — معادلة (4-33)"
            else
                "${if (code == DesignCode.SBC) "SBC 304 §22.5" else "ACI 318 §22.5.5.1"}: φVc = ${String.format("%.1f", vcUncracked)} kN"
        )

        val vuCapacity = if (Vu <= vcUncracked) {
            // Minimum shear reinforcement
            val sMax = min(d / 2.0, if (ecp) 200.0 else 300.0)
            ShearDesign(8.0, sMax, vcUncracked, legs)
        } else {
            // Calculate required steel shear reinforcement
            val vsRequired = Vu - vcWithStirrups
            // ECP: qsu through Asv·(fy/γs) / (b·s) — ACI,SBC: Vs = Av·fy·d/s مع φ
            val stirrupDia = 8.0
            val asv = legs * PI * (stirrupDia / 2.0).pow(2) // legs: 4+ for wide ECP beams, else 2
            val s = if (ecp) {
                asv * fyStirrup * d / vsRequired / 1000.0
            } else {
                p.phiShear * asv * fyStirrup * d / vsRequired / 1000.0
            }
            // ECP 4-2-2-1-6 (و): كانات رأسية لا تتجاوز 200 مم (كانت min(d, 400) في فرع التصميم)
            val sUpper = if (ecp) 200.0 else min(d, 400.0)
            val sClamped = min(max(s, 75.0), sUpper)

            val vsActual = if (ecp) {
                asv * fyStirrup * d / sClamped / 1000.0
            } else {
                p.phiShear * asv * fyStirrup * d / sClamped / 1000.0
            }
            ShearDesign(stirrupDia, sClamped, vcWithStirrups + vsActual, legs)
        }

        if (!ecp) return vuCapacity

        // ECP 203-2025 معادلة (4-27): qu,max = 0.70·√(fcu/γc) وبحد أقصى 4.4 MPa (الجدول 4-3). إذا زاد qu عنه فالمقطع
        // صغير على القص مهما زادت الكانات: السعة تُقيَّد بـ qu,max·b·d فتظهر النسبة > 1 مع تحذير، بدلاً من الاكتفاء بتقليل التباعد.
        val quMax = min(0.70 * root, 4.4)
        val vMax = quMax * b * d / 1000.0 // kN
        val qu = Vu * 1000.0 / (b * d)
        if (qu > quMax) {
            warnings.add("إجهاد القص qu = ${String.format("%.2f", qu)} MPa أكبر من qu,max = ${String.format("%.2f", quMax)} MPa (معادلة 4-27): زد أبعاد المقطع أو fcu")
        }
        return vuCapacity.copy(capacity = min(vuCapacity.capacity, vMax))
    }

    /**
     * Stirrup legs. ECP 203-2025 §4-2-2-1-6 (ب): b >= 400 mm or b > h
     * -> at least 4 legs, leg spacing <= 250 mm: legs = max(4, ceil(innerWidth/250) + 1),
     * innerWidth = b - 2·cover. ACI/SBC have no equivalent item: 2 legs.
     */
    internal fun stirrupLegs(code: DesignCode, b: Double, h: Double, cover: Double): Int {
        if (code != DesignCode.ECP) return 2
        if (!(b >= 400.0 || b > h)) return 2
        val innerWidth = max(b - 2.0 * cover, 0.0)
        return max(4, ceil(innerWidth / 250.0).toInt() + 1)
    }
}

private data class ShearDesign(val dia: Double, val spacing: Double, val capacity: Double, val legs: Int)

/** Helper data class for returning multiple values */
private data class Tuple4<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)

/** The label for a member the modeler did not name, in the language the page is in. */
private fun memberLabel(id: Int): String =
    if (LocaleHelper.isArabic()) "عضو $id" else "Member $id"
