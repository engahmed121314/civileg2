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
    fun note(english: String): String? {
        val text = english.trim()

        // ── Lines that carry nothing but a citation, or that state what the page does not do ──
        if (CITATION.matches(text)) return null
        if (text.contains("Printed, not checked")) return null
        if (text.startsWith("ECP 203 §")) return null
        if (text.startsWith("Economical: ") || text.startsWith("Safest: ")) return null
        if (text.startsWith("PRELIMINARY: ")) return note(text.removePrefix("PRELIMINARY: "))

        // ── A failed shear-review row, composed by the calculator as one line ──
        REVIEW_ROW.matchEntire(text)?.let { m ->
            return "${checkName(m.groupValues[1])}: ${m.groupValues[2]} ${m.groupValues[3]}؛ " +
                "الحد ${m.groupValues[4]} — ${redesign(m.groupValues[5])} [${m.groupValues[6]}]"
        }

        // ── Flexure, ECP 203-2025 ──
        OVER_SINGLE.matchEntire(text)?.let { m ->
            return "المقطع يتجاوز حد التسليح المفرد (K=${m.groupValues[1]} > K_max=${m.groupValues[2]} = Rmax/γc، " +
                "ECP 203-2025 جدول 4-1 ومعادلة 4-4). مطلوب حديد ضغط (معادلتا 4-6 و4-7)"
        }
        if (text.startsWith("Lever arm discriminant")) {
            return "مميز ذراع العزم ≤ 0 — يُستخدم z = 0.7d (ECP 203-2025 البند 4-2-1-2-4-د؛ مطلوب تسليح مزدوج)"
        }
        if (text.startsWith("Minimum reinforcement applied per ECP 203-2025")) {
            return "طُبِّق أقل حديد وفق ECP 203-2025 البند 4-2-1-2-4-ح فقرة 1 ومعادلة 4-9 (النسب على b×d)"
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
            return "الخرسانة وحدها تحمل القص عند المسند، فلا حاجة لتكسيح سيخ."
        }
        if (text.startsWith("The stirrups alone carry the shear at the spacing the design adopts")) {
            return "الكانات وحدها تحمل القص كاملاً بالتباعد المعتمد، فتكسيح سيخ لا تضيف سعة يحتاجها المقطع؛ فلا تُوضع تكسيح."
        }
        if (text.startsWith("Cantilever: the span is in hogging")) {
            return "بروز: البحر كله في منطقة عزم سالب، فلا يوجد عزم موجب يُحرَّر عنده سيخ سفلي؛ والحديد العلوي هو الذي يحمل عزم البروز."
        }
        if (text.startsWith("A moment or a shear entered by hand")) {
            return "أُدخل عزم أو قص يدوياً فاستُبدل مخطط العزوم الخاص بحالة الارتكاز، ولا يوجد مخطط توضع عليه التكسيح."
        }
        if (text.startsWith("Bend angle must be 30 to 90 degrees")) {
            return "زاوية التكسيح يجب أن تكون بين 30° و90°."
        }
        if (text.startsWith("No uniform load to place the bends against")) {
            return "لا يوجد حمل منتظم تُوضع عليه التكسيح."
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

        // ── Shear, ECP 203-2025 ──
        if (text.startsWith("Shear reinforcement at minimum per code")) {
            return "تسليح القص عند الحد الأدنى (ECP 203-2025 البند 4-2-2-1-6 ومعادلة 4-40)"
        }
        if (text.startsWith("WARNING: Shear stress exceeds maximum limit")) {
            return "تحذير: إجهاد القص يتجاوز الحد الأقصى — كبِّر المقطع أو زد مقاومة الخرسانة " +
                "(ECP 203-2025 معادلة 4-27 وجدول 4-3)"
        }
        if (text.startsWith("ECP 203 4-2-2-1-6(b): four branches where the web width is 400 mm or more")) {
            return "أربعة فروع للكانات: البند 4-2-2-1-6(ب) يطلبها عندما يساوي أو يزيد عرض جانب الكمرة عن 400 مم أو عندما يزيد العرض عن العمق، والمسافة بين الفروع لا تزيد عن 250 مم. عدد الفروع المستخدم هنا يتبع حد 250 مم، والزيادة فوق الأربعة التزام من التطبيق بذلك الحد لا رقم يطبعه البند. وحيث لا تُشترط الكانات، تُوزَّع الكانات ذات الخطافات الزلزالية على الطرفين بمسافة لا تزيد عن d/2 على طول الكمرة (18.6.4.6)"
        }
        if (text.startsWith("ECP 203 4-2-2-1-6(b): the overall depth was not supplied")) {
            return "البند 4-2-2-1-6(ب) يقارن عرض الكمرة بعمقها، ولم يكن العمق الكلي متوفراً في هذا المسار، فقُورن العرض بالعمق الفعال وهو أصغر من العمق الكلي: كمرة يقع عرضها بينهما تأخذ أربعة فروع من التطبيق وليس من نص البند"
        }
        if (text.startsWith("Shear stress exceeds maximum")) {
            return "إجهاد القص يتجاوز الحد الأقصى — كبِّر المقطع (ECP 203-2025 معادلة 4-27 وجدول 4-3)"
        }
        QCU_UNCRACKED.matchEntire(text)?.let { m ->
            return "q_cu (غير متشققة) = ${m.groupValues[1]} ميجاباسكال [ECP 203-2025 معادلة 4-29]"
        }
        QCU_CRACKED.matchEntire(text)?.let { m ->
            return "q_cu (متشققة) = ${m.groupValues[1]} ميجاباسكال [ECP 203-2025 معادلة 4-30]"
        }

        // ── Section limits that are the app's, said as the app's ──
        RHO_OVER.matchEntire(text)?.let { m ->
            return "نسبة التسليح ρ = ${m.groupValues[1]} > 4% — المقطع صغير (حد تطبيقي على نسبة التسليح، " +
                "وليس اشتراطاً من الكود)"
        }
        PROVIDED_BELOW_MIN.matchEntire(text)?.let { m ->
            return "الحديد الموفَّر As (${m.groupValues[1]} مم²) أقل من أقل حديد (${m.groupValues[2]} مم²) — " +
                "يُستخدم الحد الأدنى (ECP 203-2025 معادلة 4-9)"
        }
        MIN_REINFORCEMENT.matchEntire(text)?.let { m ->
            return "طُبِّق أقل حديد وفق ${m.groupValues[1]} — ρ_min = max(0.25√f'c/fy, 1.4/fy)"
        }
        if (text.startsWith("Minimum reinforcement applied per ")) return null
        if (text.startsWith("Empirical method - As min")) {
            return "أقل حديد بطريقة تقريبية: max(0.225√f'cu/fy, 1.1/fy)×b×d (ECP 203-2025 مع. 4-9) " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        if (text.startsWith("Doubly reinforced section - compression steel required")) {
            return "مقطع بتسليح مزدوج — مطلوب حديد ضغط (ECP 203-2025 البند 4-2-1-1 (د))"
        }
        if (text.startsWith("Doubly reinforced - compression steel needed (ACI)")) {
            return "مقطع بتسليح مزدوج — مطلوب حديد ضغط (ACI 318 — تصميم المقطع بالتوافق مع توزيع الانفعال)"
        }
        STIRRUP_BELOW_75.matchEntire(text)?.let { m ->
            return "تباعد الكانات المطلوب (بالحص أو بأقل نسبة كانتانات) أقل من 75 مم حتى مع Ø12 " +
                "(${m.groupValues[1]} فرع): كبِّر المقطع (حد تطبيقي على أقل تباعد، وليس اشتراطاً من الكود)"
        }

        // ── SBC 304 ──
        if (text.startsWith("SBC 304-CR-18 18.6.2.1(b): عرض الكمرة")) return text
        SBC_WIDTH.matchEntire(text)?.let { m ->
            val verdict = if (m.groupValues[4] == "satisfied") "مطابق" else "أقل من الحد"
            return "SBC 304-CR-18 البند 18.6.2.1(ب): عرض الكمرة ${m.groupValues[1]} مم مقابل الحد " +
                "${m.groupValues[2]} مم (الأقل من 0.3h = ${m.groupValues[3]} مم و250 مم): $verdict"
        }
        SBC_RHO_MIN.matchEntire(text)?.let { m ->
            return "SBC 304-CR-18 البند 18.6.3.1 مع 9.6.1.2: أقل نسبة تسليح زلزالية = max(0.25√f'c/fy, 1.4/fy) " +
                "= ${m.groupValues[1]}؛ الموفَّر ${m.groupValues[2]}"
        }
        SBC_RHO_MAX.matchEntire(text)?.let { m ->
            return "SBC 304-CR-18 البند 18.6.3.1: أقصى نسبة تسليح = ${m.groupValues[1]}؛ الموفَّر ${m.groupValues[2]}"
        }
        SBC_RHO_BELOW.matchEntire(text)?.let { m ->
            return "SBC 304-CR-18 البند 18.6.3.1: ρ الفعلي ${m.groupValues[1]} أقل من ρ_min ${m.groupValues[2]}"
        }
        SBC_RHO_ABOVE.matchEntire(text)?.let { m ->
            return "SBC 304-CR-18 البند 18.6.3.1: ρ الفعلي ${m.groupValues[1]} أكبر من ρ_max ${m.groupValues[2]}"
        }
        SBC_PHI.matchEntire(text)?.let { m ->
            return "SBC 304 §21.2.2 / جدول 21.2.2: φ = ${m.groupValues[1]} (مقطع محكوم بالشد، εt ≥ 0.005)"
        }
        SBC_FC.matchEntire(text)?.let { m ->
            return "f'c = 0.8 × fcu = ${m.groupValues[1]} ميجاباسكال " +
                "(تحويل تطبيقي من مقاومة المكعب إلى الأسطوانية، وليس اشتراطاً من الكود)"
        }
        SBC_VC.matchEntire(text)?.let { m ->
            return "SBC 304-CR-18 البند 22.5.6.1: Vc = ${m.groupValues[1]} كيلونيوتن، " +
                "φVc = ${m.groupValues[2]} كيلونيوتن"
        }
        SBC_AV.matchEntire(text)?.let { m ->
            return "SBC 304-CR-18 البند 22.5.3.2: Av ${m.groupValues[1]} ≥ Av,min ${m.groupValues[2]} مم²/م، " +
                "لذلك تُستخدم Vc كاملة (22.5.5.1)"
        }
        if (text.startsWith("SBC 304-CR-18 9.6.3.3: minimum shear reinforcement applied")) {
            return "طُبِّق أقل تسليح قص وفق SBC 304-CR-18 البند 9.6.3.3"
        }
        if (text.startsWith("SBC 304-CR-18 22.5.1.2: shear exceeds the section limit")) {
            return "SBC 304-CR-18 البند 22.5.1.2: القص يتجاوز حد المقطع — كبِّر المقطع أو fcu"
        }
        if (text.startsWith("SBC 304-CR-18 21.2.4.1:")) {
            return "SBC 304-CR-18 البند 21.2.4.1: لا يُطبَّق خفض φ إلى 0.60 حيث Vn أقل من القص الذي يُطوِّر Mn؛ " +
                "السعة المعروضة تفترض أن Vn عند ذلك القص أو أعلى، وحيث لا يكون كذلك يكون تسليح القص المطلوب أقل من اللازم بما يصل إلى الربع"
        }
        SBC_FY_CAP.matchEntire(text)?.let { m ->
            return "fy = ${m.groupValues[1]} ميجاباسكال يتجاوز 420 ميجاباسكال: استُخدم 420 للكانات " +
                "(SBC 304-CR-18 البند 22.5.3.3)"
        }
        if (text.startsWith("Axial compression with no gross area supplied")) {
            return "حمل محوري ضغط دون مساحة إجمالية: لم تُطبَّق زيادة Vc في البند 22.5.6.1"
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

        // ── The three lines the widened scan found in the assembled warnings ──
        if (text == "Deflection exceeds allowable limit") return "الترخيم يتجاوز الحد المسموح"
        if (text.startsWith("Crack width exceeds ")) {
            return "عرض الشرخ يتجاوز " + text.removePrefix("Crack width exceeds ")
        }
        if (text.startsWith("Development and lap lengths are code-formula lengths only")) {
            // A statement of what the page does not do, in the same class as the "Printed, not checked" lines:
            // not shown, by the rule at the top of this file.
            return null
        }

        // ── The doubly reinforced working values ──
        // These lines are numbers, not prose. The symbol is what the reader matches against the code and the
        // unit is what he reads the number in, so only the label is Arabic and the symbol and unit stay as the
        // engine wrote them.
        VAL_LINE.matchEntire(text)?.let { m ->
            val label = when (m.groupValues[1]) {
                "K" -> "قيمة K"
                "K_bal" -> "قيمة K_bal"
                "Rn" -> "قيمة Rn"
                "Rn_bal" -> "قيمة Rn_bal"
                "Rn_excess" -> "قيمة Rn الزائد"
                "Mu_balanced" -> "قيمة Mu المتوازن"
                "Mu_excess" -> "قيمة Mu الزائد"
                "ρ_bal" -> "قيمة ρ_bal"
                "β₁" -> "قيمة β₁"
                "c" -> "عمق المحور المتعادل c"
                "fs'" -> "إجهاد حديد الضغط fs′"
                "As (balanced)" -> "As المتوازن"
                "As₁ (balanced)" -> "As₁ المتوازن"
                "As (excess)" -> "As الزائد"
                "As₂ (excess)" -> "As₂ الزائد"
                "As (total)" -> "As الكلي"
                "As' (compression)" -> "As′ (حديد الضغط)"
                else -> m.groupValues[1]
            }
            return "$label = ${m.groupValues[2]}"
        }
        if (text.startsWith("Neutral axis depth c = ")) {
            return "عمق المحور المتعادل c = " + text.removePrefix("Neutral axis depth c = ")
        }
        if (text == "K \u2264 K_bal \u2192 Singly reinforced section is sufficient" ||
            text == "Rn \u2264 Rn_bal \u2192 Singly reinforced section is sufficient"
        ) {
            return text.substringBefore(" \u2192") + " \u2190 المقطع يكفيه التسليح المفرد"
        }
        if (text == "K > K_bal \u2192 Compression steel required" ||
            text == "Rn > Rn_bal \u2192 Compression steel required"
        ) {
            return text.substringBefore(" \u2192") + " \u2190 مطلوب حديد ضغط"
        }
        if (text == "Increase section depth or reduce d'") return "زد عمق المقطع أو قلّل d′"
        if (text.startsWith("WARNING: d - d' = ")) {
            return "تحذير: " + text.removePrefix("WARNING: ").replace(" is too small!", " صغيرة جدًا")
        }
        SECTION_TOO_SMALL.matchEntire(text)?.let { m ->
            return "المقطع صغير جدًا وليس تصميمًا: إجهاد حديد الضغط ${m.groupValues[1]} MPa أقل من نصف " +
                "${m.groupValues[2]} MPa عند c = ${m.groupValues[3]} mm (d′ = ${m.groupValues[4]} mm). " +
                "زد عمق المقطع أو قلّل d′."
        }
        UTILIZATION.matchEntire(text)?.let { m ->
            return "الاستغلال المعروض: Mu مقابل قدرة المقطع بدون حديد ضغط = " +
                "${m.groupValues[1]} / ${m.groupValues[2]} kN.m"
        }
        if (text.startsWith("f'c = 0.8 \u00D7 fcu = ")) {
            return text.replace(
                "(app conversion to f'c; SBC 304 designs on f'c)",
                "(تحويل التطبيق إلى f'c؛ SBC 304 يصمم على f'c)"
            )
        }
        if (text == "Design per ECP 203" || text == "Design per ACI 318" || text == "Design per SBC 304") {
            // A basis statement rather than a note, kept visible: the card says which code the design followed.
            return "التصميم وفق " + text.removePrefix("Design per ")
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
            bent.reference.startsWith("ECP") -> "ECP 203-2025 البنود 4-2-2-1-6 و4-2-5-3 ومعادلات 4-35 إلى 4-38"
            bent.reference.startsWith("SBC") -> "SBC 304-CR-2018 البنود 22.5.10.6 و9.7.6.2 و9.7.3.8.1"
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
            "التباعد بين مواضع التكسيح لا يزيد على d (البند 4-2-2-1-6)، والحد المستخدم $limit مم$used؛ " +
            "المواضع وقيمة القص من $clauses؛ والطرف الذي يأخذ التكسيح ($ends) اختيار التطبيق."
    }

    /** The safety-check row names the result card prints. */
    fun checkName(english: String): String = when (english.trim()) {
        "Flexure - Top" -> "العزم — علوي"
        "Flexure - Bottom" -> "العزم — سفلي"
        "Shear Capacity" -> "سعة القص"
        "Deflection Check" -> "فحص الترخيم"
        "Crack Width" -> "فحص اتساع الشرخ"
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
        "ECP203-2020" -> "ECP 203 (جدول 4-1 ومعادلات القص 4-27 إلى 4-40)"
        "ACI318M-14" -> "ACI 318M-14 (الفصل 22)"
        "SBC304-CR-2018" -> "SBC 304-CR-2018 (الفصل 22)"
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

    private val MIN_REINFORCEMENT = Regex("""^Minimum reinforcement applied per (.+) — ρ_min = max\(0\.25√f'c/fy, 1\.4/fy\)$""")
    private val CITATION = Regex("""^(ECP 203|ACI 318|SBC 304|ECP 205).*(Section|Sec\.|Chapter)\s[\d.\-]+.*""")
    private val REVIEW_ROW = Regex("""^(.+): ([\d.]+) (\S+); limit ([\d.]+)\. (.+) \[(.+)\]$""")
    private val VAL_LINE = Regex("""^(K|K_bal|Rn|Rn_bal|Rn_excess|Mu_balanced|Mu_excess|ρ_bal|β₁|c|fs'|As \(balanced\)|As \(excess\)|As₁ \(balanced\)|As₂ \(excess\)|As \(total\)|As' \(compression\)) = (.+)$""")

    private val SECTION_TOO_SMALL = Regex(
        """^Section too small, not a design: compression steel stress ([\d.]+) MPa is under half of """ +
            """([\d.]+) MPa at c = ([\d.]+) mm \(d' = ([\d.]+) mm\)\. Make the section deeper or d' smaller\.$"""
    )

    private val UTILIZATION = Regex(
        """^Utilization shown is Mu against the capacity of the section without compression steel: """ +
            """([\d.]+) / ([\d.]+) kN\.m$"""
    )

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
    private val SBC_WIDTH = Regex("""^SBC 304-CR-18 18\.6\.2\.1\(b\): beam width (\d+)mm against the limit (\d+)mm \(lesser of 0\.3h = (\d+)mm and \d+mm\): (satisfied|below the limit).*$""")
    private val SBC_RHO_MIN = Regex("""^SBC 304-CR-18 18\.6\.3\.1 with 9\.6\.1\.2: seismic rho minimum = .* = ([\d.]+); provided rho = ([\d.]+).*$""")
    private val SBC_RHO_MAX = Regex("""^SBC 304-CR-18 18\.6\.3\.1: rho maximum = ([\d.]+); provided rho = ([\d.]+).*$""")
    private val SBC_RHO_BELOW = Regex("""^SBC 304-CR-18 18\.6\.3\.1: ρ_actual=([\d.]+) < ρ_min=([\d.]+).*$""")
    private val SBC_RHO_ABOVE = Regex("""^SBC 304-CR-18 18\.6\.3\.1: ρ_actual=([\d.]+) > ρ_max=([\d.]+).*$""")
    private val SBC_PHI = Regex("""^SBC 304 §21\.2\.2 / Table 21\.2\.2: φ = ([\d.]+).*$""")
    private val SBC_FC = Regex("""^f'c = 0\.8 × fcu = ([\d.]+) MPa$""")
    private val SBC_VC = Regex("""^SBC 304-CR-18 22\.5\.6\.1: Vc = ([\d.]+) kN, φVc = ([\d.]+) kN$""")
    private val SBC_AV = Regex("""^SBC 304-CR-18 22\.5\.3\.2: Av ([\d.]+) >= Av,min ([\d.]+) mm²/m.*$""")
    private val SBC_FY_CAP = Regex("""^fy (\d+) MPa exceeds 420 MPa: the shear design used 420 MPa for the stirrups \(SBC.*$""")
    private val ACI_PHI = Regex("""^φ = ([\d.]+) for tension-controlled sections$""")
    private val ACI_FY_CAP = Regex("""^fy (\d+) MPa exceeds 420 MPa: the shear design used 420 MPa for the stirrups \(ACI.*$""")
    private val ACI_VC = Regex("""^Vc = ([\d.]+) kN, φVc = ([\d.]+) kN$""")
}
