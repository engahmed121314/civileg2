package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import com.civileg.app.domain.calculations.beam.BeamDeepClassification
import com.civileg.app.domain.calculations.beam.BeamRowFit
import com.civileg.app.domain.calculations.beam.EcpCrackWidth
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.usecases.AnalyzeRebarInventory
import kotlin.math.*

class ECPAdvancedBeam {
    
    private val baseBeam = ECPBeam()

    companion object {
        private const val GAMMA_C = 1.5
        private const val GAMMA_S = 1.15
        private const val COVER = 50.0  // mm - غطاء خرساني + كانة

        /**
         * The basis sentence the sheet carries, written once because four design paths print it.
         *
         * Crack width and deflection are read on the loads the section carries in service; the design moments and the
         * reinforcement are the factored ones. Without the sentence a reader cannot tell which moment a width came
         * from, and this engine used to feed the factored moment to both checks.
         */
        private const val SERVICEABILITY_BASIS =
            "Serviceability: crack width and deflection are checked on the service load (dead + live, unfactored); " +
                "the design moments and the reinforcement are the factored ones."

        private const val MIN_SLAB_ON_SHEAR = 80.0  // mm - ECP 203 clause 6-3-1-8
        private const val E_S = 200000.0  // MPa - معامل مرونة الحديد
    }

    /**
     * Moment coefficient entry: location, Arabic description, coefficient, isPositive
     */
    private data class MomentCoefficientEntry(
        val location: String,
        val description: String,
        val coeff: Double,
        val isPositive: Boolean
    )

    /**
     * نتيجة تصميم الالتواء
     */
    data class TorsionReinforcementResult(
        val designTorque: Double,          // kN.m - عزم اللي التصميمي
        val thresholdTorque: Double,       // kN.m - عزم اللي الحرج
        val torsionRequired: Boolean,      // هل يلزم تصميم الالتواء؟
        val stirrupAreaPerLeg: Double,     // mm² - مساحة الكانة لكل فرع
        val stirrupSpacing: Double,        // mm - تباعد الكانات
        val additionalLongitudinalArea: Double, // mm² - مساحة الحديد الطولي الإضافي
        val longitudinalBars: Int,         // عدد الأسياخ الطولية الإضافية
        val longitudinalDiameter: Double,  // mm - قطر الحديد الطولي الإضافي
        val aoh: Double,                   // mm² - مساحة المضلع المحاط بمحور الكانات
        val ao: Double,                    // mm² - المساحة الفعالة (0.85 × Aoh)
        val ph: Double,                    // mm - محيط محور الكانات
        val isSafe: Boolean,
        val codeReference: String,
        val warnings: List<String> = emptyList()
    )

    /**
     * تصميم متقدم للكمرة المستطيلة حسب الكود المصري ECP 203.
     *
     * Refuses every section type but RECTANGULAR. The T and L bodies below are complete and tested but
     * unreachable: no page collects a flange width or thickness, so nothing calls them except their own
     * row-fit recursion. Wiring them is a product decision, not a repair, so until then the requested
     * type is refused by name rather than echoed into a rectangular design.
     */
    /**
     * The factored load for a combination, from the code's own equations rather than an averaged factor.
     *
     * ECP 203-2025 clause 3-2-3-1-1 item ب: Eq [3-1] is U = 1.40 D.L. + 1.60 L.L., and Eq [3-2],
     * U = 1.50 (D.L. + L.L.), is permitted ONLY where the live load does not exceed 75 per cent of the dead load.
     *
     * This engine applied LoadCombination.getFactorForCode, whose 1.50 is the RATIO (1.4 D + 1.6 L) / (D + L) at
     * D = L - a number for turning a factored load back into a service one - as a factor on (D + L) for every case.
     * At D = L the two agree exactly, which is why it read as right; the lighter the dead load against the live, the
     * further it falls below Eq [3-1], and the error is in the unsafe direction. At L = 6 D the design load was
     * 10.5 D against the code's 11.0 D, 4.5 per cent light.
     *
     * Eq [3-2] is kept where the print permits it, so a dead-heavy beam keeps the load it had; a live-heavy beam now
     * gets Eq [3-1]. The other combinations keep their existing factors: this engine takes no wind or earthquake
     * input, so it cannot form the equations those factors stand for.
     */
    internal fun factoredLoadKnPerM(deadLoad: Double, liveLoad: Double, loadCombination: LoadCombination): Double {
        if (loadCombination != LoadCombination.DEAD_LIVE) {
            return (deadLoad + liveLoad) * loadCombination.getFactorForCode(DesignCode.ECP)
        }
        // "إذا كان الحمل الحي لا يزيد على 75% من قيمة الأحمال الدائمة" - the print's own condition on Eq [3-2].
        return if (liveLoad <= 0.75 * deadLoad) 1.5 * (deadLoad + liveLoad) else 1.4 * deadLoad + 1.6 * liveLoad
    }

    /** What the load combination above the result stands on, for the notes a reader meets. A plain val: this is a
     *  class, not an object, and a const val is only legal at top level or in an object or companion. */
    private val LOAD_COMBINATION_NOTE =
        "Load combination: ECP 203 Eq [3-1], U = 1.40 D.L. + 1.60 L.L.; Eq [3-2], U = 1.50 (D.L. + L.L.), is used " +
            "only where the print permits it - when the live load does not exceed 75 per cent of the dead load"

    fun designBeam(
        beamType: BeamType,
        sectionType: BeamSectionType,
        fcu: Double,
        fy: Double,
        deadLoad: Double,     // kN/m
        liveLoad: Double,     // kN/m
        width: Double,        // mm
        depth: Double,        // mm
        inventory: RebarInventory?,
        loadCombination: LoadCombination,
        /** ECP Table 4-11 class of the tension surface. Null is an unanswered input, not the mildest class. */
        exposureClass: EcpExposureClass? = null
    ): AdvancedBeamResult {
        // The engine designs one shape. Refusing the others by name is the point: echoing the
        // requested type into the result would stamp a T-Section on a rectangular design.
        require(sectionType == BeamSectionType.RECTANGULAR) {
            "The app does not design a ${sectionType.displayName} on this page: the advanced beam designs a rectangular section only / " +
                "لا يصمم التطبيق مقطع ${sectionType.displayName} في هذه الصفحة: تصميم الكمرة المتقدم لمقطع مستطيل فقط"
        }

        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        // The flexure and shear designs below use d = depth - COVER; a section no deeper than the cover has none.
        require(depth > COVER) { "depth must exceed the ${COVER.toInt()} mm cover assumed by this beam design" }
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.notNull("beamType", beamType)
        InputGuard.notNull("loadCombination", loadCombination)

        // ECP 203 6-3-2-1, Eq [6-28]: a beam whose effective span to effective depth is at or below 4.0 is a deep
        // beam, and this engine designs ordinary beams only. It refuses rather than design one as ordinary, because
        // the sheet it would print would look complete for a member the code sends to a strut-and-tie method.
        // d is the same depth - COVER the flexure and shear below use, so raising the constant cannot leave the
        // deep-beam ratio reading a depth the design no longer uses.
        val deepVerdict = BeamDeepClassification.classify(DesignCode.ECP, beamType, depth, depth - COVER)
        require(deepVerdict.hasDepth) { BeamDeepClassification.noDepth(deepVerdict) }
        require(!deepVerdict.isDeep) { BeamDeepClassification.refusal(deepVerdict) }

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        
        // الحمل الكلي الموزع (Ultimate Load)
        val totalLoad = factoredLoadKnPerM(deadLoad, liveLoad, loadCombination)
        codeNotes.add(LOAD_COMBINATION_NOTE)
        
        // حساب القوى القصوى بناءً على نوع الكمرة
        val maxMoment = beamType.getMaxMoment(totalLoad)
        val maxShear = beamType.getMaxShear(totalLoad)

        // The serviceability checks below are not designed against the factored load: crack width and deflection are
        // read on the loads the section carries in service. The factored load designs the section; these two check it,
        // and this engine used to hand them the factored load, so a beam that is fine in service could fail here and a
        // crack width was printed on a load the section never sees.
        val serviceLoad = deadLoad + liveLoad
        val serviceMoment = beamType.getMaxMoment(serviceLoad)
        
        // تصميم الانحناء (Flexure Design)
        val flexureResult = baseBeam.calculateFlexureReinforcement(
            fcu, fy, width, depth - COVER, depth, maxMoment, loadCombination
        )
        
        // تصميم القص (Shear Design)
        val shearResult = baseBeam.calculateShearReinforcement(
            fcu, fy, width, depth - COVER, maxShear, 0.0, loadCombination
        )
        
        // التحقق من الانحراف (Deflection Check)
        val span = when (beamType) {
            is BeamType.SimplySupported -> beamType.span
            is BeamType.Fixed -> beamType.span
            is BeamType.Cantilever -> beamType.length
            is BeamType.Continuous -> beamType.spans.maxOrNull() ?: 1.0
            else -> 5.0
        }
        // The shape, the moment the cracked section is read at and the limit all follow the member type
        // (ECP 203 deflection limits, Eq 4-74 for beams and slabs and Eq 4-75 for a cantilever).
        val deflectionMember = when (beamType) {
            is BeamType.Cantilever -> DeflectionMember.CANTILEVER
            is BeamType.Fixed -> DeflectionMember.FIXED
            is BeamType.Continuous -> DeflectionMember.CONTINUOUS
            else -> DeflectionMember.SIMPLY_SUPPORTED
        }
        val deflectionCheck = checkDeflection(
            span, depth, fcu, serviceLoad, width, flexureResult,
            member = deflectionMember, sustainedLoad = deadLoad
        )
        
        // تحليل المخزون (Inventory Analysis)
        val inventoryAnalysis = inventory?.let { inv ->
            analyzeBeamInventory(flexureResult, span, inv)
        }
        
        // التحقق من عرض الشروخ (Crack Width)
        val crackWidth = checkCrackWidth(flexureResult, fcu, serviceMoment, width, depth, depth - COVER, exposureClass)
        
        // التحقق من طول التماسك (Development Length)
        val devLength = checkDevelopmentLength(flexureResult, fcu, fy)
        
        codeNotes.add(CodeReference.ECP.BEAM_FLEXURE)
        codeNotes.add(CodeReference.ECP.BEAM_SHEAR)
        codeNotes.add("Beam Type: ${beamType.displayName}")
        codeNotes.add(SERVICEABILITY_BASIS)
        
        return AdvancedBeamResult(
            beamType = beamType,
            sectionType = sectionType,
            flexureResult = flexureResult,
            shearResult = shearResult,
            deflectionCheck = deflectionCheck,
            momentDiagram = generateMomentDiagram(beamType, totalLoad),
            shearDiagram = generateShearDiagram(beamType, totalLoad),
            inventoryAnalysis = inventoryAnalysis,
            crackWidthCheck = crackWidth,
            developmentLengthCheck = devLength,
            warnings = warnings + flexureResult.warnings,
            // The English twin travels with the list it mirrors: the card prints `warnings`, the exports read this.
            warningsEn = flexureResult.warningsEn,
            codeNotes = codeNotes
        )
    }

    // ═══════════════════════════════════════════════════════════════════
    //  1. تصميم كمرة T - T-Section Beam Design per ECP 203-2025 4-2-1-2-هـ
    // ═══════════════════════════════════════════════════════════════════

    /** ECP 203-2025 clause 6-3-1-8: which of the two printed equations applies to the section. */
    enum class FlangeEquation(val divisor: Double, val slabTermFactor: Double, val clauseRef: String) {
        T_SECTION(5.0, 16.0, "Eq [6-27a]"),
        L_SECTION(10.0, 6.0, "Eq [6-27b]")
    }

