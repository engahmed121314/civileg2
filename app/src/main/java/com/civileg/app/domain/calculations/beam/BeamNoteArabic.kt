package com.civileg.app.domain.calculations.beam

/**
 * The beam page's notes, in Arabic.
 *
 * The beam engines compose their warnings and code notes as English sentences, and the page printed them
 * as they came: a wall of English under an Arabic result. The engines also feed the PDF report and the
 * sheets, which are English, so the English text stays where it is. This file is the boundary: it takes
 * one engine note and returns the Arabic the page shows, or null when the note is not to be shown at all.
 *
 * Two rules decide what a note says and whether it is shown:
 *
 *  - every note names the clause it comes from (ECP 203, ACI 318 or SBC 304). A line that carries nothing
 *    but a clause number is not shown, because the clause now rides on the note that uses it;
 *  - where the rule is the app's and not the code's, the note says so: the bar layout limits (bar
 *    diameters, two bars per row, three rows), the 4% steel ratio and the f'c = 0.8 fcu conversion are
 *    marked as app assumptions rather than dressed up as code requirements.
 *
 * A note this file does not recognise is returned unchanged, in English. That is deliberate at the call
 * site, and [BeamNoteArabicCoverageTest] is what stops it from happening quietly: it reads the engine
 * sources and fails when an emission site has no wording here.
 */
object BeamNoteArabic {

    /**
     * Arabic text for one engine note, or null when the note is not shown on the page.
     *
     * Null is returned for the clause-only citation lines, for the "printed, not checked" lines that state
     * what the page does not do, and for the bar alternatives, which name no clause of their own and repeat
     * a choice the page already prints as bars.
     */
    /**
     * The advanced engines' traces: an Arabic label, then the expression exactly as the engine wrote it.
     *
     * Latin identifiers stay unreversed inside the Arabic line - bw, d, b_eff, K_bal, As - because they are the
     * symbols the sheet and the report use, and a translated symbol would stop matching them. Where this file has no
     * precedent for a term the label stays Latin rather than inventing one.
     */
    private val TRACE_LABELS = listOf(
        "Beam Type: " to "نوع الكمرة: ",
        "K_bal (" to "K_bal — معامل الانحناء المتوازن (",
        "K (bw=" to "K — معامل الانحناء (bw=",
        "Neutral axis in FLANGE (a=" to "المحور المتعادل داخل الشفة (a=",
        "Neutral axis in WEB (a=" to "المحور المتعادل داخل الساق (a=",
        "Cf (flange) = " to "قوة الشفة Cf = ",
        "Mf (flange) = " to "عزم الشفة Mf = ",
        "As_flange = " to "تسليح الشفة As_flange = ",
        "M_web (remaining) = " to "العزم المتبقي للساق M_web = ",
        "As_web = " to "تسليح الساق As_web = ",
        "As_total = " to "إجمالي التسليح As_total = ",
        "Required steel " to "التسليح المطلوب ",
        "Bars need " to "الأسياخ تحتاج ",
        "T-Section: b_eff=" to "مقطع T: b_eff=",
        "L-Section: b_eff=" to "مقطع L: b_eff=",
        "Eccentricity factor = " to "معامل اللامركزية = ",
        "M_design (with eccentricity) = " to "عزم التصميم مع اللامركزية M_design = ",
        "L/d = " to "النسبة L/d = ",
        "Strut-and-Tie Model: lever arm z = " to "نموذج الشدادة والتيار: ذراع العزم z = ",
        "As_flexure = " to "تسليح الانحناء As_flexure = ",
        "Deep beam shear: Vn = " to "قص الكمرة العميقة Vn = ",
        "Applied Vu = " to "القص المؤثر Vu = ",
        "Moment coefficient = " to "معامل العزم = ",
        "M_design = " to "عزم التصميم M_design = ",
        "Moment redistribution " to "توزيع العزوم ",
        "Redistributed section: Table 4-2 Rmax = " to "المقطع بعد التوزيع: جدول \u200e4-2\u200e Rmax = ",
        "No moment redistribution: mu = " to "بدون توزيع عزوم: mu = ",
        "TOP reinforcement at support" to "تسليح علوي عند المسند",
        "BOTTOM reinforcement at midspan" to "تسليح سفلي عند منتصف البحر",
        "Span " to "البحر ",
        "Minimum reinforcement applied: ρ_min = " to "طُبِّق أقل حديد: ρ_min = ",
        "Section exceeds Table 4-2 Rmax = " to "المقطع يتجاوز Rmax من جدول \u200e4-2\u200e = ",
        "ECP 203-2025: clause 6-3-1-8" to "ECP 203-2025 البند \u200e6-3-1-8\u200e"
    )

    /** The trace's Arabic line, or null when the note is not one of the listed traces. */
    private fun traceLabel(text: String): String? {
        for ((english, arabic) in TRACE_LABELS) {
            if (text.startsWith(english)) return arabic + text.removePrefix(english)
        }
        return null
    }

