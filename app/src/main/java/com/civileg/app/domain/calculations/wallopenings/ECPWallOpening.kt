package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.ecp.EcpMinSteel
import com.civileg.app.domain.calculations.exposure.CoverOutcome
import com.civileg.app.domain.calculations.exposure.EcpColumnCover
import com.civileg.app.domain.calculations.exposure.EcpCoverGroup
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import com.civileg.app.domain.calculations.ecp.ECP2025FlexureLimits

/**
 * تصميم الكمرة العلوية (العتب) فوق فتحة في حائط خرساني مسلح حسب ECP 203.
 *
 * كل معادلة من الكود المصري 203-2025:
 *  - γc = 1.50، γs = 1.15 ........................
 *  - الانحناء: Eq.(4-1), (4-2), (4-4), Table 4-1 ...
 *  - الحد الأدنى للتسليح: Eq.(4-9) .................
 *  - القص: Eq.(4-24), (4-27), (4-29), (4-30), (4-33), (4-34) ... إلى 4-22
 *  - الحد الأدنى للكانات: Eq.(4-40) والبند 4-2-2-1-6 ...
 *  - البحر الفعال للكمرة بسيطة الارتكاز: بند 6-3-1-2
 *    Le = min(المسافة بين مراكز الدعامات، البحر الصافي + d، 1.05 × البحر الصافي)
 *  - حدود التطبيق: بند 6-3-1-1 — أحكام الكمرات العادية فوق Le/d = 4،
 *    والكمرات العميقة (Le/d <= 1.25 بسيطة) يُفضّل تصميمها بنموذج الضغط والشد
 *    (بند 4-2-2-1-7 و6-3-2-3). النطاق الوسطي 1.25 < Le/d <= 4 ليس له طريقة
 *    تصميم افتراضية في الكود، لذلك تكون النتيجة NOT_ASSESSED (وليست فشلاً).
 *  - الكمرات العميقة Le/d <= 1.25: Eq.(6-28), (6-29a), (6-30a)، Eq.(4-56) إلى 4-42
 *  - الحد الأدنى لتسليح الحوائط: جدول 6-14 والبند 6-5-2-2
 *  - الغطاء الخرساني: القيمة المُدخلة. لا يُقرأ حد أدنى للغطاء على هذه الصفحة، وجدول (2-21) لا يُستشهد به لأجلها.
 *
 * فحص الإجهاد حول الفتحة (معاملات 0.45 fcu و1.5) حُذف لعدم وجود مصدر كودي له.
 * صفوف "العتبة السفلية" و"تسليح حول الفتحة" حُذفت للسبب نفسه (تظهر صفرية).
 *
 * الحكم ثلاثي الحالات (WallOpeningDesign.Status):
 *  - PASS: كل فحوص الانحناء والقص ناجحة والمستخدم أكّد أن الحمل نهائي وشامل الوزن الذاتي.
 *  - FAIL: فحص حقيقي فاشل (عزم أكبر من Mu,max، قص أكبر من qu,max، مقطع مستحيل).
 *    الفشل الحقيقي يتقدّم دائماً على أي وصف آخر للنتيجة.
 *  - NOT_ASSESSED: النطاق الوسطي (يحتاج نموذج ضغط وشد لم يُنفّذ)، أو حمل لم يؤكد المستخدم أساسه.
 */
class ECPWallOpening : WallOpeningDesign {

    private data class VerticalRow(val ratio: Double, val ar: String, val en: String)

    /**
     * جدول 6-14 (ECP 203/2025): أدنى نسبة مئوية للتسليح الرأسي للحوائط، إجمالي الوجهين.
     * الأعمدة: fy = 240 / fy >= 350 وfcu <= 30 / fy >= 350 وfcu >= 40. الصفوف بحسب حالة الإجهاد.
     * الحالة غير المذكورة تأخذ الصف الحاكم — القطاع المعرض بأكمله لإجهادات شد — ويُسمّى الصف على اللوحة.
     * درجة بين 240 و350 ليس لها عمود في الجدول، فتُؤخذ القيمة الأكبر للعمود وتُسمّى.
     */
    private fun table614VerticalRow(
        state: WallOpeningDesign.WallStressState,
        fy: Double,
        fcu: Double
    ): VerticalRow {
        val highGrade = fy >= 350.0
        val noColumn = fy > 240.0 && fy < 350.0
        val noColumnAr = if (noColumn) "، ولا عمود للدرجة ${fmt(fy)} في الجدول فأُخذ العمود الأكبر" else ""
        val noColumnEn = if (noColumn) " (no column for fy = ${fmt(fy)}; the larger column is taken)" else ""
        return when (state) {
            WallOpeningDesign.WallStressState.WHOLLY_IN_COMPRESSION -> VerticalRow(
                0.0040,
                "القطاع المعرض بأكمله لإجهادات ضغط، إجمالي الوجهين",
                "section wholly in compression, total of both faces"
            )
            WallOpeningDesign.WallStressState.BENDING -> {
                // وجه الشد وحده، ويشترط الجدول ألا يقل المجموع عن 0.40% — أي 0.20% لكل وجه هنا.
                // القيم 0.15 و0.18 هما عمودا الجدول، والعلاقة الخطية بينهما ليست استنتاجاً: بند 6-5-2-2-1
                // ينص على أن النسبة تُؤخذ من العلاقة الخطية للنسب السابقة في حالة 30 < fcu < 40.
                val tensionFace = when {
                    !highGrade -> 0.0025
                    fcu <= 30.0 -> 0.0015
                    fcu >= 40.0 -> 0.0018
                    else -> 0.0015 + 0.0003 * (fcu - 30.0) / 10.0
                }
                // النسبة في هذا الصف لوجه الشد وحده، وrhoV إجمالي الوجهين في هذا المحرك، فتُضاعف.
                VerticalRow(
                    2.0 * max(tensionFace, 0.0020),
                    "القطاع المعرض لعزوم انحناء، وجه الشد، والمجموع لا يقل عن 0.40%" + noColumnAr,
                    "section in bending, tension face, total not less than 0.40 %" + noColumnEn
                )
            }
            WallOpeningDesign.WallStressState.WHOLLY_IN_TENSION -> VerticalRow(
                if (highGrade) 0.0045 else 0.0080,
                "القطاع المعرض بأكمله لإجهادات شد، إجمالي الوجهين" + noColumnAr,
                "section wholly in tension, total of both faces" + noColumnEn
            )
            WallOpeningDesign.WallStressState.UNSTATED -> VerticalRow(
                if (highGrade) 0.0045 else 0.0080,
                "الصف الحاكم: القطاع المعرض بأكمله لإجهادات شد، إجمالي الوجهين" + noColumnAr,
                "governing row: section wholly in tension, total of both faces" + noColumnEn
            )
        }
    }

