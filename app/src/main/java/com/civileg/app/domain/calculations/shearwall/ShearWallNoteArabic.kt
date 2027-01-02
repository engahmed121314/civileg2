package com.civileg.app.domain.calculations.shearwall

/**
 * The shear wall page shows Arabic, so an engine note that nobody has worded yet must not reach it.
 *
 * The wording lives here, next to the engines rather than inside them, because the same engines feed the
 * English PDF and the sheets. That separation has one failure mode: a note added to an engine later would
 * print in English and nobody would notice until a user did. ShearWallNoteArabicCoverageTest closes it by
 * reading the engine sources and requiring every note, check name and unassessed reason to be worded here.
 *
 * A note keeps every number it carries: the rules capture the values the engine formatted and put them back
 * into the Arabic sentence unchanged. A line that is nothing but a citation is not shown at all, because a
 * bare clause number on the page says nothing the reader can use, and a line that says its clause was not
 * verified has no business on a result the user reads as finished.
 */
object ShearWallNoteArabic {

    /** Lines that are not shown: citation-only headers and the old "clause not verified" placeholders. */
    private val HIDDEN = listOf(
        Regex("""^(ECP 203|ACI 318|SBC 304|ECP 205).*\(clause not verified\)$"""),
        Regex("""^Code:.*$""")
    )

    private class Rule(val re: Regex, val ar: (MatchResult) -> String)

    private fun rule(pattern: String, ar: (MatchResult) -> String) = Rule(Regex(pattern), ar)