    fun note(english: String): String? {
        val text = english.trim()

        // ── Lines that carry nothing but a citation, or that state what the page does not do ──
        if (CITATION.matches(text)) return null
        if (text.contains("Printed, not checked")) return null
        if (text.startsWith("ECP 203 §")) return null
        if (text.startsWith("Economical: ") || text.startsWith("Safest: ")) return null

        // ── The advanced engines' calculation traces ──
        // Worded, not listed. A trace is "label: expression", and the Arabic is the label with the expression left
        // exactly as the engine wrote it - Latin identifiers stay unreversed inside the line. Putting a trace on the
        // deliberate-not-shown list would drop it from the Arabic card while the English report kept it, which makes
        // the Arabic page thinner than the English one on the page whose point is that it shows its calculations.
        traceLabel(text)?.let { return it }
        if (text.startsWith("PRELIMINARY: ")) return note(text.removePrefix("PRELIMINARY: "))

        // ── The advanced engines' headings, and the sentences that are sentences ──
        if (text.startsWith("ECP 203-2025 6-3-2: Deep Beam Design")) {
            return "تصميم الكمرة العميقة — ECP 203-2025 البند \u200e6-3-2\u200e"
        }
        if (text.startsWith("ECP 203: Section 4-2 (Continuous Beam)")) {
            return "كمرة مستمرة — ECP 203-2025 البند \u200e4-2\u200e"
        }
        if (text.startsWith("Deep beam design per ECP 203 §4-2-1-4")) {
            return "تصميم الكمرة العميقة وفق ECP 203-2025 البند \u200e4-2-1-4\u200e (l/d ≤ 4 للكمرة المستمرة و≤ 5 للبسيطة)"
        }
        if (text.startsWith("Design as rectangular beam with b = b_eff = ")) {
            return "يُصمَّم كمقطع مستطيل بعرض b = b_eff = " +
                text.removePrefix("Design as rectangular beam with b = b_eff = ").trim()
        }
        if (text.startsWith("Design as T-section: flange part + web part")) {
            return "يُصمَّم كمقطع T: جزء الشفة وجزء الساق، ويُجمع تسليح كل منهما"
        }
        if (text.startsWith("The bar rows and the effective depth do not settle")) {
            return "صفوف الأسياخ والعمق الفعّال لا يستقران: زيادة الحديد تحتاج صفوفاً أكثر، والصفوف تخفض d، " +
                "والمقطع أصغر من أن يخرج من هذه الحلقة. كبِّر المقطع أو قلِّل الحمل."
        }
        if (text.startsWith("Horizontal reinforcement (each face)")) {
            return "تسليح أفقي على كل وجه: ρ_h = 0.0025، وأقصى تباعد d/2"
        }
        if (text.startsWith("Vertical reinforcement (each face)")) {
            return "تسليح رأسي على كل وجه: ρ_v = 0.0015، وأقصى تباعد d/3"
        }
        if (text.startsWith("Horizontal: Ø")) return "أفقي: " + text.removePrefix("Horizontal: ")
        if (text.startsWith("Vertical: Ø")) return "رأسي: " + text.removePrefix("Vertical: ")

        // ── A failed shear-review row, composed by the calculator as one line ──
        REVIEW_ROW.matchEntire(text)?.let { m ->
            return "${checkName(m.groupValues[1])}: ${m.groupValues[2]} ${m.groupValues[3]}؛ " +
                "الحد ${m.groupValues[4]} — ${redesign(m.groupValues[5])} [${m.groupValues[6]}]"
        }

        // ── Flexure, ECP 203-2025 ──
        OVER_SINGLE.matchEntire(text)?.let { m ->
            return "المقطع يتجاوز حد التسليح المفرد (K=${m.groupValues[1]} > K_max=${m.groupValues[2]} = Rmax/γc، " +
                "ECP 203 جدول \u200e4-1\u200e ومعادلة 4-4). مطلوب حديد ضغط (معادلتا \u200e4-6\u200e و\u200e4-7\u200e)"
        }
        if (text.startsWith("Lever arm discriminant")) {
            return "مميز ذراع العزم ≤ 0 — يُستخدم z = 0.7d (ECP 203 البند \u200e4-2-1-2\u200e-د؛ مطلوب تسليح مزدوج)"
        }
        if (text.startsWith("Stirrup spacing: the design needs")) {
            return "تباعد الكانات: التصميم يحتاج حديداً أكثر مما تسمح به أقل مسافة مسموحة (50 مم) بالأسياخ والرجلين " +
                "المستخدمة، فالحد الأدنى للتباعد يرفع المسافة المتبعة ويترك الحديد الموفَّر أقل من المطلوب. المقطع أوسع من " +
                "أن تسمح به أقل مسافة: استخدم أفرعاً أكثر أو كانة أكبر أو ويب أوسع"
        }
        if (text.startsWith("Seismic stirrup spacing: the design needs")) {
            return "تباعد كانات الزلازل: التصميم يحتاج حديداً أكثر مما تسمح به أقل مسافة مسموحة (50 مم) بالأسياخ والرجلين " +
                "المستخدمة، فالمقطع أوسع من أن تسمح به أقل مسافة: استخدم أفرعاً أكثر أو كانة أكبر أو ويب أوسع"
        }
        if (text.startsWith("Av,min not required")) {
            return "لا يُشترط حد أدنى لتسليح القص: ارتفاع المقطع لا يزيد على 250 مم، وهو الصف الأول من جدول الاستثناءات " +
                "في ACI 318 البند \u200e9.6.3.1\u200e، وVu أعلى من 0.5 φVc ولا يزيد على φVc"
        }
        if (text.startsWith("Minimum shear reinforcement applied per ACI 318 9.6.3.1")) {
            return if (text.contains("not supplied"))
                "طُبِّق الحد الأدنى لتسليح القص وفق ACI 318 البند \u200e9.6.3.1\u200e: لم يُدخَل ارتفاع المقطع، " +
                    "فلا يمكن إثبات استثناء الارتفاع الصغير ويبقى الحد الأدنى"
            else
                "طُبِّق الحد الأدنى لتسليح القص وفق ACI 318 البند \u200e9.6.3.1\u200e: Vu أعلى من 0.5 φVc والمقطع غير مستثنى"
        }
        if (text.startsWith("The section is past its singly reinforced capacity")) {
            return "المقطع يتجاوز قدرته بتسليح الشد فقط: هذا العزم يحتاج حديد ضغط أو مقطعاً أكبر، ويُطبع العزم المؤثر " +
                "والمقاومة عند أقصى نسبة تسليح مسموحة في كارت الانحناء"
        }
        if (text.startsWith("Minimum reinforcement applied per ECP 203")) {
            return "طُبِّق أقل حديد وفق ECP 203 البند \u200e4-2-1-2\u200e-ح فقرة 1 ومعادلة \u200e4-9\u200e (النسب على b×d)"
        }
        MIN_APPLIED.matchEntire(text)?.let { m ->
            return "طُبِّق أقل حديد وفق ECP 203 البند \u200e4-2-1-2\u200e-ح فقرة 1 ومعادلة \u200e4-9\u200e: " +
                "As,min = ρ_min b d = ${m.groupValues[1]}% × ${m.groupValues[2]} × " +
                "${m.groupValues[3]} = ${m.groupValues[4]} مم² (الحد الأدنى حكم على المطلوب)"
        }

        // ── Bar layout: an app rule, said as one ──
        if (text.startsWith("Bar layout: ")) {
            val sentence = text.removePrefix("Bar layout: ")
            val ar = barSentence(sentence) ?: return text
            return "توزيع الأسياخ: $ar (افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        EFFECTIVE_DEPTH.matchEntire(text)?.let { m ->
            return "العمق الفعّال انخفض من ${m.groupValues[1]} إلى ${m.groupValues[2]} مم لأن الأسياخ تحتاج " +
                "${m.groupValues[3]} صفوف؛ السعة أدناه محسوبة بالعمق المخفَّض " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        barProblem(text)?.let { return it }

        // ── Bent-up bars (mark 4): why the card shows none ──
        // The card prints these reasons when the result is not DESIGNED, so each one has to read in Arabic here.
        if (text.startsWith("The concrete alone carries the shear at the support")) {
            return "الخرسانة وحدها تحمل القص عند المسند، فلا حاجة لتكسية سيخ."
        }
        if (text.startsWith("The stirrups are already at the widest spacing the code allows")) {
            return "الكانات أصلاً على أوسع تباعد يسمح به الكود لهذا المقطع، فتكسية سيخ لن تسمح بتوسيعها أكثر ولا تضيف سعة يستفيد منها التصميم؛ فيبقى السيخ مستقيماً."
        }
        if (text.startsWith("The shear a bent-up bar would carry is not enough to let the stirrups go any wider")) {
            return "القص الذي تحمله التكسية لا يكفي لتوسيع تباعد الكانات عن التباعد المعتمد، فتكسية سيخ لا تضيف سعة يستفيد منها التصميم؛ فيبقى السيخ مستقيماً."
        }
        if (text.startsWith("Cantilever: the span is in hogging")) {
            return "بروز: البحر كله في منطقة عزم سالب، فلا يوجد عزم موجب يُحرَّر عنده سيخ سفلي؛ والحديد العلوي هو الذي يحمل عزم البروز."
        }
        if (text.startsWith("A moment or a shear entered by hand")) {
            return "أُدخل عزم أو قص يدوياً فاستُبدل مخطط العزوم الخاص بحالة الارتكاز، ولا يوجد مخطط توضع عليه التكسية."
        }
        if (text.startsWith("Bend angle must be 30 to 90 degrees")) {
            return "زاوية التكسية يجب أن تكون بين 30° و90°."
        }
        if (text.startsWith("No uniform load to place the bends against")) {
            return "لا يوجد حمل منتظم تُوضع عليه التكسية."
        }
        // The causes a NONE_POSSIBLE result names: each says what to change, so the card prints it in place of the
        // generic rule line. The generic line stays as the fallback for a cause nobody has worded yet.
        if (text.startsWith("Fewer than 3 bottom bars")) {
            return "أقل من ثلاثة أسياخ سفلية: يبقى سيخان على الأقل مستقيمين ويبقى الثلث داخل المسند، فلا يوجد سيخ متاح للتكسيح."
        }
        if (text.startsWith("No bottom bar is free to bend")) {
            return "لا يوجد سيخ سفلي متاح للتكسيح: الأسياخ الباقية كلها لازمة لعزم المقطع."
        }
        if (text.startsWith("Section too shallow for an inclined bar")) {
            return "عمق المقطع لا يكفي لسيخ مائل: صافي الارتفاع بعد الغطاء والكانة أقل من قطر السيخ."
        }
        if (text.startsWith("No bar can be bent")) {
            return "لا يمكن تكسيح أي سيخ: الأسياخ الباقية لا تتحمل العزم عند نقطة بداية الميل، أو أن الميل يتجاوز محور المسند."
        }

        // ── The analysis the moment coefficients come from ──
        if (text.startsWith("Analysis: linear elastic, no moment redistribution")) {
            return "التحليل مرن خطي بدون إعادة توزيع للعزوم: عزم المسند وعزم منتصف البحر هما معاملا المرونة لحالة الاستناد المعلنة، والتصميم يستخدم الأكبر منهما."
        }
        if (text.startsWith("A fixed end is a support that restrains rotation")) {
            return "الطرف المثبَّت مسند يمنع الدوران ويستطيع تحمل عزم السلب عنده. إن لم يستطع، فالكمرة ببساطة الاستناد: عزم منتصف البحر wu·L²/8 أي ثلاثة أمثال wu·L²/24 المصمَّم عليه هنا، ورقم السلب المطبوع في هذه الصفحة wu·L²/12 يساوي ثلثي wu·L²/8 الذي يحمله البحر فعلاً."
        }
        if (text.startsWith("The fixed end is a support that restrains rotation")) {
            return "الطرف المثبَّت مسند يمنع الدوران ويستطيع تحمل عزم السلب عنده. إن لم يستطع، فالكمرة ببساطة الاستناد: عزم منتصف البحر wu·L²/8 مقابل 9·wu·L²/128 المصمَّم عليه هنا، أي 1.78 مثلاً، وحديد السلب لا يقاوم شيئاً."
        }

        // ── Shear, ECP 203-2025 ──
        if (text.startsWith("Shear reinforcement at minimum per code")) {
            return "تسليح القص عند الحد الأدنى (ECP 203 البند \u200e4-2-2-1-6\u200e ومعادلة \u200e4-40\u200e)"
        }
        if (text.startsWith("Shear reinforcement is designed for this member: ECP 203 4-2-2-1-6")) {
            return "يُصمَّم تسليح القص لهذا العنصر: البند \u200e4-2-2-1-6\u200e(د)(٢) يقصر التصميم على مقاومة الخرسانة وحدها " +
                "(معادلة \u200e4-29\u200e) على القواعد والبلاطات وعلى الكمرات التي لا يزيد عمقها على الأكبر من 250 مم و2.5 × سمك " +
                "الشفة ونصف عرض الجذع، وهذا العنصر أعمق من ذلك، فيُحسب نصيب الخرسانة من معادلة \u200e4-30\u200e وتتولى الكانات الباقي"
        }
        if (text.startsWith("Shear reinforcement is designed for this member: the overall depth was not supplied")) {
            return "يُصمَّم تسليح القص لهذا العنصر: لم يُمرَّر العمق الكلي في هذا المسار، فلا يمكن إثبات حالة " +
                "الخرسانة وحدها في البند \u200e4-2-2-1-6\u200e(د)(٢)، ولا يُعامل المقطع على أنها كذلك"
        }
        if (text.startsWith("ECP 203 4-2-2-1-6(d)(2): the concrete-only case")) {
            return "البند \u200e4-2-2-1-6\u200e(د)(٢) يقصر التصميم على أن الخرسانة وحدها تقاوم القص " +
                "(معادلة \u200e4-29\u200e، q_cu غير المتشققة) على القواعد والبلاطات وعلى الكمرات التي لا يزيد عمقها على " +
                "الأكبر من 250 مم و2.5 × سمك الشفة ونصف عرض الجذع. هذا العنصر أعمق من ذلك الحد، فيُصمَّم بتسليح قص " +
                "على q_cu المتشققة من معادلة \u200e4-30\u200e وليس كمقطع تعتمد فيه الخرسانة وحدها"
        }
        if (text.startsWith("ECP 203 4-2-2-1-6(d)(2): the overall depth was not supplied")) {
            return "البند \u200e4-2-2-1-6\u200e(د)(٢): لم يُمرَّر العمق الكلي، فلا يمكن تقييم حد حالة الخرسانة وحدها " +
                "(الأكبر من 250 مم و2.5 × سمك الشفة ونصف عرض الجذع). يُصمَّم المقطع بتسليح قص على q_cu المتشققة من " +
                "معادلة \u200e4-30\u200e بدلاً من افتراض حالة الخرسانة وحدها"
        }
        if (text.startsWith("WARNING: Shear stress exceeds maximum limit")) {
            return "تحذير: إجهاد القص يتجاوز الحد الأقصى — كبِّر المقطع أو زد مقاومة الخرسانة " +
                "(ECP 203 معادلة \u200e4-27\u200e وجدول \u200e4-3\u200e)"
        }
        if (text.startsWith("ECP 203 4-2-2-1-6(b): four branches where the web width is 400 mm or more")) {
            return "أربعة فروع للكانات: البند \u200e4-2-2-1-6\u200e(ب) يطلبها عندما يساوي أو يزيد عرض جانب الكمرة عن 400 مم أو عندما يزيد العرض عن العمق، والمسافة بين الفروع لا تزيد عن 250 مم. عدد الفروع المستخدم هنا يتبع حد 250 مم، والزيادة فوق الأربعة التزام من التطبيق بذلك الحد لا رقم يطبعه البند. وحيث لا تُشترط الكانات، تُوزَّع الكانات ذات الخطافات الزلزالية على الطرفين بمسافة لا تزيد عن d/2 على طول الكمرة (18.6.4.6)"
        }
        if (text.startsWith("ECP 203 4-2-2-1-6(b): the overall depth was not supplied")) {
            return "البند \u200e4-2-2-1-6\u200e(ب) يقارن عرض الكمرة بعمقها، ولم يكن العمق الكلي متوفراً في هذا المسار، فقُورن العرض بالعمق الفعال وهو أصغر من العمق الكلي: كمرة يقع عرضها بينهما تأخذ أربعة فروع من التطبيق وليس من نص البند"
        }
        if (text.startsWith("Shear stress exceeds maximum")) {
            return "إجهاد القص يتجاوز الحد الأقصى — كبِّر المقطع (ECP 203 معادلة \u200e4-27\u200e وجدول \u200e4-3\u200e)"
        }
        QCU_UNCRACKED.matchEntire(text)?.let { m ->
            return "q_cu (غير متشققة) = ${m.groupValues[1]} ميجاباسكال [ECP 203 معادلة \u200e4-29\u200e]"
        }
        QCU_CRACKED.matchEntire(text)?.let { m ->
            return "q_cu (متشققة) = ${m.groupValues[1]} ميجاباسكال [ECP 203 معادلة \u200e4-30\u200e]"
        }

        // ── Section limits that are the app's, said as the app's ──
        RHO_OVER.matchEntire(text)?.let { m ->
            return "نسبة التسليح ρ = ${m.groupValues[1]} > 4% — المقطع صغير (حد تطبيقي على نسبة التسليح، " +
                "وليس اشتراطاً من الكود)"
        }
        PROVIDED_BELOW_MIN.matchEntire(text)?.let { m ->
            return "الحديد الموفَّر As (${m.groupValues[1]} مم²) أقل من أقل حديد (${m.groupValues[2]} مم²) — " +
                "يُستخدم الحد الأدنى (ECP 203 معادلة \u200e4-9\u200e)"
        }
        MIN_REINFORCEMENT.matchEntire(text)?.let { m ->
            return "طُبِّق أقل حديد وفق ${m.groupValues[1]} — ρ_min = max(0.25√f'c/fy, 1.4/fy)"
        }
        if (text.startsWith("Minimum reinforcement applied per ")) return null
        ADV_MIN_ROW.matchEntire(text)?.let { m ->
            return "طُبِّق أقل حديد: ρ_min = ${m.groupValues[1]}% من b d، أي As,min = ${m.groupValues[2]} مم² (ECP 203 مع. \u200e4-9\u200e)"
        }
        AS_MIN_ROW.matchEntire(text)?.let { m ->
            return "أقل حديد: ρ_min = ${m.groupValues[1]}% من b d، أي As,min = ${m.groupValues[2]} مم² (ECP 203 مع. \u200e4-9\u200e)"
        }
        if (text.startsWith("Doubly reinforced section - compression steel required")) {
            return "مقطع بتسليح مزدوج — مطلوب حديد ضغط (ECP 203 البند \u200e4-2-1-1\u200e (د))"
        }
        if (text.startsWith("Doubly reinforced - compression steel needed (ACI)")) {
            return "مقطع بتسليح مزدوج — مطلوب حديد ضغط (ACI 318 — تصميم المقطع بالتوافق مع توزيع الانفعال)"
        }
        STIRRUP_BELOW_75.matchEntire(text)?.let { m ->
            return "تباعد الكانات المطلوب (بالحص أو بأقل نسبة كانتانات) أقل من 75 مم حتى مع Ø12 " +
                "(${m.groupValues[1]} فرع): كبِّر المقطع (حد تطبيقي على أقل تباعد، وليس اشتراطاً من الكود)"
        }

        // ── SBC 304 ──
        if (text.contains("18.6.2.1(b): عرض الكمرة")) return text
        SBC_WIDTH.matchEntire(text)?.let { m ->
            val verdict = if (m.groupValues[4] == "satisfied") "مطابق" else "أقل من الحد"
            return "SBC 304 البند 18.6.2.1(ب): عرض الكمرة ${m.groupValues[1]} مم مقابل الحد " +
                "${m.groupValues[2]} مم (الأقل من 0.3h = ${m.groupValues[3]} مم و250 مم): $verdict"
        }
        SBC_RHO_MIN.matchEntire(text)?.let { m ->
            return "SBC 304 البند 18.6.3.1 مع 9.6.1.2: أقل نسبة تسليح زلزالية = max(0.25√f'c/fy, 1.4/fy) " +
                "= ${m.groupValues[1]}؛ الموفَّر ${m.groupValues[2]}"
        }
        SBC_RHO_MAX.matchEntire(text)?.let { m ->
            return "SBC 304 البند 18.6.3.1: أقصى نسبة تسليح = ${m.groupValues[1]}؛ الموفَّر ${m.groupValues[2]}"
        }
        SBC_RHO_BELOW.matchEntire(text)?.let { m ->
            return "SBC 304 البند 18.6.3.1: ρ الفعلي ${m.groupValues[1]} أقل من ρ_min ${m.groupValues[2]}"
        }
        SBC_RHO_ABOVE.matchEntire(text)?.let { m ->
            return "SBC 304 البند 18.6.3.1: ρ الفعلي ${m.groupValues[1]} أكبر من ρ_max ${m.groupValues[2]}"
        }
        SBC_PHI.matchEntire(text)?.let { m ->
            return "SBC 304 §21.2.2 / جدول 21.2.2: φ = ${m.groupValues[1]} (مقطع محكوم بالشد، εt ≥ 0.005)"
        }
        SBC_FC.matchEntire(text)?.let { m ->
            return "f'c = 0.8 × fcu = ${m.groupValues[1]} ميجاباسكال " +
                "(تحويل تطبيقي من مقاومة المكعب إلى الأسطوانية، وليس اشتراطاً من الكود)"
        }
        SBC_VC.matchEntire(text)?.let { m ->
            return "SBC 304 البند 22.5.6.1: Vc = ${m.groupValues[1]} كيلونيوتن، " +
                "φVc = ${m.groupValues[2]} كيلونيوتن"
        }
        SBC_AV.matchEntire(text)?.let { m ->
            return "SBC 304 البند 22.5.3.2: Av ${m.groupValues[1]} ≥ Av,min ${m.groupValues[2]} مم²/م، " +
                "لذلك تُستخدم Vc كاملة (22.5.5.1)"
        }
        if (text.contains("9.6.3.3: minimum shear reinforcement applied")) {
            return "طُبِّق أقل تسليح قص وفق SBC 304 البند 9.6.3.3"
        }
        if (text.contains("22.5.1.2: shear exceeds the section limit")) {
            return "SBC 304 البند 22.5.1.2: القص يتجاوز حد المقطع — كبِّر المقطع أو fcu"
        }
        SBC_FY_CAP.matchEntire(text)?.let { m ->
            return "fy = ${m.groupValues[1]} ميجاباسكال يتجاوز 420 ميجاباسكال: استُخدم 420 للكانات " +
                "(SBC 304 البند 22.5.3.3)"
        }
        if (text.startsWith("Axial compression with no gross area supplied")) {
            return "حمل محوري ضغط دون مساحة إجمالية: لم تُطبَّق زيادة Vc في البند 22.5.6.1"
        }

        // ── SBC 304 advanced beam ──
        // The notes SBCAdvancedBeam prints. A line whose text is fixed is translated whole; a line that carries a
        // number keeps the engine's own number through a capture group, so the Arabic cannot drift from the English
        // the PDF still prints. Clause numbers and symbols stay as the engine writes them (18.6.2.1, 9.9.3.1, ln,
        // 4d, d/4): an engineer reads the clause, not a translation of it.
        SBCA_EXACT[text]?.let { return it }
        if (text.startsWith("The bar rows and the effective depth do not settle:")) {
            return "صفوف الأسياخ والعمق الفعّال لا يستقران: حديد أكثر يحتاج صفوفاً أكثر، فيقل d. المقطع أصغر من هذا " +
                "العزم؛ والأرقام المعروضة ليست تصميماً"
        }
        if (text.startsWith("SBC 304 18.6.2.1: the dimensional limits for beams of special moment frames are")) {
            return "SBC 304 18.6.2.1: الحدود الهندسية لكمرات الإطارات الخاصة هي: (أ) بحر صافٍ ln لا يقل عن 4d، " +
                "(ب) عرض bw لا يقل عن الأقل من 0.3h و250 مم، (ج) بروز عرض الكمرة خارج العمود من كل جانب لا يزيد " +
                "عن الأقل من c2 و0.75c1. وسطر h/b أعلاه إرشاد تطبيقي، ولا حد منصوص عليه في الكود"
        }
        if (text.startsWith("Load Combination: ")) {
            val combination = SBCA_COMBINATIONS[text.removePrefix("Load Combination: ")] ?: return text
            return "مجموعة الأحمال: $combination"
        }
        if (text.startsWith("Beam Type: ")) {
            val type = SBCA_BEAM_TYPES[text.removePrefix("Beam Type: ")] ?: return text
            return "نوع الكمرة: $type"
        }
        SBCA_FC_LONG.matchEntire(text)?.let { m ->
            return "fc' = 0.8 × fcu = 0.8 × ${m.groupValues[1]} = ${m.groupValues[2]} ميجاباسكال " +
                "(تحويل تطبيقي من مقاومة المكعب إلى الأسطوانية، وليس اشتراطاً من الكود)"
        }
        SBCA_FC.matchEntire(text)?.let { m ->
            return "fc' = 0.8 × fcu = ${m.groupValues[1]} ميجاباسكال " +
                "(تحويل تطبيقي من مقاومة المكعب إلى الأسطوانية، وليس اشتراطاً من الكود)"
        }
        SBCA_WU_FACTORS.matchEntire(text)?.let { m ->
            return "SBC 304 §5.3: Wu = ${m.groupValues[1]}(D + L) = ${m.groupValues[2]}×(${m.groupValues[3]} + " +
                "${m.groupValues[4]}) = ${m.groupValues[5]} ك.ن/م. المعامل ${m.groupValues[6]} هو متوسط معاملي " +
                "الحمل الميت والحي في جدول 5.3.1، 1.4 و1.7: مطابق عندما يتساوى الميت والحي، ويزيد عندما يغلب " +
                "الميت ويقل عندما يغلب الحي"
        }
        SBCA_WU.matchEntire(text)?.let { m -> return "SBC 304 §5.3: Wu = ${m.groupValues[1]} ك.ن/م" }
        SBCA_MOMENT_SHEAR.matchEntire(text)?.let { m ->
            return "أقصى عزم: ${m.groupValues[1]} ك.ن.م، أقصى قص: ${m.groupValues[2]} ك.ن"
        }
        SBCA_MOMENT.matchEntire(text)?.let { m -> return "أقصى عزم: ${m.groupValues[1]} ك.ن.م" }
        SBCA_SHEAR.matchEntire(text)?.let { m -> return "أقصى قص: ${m.groupValues[1]} ك.ن" }
        SBCA_COVER_EXPOSED.matchEntire(text)?.let { m ->
            return "الغطاء الخرساني: ${m.groupValues[1]} مم (SBC 304 §20.6.1.3.1 — معرّض للجو، أقطار 18 إلى 50)"
        }
        SBCA_COVER_SHELTERED.matchEntire(text)?.let { m ->
            return "الغطاء الخرساني: ${m.groupValues[1]} مم (SBC 304 §20.6.1.3.1 — غير معرّض للجو)"
        }
        SBCA_T_SECTION.matchEntire(text)?.let { m ->
            return "مقطع T: bf=${m.groupValues[1]} مم، hf=${m.groupValues[2]} مم، bw=${m.groupValues[3]} مم، " +
                "d=${m.groupValues[4]} مم"
        }
        SBCA_T_SECTION_AS.matchEntire(text)?.let { m ->
            return "مقطع T: As المطلوب = ${m.groupValues[1]} مم²، As الموفَّر = ${m.groupValues[2]} مم²"
        }
        SBCA_NA_FLANGE.matchEntire(text)?.let { m ->
            return "SBC 304 §6.3.2.1: محور التعادل داخل الشفة (a=${m.groupValues[1]} مم ≤ hf=${m.groupValues[2]} مم)"
        }
        SBCA_NA_WEB.matchEntire(text)?.let { m ->
            return "SBC 304 §6.3.2.1: محور التعادل في الساق (a=${m.groupValues[1]} مم > hf=${m.groupValues[2]} مم) " +
                "— يلزم تحليل كمرة T"
        }
        SBCA_BARS_ROWS.matchEntire(text)?.let { m ->
            return "الأسياخ تحتاج ${m.groupValues[1]} صفوف: خُفِّض d بمقدار ${m.groupValues[2]} مم إلى مركز ثقل " +
                "الحديد وأُعيد التصميم به"
        }
        SBCA_MIN_HORIZ.matchEntire(text)?.let { m ->
            return "SBC 304 9.9.3.1(b): أدنى حديد أفقي = ${m.groupValues[1]} مم²/م لكل وجه"
        }
        SBCA_MIN_VERT.matchEntire(text)?.let { m ->
            return "SBC 304 9.9.3.1(a): أدنى حديد رأسي = ${m.groupValues[1]} مم²/م لكل وجه"
        }
        SBCA_DEEP_SHEAR.matchEntire(text)?.let { m ->
            return "SBC 304 9.9.2.1: Vu = ${m.groupValues[1]} ك.ن مقابل φ0.83√f'c bw d = ${m.groupValues[2]} ك.ن"
        }
        SBCA_DEEP_MAIN.matchEntire(text)?.let { m ->
            return "الحديد الرئيسي للكمرة العميقة: ${m.groupValues[1]}Ø${m.groupValues[2]}"
        }
        SBCA_STRUT_ANGLE.matchEntire(text)?.let { m ->
            return "SBC 304 §9.9.1.3: زاوية العارضة θ = ${m.groupValues[1]}° (atan(2d/Ln))"
        }
        SBCA_VERTICAL.matchEntire(text)?.let { m ->
            return "رأسي: Ø${m.groupValues[1]} @ ${m.groupValues[2]} مم"
        }
        SBCA_HORIZONTAL.matchEntire(text)?.let { m ->
            return "أفقي: Ø${m.groupValues[1]} @ ${m.groupValues[2]} مم (كلا الوجهين)"
        }
        SBCA_HB.matchEntire(text)?.let { m ->
            return "h/b = ${m.groupValues[1]} > 4: إرشاد تطبيقي، ولا حد منصوص عليه في الكود"
        }
        SBCA_LN_SHORT.matchEntire(text)?.let { m ->
            return "SBC 304 18.6.2.1(a): ln = ${m.groupValues[1]} مم أقل من 4d = ${m.groupValues[2]} مم"
        }
        SBCA_PROJECTION.matchEntire(text)?.let { m ->
            return "SBC 304 18.6.2.1(c): عرض الكمرة يبرز ${m.groupValues[1]} مم من كل جانب خارج العمود، والحد " +
                "min(c2, 0.75 c1) = ${m.groupValues[2]} مم"
        }
        SBCA_CONFINEMENT.matchEntire(text)?.let { m ->
            return "طول منطقة الحبس: 2h = ${m.groupValues[1]} مم من وجه الركيزة"
        }
        SBCA_SEISMIC_STIRRUP.matchEntire(text)?.let { m ->
            return "كانة زلزالية: Ø${m.groupValues[1]} @ ${m.groupValues[2]} مم (الحد ${m.groupValues[3]} مم = " +
                "الأقل من d/4=${m.groupValues[4]} و${m.groupValues[5]}؛ وسقف التطبيق 100 مم بديلاً عن 150 مم " +
                "في 18.6.4.4(c))"
        }
        SBCA_SEISMIC_SPACING.matchEntire(text)?.let { m ->
            return "تباعد زلزالي ${m.groupValues[1]} مم < التباعد العادي ${m.groupValues[2]} مم (يحكم الزلزالي)"
        }

        // ── ACI 318 ──
        if (text.startsWith("Section exceeds tension-controlled limit")) {
            return "المقطع يتجاوز حد المقاطع المحكومة بالشد (ρ > ρmax) — εt < 0.005 " +
                "(ACI 318 §21.2.2 وجدول 21.2.2)"
        }
        ACI_PHI.matchEntire(text)?.let { m ->
            return "φ = ${m.groupValues[1]} للمقاطع المحكومة بالشد (ACI 318 §21.2.2)"
        }
        ACI_FY_CAP.matchEntire(text)?.let { m ->
            return "fy = ${m.groupValues[1]} ميجاباسكال يتجاوز 420 ميجاباسكال: استُخدم 420 للكانات " +
                "(ACI 318 / SBC 304 البند 22.5.3.3)"
        }
        if (text.startsWith("Minimum shear reinforcement applied per ACI 9.6.3")) {
            return "طُبِّق أقل تسليح قص وفق ACI 318 §9.6.3"
        }
        if (text.startsWith("WARNING: Shear exceeds ACI limits")) {
            return "تحذير: القص يتجاوز حدود ACI 318 — كبِّر المقطع أو fc' (ACI 318 §22.5)"
        }
        ACI_VC.matchEntire(text)?.let { m ->
            return "Vc = ${m.groupValues[1]} كيلونيوتن، φVc = ${m.groupValues[2]} كيلونيوتن (ACI 318 §22.5.5.1)"
        }

        // ── The shear review's own unresolved items, each worded as the code's or the app's ──
        if (text.startsWith("Explicit cylinder concrete strength required")) {
            return "مقاومة أسطوانية صريحة للخرسانة مطلوبة؛ التحويل 0.8 × المقاومة المكعبة المستخدم هنا " +
                "افتراض تطبيقي وليس اشتراطاً من الكود"
        }
        if (text.startsWith("Link steel type not entered")) {
            return "نوع حديد الكانات غير مُدخل؛ أقل نسبة تستخدم حد الصلب الأملس 0.0015 " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        if (text.startsWith("Confirm ordinary nonprestressed gravity beam applicability")) {
            return "التصميم يفترض كمرة جاذبية عادية غير مسبقة الإجهاد، دون التواء أو متطلبات زلزالية " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        if (text.startsWith("Actual effective depth, link anchorage")) {
            return "العمق الفعّال وتثبيت الكانات وترتيب الفروع وموضع المقطع الحرج تحتاج بيانات الحالة " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود)"
        }

        return text
    }

    /** The whole page's notes, in order, with the ones that carry nothing but a clause number left out. */
    fun notes(english: List<String>): List<String> = english.mapNotNull { note(it) }

    /**
     * The basis line under the bent-up rows: what the code fixes and what this app chose.
     *
     * A bent-up bar is not a code requirement (the code asks for shear reinforcement, which the stirrups and the bent bars
     * provide together), so the line says that in as many words, and where the engine relaxed the stirrups by the shear the
     * bars carry it says that with both spacings. Where the code does give the rule it is named with the limit used: the spacing of
     * the bent locations (ECP 203-2025 4-2-2-1-6), the flexural cut-off and the third of the bars that stays straight
     * (4-2-5-3), and the shear value of the bar (Eq 4-35 to 4-38; ACI 318 / SBC 304 22.5.10.6, 9.7.6.2, 9.7.3.8.1).
     */
    fun bentBasis(bent: BeamBentUpBars.Result): String {
        val limit = String.format(java.util.Locale.US, "%.0f", bent.spacingLimitMm)
        val used = if (bent.bentBars.size > 1)
            "، والتباعد المستخدم " + String.format(java.util.Locale.US, "%.0f", bent.spacingUsedMm) + " مم" else ""
        val clauses = when {
            bent.reference.startsWith("ECP") -> "ECP 203 البنود \u200e4-2-2-1-6\u200e و\u200e4-2-5-3\u200e ومعادلات \u200e4-35\u200e إلى \u200e4-38\u200e"
            bent.reference.startsWith("SBC") -> "SBC 304 البنود 22.5.10.6 و9.7.6.2 و9.7.3.8.1"
            else -> "ACI 318 البنود 22.5.10.6 و9.7.6.2 و9.7.3.8.1"
        }
        val ends = when (bent.ends) {
            BeamBentUpBars.BentEnds.BOTH -> "الطرفان"
            BeamBentUpBars.BentEnds.FIXED_ONLY -> "الطرف المثبَّت فقط"
            BeamBentUpBars.BentEnds.NONE -> "لا طرف"
        }
        // Where the engine relaxed the stirrups, the line has to say so: both spacings and the shear the stirrups carry are
        // the engine's own numbers, off the result.
        val relax = if (bent.stirrupsReduced)
            "وتُصمَّم الكانات للباقي بعد ما تحمله الأسياخ، فخُفِّف تباعدها من " +
                String.format(java.util.Locale.US, "%.0f", bent.stirrupSpacingFullDemandMm) + " مم إلى " +
                String.format(java.util.Locale.US, "%.0f", bent.stirrupSpacingUsedMm) + " مم، " +
                "وتحمل الكانات " + String.format(java.util.Locale.US, "%.1f", bent.stirrupShearKn) + " كيلونيوتن. "
        else ""
        return "الحديد المكسح اختيار تفصيلي وليس اشتراطاً من الكود: يوضع للقص الذي لا تحمله الخرسانة (Vu ناقص Vc)، " +
            relax +
            "التباعد بين مواضع التكسية لا يزيد على d (البند \u200e4-2-2-1-6\u200e)، والحد المستخدم $limit مم$used؛ " +
            "المواضع وقيمة القص من $clauses؛ والطرف الذي يأخذ التكسية ($ends) اختيار التطبيق."
    }

    /** The safety-check row names the result card prints. */
    fun checkName(english: String): String = when (english.trim()) {
        "Flexure - Top" -> "العزم — علوي"
        "Flexure - Bottom" -> "العزم — سفلي"
        "Shear Capacity" -> "سعة القص"
        // The page's own spacing row: without this the Arabic card falls back to the English name, which is the
        // failure the else branch is there for and not what a new row should be born with.
        "Stirrup spacing" -> "تباعد الكانات"
        "Deflection Check" -> "فحص الترخيم"
        "Maximum section shear" -> "أقصى قص للمقطع"
        "Web steel per unit length" -> "حديد الويب لكل متر"
        "Link diameter" -> "قطر الكانة"
        "Number of link legs" -> "عدد فروع الكانة"
        "Vertical-link longitudinal spacing" -> "تباعد الكانات الطولي"
        "Adopted-link shear resistance" -> "مقاومة القص للكانات المتبعة"
        else -> english.trim()
    }

    /** The redesign text a failed shear-review row carries. */
    fun redesign(english: String): String = when {
        english.startsWith("Increase web width/effective depth or concrete strength; closer links alone cannot fix this limit") ->
            "كبِّر عرض الويب أو العمق الفعّال أو مقاومة الخرسانة؛ تقريب الكانات وحده لا يعالج هذا الحد"
        english.startsWith("Increase web width/effective depth or concrete strength; do not rely on more links alone") ->
            "كبِّر عرض الويب أو العمق الفعّال أو مقاومة الخرسانة؛ لا تعتمد على زيادة الكانات وحدها"
        english.startsWith("Increase link area/legs or reduce spacing") ->
            "زد مساحة الكانة أو فروعها أو قلِّل التباعد"
        english.startsWith("Adopt links at least8mm in diameter") || english.startsWith("Adopt links at least 8mm in diameter") ->
            "استخدم كانات بقطر 8 مم على الأقل"
        english.startsWith("Provide at least4legs") || english.startsWith("Provide at least 4legs") ->
            "وفِّر 4 فروع على الأقل وتحقق من ألا يتجاوز تباعد الفروع العرضية 250 مم"
        english.startsWith("Reduce longitudinal link spacing to at most200mm") || english.startsWith("Reduce longitudinal link spacing to at most 200mm") ->
            "قلِّل تباعد الكانات الطولي إلى 200 مم كحد أقصى"
        english.startsWith("Reduce adopted spacing to computed maximum") ->
            "قلِّل التباعد المتبع إلى الحد الأقصى المحسوب"
        english.startsWith("Increase links or section within maximum-shear limit") ->
            "زد الكانات أو المقطع داخل حد القص الأقصى ثم أعد الحساب"
        else -> english
    }

    /** The review's basis line, which names the edition the checks were run against. */
    fun basis(english: String): String = when (english.trim()) {
        "ECP 203" -> "ECP 203 (جدول \u200e4-1\u200e ومعادلات القص \u200e4-27\u200e إلى \u200e4-40\u200e)"
        "ACI 318" -> "ACI 318 (الفصل 22)"
        "SBC 304" -> "SBC 304 (الفصل 22)"
        else -> english
    }

    private fun barSentence(raw: String): String? {
        var sentence = raw
        var symmetric = true
        for (suffix in listOf(", not a symmetric section (the design reference)", ", rows are not symmetric about the centre line")) {
            if (sentence.endsWith(suffix)) {
                sentence = sentence.removeSuffix(suffix)
                symmetric = false
            }
        }
        val tail = if (symmetric) "" else " — الصفوف غير متماثلة حول المحور"
        ONE_ROW.matchEntire(sentence)?.let { m ->
            return "${m.groupValues[1]} سيخ قطر ${m.groupValues[2]} مم في صف واحد " +
                "(${m.groupValues[4]} في الصف بتباعد صافٍ ${m.groupValues[5]} مم)$tail"
        }
        MULTI_ROW.matchEntire(sentence)?.let { m ->
            val split = m.groupValues[3].trim()
            return "${m.groupValues[1]} سيخ قطر ${m.groupValues[2]} مم: $split " +
                "(${m.groupValues[4]} في الصف بتباعد صافٍ ${m.groupValues[5]} مم)$tail"
        }
        return null
    }

    private fun barProblem(text: String): String? {
        BAR_DIA.matchEntire(text)?.let { m ->
            return "قطر السيخ ${m.groupValues[1]} مم ليس من 12، 16، 18، 20، 22، 25 مم " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        if (text.startsWith("At least two bars per row")) {
            return "يلزم سيخان على الأقل في الصف لتكوين مقطع قابل للتصميم " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        MIN_PER_ROW.matchEntire(text)?.let { m ->
            return "يلزم ${m.groupValues[1]} سيخ في الصف على الأقل (افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        TOO_MANY_ROWS.matchEntire(text)?.let { m ->
            return "${m.groupValues[1]} سيخ قطر ${m.groupValues[2]} مم تحتاج ${m.groupValues[3]} صفوف " +
                "بـ ${m.groupValues[4]} في الصف؛ الحد الأقصى ${m.groupValues[5]} صفوف " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود). استخدم أسياخاً أقل وأكبر أو وسِّع المقطع"
        }
        UPPER_ROW.matchEntire(text)?.let { m ->
            return "الصف العلوي يحمل ${m.groupValues[1]} سيخ؛ يلزم ${m.groupValues[2]} في الصف على الأقل " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        return null
    }

    private val MIN_APPLIED =
        Regex("""^Minimum reinforcement applied \(ECP 203 Eq 4-9\): As,min = ρ_min b d = ([\d.]+)% × ([\d.]+) × ([\d.]+) = ([\d.]+) mm²$""")
    private val MIN_REINFORCEMENT = Regex("""^Minimum reinforcement applied per (.+) — ρ_min = max\(0\.25√f'c/fy, 1\.4/fy\)$""")
    private val ADV_MIN_ROW = Regex("""Minimum reinforcement applied: ρ_min = ([0-9.]+)% of b d, As,min = ([0-9]+) mm²""")
    private val AS_MIN_ROW = Regex("""Minimum reinforcement applied: As,min = ρ_min b d = ([0-9.]+)% × [0-9]+ × [0-9]+ = ([0-9]+) mm²""")

    private val CITATION = Regex("""^(ECP 203|ACI 318|SBC 304|ECP 205).*(Section|Sec\.|Chapter)\s[\d.\-]+.*""")
    private val REVIEW_ROW = Regex("""^(.+): ([\d.]+) (\S+); limit ([\d.]+)\. (.+) \[(.+)\]$""")
    private val OVER_SINGLE = Regex("""^Section is over the single-reinforcement limit \(K=([\d.]+) > K_max=([\d.]+).*""")
    private val EFFECTIVE_DEPTH = Regex("""^Effective depth reduced from (\d+) to (\d+) mm because the bars need (\d+) rows.*""")
    private val QCU_UNCRACKED = Regex("""^q_cu\(uncracked\) = ([\d.]+) MPa.*""")
    private val QCU_CRACKED = Regex("""^q_cu\(cracked\) = ([\d.]+) MPa.*""")
    private val RHO_OVER = Regex("""^ρ = ([\d.]+) > 4% - section too small$""")
    private val PROVIDED_BELOW_MIN = Regex("""^Provided As \((\d+) mm²\) < As min \((\d+) mm²\) - using min$""")
    private val STIRRUP_BELOW_75 = Regex("""^Required stirrup spacing .* even with Ø12 \((\d+) legs\): increase the section$""")
    private val ONE_ROW = Regex("""^(\d+) dia (\d+): one row of (\d+) \((\d+) fit per row at (\d+) mm clear\)$""")
    private val MULTI_ROW = Regex("""^(\d+) dia (\d+): ([\d +]+) \((\d+) fit per row at (\d+) mm clear\)$""")
    private val BAR_DIA = Regex("""^Bar dia (\d+) mm is not in.*$""")
    private val MIN_PER_ROW = Regex("""^At least (\d+) bars are required in a row.*$""")
    private val TOO_MANY_ROWS = Regex("""^(\d+) bars of dia (\d+) mm need (\d+) rows at (\d+) per row; at most (\d+) rows.*$""")
    private val UPPER_ROW = Regex("""^The upper row would hold (\d+) bar; at least (\d+) per row.*$""")
    private val SBC_WIDTH = Regex("""^SBC 304\S* 18\.6\.2\.1\(b\): beam width (\d+)mm against the limit (\d+)mm \(lesser of 0\.3h = (\d+)mm and \d+mm\): (satisfied|below the limit).*$""")
    private val SBC_RHO_MIN = Regex("""^SBC 304\S* 18\.6\.3\.1 with 9\.6\.1\.2: seismic rho minimum = .* = ([\d.]+); provided rho = ([\d.]+).*$""")
    private val SBC_RHO_MAX = Regex("""^SBC 304\S* 18\.6\.3\.1: rho maximum = ([\d.]+); provided rho = ([\d.]+).*$""")
    private val SBC_RHO_BELOW = Regex("""^SBC 304\S* 18\.6\.3\.1: ρ_actual=([\d.]+) < ρ_min=([\d.]+).*$""")
    private val SBC_RHO_ABOVE = Regex("""^SBC 304\S* 18\.6\.3\.1: ρ_actual=([\d.]+) > ρ_max=([\d.]+).*$""")
    private val SBC_PHI = Regex("""^SBC 304\S* §21\.2\.2 / Table 21\.2\.2: φ = ([\d.]+).*$""")
    private val SBC_FC = Regex("""^f'c = 0\.8 × fcu = ([\d.]+) MPa$""")
    private val SBC_VC = Regex("""^SBC 304\S* 22\.5\.6\.1: Vc = ([\d.]+) kN, φVc = ([\d.]+) kN$""")
    private val SBC_AV = Regex("""^SBC 304\S* 22\.5\.3\.2: Av ([\d.]+) >= Av,min ([\d.]+) mm²/m.*$""")
    private val SBC_FY_CAP = Regex("""^fy (\d+) MPa exceeds 420 MPa: the shear design used 420 MPa for the stirrups \(SBC.*$""")
    private val ACI_PHI = Regex("""^φ = ([\d.]+) for tension-controlled sections$""")
    private val ACI_FY_CAP = Regex("""^fy (\d+) MPa exceeds 420 MPa: the shear design used 420 MPa for the stirrups \(ACI.*$""")
    private val ACI_VC = Regex("""^Vc = ([\d.]+) kN, φVc = ([\d.]+) kN$""")

    // ── SBC 304 advanced beam: the fixed lines, and the two vocabularies its notes carry ──
    // A line that is fixed text is translated whole. The two maps are the engine's own value sets (BeamType's
    // display names, LoadCombination's descriptions), so a value the map does not hold returns the English line
    // rather than an Arabic label with an English value under it.
    private val SBCA_EXACT: Map<String, String> = mapOf(
        "SBC 304 §24.2: Deflection Control" to "SBC 304 §24.2: ضبط الانحراف",
        "SBC 304 24.3.2, Table 24.3.2: crack control by spacing of the bonded reinforcement closest to the tension face" to
            "SBC 304 24.3.2 وجدول 24.3.2: ضبط الشروخ بتباعد حديد التسليح الملاصق لوجه الشد",
        "T-Beam Design: SBC 304 §6.3.2.1" to "تصميم كمرة T: SBC 304 §6.3.2.1",
        "SBC 304 18.6: seismic provisions for beams of special moment frames" to
            "SBC 304 18.6: الاشتراطات الزلزالية لكمرات الإطارات الخاصة",
        "SBC 304 18.6.3.1: Compression reinforcement required at plastic hinge zones" to
            "SBC 304 18.6.3.1: يلزم حديد ضغط عند مناطق المفاصل اللدنة",
        "SBC 304 18.6.4: Seismic Confinement Zone - Seismic Stirrup Design" to
            "SBC 304 18.6.4: منطقة الحبس الزلزالي — تصميم الكانات الزلزالية",
        "Hooks: 135° bend with the extension projecting into the member interior" to
            "الخطافات: انحناء 135° والامتداد داخل العضو"
    )
    private val SBCA_COMBINATIONS: Map<String, String> = mapOf(
        "Dead Load Only (1.4D / 1.2D)" to "حمل ميت فقط (1.4D / 1.2D)",
        "Dead + Live Load (1.4D+1.6L / 1.2D+1.6L)" to "حمل ميت + حمل حي (1.4D+1.6L / 1.2D+1.6L)",
        "Dead + Live + Wind" to "ميت + حي + رياح",
        "Dead + Live + Earthquake" to "ميت + حي + زلزال",
        "Dead + Earthquake" to "ميت + زلزال"
    )
    private val SBCA_BEAM_TYPES: Map<String, String> = mapOf(
        "Simply Supported Beam" to "كمرة بسيطة الارتكاز",
        "Fixed Beam" to "كمرة ثابتة الطرفين",
        "Continuous Beam" to "كمرة مستمرة",
        "Cantilever Beam" to "كمرة كابولية",
        "Multi-Support Beam" to "كمرة متعددة الدعامات",
        "Haunched Beam" to "كمرة متغيّرة العمق",
        "Vierendeel Beam" to "كمرة فيرنديل"
    )

    private val SBCA_FC_LONG = Regex("""^fc' = 0\.8 × fcu = 0\.8 × ([\d.]+) = ([\d.]+) MPa \(SBC 304 cube-to-cylinder\)$""")
    private val SBCA_FC = Regex("""^fc' = 0\.8 × fcu = ([\d.]+) MPa \(SBC 304 cube-to-cylinder\)$""")
    private val SBCA_WU_FACTORS = Regex("""^SBC 304 §5\.3: Wu = ([\d.]+)\(D \+ L\) = ([\d.]+)×\(([\d.]+) \+ ([\d.]+)\) = ([\d.]+) kN/m\. ([\d.]+) is the average of the dead and live factors Table 5\.3\.1 gives, 1\.4 and 1\.7: exact where dead equals live, over when dead dominates and short when live does\.$""")
    private val SBCA_WU = Regex("""^SBC 304 §5\.3: Wu = ([\d.]+) kN/m$""")
    private val SBCA_MOMENT_SHEAR = Regex("""^Max Moment: ([\d.]+) kN\.m, Max Shear: ([\d.]+) kN$""")
    private val SBCA_MOMENT = Regex("""^Max Moment: ([\d.]+) kN\.m$""")
    private val SBCA_SHEAR = Regex("""^Max Shear: ([\d.]+) kN$""")
    private val SBCA_COVER_EXPOSED = Regex("""^Concrete cover: (\d+)mm \(SBC 304 §20\.6\.1\.3\.1 - exposed to weather, Dia 18 to Dia 50\)$""")
    private val SBCA_COVER_SHELTERED = Regex("""^Concrete cover: (\d+)mm \(SBC 304 §20\.6\.1\.3\.1 - not exposed to weather\)$""")
    private val SBCA_T_SECTION = Regex("""^T-Section: bf=(\d+)mm, hf=(\d+)mm, bw=(\d+)mm, d=(\d+)mm$""")
    private val SBCA_T_SECTION_AS = Regex("""^T-section As_req=([\d.]+)mm², As_prov=([\d.]+)mm²$""")
    private val SBCA_NA_FLANGE = Regex("""^SBC 304 §6\.3\.2\.1: Neutral axis within flange \(a=([\d.]+)mm ≤ hf=([\d.]+)mm\)$""")
    private val SBCA_NA_WEB = Regex("""^SBC 304 §6\.3\.2\.1: Neutral axis in web \(a=([\d.]+)mm > hf=([\d.]+)mm\) - T-beam analysis required$""")
    private val SBCA_BARS_ROWS = Regex("""^Bars need (\d+) rows: d reduced by ([\d.]+) mm to the steel centroid and the design repeated with it$""")
    private val SBCA_MIN_HORIZ = Regex("""^SBC 304 9\.9\.3\.1\(b\): Min horizontal reinf = ([\d.]+) mm²/m per face$""")
    private val SBCA_MIN_VERT = Regex("""^SBC 304 9\.9\.3\.1\(a\): Min vertical reinf = ([\d.]+) mm²/m per face$""")
    private val SBCA_DEEP_SHEAR = Regex("""^SBC 304 9\.9\.2\.1: Vu = ([\d.]+) kN against φ0\.83√f'c bw d = ([\d.]+) kN$""")
    private val SBCA_DEEP_MAIN = Regex("""^Deep beam main: (\d+)Ø(\d+)$""")
    private val SBCA_STRUT_ANGLE = Regex("""^SBC 304 §9\.9\.1\.3: Strut angle θ = ([\d.]+)° \(atan\(2d/Ln\)\)$""")
    private val SBCA_VERTICAL = Regex("""^Vertical: Ø(\d+) @ (\d+)mm c/c$""")
    private val SBCA_HORIZONTAL = Regex("""^Horizontal: Ø(\d+) @ (\d+)mm c/c \(both faces\)$""")
    private val SBCA_HB = Regex("""^h/b = ([\d.]+) > 4: app guidance, no code limit cited$""")
    private val SBCA_LN_SHORT = Regex("""^SBC 304 18\.6\.2\.1\(a\): ln = ([\d.]+) mm is less than 4d = ([\d.]+) mm$""")
    private val SBCA_PROJECTION = Regex("""^SBC 304 18\.6\.2\.1\(c\): beam width projects ([\d.]+) mm each side beyond the column, limit min\(c2, 0\.75 c1\) = ([\d.]+) mm$""")
    private val SBCA_CONFINEMENT = Regex("""^Confinement zone length: 2h = (\d+)mm from support face$""")
    private val SBCA_SEISMIC_STIRRUP = Regex("""^Seismic stirrup: Ø(\d+) @ (\d+)mm c/c \(limit ([\d.]+)mm = least of d/4=([\d.]+) and ([^;]+); app cap 100 mm stands in for the 150 mm of 18\.6\.4\.4\(c\)\)$""")
    private val SBCA_SEISMIC_SPACING = Regex("""^Seismic spacing (\d+)mm < normal spacing (\d+)mm \(governed by seismic\)$""")
}