    companion object {
        /** The print has no clause for an opening in a wall. Shown as a page banner on the ECP lane, never as a result warning. */
        const val COVERAGE_STATEMENT_AR = "العتب فوق الفتحة مصمم ببنود الكمرات في الكود المصري 203 (بند \u200e6-3-1\u200e)، وهذه الصفحة لا تدّعي بندًا خاصًا بفتحة في حائط."
        const val COVERAGE_STATEMENT_EN = "The lintel over the opening is designed under the beam provisions of ECP 203 (6-3-1); this page does not claim a clause that treats an opening in a wall."
        private const val GAMMA_C = 1.5   //
        private const val GAMMA_S = 1.15  //
        private val BAR_DIAS = doubleArrayOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        private val STIRRUP_DIAS = doubleArrayOf(8.0, 10.0, 12.0)
        private const val MAX_BARS_ONE_LAYER = 4          // اختيار تفصيلي، ليس من الكود
        private const val MIN_PRACTICAL_STIRRUP_S = 100.0  // اختيار تفصيلي، ليس من الكود

        private fun area(dia: Double) = PI * dia * dia / 4.0

        /**
         * جدول 4-1 (ECP 203/2025): Rmax لكل رتبة صلب. الدرجة بين رتبتين تأخذ رتبة الصلب
         * الأعلى تالياً، وقيمتها هي الأقل في Rmax — أي الاتجاه المتحفظ. الجدول ينتهي عند 700، وما فوقها
         * يأخذ آخر صف (0.155)، وهو الأقل أيضاً. والجدول لا ينص على أي استيفاء بين الرتب — حاشيته الوحيدة
         * تتعلق بجداول إجهاد الخضوع — فلا يُستوفى بينها.
         */
        internal fun rMax(fy: Double): Double = ECP2025FlexureLimits.rMax(fy)

        private val EMPTY = WallOpeningDesign.ReinforcementResult(0.0, 0, 0.0, 0.0, 0.0, true)
    }

    private data class Trial(
        val stirrupDia: Double,
        val barDia: Double,
        val d: Double,
        val mode: String,               // DEEP | BEAM | STRUT_AND_TIE | NO_SECTION
        val effectiveSpan: Double,      // Le
        val asReq: Double,
        val bars: WallOpeningDesign.ReinforcementResult,
        val legs: Int,
        val s: Double,
        val qu: Double,
        val qumax: Double,
        val qsu: Double,
        val mu: Double,
        val qUkn: Double,
        val muMax: Double,
        val rho: Double,
        val ok: Boolean,
        val notes: List<Warn>
    )