    private val RULES: List<Rule> = listOf(

        rule("""^The axial load entered is the value the 6-8-3-5 \(c\) test is made against: check the wall with its maximum axial compression under the earthquake combination\.$""") {
            "الحمل المحوري المُدخل هو القيمة التي يُجرى عليها اختبار البند \u200e6-8-3-5 (c)\u200e: افحص الحائط بأقصى ضغط محوري تحت تركيبة الزلزال."
        },
        // ── lines that both ECP and SBC build the same way ──────────────────────────────
        rule("""^Lw = (\S+) mm, bw = (\S+) mm, Hw = (\S+) mm \((\d+) stories\)$""") {
            "Lw = ${it.groupValues[1]} مم، bw = ${it.groupValues[2]} مم، Hw = ${it.groupValues[3]} مم (${it.groupValues[4]} أدوار)"
        },
        rule("""^(Vertical|Horizontal): (\d+)Φ(\d+) @ (\d+) mm( c/c)? \(As = (\S+?)( mm²)?, req = (\S+) mm²\)$""") {
            val which = if (it.groupValues[1] == "Vertical") "رأسي" else "أفقي"
            val spaced = if (it.groupValues[5].isNotEmpty()) " @ ${it.groupValues[4]} مم" else ""
            val bars = "${it.groupValues[2]}Φ${it.groupValues[3]}$spaced"
            "$which: $bars (As = ${it.groupValues[6]} مم²، المطلوب = ${it.groupValues[8]} مم²)"
        },
        rule("""^Flexure \(SBC 304 22\.2/22\.4, 21\.2\.2\): c = (\S+) mm, a = beta1 c = (\S+) mm, phi = (\S+), phi Mn = (\S+) kN\.m \(Mu = (\S+)\), phi Pn,max = 0\.65 x 0\.80 Po = (\S+) kN\.( Entered strength used as f'c\.)?$""") {
            val strength = if (it.groupValues[7].isNotEmpty()) " والمقاومة المُدخلة مستخدمة كـ f'c." else ""
            "الانحناء (SBC 304 22.2/22.4، 21.2.2): c = ${it.groupValues[1]} مم، a = beta1 c = ${it.groupValues[2]} مم، " +
                "phi = ${it.groupValues[3]}، phi Mn = ${it.groupValues[4]} ك.ن.م (Mu = ${it.groupValues[5]})، " +
                "phi Pn,max = 0.65 × 0.80 Po = ${it.groupValues[6]} ك.ن.$strength"
        },
        // The three lines the ACI wall page gained when it stopped reporting a flexural capacity it cannot defend,
        // and when a wall the shared layout declines took the code minimum. Each is matched on its opening words and
        // worded whole, because the tail is a sentence rather than a value: a rule that tried to capture the sentence
        // would print English inside Arabic.
        rule("""^Axial \(SBC 304 22\.4\.2\.1\):.*$""") {
            "المحوري (SBC 304 بند 22.4.2.1): phi Pn,max = 0.65 × 0.80 Po، وPo من المساحة الكلية والتسليح الموفَّر. " +
                "قدرة الانحناء غير مُبلَّغ عنها في هذه الصفحة، وسبب ذلك مذكور في قائمة ما لم يُحسب."
        },
        rule("""^Flexure \(ACI 318\):.*$""") {
            "الانحناء (ACI 318): لا يوجد في التطبيق نموذج انحناء لحائط قص بمواصفات ACI. تسليح الشد الانحنائي توزيع " +
                "على طول الحائط، والمقطع الوحيد الذي يستطيع هذا المحرك تكوينه يقع عند d = 0.8 Lw، وهو عمق بند 11.5.4.2 " +
                "للقص في المستوى وليس عمقاً انحنائياً، فلا تُطبع Mu/phiMn ولا phiMn. البند مذكور هنا بلا رقم."
        },
        rule("""^Vertical reinforcement \(ACI 318 18\.10\.2\.1.*$""") {
            "التسليح الرأسي (ACI 318 بند 18.10.2.1، وبند 11.6.2.1 مع 11.7.2.1 للحائط العادي): الأسياخ هي الحد الأدنى " +
                "الذي يشترطه الكود، rho_v لا تقل عن 0.0025 والتباعد لا يزيد عن الأقل من lw/3 و3h و450 مم. اختيارها من " +
                "الحمل يحتاج نموذج الانحناء الذي لا تحتويه هذه الصفحة."
        },
        rule("""^Flexure and axial: (.+)$""") { m ->
            "الانحناء والمحوري: " + flexureReason(m.groupValues[1])
        },

        // ── ECP ─────────────────────────────────────────────────────────────────────────
        rule("""^ECP 203(-\d{4})? §6-8: Shear Wall Design$""") { "ECP 203 بند \u200e6-8\u200e: تصميم حوائط القص" },
        rule("""^Wall Type: (.+)$""") { "نوع الحائط: " + wallType(it.groupValues[1]) },
        rule("""^γc = (\S+), γs = (\S+)$""") { "γc = ${it.groupValues[1]}، γs = ${it.groupValues[2]}" },
        rule("""^Flange: (\S+) × (\S+) mm, effective bw = (\S+) mm$""") {
            "شفة: ${it.groupValues[1]} × ${it.groupValues[2]} مم، العرض الفعال bw = ${it.groupValues[3]} مم"
        },
        rule("""^Neutral axis c = (\S+) mm at Pu = (\S+) kN, a = 0\.8c = (\S+) mm, Mn = (\S+) kN\.m \(Mu = (\S+) kN\.m\)$""") {
            "محور التعادل c = ${it.groupValues[1]} مم عند Pu = ${it.groupValues[2]} ك.ن، a = 0.8c = ${it.groupValues[3]} مم، " +
                "Mn = ${it.groupValues[4]} ك.ن.م (Mu = ${it.groupValues[5]} ك.ن.م)"
        },
        rule("""^Boundary element: (.+?)( \(ACI 18\.10\.6\))?$""") {
            "عنصر حدي: " + boundaryElement(it.groupValues[1])
        },
        rule("""^\s*BE( rebar)?: (\d+)Φ(\d+) @ (\d+) mm$""") {
            "تسليح العنصر الحدي: ${it.groupValues[2]}Φ${it.groupValues[3]} @ ${it.groupValues[4]} مم"
        },
        rule("""^Wall shear \(ECP 203 Eq 6-65\), critical zone: qu = 1\.25 Q/\(bw d\) = (\S+) N/mm2; concrete term 0\.9 ac sqrt\(fcu/gc\) = (\S+) \(ac = (\S+), hw/Lw = (\S+)(.*?)\); mu_st = (\S+); qumax = (\S+) N/mm2\. Vu entered is taken as the shear from earthquake loads\.(, Pu >= 0\.05 fcu Ac: concrete term neglected, 6-8-3-5 c)?$""") {
            val neglected = if (it.groupValues[5].contains("neglected") || it.groupValues[8].isNotEmpty()) {
                "، Pu ≥ 0.05 fcu Ac: أُهمل حد الخرسانة طبقاً للبند \u200e6-8-3-5\u200e ج"
            } else ""
            "قص الحائط (ECP 203 معادلة \u200e6-65\u200e)، المنطقة الحرجة: qu = 1.25 Q/(bw d) = ${it.groupValues[1]} نيوتن/مم²؛ " +
                "حد الخرسانة 0.9 ac √(fcu/gc) = ${it.groupValues[2]} (ac = ${it.groupValues[3]}، hw/Lw = ${it.groupValues[4]}$neglected)؛ " +
                "mu_st = ${it.groupValues[6]}؛ qumax = ${it.groupValues[7]} نيوتن/مم². القص المُدخل Vu مأخوذ كقص ناتج عن أحمال الزلازل."
        },
        rule("""^6-5-2-2-1 also sets a floor of 0\.50 % of the concrete area required by design \(Ac,req\); this page does not compute Ac,req, so that floor is not applied here\.$""") {
            "البند \u200e6-5-2-2-1\u200e يضع كذلك حداً أدنى 0.50 % من مساحة الخرسانة المطلوبة بالتصميم (Ac,req)؛ " +
                "وهذه الصفحة لا تحسب Ac,req، فلا يُطبق ذلك الحد هنا."
        },
        rule("""^Vertical steel minimum \(Table 6-14\): fy = (\S+) MPa takes the 240 column, (\S+) % tension-side steel in bending$""") {
            "الحد الأدنى للتسليح الرأسي (جدول \u200e6-14\u200e): fy = ${it.groupValues[1]} ميجاباسكال يأخذ عمود 240، " +
                "بنسبة ${it.groupValues[2]} % تسليحاً على جانب الشد في الانحناء"
        },
        rule("""^Horizontal steel minimum \(6-5-2-2-2\): fyv = (\S+) MPa takes the 240 column, (\S+) % of the section$""") {
            "الحد الأدنى للتسليح الأفقي (\u200e6-5-2-2-2\u200e): fyv = ${it.groupValues[1]} ميجاباسكال يأخذ عمود 240، " +
                "بنسبة ${it.groupValues[2]} % من المقطع"
        },
        rule("""^Table 6-14 row: section wholly in compression \(c >= Lw\), minimum 0\.40 % of the section, total of both faces\.$""") {
            "صف جدول \u200e6-14\u200e: المقطع في ضغط كامل (c ≥ Lw)، الحد الأدنى 0.40 % من المقطع مجموع الوجهين."
        },
        rule("""^Table 6-14 row: bending \(c = (\S+) mm < Lw\), tension-side steel not less than (\S+) % of the section and the total not less than 0\.40 %\.$""") {
            "صف جدول \u200e6-14\u200e: انحناء (c = ${it.groupValues[1]} مم < Lw)، تسليح جانب الشد لا يقل عن ${it.groupValues[2]} % من المقطع " +
                "والمجموع لا يقل عن 0.40 %."
        },
        rule("""^Table 6-14 prints (\S+) % at fcu (\d+) and (\S+) % at fcu (\d+) and nothing between them: the ratio used here is interpolated linearly between the two printed columns, which is this app's choice and not a value the table states\.$""") {
            // The point of the note is that the number is this app's and not the table's, so the Arabic says that and
            // no more: the two printed columns, the gap between them, the line drawn through it, and whose choice it is.
            "جدول \u200e6-14\u200e يطبع ${it.groupValues[1]} % عند fcu ${it.groupValues[2]} و${it.groupValues[3]} % عند fcu ${it.groupValues[4]} ولا شيء بينهما: النسبة المستخدمة هنا محسوبة بالاستيفاء الخطي بين العمودين المطبوعين، وهذا اختيار هذا التطبيق وليس قيمة يذكرها الجدول."
        },
        rule("""^Table 6-14: the stress state of a flanged wall is not derived.*$""") {
            "جدول \u200e6-14\u200e: حالة الإجهاد لحائط بشفة غير مُستنتجة (انحناء المقطع المشفَّف غير ممثل في هذه الصفحة)، " +
                "فلا تُفحص نسبة جانب الشد في صف الانحناء؛ والمجموع 0.40 % ينطبق في الصفين الممكنين وهو مفحوص أعلاه."
        },
        rule("""^Table 6-14: no flexure state is established \(the axial load is above the force at a = Lw = (\S+) kN, so the block model has no equilibrium depth\), and no state row is selected\. The total 0\.40 % row above still holds\.$""") {
            "جدول \u200e6-14\u200e: لم تُثبت حالة انحناء (الحمل المحوري أعلى من القوة عند a = Lw = ${it.groupValues[1]} ك.ن، " +
                "فلا يوجد عمق تعادل لنموذج الكتلة المستطيلة)، ولم يُختَر أي صف حالة. ويظل صف المجموع 0.40 % أعلاه قائماً."
        },
        rule("""^Cross ties \((.+)\): (\S+) % of the section is distributed vertical steel, above the 1\.00 % beyond which the clause requires closed cross ties; they are required for this wall and this page does not schedule them$""") {
            "الكانات المتقاطعة (${it.groupValues[1]}): ${it.groupValues[2]} % من المقطع تسليح رأسي موزع، وهو أعلى من 1.00 % التي تلزم عند تجاوزها كانتات متقاطعة مغلقة؛ " +
                "فهي مطلوبة لهذا الحائط ولا تُرتبها هذه الصفحة"
        },
        rule("""^Cross ties \((.+)\): the section is wholly in compression \(c = (\S+) mm >= Lw = (\S+) mm\), where the clause requires closed cross ties, and (\S+) % of the section is distributed vertical steel; they are required for this wall and this page does not schedule them$""") {
            "الكانات المتقاطعة (${it.groupValues[1]}): المقطع في ضغط كامل (c = ${it.groupValues[2]} مم ≥ Lw = ${it.groupValues[3]} مم)، " +
                "حيث تلزم كانتات متقاطعة مغلقة، والتسليح الرأسي الموزع ${it.groupValues[4]} % من المقطع؛ فهي مطلوبة لهذا الحائط ولا تُرتبها هذه الصفحة"
        },
        rule("""^Cross ties \((.+)\): (\S+) % of the section is distributed vertical steel, not above the 1\.00 % beyond which the clause requires closed cross ties, and the neutral axis c = (\S+) mm is inside Lw = (\S+) mm, so the section is not wholly in compression; no cross ties are required for this wall, and this page does not schedule them$""") {
            "الكانات المتقاطعة (${it.groupValues[1]}): ${it.groupValues[2]} % من المقطع تسليح رأسي موزع، وهو ليس أعلى من 1.00 % التي تلزم عند تجاوزها كانتات متقاطعة مغلقة، " +
                "ومحور التعادل c = ${it.groupValues[3]} مم داخل Lw = ${it.groupValues[4]} مم، فالمقطع ليس في ضغط كامل؛ " +
                "فلا كانتات متقاطعة مطلوبة لهذا الحائط، ولا تُرتبها هذه الصفحة"
        },
        rule("""^Cross ties \((.+)\): (\S+) % of the section is distributed vertical steel, not above the 1\.00 % beyond which the clause requires closed cross ties; no cross ties are required for this wall, and this page does not schedule them$""") {
            "الكانات المتقاطعة (${it.groupValues[1]}): ${it.groupValues[2]} % من المقطع تسليح رأسي موزع، وهو ليس أعلى من 1.00 % التي تلزم عند تجاوزها كانتات متقاطعة مغلقة؛ " +
                "فلا كانتات متقاطعة مطلوبة لهذا الحائط، ولا تُرتبها هذه الصفحة"
        },
        rule("""^Cross ties \((.+)\): required where the whole section is in compression \(c >= Lw\); flexure did not run, so that state is not established; this page does not schedule cross ties$""") {
            "الكانات المتقاطعة (${it.groupValues[1]}): مطلوبة حيث يكون المقطع في ضغط كامل (c ≥ Lw)؛ " +
                "والانحناء لم يُشغَّل، فلا تُثبت تلك الحالة؛ وهذه الصفحة لا تُرتب كانتات متقاطعة"
        },
        rule("""^bw >= hu/10 \(ECP 203(-\d{4})? 6-8-3-2\): hu = (\S+) mm, hu/10 = (\S+) mm, bw = (\S+) mm$""") {
            "bw ≥ hu/10 (ECP 203 بند \u200e6-8-3-2\u200e): hu = ${it.groupValues[2]} مم، hu/10 = ${it.groupValues[3]} مم، bw = ${it.groupValues[4]} مم"
        },
        rule("""^Wall shear capacity \(ECP Eq 6-65\): effective depth d not entered \(the code gives no wall d for qu = Q/\(bw d\), Eq 4-24\)$""") {
            "سعة قص الحائط (ECP معادلة \u200e6-65\u200e): العمق الفعال d غير مُدخل " +
                "(والكود لا يعطي عمقاً للحائط في qu = Q/(bw d)، معادلة \u200e4-24\u200e)"
        },
        rule("""^Wall thickness bw >= hu/10 \(ECP 203(-\d{4})? 6-8-3-2\): clear storey height hu not entered$""") {
            "سمك الحائط bw ≥ hu/10 (ECP 203 بند \u200e6-8-3-2\u200e): ارتفاع الدور الصافي hu غير مُدخل"
        },
        // An ordinary wall has no shear row. The sentence names what the print actually gives: 6-5 states no in-plane
        // shear strength for a reinforced wall, the only wall shear strength clause is Eq 6-65 under 6-8-3-5, and the
        // 6-5-3-6 waiver covers a wall the code treats as unreinforced, which this one is not. It does not read as an
        // excuse for a check the app forgot, and it does not settle 6-5-1-4 against 6-8-3-1 - that conflict is in the
        // register. The edition year is not in it, the way it is not in the English: a typed year reads as though
        // somebody checked that edition.
        rule("""^Wall shear: no shear row is given for an ordinary wall\. 6-5 states no in-plane shear strength for a reinforced wall: the print's only wall shear strength clause is Eq 6-65, under 6-8-3-5, and 6-8-3-1 scopes that section to ductile shear walls forming part of the seismic-force-resisting system\. 6-5-3-6 waives the shear calculation for a wall it treats as unreinforced where the design horizontal shear is under 0\.25 of the design vertical axial force, or the mean service shear stress is under 0\.40 N/mm2; this wall is reinforced to the 6-5-2 minimums, so that waiver is not its case\. No shear check is computed here and none is withheld\. 6-5-2 sets this wall's minimum steel, and that is what the rows above report\.$""") {
                "لا يُعطى صف قص لحائط عادي. البند \u200e6-5\u200e لا يذكر مقاومة قص في مستوى الحائط لحائط مسلح: وبند " +
                "مقاومة القص الوحيد في الكود هو المعادلة \u200e6-65\u200e ضمن البند \u200e6-8-3-5\u200e، وبند \u200e6-8-3-1\u200e يقصر هذا " +
                "القسم على حوائط القص المطيلية التي تشكل جزءاً من نظام مقاومة القوى الزلزالية. والبند \u200e6-5-3-6\u200e " +
                "يتجاوز عن حساب مقاومة القص لحائط يُعتبر في حكم غير المسلح إذا كانت قوة القص الأفقية التصميمية " +
                "أقل من 0.25 من القوة المركزية الرأسية التصميمية، أو كان إجهاد قص التشغيل المتوسط أقل من 0.40 " +
                "نيوتن/مم²؛ وهذا الحائط مسلح بالحدود الدنيا للبند \u200e6-5-2\u200e، فلا ينطبق عليه هذا التجاوز. ولا يُحسب " +
                "هنا أي فحص قص ولا يُحجب أي فحص. والبند \u200e6-5-2\u200e يحدد الحد الأدنى لتسليح هذا الحائط، وهو ما تعرضه " +
                "الصفوف أعلاه."
        },
        rule("""^Flexure capacity: (.+)$""") { "سعة الانحناء: " + flexureReason(it.groupValues[1]) },
        rule("""^Coupling beam: the wall is designed on this page; the beam between the walls is not sized here, but its 6-8-3-7 band, the Eq 6-66 stress and the entered demand against that capacity are checked\.$""") {
            "كمرة الربط: الحائط هو المصمم في هذه الصفحة؛ والكمرة بين الحائطين لا تُصمّم أبعادها هنا، لكن يُفحص بند ‎6-8-3-7‎ لها وإجهاد المعادلة ‎6-66‎ والحمل المُدخل مقابل تلك السعة."
        },
        rule("""^Tie spacing s0: the 24 x tie diameter term of 6-8-2-3-2, referred by 6-8-3-3-3 \(d\), was not applied because the tie diameter was not entered, so the spacing shown is an upper bound\. Enter the tie diameter and the term is applied\.$""") {
            "تباعد الكانات s0: لم يُطبَّق حد ٢٤ × قطر الكانة الوارد في البند ‎6-8-2-3-2‎ والمُحال إليه من البند ‎6-8-3-3-3 (d)‎ لأن قطر الكانة لم يُدخل، فالتباعد المعروض حد أعلى. أدخل قطر الكانة فيُطبَّق الحد."
        },
        // The two sentences the emptied tie-diameter field produces. One is the reason the row leaves unassessed, the
        // other the code note beside it: the clause's own 24 x tie diameter term cannot be computed without a
        // diameter, so the spacing is refused instead of printed as an upper bound.
        rule("""^Tie spacing s0 \(6-8-3-3-3 \(d\) via 6-8-2-3-2 \(y\)\): not computed, because the tie diameter field was emptied and the clause's 24 x tie diameter term needs it\. Enter a tie diameter, or leave the field blank\.$""") {
            "تباعد الكانات s0 (البند ‎6-8-3-3-3‎ د عبر ‎6-8-2-3-2‎ ي): لم يُحسب، لأن حقل قطر الكانة مُسح، وحد ٢٤ × قطر الكانة في البند يحتاجه. أدخل قطر الكانة، أو اترك الحقل فارغاً."
        },
        rule("""^Tie spacing s0: refused, not bounded\. The tie diameter field was emptied, and the 24 x tie diameter term of 6-8-2-3-2, referred by 6-8-3-3-3 \(d\), cannot be computed without it\. No tie spacing is printed, drawn or scheduled\.$""") {
            "تباعد الكانات s0: مرفوض، لا حد أعلى. حقل قطر الكانة مُسح، وحد ٢٤ × قطر الكانة في البند ‎6-8-2-3-2‎ المُحال إليه من البند ‎6-8-3-3-3 (d)‎ لا يمكن حسابه بدونه. لا يُطبع تباعد كانات ولا يُرسم ولا يُجدول."
        },
        rule("""^Coupling beam qu vs 0\.7 sqrt\(fcu/gamma_c\) \(Eq 6-66\)$""") {
            "كمرة الربط: qu مقابل ٠.٧ √(fcu/γc) (المعادلة ‎6-66‎)"
        },
        rule("""^Coupling beam shear vs Eq 6-66 capacity$""") {
            "قص كمرة الربط مقابل سعة المعادلة ‎6-66‎"
        },
        // ── the rows an Arabic item letter used to hide ──────────────────────────────────
        // The coverage test skipped any candidate containing an Arabic letter, so every note that named
        // its clause item - the flexure row, the coupling-beam band, its demand, its detailing - was
        // outside it and could print English on the Arabic page. The skip is gone; these are the
        // wordings it was hiding. Each keeps the note's own numbers.
        rule("""^Flexural strength \(6-8-3-4 ج\): the cracking resistance governs, Mcr = (\S+) kN\.m \(fctr = (\S+) N/mm2, Eq 4-71-b/c; Ig = bw Lw\^3/12, yt = Lw/2\), against the entered moment (\S+) kN\.m\. Mn = (\S+) kN\.m\.$""") {
            "مقاومة الانحناء (‎6-8-3-4‎ ج): عزم التشقق هو الحاكم، Mcr = ${it.groupValues[1]} ك.ن.م (fctr = ${it.groupValues[2]} N/mm2، المعادلة ‎4-71-b‎/c؛ Ig = bw Lw^3/12، yt = Lw/2)، مقابل العزم المُدخل ${it.groupValues[3]} ك.ن.م. Mn = ${it.groupValues[4]} ك.ن.م."
        },
        rule("""^Flexural strength \(6-8-3-4 ج\): the moment entered by the engineer governs, (\S+) kN\.m, above the cracking resistance Mcr = (\S+) kN\.m \(fctr = (\S+) N/mm2, Eq 4-71-b/c\)\. That moment is the demand supplied on the page, not one this app derived\. Mn = (\S+) kN\.m\.$""") {
            "مقاومة الانحناء (‎6-8-3-4‎ ج): العزم المُدخل من المهندس هو الحاكم، ${it.groupValues[1]} ك.ن.م، وهو أعلى من عزم التشقق Mcr = ${it.groupValues[2]} ك.ن.م (fctr = ${it.groupValues[3]} N/mm2، المعادلة ‎4-71-b‎/c). هذا العزم هو الحمل المُدخل في الصفحة وليس قيمة اشتقها التطبيق. Mn = ${it.groupValues[4]} ك.ن.م."
        },
        rule("""^Flexural strength vs max\(Mcr, Mu\) \(6-8-3-4 ج\)$""") {
            "مقاومة الانحناء مقابل الأكبر من Mcr و Mu (6-8-3-4 ج)"
        },
        rule("""^Coupling beam \(6-8-3-7 أ\): Ln/h = (\S+), at or above 4, so the beam follows the frame-beam conditions of 6-8-2-3-1, which ask for no diagonal reinforcement\. The four-bars-per-group minimum, Eq 6-66 and its 0\.7 sqrt\(fcu/gamma_c\) cap are the requirements of 6-8-3-7 \(د\) for a beam reinforced with diagonal groups, and this band is not offered that route: those rows are not run for this beam and no diagonal figure is printed\.$""") {
            "كمرة الربط (‎6-8-3-7‎ أ): Ln/h = ${it.groupValues[1]}، أي 4 أو أكثر، فتتبع الكمرة اشتراطات كمرات الإطار في البند ‎6-8-2-3-1‎، وهي لا تشترط أي تسليح قطري. والحد الأدنى ‎4‎ أسياخ في المجموعة، والمعادلة ‎6-66‎ بحد ‎0.7‎ جذر (fcu/γc)، هما من اشتراطات البند ‎6-8-3-7‎ (د) لكمرة تُسلَّح بمجموعات قطرية، وهذا النطاق لا يتيح هذا المسار: فلا تُجرى هذه الصفوف لهذه الكمرة ولا يُطبع أي رقم قطري."
        },
        rule("""^Coupling beam \(6-8-3-7 ب\): Ln/h = (\S+), at or below 2, so it is reinforced with two intersecting groups of diagonal bars symmetric about midspan \(Fig 6-44\)\.$""") {
            "كمرة الربط (‎6-8-3-7‎ ب): Ln/h = ${it.groupValues[1]}، أي 2 أو أقل، فتُسلَّح بمجموعتين متقاطعتين من الأسياخ القطرية متماثلتين حول منتصف البحر (شكل ‎6-44‎)."
        },
        rule("""^Coupling beam \(6-8-3-7 ج\): Ln/h = (\S+), between 2 and 4, so either the 6-8-2-3-1 conditions or the two diagonal groups of Fig 6-44 apply\.$""") {
            "كمرة الربط (‎6-8-3-7‎ ج): Ln/h = ${it.groupValues[1]}، بين 2 و4، فيجوز اتباع اشتراطات البند ‎6-8-2-3-1‎ أو المجموعتين القطريتين في شكل ‎6-44‎."
        },
        rule("""^Coupling beam shear demand \(6-8-3-7 هـ\): the shear on the beam was not entered, so the capacity of Eq 6-66 has nothing to be compared with\. The demand comes from the frame analysis, which this page does not perform\.$""") {
            "حمل القص على كمرة الربط (‎6-8-3-7‎ هـ): لم يُدخل القص على الكمرة، فليس لسعة المعادلة ‎6-66‎ ما تُقارن به. والحمل يأتي من تحليل الإطار، وهو ما لا تجريه هذه الصفحة."
        },
        rule("""^Coupling beam shear \(6-8-3-7 هـ\): the demand (\S+) kN is the value entered by the engineer, not one this app derived; Eq 6-66 capacity = (\S+) kN\.$""") {
            "قص كمرة الربط (‎6-8-3-7‎ هـ): الحمل ${it.groupValues[1]} ك.ن هو قيمة أدخلها المهندس وليست قيمة اشتقها التطبيق؛ وسعة المعادلة ‎6-66‎ = ${it.groupValues[2]} ك.ن."
        },
        rule("""^Coupling beam \(6-8-3-7 هـ\): the beam width, its effective depth, the diagonal bar count and diameter or the diagonal angle is not entered, so Eq 6-66 is not assessed\.$""") {
            "كمرة الربط (‎6-8-3-7‎ هـ): لم يُدخل عرض الكمرة أو عمقها الفعال أو عدد الأسياخ القطرية وقطرها أو زاوية الميل، فلا تُقيَّم المعادلة ‎6-66‎."
        },
        rule("""^Coupling beam detailing \(6-8-3-7 د\): the diagonal groups are tied to 6-8-2-3-2 and anchored in the wall by at least the development length Ld; this page does not compute or schedule either\.$""") {
            "تفصيل كمرة الربط (‎6-8-3-7‎ د): تُربط المجموعات القطرية وفق البند ‎6-8-2-3-2‎ وتُثبَّت في الحائط بطول تثبيت لا يقل عن Ld؛ وهذه الصفحة لا تحسب أياً منهما ولا تجدوله."
        },
        rule("""^Diagonal bars per group \(6-8-3-7 د\)$""") {
            "عدد الأسياخ القطرية في المجموعة (‎6-8-3-7‎ د)"
        },

        rule("""^End-zone vertical steel \(As,req <= As,prov\)$""") {
            "تسليح منطقة الطرف الرأسي (As,req ≤ As,prov)"
        },

        // ── ACI ─────────────────────────────────────────────────────────────────────────
        rule("""^ACI 318: Shear Wall Design$""") { "ACI 318: تصميم حوائط القص" },
        rule("""^Flange width = (\S+) mm$""") { "عرض الشفة = ${it.groupValues[1]} مم" },
        rule("""^ACI 18\.10\.1: Wall length < 5× thickness — design as column$""") {
            "ACI 18.10.1: طول الحائط أقل من 5 أمثال السمك — يُصمم كعمود"
        },
        rule("""^ACI 18\.10\.1\.1: Special wall min thickness = 150mm \(seismic\)$""") {
            "ACI 18.10.1.1: أقل سمك للحائط الخاص = 150 مم (زلازل)"
        },
        rule("""^f'c = (\S+) MPa \(entered value; the legacy 0\.8 fcu conversion is not used by the shear row\)$""") {
            "f'c = ${it.groupValues[1]} ميجاباسكال (القيمة المُدخلة؛ وتحويل 0.8 fcu القديم غير مستخدم في صف القص)"
        },
        rule("""^φMn = (\S+) kN\.m \(Mu = (\S+) kN\.m\)$""") {
            "φMn = ${it.groupValues[1]} ك.ن.م (Mu = ${it.groupValues[2]} ك.ن.م)"
        },
        rule("""^Neutral axis c = (\S+) mm, a = β1×c = (\S+) mm$""") {
            "محور التعادل c = ${it.groupValues[1]} مم، a = β1 × c = ${it.groupValues[2]} مم"
        },
        rule("""^ACI 318 evaluated from SBC 304 text(: .*)?$""") {
            "ACI 318 مُقيَّم من نص SBC 304"
        },
        rule("""^Special boundary element required by 18\.10\.6\.3 via SBC 304: extreme fibre stress (\S+) MPa > 0\.2 f'c = (\S+) MPa$""") {
            "عنصر حدي خاص مطلوب بالبند 18.10.6.3 من خلال SBC 304: إجهاد الليف الأقصى ${it.groupValues[1]} ميجاباسكال > 0.2 f'c = ${it.groupValues[2]} ميجاباسكال"
        },
        rule("""^Special boundary element not required by 18\.10\.6\.3 via SBC 304: (\S+) MPa <= 0\.2 f'c = (\S+) MPa$""") {
            "عنصر حدي خاص غير مطلوب بالبند 18.10.6.3 من خلال SBC 304: ${it.groupValues[1]} ميجاباسكال ≤ 0.2 f'c = ${it.groupValues[2]} ميجاباسكال"
        },
        rule("""^Boundary elements \(18\.10\.6\.3 via SBC 304\): flanged wall, effective flange stress not modelled$""") {
            "العناصر الحدية (18.10.6.3 من خلال SBC 304): حائط بشفة، وإجهاد الشفة الفعال غير ممثل في هذه الصفحة"
        },
        rule("""^Special boundary element required by 18\.10\.6\.3 via SBC 304 \(extreme fibre stress (\S+) MPa > 0\.2 f'c = (\S+) MPa\); detailing to 18\.10\.6\.4 is not applied$""") {
            "عنصر حدي خاص مطلوب بالبند 18.10.6.3 من خلال SBC 304 (إجهاد الليف الأقصى ${it.groupValues[1]} ميجاباسكال > 0.2 f'c = ${it.groupValues[2]} ميجاباسكال)؛ " +
                "ولا تُطبق تفاصيل البند 18.10.6.4"
        },
        rule("""^Special boundary element not required by 18\.10\.6\.3 via SBC 304 \((\S+) MPa <= 0\.2 f'c = (\S+) MPa\); end detailing to 18\.10\.6\.5 is not applied$""") {
            "عنصر حدي خاص غير مطلوب بالبند 18.10.6.3 من خلال SBC 304 (${it.groupValues[1]} ميجاباسكال ≤ 0.2 f'c = ${it.groupValues[2]} ميجاباسكال)؛ " +
                "ولا تُطبق تفاصيل الطرف بالبند 18.10.6.5"
        },
        rule("""^Coupling beam \(ACI 318 18\.10\.7\): the beam demand is not computed from the wall analysis, so 18\.10\.7\.1 to 18\.10\.7\.3 are not checked$""") {
            "كمرة الربط (ACI 318 بند 18.10.7): الطلب على الكمرة لا يُحسب من تحليل الحائط، فلا تُفحص البنود 18.10.7.1 إلى 18.10.7.3"
        },

        // ── SBC ─────────────────────────────────────────────────────────────────────────
        rule("""^SBC 304 §11: Shear Wall Design$""") { "SBC 304 بند 11: تصميم حوائط القص" },
        rule("""^SBC 304: 11\.5\.4 in-plane shear of walls$""") {
            "SBC 304: بند 11.5.4 — القص في مستوى الحوائط"
        },
        rule("""^SBC 304 Table 21\.2\.1: φ_flex = (\S+), φ_shear = (\S+), φ_tied = (\S+) - SBC 304 has no γc/γs material factors$""") {
            "SBC 304 جدول 21.2.1: φ_flex = ${it.groupValues[1]}، φ_shear = ${it.groupValues[2]}، φ_tied = ${it.groupValues[3]} — " +
                "ولا توجد في SBC 304 معاملات مادة γc/γs"
        },
        rule("""^SBC: Wall length < 5× thickness — may behave as a column$""") {
            "SBC: طول الحائط أقل من 5 أمثال السمك — قد يتصرف كعمود"
        },
        rule("""^SBC: Wall thickness < 150mm — minimum recommended$""") {
            "SBC: سمك الحائط أقل من 150 مم — وهو الحد الأدنى الموصى به"
        },
        rule("""^(Vertical|Horizontal) ρ = (\S+) < min (\S+)$""") {
            val which = if (it.groupValues[1] == "Vertical") "رأسي" else "أفقي"
            "النسبة ρ ($which) = ${it.groupValues[2]} < الحد الأدنى ${it.groupValues[3]}"
        },
        // 21.2.4.1: the factor is chosen by a condition, so the note carries the clause, the factor it produced, and
        // the sentence that the formation is this app's reading - the clause states the condition in words only. Two
        // shapes, one per branch, and the branch that sized the steel says so.
        rule("""^Wall shear, (SBC 304 11\.5\.4|SBC 304 18\.10\.4|ACI 318 via SBC 304): d = 0\.8 lw = (\S+) mm, Vn = (\S+) kN \(cap (\S+) kN\), phi\*Vn\((\S+)\) = (\S+) kN vs Vu = (\S+) kN\. Entered strength used as f'c, lambda = 1\.\ SBC\ 304\ 21\.2\.4\.1:\ Vn\ =\ (\S+)\ kN\ is\ below\ the\ shear\ at\ the\ nominal\ moment\ strength,\ so\ phi\ =\ 0\.60,\ and\ the\ steel\ was\ sized\ at\ 0\.60\ because\ the\ condition\ held\ at\ the\ 0\.75\ design\.\ The\ clause\ states\ the\ condition\ in\ words\ and\ gives\ no\ formation\ for\ it;\ the\ shear\ at\ the\ nominal\ moment\ strength\ is\ taken\ here\ as\ Mn\ x\ Vu\ /\ Mu\ =\ (\S+)\ x\ (\S+)\ /\ (\S+)\ =\ (\S+)\ kN,\ this\ app's\ reading\ of\ it\.$""") {
            "قص الحائط، ${it.groupValues[1]}: d = 0.8 lw = ${it.groupValues[2]} مم، Vn = ${it.groupValues[3]} ك.ن (الحد ${it.groupValues[4]} ك.ن)، phi*Vn(${it.groupValues[5]}) = ${it.groupValues[6]} ك.ن مقابل Vu = ${it.groupValues[7]} ك.ن. المقاومة المُدخلة مستخدمة كـ f'c، lambda = 1. البند SBC 304 21.2.4.1: Vn = ${it.groupValues[8]} ك.ن أقل من القص عند مقاومة العزم الاسمية، لذا phi = 0.60، وصُمم التسليح على 0.60 لأن الشرط تحقق عند تصميم 0.75. والبند يضع الشرط بعبارة ولا يعطي صيغة له؛ ويُؤخذ القص عند مقاومة العزم الاسمية هنا على أنه Mn x Vu / Mu = ${it.groupValues[9]} × ${it.groupValues[10]} / ${it.groupValues[11]} = ${it.groupValues[12]} ك.ن، وهو قراءة هذا التطبيق من نسبة التحليل."
        },
        rule("""^Wall shear, (SBC 304 11\.5\.4|SBC 304 18\.10\.4|ACI 318 via SBC 304): d = 0\.8 lw = (\S+) mm, Vn = (\S+) kN \(cap (\S+) kN\), phi\*Vn\((\S+)\) = (\S+) kN vs Vu = (\S+) kN\. Entered strength used as f'c, lambda = 1\.\ SBC\ 304\ 21\.2\.4\.1\ evaluated:\ the\ clause\ states\ the\ condition\ in\ words\ and\ gives\ no\ formation\ for\ it;\ the\ shear\ at\ the\ nominal\ moment\ strength\ is\ taken\ here\ as\ Mn\ x\ Vu\ /\ Mu\ =\ (\S+)\ x\ (\S+)\ /\ (\S+)\ =\ (\S+)\ kN,\ this\ app's\ reading\ of\ it,\ and\ Vn\ =\ (\S+)\ kN\ is\ not\ below\ that,\ so\ phi\ =\ 0\.75\.$""") {
            "قص الحائط، ${it.groupValues[1]}: d = 0.8 lw = ${it.groupValues[2]} مم، Vn = ${it.groupValues[3]} ك.ن (الحد ${it.groupValues[4]} ك.ن)، phi*Vn(${it.groupValues[5]}) = ${it.groupValues[6]} ك.ن مقابل Vu = ${it.groupValues[7]} ك.ن. المقاومة المُدخلة مستخدمة كـ f'c، lambda = 1. البند SBC 304 21.2.4.1 مُقيَّم: البند يضع الشرط بعبارة ولا يعطي صيغة له؛ ويُؤخذ القص عند مقاومة العزم الاسمية هنا على أنه Mn x Vu / Mu = ${it.groupValues[8]} × ${it.groupValues[9]} / ${it.groupValues[10]} = ${it.groupValues[11]} ك.ن، وهو قراءة هذا التطبيق من نسبة التحليل، و Vn = ${it.groupValues[12]} ك.ن ليس أقل من ذلك، لذا phi = 0.75."
        },
        rule("""^Special/coupled wall shear \(SBC 304 18\.10\.4, phi per 21\.2\.4\.1\): phi could not be selected\. 21\.2\.4\.1 needs the shear at the nominal moment strength, and that needs a nominal moment strength at the entered axial load and a non-zero design moment: (this engine computes no nominal moment strength for this wall|the entered design moment is zero), so the 0\.60 case is not covered by this result and no row is reported\.$""") {
            val why = if (it.groupValues[1].startsWith("this engine"))
                "فهذا المحرك لا يحسب مقاومة عزم اسمية لهذا الحائط" else "فعزم التصميم المُدخل يساوي صفراً"
            "قص الحائط الخاص/المزدوج (SBC 304 18.10.4، ومعامل phi وفق 21.2.4.1): تعذّر اختيار phi. " +
                "البند 21.2.4.1 يحتاج القص عند مقاومة العزم الاسمية، وذلك يحتاج مقاومة عزم اسمية عند القوة المحورية المُدخلة وعزماً تصميماً لا يساوي صفراً: " +
                why + "، لذا لا تغطي هذه النتيجة حالة 0.60 ولا يُعرض صف."
        },
        // Ordinary wall below 11.6.1's threshold: the note carries the table's row and the threshold arithmetic, so this
        // shape comes before the plain one - it is the same prefix with a suffix the plain rule must not swallow.
        rule("""^Wall shear, (SBC 304 11\.5\.4|SBC 304 18\.10\.4|ACI 318 via SBC 304): d = 0\.8 lw = (\S+) mm, Vn = (\S+) kN \(cap (\S+) kN\), phi\*Vn\((\S+)\) = (\S+) kN vs Vu = (\S+) kN\. Entered strength used as f'c, lambda = 1\.\ Horizontal\ steel\ minimum\ \(Table\ 11\.6\.1\):\ Vu\ =\ (\S+)\ kN\ does\ not\ exceed\ 0\.5\ phi\ Vc\ =\ 0\.5\ x\ (\S+)\ x\ (\S+)\ =\ (\S+)\ kN,\ so\ rho_t\ =\ (\S+)\ governs\ instead\ of\ the\ 0\.0025\ of\ 11\.6\.2\ b\ \(row:\ (.+)\)\.$""") {
            "قص الحائط، ${it.groupValues[1]}: d = 0.8 lw = ${it.groupValues[2]} مم، Vn = ${it.groupValues[3]} ك.ن (الحد ${it.groupValues[4]} ك.ن)، phi*Vn(${it.groupValues[5]}) = ${it.groupValues[6]} ك.ن مقابل Vu = ${it.groupValues[7]} ك.ن. المقاومة المُدخلة مستخدمة كـ f'c، lambda = 1. الحد الأدنى للتسليح الأفقي (جدول 11.6.1): Vu = ${it.groupValues[8]} ك.ن لا يتجاوز 0.5 phi Vc = 0.5 × ${it.groupValues[9]} × ${it.groupValues[10]} = ${it.groupValues[11]} ك.ن، فيحكم rho_t = ${it.groupValues[12]} بدلاً من 0.0025 في البند 11.6.2 b (الصف: ${it.groupValues[13]})."
        },
        // Special or coupled wall at the table factor: the group cap sentence is part of the note and is worded here.
        rule("""^Wall shear, (SBC 304 11\.5\.4|SBC 304 18\.10\.4|ACI 318 via SBC 304): d = 0\.8 lw = (\S+) mm, Vn = (\S+) kN \(cap (\S+) kN\), phi\*Vn\((\S+)\) = (\S+) kN vs Vu = (\S+) kN\. Entered strength used as f'c, lambda = 1\.\ The\ wall\ is\ taken\ as\ one\ of\ a\ group\ of\ vertical\ segments\ sharing\ a\ common\ lateral\ force,\ so\ the\ group\ cap\ 0\.66\ Acv\ governs\ \(18\.10\.4\.4\)\.\ The\ same\ clause\ caps\ any\ one\ vertical\ segment\ at\ 0\.83\ Acw;\ a\ wall\ entered\ as\ a\ single\ segment\ has\ Acw\ =\ Acv,\ so\ that\ cap\ is\ the\ higher\ of\ the\ two\ and\ does\ not\ govern\ here\.$""") {
            "قص الحائط، ${it.groupValues[1]}: d = 0.8 lw = ${it.groupValues[2]} مم، Vn = ${it.groupValues[3]} ك.ن " +
                "(الحد ${it.groupValues[4]} ك.ن)، phi·Vn(${it.groupValues[5]}) = ${it.groupValues[6]} ك.ن مقابل Vu = ${it.groupValues[7]} ك.ن. " +
                "المقاومة المُدخلة مستخدمة كـ f'c، و lambda = 1. " +
                "ويُؤخذ الحائط كأحد مقاطع رأسية تشترك في قوة أفقية واحدة، فيحكم حد المجموعة 0.66 Acv (18.10.4.4). " +
                "والبند نفسه يحد كل مقطع رأسي واحد بـ 0.83 Acw؛ والحائط المُدخل كمقطع واحد له Acw = Acv، " +
                "فهذا الحد هو الأعلى من الاثنين ولا يحكم هنا."
        },
        // Ordinary wall at or above the threshold: the prefix with no suffix at all.
        rule("""^Wall shear, (SBC 304 11\.5\.4|SBC 304 18\.10\.4|ACI 318 via SBC 304): d = 0\.8 lw = (\S+) mm, Vn = (\S+) kN \(cap (\S+) kN\), phi\*Vn\((\S+)\) = (\S+) kN vs Vu = (\S+) kN\. Entered strength used as f'c, lambda = 1\.$""") {
            "قص الحائط، ${it.groupValues[1]}: d = 0.8 lw = ${it.groupValues[2]} مم، Vn = ${it.groupValues[3]} ك.ن " +
                "(الحد ${it.groupValues[4]} ك.ن)، phi·Vn(${it.groupValues[5]}) = ${it.groupValues[6]} ك.ن مقابل Vu = ${it.groupValues[7]} ك.ن. " +
                "المقاومة المُدخلة مستخدمة كـ f'c، و lambda = 1."
        },
        // The basis statement: how the entered strength was read. It is provenance, not a disclaimer, so it names the
        // code and the reading rather than saying a code was followed. No edition year: a note that reaches a sheet
        // carries the code, the clause and the strength reading, and the edition is stated once in the code label.
        rule("""^Basis: ECP 203 6-8-3, read from the print\. The entered strength is fcu \(cube\) and is used directly, with gamma_c = 1\.5 and gamma_s = 1\.15 and no cube-to-cylinder conversion\.$""") {
            "الأساس: البند \u200e6-8-3\u200e من الكود المصري 203، مقروءاً من الطبع. والمقاومة المُدخلة هي fcu (مكعب) وتُستخدم مباشرة، " +
                "بمعاملات gamma_c = 1.5 و gamma_s = 1.15 ودون تحويل من المكعب إلى الأسطوانة."
        },
        rule("""^Basis: SBC 304, read from the print\. The entered strength is used as f'c \(cylinder\), lambda = 1 for normal-weight concrete, and the fyt used for the shear steel is capped at 420 MPa \(22\.5\.3\.3 and Table 20\.2\.2\.4a\)\.$""") {
            "الأساس: SBC 304، مقروءاً من الطبع. والمقاومة المُدخلة تُستخدم كـ f'c (أسطوانة)، و lambda = 1 للخرسانة " +
                "العادية الوزن، و fyt المستخدم لتسليح القص محدود بـ 420 ميجاباسكال (\u200e22.5.3.3\u200e وجدول \u200e20.2.2.4a\u200e)."
        },
        // 11.7.3.1's lw/5 is conditional, and the page says which branch held the spacing.
        rule("""^Transverse spacing \(11\.7\.3\.1\): s = (\S+) mm is within lw/5 = (\S+) mm, which applies because in-plane shear reinforcement is required for strength here - the demand, not the minimum ratio, set it\.$""") {
            "تباعد التسليح العرضي (11.7.3.1): s = ${it.groupValues[1]} مم داخل lw/5 = ${it.groupValues[2]} مم، وهو الحاكم لأن تسليح " +
                "القص الأفقي مطلوب للمقاومة هنا، والطلب هو ما حدّد النسبة لا الحد الأدنى."
        },
        rule("""^Transverse spacing \(11\.7\.3\.1\): s = (\S+) mm is within the lesser of 3h and 450 mm = (\S+) mm; lw/5 = (\S+) mm does not apply because in-plane shear reinforcement is not required for strength here, the minimum ratio having set it\.$""") {
            "تباعد التسليح العرضي (11.7.3.1): s = ${it.groupValues[1]} مم داخل الأصغر من 3h و450 مم = ${it.groupValues[2]} مم؛ " +
                "ولا ينطبق lw/5 = ${it.groupValues[3]} مم لأن تسليح القص الأفقي غير مطلوب للمقاومة هنا، إذ حدّدت النسبة الحد الأدنى."
        },
        // 11.7.2.1's lw/3 is conditional in the same way, and the page says which branch held the spacing.
        rule("""^Longitudinal spacing \(11\.7\.2\.1\): s = (\S+) mm is within lw/3 = (\S+) mm, which applies because in-plane shear reinforcement is required for strength here - the demand, not the minimum ratio, set it\.$""") {
            "تباعد التسليح الطولي (11.7.2.1): s = ${it.groupValues[1]} مم داخل lw/3 = ${it.groupValues[2]} مم، وهو الحاكم لأن تسليح " +
                "القص الأفقي مطلوب للمقاومة هنا، والطلب هو ما حدّد النسبة لا الحد الأدنى."
        },
        rule("""^Longitudinal spacing \(11\.7\.2\.1\): s = (\S+) mm is within the lesser of 3h and 450 mm = (\S+) mm; lw/3 = (\S+) mm does not apply because in-plane shear reinforcement is not required for strength here, the minimum ratio having set it\.$""") {
            "تباعد التسليح الطولي (11.7.2.1): s = ${it.groupValues[1]} مم داخل الأصغر من 3h و450 مم = ${it.groupValues[2]} مم؛ " +
                "ولا ينطبق lw/3 = ${it.groupValues[3]} مم لأن تسليح القص الأفقي غير مطلوب للمقاومة هنا، إذ حدّدت النسبة الحد الأدنى."
        },
        rule("""^Vertical steel minimum \(Table 11\.6\.1\): Vu = (\S+) kN does not exceed 0\.5 phi Vc = 0\.5 x (\S+) x (\S+) = (\S+) kN, so rho_l = (\S+) governs instead of the 0\.0025 of 11\.6\.2 a \(row: (.+)\)\.$""") {
            "الحد الأدنى للتسليح الرأسي (جدول 11.6.1): Vu = ${it.groupValues[1]} ك.ن لا يتجاوز 0.5 phi Vc = " +
                "0.5 × ${it.groupValues[2]} × ${it.groupValues[3]} = ${it.groupValues[4]} ك.ن، فيحكم rho_l = ${it.groupValues[5]} " +
                "بدلاً من 0.0025 في البند 11.6.2 a (الصف: ${it.groupValues[6]})."
        },
        rule("""^Minimum wall thickness \((ACI 318|SBC 304) Table 11\.3\.1\.1, nonbearing row\)$""") {
            "الحد الأدنى لسماكة الحائط (${it.groupValues[1]}، جدول \u200E11.3.1.1\u200E، صف الحائط غير الحامل)"
        },
        rule("""^Minimum wall thickness \(Table 11\.3\.1\.1, nonbearing row\): h = (\S+) mm is below the (\S+) mm the table requires for the row this page used\. 11\.3\.1\.1 permits a thinner wall where adequate strength and stability are demonstrated by structural analysis, and this page does not implement that route, so the thickness is not decided here\.$""") {
            "الحد الأدنى لسماكة الحائط (جدول \u200E11.3.1.1\u200E، صف الحائط غير الحامل): السماكة h = ${it.groupValues[1]} مم أقل من ${it.groupValues[2]} مم التي يطلبها الجدول للصف المستخدم في هذه الصفحة. " +
                "ويسمح البند \u200E11.3.1.1\u200E بحائط أقل سماكة إذا أُثبتت كفاية المقاومة والاستقرار بتحليل إنشائي، وهذه الصفحة لا تطبق هذا المسار، فالسماكة لا يُبت فيها هنا."
        },
        rule("""^Minimum wall thickness \(Table 11\.3\.1\.1\): the lesser of the unsupported length (\S+) mm and the unsupported height (\S+) mm is (\S+) mm, and one thirtieth of it is (\S+) mm; 100 mm is the floor on the same row, so h >= (\S+) mm\. The bearing row gives one twenty-fifth and the exterior basement and foundation row 190 mm, but footnote \[1\] limits both to walls designed by 11\.5\.3, which this page does not implement\.$""") {
            "الحد الأدنى لسماكة الحائط (جدول \u200E11.3.1.1\u200E): الأصغر من الطول غير المسنود ${it.groupValues[1]} مم والارتفاع غير المسنود ${it.groupValues[2]} مم هو ${it.groupValues[3]} مم، " +
                "وعُشر ثلاثينه ${it.groupValues[4]} مم؛ و100 مم هو الحد الأدنى في الصف نفسه، فالسماكة h ≥ ${it.groupValues[5]} مم. " +
                "صف الحائط الحامل يعطي خُمس خمسة وعشرين، وصف حائط القبو أو الأساس الخارجي 190 مم، لكن الحاشية \u200E[1]\u200E تقصر كليهما على الحوائط المصممة بالطريقة المبسطة \u200E11.5.3\u200E، وهذه الصفحة لا تطبقها."
        },
        rule("""^Boundary elements \(SBC 304 18\.10\.6\.3\): flanged wall, effective flange stress not modelled$""") {
            "العناصر الحدية (SBC 304 بند 18.10.6.3): حائط بشفة، وإجهاد الشفة الفعال غير ممثل في هذه الصفحة"
        },
        rule("""^Special boundary element required by 18\.10\.6\.3 \(extreme fibre stress (\S+) MPa > 0\.2 f'c = (\S+) MPa, gross section\); detailing to 18\.10\.6\.4 is not applied$""") {
            "عنصر حدي خاص مطلوب بالبند 18.10.6.3 (إجهاد الليف الأقصى ${it.groupValues[1]} ميجاباسكال > 0.2 f'c = ${it.groupValues[2]} ميجاباسكال، على المقطع الكلي)؛ " +
                "ولا تُطبق تفاصيل البند 18.10.6.4"
        },
        rule("""^Special boundary element not required by 18\.10\.6\.3 \((\S+) MPa <= 0\.2 f'c = (\S+) MPa\); end detailing to 18\.10\.6\.5 is not applied$""") {
            "عنصر حدي خاص غير مطلوب بالبند 18.10.6.3 (${it.groupValues[1]} ميجاباسكال ≤ 0.2 f'c = ${it.groupValues[2]} ميجاباسكال)؛ " +
                "ولا تُطبق تفاصيل الطرف بالبند 18.10.6.5"
        },
        rule("""^Coupling beam \(SBC 304 18\.10\.7\): the beam demand is not computed from the wall analysis$""") {
            "كمرة الربط (SBC 304 بند 18.10.7): الطلب على الكمرة لا يُحسب من تحليل الحائط"
        },
                rule("""^Wall shear Vu <= phi Vn \((.+)\)$""") { "قص الحائط Vu ≤ phi Vn (${it.groupValues[1]})" },
        // (Removed with the row itself: the "Cross ties not required" row. It could only pass, and it appeared on
        // exactly the wall that needed no ties, while the wall that needed them had no row at all. Both cases are
        // notes now, worded above.)

        // ── boundary elements (18.10.6) ─────────────────────────────────────────────────
        rule("""^Boundary element \(18\.10\.6\.4\): the axial demand (\S+) kN is above the (\S+) kN the compression block carries at a = lw = (\S+) mm, so the block model has no depth inside the wall and no boundary zone is sized$""") {
            "عنصر حدي (18.10.6.4): الحمل المحوري ${it.groupValues[1]} ك.ن أعلى من ${it.groupValues[2]} ك.ن التي تحملها كتلة الانضغاط عند a = lw = ${it.groupValues[3]} مم، فلا عمق توازن للنموذج داخل الحائط ولا تُصمَّم منطقة حدية"
        },
        rule("""^Boundary elements \(18\.10\.6\.4\): none is designed or reported on this page, because the ACI text for the zone, its longitudinal steel and its confinement is not held in the tree; the model's own bound is stated here when the block has no depth for the demand$""") {
            "العناصر الحدية (18.10.6.4): لا يُصمَّم ولا يُعرض أي عنصر في هذه الصفحة، لأن نص ACI للمنطقة وتسليحها الطولي وتفاصيلها غير متوفر؛ ويُذكر هنا حد النموذج نفسه عندما لا يكون لكتلة الانضغاط عمق للطلب"
        },
        rule("""^Boundary element \(18\.10\.6\.4\): ACI 318 18\.10\.6\.4 sets how far the boundary element extends from the extreme compression fibre; this build holds no print of that clause, so the length is entered on the page and the element is designed on it$""") {
            "عنصر حدي (18.10.6.4): البند \u200e18.10.6.4\u200e يحدد امتداد العنصر الحدي من ليف الضغط الأقصى؛ وهذه النسخة لا تحتفظ بنسخة مطبوعة من هذا البند، " +
                "فطول المنطقة يُدخل في الصفحة ويُصمم العنصر عليه"
        },
        rule("""^Boundary element \(18\.10\.6\.4\): the zone is not sized and no reason was recorded$""") {
            "عنصر حدي (18.10.6.4): المنطقة لا تُحدد، ولم يُسجل سبب"
        },
        // The refusal the engine states when its own two numbers meet: a quarter of the zone is the clause's cap on the
        // hoop pitch, and the page will not state a pitch under 50 mm. The sentence carries the length that fixes it,
        // so the Arabic carries the same four numbers and the same instruction.
        rule("""^Boundary element \(18\.10\.6\.4\): the (.+) mm zone entered is designed at (.+) mm, and a quarter of that is (.+) mm, below the (.+) mm pitch this page will not go under, so the element is not sized and its ties are not stated\. Enter a boundary element of at least (.+) mm\.$""") {
            "العنصر الحدي (18.10.6.4): المنطقة المُدخلة بطول ${it.groupValues[1]} مم تُصمَّم عند ${it.groupValues[2]} مم، وربع ذلك ${it.groupValues[3]} مم، وهو أقل من ${it.groupValues[4]} مم، وهو أقل تباعد لا تنزل تحته هذه الصفحة؛ لذلك لا يُصمَّم العنصر ولا تُذكر كانتاته. أدخل عنصراً حدياً بطول ${it.groupValues[5]} مم على الأقل."
        },
        rule("""^Boundary element longitudinal steel \(18\.10\.6\.4\): the print sets no minimum for the zone, so none is designed here and the zone carries the distributed vertical steel$""") {
            "التسليح الطولي للعنصر الحدي (18.10.6.4): لا تحدد الطبعة حدًا أدنى للمنطقة، فلا يُصمَّم هنا، وتحمل المنطقة التسليح الرأسي الموزع"
        },
        rule("""^Boundary element hoops \(18\.10\.6\.4\(e\)\): the spacing requirement, which refers to 18\.7\.5\.2\(a\) through \(e\) and 18\.7\.5\.3, is not verified here$""") {
            "كانات العنصر الحدي (18.10.6.4(e)): شرط التباعد الذي يحيل إلى 18.7.5.2(a) إلى (e) و18.7.5.3 غير مُتحقَّق منه هنا"
        },
        rule("""^Boundary element trigger \(18\.10\.6\.2\): the displacement route needs the design displacement, which is not entered, so only the 18\.10\.6\.3 stress route is applied$""") {
            "شرط العنصر الحدي (18.10.6.2): مسار الإزاحة يحتاج إزاحة التصميم وهي غير مُدخلة، لذلك يُطبَّق مسار الإجهاد 18.10.6.3 فقط"
        },
        rule("""^Special boundary element not required by 18\.10\.6\.3 \(extreme fibre stress (\S+) MPa <= 0\.2 f'c = (\S+) MPa, gross section\)$""") {
            "لا يُشترط عنصر حدي خاص وفق 18.10.6.3 (إجهاد الليف الأقصى ${it.groupValues[1]} م.ب ≤ 0.2 f'c = ${it.groupValues[2]} م.ب، المقطع الكلي)"
        },
        rule("""^Boundary element \(18\.10\.6\.4\(a\)\): zone (\S+) mm from the extreme compression face, c = (\S+) mm; the zone's vertical steel is the distributed vertical steel designed on this page$""") {
            "العنصر الحدي (18.10.6.4(a)): المنطقة ${it.groupValues[1]} مم من وجه الانضغاط الأقصى، c = ${it.groupValues[2]} مم؛ والتسليح الرأسي للمنطقة هو التسليح الرأسي الموزع المصمَّم في هذه الصفحة"
        },
        rule("""^Confinement \(18\.10\.6\.4\(f\), Table 18\.10\.6\.4\(f\)\): Ash/\(s bc\) for a rectilinear hoop shall be at least the greater of 0\.3 \(Ag/Ach - 1\) f'c/fyt and 0\.09 f'c/fyt = (\S+) with Ag/Ach = (\S+); the hoop spacing of 18\.10\.6\.4\(e\) is not verified here and no bars are selected from this ratio$""") {
            "التحزيز (18.10.6.4(f)، الجدول 18.10.6.4(f)): Ash/(s bc) للكانة المستطيلة لا يقل عن الأكبر من 0.3 (Ag/Ach - 1) f'c/fyt و0.09 f'c/fyt = ${it.groupValues[1]} عند Ag/Ach = ${it.groupValues[2]}؛ وتباعد الكانات وفق 18.10.6.4(e) غير مُتحقَّق منه هنا ولا تُختار أسياخ من هذه النسبة"
        },

        // ── check names ─────────────────────────────────────────────────────────────────
        rule("""^Flexure Mu <= Mn \(strain compatibility\)$""") { "الانحناء: Mu ≤ Mn (توافق التشكّل)" },
        rule("""^Axial load within what the block model carries in compression \(ECP 4-2-1-1\)$""") {
            "الحمل المحوري داخل ما يحمله نموذج الكتلة في الضغط (ECP بند \u200e4-2-1-1\u200e)"
        },
        rule("""^Wall shear qu <= qumax \(Eq 6-65\)$""") { "قص الحائط: qu ≤ qumax (معادلة \u200e6-65\u200e)" },
        rule("""^Minimum wall thickness 120 mm \(6-5-1-1\)$""") { "أقل سمك للحائط 120 مم (بند \u200e6-5-1-1\u200e)" },
        rule("""^Vertical steel, total of both faces \(Table 6-14\)$""") { "التسليح الرأسي، مجموع الوجهين (جدول \u200e6-14\u200e)" },
        rule("""^Vertical steel, total of both faces \(6-8-3-3-1\)$""") { "التسليح الرأسي، مجموع الوجهين (بند \u200e6-8-3-3-1\u200e)" },
        rule("""^Tension-side vertical steel \(Table 6-14, bending\)$""") { "التسليح الرأسي على جانب الشد (جدول \u200e6-14\u200e، انحناء)" },
        rule("""^Thickness \(hu/bw <= 10\)$""") { "السمك (hu/bw ≤ 10)" },
        rule("""^Horizontal steel, both faces \((.+)\)$""") { "التسليح الأفقي في الوجهين (بند ${it.groupValues[1]})" },
        rule("""^Horizontal bar spacing \((.+)\)$""") { "تباعد أسياخ التسليح الأفقي (بند ${it.groupValues[1]})" },
        rule("""^Vertical bar spacing \((.+)\)$""") { "تباعد أسياخ التسليح الرأسي (بند ${it.groupValues[1]})" },
        rule("""^Flexure Mu <= phi Mn \((ACI 318 via SBC 304|SBC) 22\.4\)$""") {
            "الانحناء: Mu ≤ phi Mn (${it.groupValues[1]} بند 22.4)"
        },
        rule("""^Axial Pu <= phi Pn,max \((ACI 318 via SBC 304|SBC) 22\.4\.2\.1\)$""") {
            "المحوري: Pu ≤ phi Pn,max (${it.groupValues[1]} بند 22.4.2.1)"
        },
        rule("""^Web reinforcement rho_l and rho_t >= 0\.0025 \(SBC 18\.10\.2\.1\)$""") {
            "تسليح الشبكة: rho_l وrho_t ≥ 0.0025 (SBC بند 18.10.2.1)"
        },
        rule("""^Web reinforcement spacing <= 450 mm \(SBC 18\.10\.2\.1\)$""") {
            "تباعد تسليح الشبكة ≤ 450 مم (SBC بند 18.10.2.1)"
        },
        rule("""^Web reinforcement rho_l >= the Table 11\.6\.1 row \(SBC 18\.10\.2\.1 reduced\)$""") {
            "تسليح الشبكة الرأسي: rho_l ≥ قيمة جدول 11.6.1 (SBC بند 18.10.2.1 بعد التخفيض)"
        },
        rule("""^Web reinforcement rho_t >= the Table 11\.6\.1 row \(SBC 18\.10\.2\.1 reduced\)$""") {
            "تسليح الشبكة الأفقي: rho_t ≥ قيمة جدول 11.6.1 (SBC بند 18.10.2.1 بعد التخفيض)"
        }
    )

