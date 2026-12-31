package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*

/**
 * التصميم الزلزالي حسب الكود المصري للأحمال ECP 201-2012 — طريقة الحمل الاستاتيكي المكافئ.
 *
 * المصدر: مسح الكود نفسه (ECP 201-2012) للجداول 8-2(أ) و8-3 و8-9 والملحق (8-ب)، ومذكرات المحاضرة لما تبقى:
 *  - المناطق الزلزالية وعجلة الأرض ag (ECP 201 Table 8-2(أ)، قُرئت 2026-12-10): الكود نفسه
 *  - فئات التربة A-E ومعاملات طيف النوع (1) S, TB, TC, TD (Table 8-3 من مسح الكود، قُرئت 2026-12-10):
 *    الكود نفسه
 *  - معامل الأهمية γI (فئات I..IV = 1.40/1.20/1.00/0.80، ECP 201 Table 8-9 في البند 8-7-6، قُرئت 2026-12-10):
 *    الكود نفسه
 *  - Fb = Sd(T1) × λ × W/g والدور T1 = Ct H^(3/4) ومعاملات Ct (ECP 201 Annex 8-B، Eq. B-1، قُرئت
 *    2026-12-10): الكود نفسه
 *  - معامل التصحيح λ = 0.85 عند T1 ≤ 2TC وعدد الأدوار > 2 وإلا 1.00 (ECP 201 Eq. 8-16 وشرط λ)
 *  - توزيع القوى على الأدوار: Fi = Fb × ui Wi / Σ(uj Wj) (معادلة 8-17)، وبالشكل الخطي Fi = Fb × zi Wi / Σ(zj Wj)
 *    (معادلة 8-18، البند 8-3-7-2-3 فقرة 4): الكود نفسه، والبند لا يطبع أي أس k
 *  - الإزاحة النسبية بين الأدوار وحدودها: drv = dr·ν ≤ 0.0050h / 0.0075h / 0.01h حسب فئة العناصر غير
 *    الإنشائية (بند 8-8-3-2، المعادلات 8-30 و8-31 و8-32، وν من الجدول 8-10، قُرئت 2026-12-10): الكود نفسه
 *  - المثال المحلول (أسوان، 8 أدوار، Fb = 960.85 kN): المذكرة — متجه اختبار ذهبي
 *
 * ملاحظات النطاق:
 *  - فئات التربة في ECP 201 هي A إلى E: الجدول 8-3 يسرد الفئة E بمعاملاتها (S = 1.60، TB = 0.05،
 *    TC = 0.25، TD = 1.20 في طيف النوع 1). النوع (1) لكل مناطق الجمهورية والنوع (2) للساحل (بند 8-4-2-1).
 *  - البند 8-4-2-1 (البند الفرعي 4) يفرض ألا تقل عجلة الأرض التصميمية ag على ساحل البحر الأحمر جنوب سفاجة حتى
 *    40 كم من الساحل عن 0.15 g. هذا إقرار من المهندس عن موقع المنشأ، لا يستنتجه التطبيق من منطقة أو مدينة،
 *    وافتراضه false حتى يقوله المهندس، فلا تتغير أي نتيجة سابقة.
 *  - Ct يُمرَّر من الشاشة حسب النظام الإنشائي بثلاث قيم الكود نفسها (الملحق 8-ب، Eq. B-1): 0.085 إطارات
 *    فولاذية مقاومة للعزوم، 0.075 إطارات خرسانية مقاومة للعزوم، 0.050 لكل المنشآت الأخرى. والمعادلة B-1
 *    مقررة للمنشآت حتى ارتفاع 60.0 م، وما فوق ذلك يُذكر في النتيجة ولا تُخترع فترة بديلة.
 *  - الإزاحة المقدرة هي إزاحة القمة من الطيف التصميمي بنموذج المذبذب المكافئ (تقدير إرشادي فقط، وليس تحققاً من الانحراف الطابقي لإطار متعدد الأدوار) (نفس نموذج
 *    الطريقة الاستاتيكية المكافئة): Δ = Sd(T1) × g × (T1/2π)². لا يوجد ضرب إضافي في R لأن
 *    الطيف التصميمي Sd يتضمن الاختزال بـ R أصلاً. ومنها تُشتق الإزاحة التصميمية ds = 0.7 R dc (بند 8-7-4،
 *    معادلة 8-25) بحد أعلى هو الإزاحة من الطيف المرن (بند 8-4-2-2).
 */
