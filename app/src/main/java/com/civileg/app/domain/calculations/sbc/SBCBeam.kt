package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import com.civileg.app.domain.calculations.beam.BeamRowFit
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * تنفيذ الكود السعودي SBC 304 للكمرات — مستقل بالكامل عن ACI
 *
 * SBC 304-CR-2018 مبني على ACI 318-14 لكن مع فروقات جوهرية:
 * - تحويل المقاومة: f'c = 0.8 × fcu (مكعب → أسطوانة)
 * - مقاومة القص الخرسانية: SBC 304 22.5.6.1 مع سقف 8.3 MPa على √f'c في Vc (22.5.3.1)، ويُرفع السقف
 *   للكمرات ذات تسليح الويب الأدنى (22.5.3.2)
 * - نسبة التسليح الأدنى: ρ_min = max(0.25√f'c/fy, 1.4/fy) وفق 9.6.1.2، ومطلوبة في أي مقطع
 *   من كمرات الإطارات الخاصة (18.6.3.1)
 * - أطوال التثبيت مع اعتبارات البيئة المالحة السعودية
 * - الغطاء الخرساني (SBC 304 البند 20.6.1.3.1 وجدوله): 75 مم للصب على التربة وملامستها
 *   الدائمة لكل العناصر، و50 مم للمكشوف للجو أو الملامس للتربة بسيخ Dia 18 حتى Dia 50، و40 مم بسيخ Dia 16
 *   والأسلاك الأصغر، و40 مم لعناصر غير المكشوفة (الكمرات والأعمدة والقواعد وروابط الشد)، و20 مم للبلاطات
 *   والجوائز والحيطان غير المكشوفة بسيخ Dia 36 وأصغر. الجدول لا يحمل بيئات «مالحة» أو «شديدة التآكل» أو
 *   «ساحلية» ولا قيمة 65 مم.
 * - تصنيف البيئة في SBC 304 في الجدولين 19.3.1.1 و19.3.2.1، ويضبطان نسبة
 *   الماء/الأسمنت والمقاومة الدنيا ونوع الأسمنت، ولا يضبطان الغطاء الخرساني.
 * - تباعد الكانات الزلزالية: 18.6.4.4 يطلب الأقل من d/4 و6db لأصغر سيخ انحناء رئيسي و150 mm؛
 *   التطبيق يستخدم 100 mm مكان الـ150 (أشد منها)، ويطبّق حد 6db كلما وصل قطر السيخ، ولا يُخمَّن القطر
 *   حين لا يصل
 *
 * المراجع:
 * - SBC 304 البند 9 (الانحناء)
 * - SBC 304 البند 22 (القص)
 * - SBC 304 البند 9.3.1.1 (عمق الكمرات الأدنى بدلاً من حساب الانحراف)
 * - SBC 304 البند 25 (أطوال التثبيت)
 * - SBC 304 البند 18 (المناطق الزلزالية)
 * - SBC 304 البند 1 (متطلبات عامة)
 */
class SBCBeam : BeamDesign {

    companion object {
        // ── SBC 304 strength reduction factors: Table 21.2.1 / Table 21.2.2 ──
        private const val PHI_FLEXURE
        /** 9.7.2.3: skin reinforcement is required when h exceeds 900 mm. */
        private const val SBC_SKIN_DEPTH_MM = 900.0
        /** R9.7.2.3: No. 10 to No. 16 are typically provided; the app issues the smallest of that range. */
        private const val SBC_SKIN_BAR_MM = 10 = 0.9       // Table 21.2.2: tension-controlled, eps_t >= 0.005
        private const val PHI_SHEAR = 0.75        // Table 21.2.1 (b): shear
        private const val PHI_COMPRESSION = 0.65  // Table 21.2.2: compression-controlled, tied ("Other")

        // ── SBC 304 معاملات الخرسانة ──
        private const val LAMBDA = 1.0            // عامل الوزن للخرسانة العادية
        private const val BETA_1_DEFAULT = 0.85   // لـ f'c ≤ 28 MPa

        // ── SBC 304 متطلبات زلزالية (Section 18) ──
        private const val SBC_MIN_WIDTH_SEISMIC = 250.0   // mm — 18.6.2.1(b): bw at least the lesser of 0.3h and 250 mm
        private const val SBC_SEISMIC_MAX_STIRRUP_SPACING_FACTOR = 4.0  // d/4
        private const val SBC_SEISMIC_MAX_STIRRUP_SPACING_MM = 100.0   // mm

        /**
         * SBC 304 18.6.4.4, the most a hoop may be spaced inside a confinement zone: the least of
         * (a) d/4, (b) six times the diameter of the smallest primary flexural bar, and (c) 150 mm. The app
         * keeps its own 100 mm in place of the clause's 150, which is stricter and leaves the clause's other
         * two terms free to govern. The shear design and the seismic stirrup design both read this function,
         * so the number on the page and the number the design used cannot part company.
         *
         * A caller that does not know the flexural bar diameter passes 0 and gets the limit without the 6db
         * term, rather than a term computed from a bar size nobody chose.
         */
        fun hoopSpacingLimit(effectiveDepth: Double, smallestFlexuralBarDiaMm: Double): Double {
            val depthTerm = effectiveDepth / SBC_SEISMIC_MAX_STIRRUP_SPACING_FACTOR
            val barTerm = if (smallestFlexuralBarDiaMm > 0.0) 6.0 * smallestFlexuralBarDiaMm else Double.MAX_VALUE
            return minOf(depthTerm, barTerm, SBC_SEISMIC_MAX_STIRRUP_SPACING_MM)
        }

        // ── الحد الأدنى للتسليح: مصدر واحد لكل موضع ──
        /**
         * SBC 304 9.6.1.2: rho_min = max(0.25 sqrt(f'c)/fy, 1.4/fy). 18.6.3.1 requires at least this
         * amount at any section of a beam of a special moment frame, so the design minimum and the seismic
         * check both read this function and cannot disagree. The two terms are equal at f'c = 31.36 MPa
         * (fcu 39.2); below that the 1.4/fy term governs.
         */
        fun rhoMinFcPrime(fcPrime: Double, fy: Double): Double =
            max(0.25 * sqrt(fcPrime.coerceAtLeast(0.0)) / fy, 1.4 / fy)

        /**
         * Table 9.6.3.3: Av,min/s is the greater of 0.062 sqrt(f'c) bw/fyt and 0.35 bw/fyt, in mm2/mm.
         * The two terms are equal at f'c = 31.87 MPa (fcu 39.8); below that the 0.35 bw/fyt term governs.
         */
        fun avMinPerSpacing(fcPrime: Double, fyt: Double, bw: Double): Double =
            max(0.062 * sqrt(fcPrime.coerceAtLeast(0.0)) * bw / fyt, 0.35 * bw / fyt)

        /** 22.5.3.1 cap on sqrt(f'c) for Vc, MPa. */
        private const val MAX_SQRT_FC = 8.3

        /**
         * 22.5.3.1: the sqrt(f'c) used to calculate Vc shall not exceed 8.3 MPa unless 22.5.3.2 allows it, which
         * it does for reinforced concrete beams having minimum web reinforcement in accordance with 9.6.3.3 or
         * 9.6.4.2. Returns the value the capacity verdict may use. The cap binds only above f'c 68.9 (fcu 86.1).
         */
        fun sqrtFcForVc(fcPrime: Double, avProvidedPerMetre: Double, avMinPerMetre: Double): Double {
            val raw = sqrt(fcPrime.coerceAtLeast(0.0))
            return if (raw > MAX_SQRT_FC && avProvidedPerMetre >= avMinPerMetre) raw else min(raw, MAX_SQRT_FC)
        }

        // ── SBC 304 الغطاء الخرساني (Section 4) ──
        // Table 20.6.1.3.1, printed 165. Not exposed to weather: beams 40 mm. Exposed to weather or in
        // contact with ground: 50 mm for Dia 18 through Dia 50 bars, 40 mm for Dia 16 and smaller.
        // Cast against and permanently in contact with ground: 75 mm. The table carries no saline,
        // severe or coastal row and no 65 mm value.
        private const val SBC_COVER_INTERIOR = 40.0      // mm — not exposed to weather (beams, Table 20.6.1.3.1)
        private const val SBC_COVER_EXTERIOR = 50.0      // mm — exposed to weather, Dia 18 through Dia 50 bars

        // ── SBC 304 أطوال التثبيت (Section 12) ──
        private const val SBC_MIN_DEVELOPMENT_LENGTH = 300.0  // mm

        // ── SBC 304 قيم افتراضية سعودية ──
        private const val DEFAULT_FCU = 30.0       // MPa — أكثر درجات الخرسانة شيوعاً في السعودية
        private const val DEFAULT_FY = 420.0      // MPa — Grade 60 (السعودي)
        private const val MAX_SHEAR_SPACING = 600.0  // mm — SBC 304 Table 9.7.6.2.2
    }

    // ══════════════════════════════════════════════════════════════════════
    // 1. حساب التسليح للانحناء — SBC 304 §9
    // ══════════════════════════════════════════════════════════════════════
    override fun calculateFlexureReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        effectiveDepth: Double,
        totalDepth: Double,
        designMoment: Double,
        loadCombination: LoadCombination
    ): ReinforcementResult {
        // ── InputGuard: تحقق صارم (ADR-010) — SBC 304 §9 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("effectiveDepth", effectiveDepth)
        InputGuard.positive("totalDepth", totalDepth)
        InputGuard.nonNegative("designMoment", designMoment)
        InputGuard.notNull("loadCombination", loadCombination)

        val warnings = mutableListOf<String>()
        val warningsEn = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // ── تحويل المقاومة: f'c = 0.8 × fcu ──
        // App conversion, not a clause: SBC 304 designs on f'c and gives no cube-to-cylinder rule,
        // so f'c = 0.8 fcu is the app's choice (same statement as in calculateDoublyReinforcedBeam)
        val fc = 0.8 * fcu
        val Mu = designMoment * 1e6  // N.mm

        // ── حساب Rn ──
        // Rn = Mu / (φ × b × d²), φ from SBC 304 §21.2.2 and Table 21.2.2
        val denominator = PHI_FLEXURE * width * effectiveDepth * effectiveDepth
        val Rn = if (denominator > 0) Mu / denominator else 0.0

        // ── حساب نسبة التسليح ρ بطريقة Rn-ρ ──
        val m = if (fc > 0) fy / (0.85 * fc) else 0.0
        // 1 - 2 m Rn / fy < 0 means no singly reinforced area carries the demand at all: the moment is past the
        // peak of the section's M-As curve, so the answer is compression steel or a bigger section, never the minimum.
        val singlyReinforcedDiscriminant = if (m > 0) 1 - 2 * m * Rn / fy else -1.0
        val hasSinglyReinforcedSolution = singlyReinforcedDiscriminant >= 0
        val rho = if (hasSinglyReinforcedSolution) {
            (1 - sqrt(singlyReinforcedDiscriminant)) / m
        } else {
            0.0
        }

        // ── فحص أقصى تسليح: المقاطع المحكومة بالشد εt ≥ 0.005، φ = 0.90 طبقاً للبند 21.2.2 وجدول 21.2.2
        // وعندها c/dt = 0.375. الحد الأدنى للانفعال في الكمرات هو εt ≥ 0.004 طبقاً للبند 9.3.3.1 ──
        val beta1 = calculateBeta1(fc)
        val rhoMaxTc = 0.85 * beta1 * (fc / fy) * 0.375
        if (rho > rhoMaxTc) {
            warnings.add(
                "The section is past the limit this app designs to (ρ > ρmax at εt = 0.005, where φ is a constant 0.90). " +
                    "SBC 304 9.3.3.1 allows εt down to 0.004 with φ reduced below 0.90 in between; this app does not design in that band. / " +
                    "المقطع يتجاوز الحد الذي يصمم إليه التطبيق (ρ > ρmax عند εt = 0.005 حيث φ = 0.90 ثابت). " +
                    "البند SBC 304 9.3.3.1 يسمح بانفعال εt حتى 0.004 مع φ أقل من 0.90 بينهما، والتطبيق لا يصمم في هذه المنطقة."
            )
            codeNotes.add(CodeReference.SBC.BEAM_REINFORCEMENT_MAX)
        }

        // ── مساحة التسليح المطلوبة ──
        var astRequired = rho * width * effectiveDepth

        // ── التسليح الأدنى — SBC 304 9.6.1.2 ──
        // ρ_min = max(0.25√(f'c)/fy, 1.4/fy), the same function the 18.6.3.1 check reads
        val minSteel = rhoMinFcPrime(fc, fy) * width * effectiveDepth

        // The minimum is a floor on a design that exists. On a section with no singly reinforced solution it is not
        // a design at all, and printing it beside a utilization above 1 read as one, so it is not applied there.
        if (hasSinglyReinforcedSolution && astRequired < minSteel) {
            astRequired = minSteel
            codeNotes.add("SBC 304 §9.6.1.2: التسليح الأدنى مطبق — ρ_min = max(0.25√f'c/fy, 1.4/fy)")
        }

        // ── اختيار الأسياخ ──
        // Candidates are ES 262-2/2021 Table 2 diameters: 12, 16, 20, 25, 28, 32, plus 22, which
        // clause 5 permits by agreement between producer and purchaser. 19 and 29 were ASTM No. 6 and No. 9
        // carried over in millimetres; ES 262 prints neither and no Saudi producer rolls them.
        val availableBars = listOf(12.0, 16.0, 20.0, 22.0, 25.0, 28.0, 32.0)
        // Bar choice and layout by width: SBC 304-CR 2018 25.2.1 and 25.2.2 via BeamBarLayout; d moves to the steel centroid.
        val BL = com.civileg.app.domain.calculations.beam.BeamBarLayout
        fun candidate(dia: Double) = BL.candidate(com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, width, dia, astRequired, effectiveDepth, getMinCover(), 10.0, designMoment) { d, ast ->
            val aC = if (fc > 0) ast * fy / (0.85 * fc * width) else 0.0
            PHI_FLEXURE * ast * fy * (d - aC / 2) / 1e6
        }
        val cands = availableBars.map { candidate(it) }
        val chosen = BL.choose(cands, designMoment)
        val selectedBarDia = chosen.dia
        val barArea = PI * selectedBarDia * selectedBarDia / 4
        val numberOfBars = chosen.n
        val astProvided = numberOfBars * barArea
        val barDiameter = selectedBarDia
        val dCap = chosen.dUsed
        codeNotes.add("Bar layout: ${chosen.layout.sentence}")
        if (dCap < effectiveDepth - 0.5) codeNotes.add("Effective depth reduced from ${"%.0f".format(effectiveDepth)} to ${"%.0f".format(dCap)} mm because the bars need ${chosen.layout.rows.size} rows; capacity uses the reduced d")
        chosen.layout.problem?.let { warnings.add(it) }

        val alternatives = mutableListOf<String>()
        for (dia in availableBars) {
            val alt = cands[availableBars.indexOf(dia)]
            val util = if (alt.cap > 0) designMoment / alt.cap else 2.0
            if (alt.layout.ok && util in 0.5..1.0 && dia != selectedBarDia) alternatives.add("${alt.n}Ø${dia.toInt()} (${(util * 100).toInt()}%)")
        }
        if (alternatives.size >= 2) {
            codeNotes.add("Economical: ${alternatives.first()}")
            codeNotes.add("Safest: ${alternatives.last()}")
        }

        // ── السعة الفعلية للتحقق ──
        val a = if (fc > 0) astProvided * fy / (0.85 * fc * width) else 0.0
        val Mn = astProvided * fy * (dCap - a / 2)
        val capacity = PHI_FLEXURE * Mn / 1e6  // kN.m
        val utilizationRatio = if (capacity > 0) designMoment / capacity else 2.0

        // ── عمق المحور المحايد ──
        val neutralAxisDepth = if (beta1 > 0) a / beta1 else 0.0

        // No singly reinforced solution, the area it needs does not fit the width, or the demand is past the app's
        // singly reinforced limit: the result reports the demand against the best capacity found and says the section
        // cannot be designed, and it carries the capped area instead of the minimum. The last of the three is the one
        // the warning above already fires on - a root that exists and bars that fit do not make a section a design when
        // the area it carries was computed at phi = 0.90 and the code allows less there.
        val pastTheLimit = hasSinglyReinforcedSolution && chosen.layout.ok && rho > rhoMaxTc
        val cannotBeDesigned = !hasSinglyReinforcedSolution || !chosen.layout.ok || pastTheLimit
        if (cannotBeDesigned) {
            astRequired = rhoMaxTc * width * effectiveDepth
            // One reason, two lists: `warnings` is what the page prints and carries both languages the way this
            // engine has always written it, `warningsEn` is the English half alone for the exports.
            // Two sentences, because the two ways of failing are not the same fact. Past the limit the demand does have
            // a root and the bars do fit, so the capacity sentence - which says the demand is beyond what the bars
            // carry - would be false there; that row fails on the area, not on the capacity.
            val demandSteelMm2 = rho * width * effectiveDepth
            val reasonEn = if (pastTheLimit) {
                "The section cannot be designed as singly reinforced: the demand of ${"%.1f".format(designMoment)} kN.m needs " +
                    "${"%.0f".format(demandSteelMm2)} mm2 of tension steel at phi = 0.90, past the ${"%.0f".format(astRequired)} mm2 " +
                    "this section may carry as singly reinforced at the app's limit of eps_t = 0.005. Compression steel or a larger " +
                    "section is required. The area printed is the singly reinforced limit of this section, not the steel the demand needs."
            } else {
                "The section cannot be designed as singly reinforced: the demand of ${"%.1f".format(designMoment)} kN.m is beyond the " +
                    "${"%.1f".format(chosen.cap)} kN.m this section carries with ${chosen.n} bars of ${chosen.dia.toInt()} mm, and more bars " +
                    "lower the effective depth. Compression steel or a larger section is required. The area printed is the " +
                    "singly reinforced limit of this section, not the steel the demand needs."
            }
            val reasonAr = if (pastTheLimit) {
                "لا يمكن تصميم المقطع بتسليح شد فقط: العزم المطلوب ${"%.1f".format(designMoment)} كن.م يحتاج " +
                    "${"%.0f".format(demandSteelMm2)} مم² من تسليح الشد عند φ = 0.90، وهو أكبر من ${"%.0f".format(astRequired)} مم² " +
                    "التي يجوز أن يحملها المقطع مسلحاً تسليحاً مفرداً عند حد التطبيق εt = 0.005. ويلزم تسليح ضغط أو مقطع أكبر. " +
                    "والمساحة المطبوعة هي حد المقطع المسلح تسليحاً مفرداً، وليست التسليح الذي يحتاجه العزم."
            } else {
                "لا يمكن تصميم المقطع بتسليح شد فقط: " +
                    "العزم المطلوب ${"%.1f".format(designMoment)} كن.م أكبر من السعة ${"%.1f".format(chosen.cap)} كن.م، ويلزم تسليح ضغط أو مقطع أكبر. " +
                    "والمساحة المطبوعة هي حد المقطع المسلح تسليحاً مفرداً، وليست التسليح الذي يحتاجه العزم."
            }
            warnings.add("$reasonEn / $reasonAr")
            warningsEn.add(reasonEn)
        }

        codeNotes.add(CodeReference.SBC.BEAM_FLEXURE)
        codeNotes.add("SBC 304 §21.2.2 / Table 21.2.2: φ = $PHI_FLEXURE (tension-controlled, εt ≥ 0.005)")
        codeNotes.add("f'c = 0.8 × fcu = ${String.format("%.1f", fc)} MPa")

        // ── متطلبات المناطق الزلزالية — SBC 304 §18 ──
        if (loadCombination == LoadCombination.DEAD_LIVE_EARTHQUAKE ||
            loadCombination == LoadCombination.DEAD_EARTHQUAKE) {

            // 18.6.2.1(b): bw shall be at least the lesser of 0.3h and 250 mm. A flat 250 mm check is too
            // strict for a deep beam: at h 550 the clause limit is 0.3 x 550 = 165 mm.
            val requiredWidth = min(0.3 * totalDepth, SBC_MIN_WIDTH_SEISMIC)
            if (width < requiredWidth) {
                warnings.add("SBC 304 18.6.2.1(b): عرض الكمرة ${String.format("%.0f", width)}mm أقل من ${String.format("%.0f", requiredWidth)}mm (الأقل من 0.3h = ${String.format("%.0f", 0.3 * totalDepth)}mm و${String.format("%.0f", SBC_MIN_WIDTH_SEISMIC)}mm)")
            }
            codeNotes.add("SBC 304 18.6.2.1(b): beam width ${String.format("%.0f", width)}mm against the limit ${String.format("%.0f", requiredWidth)}mm (lesser of 0.3h = ${String.format("%.0f", 0.3 * totalDepth)}mm and ${String.format("%.0f", SBC_MIN_WIDTH_SEISMIC)}mm): ${if (width < requiredWidth) "below the limit" else "satisfied"}")

            // 18.6.3.1: at any section the reinforcement shall be at least that required by 9.6.1.2, so the
            // ratio is max(0.25 sqrt(f'c)/fy, 1.4/fy), read from the same function as the design minimum.
            // The design minimum already applies it, so this check can only fire if that changes.
            val rhoMinSeismic = rhoMinFcPrime(fc, fy)
            val rhoActual = astProvided / (width * effectiveDepth)
            if (rhoActual < rhoMinSeismic) {
                warnings.add("SBC 304 18.6.3.1: ρ_actual=${String.format("%.4f", rhoActual)} < ρ_min=${String.format("%.4f", rhoMinSeismic)}")
            }
            codeNotes.add("SBC 304 18.6.3.1 with 9.6.1.2: seismic rho minimum = max(0.25 sqrt(f'c)/fy, 1.4/fy) = ${String.format("%.4f", rhoMinSeismic)}; provided rho = ${String.format("%.4f", rhoActual)}")

            // 18.6.3.1: أقصى نسبة تسليح في أي مقطع ρ ≤ 0.025 (والحد الأدنى هو 9.6.1.2 أعلاه)
            val rhoMaxSeismic = 0.025
            if (rhoActual > rhoMaxSeismic) {
                warnings.add("SBC 304 18.6.3.1: ρ_actual=${String.format("%.4f", rhoActual)} > ρ_max=${rhoMaxSeismic}")
            }
            codeNotes.add("SBC 304 18.6.3.1: rho maximum = $rhoMaxSeismic; provided rho = ${String.format("%.4f", rhoActual)}")
            codeNotes.add("SBC 304 18.6.3.2: positive moment strength at the joint face at least half the negative moment strength. Printed, not checked: the page has no joint-face moments to compare.")
            codeNotes.add("SBC 304 18.6.3.1: top and bottom reinforcement each at least the 9.6.1.2 amount at any section. Printed, not checked: the page designs the tension face.")

            codeNotes.add("SBC 304 18.6.3.1: متطلبات تسليح كمرات الإطارات الخاصة مطبقة")
        }

        return ReinforcementResult(
            astRequired = astRequired,
            astProvided = astProvided,
            barDiameter = selectedBarDia,
            numberOfBars = numberOfBars,
            tiesDiameter = 0.0,
            tiesSpacing = 0.0,
            isSafe = utilizationRatio <= 1.0 && hasSinglyReinforcedSolution && rho <= rhoMaxTc && chosen.layout.ok,
            // A layout that does not fit is a refused row, not a bar count with a warning beside it: barString prints
            // the reason in place of the count and the schedule skips the row. The counts and areas stay as computed
            // because the sibling checks are computed from this same object.
            placeable = chosen.layout.ok,
            placementProblem = if (chosen.layout.ok) null else (chosen.layout.problem
                ?: "the bars do not fit the section: enlarge it"),
            compressionSteelRequired = cannotBeDesigned,
            warningsEn = warningsEn,
            // The moment pair explains a row that failed on its capacity. A row that failed on the area carries the
            // demand and both areas in its sentence instead: chosen.cap is above the demand there, so an "excess"
            // built from it would print a negative number and say the opposite of what happened.
            demandMomentKnm = if (cannotBeDesigned && !pastTheLimit) designMoment else null,
            limitMomentKnm = if (cannotBeDesigned && !pastTheLimit) chosen.cap else null,
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes,
            neutralAxisDepth = neutralAxisDepth
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 2. حساب تسليح القص — SBC 304 22.5
    // ══════════════════════════════════════════════════════════════════════
    override fun calculateShearReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        effectiveDepth: Double,
        designShear: Double,
        axialLoad: Double,
        loadCombination: LoadCombination
    ): ShearReinforcementResult = calculateShearReinforcement(
        fcu, fy, width, effectiveDepth, designShear, axialLoad, loadCombination, grossAreaMm2 = 0.0
    )

    /**
     * @param grossAreaMm2 Ag of SBC 304 22.5.6.1 = width x overall depth. The
     * interface does not carry the overall depth, so callers that know it pass Ag here; without it no
     * axial boost is applied and a warning says so (no area is guessed).
     */
    fun calculateShearReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        effectiveDepth: Double,
        designShear: Double,
        axialLoad: Double,
        loadCombination: LoadCombination,
        grossAreaMm2: Double,
        smallestFlexuralBarDiaMm: Double = 0.0
    ): ShearReinforcementResult {
        // ── InputGuard (ADR-010) — SBC 304 §22.5 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("effectiveDepth", effectiveDepth)
        InputGuard.nonNegative("designShear", designShear)
        InputGuard.nonNegative("axialLoad", axialLoad)
        InputGuard.notNull("loadCombination", loadCombination)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val Vu = designShear * 1000.0  // N

        // ── تحويل المقاومة ──
        val fc = 0.8 * fcu

        // ── Concrete shear — SBC 304 22.5.6.1:
        // Vc = 0.17 (1 + Nu/(14 Ag)) λ sqrt(f'c) bw d, Nu positive in compression. With Nu = 0 this is
        // the Vc of 22.5.5.1; the supplied copy prints 22.5.5.1 as Vu <= phi (Vc + 0.66 sqrt(f'c) bw d),
        // which is the 22.5.1.2 limit and a misprint for Vc = 0.17 lambda sqrt(f'c) bw d.
        // Ag is the GROSS section area; the previous code divided by bw x d.
        // 22.5.3.1: sqrt(f'c) in Vc is capped at 8.3 MPa unless 22.5.3.2 allows the real value. The sizing below
        // uses the capped value, the conservative reading; the exemption is settled after the stirrups are chosen,
        // because whether the member has minimum web reinforcement to 9.6.3.3 is known only then.
        val axialBoost = if (axialLoad > 0 && grossAreaMm2 > 0) {
            val Nu = axialLoad * 1000.0  // N (compression)
            1.0 + Nu / (14.0 * grossAreaMm2)
        } else {
            if (axialLoad > 0) {
                warnings.add("Axial compression with no gross area supplied: the 22.5.6.1 boost on Vc is not applied")
            }
            1.0
        }
        fun vcAt(sqrtFc: Double) = 0.17 * LAMBDA * sqrtFc * width * effectiveDepth * axialBoost

        val Vc = vcAt(min(sqrt(fc), MAX_SQRT_FC))
        val phiVc = PHI_SHEAR * Vc / 1000  // kN

        // Yield strength of shear reinforcement is capped at 420 MPa: SBC 304 22.5.3.3 with 20.2.2.4 and Table 20.2.2.4a (verified
        // on the SBC text). The raw fy was used before, which designed 16% too little steel at fy 500 and then failed the review's own
        // capacity check (which already caps at 420).
        val fyt = minOf(fy, 420.0)
        if (fy > 420.0) warnings.add("fy ${fy.toInt()} MPa exceeds 420 MPa: the shear design used 420 MPa for the stirrups (SBC 304 22.5.3.3)")

        var requiredStirrups = 0.0
        if (Vu / 1000 > phiVc / 2) {
            // ── Minimum shear reinforcement — SBC 304 9.6.3.3, Table 9.6.3.3:
            // Av,min/s = max(0.062 sqrt(f'c) bw/fyt, 0.35 bw/fyt), one function for both places it is used
            val minAv_s = avMinPerSpacing(fc, fyt, width) * 1000  // mm²/m

            if (Vu / 1000 > phiVc) {
                // ── Required shear reinforcement — SBC 304 22.5.10 onward ──
                val Vs = (Vu / 1000 - phiVc) / PHI_SHEAR  // kN
                requiredStirrups = Vs * 1000 / (fyt * effectiveDepth.coerceAtLeast(1.0)) * 1000  // mm²/m
                requiredStirrups = max(requiredStirrups, minAv_s)
            } else {
                requiredStirrups = minAv_s
                warnings.add("SBC 304 9.6.3.3: minimum shear reinforcement applied")
            }
        }

        // ── اختيار قطر الكانات ──
        val stirrupDiameter = if (Vu / 1000 > 0.5 * phiVc) 10.0 else 8.0
        val stirrupArea = 2 * PI * stirrupDiameter * stirrupDiameter / 4  // رجلين

        // ── حساب التباعد ──
        var stirrupSpacing = if (requiredStirrups > 0) stirrupArea * 1000 / requiredStirrups else getMaxShearSpacing()

        // ── Spacing limits — SBC 304 9.7.6.2.2 sends this to Table 9.7.6.2.2, whose nonprestressed
        // beam column gives the lesser of d/2 and 600 mm where Vs <= 0.33 sqrt(f'c) bw d, and the lesser of
        // d/4 and 300 mm above it ──
        val maxVsLimit = 0.33 * sqrt(fc) * width * effectiveDepth / 1000
        val VsActual = if (Vu / 1000 > phiVc) (Vu / 1000 - phiVc) / PHI_SHEAR else 0.0

        val maxSpacing1 = if (VsActual <= maxVsLimit) {
            minOf(effectiveDepth / 2, MAX_SHEAR_SPACING)
        } else {
            minOf(effectiveDepth / 4, 300.0)
        }
        stirrupSpacing = minOf(stirrupSpacing, maxSpacing1, getMaxShearSpacing())
        // Same defect as the ACI twin: the 50 mm detailing floor can lift the adopted spacing above what the design
        // needs, and a verdict that never compared provided with required reported the row safe with the shortfall inside.
        stirrupSpacing = max(stirrupSpacing, 50.0)
        val providedPerMetreFloor = stirrupArea * 1000.0 / stirrupSpacing
        val spacingFloorBinds = requiredStirrups > 0.0 && providedPerMetreFloor < requiredStirrups - 1e-6
        if (spacingFloorBinds) {
            warnings.add(
                "Stirrup spacing: the design needs ${String.format("%.0f", requiredStirrups)} mm2/m, closer than the 50 mm " +
                    "minimum spacing allows with ${stirrupDiameter.toInt()} mm two-legged stirrups " +
                    "(${String.format("%.0f", stirrupArea)} mm2 per set). The adopted 50 mm spacing provides " +
                    "${String.format("%.0f", providedPerMetreFloor)} mm2/m, " +
                    "${String.format("%.0f", requiredStirrups - providedPerMetreFloor)} mm2/m short: the section is too wide " +
                    "for the minimum spacing, so use more legs, a larger stirrup or a wider web"
            )
        }

        // 22.5.3.2: a beam having minimum web reinforcement in accordance with 9.6.3.3 may use sqrt(f'c) above
        // 8.3 MPa in Vc. The stirrups just chosen are at least Av,min wherever the design had to size them, so
        // where the provided Av reaches Av,min the exemption holds. The seismic spacing cap further down can only
        // raise Av, so testing it here is the conservative reading. Sizing stayed on the capped Vc, so no member is
        // detailed with less steel than the capped reading requires, and the exemption can only raise capacity.
        val avMinPerMetre = avMinPerSpacing(fc, fyt, width) * 1000
        val avProvidedPerMetre = stirrupArea * 1000 / stirrupSpacing
        val vcExempt = sqrtFcForVc(fc, avProvidedPerMetre, avMinPerMetre) > min(sqrt(fc), MAX_SQRT_FC)
        val VcForVerdict = if (vcExempt) vcAt(sqrt(fc)) else Vc
        val phiVcForVerdict = PHI_SHEAR * VcForVerdict / 1000  // kN
        if (vcExempt) {
            codeNotes.add("SBC 304 22.5.3.2: Av ${String.format("%.0f", avProvidedPerMetre)} >= Av,min ${String.format("%.0f", avMinPerMetre)} mm²/m, so Vc uses sqrt(f'c) = ${String.format("%.2f", sqrt(fc))} MPa above the 8.3 MPa limit of 22.5.3.1")
        }

        // ── Shear limit — SBC 304 22.5.1.2 ──
        val maxVs = 0.66 * sqrt(fc) * width * effectiveDepth / 1000
        val maxShearCapacity = phiVcForVerdict + PHI_SHEAR * maxVs
        // The verdict reads the floor as well: a spacing lifted to 50 mm with less steel than the design needs is not safe,
        // whatever the section ceiling says.
        var isSafe = (Vu / 1000) <= maxShearCapacity && !spacingFloorBinds

        if (!isSafe) {
            warnings.add("SBC 304 22.5.1.2: shear exceeds the section limit — increase the section or fcu")
        }

        // ── متطلبات القص الزلزالية — SBC 304 18.6.4 (الكانات) و9.6.3.3 (Av,min) ──
        // True only when the seismic cap below set the spacing: that is a clause's detailing rule, not a
        // nominal minimum, so the page must not label it as one.
        var seismicCapSetSpacing = false
        if (loadCombination == LoadCombination.DEAD_LIVE_EARTHQUAKE ||
            loadCombination == LoadCombination.DEAD_EARTHQUAKE) {

            // 18.6.4.4: أقصى تباعد للكانات في الكمرات هو الأقل من d/4 و6db لأصغر سيخ انحناء رئيسي
            // و150 mm. التطبيق يستخدم 100 mm مكان الـ150 (أشد)، ويطبّق حد 6db كلما وصل قطر السيخ.
            // من ينادي هذه الدالة بلا قطر لا يُخمَّن له الحد، فيبقى d/4 مع السقف بدل رقم مخترع.
            val seismicMaxSpacing = hoopSpacingLimit(effectiveDepth, smallestFlexuralBarDiaMm)
            if (stirrupSpacing > seismicMaxSpacing) {
                stirrupSpacing = seismicMaxSpacing
                seismicCapSetSpacing = true
                warnings.add("SBC 304 18.6.4.4: تباعد الكانات خُفِّض لـ ${String.format("%.0f", seismicMaxSpacing)}mm (زلزالي)")
            }

            // Table 9.6.3.3: the seismic minimum is the same Av,min/s, both terms, from the same function the
            // design uses. The spacing cap above already forces Av well past it, so this can only fire if that
            // changes.
            val avMinSeismic = avMinPerSpacing(fc, fyt, width) * 1000
            val providedAv = stirrupArea * 1000 / stirrupSpacing
            if (providedAv < avMinSeismic) {
                warnings.add("SBC 304 9.6.3.3: تسليح القص أقل من النسبة الدنيا")
            }
            codeNotes.add("SBC 304 18.6.4.4: متطلبات كانات الكمرات الزلزالية مطبقة")
        }

        codeNotes.add(CodeReference.SBC.BEAM_SHEAR)
        codeNotes.add("SBC 304 22.5.6.1: Vc = ${String.format("%.1f", VcForVerdict / 1000)} kN, φVc = ${String.format("%.1f", phiVcForVerdict)} kN")

        return ShearReinforcementResult(
            concreteShearCapacity = VcForVerdict / 1000,
            requiredShearReinforcement = requiredStirrups,
            providedShearReinforcement = stirrupArea * 1000 / stirrupSpacing,
            stirrupDiameter = stirrupDiameter,
            stirrupSpacing = stirrupSpacing,
            isSafe = isSafe,
            utilizationRatio = if (maxShearCapacity > 0) (Vu / 1000) / maxShearCapacity else 2.0,
            warnings = warnings,
            codeNotes = codeNotes,
            // Below phi*Vc no stirrup is sized for shear: the spacing above is the code maximum or the minimum
            // detailing spacing. The number is unchanged; the page says so instead of printing it as designed.
            spacingIsNominal = !(Vu / 1000 > phiVc) && !seismicCapSetSpacing
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 3. التحقق من الانحراف — SBC 304 9.3.1.1 (Table 9.3.1.1)
    // ══════════════════════════════════════════════════════════════════════
    override fun checkDeflection(
        span: Double,
        totalDepth: Double,
        reinforcementRatio: Double,
        supportCondition: SupportCondition,
        fy: Double
    ): DeflectionCheckResult {
        InputGuard.positive("fy", fy)
        // ── InputGuard — SBC 304 9.3.1.1 ──
        InputGuard.positive("span", span)
        InputGuard.positive("totalDepth", totalDepth)
        InputGuard.nonNegative("reinforcementRatio", reinforcementRatio)
        InputGuard.notNull("supportCondition", supportCondition)

        // ── نسب البحر/العمق — SBC 304 9.3.1.1 (Table 9.3.1.1) ──
        // الجدول يعطي l/h للكمرات غير المسبقة الإجهاد، ويُضرب في (0.4 + fy/700) لغير fy 420 وفق 9.3.1.1.1
        val basicRatio = when (supportCondition) {
            SupportCondition.SIMPLY_SUPPORTED -> 16.0
            SupportCondition.ONE_END_CONTINUOUS -> 18.5
            SupportCondition.CONTINUOUS -> 21.0
            SupportCondition.CANTILEVER -> 8.0
        }

        // SBC 304 9.3.1.1.1: for fy other than 420 MPa the expressions in
        // Table 9.3.1.1 (minimum depth h = l/base) are multiplied by (0.4 + fy/700), so the allowed
        // SBC multiplies the table's depth expression and ECP 203-2025 Table 4-10 note ب divides its Ln/t values
        // by the same factor: opposite operations on reciprocal quantities, the same direction in the design, and
        // neither wording carries across the two codes. Both meet at fy 420, where the factor is 1.00, so a test
        // at 420 proves nothing about the direction.
        // l/h is DIVIDED by the factor (the previous code multiplied it, which loosened the limit).
        // Table 9.3.1.1 itself is missing from the supplied copy: only 9.3.1.1 and 9.3.1.1.3 are
        // printed. The one-end-continuous row (l/18.5) is the value the table prints, and the other
        // three rows 16 / 21 / 8 stay UNVERIFIED against the copy we hold.
        val fyFactor = 0.4 + fy / 700.0

        val actualRatio = (span * 1000) / totalDepth
        val allowableRatio = basicRatio / fyFactor

        val ratio = actualRatio / allowableRatio

        // No computed deflection is produced: Table 9.3.1.1 is a span/depth limit that permits omitting it
        // (9.3.1.1), so only the ratio against the limit is reported and the mm fields are 0.
        return DeflectionCheckResult(
            calculatedDeflection = 0.0,
            allowableDeflection = 0.0,
            ratio = ratio,
            // The pair the table method compared: l/h against the Table 9.3.1.1 row, so a surface prints that instead of
            // the two millimetre fields above, which this method never fills.
            ratioActual = actualRatio,
            ratioLimit = allowableRatio,
            isSafe = ratio <= 1.0,
            // The sentence the card prints. 9.3.1.1 permits omitting the calculation when the depth limit is met, so
            // this path compares a ratio and computes no deflection: the two millimetre fields stay 0 because the
            // engine did not fill them, and a surface that printed them would read "0.0 mm against 0.0 mm". The ACI
            // lane carries the same sentence for the same reason.
            message = "Deflection not computed: SBC 304 9.3.1.1 checks the span/depth ratio against Table 9.3.1.1 " +
                "(0 mm means not calculated)",
            recommendation = if (ratio > 1.0)
                "SBC 304 9.3.1.1: h below the Table 9.3.1.1 limit; increase the depth or compute the deflection per 9.3.2"
                else "SBC 304 9.3.1.1: span/depth within the Table 9.3.1.1 limit"
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 4. أطوال التثبيت — SBC 304 §25.4
    // ══════════════════════════════════════════════════════════════════════
    override fun calculateDevelopmentLength(
        barDiameter: Double,
        fy: Double,
        fcu: Double,
        barLocation: BarLocation,
        coating: CoatingType
    ): Double {
        // ── InputGuard — SBC 304 §25.4 ──
        InputGuard.positive("barDiameter", barDiameter)
        InputGuard.positive("fy", fy)
        InputGuard.positive("fcu", fcu)
        InputGuard.notNull("barLocation", barLocation)
        InputGuard.notNull("coating", coating)

        // SBC 304 25.4.2.2 Table 25.4.2.2 via RcDevelopmentLength.aciSbcTension, "other cases" row because the caller
        // passes no spacing or cover: Ld = fy*psi_t*psi_e/(k*lambda*sqrt(f'c)) * db, k = 1.4 (db <= 20) or 1.1.
        // psi_t 1.3 top, psi_e 1.5 epoxy, psi_t*psi_e <= 1.7 (Table 25.4.2.4), minimum 300 mm (25.4.2.1). The first-row
        // assumption (2.1 / 1.7) the code used before was unconservative. Table 25.4.2.2, Table 25.4.2.4 (read on the scan).
        // App choices, not clauses: f'c = 0.8*fcu (SBC gives no cube conversion); psi_e = 1.5 for epoxy because there is no layout to test the cover (< 3db) and spacing (< 6db) conditions of Table 25.4.2.4; 1.5 is the branch that
        // does not understate Ld, matching the Other-cases choice (1.2 applies only to epoxy bars that pass those conditions).
        // Deliberate omission: the As,required/As,provided reduction of 25.4.10.1 is NOT applied. That is conservative; do not add it as a default.
        var Ld = com.civileg.app.domain.calculations.beam.RcDevelopmentLength.aciSbcTension(
            fcPrimeMpa = 0.8 * fcu, fyMpa = fy, dbMm = barDiameter, smallBarLimitMm = 20.0,
            spacingAndCoverMet = false,
            topBarWithMoreThan300mmBelow = (barLocation == BarLocation.TOP),
            epoxyFactor = if (coating == CoatingType.EPOXY_COATED) 1.5 else 1.0
        ).length

        Ld = max(Ld, SBC_MIN_DEVELOPMENT_LENGTH)

        return ceil(Ld / 25) * 25
    }

    // ══════════════════════════════════════════════════════════════════════
    // 5. تصميم كمرة مضاعفة التسليح — SBC 304 جدول 21.2.2 و22.2.2.4
    // ══════════════════════════════════════════════════════════════════════
    /**
     * تصميم كمرة مضاعفة التسليح (Doubly-Reinforced Beam) حسب SBC 304
     *
     * طريقة Rn-ρ مع فروقات SBC عن ACI:
     * - f'c = 0.8 × fcu (تحويل مكعب → أسطوانة)
     * - ρ_min = max(0.25√(f'c)/fy, 1.4/fy) — SBC 304 §9.6.1.2
     * - متطلبات زلزالية إضافية §18
     */
    fun calculateDoublyReinforcedBeam(
        designMoment: Double,  // kN.m
        width: Double,         // mm
        depth: Double,         // mm (العمق الكلي h)
        fcu: Double,           // MPa
        fy: Double,            // MPa
        compressionSteelDia: Double = 16.0,
        d_prime: Double = 50.0 // mm
    ): DoublyReinforcedResult {
        // Bars are laid out by the width in rows via BeamBarLayout (SBC 304-CR 2018 25.2.1 and 25.2.2 clear spacing; 3-row cap is an app limit). More than one row moves the
        // steel centroid: d and d' change and the design is repeated until the counts settle (same method as the doubly engines).
        val code = BeamBarLayout.Code.SBC_ACI
        var dShift = 0.0
        var dpShift = 0.0
        var res = doublyAt(designMoment, width, depth, fcu, fy, compressionSteelDia, d_prime, dShift, dpShift)
        fun lays(r: DoublyReinforcedResult): Pair<BeamBarLayout.Layout?, BeamBarLayout.Layout?> {
            val t = parseSBCBarAreaCount(r.tensionBars)?.let { (c, dia) -> BeamRowFit.layout(code, width, dia, c, 60.0 - dia / 2.0) }
            val cm = parseSBCBarAreaCount(r.compressionBars)?.let { (c, dia) -> BeamRowFit.layout(code, width, dia, c, d_prime + dpShift - dia / 2.0) }
            return t to cm
        }
        var (tl, cl) = lays(res)
        var converged = false
        for (i in 0 until 6) {
            val nt = tl?.let { BeamRowFit.shiftMm(it) } ?: 0.0
            val nc = cl?.let { BeamRowFit.shiftMm(it) } ?: 0.0
            if (kotlin.math.abs(nt - dShift) < 0.01 && kotlin.math.abs(nc - dpShift) < 0.01) { converged = true; break }
            dShift = nt; dpShift = nc
            res = doublyAt(designMoment, width, depth, fcu, fy, compressionSteelDia, d_prime, dShift, dpShift)
            val p = lays(res); tl = p.first; cl = p.second
        }
        val extra = mutableListOf<String>()
        tl?.let { extra.add("Tension bars: ${it.sentence}") }
        cl?.let { extra.add("Compression bars: ${it.sentence}") }
        if (dShift > 0.5) extra.add("Tension steel needs ${tl?.rows?.size} rows: d reduced by ${"%.0f".format(dShift)} mm to the steel centroid and the design repeated with it")
        if (dpShift > 0.5) extra.add("Compression steel needs ${cl?.rows?.size} rows: d' increased by ${"%.0f".format(dpShift)} mm and the design repeated with it")
        if (!converged) extra.add("The bar rows and the effective depth do not settle: the section is too small for this moment. Enlarge it; the numbers shown are not a design.")
        val layoutOk = converged && (tl?.ok ?: true) && (cl?.ok ?: true)
        return res.copy(isSafe = res.isSafe && layoutOk, codeNotes = (listOf(res.codeNotes) + extra).joinToString("\n"))
    }

    private fun doublyAt(
        designMoment: Double,  // kN.m
        width: Double,         // mm
        depth: Double,         // mm (العمق الكلي h)
        fcu: Double,           // MPa
        fy: Double,            // MPa
        compressionSteelDia: Double = 16.0,
        d_prime: Double = 50.0, // mm
        dShift: Double,
        dpShift: Double
    ): DoublyReinforcedResult {
        InputGuard.positive("designMoment", designMoment)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("compressionSteelDia", compressionSteelDia)
        InputGuard.positive("d_prime", d_prime)

        val notes = mutableListOf<String>()
        val d = depth - 60.0 - dShift  // العمق الفعال (dShift: steel centroid shift when >1 row)
        val b = width
        val Mu = designMoment * 1e6

        val fc = 0.8 * fcu
        val beta1 = calculateBeta1(fc)

        // Rn = Mu / (φ × b × d²)
        val denom = PHI_FLEXURE * b * d * d
        val Rn = if (denom > 0) Mu / denom else 0.0

        // ρ_bal
        val epsilonCu = 0.003
        val epsilonY = fy / 200000.0
        val rhoBal = 0.85 * beta1 * (fc / fy) * (epsilonCu / (epsilonCu + epsilonY))

        // Rn_bal
        val RnBal = if (fc > 0) {
            rhoBal * fy * (1.0 - 0.5 * rhoBal * fy / (0.85 * fc))
        } else 0.0

        val cOverD = epsilonCu / (epsilonCu + epsilonY)
        val neutralAxisDepth = cOverD * d

        notes.add("f'c = 0.8 × fcu = ${String.format("%.1f", fc)} MPa (app conversion to f'c; SBC 304 designs on f'c)")
        notes.add("Rn = ${String.format("%.2f", Rn)} MPa")
        notes.add("Rn_bal = ${String.format("%.2f", RnBal)} MPa")
        notes.add("ρ_bal = ${String.format("%.4f", rhoBal)}")

        // ── تسليح أحادي كافٍ ──
        if (Rn <= RnBal) {
            val m = if (fc > 0) fy / (0.85 * fc) else 0.0
            val rho = if (m > 0 && (1 - 2 * m * Rn / fy) >= 0) {
                (1 - sqrt(1 - 2 * m * Rn / fy)) / m
            } else 0.0
            val asReq = rho * b * d

            val minSteel = max(0.25 * sqrt(fc) / fy, 1.4 / fy) * b * d
            val asFinal = max(asReq, minSteel)

            val a = if (fc > 0) asFinal * fy / (0.85 * fc * b) else 0.0
            val leverArm = d - a / 2

            notes.add("Rn ≤ Rn_bal → تسليح أحادي كافٍ")
            notes.add(CodeReference.SBC.BEAM_FLEXURE)

            return DoublyReinforcedResult(
                needsCompressionSteel = false,
                balancedMoment = designMoment,
                excessMoment = 0.0,
                tensionSteelArea = asFinal,
                compressionSteelArea = 0.0,
                tensionBars = selectSBCBars(asFinal, width, 60.0),
                compressionBars = "None",
                leverArm = leverArm,
                neutralAxisDepth = neutralAxisDepth,
                isSafe = Rn <= RnBal,
                utilizationRatio = Rn / max(RnBal, 0.001),
                codeNotes = notes.joinToString("\n")
            )
        }

        // ── تسليح مضاعف ──
        val RnExcess = Rn - RnBal
        // d' includes dpShift (extra compression-bar rows), as in the stack
        val dPr0 = d_prime + dpShift
        val leverArmExcess = d - dPr0
        // Compression steel stress at the balanced neutral axis c = 0.003/(0.003+fy/Es) d (strain compatibility):
        // fs' = min(fy, 600 (c - d')/c) with Es = 200 GPa, and it displaces concrete: force As'(fs' - 0.85 f'c).
        val fsPrime = if (neutralAxisDepth > 0) min(fy, 600.0 * (neutralAxisDepth - dPr0) / neutralAxisDepth).coerceAtLeast(0.0) else 0.0
        val compForcePerArea = fsPrime - 0.85 * fc
        val AsPrime = if (leverArmExcess > 0 && compForcePerArea > 0) {
            RnExcess * b * d * d / (compForcePerArea * leverArmExcess)
        } else 0.0

        // Compression steel that cannot reach half its design stress at the limiting neutral axis (d' too close to c) is not a design:
        // As' would grow without limit. Show a plain "not a design" line instead of a bar string (app rule: fs' < fs/2).
        run {
            val dPr = d_prime + dpShift
            val fsPr = if (neutralAxisDepth > 0) (200000.0 * 0.003 * (neutralAxisDepth - dPr) / neutralAxisDepth).coerceIn(0.0, fy) else 0.0
            if ((AsPrime > 0 || compForcePerArea <= 0) && fsPr < fy / 2.0) {
                notes.add("Section too small, not a design: compression steel stress ${"%.0f".format(fsPr)} MPa is under half of ${"%.0f".format(fy)} MPa at c = ${"%.0f".format(neutralAxisDepth)} mm (d' = ${"%.0f".format(dPr)} mm). Make the section deeper or d' smaller.")
                notes.add("Utilization shown is Mu against the capacity of the section without compression steel: ${"%.2f".format(designMoment)} / ${"%.2f".format(PHI_FLEXURE * RnBal * b * d * d / 1e6)} kN.m")
                return DoublyReinforcedResult(
                    needsCompressionSteel = true,
                    balancedMoment = PHI_FLEXURE * RnBal * b * d * d / 1e6,
                    excessMoment = PHI_FLEXURE * RnExcess * b * d * d / 1e6,
                    tensionSteelArea = 0.0,
                    compressionSteelArea = 0.0,
                    tensionBars = "Section too small, not a design",
                    compressionBars = "Section too small, not a design",
                    leverArm = d,
                    neutralAxisDepth = neutralAxisDepth,
                    isSafe = false,
                    utilizationRatio = designMoment / (PHI_FLEXURE * RnBal * b * d * d / 1e6),
                    codeNotes = notes.joinToString("\n")
                )
            }
        }

        val As1 = rhoBal * b * d
        // Tension steel balances the concrete block plus the net compression steel force
        val AsTotal = As1 + AsPrime * compForcePerArea / fy

        val minSteel = max(0.25 * sqrt(fc) / fy, 1.4 / fy) * b * d
        val asFinal = max(AsTotal, minSteel)

        val tensionBars = selectSBCBars(asFinal, width, 60.0)
        val compressionBars = if (AsPrime > 0) selectSBCBars(AsPrime, width, d_prime + dpShift, compressionSteelDia) else "None"

        val tensionBarArea = parseSBCBarArea(tensionBars)
        val compressionBarArea = if (AsPrime > 0) parseSBCBarArea(compressionBars) else 0.0

        val a1 = if (fc > 0) As1 * fy / (0.85 * fc * b) else 0.0
        // The compression bars carry the net force As'(fs' - 0.85 f'c) = As2 fy, the same force the design above used. Only the rest of the
        // PROVIDED tension steel (limited to As1) works with the concrete block. Master's line used the whole tension area with the block
        // AND the compression bars with the couple, which counts the compression force twice (utilization too low = false SAFE).
        val as2Eff = minOf(compressionBarArea * compForcePerArea.coerceAtLeast(0.0) / fy, tensionBarArea)
        val as1Eff = minOf(tensionBarArea - as2Eff, As1)
        val Mn = as1Eff * fy * (d - a1 / 2) + as2Eff * fy * leverArmExcess
        val capacity = PHI_FLEXURE * Mn / 1e6
        val utilizationRatio = if (capacity > 0) designMoment / capacity else 2.0

        notes.add("Rn > Rn_bal → تسليح ضغط مطلوب")
        notes.add("Rn_excess = ${String.format("%.2f", RnExcess)} MPa")
        notes.add("As₁ (متوازن) = ${String.format("%.0f", As1)} mm²")
        notes.add("As (كلي) = ${String.format("%.0f", asFinal)} mm²")
        notes.add("As' (ضغط) = ${String.format("%.0f", AsPrime)} mm²")
        notes.add("c = ${String.format("%.1f", neutralAxisDepth)} mm")
        notes.add("fs' = ${String.format("%.0f", fsPrime)} MPa (min(fy, 600 (c - d')/c))")
        notes.add("φ = $PHI_FLEXURE لمقاطع محكومة بالشد")
        notes.add(CodeReference.SBC.BEAM_DOUBLY_REINFORCED)

        return DoublyReinforcedResult(
            needsCompressionSteel = true,
            balancedMoment = PHI_FLEXURE * RnBal * b * d * d / 1e6,
            excessMoment = PHI_FLEXURE * RnExcess * b * d * d / 1e6,
            tensionSteelArea = asFinal,
            compressionSteelArea = AsPrime,
            tensionBars = tensionBars,
            compressionBars = compressionBars,
            leverArm = d - a1 / 2,
            neutralAxisDepth = neutralAxisDepth,
            isSafe = utilizationRatio <= 1.0,
            utilizationRatio = utilizationRatio,
            codeNotes = notes.joinToString("\n")
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // حدود الكود السعودي SBC 304
    // ══════════════════════════════════════════════════════════════════════

    override fun getMinReinforcementRatio(): Double {
        // SBC 304 §9.6.1.2: approximate values for fcu=30 MPa, fy=420 MPa (the common Saudi grades)
        // Use parameterized version for actual material grades
        return getMinReinforcementRatio(fcPrime = 0.8 * DEFAULT_FCU, fy = DEFAULT_FY)
    }

    /** SBC 304 §9.6.1.2: As,min = max(0.25 √f'c/fy, 1.4/fy) bw d, i.e. ρ_min on b x d; f'c and fy as given. */
    fun getMinReinforcementRatio(fcPrime: Double, fy: Double): Double {
        InputGuard.positive("fcPrime", fcPrime)
        InputGuard.positive("fy", fy)
        return max(0.25 * sqrt(fcPrime) / fy, 1.4 / fy)
    }

    override fun getMaxReinforcementRatio(): Double {
        // ρmax at the tension-controlled limit εt = 0.005 (Table 21.2.2): approximate values for fcu=30 MPa, fy=420 MPa
        return getMaxReinforcementRatio(fcPrime = 0.8 * DEFAULT_FCU, fy = DEFAULT_FY)
    }

    /** ρ_max at εt = 0.005, i.e. c/dt = 0.375: 0.85 β₁ (f'c/fy) 0.375, with SBC 304 Table 21.2.2
     *  and the equivalent rectangular stress block of 22.2.2.4.1; f'c and fy as given. */
    fun getMaxReinforcementRatio(fcPrime: Double, fy: Double): Double {
        InputGuard.positive("fcPrime", fcPrime)
        InputGuard.positive("fy", fy)
        val beta1 = calculateBeta1(fcPrime)
        return 0.85 * beta1 * (fcPrime / fy) * 0.375
    }

    override fun getMinShearReinforcementRatio(): Double {
        // SBC 304 §9.6.3.3: approximate value for fy=420 MPa
        return getMinShearReinforcementRatio(fy = DEFAULT_FY)
    }

    /** SBC 304 §9.6.3.3: Av,min/s = max(0.062 √f'c bw/fyt, 0.35 bw/fyt); this is the 0.35 bw/fyt branch
     *  divided by b, i.e. 0.35/fy, with fy as given. */
    fun getMinShearReinforcementRatio(fy: Double): Double {
        InputGuard.positive("fy", fy)
        return 0.35 / fy
    }

    override fun getMaxShearSpacing(): Double {
        // SBC 304 9.7.6.2.2 sends the maximum spacing of shear reinforcement to Table 9.7.6.2.2:
        // for a nonprestressed beam the lesser of d/2 and 600 mm where Vs <= 0.33 sqrt(f'c) bw d, and the
        // lesser of d/4 and 300 mm above that. Both are applied in calculateShearReinforcement; the plain
        // 600 mm returned here is the ceiling when no shear reinforcement is required at all.
        return MAX_SHEAR_SPACING
    }

    override fun getMinCover(): Double {
        // SBC 304 Table 20.6.1.3.1. 50 mm is the value for a member exposed to
        // weather or in contact with ground with Dia 18 through Dia 50 main bars. The same row gives
        // 40 mm for Dia 16 and smaller, so 50 is conservative for smaller bars; a beam not exposed to
        // weather takes 40 mm and a member cast against ground 75 mm. There is no exposure input on this
        // engine, so the exposed-weather value is the one reported. Tables 19.3.1.1 and 19.3.2.1 set
        // w/cm, minimum f'c and cement type by exposure class; neither sets cover.
        return SBC_COVER_EXTERIOR
    }

    override fun getDeflectionLimit(span: Double): Double {
        // SBC 304 Table 24.2.2: L/360 for live load
        return span * 1000 / 360.0
    }

    // ══════════════════════════════════════════════════════════════════════
    // دوال مساعدة
    // ══════════════════════════════════════════════════════════════════════

    private fun calculateBeta1(fc: Double): Double {
        // SBC 304 §22.2.2.4.3: β₁ falls from 0.85 at f'c ≤ 28 to 0.65 at f'c ≥ 55
        return when {
            fc <= 28 -> 0.85
            fc >= 55 -> 0.65
            else -> 0.85 - (0.05 * (fc - 28) / 7)
        }
    }

    /**
     * اختيار أسياخ مناسبة حسب المساحة المطلوبة (مقاسات السوق السعودي)
     */
    private fun selectSBCBars(requiredArea: Double, width: Double, firstCentreMm: Double, preferredDia: Double? = null): String {
        // Available bar sizes (app list), NOT a code value. Bars go by the section width in rows (BeamBarLayout), no count cap;
        // when nothing fits in 3 rows the fewest-bar choice is returned and the caller's layout check fails it ("section too small").
        val dias: List<Int> = preferredDia?.let { listOf(it.toInt()) } ?: listOf(12, 16, 19, 22, 25, 29, 32)
        val pick = BeamRowFit.select(BeamBarLayout.Code.SBC_ACI, width, requiredArea, 0.0, dias, 6, firstCentreMm)
        return "${pick.count}Ø${pick.dia}"
    }

    /** Count and diameter from a bar string like "5Ø20"; null for "None". */
    private fun parseSBCBarAreaCount(barString: String): Pair<Int, Int>? {
        if (!barString.contains("Ø")) return null
        return try { val p = barString.split("Ø"); p[0].trim().toInt() to p[1].trim().toInt() } catch (e: Exception) { null }
    }

    /**
     * تحليل نص الأسياخ واستخراج المساحة الإجمالية
     */
    private fun parseSBCBarArea(barString: String): Double {
        if (barString == "None" || !barString.contains("Ø")) return 0.0
        try {
            val parts = barString.split("Ø")
            val count = parts[0].trim().toInt()
            val dia = parts[1].trim().toInt().toDouble()
            return count * PI * dia * dia / 4
        } catch (e: Exception) {
            return 0.0
        }
    }

    /**
     * Skin reinforcement, clause 9.7.2.3: a beam with h exceeding 900 mm takes longitudinal skin reinforcement
     * uniformly distributed on both side faces for a distance h/2 from the tension face, spaced not more than s of
     * 24.3.2 with cc taken to the skin bar.
     *
     * The clause prints no area minimum and no bar size: R9.7.2.3 puts the size at No. 10 to No. 16 and records that
     * the spacing, not the bar size, is what research ties to crack width. So the app issues the smallest bar of that
     * range and claims no area minimum, and it takes the 24.3.2 spacing cap from the caller rather than computing a
     * second copy of the table here. With no cap it issues no number and says which one is missing.
     */
    override fun sideReinforcement(
        width: Double,
        totalDepth: Double,
        effectiveDepth: Double,
        tensionSteelArea: Double,
        crackSpacingLimitMm: Double?
    ): SideReinforcementAnswer {
        if (totalDepth <= SBC_SKIN_DEPTH_MM) {
            return SideReinforcementAnswer.NoneRequired(
                clause = "SBC 304 §9.7.2.3",
                basisNote = "SBC 304 §9.7.2.3 asks for skin reinforcement only where h exceeds 900 mm, so at this depth the " +
                    "clause asks for none."
            )
        }
        val extent = totalDepth / 2.0
        if (crackSpacingLimitMm == null || crackSpacingLimitMm <= 0.0) {
            return SideReinforcementAnswer.NotIssued(
                "SBC 304 §9.7.2.3 spaces the skin bars at s of 24.3.2, and that cap has not been computed for this section, " +
                    "so no spacing is issued rather than one nobody printed."
            )
        }
        val barsPerFace = maxOf(1, ceil(extent / crackSpacingLimitMm).toInt() - 1)
        val spacing = extent / (barsPerFace + 1)
        return SideReinforcementAnswer.Issued(
            SideReinforcement(
                barsPerFace = barsPerFace,
                diameterMm = SBC_SKIN_BAR_MM,
                spacingMm = spacing,
                extentMm = extent,
                areaPerFaceMm2 = RebarCatalog.totalAreaMm2(barsPerFace, SBC_SKIN_BAR_MM),
                clause = "SBC 304 §9.7.2.3",
                basisNote = "SBC 304 §9.7.2.3: a beam with h exceeding 900 mm takes longitudinal skin reinforcement " +
                    "uniformly distributed on both side faces for a distance h/2 from the tension face, spaced not " +
                    "more than s of 24.3.2 with cc taken to the skin bar. The clause prints no area minimum, so none " +
                    "is claimed; R9.7.2.3 puts the size at No. 10 to No. 16, so the app issues " +
                    SBC_SKIN_BAR_MM + " mm."
            )
        )
    }

}