    /** ECP 203-2025 clause 6-3-1-8: the continuity case that sets L2, the distance between contraflexure points. */
    enum class FlangeContinuity(val l2Factor: Double, val label: String) {
        SIMPLY_SUPPORTED(1.0, "simply supported, L2 = span"),
        CONTINUOUS_ONE_END(0.80, "continuous at one end, L2 = 0.80 span"),
        CONTINUOUS_BOTH_ENDS(0.70, "continuous at both ends, L2 = 0.70 span")
    }

    /** Effective flange width with the term that governed it, and the note the page prints. */
    data class FlangeWidth(val value: Double, val governing: String, val note: String)

    /**
     * Effective flange width of a T- or L-section: ECP 203-2025 clause 6-3-1-8.
     * The printed clause gives two equations, each the smaller of a slab term and a span term, with b the
     * web width and t_s the slab thickness: Eq [6-27a] for a T section takes the smaller of 16 t_s + b and
     * L2/5 + b, and Eq [6-27b] for an L section takes the smaller of 6 t_s + b and L2/10 + b. Both the
     * slab coefficient and the divisor change with the shape; only the divisor did here until now, which
     * gave an L section the T section's 16 t_s.
     * This engine applies Eq [6-27a] to a T section and Eq [6-27b] to an L section, the pairing the sheet
     * reads as with the divisors in that order.
     * L2 is the distance between the two points of contraflexure: the span where the beam is simply
     * supported, 0.80 of the span where it is continuous at one end and 0.70 where it is continuous at both.
     * The where-block of the clause also caps the width at b plus half the distance between the two adjacent
     * beams, and requires t_s of at least 80 mm where the slab is counted on shear.
     */
    fun effectiveFlangeWidth(
        flangeWidth: Double,
        flangeThickness: Double,
        webWidth: Double,
        spanMm: Double,
        equation: FlangeEquation,
        continuity: FlangeContinuity,
        adjacentBeamsSpacingMm: Double,
        slabCountedOnShear: Boolean
    ): FlangeWidth {
        require(adjacentBeamsSpacingMm > 0.0) {
            "adjacent beam spacing is required: ECP 203 clause 6-3-1-8 caps the effective flange width at b plus half that spacing"
        }
        if (slabCountedOnShear) {
            require(flangeThickness >= MIN_SLAB_ON_SHEAR) {
                "slab counted on shear: ECP 203 clause 6-3-1-8 requires a slab thickness of at least $MIN_SLAB_ON_SHEAR mm"
            }
        }
        val l2 = spanMm * continuity.l2Factor
        val bySpan = l2 / equation.divisor + webWidth
        val byFlange = equation.slabTermFactor * flangeThickness + webWidth
        val byAdjacent = webWidth + adjacentBeamsSpacingMm / 2.0
        val candidates = listOf(
            "b" to flangeWidth,
            "L2/${equation.divisor.toInt()}+b" to bySpan,
            "${equation.slabTermFactor.toInt()}ts+b" to byFlange,
            "b+s/2" to byAdjacent
        )
        val value = candidates.minOf { it.second }
        val governing = candidates.filter { it.second == value }.joinToString(" and ") { it.first }
        val note = "b_eff = min(b, L2/${equation.divisor.toInt()}+b, ${equation.slabTermFactor.toInt()}ts+b, b+s/2) = min(" +
            "%.0f, %.0f, %.0f, %.0f) = %.0f mm (governed by %s)".format(
                flangeWidth, bySpan, byFlange, byAdjacent, value, governing
            )
        return FlangeWidth(value, governing, note)
    }

    /**
     * تصميم كمرة بمقطع T حسب الكود المصري ECP 203-2025 البند 4-2-1-2-هـ
     * 
     * @param beamType نوع الكمرة
     * @param flangeWidth mm - عرض الشفة (b)
     * @param flangeThickness mm - سمك الشفة (hf)
     * @param webWidth mm - عرض الجذع (bw)
     * @param webDepth mm - عمق الجذع
     * @param fcu MPa - مقاومة الخرسانة
     * @param fy MPa - إجهاد خضوع الحديد
     * @param deadLoad kN/m
     * @param liveLoad kN/m
     * @param inventory مخزون الحديد
     * @param loadCombination مجموعة التحميل
     * @return AdvancedBeamResult مع sectionType = T_SECTION
     *
     * Unreachable from the app: [designBeam] refuses every section type but RECTANGULAR, and no page
     * collects a flange width or thickness, so the only caller is this function's own row-fit recursion.
     * Kept because it is complete and tested; wiring it needs inputs the page does not have, which is a
     * product decision rather than a repair.
     */
    fun designTBeam(
        beamType: BeamType,
        flangeWidth: Double,
        flangeThickness: Double,
        webWidth: Double,
        webDepth: Double,
        fcu: Double, fy: Double,
        deadLoad: Double, liveLoad: Double,
        inventory: RebarInventory?,
        loadCombination: LoadCombination,
        continuity: FlangeContinuity,
        adjacentBeamsSpacingMm: Double,
        slabCountedOnShear: Boolean = false,
        /** Steel-centroid shift from a multi-row layout (mm); set by the function itself when it runs again. */
        dShiftMm: Double = 0.0,
        fitPass: Int = 0,
        /** ECP Table 4-11 class of the tension surface. Null is an unanswered input, not the mildest class. */
        exposureClass: EcpExposureClass? = null
    ): AdvancedBeamResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("flangeWidth", flangeWidth)
        InputGuard.positive("flangeThickness", flangeThickness)
        InputGuard.positive("webWidth", webWidth)
        InputGuard.positive("webDepth", webDepth)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.notNull("loadCombination", loadCombination)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val totalLoad = factoredLoadKnPerM(deadLoad, liveLoad, loadCombination)
        codeNotes.add(LOAD_COMBINATION_NOTE)
        val maxMoment = beamType.getMaxMoment(totalLoad)
        val maxShear = beamType.getMaxShear(totalLoad)

        // Service load and service moment for the two serviceability checks; the factored pair above designs.
        val serviceLoad = deadLoad + liveLoad
        val serviceMoment = beamType.getMaxMoment(serviceLoad)

        val totalDepth = flangeThickness + webDepth
        val d = totalDepth - COVER - dShiftMm  // العمق الفعال (dShiftMm: steel centroid shift when the bars need >1 row)
        val Mu = maxMoment * 1e6   // kN.m → N.mm

        // ── عرض الشفة الفعال حسب ECP 203-2025 البند 6-3-1-8، مع.[6-27a] ──
        val span = when (beamType) {
            is BeamType.SimplySupported -> beamType.span
            is BeamType.Fixed -> beamType.span
            is BeamType.Cantilever -> beamType.length
            is BeamType.Continuous -> beamType.spans.maxOrNull() ?: 1.0
            else -> 5.0
        }
        val spanMm = span * 1000.0
        val flange = effectiveFlangeWidth(
            flangeWidth, flangeThickness, webWidth, spanMm,
            FlangeEquation.T_SECTION, continuity, adjacentBeamsSpacingMm, slabCountedOnShear
        )
        val beff = flange.value

        codeNotes.add("ECP 203: clause 6-3-1-8, ${FlangeEquation.T_SECTION.clauseRef} (effective flange width, ${continuity.label})")
        codeNotes.add(flange.note)

        if (beff < flangeWidth) {
            warnings.add("عرض الشفة الفعال (${beff.toInt()} مم) أقل من العرض الكلي (${flangeWidth.toInt()} مم)")
        }

        // ── K-method لتحديد موقع المحور المحايد ──
        val fc = 0.67 * fcu / GAMMA_C
        val fs = fy / GAMMA_S

        // K_bal باستخدام bw (عرض الجذع) وليس b
        val K_bal_bw = (0.67 / GAMMA_C) * calculateAOverDBal(fy) * (1.0 - calculateAOverDBal(fy) / 2.0)
        val K_bw = Mu / (fcu * webWidth * d * d)

        codeNotes.add("K_bal (bw=${webWidth.toInt()}mm) = ${"%.4f".format(K_bal_bw)}")
        codeNotes.add("K (bw=${webWidth.toInt()}mm) = ${"%.4f".format(K_bw)}")

        // حساب عمق كتلة الإجهاد التجريبي باستخدام bw
        val a_trial = if (K_bw > 0) {
            d * (1.0 - sqrt(1.0 - 2.0 * K_bw * 1.25 * GAMMA_C / 0.67))
        } else {
            0.0
        }

        // ── التحقق: هل المحور المحايد في الشفة أم الجذع؟ ──
        val neutralAxisInFlange = a_trial <= flangeThickness

        val astRequired: Double
        if (neutralAxisInFlange) {
            // المحور المحايد في الشفة → يُصمم كمقطع مستطيل بعرض b = beff
            codeNotes.add("Neutral axis in FLANGE (a=${"%.1f".format(a_trial)}mm ≤ hf=${"%.0f".format(flangeThickness)}mm)")
            codeNotes.add("Design as rectangular beam with b = b_eff = ${beff.toInt()} mm")

            val K = Mu / (fcu * beff * d * d)
            val leverArm = if (0.25 - K / 0.893 > 0) {
                d * (0.5 + sqrt(0.25 - K / 0.893))
            } else {
                d * 0.7
            }
            astRequired = Mu / (fs * leverArm)
        } else {
            // المحور المحايد في الجذع → تجزئة الحساب: شفة + جذع
            codeNotes.add("Neutral axis in WEB (a=${"%.1f".format(a_trial)}mm > hf=${"%.0f".format(flangeThickness)}mm)")
            codeNotes.add("Design as T-section: flange part + web part")

            // قوة الشفة: Cf = 0.85×fcu×(b-bw)×hf
            val Cf = fc * (beff - webWidth) * flangeThickness
            // عزم الشفة: Mf = Cf × (d - hf/2)
            val Mf = Cf * (d - flangeThickness / 2.0)
            // تسليح الشفة: As_flange = Cf / (fy/γs)
            val As_flange = Cf / fs

            codeNotes.add("Cf (flange) = ${"%.0f".format(Cf)} N")
            codeNotes.add("Mf (flange) = ${"%.0f".format(Mf / 1e6)} kN.m")
            codeNotes.add("As_flange = ${"%.0f".format(As_flange)} mm²")

            // العزم المتبقي للجذع
            val M_web = Mu - Mf
            if (M_web < 0) {
                // الشفة وحدها تكفي (لا يحدث عملياً لكن للسلامة)
                astRequired = As_flange
            } else {
                // تصميم الجذع بطريقة K مع b = bw
                val K_web = M_web / (fcu * webWidth * d * d)
                val leverArm_web = if (0.25 - K_web / 0.893 > 0) {
                    d * (0.5 + sqrt(0.25 - K_web / 0.893))
                } else {
                    warnings.add("تحذير: المقطع شبه مفرط التسليح - فكر في زيادة الأبعاد")
                    d * 0.7
                }
                val As_web = M_web / (fs * leverArm_web)

                codeNotes.add("M_web (remaining) = ${"%.2f".format(M_web / 1e6)} kN.m")
                codeNotes.add("As_web = ${"%.0f".format(As_web)} mm²")
                astRequired = As_flange + As_web
            }
        }