    override fun design(inputs: WallOpeningDesign.Inputs): WallOpeningDesign.Result {
        InputGuard.notNull("inputs", inputs)
        InputGuard.positive("wallHeightMm", inputs.wallHeightMm)
        InputGuard.positive("wallThicknessMm", inputs.wallThicknessMm)
        InputGuard.positive("openingWidthMm", inputs.openingWidthMm)
        InputGuard.positive("openingHeightMm", inputs.openingHeightMm)
        InputGuard.nonNegative("openingFromBaseMm", inputs.openingFromBaseMm)
        InputGuard.positive("wallLengthMm", inputs.wallLengthMm)
        InputGuard.positive("fcu", inputs.fcu)
        InputGuard.positive("fy", inputs.fy)
        InputGuard.nonNegative("loadAboveOpeningKNm", inputs.loadAboveOpeningKNm)
        InputGuard.nonNegative("coverMm", inputs.coverMm)
        InputGuard.require(
            inputs.openingWidthMm < inputs.wallLengthMm,
            "Opening width must be less than wall length / يجب أن يكون عرض الفتحة أقل من طول الحائط"
        )
        InputGuard.require(
            inputs.openingFromBaseMm + inputs.openingHeightMm < inputs.wallHeightMm,
            "Opening must fit within wall height / يجب أن تقع الفتحة بالكامل داخل ارتفاع الحائط"
        )
        val offset = inputs.openingOffsetFromLeftMm
            ?: ((inputs.wallLengthMm - inputs.openingWidthMm) / 2.0)
        InputGuard.require(
            offset >= 0.0 && offset + inputs.openingWidthMm <= inputs.wallLengthMm,
            "Opening must fit within wall length / يجب أن تقع الفتحة داخل طول الحائط"
        )

        val warnList = mutableListOf<Warn>()
        // The coverage statement is page-level, not a result warning: COVERAGE_STATEMENT_AR / _EN, shown once on the
        // page and carried on the PDF. It says what the page does, not that the code has no such clause: absence of a
        // clause we have not found is not the same claim as an absence of a clause.
        val steps = mutableListOf<String>()
        // The English side of every step below, written from the same clause. The PDF is English-only and Standard-14
        // Helvetica cannot encode Arabic: this engine's steps used to reach the report as Arabic and come out as
        // fragments, which is how "Φ14" became "14" and a clause's item letter became "()".
        val stepsEn = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val t = inputs.wallThicknessMm
        val fcu = inputs.fcu
        val fy = inputs.fy
        val cover = inputs.coverMm
        val clear = inputs.openingWidthMm                 // البحر الصافي Ln = عرض الفتحة
        val w = inputs.loadAboveOpeningKNm                // kN/m نهائي
        val fyd = fy / GAMMA_S
        val fcd = 0.67 * fcu / GAMMA_C                    // Eq.(4-2)
        val sqrtF = sqrt(fcu / GAMMA_C)

        // ارتفاع العتب = شريط الحائط فوق الفتحة حتى قمة الحائط
        val h = inputs.wallHeightMm - inputs.openingFromBaseMm - inputs.openingHeightMm
        // دعامات العتب هما قطاعا الحائط على جانبي الفتحة؛ مركزا الارتكاز في منتصف كل قطاع
        val pierLeft = offset
        val pierRight = inputs.wallLengthMm - offset - clear
        val cToC = clear + pierLeft / 2.0 + pierRight / 2.0   // بند 6-3-1-2 (أ)
        steps.add("ارتفاع العتب h = ${fmt(inputs.wallHeightMm)} - ${fmt(inputs.openingFromBaseMm)} - ${fmt(inputs.openingHeightMm)} = ${fmt(h)} مم، عرضه b = ${fmt(t)} مم")
        stepsEn.add("Lintel depth h = ${fmt(inputs.wallHeightMm)} - ${fmt(inputs.openingFromBaseMm)} - ${fmt(inputs.openingHeightMm)} = ${fmt(h)} mm, width b = ${fmt(t)} mm")
        steps.add("البحر الصافي Ln = عرض الفتحة = ${fmt(clear)} مم، قطاعا الارتكاز ${fmt(pierLeft)} / ${fmt(pierRight)} مم، الحمل النهائي w = ${fmt1(w)} ك.ن/م")
        stepsEn.add("Clear span Ln = opening width = ${fmt(clear)} mm, bearing piers ${fmt(pierLeft)} / ${fmt(pierRight)} mm, factored load w = ${fmt1(w)} kN/m")

        // ───────── جدول 6-14: الحد الأدنى لتسليح الحائط (مستقل عن العتب) ─────────
        // جدول 6-14: الصف يُختار من حالة الإجهاد المُدخلة؛ وحين لا تُذكر تُؤخذ النسبة الحاكمة
        // (صف القطاع المعرض بأكمله لإجهادات شد) ويُسمّى الصف على اللوحة.
        val vRow = table614VerticalRow(inputs.stressState, fy, fcu)
        val rhoV = vRow.ratio
        // بند 6-2-5-2-2 (التسليح الأفقي): 0.30% لدرجة 240 و0.25% لما فوقها. جدول 6-14 للرأسي وحده.
        val rhoH0 = if (fy < 350.0) 0.0030 else 0.0025

        // ───────── اختيار قطر الكانات وقطر التسليح السفلي ─────────
        // الأولوية: مقطع قابل للتصميم وناجح وعملي، ثم قابل وناجح، ثم نطاق وسطي
        // (يحتمل النجاح بنموذج الضغط والشد فلا يُحكم بالفشل)، ثم فاشل، ثم مقطع مستحيل.
        var chosen: Trial? = null
        var firstOk: Trial? = null
        var firstIntermediate: Trial? = null
        var firstFailing: Trial? = null
        var last: Trial? = null
        loop@ for (sd in STIRRUP_DIAS) {
            for (bd in BAR_DIAS) {
                val tr = evaluate(sd, bd, h, t, clear, cToC, w, fcu, fy, cover, fyd, fcd, sqrtF)
                last = tr
                when (tr.mode) {
                    "NO_SECTION" -> continue
                    "STRUT_AND_TIE" -> if (firstIntermediate == null) firstIntermediate = tr
                    else -> {
                        if (tr.ok) {
                            if (firstOk == null) firstOk = tr
                            if (tr.bars.numberOfBars <= MAX_BARS_ONE_LAYER && tr.s >= MIN_PRACTICAL_STIRRUP_S) {
                                chosen = tr
                                break@loop
                            }
                        } else if (firstFailing == null) firstFailing = tr
                    }
                }
            }
        }
        val tr = chosen ?: firstOk ?: firstIntermediate ?: firstFailing ?: last!!
        val d = tr.d
        val le = tr.effectiveSpan
        val ratio = if (d > 0.0) le / d else Double.POSITIVE_INFINITY
        // The span the classification was made on, printed beside the effective span so a reader can see which of the
        // two the 1.25 test used. It is the clear span: the code states Ln/d, and Le is always the larger of the two.
        val ratioClear = if (d > 0.0) clear / d else Double.POSITIVE_INFINITY
        val mode = tr.mode

        // ───────── شبكة الحائط (رأسي: جدول 6-14؛ أفقي: بند 6-2-5-2-2) ─────────
        val vDia = 10.0                                    // >= 10 مم
        val asVFace = rhoV * t * 1000.0 / 2.0              // مم²/م لكل وجه
        val vSpacing = min(250.0, floorTo5(area(vDia) * 1000.0 / asVFace))
        var rhoH = rhoH0
        if (mode == "DEEP") rhoH = max(rhoH, tr.rho)       // Eq.(4-56-g) مع δv+δh = 1
        val hDia = max(8.0, 0.25 * vDia)                   //
        val asHFace = rhoH * t * 1000.0 / 2.0
        val hSpacing = min(min(15.0 * vDia, 200.0), floorTo5(area(hDia) * 1000.0 / asHFace))
        steps.add("شبكة الحائط (رأسي: جدول \u200e6-14\u200e، ${vRow.ar}؛ أفقي: بند \u200e6-2-5-2-2\u200e): رأسي ${fmt1(rhoV * 100)}% = ${fmt(asVFace)} مم²/م لكل وجه → Φ${vDia.toInt()}@${fmt(vSpacing)}، أفقي ${fmt1(rhoH * 100)}% = ${fmt(asHFace)} مم²/م لكل وجه → Φ${hDia.toInt()}@${fmt(hSpacing)}")
        stepsEn.add("Wall mesh (vertical: Table 6-14, ${vRow.en}; horizontal: clause 6-2-5-2-2): vertical ${fmt1(rhoV * 100)}% = ${fmt(asVFace)} mm2/m each face -> Ø${vDia.toInt()}@${fmt(vSpacing)}, horizontal ${fmt1(rhoH * 100)}% = ${fmt(asHFace)} mm2/m each face -> Ø${hDia.toInt()}@${fmt(hSpacing)}")

        // ───────── كانات حيوية مغلقة (بند 6-2-5-2-2) ─────────
        // The same clause that gives the horizontal percentage adds closed ties when the vertical steel exceeds 1 %
        // of the section or the wall is wholly in compression: not less than 6 mm or 0.25 of the vertical bar
        // diameter, whichever is larger, tying vertical and horizontal on both faces through the wall thickness, at
        // not less than four points per square metre. Four points per square metre is a 500 mm grid, which is
        // arithmetic on the printed rule, not a second rule. Both conditions are known here already.
        val tiesByRatio = rhoV > 0.01
        val tiesByState = inputs.stressState == WallOpeningDesign.WallStressState.WHOLLY_IN_COMPRESSION
        val tiesRequired = tiesByRatio || tiesByState
        val tieDia = max(6.0, 0.25 * vDia)
        val tieSpacing = 500.0
        val tieBecauseAr = when {
            tiesByRatio && tiesByState -> "التسليح الرأسي ${fmt1(rhoV * 100)}% أكبر من 1% والحائط كله في ضغط"
            tiesByRatio -> "التسليح الرأسي ${fmt1(rhoV * 100)}% أكبر من 1%"
            else -> "الحائط كله في ضغط"
        }
        val tieBecauseEn = when {
            tiesByRatio && tiesByState -> "vertical steel ${fmt1(rhoV * 100)}% exceeds 1 % and the wall is wholly in compression"
            tiesByRatio -> "vertical steel ${fmt1(rhoV * 100)}% exceeds 1 %"
            else -> "the wall is wholly in compression"
        }
        if (tiesRequired) {
            steps.add("كانات حيوية مغلقة (بند \u200e6-2-5-2-2\u200e): مطلوبة لأن $tieBecauseAr. قطرها لا يقل عن 6 مم أو 0.25 من قطر التسليح الرأسي أيهما أكبر = Φ${tieDia.toInt()}، تربط الرأسي والأفقي على الوجهين مخترقة سمك الحائط، بواقع 4 نقاط على الأقل في المتر المسطح أي شبكة ${tieSpacing.toInt()} مم في الاتجاهين")
            stepsEn.add("Closed ties (clause 6-2-5-2-2): required because $tieBecauseEn. Not less than 6 mm or 0.25 of the vertical bar diameter, whichever is larger = Ø${tieDia.toInt()}, tying vertical and horizontal steel on both faces through the wall thickness, at not less than four points per square metre, which is a ${tieSpacing.toInt()} mm grid each way")
        } else {
            steps.add("كانات حيوية مغلقة (بند \u200e6-2-5-2-2\u200e): غير مطلوبة، فالتسليح الرأسي ${fmt1(rhoV * 100)}% لا يزيد على 1% والحائط ليس كله في ضغط")
            stepsEn.add("Closed ties (clause 6-2-5-2-2): not required, since the vertical steel ${fmt1(rhoV * 100)}% does not exceed 1 % and the wall is not wholly in compression")
        }

        // The depth the refusal below quotes: with the smallest bars tried, this is the largest effective depth any
        // trial can have, so a non-positive value here means no trial has one.
        val dSmallest = h - cover - STIRRUP_DIAS.first() - BAR_DIAS.first() / 2.0

        // ───────── الحكم الوحيد للصفحة ─────────
        var util = 0.0
        val status: WallOpeningDesign.Status = when (mode) {
            "NO_SECTION" -> {
                // The effective depth is the number that cannot be formed, so the refusal names it instead of letting a
                // clamped zero stand in for it. The smallest bars tried are the ones that decide whether any trial has a
                // positive depth at all, so that is the depth quoted.
                warn(warnList,
                    "ارتفاع العتب فوق الفتحة h = ${fmt(h)} مم لا يكفي للغطاء والكانات والأسياخ: بأصغر كانة وسيخ مُجرَّبين (Φ${STIRRUP_DIAS.first().toInt()} وΦ${BAR_DIAS.first().toInt()}) يكون العمق الفعال d = h − الغطاء − قطر الكانة − نصف قطر السيخ = ${fmt(dSmallest)} مم، وهو ليس موجباً. ارفع الفتحة أو زد ارتفاع الحائط؛ ولا يُعرض تصميم للعتب.",
                    "Lintel depth above the opening h = ${fmt(h)} mm does not fit the cover, the stirrups and the bars: with the smallest stirrup and bar tried (Φ${STIRRUP_DIAS.first().toInt()} and Φ${BAR_DIAS.first().toInt()}) the effective depth is d = h - cover - stirrup diameter - half the bar diameter = ${fmt(dSmallest)} mm, which is not positive. Raise the opening or increase the wall height; no lintel design is reported.")
                WallOpeningDesign.Status.FAIL
            }
            "STRUT_AND_TIE" -> {
                warn(warnList, "Ln/d = ${fmt1(ratioClear)} بين 1.25 و4.0 (البحر الخالص، وهو ما يشترطه الكود) وLe/d = ${fmt1(ratio)} (البحر الفعال الذي يُحسب عليه العزم): خارج حدود التطبيق (بند \u200e6-3-1-1\u200e). الكمرات في هذا النطاق تُصمم بنموذج الضغط والشد (بند \u200e4-2-2-1-7\u200e و\u200e6-3-2-3\u200e) وهو غير منفذ هنا. زد ارتفاع العتب أو صمم بنموذج الضغط والشد.", "Ln/d = ${fmt1(ratioClear)} is between 1.25 and 4.0 (the clear span, which is what the code tests), and Le/d = ${fmt1(ratio)} (the effective span the moment is taken on): outside the limits of application (clause 6-3-1-1). Beams in this range are designed by strut-and-tie (clauses 4-2-2-1-7 and 6-3-2-3), which is not implemented here. Increase the lintel depth or design by strut-and-tie.")
                WallOpeningDesign.Status.NOT_ASSESSED
            }
            else -> {
                util = max(tr.mu / tr.muMax, max(tr.qu / tr.qumax, tr.asReq / max(tr.bars.areaProvidedMm2, 1e-9)))
                tr.notes.forEach { warnList += it }
                var st = if (tr.ok) WallOpeningDesign.Status.PASS else WallOpeningDesign.Status.FAIL
                if (st == WallOpeningDesign.Status.PASS && !inputs.loadBasisConfirmed) {
                    st = WallOpeningDesign.Status.NOT_ASSESSED
                    warn(warnList, "الفحوص الإنشائية ناجحة، لكن الحكم بالأمان معلّق: أكّد أن الحمل المدخل نهائي (مُعامَل) وشامل الوزن الذاتي.", "Structural checks pass, but the safety verdict is suspended: confirm that the entered load is the factored (ultimate) linear load including self-weight.")
                }
                st
            }
        }

        // ───────── الغطاء الخرساني: الحد الأدنى الذي يطبعه الجدول للحوائط ─────────
        // The page takes the cover as an input. This is the check that the input is a cover the code allows, and it
        // reads the minimum from the print: Table 4-13 in its walls-and-solid-slabs group, keyed on the exposure
        // class of the tension surface and on fcu, raised by the footnote to the largest bar, and compared with the
        // floor of clause 2-4-3-2-7 (Tables 2-21 to 2-23) - both are minimums, so the larger governs. A cover below
        // it is a FAIL and not a warning: a warning on a sheet reads as advice, and the detail as drawn does not meet
        // the code. A class or row the engineer has not entered refuses the check with that reason, because reading
        // the mildest row is how a fabricated input becomes a plausible-looking 25 mm.
        val largestBarMm = maxOf(vDia, hDia, tr.bars.barDiameterMm)
        // The surface exposure the page already asks for is an answer to the same question where Table 4-11 names
        // it, so the class is not asked for twice: INTERIOR is the class the print calls protected interior
        // elements, EXPOSED_TO_WEATHER is its unprotected open air. The two ground rows name neither condition the
        // print separates - permanently buried and dry is class 1, damp that cannot be isolated is class 2 - so they
        // carry no class, and the refusal says which two rows the reader has to choose between.
        val surface = inputs.exposure?.surface
        val exposureClass = inputs.ecpExposureClass ?: surface?.let { EcpExposureClass.fromSurface(it) }
        val coverRead: CoverOutcome = when {
            exposureClass == null && surface != null -> CoverOutcome.Refused(
                reasonEn = "The surface exposure you entered (${surface.labelEn}) has no class in Table 4-11 that " +
                    "this page can read: the print puts an element permanently buried and dry in class 1 and one in " +
                    "damp that cannot be isolated in class 2, and that surface does not say which. Select the " +
                    "exposure class of the tension surface (ECP 203 Table 4-11) for this wall.",
                reasonAr = "التعرض المُدخل (${surface.labelAr}) لا قسم له في جدول \u200e4-11\u200e يمكن قراءته من هذه الصفحة: الجدول يضع العنصر المدفون دائماً والجاف في القسم الأول، والعنصر في رطوبة لا يمكن عزلها في القسم الثاني، وهذا التعرض لا يحدد أيهما. اختر قسم تعرض سطح الشد (جدول \u200e4-11\u200e) لهذا الحائط."
            )
            exposureClass == null -> CoverOutcome.Refused(
                reasonEn = "The exposure class of the tension surface was not entered, so no minimum cover can be " +
                    "read for this wall. Select the class (ECP 203 Table 4-11).",
                reasonAr = "لم يُحدد قسم تعرض سطح الشد، فلا يمكن قراءة الحد الأدنى للغطاء لهذا الحائط. اختر القسم (جدول \u200e4-11\u200e)."
            )
            inputs.ecpDurabilityRow == null -> CoverOutcome.Refused(
                reasonEn = "The environment row of Tables 2-21 to 2-23 was not entered, so the cover floor the " +
                    "code gives this wall cannot be read. Select the row that describes the wall's environment.",
                reasonAr = "لم يُحدد صف البيئة من الجداول \u200e2-21\u200e إلى \u200e2-23\u200e، فلا يمكن قراءة الحد الأدنى للغطاء الذي يعطيه الكود لهذا الحائط. اختر الصف الذي يصف بيئة الحائط."
            )
            else -> EcpColumnCover.cover(
                exposureClass!!,
                fcu,
                largestBarMm,
                inputs.ecpDurabilityRow,
                EcpCoverGroup.WALLS_AND_SOLID_SLABS
            )
        }
        val finalStatus: WallOpeningDesign.Status = when {
            status == WallOpeningDesign.Status.FAIL -> status
            coverRead is CoverOutcome.Refused -> {
                warn(warnList, coverRead.reasonAr, coverRead.reasonEn)
                WallOpeningDesign.Status.NOT_ASSESSED
            }
            coverRead is CoverOutcome.Cover && cover + 1e-9 < coverRead.mm -> {
                // The field is named and the minimum stated, the way this page refuses every other bad input. The
                // table and the row it read are printed on the PDF, in the step below, not on this line.
                warn(warnList,
                    "الغطاء المدخل ${fmt(cover)} مم أقل من الحد الأدنى ${fmt(coverRead.mm)} مم الذي يتطلبه تعرض هذا الحائط. أدخل غطاءً لا يقل عن ${fmt(coverRead.mm)} مم.",
                    "Cover: the entered ${fmt(cover)} mm is below the ${fmt(coverRead.mm)} mm minimum this wall's exposure requires. Enter a cover of at least ${fmt(coverRead.mm)} mm.")
                WallOpeningDesign.Status.FAIL
            }
            coverRead is CoverOutcome.Cover -> {
                // The citation goes to the English step list, which is what the report prints: the page's own notes
                // carry the minimum it checked, and the reader of the filed sheet gets the table and the row.
                stepsEn.add("Cover ${fmt(cover)} mm is not less than the ${fmt(coverRead.mm)} mm minimum " +
                    "(${coverRead.governingTable}, ${coverRead.governingRow})")
                steps.add("الغطاء ${fmt(cover)} مم لا يقل عن الحد الأدنى ${fmt(coverRead.mm)} مم.")
                status
            }
            else -> status
        }

        if (mode == "DEEP" || mode == "BEAM") {
            steps.add("البحر الفعال (بند \u200e6-3-1-2\u200e): Le = min(مراكز الدعامات = ${fmt1(cToC)}، الصافي + d = ${fmt1(clear + d)}، 1.05×الصافي = ${fmt1(1.05 * clear)}) = ${fmt1(le)} مم")
            stepsEn.add("Effective span (clause 6-3-1-2): Le = min(centre-to-centre = ${fmt1(cToC)}, clear + d = ${fmt1(clear + d)}, 1.05 x clear = ${fmt1(1.05 * clear)}) = ${fmt1(le)} mm")
            steps.add("d = ${fmt(h)} - ${fmt(cover)} - ${fmt(tr.stirrupDia)} - ${fmt(tr.barDia)}/2 = ${fmt1(d)} مم، Ln/d = ${fmt1(ratioClear)} (البحر الخالص، وهو ما يصنّف الكمرة) وLe/d = ${fmt1(ratio)} (البحر الفعال الذي يُحسب عليه العزم) → " +
                if (mode == "DEEP") "كمرة عميقة (Eq.6-29a)" else "كمرة عادية (Ln/d > 4، بند \u200e6-3-1-1\u200e)")
            stepsEn.add("d = ${fmt(h)} - ${fmt(cover)} - ${fmt(tr.stirrupDia)} - ${fmt(tr.barDia)}/2 = ${fmt1(d)} mm, Ln/d = ${fmt1(ratioClear)} (the clear span, which classifies the beam) and Le/d = ${fmt1(ratio)} (the effective span the moment is taken on) -> " +
                if (mode == "DEEP") "deep beam (Eq. 6-29a)" else "ordinary beam (Ln/d > 4, clause 6-3-1-1)")
            val leM = le / 1000.0
            steps.add("Mu = w·Le²/8 = ${fmt1(w)}×${"%.2f".format(leM)}²/8 = ${"%.2f".format(tr.mu)} ك.ن.م")
            stepsEn.add("Mu = w.Le^2/8 = ${fmt1(w)} x ${"%.2f".format(leM)}^2/8 = ${"%.2f".format(tr.mu)} kN.m")
            if (mode == "DEEP") {
                val ya = min(0.86 * le, 0.87 * d)
                steps.add("ذراع العزم yα = min(0.86Le, 0.87d) = ${fmt1(ya)} مم (Eq.6-30a) → As = Mu/((fy/γs)·yα) = ${fmt1(tr.asReq)} مم²")
                stepsEn.add("Lever arm y-alpha = min(0.86Le, 0.87d) = ${fmt1(ya)} mm (Eq. 6-30a) -> As = Mu/((fy/gamma_s).y-alpha) = ${fmt1(tr.asReq)} mm2")
            } else {
                steps.add("a = d - √(d² - 2Mu/(0.67fcu/γc·b)) ، As = (0.67fcu/γc)·b·a/(fy/γs) = ${fmt1(tr.asReq)} مم² (Eq.4-1, 4-2)، Mu,max = Rmax·fcu·b·d²/γc = ${"%.2f".format(tr.muMax)} ك.ن.م (Eq.4-4، Rmax = ${rMax(fy)} من Table 4-1)")
                stepsEn.add("a = d - sqrt(d^2 - 2Mu/(0.67fcu/gamma_c.b)), As = (0.67fcu/gamma_c).b.a/(fy/gamma_s) = ${fmt1(tr.asReq)} mm2 (Eq. 4-1, 4-2), Mu,max = Rmax.fcu.b.d^2/gamma_c = ${"%.2f".format(tr.muMax)} kN.m (Eq. 4-4, Rmax = ${rMax(fy)} from Table 4-1)")
            }
            steps.add("تسليح سفلي: ${tr.bars.numberOfBars}Φ${tr.barDia.toInt()} = ${fmt1(tr.bars.areaProvidedMm2)} مم² (يشمل الحد الأدنى Eq.4-9)")
            stepsEn.add("Bottom steel: ${tr.bars.numberOfBars}Ø${tr.barDia.toInt()} = ${fmt1(tr.bars.areaProvidedMm2)} mm2 (includes the minimum of Eq. 4-9)")
            // The citation follows the branch that produced the number. A deep lintel multiplies qu,max by delta_d and
            // takes its stirrup minimum from the deep-beam clause, so a line naming only the ordinary-beam equations is a
            // citation that does not cover the figure beside it.
            val quMaxCite = if (mode == "DEEP") "Eq.4-24, 4-27 × Eq.4-56-b" else "Eq.4-24, 4-27"
            val quMaxCiteEn = if (mode == "DEEP") "Eq. 4-24, 4-27 x Eq. 4-56-b" else "Eq. 4-24, 4-27"
            // Read on the print: the deep-beam minimum web steel is 4-2-5-2-4 item ك, which gives 0.0030 for mild steel and
            // 0.0025 for high-bond, with the spacing at 200 mm. Eq 4-56-f is not a minimum at all - it is the deep beam's
            // total stirrup resistance q_su = delta_v q_suv + delta_h q_suh - so naming it beside a minimum was wrong.
            val rhoCite = if (mode == "DEEP") "الحد الأدنى 4-2-5-2-4 بند ك (0.30% / 0.25%)" else "Eq.4-40"
            val rhoCiteEn = if (mode == "DEEP") "minimum 4-2-5-2-4 item k (0.30% / 0.25%)" else "Eq. 4-40"
            steps.add("قطاع القص عند وجه الركيزة (ECP 203 البند \u200e4-2-4-1-1\u200e بند أ): لا يُؤخذ التخفيض إلى d/2 لأن الصفحة لا تُدخل حالة الركيزة غير المباشرة ولا حملاً مركزاً داخل 2d")
            stepsEn.add("Shear section at the support face (ECP 203 4-2-4-1-1 item a): the d/2 reduction is not taken, because the page has no input for the indirect-support case or for a concentrated load within 2d")
            steps.add("القص: Qu = ${"%.2f".format(tr.qUkn)} ك.ن، qu = Qu/(b·d) = ${"%.3f".format(tr.qu)} MPa، qu,max = ${"%.2f".format(tr.qumax)} MPa ($quMaxCite)")
            stepsEn.add("Shear: Qu = ${"%.2f".format(tr.qUkn)} kN, qu = Qu/(b.d) = ${"%.3f".format(tr.qu)} MPa, qu,max = ${"%.2f".format(tr.qumax)} MPa ($quMaxCiteEn)")
            steps.add("كانات Φ${tr.stirrupDia.toInt()} ${tr.legs} أفرع @ ${fmt(tr.s)} مم (qsu = ${"%.3f".format(tr.qsu)} MPa، Eq.4-33/4-34، الحد الأدنى $rhoCite)")
            stepsEn.add("Stirrups Ø${tr.stirrupDia.toInt()} ${tr.legs} legs @ ${fmt(tr.s)} mm (qsu = ${"%.3f".format(tr.qsu)} MPa, Eq. 4-33/4-34, minimum $rhoCiteEn)")
        }

        codeNotes.add("ECP 203: تصميم العتب فوق الفتحة بالانحناء والقص على البحر الفعال (بند \u200e6-3-1-2\u200e)، وتسليح الحائط الأدنى (جدول \u200e6-14\u200e)")
        codeNotes.add("الحمل المدخل يُعامل كحمل خطي نهائي شاملاً الوزن الذاتي، ويُشترط تأكيد ذلك صراحة قبل الحكم بالأمان")
        codeNotes.add("الغطاء ${fmt(cover)} مم هو القيمة المُدخلة، ولم يُقرأ من جدول. لا يُحسب حد أدنى للغطاء على هذه الصفحة: جدول \u200e4-13\u200e يحتاج قسم تعرض سطح الشد (جدول \u200e4-11\u200e) وصفاً من جداول \u200e2-21\u200e إلى \u200e2-23\u200e، والصفحة لا تجمعهما، فلا يُخمّن غطاء. عدد/قطر الأسياخ الأسفل (حتى ${MAX_BARS_ONE_LAYER} أسياخ بصف واحد، كانات لا تقل عن 100 مم) اختيار تفصيلي وليس شرطاً كودياً")

        val designed = mode == "DEEP" || mode == "BEAM"
        val lintelRes = if (designed) tr.bars else EMPTY
        val detail = WallOpeningDesign.LintelDetail(
            depthMm = h,
            // The depth as computed, not clamped: on a refused section it is the number that could not be formed, and a
            // zero here would print as a plausible depth beside a design that was never produced.
            effectiveDepthMm = d,
            spanMm = if (le.isFinite()) le else 0.0,
            clearSpanMm = clear,
            spanToDepth = if (ratio.isFinite()) ratio else 0.0,
            mode = mode,
            designMomentKNm = tr.mu,
            designShearKN = tr.qUkn,
            shearStressMpa = tr.qu,
            shearStressLimitMpa = tr.qumax,
            stirrupDiaMm = if (designed) tr.stirrupDia else 0.0,
            stirrupLegs = if (designed) tr.legs else 0,
            stirrupSpacingMm = if (designed) tr.s else 0.0,
            verticalMeshDiaMm = vDia,
            verticalMeshSpacingMm = vSpacing,
            verticalRowEn = vRow.en,
            horizontalMeshDiaMm = hDia,
            horizontalMeshSpacingMm = hSpacing,
            openingOffsetLeftMm = offset,
            coverMm = cover,
            utilization = util,
            flexureCapacityKNm = tr.muMax,
            // qu,max = min(0.70 sqrt(fcu/gamma_c), 4.4) MPa, Eq. 4-27: the section's total shear stress ceiling.
            shearCeilingMpa = tr.qumax
        )

        val vRes = WallOpeningDesign.ReinforcementResult(
            barDiameterMm = vDia,
            numberOfBars = ceil(1000.0 / vSpacing).toInt(),
            spacingMm = vSpacing,
            areaProvidedMm2 = area(vDia) * 1000.0 / vSpacing,
            areaRequiredMm2 = asVFace,
            isSafe = area(vDia) * 1000.0 / vSpacing >= asVFace
        )

        return WallOpeningDesign.Result(
            openingReinforcement = EMPTY,
            headerBeamReinforcement = lintelRes,
            sillReinforcement = EMPTY,
            verticalReinforcementEachSide = vRes,
            maxStressMpa = 0.0,
            status = finalStatus,
            warnings = warnList.map { it.display },
            warningsEn = warnList.map { it.en },
            codeNotes = codeNotes,
            calculationSteps = steps,
            calculationStepsEn = stepsEn,
            lintel = detail
        )
    }