    /**
     * The Arabic for one engine note, or null when the line is not to be shown. A note no rule covers is
     * returned unchanged rather than lost; the coverage test is what stops an engine note reaching that state.
     */
    fun note(english: String): String? {
        val text = english.trim()
        if (text.isEmpty()) return null
        // A line is not skipped for containing an Arabic letter. An English note may name an item by its Arabic
        // letter - the ductile cross-tie clause is 6-8-3-3-2 ج - and the guard that used to sit here returned every
        // such line untouched, so those notes and the row that carried the same clause printed in English on the
        // Arabic page. The rules are anchored on the English wording they word, so a line that is already Arabic
        // matches none of them and falls through to the return below unchanged, which is what the guard was for.
        if (HIDDEN.any { it.matches(text) }) return null
        for (r in RULES) {
            val m = r.re.matchEntire(text) ?: continue
            return r.ar(m)
        }
        return text
    }

    fun notes(english: List<String>): List<String> = english.mapNotNull { note(it) }

    /**
     * A safety check's name, in the language the page is drawing in.
     *
     * [arabic] is that language, and it is a parameter rather than a lookup because this object is domain code and
     * has no business reading a UI locale. It used to have no parameter at all, and every call site passed the engine's
     * English through the Arabic rules unconditionally: the wall's safety card printed Arabic row names on an English
     * run. A name the page prints on its own row has to be in the page's language, whichever that is.
     */
    fun checkName(english: String, arabic: Boolean): String =
        if (arabic) note(english) ?: english.trim() else english.trim()