        // ── تطبيق الحدود الدنيا والعليا ──
        val Ag = webWidth * d
        // ECP 203-2025 4-2-1-2-ح item 1 through [EcpMinSteel.minimumArea]: Eq 4-9 on b x d is a threshold, the
        // minimum is 1.3 x the CALCULATED steel and not above Eq 4-9, and the percentage floor sits under both. This
        // engine took Eq 4-9 as the minimum itself, so it over-reinforced wherever the calculated steel was light.
        // The percentage floors are a share of the actual concrete area Ac, which for a T or I beam is b x (the total
        // depth); Eq 4-9 stays on b x d. Passing d for both read the floors on the effective depth, under by h/d.
        val minSteel = EcpMinSteel.minimumArea(astRequired, webWidth, d, totalDepth, fcu, fy)
        val maxSteel = 0.04 * Ag   // 4%
        val finalAst = astRequired.coerceIn(minSteel, maxSteel)
        if (astRequired > maxSteel) warnings.add("Required steel ${"%.0f".format(astRequired)} mm² exceeds the 4% maximum ${"%.0f".format(maxSteel)} mm²: over-reinforced section, enlarge it. The steel shown is limited to the maximum and is not a design.")

        if (astRequired < minSteel) {
            codeNotes.add("Minimum reinforcement applied: ρ_min = ${"%.3f".format(minSteel / Ag * 100)}% of b d, As,min = ${"%.0f".format(minSteel)} mm²")
        }

        // ── اختيار الأسياخ ──
        // Bars by the web width in rows (the design reference, via BeamBarLayout). dia 12..25 only:
        // the old list (14, 28, 32 mm) and the count cap of 12 had no source. When the bars need more than one row the steel
        // centroid moves up: d is reduced by that shift and the whole design is run again with it.
        val pick = BeamRowFit.select(BeamBarLayout.Code.ECP, webWidth, finalAst, COVER, BeamBarLayout.DIAMETERS, 6)
        val rowShift = BeamRowFit.shiftMm(pick.layout)
        if (abs(rowShift - dShiftMm) > 0.5 && fitPass < 5) {
            return designTBeam(beamType, flangeWidth, flangeThickness, webWidth, webDepth, fcu, fy, deadLoad, liveLoad, inventory, loadCombination, continuity, adjacentBeamsSpacingMm, slabCountedOnShear, dShiftMm = rowShift, fitPass = fitPass + 1, exposureClass = exposureClass)
        }
        val fitConverged = abs(rowShift - dShiftMm) <= 0.5
        val layoutOk = fitConverged && pick.layout.ok
        val selectedDia = pick.dia.toDouble()
        val barArea = PI * selectedDia * selectedDia / 4
        val numBars = pick.count
        val astProvided = numBars * barArea
        if (pick.layout.problem == null) codeNotes.add("Bar layout: ${pick.layout.sentence}") else warnings.add(pick.layout.problem)
        if (dShiftMm > 0.5) codeNotes.add("Bars need ${pick.layout.rows.size} rows: d reduced by ${"%.0f".format(dShiftMm)} mm to the steel centroid and the design repeated with it")
        if (!fitConverged) warnings.add("The bar rows and the effective depth do not settle: more steel needs more rows, which lowers d. The section is too small for this moment; the numbers shown are not a design.")

        // ── تصميم القص ──
        val shearResult = baseBeam.calculateShearReinforcement(
            fcu, fy, webWidth, d, maxShear, 0.0, loadCombination
        )

        // ── التحقق من الانحراف ──
        val dummyFlexResult = ReinforcementResult(
            astRequired = finalAst, astProvided = astProvided,
            barDiameter = selectedDia, numberOfBars = numBars,
            tiesDiameter = 0.0, tiesSpacing = 0.0,
            isSafe = layoutOk && astRequired <= maxSteel, utilizationRatio = finalAst / astProvided,
            // A layout that does not fit is a refused row, not a bar count with a warning beside it: barString prints
            // this sentence in place of the count, and the schedule skips the row. astProvided and numberOfBars stay as
            // computed because the deflection, crack and development checks below are computed from this same object.
            placeable = layoutOk,
            placementProblem = if (layoutOk) null else (pick.layout.problem
                ?: "the bar rows and the effective depth do not settle: the section is too small for this moment"),
            // bars sit in the web, in rows: spacing of the first row across the web width (was b_eff, the flange width)
            spacing = if (pick.layout.rows[0] > 1) (webWidth - 2 * COVER) / (pick.layout.rows[0] - 1) else 0.0
        )
        val deflectionCheck = checkDeflection(
            span, totalDepth, fcu, serviceLoad, webWidth, dummyFlexResult, sustainedLoad = deadLoad
        )

        // ── تحليل المخزون ──
        val inventoryAnalysis = inventory?.let { inv ->
            analyzeBeamInventory(dummyFlexResult, span, inv)
        }

        // ── التحقق من الشروخ ──
        val crackWidth = checkCrackWidth(dummyFlexResult, fcu, serviceMoment, webWidth, totalDepth, d, exposureClass)
        val devLength = checkDevelopmentLength(dummyFlexResult, fcu, fy)

        codeNotes.add(CodeReference.ECP.BEAM_FLEXURE)
        codeNotes.add(CodeReference.ECP.BEAM_SHEAR)
        codeNotes.add("As_total = ${"%.0f".format(finalAst)} mm² → ${numBars}Ø${selectedDia.toInt()} (${"%.0f".format(astProvided)} mm²)")
        codeNotes.add("T-Section: b_eff=${beff.toInt()}, bw=${webWidth.toInt()}, hf=${flangeThickness.toInt()}, h=${totalDepth.toInt()} mm")
        codeNotes.add(SERVICEABILITY_BASIS)