class ECPSeismic(
    /**
     * Ct of T1 = Ct H^0.75 by structural system (ECP 201 Annex 8-B, Eq. B-1): 0.085 steel moment-resisting
     * frames, 0.075 reinforced concrete frames and braced steel frames, 0.050 all other structures.
     * Default: RC frames.
     * Method B-1 is stated for structures up to 60.0 m in height; above that the result carries a note.
     */
    private val ct: Double = 0.075,
    /**
     * Number of storeys above foundation. ECP 201-2012 8-3-7-2-2, with Eq. 8-16, states lambda = 0.85 where T1 is
     * not more than 2 Tc AND the building has more than two storeys, and 1.00 where T1 exceeds 2 Tc. Both
     * conditions sit on the 0.85 branch: the storey count decides the second one, so it is an input here.
     * The storey count is what decides the second condition, so it is an input here and not a note. null = unknown:
     * lambda = 1.00, the unreduced value, and the result says the reduction was not applied.
     */
    private val storeys: Int? = null,
    /**
     * Whether the frame meets the limited-ductility detailing of ECP 203-2025 clause 6-8-2-2. Where it does
     * not, clause 6-8-2-1 requires the seismic loads to be computed with 85% of the R value for
     * limited-ductility frames from ECP 201, provided the structure is analysed, designed and detailed to
     * chapters 3, 4, 6 and 7 for columns and beams. false is the conservative default: the reduction applies
     * unless the detailing is confirmed.
     */
    private val meetsLimitedDuctilityDetailing: Boolean = false,
    /**
     * Which spectrum of ECP 201 Figure 8-2 this run is computed on (Table 8-3 column): Type (1) for every zone of
     * the Republic, Type (2) for the coastal strip within 40 km of the Mediterranean (8-4-2-1). The engineer states
     * it for the site; nothing here infers it from a zone or a city. Type (1) is the default, so every result that
     * existed before this parameter is the same result.
     */
    val spectrumType: SeismicSpectrumType = SeismicSpectrumType.TYPE_1,
    /**
     * Whether the site is on the Red Sea coast south of Safaga, within 40 km of the coast. ECP 201 clause 8-4-2-1
     * item 4 puts a floor under ag there: not less than 0.15 g, whatever zone the site is in. The engineer states it
     * for the site; nothing here infers it from a zone or a city, because the app cannot know where the site is.
     * false is the default, so every result that existed before this parameter is the same result.
     */
    val redSeaCoast: Boolean = false,
    /**
     * Structural system whose Table 8-4 row supplies eta, the damping correction factor of the ELASTIC horizontal
     * spectrum (8-4-2-2, Eqs 8-2 to 8-5). It does not enter the design spectrum the base shear is computed from
     * (Eqs 8-11 to 8-14), which carries no damping factor. Reinforced concrete is eta = 1.00, the default.
     */
    val structuralSystem: SeismicStructuralSystem = SeismicStructuralSystem.REINFORCED_CONCRETE
) : SeismicDesign {

    /**
     * معاملات التربة حسب ECP 201 — طيف النوع (1)، فئات A إلى E (الجدول 8-3، قُرئ 2026-12-10)
     * s: Soil Factor, tb: بداية مرحلة الثبات، tc: نهاية مرحلة الثبات، td: بداية مرحلة الإزاحة
     */
    private data class SoilParameters(val s: Double, val tb: Double, val tc: Double, val td: Double)

    companion object {
        /**
         * Floor under the design ground acceleration on the Red Sea coast south of Safaga, within 40 km of the
         * coast: 0.15 g (ECP 201 clause 8-4-2-1, item 4).
         */
        const val AG_FLOOR_RED_SEA_COAST = 0.15

        // عجلة الأرض التصميمية ag (بنسبة من g) — ECP 201 Table 8-2(أ) (المذكرة)
        private val ZONE_FACTORS = mapOf(
            SeismicZone.ZONE_1 to 0.10,
            SeismicZone.ZONE_2 to 0.125,
            SeismicZone.ZONE_3 to 0.15,
            SeismicZone.ZONE_4 to 0.20,
            SeismicZone.ZONE_5 to 0.25,
            SeismicZone.ZONE_5B to 0.30
        )

        // معاملات التربة — الجدول 8-3 من مسح الكود (قُرئت 2026-12-10).
        // النوع (1): العمود المستخدم لكل مناطق الجمهورية. كل صفوف A إلى D مطابقة لما كان في المذكرة، والفئة E
        // (التربة اللينة) مأخوذة من الصف نفسه في الجدول.
        private val SOIL_PARAMS_TYPE_1 = mapOf(
            SoilType.A to SoilParameters(1.0, 0.05, 0.25, 1.2),
            SoilType.B to SoilParameters(1.35, 0.05, 0.25, 1.2),
            SoilType.C to SoilParameters(1.5, 0.10, 0.25, 1.2),
            SoilType.D to SoilParameters(1.8, 0.10, 0.30, 1.2),
            SoilType.E to SoilParameters(1.6, 0.05, 0.25, 1.2)
        )

        // النوع (2): الشريط الساحلي على البحر المتوسط حتى 40 كم (بند 8-4-2-1) — نفس الجدول، العمود الثاني.
        private val SOIL_PARAMS_TYPE_2 = mapOf(
            SoilType.A to SoilParameters(1.0, 0.15, 0.40, 2.0),
            SoilType.B to SoilParameters(1.2, 0.15, 0.50, 2.0),
            SoilType.C to SoilParameters(1.15, 0.20, 0.60, 2.0),
            SoilType.D to SoilParameters(1.35, 0.20, 0.80, 2.0),
            SoilType.E to SoilParameters(1.4, 0.15, 0.50, 2.0)
        )

    }

    /**
     * Parameters of a subsoil class from Table 8-3. Every class the enum carries has a row on that table, so a
     * missing key is a programming error in this file, not a statement about the code: it throws an
     * [IllegalStateException] and names the class, instead of telling the engineer the code has no such class.
     */
    /** The Table 8-3 column the chosen spectrum type selects. */
    private fun soilTable(): Map<SoilType, SoilParameters> =
        if (spectrumType == SeismicSpectrumType.TYPE_2) SOIL_PARAMS_TYPE_2 else SOIL_PARAMS_TYPE_1

    private fun soilParams(soilType: SoilType): SoilParameters =
        soilTable()[soilType] ?: error("no ECP 201 Table 8-3 row is held for subsoil class $soilType")

    /**
     * The ag this run is computed with for a zone: the Table 8-2(a) value of the zone, raised to the 8-4-2-1 item 4
     * floor where the engineer stated the site is on the Red Sea coast south of Safaga. The floor only raises; a
     * zone already at or above 0.15 g keeps its own value.
     */
    private fun groundAcceleration(zoneAg: Double): Double =
        if (redSeaCoast) max(zoneAg, AG_FLOOR_RED_SEA_COAST) else zoneAg

    /**
     * حساب القص القاعدي (Base Shear) وفقاً لطيف الاستجابة التصميمي Sd(T)
     * Fb = Sd(T1) × λ × W/g مع Sd بوحدات g (ECP 201 Eq. 8-16)
     */
    override fun calculateBaseShear(
        totalWeight: Double,
        seismicZone: SeismicZone,
        soilType: SoilType,
        importanceFactor: Double,
        responseModificationFactor: Double,
        buildingHeight: Double
    ): SeismicBaseShearResult {
        // ── InputGuard (ADR-010) — ECP 201 ──
        InputGuard.positive("totalWeight", totalWeight)
        InputGuard.notNull("seismicZone", seismicZone)
        InputGuard.notNull("soilType", soilType)
        InputGuard.positive("importanceFactor", importanceFactor)
        InputGuard.positive("responseModificationFactor", responseModificationFactor)
        InputGuard.positive("buildingHeight", buildingHeight)
        InputGuard.positive("ct", ct)

        // Two buckets, not one list with a flag: a warning that changes the base shear is printed next to the base
        // shear, and a note that changes nothing is printed in the notes card. Each bucket keeps its English twin, so
        // the two are index-parallel by construction.
        val governing = mutableListOf<Warn>()
        val notes = mutableListOf<Warn>()

        val h = buildingHeight
        val zoneAg = ZONE_FACTORS[seismicZone] ?: 0.15
        val ag = groundAcceleration(zoneAg)
        val params = soilParams(soilType)

        // ECP 201 8-4-2-1 item 4: on the Red Sea coast south of Safaga within 40 km, ag is not less than 0.15 g. The
        // floor changes the demand every other number on the page sits on, so it is said where the base shear is,
        // with both accelerations, instead of being folded silently into the zone's value.
        if (ag > zoneAg + 1e-12) {
            governing += Warn(
                "الموقع على ساحل البحر الأحمر جنوب سفاجة حتى 40 كم من الساحل، والبند 8-4-2-1 (البند الفرعي 4) يفرض " +
                    "ألا تقل عجلة الأرض التصميمية ag هناك عن 0.15 g. عجلة المنطقة المختارة ${"%.3f".format(zoneAg)} g " +
                    "فارتُفعت إلى ${"%.3f".format(ag)} g، والقص القاعدي والطيف المعروض والإزاحات التالية له محسوبة " +
                    "كلها بهذه القيمة المرفوعة",
                "The site is on the Red Sea coast south of Safaga within 40 km of the coast, and ECP 201 clause 8-4-2-1 " +
                    "item 4 puts a floor of 0.15 g under the design ground acceleration there. The chosen zone's ag is " +
                    "${"%.3f".format(zoneAg)} g, so it was raised to ${"%.3f".format(ag)} g, and the base shear, the " +
                    "plotted spectrum and the displacements that follow are all computed with the raised value"
            )
        }

        // T1 = Ct × H^0.75 (ECP 201 Annex 8-B, Eq. B-1); Ct is the structural system chosen on the screen.
        val period = ct * h.pow(0.75)

        // ECP 203-2025 clause 6-8-2-1: where the limited-ductility detailing of 6-8-2-2 is not met, the
        // seismic loads are computed with 85% of the R value for limited-ductility frames from ECP 201.
        val rDesign = if (meetsLimitedDuctilityDetailing) responseModificationFactor else 0.85 * responseModificationFactor
        if (!meetsLimitedDuctilityDetailing) {
            governing += Warn(
                "خُفِّض معامل التصرف R إلى 85% من القيمة المدخلة (${"%.2f".format(responseModificationFactor)} -> " +
                    "${"%.2f".format(rDesign)}): لم تُثبت اشتراطات المطاوعة المحدودة. ولا يُسمح بهذا التخفيض إلا إذا كان المنشأ محللاً ومصمماً ومفصلاً وفق اشتراطات المطاوعة للأعمدة والكمرات، وهذه الصفحة لا تتحقق من هذا التفصيل؛ لذلك طُبِّق التخفيض وحُسب القص القاعدي بهذا المعامل",
                "R reduced to 85% of the typed value (${"%.2f".format(responseModificationFactor)} -> " +
                    "${"%.2f".format(rDesign)}): the limited-ductility detailing is not confirmed. The reduction is permitted only where the structure is analysed, designed and detailed to those provisions, and this page cannot confirm that detailing, so the reduction is applied and this R is the one the base shear was computed with"
            )
        }

        // Sd(T1) بوحدات g — 8-4-2-5 (Eqs 8-11 to 8-14)
        val sdValue = calculateSd(period, ag, importanceFactor, params, rDesign)

        // ECP 201 8-4-2-5 puts a floor under Sd on the two descending branches (Eqs 8-13 and 8-14): not less than
        // 0.20 a_g gamma_I. The floor is the only minimum the code puts under the base shear - 8-7-3-2-2 (Eq. 8-16)
        // gives Fb = Sd(T1) lambda W/g with no minimum of its own - so when it governs, the demand every other
        // number on the page sits on is the floor's value and not the spectral formula's. Saying so is the whole
        // point: a silently raised Sd reads as a computed one.
        val sdFloor = 0.2 * ag * importanceFactor
        val floorGoverns = period > params.tc && sdValue - sdFloor <= 1e-12
        if (floorGoverns) {
            governing += Warn(
                "الحد الأدنى في البند 8-4-2-5 هو الذي يحكم القص القاعدي: قيمة الطيف التصميمي عند T1 = " +
                    "${"%.3f".format(period)} ثانية أقل من 0.20 a_g γ_I = ${"%.5f".format(sdFloor)}، فارتُفعت " +
                    "Sd(T1) إلى هذا الحد (المعادلتان 8-13 و8-14)، والقص القاعدي محسوب بهذه القيمة المرفوعة لا " +
                    "بالمعادلة الطيفية وحدها. ونفس القيمة المرفوعة هي التي تعطي الإزاحة المقدرة للقمة dc والإزاحة " +
                    "التصميمية ds والإزاحات النسبية التالية لهما، فالحد الأدنى يحكم هذه الأرقام أيضًا",
                "The floor of 8-4-2-5 governs the base shear: the design spectrum at T1 = " +
                    "${"%.3f".format(period)} s falls below 0.20 a_g gamma_I = ${"%.5f".format(sdFloor)}, so Sd(T1) " +
                    "was raised to that floor (Eqs. 8-13 and 8-14) and the base shear is computed with the raised " +
                    "value, not with the spectral formula alone. The same raised value gives the roof displacement " +
                    "estimate dc, the design displacement ds and the storey drifts that follow from them, so the " +
                    "floor governs those numbers too"
            )
        }

        // معامل التصحيح λ — T1 ≤ 2TC وأكثر من دورين → 0.85، وإلا 1.00 (مع Eq. 8-16)
        val lambda = if (period <= 2.0 * params.tc && (storeys ?: 0) > 2) 0.85 else 1.00
        if (storeys == null && period <= 2.0 * params.tc) {
            governing += Warn(
                "لم يُدخل عدد الأدوار: λ = 1.00 قيمة احتياطية غير مخفَّضة، وليست إثباتًا لانطباق الشرط (تخفيض 0.85 يشترط T1 < 2TC وأكثر من دورين)",
                "Number of storeys not supplied: lambda = 1.00 is an unreduced fallback, not a verified applicability finding (0.85 needs T1 < 2TC and more than 2 storeys)"
            )
        }

        // lambda 1.00 with T1 < 2TC means the 0.85 reduction was NOT applied because the storey count
        // is unknown or <= 2: an unreduced fallback, not a verified applicability finding.
        val lambdaNote = if (lambda == 1.00 && period <= 2.0 * params.tc) " unreduced fallback, storeys unknown or <= 2; applicability not verified" else ""
        val baseShear = sdValue * lambda * totalWeight

        // ── الإزاحة الكلية المقدرة (نموذج المذبذب المكافئ من الطيف التصميمي) ──
        // Δ = Sd(T1) × g × (T1/2π)² — Sd يتضمن 1/R فلا ضرب إضافي في R
        val g = 9.81
        val omega = 2.0 * PI / period
        val deltaRoof = sdValue * g / (omega * omega)                                  // m
        // الإزاحة من الطيف المرن (بند 8-4-2-2): الحد الأعلى الذي لا يجوز أن تتجاوزه ds في البند 8-7-4
        val selAtT1 = getResponseSpectrum(period, 0.05, soilType, ag, importanceFactor).spectralAcceleration
        val deltaElasticRoof = if (sdValue > 0.0) deltaRoof * (selAtT1 / sdValue) else 0.0             // m
        // ds = 0.7 R dc (معادلة 8-25): R من الجدول 8-أ وهو القيمة المُدخلة نفسها، لا 85% التي حُسب بها القص
        val dsRoofUncapped = 0.7 * responseModificationFactor * deltaRoof                              // m
        val dsRoof = minOf(dsRoofUncapped, deltaElasticRoof)                                          // m
        notes += Warn(
            "الإزاحة المقدرة للقمة من الطيف التصميمي dc = ${"%.1f".format(deltaRoof * 1000.0)} مم، تقدير بنموذج " +
                "المذبذب المكافئ وليس تحليلاً إنشائياً. والإزاحة التصميمية ds = 0.7 R dc (بند 8-7-4، معادلة 8-25) " +
                "بـ R = ${"%.2f".format(responseModificationFactor)} من الجدول 8-أ (القيمة المُدخلة، لا الـ 85% التي " +
                "حُسب بها القص) = ${"%.1f".format(dsRoofUncapped * 1000.0)} مم، وحدُّها الأعلى الإزاحة من الطيف المرن " +
                "${"%.1f".format(deltaElasticRoof * 1000.0)} مم (بند 8-4-2-2)، فـ ds = ${"%.1f".format(dsRoof * 1000.0)} مم",
            "Roof displacement dc = ${"%.1f".format(deltaRoof * 1000.0)} mm from the design spectrum, an " +
                "equivalent-SDOF estimate and not a structural analysis. The design displacement ds = 0.7 R dc " +
                "(8-7-4, Eq. 8-25) with R = ${"%.2f".format(responseModificationFactor)} from Table 8-أ (the typed " +
                "value, not the 85% the base shear was computed with) = ${"%.1f".format(dsRoofUncapped * 1000.0)} mm, " +
                "and its upper bound is the elastic-spectrum displacement ${"%.1f".format(deltaElasticRoof * 1000.0)} mm " +
                "(8-4-2-2), so ds = ${"%.1f".format(dsRoof * 1000.0)} mm"
        )

        // Annex (8-B) method B-1, T1 = Ct H^0.75, is stated for structures up to 60.0 m. Above that height the code
        // offers Rayleigh (Eq. B-2) or an analysis, and this page applies B-1 at any height. The limit is stated
        // rather than left silent, and no replacement period is invented here.
        if (h > 60.0) {
            governing += Warn(
                "طريقة الملحق (8-ب) B-1 (T1 = Ct H^(3/4)) مقررة للمنشآت حتى ارتفاع 60.0 متر؛ وهذا المنشأ ارتفاعه " +
                    "H = ${"%.1f".format(h)} متر، أي أن T1 هنا مأخوذ من طريقة خارج نطاقها المقرر. والملحق يعطي بديلين: " +
                    "معادلة Rayleigh (B-2) بشرط ألا تزيد على 1.2 مرة قيمة B-1، أو التحليل الإنشائي.",
                "Annex 8-B method B-1 is stated for structures up to 60.0 m; this building is H = " +
                    "${"%.1f".format(h)} m, so T1 here comes from a method outside its stated range. The annex gives " +
                    "two other routes: the Rayleigh formula (Eq. B-2), which must not exceed 1.2 times the B-1 value, " +
                    "or a structural analysis."
            )
        }

        // ECP 201 Table 8-4 holds the damping correction factors η and ηv by structural system. η belongs to the
        // horizontal ELASTIC spectrum Se (Eqs 8-2 to 8-5, which is where the table is defined) and ηv to the elastic
        // VERTICAL spectrum Sve (8-4-2-3, Eqs 8-6 to 8-9). The base shear, the storey forces and the plotted curve
        // come from the DESIGN spectrum Sd (Eqs 8-11 to 8-14), which carries no damping factor at all.
        //
        // One number on the page does carry η, and the note used to deny it: the elastic upper bound on ds is taken
        // from Se (8-4-2-2) at the line above, so η scales roofElasticDisplacementMm. It cannot change ds for any
        // system in the table - ds = 0.7 R dc meets a bound of R η dc whenever 0.7 <= η, and the table's smallest η
        // is 0.95 - but "no Table 8-4 factor enters any number" was false, and a page that says a factor is unused
        // while using it is the kind of sentence a reviewer is right to distrust. Sve and ηv are genuinely not
        // computed here, and the note says only that.
        notes += Warn(
            "لا يدخل أي معامل من الجدول 8-4 في القص القاعدي ولا في قوى الأدوار ولا في المنحنى المرسوم: الثلاثة محسوبة " +
                "من الطيف التصميمي Sd (ECP 201 معادلات 8-11 إلى 8-14) الذي لا يحمل معامل إضمحلال. ويدخل معامل η في رقم " +
                "واحد: الحد الأعلى لإزاحة التصميم ds المأخوذ من الطيف المرن الأفقي Se (بند 8-4-2-2، المعادلات 8-2 إلى " +
                "8-5) بـ η = ${"%.2f".format(structuralSystem.eta)} لنظام ${structuralSystem.displayName}. وهذا الحد لا " +
                "يحكم في أي نظام من الجدول، لأن ds = 0.7 R dc يبقى تحته متى كان 0.7 ≤ η وأصغر η في الجدول 0.95. " +
                "والطيف المرن الرأسي Sve (بند 8-4-2-3، المعادلات 8-6 إلى 8-9) ومعامله ηv لا يُحسبان على هذه الصفحة.",
            "No Table 8-4 factor enters the base shear, the storey forces or the plotted curve: all three come from " +
                "the design spectrum Sd (ECP 201 Eqs. 8-11 to 8-14), which carries no damping factor. One number does " +
                "carry eta: the elastic upper bound on the design displacement ds, taken from the horizontal elastic " +
                "spectrum Se (8-4-2-2, Eqs. 8-2 to 8-5) with eta = ${"%.2f".format(structuralSystem.eta)} for " +
                "${structuralSystem.displayName}. That bound cannot govern for any system in the table, because " +
                "ds = 0.7 R dc stays under a bound of R eta dc whenever 0.7 <= eta, and the smallest eta in the table " +
                "is 0.95. The vertical elastic spectrum Sve (8-4-2-3, Eqs. 8-6 to 8-9) and its eta_v are not computed " +
                "here."
        )

        return SeismicBaseShearResult(
            baseShear = baseShear,
            zoneFactor = ag,
            soilFactor = params.s,
            importanceFactor = importanceFactor,
            responseModification = rDesign,
            calculationFormula = "Fb = Sd(T1) × λ × W / g  (λ = ${"%.2f".format(lambda)}${lambdaNote}, T1 = ${"%.3f".format(period)} s, Ct = ${"%.3f".format(ct)})",
            codeReference = CodeReference.ECP.SEISMIC_BASE_SHEAR,
            warnings = notes.map { it.display }, warningsEn = notes.map { it.en },
            governingWarnings = governing.map { it.display }, governingWarningsEn = governing.map { it.en },
            fundamentalPeriod = period,
            roofDisplacement = deltaRoof * 1000.0,
            roofElasticDisplacementMm = deltaElasticRoof * 1000.0,
            designRoofDisplacementMm = dsRoofUncapped * 1000.0,
            // The base shear itself computes no storey drift: the drifts need the storey levels, so they come from
            // assessStoreyDrift. [driftIsSafe] keeps its "no verdict" value (false), never a pass nothing earned.
            maxStoryDrift = 0.0,
            allowableDrift = 0.0,
            driftRatio = 0.0,
            driftIsSafe = false,
            spectrumType = spectrumType,
            redSeaCoastFloorApplied = ag > zoneAg + 1e-12,
            seismicZone = seismicZone,
            controlPeriodTcS = params.tc
        )
    }

    /**
     * سلسلة الإزاحات في البند 8-7-4 والإزاحة النسبية بين الأدوار، على الشكل الخطي الذي يسمح به البند 8-7-2-3-3.
     *
     * يفصلها عن [calculateBaseShear] أن الإزاحة النسبية تحتاج مناسيب الأدوار، والقص القاعدي لا يحتاجها. ولذلك
     * تُعاد النتيجة منسوخةً مع الإزاحات مملوءة، بدل أن تُخترع مناسيب من ارتفاع المبنى.
     *
     * وتُطبَّق على النتيجة حدود البند 8-8-3-2 (المعادلات 8-30 و8-31 و8-32) على drv = dr·ν، ومعامل حساسية
     * الإزاحة النسبية θ من البند 8-8-2-2 (معادلة 8-29). وفئة العناصر غير الإنشائية تُمرَّر من الشاشة؛ وإن لم
     * تُمرَّر فالإزاحة النسبية تُعرض بلا حد وبلا حكم، مع الحدود الثلاثة كأرقام، لأن الحكم على فئة لم يخترها
     * المهندس حكم على شيء لم يقله.
     */
    fun assessStoreyDrift(
        base: SeismicBaseShearResult,
        floorWeightsKn: List<Double>,
        levelHeightsM: List<Double>,
        nonStructural: ECPStoreyDrift.NonStructuralElements? = null
    ): SeismicBaseShearResult {
        // R في معادلة 8-25 هو قيمة الجدول 8-أ المُدخلة، والنتيجة تحمل R بعد تخفيض 85% عند عدم إثبات المطاوعة
        val tableR = if (meetsLimitedDuctilityDetailing) base.responseModification else base.responseModification / 0.85
        val chain = ECPStoreyDrift.chain(
            roofDcMm = base.roofDisplacement,
            roofDsUncappedMm = base.designRoofDisplacementMm,
            roofElasticMm = base.roofElasticDisplacementMm,
            levelHeightsM = levelHeightsM
        )
        if (chain == null) {
            val ar = "لم تُحسب الإزاحة النسبية بين الأدوار: مناسيب الأدوار الممررة لا تصلح لهذه السلسلة " +
                "(لازم مناسيب موجبة متزايدة عددها عدد الأدوار، وإزاحة قمة موجبة). فلا إزاحة نسبية ولا حكم عليها هنا."
            val en = "The storey drifts were not computed: the storey levels passed in cannot carry the chain " +
                "(positive ascending levels, one per storey, and a positive roof displacement are required). " +
                "No drift and no drift verdict is reported here."
            return base.copy(
                driftIsSafe = false,
                driftWarnings = base.driftWarnings + ar,
                driftWarningsEn = (base.driftWarningsEn ?: emptyList()) + en,
                warnings = base.warnings + ar,
                warningsEn = (base.warningsEn ?: emptyList()) + en
            )
        }

        val notesAr = mutableListOf<String>()
        val notesEn = mutableListOf<String>()
        val driftAr = mutableListOf<String>()
        val driftEn = mutableListOf<String>()
        val governingAr = mutableListOf<String>()
        val governingEn = mutableListOf<String>()

        val (basisAr, basisEn) = ECPStoreyDrift.basis(chain, tableR)
        notesAr += basisAr
        notesEn += basisEn

        // Vtot من نفس التوزيع الذي تعرضه الصفحة، ثم معامل θ من معادلة 8-29 (بند 8-8-2-2)
        val shears = distributeSeismicForces(
            baseShear = base.baseShear,
            floorWeights = floorWeightsKn,
            floorHeights = levelHeightsM,
            fundamentalPeriod = base.fundamentalPeriod.takeIf { it > 0.0 }
        ).map { it.storyShear }
        val scopeReasons = ECPStoreyDrift.scopeReasons(levelHeightsM.last(), base.fundamentalPeriod, base.controlPeriodTcS)
        val withTheta = ECPStoreyDrift.stability(chain, floorWeightsKn, shears)
        if (withTheta == null) {
            notesAr += "لم يُحسب معامل حساسية الإزاحة النسبية θ (بند 8-8-2-2): أوزان الأدوار أو قصها الممررة لا تصلح " +
                "لتكوين Ptot وVtot، فلا θ ولا حكم على التأثيرات الثانوية هنا."
            notesEn += "The P-Delta sensitivity coefficient theta (8-8-2-2) was not computed: the storey weights or " +
                "shears passed in cannot form Ptot and Vtot, so there is no theta and no second-order verdict here."
        } else {
            val (thetaAr, thetaEn) = ECPStoreyDrift.thetaNote(withTheta, inScope = scopeReasons.isEmpty())
            notesAr += thetaAr
            notesEn += thetaEn
            val thetaRow = ECPStoreyDrift.governingTheta(withTheta)
            val thetaValue = thetaRow?.theta
            if (thetaRow != null && thetaValue != null) {
                when (ECPStoreyDrift.band(thetaValue)) {
                    ECPStoreyDrift.ThetaBand.PDELTA_ANALYSIS, ECPStoreyDrift.ThetaBand.NOT_PERMITTED -> {
                        driftAr += thetaAr
                        driftEn += thetaEn
                    }
                    else -> Unit
                }
                if (ECPStoreyDrift.band(thetaValue) == ECPStoreyDrift.ThetaBand.NOT_PERMITTED) {
                    governingAr += String.format(
                        java.util.Locale.US,
                        "معامل حساسية الإزاحة النسبية θ = %.3f في الدور %d يزيد على 0.30، وهو غير مسموح بالبند " +
                            "8-8-2-2 فقرة 5، فالنظام لا يجتاز شرط الاستقرار الجانبي بهذا الحساب",
                        thetaValue, thetaRow.storey
                    )
                    governingEn += String.format(
                        java.util.Locale.US,
                        "The P-Delta sensitivity coefficient theta = %.3f at storey %d is above the 0.30 that " +
                            "8-8-2-2 item 5 does not permit, so the system does not pass the lateral-stability " +
                            "condition on this calculation",
                        thetaValue, thetaRow.storey
                    )
                }
            }
        }

        // حد البند 8-8-3-2 على drv = dr·ν. ولا حد ولا حكم إن لم تُذكر الفئة أو تعذّر قراءة ν: الحكم على فئة لم
        // يخترها المهندس حكم على شيء لم يقله، حتى لو كانت أشد الفئات.
        val nuValue = ECPStoreyDrift.nu(base.importanceFactor)
        val limited = if (nonStructural != null && nuValue != null && scopeReasons.isEmpty())
            ECPStoreyDrift.applyLimit(withTheta ?: chain, nonStructural, nuValue) else null
        var driftIsSafe = false
        var maxDriftMm = 0.0
        var allowableMm = 0.0
        var driftRatioValue = 0.0
        if (nuValue == null) {
            val ar = String.format(
                java.util.Locale.US,
                "لم يُطبَّق حد الإزاحة النسبية (بند 8-8-3-2): معامل الأهمية γI = %.2f ليس أحد قيم الجدول 8-9 " +
                    "الأربع (1.40 و1.20 و1.00 و0.80)، فلا تُقرأ مجموعة الأهمية ولا معامل التخفيض ν من الجدول 8-10، " +
                    "ولا يُخترع ν من خارج الجدول. فالإزاحة النسبية معروضة بلا حد وبلا حكم.",
                base.importanceFactor
            )
            val en = String.format(
                java.util.Locale.US,
                "No interstorey drift limit is applied (8-8-3-2): the importance factor gamma_I = %.2f is not one of " +
                    "Table 8-9's four values (1.40, 1.20, 1.00, 0.80), so the importance group and the displacement " +
                    "reduction factor nu of Table 8-10 cannot be read, and no nu is invented from outside the table. " +
                    "The drift is reported with no limit and no verdict.",
                base.importanceFactor
            )
            notesAr += ar
            notesEn += en
            driftAr += ar
            driftEn += en
        } else if (scopeReasons.isNotEmpty()) {
            val (scopeAr, scopeEn) = ECPStoreyDrift.scopeNote(scopeReasons)
            notesAr += scopeAr
            notesEn += scopeEn
            driftAr += scopeAr
            driftEn += scopeEn
        } else if (nonStructural == null) {
            val (unstatedAr, unstatedEn) = ECPStoreyDrift.categoryUnstatedNote(withTheta ?: chain)
            notesAr += unstatedAr
            notesEn += unstatedEn
            driftAr += unstatedAr
            driftEn += unstatedEn
        } else if (limited != null) {
            val (limitAr, limitEn) = ECPStoreyDrift.limitNote(
                limited, nonStructural, nuValue, base.importanceFactor
            )
            notesAr += limitAr
            notesEn += limitEn
            val governing = ECPStoreyDrift.governingRatio(limited)
            if (governing != null) {
                val drv = governing.drvMm ?: 0.0
                val limit = governing.limitMm ?: 0.0
                maxDriftMm = drv
                allowableMm = limit
                driftRatioValue = if (governing.storeyHeightM > 0.0) drv / (governing.storeyHeightM * 1000.0) else 0.0
                // An empty list would make all{} true: a pass over nothing is not a pass.
                driftIsSafe = limited.rows.isNotEmpty() &&
                    limited.rows.all { (it.ratio ?: Double.POSITIVE_INFINITY) <= 1.0 }
            }
        }

        return base.copy(
            storeyDrifts = limited?.rows ?: withTheta?.rows ?: chain.rows,
            maxStoryDrift = maxDriftMm,
            allowableDrift = allowableMm,
            driftRatio = driftRatioValue,
            driftIsSafe = driftIsSafe,
            warnings = base.warnings + notesAr,
            warningsEn = (base.warningsEn ?: emptyList()) + notesEn,
            driftWarnings = base.driftWarnings + driftAr,
            driftWarningsEn = (base.driftWarningsEn ?: emptyList()) + driftEn,
            governingWarnings = base.governingWarnings + governingAr,
            governingWarningsEn = (base.governingWarningsEn ?: emptyList()) + governingEn
        )
    }

    /** الطيف التصميمي Sd(T) بوحدات g — Eq. 8-13 (المذكرة). */
    private fun calculateSd(t: Double, ag: Double, i: Double, p: SoilParameters, r: Double): Double {
        val common = ag * i * p.s
        val rEff = r.coerceAtLeast(1.0)

        return when {
            t <= p.tb -> common * ((2.0 / 3.0) + (t / p.tb) * (2.5 / rEff - 2.0 / 3.0))
            t <= p.tc -> common * (2.5 / rEff)
            t <= p.td -> max(common * (2.5 / rEff) * (p.tc / t), 0.2 * ag * i)
            else -> max(common * (2.5 / rEff) * (p.tc * p.td / (t * t)), 0.2 * ag * i)
        }
    }

    /**
     * الطيف التصميمي Sd(T) عند دور معطى — نفس معادلة القص القاعدي (Eq. 8-13)،
     * حتى يطابق المنحنى المعروض الرقم المستخدم في الحساب.
     */
    fun designSpectrumSd(
        period: Double,
        seismicZone: SeismicZone,
        soilType: SoilType,
        importanceFactor: Double,
        responseModificationFactor: Double
    ): Double {
        InputGuard.positive("period", period)
        val ag = groundAcceleration(ZONE_FACTORS[seismicZone] ?: 0.15)
        return calculateSd(period, ag, importanceFactor, soilParams(soilType), responseModificationFactor)
    }

    override fun getResponseSpectrum(
        period: Double,
        dampingRatio: Double,
        soilType: SoilType,
        peakGroundAcceleration: Double,
        importanceFactor: Double
    ): SpectrumValue {
        val ag = if (peakGroundAcceleration > 0) peakGroundAcceleration else 0.15
        val i = importanceFactor
        val p = soilParams(soilType)
        // ECP 201 Table 8-4 gives eta by structural system, not as a function of the damping ratio. The expression
        // that stood here, sqrt(10 / (5 + 100 zeta)), is Eurocode 8's damping correction and appears nowhere in the
        // Egyptian code; at 5 per cent it evaluates to 1.00, which is why it looked right on a reinforced-concrete
        // frame. The damping ratio is still reported on the value, it just does not choose the factor.
        val eta = structuralSystem.eta

        val spectralAcceleration = when {
            period <= p.tb -> ag * i * p.s * (1.0 + (period / p.tb) * (2.5 * eta - 1.0))
            period <= p.tc -> ag * i * p.s * 2.5 * eta
            period <= p.td -> ag * i * p.s * 2.5 * eta * (p.tc / period)
            else -> ag * i * p.s * 2.5 * eta * (p.tc * p.td / (period * period))
        }

        val usingDefaults = peakGroundAcceleration <= 0
        val desc = if (usingDefaults) {
            String.format(
                "ECP 201 elastic spectrum Se, Table 8-4 eta=%.2f (%s) [default ag=0.15, I=%.1f, %s]",
                eta, structuralSystem.displayName, i, soilType.displayName
            )
        } else {
            String.format(
                "ECP 201 elastic spectrum Se, Table 8-4 eta=%.2f (%s) [ag=%.3f, I=%.1f, %s]",
                eta, structuralSystem.displayName, ag, i, soilType.displayName
            )
        }

        return SpectrumValue(
            spectralAcceleration = spectralAcceleration,
            period = period,
            dampingRatio = dampingRatio,
            description = desc
        )
    }

    override fun distributeSeismicForces(
        baseShear: Double,
        floorWeights: List<Double>,
        floorHeights: List<Double>,
        fundamentalPeriod: Double?
    ): List<SeismicForceDistribution> {
        val n = floorWeights.size
        if (n == 0 || n != floorHeights.size) return emptyList()

        // Fi = Fb × wiHi / Σ(wjHj) — المذكرة
        val whSum = floorWeights.zip(floorHeights).sumOf { it.first * it.second }

        val results = mutableListOf<SeismicForceDistribution>()
        // ECP 201's own distribution has no period exponent: Fi = Fb wi Hi / sum(wj Hj) is the h^1 form. The period
        // is accepted for the shared signature and stated here so the row cannot be read as the 12.8.3 exponent.
        val kBasis = "ECP 201 8-3-7-2-3 item 4, Eq. 8-18: Fi = Fb zi Wi / sum(zj Wj), the clause's linear " +
            "approximation for a fundamental mode taken as a linear mode shape. The clause prints no exponent k. " +
            "This page does not check the mode shape: Eq. 8-17's route on the u of the masses is not an input here" +
            (fundamentalPeriod?.let { " (T = ${"%.3f".format(it)} s)" } ?: "")

        val forces = DoubleArray(n) { i -> if (whSum > 0) (floorWeights[i] * floorHeights[i] / whSum) * baseShear else 0.0 }
        // storyShear[i] = مجموع Fi من i إلى الأعلى, overturningMoment[i] = Σ_{j=i..n-1} Fj*Hj
        for (i in n - 1 downTo 0) {
            val lateralForce = forces[i]
            var storyShear = 0.0
            var mot = 0.0
            for (j in i until n) {
                storyShear += forces[j]
                mot += forces[j] * floorHeights[j]
            }
            results.add(
                SeismicForceDistribution(
                    floorIndex = i,
                    floorWeight = floorWeights[i],
                    floorHeight = floorHeights[i],
                    lateralForce = lateralForce,
                    storyShear = storyShear,
                    overturningMoment = mot,
                    exponentK = 1.0,
                    exponentBasis = kBasis
                )
            )
        }

        return results.reversed()
    }

    override fun getCodeName(): DesignCode = DesignCode.ECP

    override fun getSeismicZones(): List<SeismicZone> = SeismicZone.entries.toList()

    override fun getZoneFactors(): Map<SeismicZone, Double> = ZONE_FACTORS

    override fun getSoilFactors(): Map<SoilType, Double> = soilTable().mapValues { it.value.s }
}