    /** An unassessed reason, in the language the page is drawing in. Same rule as a note: it is read as part of the result. */
    fun reason(english: String, arabic: Boolean): String =
        if (arabic) note(english) ?: english.trim() else english.trim()

    private fun wallType(display: String): String = when (display.trim()) {
        "Ordinary Shear Wall" -> "حائط قص عادي"
        "Special Shear Wall" -> "حائط قص خاص"
        "Coupled Shear Wall" -> "حائط قص مزدوج"
        else -> display.trim()
    }

    private fun boundaryElement(display: String): String = when (display.trim()) {
        "No Boundary Element Required" -> "لا يحتاج عنصراً حدياً"
        "Standard Boundary Element" -> "عنصر حدي قياسي"
        "Special Confined Boundary Element" -> "عنصر حدي خاص مُحيَّد"
        else -> display.trim()
    }

    /** The reasons the flexure models give for not producing a result. They arrive inside a sentence, so they are worded too. */
    private fun flexureReason(reason: String): String {
        val r = reason.trim()
        return when {
            r == "L/T flanged wall section is not modelled" ->
                "المقطع المشفَّف L/T غير ممثل في هذه الصفحة"
            r == "ductile wall: the end-zone bars are not entered (number per end, diameter and zone length), so the layout the flexure runs on is not known" ->
                "حائط مطيل: تسليح منطقة الطرف غير مُدخل (العدد في كل طرف والقطر وطول المنطقة)، فالتوزيع الذي يعمل عليه الانحناء غير معروف"
            r.startsWith("axial load is above the range solved") ->
                "الحمل المحوري أعلى من المدى المحلول (قرب الضغط الصافي، ولا يُطبق شرط e0 = 0.002 من البند \u200e4-2-1-1\u200e فقرة 7)"
            r == "special wall: placement of the concentrated end steel is not specified" ->
                "حائط خاص: موضع تسليح الطرف المركّز غير محدد"
            r == "no vertical layout satisfies the minimum rho_l with spacing >= 100 mm" ->
                "لا يوجد توزيع رأسي يحقق الحد الأدنى لـ rho_l بمسافة ≥ 100 مم"
            r == "phi Pn is not monotonic in c for this section" ->
                "phi Pn غير مطّرد في c لهذا المقطع"
            else -> r
        }
    }
}