    private fun evaluate(
        sd: Double, bd: Double, h: Double, b: Double, clear: Double, cToC: Double, w: Double,
        fcu: Double, fy: Double, cover: Double, fyd: Double, fcd: Double, sqrtF: Double
    ): Trial {
        val d = h - cover - sd - bd / 2.0
        val notes = mutableListOf<Warn>()
        if (d <= 0.0) {
            return Trial(sd, bd, d, "NO_SECTION", 0.0, 0.0, EMPTY, 0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, false, notes)
        }
        // البحر الفعال: بند 6-3-1-2 (الكمرة بسيطة الارتكاز على قطاعي الحائط)
        val le = min(cToC, min(clear + d, 1.05 * clear))
        val ratio = le / d
        // The deep-beam limit is stated on the CLEAR span, not on the effective span. Le is never smaller than clear -
        // clear + d and 1.05 x clear both exceed it, and the centre-to-centre distance exceeds it - so classifying on
        // Le/d refused a band of lintels the code designs as deep beams: a clear span of 1.20 m on d = 1.00 m is
        // Ln/d = 1.20, inside the code's 1.25, while Le = 1.26 m put Le/d at 1.26 and the page refused it as outside
        // its limits. The classification moves to the clear span; the moment, the shear section and the lever arm keep
        // Le, which is the span they are stated on.
        val ratioClear = clear / d
        if (ratioClear > 1.25 && ratioClear <= 4.0) {
            // النطاق الوسطي: بند 6-3-1-1 — يحتاج نموذج ضغط وشد (4-2-2-1-7 / 6-3-2-3)
            return Trial(sd, bd, d, "STRUT_AND_TIE", le, 0.0, EMPTY, 0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, false, notes)
        }
        val deep = ratioClear <= 1.25
        val leM = le / 1000.0
        val lKn = clear / 1000.0
        val mu = w * leM * leM / 8.0                       // ك.ن.م على البحر الفعال
        val muN = mu * 1e6

        // ───── انحناء ─────
        val asReq: Double
        val muMax = rMax(fy) * fcu * b * d * d / GAMMA_C / 1e6   // Eq.4-4
        if (deep) {
            val ya = min(0.86 * le, 0.87 * d)              // Eq.6-30a
            asReq = muN / (fyd * ya)
        } else {
            val disc = d * d - 2.0 * muN / (fcd * b)
            asReq = if (disc <= 0.0) Double.POSITIVE_INFINITY
            else fcd * b * (d - sqrt(disc)) / fyd            // Eq.4-1 / 4-2
        }
        var ok = true
        if (!deep && mu > muMax) {
            ok = false
            warn(notes, "العزم Mu = ${"%.2f".format(mu)} ك.ن.م أكبر من Mu,max = ${"%.2f".format(muMax)} (Eq.4-4): زد ارتفاع العتب أو سماكة الحائط أو fcu.", "Moment Mu = ${fmt2(mu)} kN.m exceeds Mu,max = ${fmt2(muMax)} (Eq.4-4): increase the lintel depth, the wall thickness or fcu.")
        }
        // Eq.4-9 through the shared rule. The equation alone, not the floors: item 1's 1.3 x
        // calculated relief below is capped by the Eq 4-9 value.
        val muMin = EcpMinSteel.eq49(fcu, fy)
        val asMin = muMin * b * d
        val asDesign = if (asReq.isInfinite()) asMin else max(asReq, min(asMin, 1.3 * asReq))
        val barArea = area(bd)
        val n = max(2, ceil(asDesign / barArea).toInt())
        val provided = n * barArea
        val bars = WallOpeningDesign.ReinforcementResult(
            barDiameterMm = bd,
            numberOfBars = n,
            spacingMm = b / n,
            areaProvidedMm2 = provided,
            areaRequiredMm2 = if (asReq.isInfinite()) asMin else asDesign,
            isSafe = provided >= asDesign && !asReq.isInfinite()
        )

        // ───── قص (على البحر الصافي عند وجه الدعامة) ─────
        val qU: Double       // ك.ن
        val mAtSection: Double
        if (deep) {
            qU = w * 0.35 * lKn                                 // عند 0.15Ln من الوجه
            mAtSection = w * (0.15 * lKn) * (lKn - 0.15 * lKn) / 2.0
        } else {
            // ECP 203 4-2-4-1-1: the shear force is generally the one at the support faces. Item أ permits
            // designing at d/2 from the inner face only for the indirect-support case its figure draws, and item ب only
            // for a concentrated load within 2d with the unreduced check still made. This page has no input for either, so
            // the reduction is not taken and the demand is the one at the face: taking it unconditionally under-stated
            // the shear by the load over that distance on every ordinary lintel it designed.
            qU = w * lKn / 2.0
            mAtSection = 0.0
        }
        val g = if (deep) min(d, clear) else d
        val qu = qU * 1000.0 / (b * g)                           // Eq.4-24 / 4-56-a

        var qumax = min(0.70 * sqrtF, 4.4)                       // Eq.4-27
        var qcuUnc = 0.16 * sqrtF                                // Eq.4-29
        var qcuCr = 0.12 * sqrtF                                 // Eq.4-30
        if (deep) {
            val deltaD = 7.0 / 8.0 + 0.5 / (clear / d)           // Eq.4-56-b (على البحر الصافي)
            val dc = if (qU > 0.0) (3.5 - 2.5 * mAtSection / (qU * d / 1000.0)) else 2.5
            val deltaDc = min(2.5, max(1.0, dc))                 // Eq.4-56-c
            qumax *= deltaD
            qcuUnc = min(deltaDc * qcuUnc, 0.30 * sqrtF)         // Eq.4-56-d
            qcuCr = min(deltaDc * qcuCr, 0.23 * sqrtF)           // Eq.4-56-e
        }
        if (qu > qumax) {
            ok = false
            // Same rule as the steps above: on a deep lintel the limit this number was compared with carries delta_d.
            val limitCite = if (deep) "(Eq.4-27 × Eq.4-56-b)" else "(Eq.4-27)"
            warn(notes, "إجهاد القص qu = ${"%.2f".format(qu)} MPa أكبر من الحد qu,max = ${"%.2f".format(qumax)} MPa $limitCite: زد سماكة الحائط أو ارتفاع العتب أو fcu.", "Shear stress qu = ${fmt2(qu)} MPa exceeds the limit qu,max = ${fmt2(qumax)} MPa $limitCite: increase the wall thickness, the lintel depth or fcu.")
        }
        val qsu = if (qu > qcuUnc) qu - qcuCr else 0.0           // Eq.4-33
        // الحد الأدنى للكانات: Eq.4-40، وفي الكمرة العميقة 0.30% / 0.25%
        val rhoMinBeam = max(0.4 / fy, if (fy <= 240.0) 0.0015 else 0.0010)
        val rhoMinDeep = if (fy <= 240.0) 0.0030 else 0.0025
        val rhoMin = if (deep) rhoMinDeep else rhoMinBeam
        val rho = max(qsu / fyd, rhoMin)                         // Eq.4-34 / 4-56-f
        val innerWidth = b - 2.0 * cover
        val legs = max(2, ceil(max(innerWidth, 0.0) / 250.0).toInt() + 1)   // (ب): الأفرع لا تبعد أكثر من 250 مم
        val sCalc = legs * area(sd) / (rho * b)
        val sMax = 200.0                                          // (و): كانات رأسية لا تتجاوز 200 مم
        val s = max(floorTo5(min(sCalc, sMax)), 0.0)
        // لا يوجد حد أدنى لتباعد الكانات يُفشل التصميم: ما دام qu <= qu,max (فحص حقيقي) فإن
        // qsu <= qu,max - qcu يجعل s = n·As/(ρ·b) >= As·fyd/(250·qsu) ≈ 64 مم لكانة Φ12،
        // أي أن التباعد الصغير غير قابل للوصول عملياً بعد نجاح فحص القص، فلا حاجة لافتراض غير موثق.
        val mode = if (deep) "DEEP" else "BEAM"
        return Trial(sd, bd, d, mode, le, if (asReq.isInfinite()) asMin else asDesign, bars, legs, s, qu, qumax, qsu, mu, qU, muMax, rho, ok && bars.isSafe, notes)
    }

    private fun floorTo5(x: Double) = floor(x / 5.0) * 5.0
    private fun fmt(x: Double) = "%.0f".format(x)
    private fun fmt1(x: Double) = "%.1f".format(x)
    private fun fmt2(x: Double) = "%.2f".format(x)
}