        return AdvancedBeamResult(
            beamType = beamType,
            sectionType = BeamSectionType.T_SECTION,
            flexureResult = dummyFlexResult,
            shearResult = shearResult,
            deflectionCheck = deflectionCheck,
            momentDiagram = generateMomentDiagram(beamType, totalLoad),
            shearDiagram = generateShearDiagram(beamType, totalLoad),
            inventoryAnalysis = inventoryAnalysis,
            crackWidthCheck = crackWidth,
            developmentLengthCheck = devLength,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ═══════════════════════════════════════════════════════════════════
    //  2. تصميم كمرة L - L-Section Beam Design
    // ═══════════════════════════════════════════════════════════════════

    /**
     * تصميم كمرة بمقطع L حسب الكود المصري ECP 203
     * 
     * @param beamType نوع الكمرة
     * @param flangeWidth mm - عرض الشفة
     * @param flangeThickness mm - سمك الشفة
     * @param webWidth mm - عرض الجذع
     * @param webDepth mm - عمق الجذع
     * @param fcu MPa
     * @param fy MPa
     * @param deadLoad kN/m
     * @param liveLoad kN/m
     * @param inventory مخزون الحديد
     * @param loadCombination مجموعة التحميل
     * @return AdvancedBeamResult مع sectionType = L_SECTION
     *
     * Unreachable from the app: [designBeam] refuses every section type but RECTANGULAR, and no page
     * collects a flange width or thickness, so the only caller is this function's own row-fit recursion.
     * Kept because it is complete and tested; wiring it needs inputs the page does not have, which is a
     * product decision rather than a repair.
     */
    fun designLBeam(
        beamType: BeamType,
        flangeWidth: Double,
        flangeThickness: Double,
        webWidth: Double,
        webDepth: Double,
        fcu: Double, fy: Double,
        deadLoad: Double, liveLoad: Double,
        inventory: RebarInventory?,
        loadCombination: LoadCombination,
        continuity: FlangeContinuity,
        adjacentBeamsSpacingMm: Double,
        slabCountedOnShear: Boolean = false,
        /** Steel-centroid shift from a multi-row layout (mm); set by the function itself when it runs again. */
        dShiftMm: Double = 0.0,
        fitPass: Int = 0,
        /** ECP Table 4-11 class of the tension surface. Null is an unanswered input, not the mildest class. */
        exposureClass: EcpExposureClass? = null
    ): AdvancedBeamResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("flangeWidth", flangeWidth)
        InputGuard.positive("flangeThickness", flangeThickness)
        InputGuard.positive("webWidth", webWidth)
        InputGuard.positive("webDepth", webDepth)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.notNull("loadCombination", loadCombination)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val totalLoad = factoredLoadKnPerM(deadLoad, liveLoad, loadCombination)
        codeNotes.add(LOAD_COMBINATION_NOTE)
        val maxMoment = beamType.getMaxMoment(totalLoad)
        val maxShear = beamType.getMaxShear(totalLoad)

        // Service load and service moment for the two serviceability checks; the factored pair above designs.
        val serviceLoad = deadLoad + liveLoad
        val serviceMoment = beamType.getMaxMoment(serviceLoad)

        val totalDepth = flangeThickness + webDepth
        val d = totalDepth - COVER - dShiftMm   // dShiftMm: steel centroid shift when the bars need >1 row
        val Mu = maxMoment * 1e6

        // ── عرض الشفة الفعال لكمرة L حسب ECP 203-2025 البند 6-3-1-8، مع.[6-27b] ──
        val span = when (beamType) {
            is BeamType.SimplySupported -> beamType.span
            is BeamType.Fixed -> beamType.span
            is BeamType.Cantilever -> beamType.length
            is BeamType.Continuous -> beamType.spans.maxOrNull() ?: 1.0
            else -> 5.0
        }
        val spanMm = span * 1000.0
        val flange = effectiveFlangeWidth(
            flangeWidth, flangeThickness, webWidth, spanMm,
            FlangeEquation.L_SECTION, continuity, adjacentBeamsSpacingMm, slabCountedOnShear
        )
        val beff = flange.value

        codeNotes.add("ECP 203: clause 6-3-1-8, ${FlangeEquation.L_SECTION.clauseRef} (L-section effective flange width, ${continuity.label})")
        codeNotes.add(flange.note)

        if (beff < flangeWidth) {
            warnings.add("عرض الشفة الفعال (${beff.toInt()} مم) أقل من العرض الكلي (${flangeWidth.toInt()} مم)")
        }

        // ── معامل التحميل اللاتمركزي للشفة (Eccentricity Factor) ──
        // في كمرة L، الشفة تحمل الحمل بشكل لامتمركز مما يزيد الإجهاد
        // An app allowance, not a code factor: no ECP 203 clause requiring an increase on an L section has been
        // found, and the clause this branch does cite for the L section (6-3-1-8) gives the effective flange width
        // and its cap and says nothing about one. The note says which it is, because a reader who sees a factor
        // beside the code's own numbers has no way to tell them apart otherwise.
        val eccentricityFactor = 1.1
        val Mu_eccentric = Mu * eccentricityFactor
        codeNotes.add(
            "Eccentricity factor = $eccentricityFactor (an app allowance for L-beam flange eccentricity; no ECP 203 " +
                "clause is cited for it, so the demand below is this app's, not the code's)"
        )
        codeNotes.add("M_design (with eccentricity) = ${"%.2f".format(Mu_eccentric / 1e6)} kN.m")

        // ── تصميم الانحناء بنفس طريقة كمرة T ──
        val fc = 0.67 * fcu / GAMMA_C
        val fsDesign = fy / GAMMA_S

        // التحقق من موقع المحور المحايد
        val K_bw = Mu_eccentric / (fcu * webWidth * d * d)
        val a_trial = if (K_bw > 0) {
            d * (1.0 - sqrt(max(0.0, 1.0 - 2.0 * K_bw * 1.25 * GAMMA_C / 0.67)))
        } else {
            0.0
        }

        val neutralAxisInFlange = a_trial <= flangeThickness
        val astRequired: Double

        if (neutralAxisInFlange) {
            codeNotes.add("Neutral axis in FLANGE (a=${"%.1f".format(a_trial)}mm ≤ hf=${"%.0f".format(flangeThickness)}mm)")
            val K = Mu_eccentric / (fcu * beff * d * d)
            val leverArm = if (0.25 - K / 0.893 > 0) {
                d * (0.5 + sqrt(0.25 - K / 0.893))
            } else {
                d * 0.7
            }
            astRequired = Mu_eccentric / (fsDesign * leverArm)
        } else {
            codeNotes.add("Neutral axis in WEB (a=${"%.1f".format(a_trial)}mm > hf=${"%.0f".format(flangeThickness)}mm)")
            val Cf = fc * (beff - webWidth) * flangeThickness
            val Mf = Cf * (d - flangeThickness / 2.0)
            val As_flange = Cf / fsDesign
            val M_web = Mu_eccentric - Mf

            astRequired = if (M_web <= 0) {
                As_flange
            } else {
                val K_web = M_web / (fcu * webWidth * d * d)
                val leverArm_web = if (0.25 - K_web / 0.893 > 0) {
                    d * (0.5 + sqrt(0.25 - K_web / 0.893))
                } else {
                    warnings.add("تحذير: المقطع شبه مفرط التسليح - فكر في زيادة الأبعاد")
                    d * 0.7
                }
                val As_web = M_web / (fsDesign * leverArm_web)
                As_flange + As_web
            }
        }

        // حدود التسليح
        val Ag = webWidth * d
        // 4-2-1-2-ح item 1 through [EcpMinSteel.minimumArea], the same rule as the other branch of this engine.
        // The percentage floors are a share of the actual concrete area Ac, which for a T or I beam is b x (the total
        // depth); Eq 4-9 stays on b x d. Passing d for both read the floors on the effective depth, under by h/d.
        val minSteel = EcpMinSteel.minimumArea(astRequired, webWidth, d, totalDepth, fcu, fy)
        val maxSteel = 0.04 * Ag
        val finalAst = astRequired.coerceIn(minSteel, maxSteel)
        if (astRequired > maxSteel) warnings.add("Required steel ${"%.0f".format(astRequired)} mm² exceeds the 4% maximum ${"%.0f".format(maxSteel)} mm²: over-reinforced section, enlarge it. The steel shown is limited to the maximum and is not a design.")

        if (astRequired < minSteel) {
            codeNotes.add("Minimum reinforcement applied: ρ_min = ${"%.3f".format(minSteel / Ag * 100)}% of b d, As,min = ${"%.0f".format(minSteel)} mm²")
        }

        // اختيار الأسياخ
        // Bars by the web width in rows (the design reference, via BeamBarLayout). dia 12..25 only:
        // the old list (14, 28, 32 mm) and the count cap of 12 had no source. When the bars need more than one row the steel
        // centroid moves up: d is reduced by that shift and the whole design is run again with it.
        val pick = BeamRowFit.select(BeamBarLayout.Code.ECP, webWidth, finalAst, COVER, BeamBarLayout.DIAMETERS, 6)
        val rowShift = BeamRowFit.shiftMm(pick.layout)
        if (abs(rowShift - dShiftMm) > 0.5 && fitPass < 5) {
            return designLBeam(beamType, flangeWidth, flangeThickness, webWidth, webDepth, fcu, fy, deadLoad, liveLoad, inventory, loadCombination, continuity, adjacentBeamsSpacingMm, slabCountedOnShear, dShiftMm = rowShift, fitPass = fitPass + 1, exposureClass = exposureClass)
        }
        val fitConverged = abs(rowShift - dShiftMm) <= 0.5
        val layoutOk = fitConverged && pick.layout.ok
        val selectedDia = pick.dia.toDouble()
        val barArea = PI * selectedDia * selectedDia / 4
        val numBars = pick.count
        val astProvided = numBars * barArea
        if (pick.layout.problem == null) codeNotes.add("Bar layout: ${pick.layout.sentence}") else warnings.add(pick.layout.problem)
        if (dShiftMm > 0.5) codeNotes.add("Bars need ${pick.layout.rows.size} rows: d reduced by ${"%.0f".format(dShiftMm)} mm to the steel centroid and the design repeated with it")
        if (!fitConverged) warnings.add("The bar rows and the effective depth do not settle: more steel needs more rows, which lowers d. The section is too small for this moment; the numbers shown are not a design.")

        // تصميم القص
        val shearResult = baseBeam.calculateShearReinforcement(
            fcu, fy, webWidth, d, maxShear, 0.0, loadCombination
        )

        // التحقق من الانحراف
        val dummyFlexResult = ReinforcementResult(
            astRequired = finalAst, astProvided = astProvided,
            barDiameter = selectedDia, numberOfBars = numBars,
            tiesDiameter = 0.0, tiesSpacing = 0.0,
            isSafe = layoutOk && astRequired <= maxSteel, utilizationRatio = finalAst / astProvided,
            // A layout that does not fit is a refused row, not a bar count with a warning beside it: barString prints
            // this sentence in place of the count, and the schedule skips the row. astProvided and numberOfBars stay as
            // computed because the deflection, crack and development checks below are computed from this same object.
            placeable = layoutOk,
            placementProblem = if (layoutOk) null else (pick.layout.problem
                ?: "the bar rows and the effective depth do not settle: the section is too small for this moment"),
            // bars sit in the web, in rows: spacing of the first row across the web width (was b_eff, the flange width)
            spacing = if (pick.layout.rows[0] > 1) (webWidth - 2 * COVER) / (pick.layout.rows[0] - 1) else 0.0
        )
        val deflectionCheck = checkDeflection(
            span, totalDepth, fcu, serviceLoad, webWidth, dummyFlexResult, sustainedLoad = deadLoad
        )

        val inventoryAnalysis = inventory?.let { inv ->
            analyzeBeamInventory(dummyFlexResult, span, inv)
        }
        val crackWidth = checkCrackWidth(dummyFlexResult, fcu, serviceMoment, webWidth, totalDepth, d, exposureClass)
        val devLength = checkDevelopmentLength(dummyFlexResult, fcu, fy)

        codeNotes.add(CodeReference.ECP.BEAM_FLEXURE)
        codeNotes.add(CodeReference.ECP.BEAM_SHEAR)
        codeNotes.add("As_total = ${"%.0f".format(finalAst)} mm² → ${numBars}Ø${selectedDia.toInt()} (${"%.0f".format(astProvided)} mm²)")
        codeNotes.add("L-Section: b_eff=${beff.toInt()}, bw=${webWidth.toInt()}, hf=${flangeThickness.toInt()}, h=${totalDepth.toInt()} mm")
        codeNotes.add(SERVICEABILITY_BASIS)

        return AdvancedBeamResult(
            beamType = beamType,
            sectionType = BeamSectionType.L_SECTION,
            flexureResult = dummyFlexResult,
            shearResult = shearResult,
            deflectionCheck = deflectionCheck,
            momentDiagram = generateMomentDiagram(beamType, totalLoad),
            shearDiagram = generateShearDiagram(beamType, totalLoad),
            inventoryAnalysis = inventoryAnalysis,
            crackWidthCheck = crackWidth,
            developmentLengthCheck = devLength,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ═══════════════════════════════════════════════════════════════════
    //  3. تصميم كمرة عميقة - Deep Beam Design per ECP 203-2025 Section 6-3-2
    // ═══════════════════════════════════════════════════════════════════

    /**
     * تصميم كمرة عميقة حسب الكود المصري ECP 203-2025 البند 6-3-2
     * معيار الكمرة العميقة: L/d < 4 (البحر الصافي / العمق الكلي)
     * 
     * @param span m - البحر
     * @param width mm - عرض الكمرة
     * @param depth mm - عمق الكمرة
     * @param fcu MPa
     * @param fy MPa
     * @param deadLoad kN/m
     * @param liveLoad kN/m
     * @param loadCombination مجموعة التحميل
     * @return AdvancedBeamResult (يستخدم RECTANGULAR لأن DEEP_BEAM غير موجود في الـ enum)
     *
     * Unreachable from the app: [designBeam] refuses every section type but RECTANGULAR, and no page
     * collects a flange width or thickness, so the only caller is this function's own row-fit recursion.
     * Kept because it is complete and tested; wiring it needs inputs the page does not have, which is a
     * product decision rather than a repair.
     */
    fun designDeepBeam(
        span: Double,
        width: Double,
        depth: Double,
        fcu: Double, fy: Double,
        deadLoad: Double, liveLoad: Double,
        loadCombination: LoadCombination,
        /** Steel-centroid shift from a multi-row layout (mm); set by the function itself when it runs again. */
        dShiftMm: Double = 0.0,
        fitPass: Int = 0
    ): AdvancedBeamResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("span", span)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.notNull("loadCombination", loadCombination)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val totalLoad = factoredLoadKnPerM(deadLoad, liveLoad, loadCombination)
        codeNotes.add(LOAD_COMBINATION_NOTE)
        val maxMoment = totalLoad * span * span / 8  // kN.m (بسيطة الدعم)
        val maxShear = totalLoad * span / 2          // kN

        val d = depth - COVER - dShiftMm   // dShiftMm: steel centroid shift when the bars need >1 row
        if (!(d > 0.0)) {
            throw IllegalArgumentException(
                "The deep beam depth of ${"%.0f".format(depth)} mm leaves no effective depth after the cover and the bars " +
                    "(d = ${"%.1f".format(d)} mm), so no shear capacity can be formed. Enter a larger depth."
            )
        }
        val spanToDepthRatio = span * 1000.0 / depth

        codeNotes.add("ECP 203 6-3-2: Deep Beam Design")
        codeNotes.add("L/d = ${"%.2f".format(spanToDepthRatio)} ${if (spanToDepthRatio < 4.0) "→ Deep Beam (L/d < 4)" else "→ NOT a Deep Beam (L/d ≥ 4)"}")

        if (spanToDepthRatio >= 4.0) {
            warnings.add("تحذير: L/d = ${"%.2f".format(spanToDepthRatio)} ≥ 4 - هذا ليس كمرة عميقة! استخدم تصميم الكمرات العادية")
        }

        // ── تصميم الانحناء بطريقة Strut-and-Tie المبسطة ──
        val Mu = maxMoment * 1e6
        val fc = 0.67 * fcu / GAMMA_C
        val fsDesign = fy / GAMMA_S

        // في الكمرات العميقة، ذراع العزم يكون أصغر (≈ 0.5d إلى 0.6d)
        val leverArm = d * 0.5
        var astFlexure = Mu / (fsDesign * leverArm)

        // حد أدنى للتسليح الطولي (ECP 203-2025 6-3-2-4-أ: نسبة التسليح الرئيسي لا تقل عما ورد في 4-2-1-2-ح)
        val Ag = width * d
        val minLongSteel = 0.0025 * Ag
        astFlexure = max(astFlexure, minLongSteel)

        codeNotes.add("Strut-and-Tie Model: lever arm z = 0.5d = ${"%.0f".format(leverArm)} mm")
        codeNotes.add("As_flexure = ${"%.0f".format(astFlexure)} mm² (min = ${"%.0f".format(minLongSteel)} mm²)")

        // ── التسليح الأفقي الأدنى (كلا الوجهين) ──
        // As_h ≥ 0.0025 × bw × s, وتباعد أقصى = d/2
        val maxSpacingH = d / 2.0
        val as_h_per_meter = 0.0025 * width * 1000  // mm²/m (لكل وجه)
        val stirrupDia_h = if (as_h_per_meter < 100) 8.0 else if (as_h_per_meter < 200) 10.0 else 12.0
        val stirrupArea_h = PI * stirrupDia_h * stirrupDia_h / 4
        val spacing_h = (stirrupArea_h * 1000 / as_h_per_meter).coerceIn(50.0, maxSpacingH)

        codeNotes.add("Horizontal reinforcement (each face): ρ_h = 0.0025, s_max = d/2 = ${"%.0f".format(maxSpacingH)} mm")
        codeNotes.add("Horizontal: Ø${stirrupDia_h.toInt()} @ ${"%.0f".format(spacing_h)} mm (As_h = ${"%.0f".format(as_h_per_meter)} mm²/m per face)")

        // ── التسليح الرأسي الأدنى (كلا الوجهين) ──
        // As_v ≥ 0.0015 × bw × sv, وتباعد أقصى = d/3
        val maxSpacingV = d / 3.0
        val as_v_per_meter = 0.0015 * width * 1000  // mm²/m (لكل وجه)
        val stirrupDia_v = if (as_v_per_meter < 80) 8.0 else 10.0
        val stirrupArea_v = PI * stirrupDia_v * stirrupDia_v / 4
        val spacing_v = (stirrupArea_v * 1000 / as_v_per_meter).coerceIn(50.0, maxSpacingV)

        codeNotes.add("Vertical reinforcement (each face): ρ_v = 0.0015, s_max = d/3 = ${"%.0f".format(maxSpacingV)} mm")
        codeNotes.add("Vertical: Ø${stirrupDia_v.toInt()} @ ${"%.0f".format(spacing_v)} mm (As_v = ${"%.0f".format(as_v_per_meter)} mm²/m per face)")

        // ── قدرة القص المعززة للكمرات العميقة ──
        // Vn = 0.167×√fcu × bw × d (معزز للكمرات العميقة)
        val Vu = maxShear * 1000  // N
        val Vn_concrete = 0.167 * sqrt(fcu) * width * d  // N
        val maxVn = 0.5 * sqrt(fcu) * width * d  // الحد الأقصى

        val isShearSafe = Vu <= maxVn
        if (!isShearSafe) {
            warnings.add("تحذير: إجهاد القص يتجاوز الحد الأقصى للكمرة العميقة! زد العرض أو مقاومة الخرسانة")
        }

        codeNotes.add("Deep beam shear: Vn = 0.167√fcu×bw×d = ${"%.0f".format(Vn_concrete / 1000)} kN")
        codeNotes.add("Applied Vu = ${"%.0f".format(maxShear)} kN, Vn_max = ${"%.0f".format(maxVn / 1000)} kN")

        // ── اختيار أسياخ الانحناء ──
        // Bars by the web width in rows (the design reference, via BeamBarLayout). dia 12..25 only:
        // the old list (14, 28, 32 mm) and the count cap of 12 had no source. When the bars need more than one row the steel
        // centroid moves up: d is reduced by that shift and the whole design is run again with it.
        val pick = BeamRowFit.select(BeamBarLayout.Code.ECP, width, astFlexure, COVER, BeamBarLayout.DIAMETERS, 8)
        val rowShift = BeamRowFit.shiftMm(pick.layout)
        if (abs(rowShift - dShiftMm) > 0.5 && fitPass < 5) {
            return designDeepBeam(span, width, depth, fcu, fy, deadLoad, liveLoad, loadCombination, dShiftMm = rowShift, fitPass = fitPass + 1)
        }
        val fitConverged = abs(rowShift - dShiftMm) <= 0.5
        val layoutOk = fitConverged && pick.layout.ok
        val selectedDia = pick.dia.toDouble()
        val barArea = PI * selectedDia * selectedDia / 4
        val numBars = pick.count
        val astProvided = numBars * barArea
        if (pick.layout.problem == null) codeNotes.add("Bar layout: ${pick.layout.sentence}") else warnings.add(pick.layout.problem)
        if (dShiftMm > 0.5) codeNotes.add("Bars need ${pick.layout.rows.size} rows: d reduced by ${"%.0f".format(dShiftMm)} mm to the steel centroid and the design repeated with it")
        if (!fitConverged) warnings.add("The bar rows and the effective depth do not settle: more steel needs more rows, which lowers d. The section is too small for this moment; the numbers shown are not a design.")

        // ── نتيجة القص المبسطة ──
        val shearResult = ShearReinforcementResult(
            concreteShearCapacity = Vn_concrete / 1000,
            requiredArea = as_v_per_meter,
            providedArea = stirrupArea_v * 1000 / spacing_v,
            requiredShearReinforcement = as_v_per_meter,
            providedShearReinforcement = stirrupArea_v * 1000 / spacing_v,
            stirrupDiameter = stirrupDia_v,
            stirrupSpacing = spacing_v,
            isSafe = isShearSafe,
            utilizationRatio = Vu / maxVn,
            codeNotes = listOf("Deep beam shear per ECP 203 6-3-2")
        )

        // ── الانحراف غير حرج للكمرات العميقة ──
        val deflectionResult = DeflectionCheckResult(
            immediateDeflection = 0.0,
            longTermDeflection = 0.0,
            calculatedDeflection = 0.0,
            allowableDeflection = span * 1000.0 / 250.0,
            ratio = 0.0,
            isSafe = true,
            message = "الانحراف غير حرج للكمرة العميقة (L/d < 4)",
            recommendation = "Deflection is not critical for deep beams per ECP 203 6-3-2"
        )

        val flexureResult = ReinforcementResult(
            astRequired = astFlexure,
            astProvided = astProvided,
            barDiameter = selectedDia,
            numberOfBars = numBars,
            tiesDiameter = 0.0,
            tiesSpacing = 0.0,
            isSafe = layoutOk,
            utilizationRatio = astFlexure / astProvided,
            // The refused row prints the reason instead of a count, the same rule as the two sections above.
            placeable = layoutOk,
            placementProblem = if (layoutOk) null else (pick.layout.problem
                ?: "the bar rows and the effective depth do not settle: the section is too small for this moment"),
            codeNotes = listOf(
                "Deep beam flexure per ECP 203 Section 4-2-2-7",
                "Horizontal: Ø${stirrupDia_h.toInt()} @ ${spacing_h.toInt()} mm (both faces)",
                "Vertical: Ø${stirrupDia_v.toInt()} @ ${spacing_v.toInt()} mm (both faces)"
            )
        )

        codeNotes.add("Deep beam design per ECP 203 §4-2-1-4 (l/d ≤ 4 for continuous, ≤ 5 for simple)")
        codeNotes.add("As_flexure = ${numBars}Ø${selectedDia.toInt()} (${"%.0f".format(astProvided)} mm²)")

        val beamType = BeamType.SimplySupported(span)
        return AdvancedBeamResult(
            beamType = beamType,
            sectionType = BeamSectionType.DEEP_BEAM, // ECP 203 §4-2-1-4
            flexureResult = flexureResult,
            shearResult = shearResult,
            deflectionCheck = deflectionResult,
            momentDiagram = generateMomentDiagram(beamType, totalLoad),
            shearDiagram = generateShearDiagram(beamType, totalLoad),
            inventoryAnalysis = null,
            // A deep beam gets a stated reason instead of a silently absent card.
            crackWidthCheck = CrackWidthCheckResult(
                calculatedWidth = null,
                allowableWidth = 0.30,
                notComputed = CrackWidthNotComputedReason.OUT_OF_SCOPE_FOR_SECTION,
                codeReference = "ECP 203: Section 4-4 (Crack Width Control)",
                clause = "ECP 203 Section 4-4"
            ),
            developmentLengthCheck = null,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ═══════════════════════════════════════════════════════════════════
    //  4. تصميم كمرة مستمرة - Multi-span Continuous Beam
    // ═══════════════════════════════════════════════════════════════════

    /**
     * تصميم كمرة مستمرة متعددة البحور حسب الكود المصري ECP 203 البند 4-2
     * معاملات العزوم مشابهة لـ BS 8110 Table 3.5
     * 
     * @param spans m - أطوال البحور
     * @param supportConditions ظروف التثبيت عند كل دعامة
     * @param fcu MPa
     * @param fy MPa
     * @param deadLoad kN/m
     * @param liveLoad kN/m
     * @param width mm
     * @param depth mm
     * @param inventory مخزون الحديد
     * @param loadCombination مجموعة التحميل
     * @param chapter8QualityControlAsserted the engineer's assertion that the concrete quality-control
     *        requirements of Chapter 8 are fully met. It is the only thing that opens redistribution above
     *        10%: the app cannot verify Chapter 8 and does not assume it.
     * @return قائمة نتائج لكل مقطع حرج (دعامة + وسط بحر)
     */
    fun designContinuousBeam(
        spans: List<Double>,
        supportConditions: List<EndCondition>,
        fcu: Double, fy: Double,
        deadLoad: Double, liveLoad: Double,
        width: Double, depth: Double,
        inventory: RebarInventory?,
        loadCombination: LoadCombination,
        chapter8QualityControlAsserted: Boolean = false,
        /** ECP Table 4-11 class of the tension surface. Null is an unanswered input, not the mildest class. */
        exposureClass: EcpExposureClass? = null
    ): List<AdvancedBeamResult> {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.notEmpty("spans", spans)
        InputGuard.notNull("loadCombination", loadCombination)

        val results = mutableListOf<AdvancedBeamResult>()
        val totalLoad = factoredLoadKnPerM(deadLoad, liveLoad, loadCombination)
        val serviceLoad = deadLoad + liveLoad
        val d = depth - COVER

        val continuousType = BeamType.Continuous(spans, supportConditions)
        code_notes@ for (i in spans.indices) {
            val spanSections = mutableListOf<ContinuousSection>()
            val spanLength = spans[i]
            val wL2 = totalLoad * spanLength * spanLength

            // ── معاملات العزوم حسب ECP 203 البند 4-2 (مشابه لـ BS 8110 Table 3.5) ──
            val isEndSpan = (i == 0 || i == spans.lastIndex)
            val isEndSimplySupported = if (i == 0) {
                supportConditions.getOrNull(0) != EndCondition.FIXED
            } else {
                supportConditions.getOrNull(supportConditions.size - 1) != EndCondition.FIXED
            }
            val isEndFixed = if (i == 0) {
                supportConditions.getOrNull(0) == EndCondition.FIXED
            } else {
                supportConditions.getOrNull(supportConditions.size - 1) == EndCondition.FIXED
            }
            val adjacentSpanShorter = if (i > 0 && i < spans.size) {
                spans.getOrNull(i - 1)?.let { it < spanLength } ?: false
            } else {
                false
            }

            // معاملات العزوم لكل مقطع حرج
            // [موقع, وصف, معامل العزم, إشارة]
            val momentCoefficients = mutableListOf<MomentCoefficientEntry>()

            // دعامة خارجية
            if (isEndSpan && isEndSimplySupported) {
                momentCoefficients.add(MomentCoefficientEntry("End Support", "دعامة طرفية (بسيطة)", 0.040, false))
            } else if (isEndSpan && isEndFixed) {
                momentCoefficients.add(MomentCoefficientEntry("End Support", "دعامة طرفية (ثابتة)", 0.050, false))
            }

            // وسط البحر
            if (isEndSpan) {
                val midCoeff = if (isEndSimplySupported) 0.086 else 0.063
                momentCoefficients.add(MomentCoefficientEntry("Midspan", "وسط البحر الطرفي", midCoeff, true))
            } else {
                // بحر داخلي
                val midCoeff = if (adjacentSpanShorter) 0.063 else 0.086
                momentCoefficients.add(MomentCoefficientEntry("Midspan", "وسط البحر الداخلي", midCoeff, true))
            }

            // دعامة داخلية أولى
            if (isEndSpan && i < spans.lastIndex) {
                val intCoeff = if (adjacentSpanShorter) 0.086 else 0.116
                momentCoefficients.add(MomentCoefficientEntry("1st Int. Support", "الدعامة الداخلية الأولى", intCoeff, false))
            }

            // دعامات داخلية
            if (!isEndSpan && i < spans.size) {
                val intCoeff = if (adjacentSpanShorter) 0.071 else 0.106
                momentCoefficients.add(MomentCoefficientEntry("Int. Support", "دعامة داخلية", intCoeff, false))
            }

            // ── تصميم كل مقطع حرج ──
            for ((location, description, coeff, isPositive) in momentCoefficients) {
                val moment = coeff * wL2  // kN.m
                val absMoment = abs(moment)

                if (absMoment < 0.01) continue

                // ── إعادة توزيع العزوم (Moment Redistribution) ──
                // ECP 203-2025: the clause that carries Eq [4-4] and Eq [4-5] puts a section whose moments are
                // redistributed under Table 4-2, never Table 4-1. The percentage is not the app's to choose:
                // the page gives 20% where the steel ratio falls to half the Table 4-2 mu_max, 10% at the full
                // mu_max, and the maximum between the two by proportion. The 20% end is also conditional on
                // full compliance with the concrete quality-control requirements of Chapter 8, which this app
                // cannot check, so it opens only on the engineer's assertion.
                val K = (absMoment * 1e6) / (fcu * width * d * d)
                val muMax42 = ECP2025FlexureLimits.muMaxRedistributed(fcu, fy)
                val rMax42 = ECP2025FlexureLimits.rMaxRedistributed(fy)
                val muRequired = steelRatioRequired(absMoment, fcu, fy, width, d)
                val maxRedistribution = maxRedistributionRatio(
                    muRequired = muRequired,
                    muMax42 = muMax42,
                    chapter8QualityControlAsserted = chapter8QualityControlAsserted
                )

                val redistributedMoment = absMoment * (1.0 - maxRedistribution)
                // The service moment carries the same redistribution: the factor belongs to the section the design
                // produced, not to the load level, so the service check reads the distribution the sheet shows.
                val serviceMoment =
                    if (totalLoad > 0.0) redistributedMoment * (serviceLoad / totalLoad) else 0.0
                // Rmax of Table 4-2 caps the moment the redistributed section is designed for (Eq [4-4]).
                val momentCap42 = rMax42 * fcu * width * d * d / GAMMA_C / 1e6

                // تصميم الانحناء
                val flexureResult = baseBeam.calculateFlexureReinforcement(
                    fcu, fy, width, d, depth, redistributedMoment, loadCombination
                )

                // القص القصوى عند الدعامات
                val shearAtSection = when {
                    !isPositive -> totalLoad * spanLength * 0.6  // عند الدعامات
                    else -> totalLoad * spanLength * 0.5         // عند وسط البحر (أقل)
                }
                val shearResult = baseBeam.calculateShearReinforcement(
                    fcu, fy, width, d, shearAtSection, 0.0, loadCombination
                )

                // نقاط القطع (Cutoff Points)
                val cutoffInfo = calculateCutoffPoints(spanLength, totalLoad, location, isPositive)

                // الانحراف: the span's inertia is read from every critical section once they are all designed
                // (Eq 4-72-a), so the deflection is formed after this loop and carried by each section below.

                val inventoryAnalysis = inventory?.let { inv ->
                    analyzeBeamInventory(flexureResult, spanLength, inv)
                }
                val crackWidth = checkCrackWidth(flexureResult, fcu, serviceMoment, width, depth, d, exposureClass)
                val devLength = checkDevelopmentLength(flexureResult, fcu, fy)

                val codeNotes = mutableListOf<String>()
                val sectionWarnings = mutableListOf<String>()

                codeNotes.add("ECP 203: Section 4-2 (Continuous Beam)")
                codeNotes.add("Span ${i + 1}: $description")
                codeNotes.add("Moment coefficient = $coeff (wL² = ${"%.1f".format(wL2)} kN.m)")
                codeNotes.add("M_design = ${"%.2f".format(absMoment)} kN.m")

                if (maxRedistribution > 0.0) {
                    codeNotes.add(
                        "Moment redistribution ${ "%.1f".format(maxRedistribution * 100) }% of the design moment, " +
                            "from the steel ratio mu = ${ "%.5f".format(muRequired) } against Table 4-2 mu_max = " +
                            "${ "%.5f".format(muMax42) }: M_red = ${ "%.2f".format(redistributedMoment) } kN.m"
                    )
                    codeNotes.add(
                        "Redistributed section: Table 4-2 Rmax = ${ "%.3f".format(rMax42) }, K = " +
                            "${ "%.4f".format(K) } against Rmax/γc = ${ "%.4f".format(rMax42 / GAMMA_C) } (Eq 4-4)"
                    )
                } else {
                    codeNotes.add(
                        "No moment redistribution: mu = ${ "%.5f".format(muRequired) } is not below Table 4-2 " +
                            "mu_max = ${ "%.5f".format(muMax42) }, so the Table 4-1 limits apply"
                    )
                }
                if (!isPositive) {
                    codeNotes.add("TOP reinforcement at support")
                } else {
                    codeNotes.add("BOTTOM reinforcement at midspan")
                }

                codeNotes.add(cutoffInfo)
                codeNotes.add(SERVICEABILITY_BASIS)

                if (redistributedMoment > momentCap42) {
                    sectionWarnings.add(
                        "Section exceeds Table 4-2 Rmax = ${ "%.3f".format(rMax42) } (Eq 4-4): " +
                            "Mu_red = ${ "%.2f".format(redistributedMoment) } kN.m against Rmax fcu b d²/γc = " +
                            "${ "%.2f".format(momentCap42) } kN.m; a redistributed section is outside Table 4-2 " +
                            "and compression steel per Eq 4-6/4-7 is not implemented"
                    )
                }

                spanSections.add(ContinuousSection(
                    location = location,
                    serviceMoment = serviceMoment,
                    flexure = flexureResult,
                    shear = shearResult,
                    crackWidth = crackWidth,
                    developmentLength = devLength,
                    inventory = inventoryAnalysis,
                    warnings = sectionWarnings + flexureResult.warnings,
                    codeNotes = codeNotes
                ))
            }

            // ECP 203 Eq 4-72-a: the cracked inertia of a continuous span is the midspan value averaged with the two
            // end values, 0.70 Ie(mid) + 0.15 (Ie1 + Ie2); a span continuous at one end only takes
            // 0.85 Ie(mid) + 0.15 Ie1. The single-span Branson value this engine used to hand to the continuous site
            // is not that quantity.
            val midSection = spanSections.firstOrNull { it.location == "Midspan" }
            val supportSections = spanSections.filter { it.location.contains("Support") }
            val ieMid = midSection?.let {
                effectiveInertia(deflectionSection(depth, fcu, width, it.flexure), it.serviceMoment)
            } ?: 0.0
            val ieEnds = supportSections.map {
                effectiveInertia(deflectionSection(depth, fcu, width, it.flexure), it.serviceMoment)
            }
            val ie72: Double
            val ieForm: String
            when {
                ieMid > 0.0 && ieEnds.size >= 2 -> {
                    ie72 = 0.70 * ieMid + 0.15 * (ieEnds[0] + ieEnds[1])
                    ieForm = "0.70 Ie(mid) + 0.15 (Ie1 + Ie2)"
                }
                ieMid > 0.0 && ieEnds.size == 1 -> {
                    ie72 = 0.85 * ieMid + 0.15 * ieEnds[0]
                    ieForm = "0.85 Ie(mid) + 0.15 Ie1"
                }
                else -> {
                    ie72 = 0.0
                    ieForm = ""
                }
            }
            val spanDeflection = checkDeflection(
                spanLength, depth, fcu, serviceLoad, width, midSection?.flexure,
                member = DeflectionMember.CONTINUOUS, sustainedLoad = deadLoad, ieOverride = ie72
            )
            val ieNote = if (ie72 > 0.0) {
                "Deflection: Ie = Eq 4-72-a, $ieForm = ${"%.3e".format(ie72)} mm⁴"
            } else {
                ""
            }

            for (section in spanSections) {
                results.add(AdvancedBeamResult(
                    beamType = continuousType,
                    sectionType = BeamSectionType.RECTANGULAR,
                    flexureResult = section.flexure,
                    shearResult = section.shear,
                    deflectionCheck = spanDeflection,
                    momentDiagram = generateMomentDiagram(continuousType, totalLoad),
                    shearDiagram = generateShearDiagram(continuousType, totalLoad),
                    inventoryAnalysis = section.inventory,
                    crackWidthCheck = section.crackWidth,
                    developmentLengthCheck = section.developmentLength,
                    warnings = section.warnings,
                    codeNotes = if (ieNote.isEmpty()) section.codeNotes else section.codeNotes + ieNote
                ))
            }
        }

        return results
    }

    // ═══════════════════════════════════════════════════════════════════
    //  5. مخططات العزوم والقص المُحسّنة - Enhanced Diagrams
    // ═══════════════════════════════════════════════════════════════════

    /**
     * توليد مخطط العزوم لجميع أنواع الكمرات
     * - بسيطة الدعم: M(x) = w×x×(L-x)/2
     * - ثابتة: M(x) = w×L×x/2 - w×x²/2 - w×L²/12
     * - كابولي: M(x) = -w×x²/2
     * - مستمرة: لكل بحر بمعاملات مناسبة
     * 20 نقطة لكل بحر/كمرة
     */
    private fun generateMomentDiagram(beamType: BeamType, load: Double): List<Pair<Double, Double>> {
        val points = mutableListOf<Pair<Double, Double>>()
        val numPoints = 20

        when (beamType) {
            is BeamType.SimplySupported -> {
                val L = beamType.span
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val m = load * x * (L - x) / 2.0
                    points.add(x to m)
                }
            }
            is BeamType.Fixed -> {
                val L = beamType.span
                // M(x) = w×L×x/2 - w×x²/2 - w×L²/12
                val fixedMoment = load * L * L / 12.0
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val m = load * L * x / 2.0 - load * x * x / 2.0 - fixedMoment
                    points.add(x to m)
                }
            }
            is BeamType.Cantilever -> {
                val L = beamType.length
                // M(x) = -w×x²/2 (سالب عند التثبيت)
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val m = -load * x * x / 2.0
                    points.add(x to m)
                }
            }
            is BeamType.Continuous -> {
                // توليد مخطط عزوم لكل بحر
                var cumulativeX = 0.0
                for (spanIdx in beamType.spans.indices) {
                    val L = beamType.spans[spanIdx]
                    val isEndSpan = (spanIdx == 0 || spanIdx == beamType.spans.lastIndex)
                    val isLastPoint = (spanIdx == beamType.spans.lastIndex)

                    // معاملات العزوم للكمرة المستمرة
                    val endMomentCoeff = if (spanIdx == 0) {
                        if (beamType.supportConditions.getOrNull(0) != EndCondition.FIXED) 0.0 else -0.050
                    } else {
                        -0.116
                    }
                    val midMomentCoeff = if (isEndSpan) 0.086 else 0.071
                    val farEndMomentCoeff = if (isLastPoint) {
                        if (beamType.supportConditions.lastOrNull() != EndCondition.FIXED) 0.0 else -0.050
                    } else {
                        -0.116
                    }

                    val wL2 = load * L * L
                    val mEnd = endMomentCoeff * wL2
                    val mMid = midMomentCoeff * wL2
                    val mFarEnd = farEndMomentCoeff * wL2

                    // توليد نقاط العزوم لكل بحر (تقريبي باستخدام معاملات)
                    for (i in 0..numPoints) {
                        val localX = L * i / numPoints
                        // تقريب شبه منحرفي (parabolic approximation)
                        // M(x) ≈ M_end + (M_mid - M_end) × 4×(x/L)×(1-x/L) + (M_far - M_end)×(x/L)
                        // تبسيط: M(x) ≈ M_end + (M_far - M_end)×(x/L) + 4×(M_mid - 0.5×M_end - 0.5×M_far)×(x/L)×(1-x/L)
                        val t = localX / L
                        val parabolaTerm = 4.0 * (mMid - 0.5 * mEnd - 0.5 * mFarEnd) * t * (1.0 - t)
                        val m = mEnd + (mFarEnd - mEnd) * t + parabolaTerm

                        if (i == 0 && spanIdx > 0) continue  // تجنب تكرار نقطة الدعامة
                        points.add(cumulativeX + localX to m)
                    }
                    cumulativeX += L
                }
            }
            else -> {
                // Haunched, MultiSupport, Vierendeel - تخطيط بسيط
                val L = 5.0
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    points.add(x to load * x * (L - x) / 2.0)
                }
            }
        }

