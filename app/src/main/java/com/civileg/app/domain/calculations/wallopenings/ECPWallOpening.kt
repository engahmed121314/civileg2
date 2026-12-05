package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.ecp.EcpMinSteel
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * تصميم الكمرة العلوية (العتب) فوق فتحة في حائط خرساني مسلح حسب ECP 203-2025.
 *
 * كل معادلة من الكود المصري 203-2025:
 *  - γc = 1.50، γs = 1.15 — بند 3-2-1-2-3، Eq.(3-15-a) وEq.(3-15-b)
 *  - الانحناء: Eq.(4-1), (4-2), (4-4), Table 4-1 ...
 *  - الحد الأدنى للتسليح: Eq.(4-9) والبند 4-2-1-2-ح (1) — زيادة 30% على المحسوب بحد أقصى Eq.(4-9)
 *  - القص: Eq.(4-24) والبند 4-2-2-1-2، ثم Eq.(4-27), (4-29), (4-30), (4-33), (4-34)
 *  - الحد الأدنى للكانات: Eq.(4-40) والبند 4-2-2-1-6 (أ) ...
 *  - البحر الفعال للكمرة بسيطة الارتكاز: بند 6-3-1-2
 *    Le = min(المسافة بين مراكز الدعامات، البحر الصافي + d، 1.05 × البحر الصافي)
 *  - حدود التطبيق: بند 6-3-1-1 — أحكام الكمرات العادية فوق Le/d = 4،
 *    والكمرات العميقة (Le/d <= 1.25 بسيطة) يُفضّل تصميمها بنموذج الضغط والشد
 *    (بند 4-2-2-7-2 و6-3-2-3). النطاق الوسطي 1.25 < Le/d <= 4 ليس له طريقة
 *    تصميم افتراضية في الكود، لذلك تكون النتيجة NOT_ASSESSED (وليست فشلاً).
 *  - الكمرات العميقة Le/d <= 1.25: Eq.(6-28), (6-29a), (6-30a)، والقص بالبند 4-2-2-7-1
 *    (Eq.4-56-a إلى Eq.4-56-e)
 *  - الحد الأدنى لتسليح الحوائط: جدول 6-14 والبندان 6-5-2-6-1 (رأسي) و6-5-2-6-2 (أفقي)
 *  - الغطاء الخرساني: جدول (2-21)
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

    companion object {
        /**
         * Bond length a straight lintel bar can actually use in a pier: the pier width less the cover at the
         * wall face (the bar cannot run to the face). Single source for the engine check, the PDF anchorage
         * row and the drawing, so the three cannot drift apart.
         */
        fun providedAnchorageMm(pierWidthMm: Double, coverMm: Double): Double =
            (pierWidthMm - coverMm).coerceAtLeast(0.0)

        private const val GAMMA_C = 1.5   // بند 3-2-1-2-3، Eq.(3-15-a)
        private const val GAMMA_S = 1.15  // بند 3-2-1-2-3، Eq.(3-15-b)
        private val BAR_DIAS = doubleArrayOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        private val STIRRUP_DIAS = doubleArrayOf(8.0, 10.0, 12.0)
        internal const val MAX_BARS_ONE_LAYER = 4          // اختيار تفصيلي، ليس من الكود
        internal const val MIN_PRACTICAL_STIRRUP_S = 100.0  // اختيار تفصيلي، ليس من الكود

        /** As = max(1.3 x computed capped at Eq. 4-9, absolute floor of 4-2-1-2 item (ح) sub-item 1); infinite demand takes the Eq. 4-9 minimum. */
        internal fun designFlexureArea(asReq: Double, asMin: Double, floorAs: Double): Double =
            max(if (asReq.isInfinite()) asMin else max(asReq, min(asMin, 1.3 * asReq)), floorAs)

        private fun area(dia: Double) = PI * dia * dia / 4.0

        /** Table 4-1 (بدون إعادة توزيع للعزوم، وليس Table 4-2): Rmax، تُقرّب fy لأعلى قيمة مدرجة (أكثر تحفظاً). الصفوف 240/350/400/420/500/600/700. */
        internal fun rMax(fy: Double): Double = when {
            fy <= 240.0 -> 0.214
            fy <= 350.0 -> 0.196
            fy <= 400.0 -> 0.189
            fy <= 420.0 -> 0.186
            fy <= 500.0 -> 0.176
            fy <= 600.0 -> 0.165
            else -> 0.155
        }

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
        // Every warning is added through this so Arabic text, English twin and kind are one element and cannot get out of step.
        fun warnK(kind: WallOpeningDesign.WarningKind, ar: String, en: String, at: Int = -1) {
            if (at < 0) warnList += Warn(ar, en, kind) else warnList.add(at, Warn(ar, en, kind))
        }
        val steps = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val t = inputs.wallThicknessMm
        val fcu = inputs.fcu
        val fy = inputs.fy
        val cover = inputs.coverMm
        val clear = inputs.openingWidthMm                 // البحر الصافي Ln = عرض الفتحة
        val w = inputs.loadAboveOpeningKNm                // kN/m نهائي
        val fyd = fy / GAMMA_S
        val fcd = 0.67 * fcu / GAMMA_C                    // البند 4-2-1-1 (9) / شكل 4-4: 0.67 f'cu/γc
        val sqrtF = sqrt(fcu / GAMMA_C)

        // ارتفاع العتب = شريط الحائط فوق الفتحة حتى قمة الحائط
        val h = inputs.wallHeightMm - inputs.openingFromBaseMm - inputs.openingHeightMm
        // دعامات العتب هما قطاعا الحائط على جانبي الفتحة؛ مركزا الارتكاز في منتصف كل قطاع
        val pierLeft = offset
        val pierRight = inputs.wallLengthMm - offset - clear
        val cToC = clear + pierLeft / 2.0 + pierRight / 2.0   // بند 6-3-1-2 (أ)
        steps.add("ارتفاع العتب h = ${fmt(inputs.wallHeightMm)} - ${fmt(inputs.openingFromBaseMm)} - ${fmt(inputs.openingHeightMm)} = ${fmt(h)} مم، عرضه b = ${fmt(t)} مم")
        steps.add("البحر الصافي Ln = عرض الفتحة = ${fmt(clear)} مم، قطاعا الارتكاز ${fmt(pierLeft)} / ${fmt(pierRight)} مم، الحمل النهائي w = ${fmt1(w)} ك.ن/م")

        // ───────── جدول 6-14: الحد الأدنى لتسليح الحائط (مستقل عن العتب) ─────────
        val rhoV = 0.0040                                 // ضغط، جدول 6-14 والبند 6-5-2-6-1
        val rhoH0 = if (fy < 350.0) 0.0030 else 0.0025    // أفقي، البند 6-5-2-6-2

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
        val mode = tr.mode

        // ───────── شبكة الحائط (جدول 6-14) ─────────
        val vDia = 10.0                                    // >= 10 مم
        val asVFace = rhoV * t * 1000.0 / 2.0              // مم²/م لكل وجه
        val vSpacing = min(250.0, floorTo5(area(vDia) * 1000.0 / asVFace))
        var rhoH = rhoH0
        if (mode == "DEEP") rhoH = max(rhoH, tr.rho)       // أخذ الأكبر من ρh الأدنى (بند 4-2-2-1-6 ك) وρv تحفّظ من عندنا وليس شرطاً كودياً (Eq.4-56-g تعرّف qsuh فقط)
        val hDia = max(8.0, 0.25 * vDia)                   //
        val asHFace = rhoH * t * 1000.0 / 2.0
        val hSpacing = min(min(15.0 * vDia, 200.0), floorTo5(area(hDia) * 1000.0 / asHFace))
        steps.add("شبكة الحائط (جدول 6-14): رأسي ${fmt1(rhoV * 100)}% = ${fmt(asVFace)} مم²/م لكل وجه → Φ${vDia.toInt()}@${fmt(vSpacing)}، أفقي ${fmt1(rhoH * 100)}% = ${fmt(asHFace)} مم²/م لكل وجه → Φ${hDia.toInt()}@${fmt(hSpacing)}")

        // ───────── الحكم الوحيد للصفحة ─────────
        var util = 0.0
        val status: WallOpeningDesign.Status = when (mode) {
            "NO_SECTION" -> {
                warnK(WallOpeningDesign.WarningKind.FAILURE, "ارتفاع العتب فوق الفتحة صغير جداً (h = ${fmt(h)} مم) ولا يكفي للغطاء والكانات. زد المسافة بين الفتحة وقمة الحائط.", "Lintel depth above the opening is too small (h = ${fmt(h)} mm) to fit the cover and the stirrups. Increase the distance between the opening and the top of the wall.")
                WallOpeningDesign.Status.FAIL
            }
            "STRUT_AND_TIE" -> {
                warnK(WallOpeningDesign.WarningKind.NOT_ASSESSED, "Le/d = ${fmt1(ratio)} بين 1.25 و4.0: خارج حدود التطبيق (بند 6-3-1-1). الكمرات في هذا النطاق تُصمم بنموذج الضغط والشد (بند 4-2-2-7-2 و6-3-2-3) وهو غير منفذ هنا. زد ارتفاع العتب أو صمم بنموذج الضغط والشد.", "Le/d = ${fmt1(ratio)} is between 1.25 and 4.0: outside the limits of application (clause 6-3-1-1). Beams in this range are designed by strut-and-tie (clauses 4-2-2-7-2 and 6-3-2-3), which is not implemented here. Increase the lintel depth or design by strut-and-tie.")
                WallOpeningDesign.Status.NOT_ASSESSED
            }
            else -> {
                util = max(tr.mu / tr.muMax, max(tr.qu / tr.qumax, tr.asReq / max(tr.bars.areaProvidedMm2, 1e-9)))
                tr.notes.forEach { warnList += it.copy(kind = WallOpeningDesign.WarningKind.FAILURE) }   // each note is added together with ok = false
                var st = if (tr.ok) WallOpeningDesign.Status.PASS else WallOpeningDesign.Status.FAIL
                if (st == WallOpeningDesign.Status.PASS && !inputs.loadBasisConfirmed) {
                    st = WallOpeningDesign.Status.NOT_ASSESSED
                    warnK(WallOpeningDesign.WarningKind.NOT_ASSESSED, "الفحوص الإنشائية ناجحة، لكن الحكم بالأمان معلّق: أكّد أن الحمل المدخل نهائي (مُعامَل) وشامل الوزن الذاتي.", "Structural checks pass, but the safety verdict is suspended: confirm that the entered load is the factored (ultimate) linear load including self-weight.")
                }
                // Anchorage of the lintel bars into the piers: clause 4-2-5-1 item (ج) gives the minimum bond length
                // of deformed bars as max(40 db, 300 mm). The bars are straight (this page designs no hooks), so the
                // narrowest pier less the cover at the wall face is the most length that can be provided. Short of the minimum the design does not comply.
                val anchorageRequired = max(40.0 * tr.barDia, 300.0)
                val narrowestPier = min(pierLeft, pierRight)
                val providedAnchorage = providedAnchorageMm(narrowestPier, cover)
                if (providedAnchorage < anchorageRequired) {
                    st = WallOpeningDesign.Status.FAIL
                    warnK(WallOpeningDesign.WarningKind.FAILURE, "تثبيت أسياخ العتب غير كافٍ: أضيق قطاع حائط بجوار الفتحة ${fmt(narrowestPier)} مم، والطول المتاح بعد خصم الغطاء ${fmt(cover)} مم هو ${fmt(providedAnchorage)} مم، وهو أقل من الحد الأدنى لطول التماسك ${fmt(anchorageRequired)} مم (40Φ أو 300 مم أيهما أكبر، بند 4-2-5-1 ج). صغّر قطر الأسياخ أو زد عرض القطاع أو استخدم تثبيتاً بكوع (غير مصمم هنا).",
                        "Lintel bar anchorage is short: the narrowest pier beside the opening is ${fmt(narrowestPier)} mm, the length available after the ${fmt(cover)} mm cover is ${fmt(providedAnchorage)} mm, below the minimum bond length ${fmt(anchorageRequired)} mm (max(40 db, 300 mm), clause 4-2-5-1 item (ج)). Reduce the bar diameter, widen the pier or use a hooked anchorage (not designed here).", at = 0)
                }
                st
            }
        }

        if (mode == "DEEP" || mode == "BEAM") {
            steps.add("البحر الفعال (بند 6-3-1-2): Le = min(مراكز الدعامات = ${fmt1(cToC)}، الصافي + d = ${fmt1(clear + d)}، 1.05×الصافي = ${fmt1(1.05 * clear)}) = ${fmt1(le)} مم")
            steps.add("d = ${fmt(h)} - ${fmt(cover)} - ${fmt(tr.stirrupDia)} - ${fmt(tr.barDia)}/2 = ${fmt1(d)} مم، Le/d = ${fmt1(ratio)} → " +
                if (mode == "DEEP") "كمرة عميقة (Eq.6-29a)" else "كمرة عادية (Le/d > 4، بند 6-3-1-1)")
            val leM = le / 1000.0
            steps.add("Mu = w·Le²/8 = ${fmt1(w)}×${"%.2f".format(leM)}²/8 = ${"%.2f".format(tr.mu)} ك.ن.م")
            if (mode == "DEEP") {
                val ya = min(0.86 * le, 0.87 * d)
                steps.add("ذراع العزم yα = min(0.86Le, 0.87d) = ${fmt1(ya)} مم (Eq.6-30a) → As = Mu/((fy/γs)·yα) = ${fmt1(tr.asReq)} مم²")
            } else {
                steps.add("a = d - √(d² - 2Mu/(0.67fcu/γc·b)) ، As = (0.67fcu/γc)·b·a/(fy/γs) = ${fmt1(tr.asReq)} مم² (Eq.4-1, 4-2)، Mu,max = Rmax·fcu·b·d²/γc = ${"%.2f".format(tr.muMax)} ك.ن.م (Eq.4-4، Rmax = ${rMax(fy)} من Table 4-1)")
            }
            steps.add("تسليح سفلي: ${tr.bars.numberOfBars}Φ${tr.barDia.toInt()} = ${fmt1(tr.bars.areaProvidedMm2)} مم² (يشمل الحد الأدنى Eq.4-9)")
            steps.add("القص: Qu = ${"%.2f".format(tr.qUkn)} ك.ن، qu = Qu/(b·d) = ${"%.3f".format(tr.qu)} MPa، qu,max = ${"%.2f".format(tr.qumax)} MPa (Eq.4-24, 4-27)")
            steps.add("كانات Φ${tr.stirrupDia.toInt()} ${tr.legs} أفرع @ ${fmt(tr.s)} مم (qsu = ${"%.3f".format(tr.qsu)} MPa، Eq.4-33/4-34، الحد الأدنى Eq.4-40)")
        }

        codeNotes.add("ECP 203-2025: تصميم العتب فوق الفتحة بالانحناء والقص على البحر الفعال (بند 6-3-1-2)، وتسليح الحائط الأدنى (جدول 6-14)")
        codeNotes.add("الحمل المدخل يُعامل كحمل خطي نهائي شاملاً الوزن الذاتي، ويُشترط تأكيد ذلك صراحة قبل الحكم بالأمان")
        // Only the minimum of 4-2-5-1 (ج) is checked, not the computed bond length of Eq.(4-66): say so, a PASS must not imply more.
        if (mode == "DEEP" || mode == "BEAM") {
            codeNotes.add("تثبيت أسياخ العتب في القطاعين مفحوص مقابل الحد الأدنى فقط (بند 4-2-5-1 ج)، والنجاح لا يعني إثبات طول التماسك المحسوب")
        }
        codeNotes.add("الغطاء ${fmt(cover)} مم من جدول (2-21). عدد/قطر الأسياخ الأسفل (حتى ${MAX_BARS_ONE_LAYER} أسياخ بصف واحد، كانات لا تقل عن ${fmt(MIN_PRACTICAL_STIRRUP_S)} مم) اختيار تفصيلي وليس شرطاً كودياً")

        val designed = mode == "DEEP" || mode == "BEAM"
        val lintelRes = if (designed) tr.bars else EMPTY
        val detail = WallOpeningDesign.LintelDetail(
            depthMm = h,
            effectiveDepthMm = max(d, 0.0),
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
            horizontalMeshDiaMm = hDia,
            horizontalMeshSpacingMm = hSpacing,
            openingOffsetLeftMm = offset,
            coverMm = cover,
            utilization = util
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
            status = status,
            warnings = warnList.map { it.display },
            warningsEn = warnList.map { it.en },
            warningKinds = if (warnList.all { it.kind != null }) warnList.map { it.kind!! } else emptyList(),
            codeNotes = codeNotes,
            calculationSteps = steps,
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
        if (ratio > 1.25 && ratio <= 4.0) {
            // النطاق الوسطي: بند 6-3-1-1 — يحتاج نموذج ضغط وشد (4-2-2-7-2 / 6-3-2-3)
            return Trial(sd, bd, d, "STRUT_AND_TIE", le, 0.0, EMPTY, 0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, false, notes)
        }
        val deep = ratio <= 1.25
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
        val muMin = max(0.225 * sqrt(fcu) / fy, 1.1 / fy)   // Eq.4-9
        val asMin = muMin * b * d
        // البند 4-2-1-2-ح (1): إذا قلّ التسليح المحسوب عن قيمة Eq.4-9 تُؤخذ نسبة التسليح أكبر من المحسوبة بمقدار 30%،
        // بشرط ألا تتعدى النسبة بعد الزيادة قيمة Eq.4-9 نفسها.
        // وعلى ألا تقل نسبة التسليح عن الحد المطلق في البند 4-2-1-2 (ح) البند الفرعي 1: 0.25% من المساحة الفعلية للقطاع الخرساني
        // للصلب الطري، و0.15% (fcu ≤ 30) إلى 0.18% (fcu ≥ 40) لعالي المقاومة بخط مستقيم بينهما. تُطبّق فوق زيادة الـ30%
        // وليس بدلاً منها، لأن الزيادة قد تنتج تسليحاً أقل منها (EcpMinSteel: fy ≤ 280 = طري، وهو الاعتماد المعمول به بالتطبيق).
        val floorAs = EcpMinSteel.floorRatio(fcu, fy) * b * h
        val asDesign = designFlexureArea(asReq, asMin, floorAs)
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
            qU = max(0.0, w * (lKn / 2.0 - d / 2000.0))          // عند d/2 من الوجه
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
            warn(notes, "إجهاد القص qu = ${"%.2f".format(qu)} MPa أكبر من الحد qu,max = ${"%.2f".format(qumax)} MPa (Eq.4-27): زد سماكة الحائط أو ارتفاع العتب أو fcu.", "Shear stress qu = ${fmt2(qu)} MPa exceeds the limit qu,max = ${fmt2(qumax)} MPa (Eq.4-27): increase the wall thickness, the lintel depth or fcu.")
        }
        val qsu = if (qu > qcuUnc) qu - qcuCr else 0.0           // Eq.4-33
        // الحد الأدنى للكانات: Eq.4-40، وفي الكمرة العميقة البند 4-2-2-7-1-ك (0.0030 / 0.0025 وsv ≤ 200 مم)
        // البند 4-2-2-1-6 (أ): 0.15% للصلب الأملس العادي (خضوع 240) و0.10% للصلب عالي المقاومة.
        // التصنيف عند fy <= 280 تبعاً لعرف باقي الصفحات (280 = حد الصلب العادي) وهو أكثر تحفظاً من 240 في البند.
        val rhoMinBeam = max(0.4 / fy, if (fy <= 280.0) 0.0015 else 0.0010)
        val rhoMinDeep = if (fy <= 240.0) 0.0030 else 0.0025   // البند 4-2-2-7-1-ك: حد 240 كما في البند
        val rhoMin = if (deep) rhoMinDeep else rhoMinBeam
        // القص كله محمول على الكانات الرأسية (Eq.4-34) وليس بتركيبة Eq.4-56-f (δv·qsuv + δh·qsuh)،
        // وهذا أكثر تحفظاً من التركيبة؛ وأخذ ρh لا يقل عن ρv تحفّظ من عندنا وليس شرطاً كودياً (الحد الأدنى الأفقي في البند 4-2-2-1-6 ك، وEq.4-56-g تعرّف qsuh فقط).
        val rho = max(qsu / fyd, rhoMin)                         // Eq.4-34
        val innerWidth = b - 2.0 * cover
        // البند 4-2-2-1-6 (ب): أربعة فروع على الأقل إذا كان عرض الكمرة 400 مم أو أكثر أو إذا زاد العرض على الارتفاع،
        // والأفرع لا تبعد أكثر من 250 مم. "أو" هنا تعطي أفرعاً لا تقل عن القراءة الأخرى (الجانب الآمن).
        val minLegs = if (b >= 400.0 || b > h) 4 else 2
        val legs = max(minLegs, ceil(max(innerWidth, 0.0) / 250.0).toInt() + 1)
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