        return points
    }

    /**
     * توليد مخطط القص لجميع أنواع الكمرات
     * - بسيطة الدعم: V(x) = w×(L/2 - x)
     * - ثابتة: V(x) = w×L/2 - w×x
     * - كابولي: V(x) = w×(L - x)
     * - مستمرة: لكل بحر بمعاملات مناسبة
     * 20 نقطة لكل بحر/كمرة
     */
    private fun generateShearDiagram(beamType: BeamType, load: Double): List<Pair<Double, Double>> {
        val points = mutableListOf<Pair<Double, Double>>()
        val numPoints = 20

        when (beamType) {
            is BeamType.SimplySupported -> {
                val L = beamType.span
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val v = load * (L / 2.0 - x)
                    points.add(x to v)
                }
            }
            is BeamType.Fixed -> {
                val L = beamType.span
                // V(x) = w×L/2 - w×x (خطي من +wL/2 إلى -wL/2)
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val v = load * L / 2.0 - load * x
                    points.add(x to v)
                }
            }
            is BeamType.Cantilever -> {
                val L = beamType.length
                // V(x) = w×(L - x) (من wL عند التثبيت إلى 0 عند الطرف الحر)
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val v = load * (L - x)
                    points.add(x to v)
                }
            }
            is BeamType.Continuous -> {
                var cumulativeX = 0.0
                for (spanIdx in beamType.spans.indices) {
                    val L = beamType.spans[spanIdx]
                    val isLastPoint = (spanIdx == beamType.spans.lastIndex)

                    // القص عند بداية ونهاية البحر
                    // عند الدعامات الداخلية يحدث تغير مفاجئ
                    val vStart = if (spanIdx == 0) {
                        load * L * 0.5  // دعامة طرفية
                    } else {
                        load * L * 0.55 // دعامة داخلية (أعلى بسبب الاستمرارية)
                    }
                    val vEnd = if (isLastPoint) {
                        -load * L * 0.5
                    } else {
                        -load * L * 0.55
                    }

                    for (i in 0..numPoints) {
                        val localX = L * i / numPoints
                        // V(x) خطي: V_start + (V_end - V_start) × x/L - w×x
                        val t = localX / L
                        val v = vStart + (vEnd - vStart) * t

                        if (i == 0 && spanIdx > 0) continue
                        points.add(cumulativeX + localX to v)
                    }
                    cumulativeX += L
                }
            }
            else -> {
                val L = 5.0
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    points.add(x to load * (L / 2.0 - x))
                }
            }
        }

        return points
    }

    // ═══════════════════════════════════════════════════════════════════
    //  6. حساب الانحراف المُحسّن - Enhanced Deflection Check
    // ═══════════════════════════════════════════════════════════════════

    /**
     * حساب الانحراف المُحسّن حسب الكود المصري ECP 203 البند 6-3
     * يستخدم عزم القصور الفعال (Ie) بين Ig و Icr
     * 
     * @param span m - البحر
     * @param depth mm - العمق الكلي
     * @param fcu MPa - مقاومة الخرسانة
     * @param load kN/m - الحمل الكلي
     * @param beamWidth mm - عرض الكمرة
     * @param flexResult نتيجة التسليح (اختياري لتحسين الدقة)
     */
    /** One designed critical section of a continuous span, held until the span's deflection is formed (Eq 4-72-a). */
    private data class ContinuousSection(
        val location: String,
        val serviceMoment: Double,
        val flexure: ReinforcementResult,
        val shear: ShearReinforcementResult,
        val crackWidth: CrackWidthCheckResult,
        val developmentLength: DevelopmentLengthCheckResult,
        val inventory: InventoryAnalysisResult?,
        val warnings: List<String>,
        val codeNotes: List<String>
    )

    /** The member type the deflection check is shaped by: the elastic curve, the moment the cracked section is read
     *  at, and the limit. ECP 203 puts the total deflection limit at L/250 for beams and slabs (Eq 4-74) and L/450 for
     *  cantilevers (Eq 4-75). The limit used to be L/250 for every member and the shape used to be the simply
     *  supported one for every member, which understated a cantilever by 9.6 times and loosened its limit by 1.8. */
    private enum class DeflectionMember { SIMPLY_SUPPORTED, FIXED, CANTILEVER, CONTINUOUS }

    /** Elastic deflection of a UDL on the member, in units of w L^4 / (E I). */
    private fun deflectionShape(member: DeflectionMember): Double = when (member) {
        DeflectionMember.CANTILEVER -> 1.0 / 8.0
        DeflectionMember.FIXED -> 1.0 / 384.0
        else -> 5.0 / 384.0
    }

    /** The service moment the cracked section is read at: midspan for a supported span, w L^2 / 24 at a fixed end,
     *  and w L^2 / 2 at the support of a cantilever, where the moment is largest. */
    private fun deflectionMoment(w: Double, L: Double, member: DeflectionMember): Double = when (member) {
        DeflectionMember.CANTILEVER -> w * L * L / 2.0
        DeflectionMember.FIXED -> w * L * L / 24.0
        else -> w * L * L / 8.0
    }

    /** The divisor of the total limit: L/250 for beams and slabs, L/450 for a cantilever. */
    private fun deflectionLimitDivisor(member: DeflectionMember): Double =
        if (member == DeflectionMember.CANTILEVER) 450.0 else 250.0

    /** The section constants the deflection check reads, formed once and reused for every load case of the member. */
    private class DeflectionSection(
        val Ec: Double, val Ig: Double, val Icr: Double, val Mcr: Double
    )

    private fun deflectionSection(
        depth: Double, fcu: Double, beamWidth: Double, flexResult: ReinforcementResult?
    ): DeflectionSection {
        val Ec = 4400.0 * sqrt(fcu)
        val h = depth
        // Effective depth: when the bars sit in more than one row the steel centroid is lower, so d is reduced by that
        // shift (same layout as the design, BeamBarLayout via BeamRowFit), so the check uses the same d as the design.
        val rowShift = flexResult?.takeIf { it.numberOfBars > 0 && it.barDiameter > 0 }?.let {
            BeamRowFit.shiftMm(BeamRowFit.layout(BeamBarLayout.Code.ECP, beamWidth, it.barDiameter.toInt(), it.numberOfBars, COVER))
        } ?: 0.0
        val d = depth - COVER - rowShift
        val b = beamWidth
        val Ig = b * h.pow(3) / 12.0  // mm⁴
        val yt = h / 2.0              // mm, to the extreme tension fibre
        val n = E_S / Ec
        val As = if (flexResult != null && flexResult.astProvided > 0) {
            flexResult.astProvided
        } else {
            0.01 * b * d  // 1% estimate when the caller has no bar layout
        }
        val nAs = n * As
        val discriminant = nAs * nAs + 2.0 * b * nAs * d
        val x_cr = (-nAs + sqrt(discriminant)) / b
        val Icr = b * x_cr.pow(3) / 3.0 + nAs * (d - x_cr).pow(2)
        val fr = 0.62 * sqrt(fcu)
        val Mcr = fr * Ig / yt
        return DeflectionSection(Ec, Ig, Icr, Mcr)
    }

    /** Effective inertia at the applied moment, capped at the gross value. */
    private fun effectiveInertia(sec: DeflectionSection, moment: Double): Double {
        if (moment <= 0.0 || sec.Mcr <= 0.0) return sec.Ig
        val r = (sec.Mcr / moment).pow(3).coerceAtMost(1.0)
        return min(r * sec.Ig + (1.0 - r) * sec.Icr, sec.Ig)
    }

    /**
     * Deflection of one member on the print's basis (ECP 203 deflection):
     *   immediate deflection from the service load D + L, on the member's own elastic shape and cracked inertia;
     *   the long-term increment is xi times the deflection of the SUSTAINED load, added to the immediate one
     *   (Eq 4-73; xi = 2.0 at 5 years, Fig 3-4). The engine used to multiply the whole D + L deflection by 1 + xi,
     *   which is larger than the print allows whenever the live load is not sustained;
     *   the total is checked against L/250, or L/450 for a cantilever (Eq 4-74/4-75);
     *   the live-load share, delta(D + L) - delta(D), is checked against L/360 as its own verdict (Eq 4-76/4-77).
     * D is taken as the sustained load, which the sheet states. [ieOverride] carries the averaged inertia of a
     * continuous span (Eq 4-72-a); when it is set the section's own inertia is not used.
     */
    private fun checkDeflection(
        span: Double,
        depth: Double,
        fcu: Double,
        load: Double,
        beamWidth: Double = 250.0,
        flexResult: ReinforcementResult? = null,
        xi: Double = 2.0,
        member: DeflectionMember = DeflectionMember.SIMPLY_SUPPORTED,
        sustainedLoad: Double = load,
        ieOverride: Double = 0.0
    ): DeflectionCheckResult {
        val L = span * 1000.0  // m → mm
        val sec = deflectionSection(depth, fcu, beamWidth, flexResult)
        // kN/m is numerically N/mm (1 kN/m = 1000 N / 1000 mm), so the load is used as it arrives. Dividing it by
        // 1000 here put w in kN/mm, and every deflection on the card came out a thousandth of a millimetre while the
        // limit beside it, L/250 in mm, stayed a millimetre figure, so the check passed on members that fail.
        val wService = load
        val wSustained = sustainedLoad

        fun immediate(w: Double): Double {
            val Ie = if (ieOverride > 0.0) ieOverride else effectiveInertia(sec, deflectionMoment(w, L, member))
            return deflectionShape(member) * w * L.pow(4) / (sec.Ec * Ie)
        }

        val immediateDL = immediate(wService)
        val immediateSustained = immediate(wSustained)
        val liveShare = immediateDL - immediateSustained
        val increment = xi * immediateSustained
        val total = immediateDL + increment
        val limitDivisor = deflectionLimitDivisor(member)
        val allowable = L / limitDivisor
        val liveAllowable = L / 360.0
        val ratio = total / allowable
        val totalOk = total <= allowable
        val liveOk = liveShare <= liveAllowable
        val IeShown = if (ieOverride > 0.0) ieOverride else effectiveInertia(sec, deflectionMoment(wService, L, member))

        val recommendation = when {
            !totalOk -> "زِد عمق الكمرة أو قلل نسبة التسليح"
            !liveOk -> "الانحراف الفوري من الحمل الحي يتجاوز L/360: قلل الحمل الحي أو زد العمق"
            ratio > 0.8 -> "الانحراف قريب من الحد"
            else -> "الانحراف مقبول"
        }

        val deflectionWarnings = mutableListOf<String>()
        if (IeShown < sec.Ig * 0.5) {
            deflectionWarnings.add("المقطع متشقق بدرجة كبيرة - Ie/Ig = ${"%.2f".format(IeShown / sec.Ig)}")
        }
        if (!totalOk) {
            deflectionWarnings.add(
                "الانحراف الكلي ${"%.2f".format(total)} مم يتجاوز L/${"%.0f".format(limitDivisor)} = " +
                    "${"%.2f".format(allowable)} مم بنسبة ${"%.0f".format((ratio - 1) * 100)}%"
            )
        }
        if (!liveOk) {
            deflectionWarnings.add(
                "الانحراف الفوري من الحمل الحي ${"%.2f".format(liveShare)} مم يتجاوز L/360 = " +
                    "${"%.2f".format(liveAllowable)} مم"
            )
        }

        val message = (
            "δ_i(D+L)=%.2f mm, δ_i(D)=%.2f mm, ξ·δ(D)=%.2f mm, total=%.2f mm vs L/%.0f=%.2f mm, " +
                "live share=%.2f mm vs L/360=%.2f mm, Ie/Ig=%.3f; D is the sustained load, ξ=%.1f at 5 years"
            ).format(
            immediateDL, immediateSustained, increment, total, limitDivisor, allowable,
            liveShare, liveAllowable, IeShown / sec.Ig, xi
        )

        return DeflectionCheckResult(
            immediateDeflection = immediateDL,
            longTermDeflection = total,
            calculatedDeflection = total,
            allowableDeflection = allowable,
            ratio = ratio,
            isSafe = totalOk && liveOk,
            message = message,
            recommendation = recommendation,
            warnings = deflectionWarnings,
            liveLoadDeflection = liveShare,
            liveLoadAllowable = liveAllowable,
            liveLoadOk = liveOk
        )
    }

    // ═══════════════════════════════════════════════════════════════════
    //  7. تصميم الالتواء - Torsion Design per ECP 203 Section 4-3-4
    // ═══════════════════════════════════════════════════════════════════

    /**
     * تصميم تسليح الالتواء حسب الكود المصري ECP 203 البند 4-3-4
     * 
     * @param designTorque kN.m - عزم اللي التصميمي
     * @param fcu MPa
     * @param fy MPa
     * @param width mm - عرض المقطع
     * @param depth mm - عمق المقطع
     * @param loadCombination مجموعة التحميل
     * @return TorsionReinforcementResult
     */
    fun designTorsion(
        designTorque: Double,     // kN.m
        fcu: Double, fy: Double,
        width: Double, depth: Double,
        loadCombination: LoadCombination
    ): TorsionReinforcementResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.notNull("loadCombination", loadCombination)

        // ECP 203-2025 4-2-3 (Eq 4-28, 4-57 to 4-63, printed pp.4-18, 4-43..4-47) via ECPTorsion.
        val b = min(width, depth)
        val h = max(width, depth)
        val r = ECPTorsion.design(designTorque, 0.0, b, h, COVER, fcu, fy)
        val g = r.geometry
        val thresholdKnm = r.qtuNeglectLimit * 2.0 * g.ao * g.te / 1e6
        val warnings = r.warnings.toMutableList()
        if (r.torsionNeglected) {
            return TorsionReinforcementResult(
                designTorque = designTorque, thresholdTorque = thresholdKnm, torsionRequired = false,
                stirrupAreaPerLeg = 0.0, stirrupSpacing = 200.0, additionalLongitudinalArea = 0.0,
                longitudinalBars = 0, longitudinalDiameter = 0.0,
                aoh = g.aoh, ao = g.ao, ph = g.ph, isSafe = true,
                codeReference = "Eq 4-28: qtu = ${"%.3f".format(r.qtu)} <= ${"%.3f".format(r.qtuNeglectLimit)} N/mm2, torsion neglected",
                warnings = warnings
            )
        }
        return TorsionReinforcementResult(
            designTorque = designTorque, thresholdTorque = thresholdKnm, torsionRequired = true,
            stirrupAreaPerLeg = PI * r.stirrupDia * r.stirrupDia / 4.0, stirrupSpacing = r.stirrupSpacing,
            additionalLongitudinalArea = r.aslDesign, longitudinalBars = r.longBars, longitudinalDiameter = r.longDia,
            aoh = g.aoh, ao = g.ao, ph = g.ph, isSafe = r.combinedOk,
            codeReference = "Eq 4-57, 4-58, 4-60, 4-62, 4-63 (printed 4-43 to 4-47)",
            warnings = warnings
        )
    }

    // ═══════════════════════════════════════════════════════════════════
    //  دوال مساعدة (Helper Functions)
    // ═══════════════════════════════════════════════════════════════════
    
    private fun analyzeBeamInventory(result: ReinforcementResult, span: Double, inventory: RebarInventory): InventoryAnalysisResult {
        val analyzer = AnalyzeRebarInventory()
        return analyzer.analyze(
            requiredArea = result.astRequired,
            requiredLength = result.numberOfBars * span,
            inventory = inventory,
            designCode = DesignCode.ECP,
            elementLength = span
        )
    }
    
    /**
     * ECP 203 4-3-2 crack width, one implementation for every beam shape this engine designs.
     *
     * The print form, the exposure class that sets the allowable and the Fig 4-24(a) tension-zone depth all live in
     * EcpCrackWidth; this is the adapter that hands it the section it is looking at, so the four design paths cannot
     * drift apart. A case that cannot be assessed comes back with no width and the reason, never a width of zero and
     * never a 0.30 mm limit standing in for an unanswered exposure class.
     */
    private fun checkCrackWidth(
        result: ReinforcementResult,
        fcu: Double,
        moment: Double,
        sectionWidth: Double,
        sectionDepth: Double,
        effectiveDepth: Double,
        exposureClass: EcpExposureClass?
    ): CrackWidthCheckResult = EcpCrackWidth.check(
        EcpCrackWidth.Inputs(
            sectionWidthMm = sectionWidth,
            sectionDepthMm = sectionDepth,
            effectiveDepthMm = effectiveDepth,
            steelAreaMm2 = result.astProvided,
            barDiameterMm = result.barDiameter,
            fcuMpa = fcu,
            serviceMomentKnm = moment,
            exposureClass = exposureClass
        )
    )

    private fun checkDevelopmentLength(result: ReinforcementResult, fcu: Double, fy: Double, availableLength: Double = 0.0): DevelopmentLengthCheckResult {
        // ECP 203-2025 البند ٤-٢-٥-٤-١، المعادلتان (٤-٦٦) و(٤-٦٧) والجداول ٤-٧ إلى ٤-٩: the shared RcDevelopmentLength.ecpTension.
        // Replaces fbd = 0.3*sqrt(fcu) (no gammaC, no beta, minimum 10 phi) which over-stated Ld.
        val db = result.barDiameter
        // A refused row has no bar, so it has no anchorage to check: asking ecpTension for a development length with a
        // diameter of 0 is not a check, it is an exception. The check is refused with the reason instead.
        if (db <= 0.0 || result.astProvided <= 0.0) {
            return DevelopmentLengthCheckResult(
                requiredLength = 0.0,
                availableLength = 0.0,
                isSafe = false,
                codeReference = "Not checked: the flexure row is refused, so this member has no bar to anchor"
            )
        }
        val ld_final = com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension(fcu, fy, db).length
        // No caller on this page supplies an available length, and the row used to substitute 1.5 times the required
        // length and compare the length against that - a comparison that cannot fail, carried as a pass on an
        // anchorage nobody checked. A number the app invented may not decide a verdict, so the row reports that it was
        // not assessed and says why. It returns to a verdict the day the page supplies a real embedment.
        if (availableLength <= 0.0) {
            return DevelopmentLengthCheckResult(
                requiredLength = ld_final,
                availableLength = 0.0,
                isSafe = false,
                codeReference = "4-2-5-1, Tables 4-7/4-8/4-9: not assessed - this page supplies no available " +
                    "embedment, so there is nothing to compare the required length with. The length assumes a " +
                    "straight end (Table 4-7 alpha 1.00) and no hook is checked",
                assessed = false
            )
        }

        return DevelopmentLengthCheckResult(
            requiredLength = ld_final,
            availableLength = availableLength,
            isSafe = ld_final <= availableLength,
            codeReference = "4-2-5-1, Tables 4-7/4-8/4-9: the length assumes a straight end (Table 4-7 alpha 1.00), " +
                "and no hook is checked"
        )
    }

    /**
     * حساب a/d عند التوازن (K-method)
     * a/d = 0.9 × εcu / (εcu + fy/(Es×γs))
     */
    private fun calculateAOverDBal(fy: Double): Double {
        val epsilonCu = 0.003
        val epsilonY = fy / (E_S * GAMMA_S)
        return 0.9 * epsilonCu / (epsilonCu + epsilonY)
    }

    /**
     * The steel ratio mu = As/(b d) the moment requires, from the equilibrium Eq [4-5] prints:
     * mu = (0.67 fcu/γc)(a/d)/(fy/γs), with a/d = 1 - sqrt(1 - 2 K γc/0.67) and K = Mu/(fcu b d²).
     * Beyond the singly reinforced range there is no a/d to solve, and the ratio returned is larger than any
     * tabulated mu_max, which is the answer the caller needs: no redistribution.
     */
    internal fun steelRatioRequired(moment: Double, fcu: Double, fy: Double, width: Double, d: Double): Double {
        val kDenom = fcu * width * d * d
        if (kDenom <= 0.0 || moment <= 0.0) return 0.0
        val k = moment * 1e6 / kDenom
        val discriminant = 1.0 - 2.0 * k * GAMMA_C / 0.67
        if (discriminant <= 0.0) return Double.MAX_VALUE
        val aOverD = 1.0 - sqrt(discriminant)
        return (0.67 * fcu / GAMMA_C) * aOverD / (fy / GAMMA_S)
    }

    /**
     * The largest redistribution percentage the printed rule allows for a section of steel ratio [muRequired]:
     * none above the Table 4-2 mu_max, 10% at the full mu_max, 20% at half of it, and by proportion between the
     * two. The 20% end also needs the engineer's Chapter 8 assertion, so without it the ceiling is 10%.
     */
    internal fun maxRedistributionRatio(
        muRequired: Double,
        muMax42: Double,
        chapter8QualityControlAsserted: Boolean
    ): Double {
        if (muMax42 <= 0.0) return 0.0
        val halfMuMax42 = 0.5 * muMax42
        val byProportion = when {
            muRequired <= halfMuMax42 -> 0.20
            muRequired <= muMax42 -> 0.10 + 0.10 * (muMax42 - muRequired) / (muMax42 - halfMuMax42)
            else -> 0.0
        }
        return if (chapter8QualityControlAsserted) byProportion else min(byProportion, 0.10)
    }

    /**
     * حساب نقاط القطع (Cutoff Points) لتسليح الكمرات المستمرة
     */
    private fun calculateCutoffPoints(
        spanLength: Double,
        totalLoad: Double,
        location: String,
        isPositive: Boolean
    ): String {
        return when {
            isPositive -> {
                // حديد الشد (سفلي) عند وسط البحر
                // يمتد من 0.15L إلى 0.85L تقريباً
                "Cutoff: Bottom bars extend from ${"%.2f".format(spanLength * 0.15)}m to ${"%.2f".format(spanLength * 0.85)}m from support"
            }
            location.contains("End") -> {
                // حديد الضغط (علوي) عند الدعامة الطرفية
                "Cutoff: Top bars extend ${"%.2f".format(spanLength * 0.25)}m into span from end support"
            }
            else -> {
                // حديد الضغط (علوي) عند الدعامة الداخلية
                // يمتد 0.2L في كل اتجاه
                "Cutoff: Top bars extend ${"%.2f".format(spanLength * 0.2)}m each side of interior support"
            }
        }
    }
}
