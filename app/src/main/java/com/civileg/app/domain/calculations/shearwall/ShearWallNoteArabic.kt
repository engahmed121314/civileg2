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
        rule("""^Flexure \(SBC 304-CR-18 22\.2/22\.4, 21\.2\.2\): c = (\S+) mm, a = beta1 c = (\S+) mm, phi = (\S+), phi Mn = (\S+) kN\.m \(Mu = (\S+)\), phi Pn,max = 0\.65 x 0\.80 Po = (\S+) kN\.( Entered strength used as f'c\.)?$""") {
            val strength = if (it.groupValues[7].isNotEmpty()) " والمقاومة المُدخلة مستخدمة كـ f'c." else ""
            "الانحناء (SBC 304-CR-18 22.2/22.4، 21.2.2): c = ${it.groupValues[1]} مم، a = beta1 c = ${it.groupValues[2]} مم، " +
                "phi = ${it.groupValues[3]}، phi Mn = ${it.groupValues[4]} ك.ن.م (Mu = ${it.groupValues[5]})، " +
                "phi Pn,max = 0.65 × 0.80 Po = ${it.groupValues[6]} ك.ن.$strength"
        },
        rule("""^Flexure and axial: (.+)$""") { m ->
            "الانحناء والمحوري: " + flexureReason(m.groupValues[1])
        },

        // ── ECP ─────────────────────────────────────────────────────────────────────────
        rule("""^ECP 203(-\d{4})? §6-5: Walls$""") { "ECP 203 بند 6-5: الحوائط" },
        rule("""^ECP 203(-\d{4})? §6-8: special requirements for resisting earthquake loads$""") {
            "ECP 203 بند 6-8: الاشتراطات الخاصة لمقاومة أحمال الزلازل"
        },
        rule("""^Wall Type: (.+)$""") { "نوع الحائط: " + wallType(it.groupValues[1]) },
        rule("""^Not exempt under 6-5-3-6 \(a\), and this page does not design ordinary wall shear: ECP 203-2025's wall shear provision sits in 6-8-3, whose scope clause limits it to ductile structural walls forming part of the seismic-force-resisting system, and the print gives no wall shear clause outside that section, so the wall's shear capacity is not established here and the next step is the engineer's\.$""") {
            "غير معفى طبقاً للبند 6-5-3-6 (أ)، وهذه الصفحة لا تصمم قص الحوائط العادية: فبند مقاومة القص للحوائط في الكود المصري 203-2025 يقع داخل البند 6-8-3، " +
                "وبند نطاقه يحصره في حوائط القص المطيلية التي تشكل جزءاً من نظام مقاومة الزلازل، ولا يعطي المطبوع بند مقاومة قص للحوائط خارج هذا القسم، " +
                "لذا لا تُثبت مقاومة قص الحائط هنا والخطوة التالية للمهندس."
        },
        rule("""^γc = (\S+), γs = (\S+)$""") { "γc = ${it.groupValues[1]}، γs = ${it.groupValues[2]}" },
        rule("""^Flange: (\S+) × (\S+) mm, effective bw = (\S+) mm$""") {
            "شفة: ${it.groupValues[1]} × ${it.groupValues[2]} مم، العرض الفعال bw = ${it.groupValues[3]} مم"
        },
        rule("""^Neutral axis c = (\S+) mm at Pu = (\S+) kN, a = 0\.8c = (\S+) mm, Mn = (\S+) kN\.m \(Mu = (\S+) kN\.m\)$""") {
            "محور التعادل c = ${it.groupValues[1]} مم عند Pu = ${it.groupValues[2]} ك.ن، a = 0.8c = ${it.groupValues[3]} مم، " +
                "Mn = ${it.groupValues[4]} ك.ن.م (Mu = ${it.groupValues[5]} ك.ن.م)"
        },
        rule("""^Cracking moment \(4-3-1 Eq 4-71\): f_ctr = (\S+) N/mm2 from (.+?), Ig = (\S+) mm4 about the centroid, y_t = (\S+) mm, so Mcr = (\S+) kN\.m; Mn = (\S+) kN\.m against the floor of (\S+) kN\.m that 6-8-3-4 requires, which is the greater of Mcr and Mu\.$""") {
            "عزم التشقق (4-3-1 معادلة 4-71): f_ctr = ${it.groupValues[1]} نيوتن/مم² من ${fCtrBranch(it.groupValues[2])}، " +
                "Ig = ${it.groupValues[3]} مم⁴ حول محور المركز، y_t = ${it.groupValues[4]} مم، إذن Mcr = ${it.groupValues[5]} ك.ن.م؛ " +
                "Mn = ${it.groupValues[6]} ك.ن.م مقابل الحد ${it.groupValues[7]} ك.ن.م الذي يشترطه البند 6-8-3-4، " +
                "وهو الأكبر من Mcr و Mu."
        },
        rule("""^Flexural resistance >= greater of Mcr and Mu \(6-8-3-4\)$""") {
            "مقاومة الانحناء ≥ الأكبر من Mcr و Mu (6-8-3-4)"
        },
        rule("""^Boundary element: (.+?)( \(ACI 18\.10\.6\))?$""") {
            "عنصر حدي: " + boundaryElement(it.groupValues[1])
        },
        rule("""^\s*BE( rebar)?: (\d+)Φ(\d+) @ (\d+) mm$""") {
            "تسليح العنصر الحدي: ${it.groupValues[2]}Φ${it.groupValues[3]} @ ${it.groupValues[4]} مم"
        },
        // Two shapes of the same note: the tie diameter entered, so all four terms are computed and the value is s0;
        // and the diameter blank, so that term is not applied and the value is an upper bound on s0.
        rule("""^\s*Tie spacing s0 \(6-8-2-3-2\): the least of 8 x the smallest longitudinal bar = (\S+) mm, 24 x the tie bar diameter \(not applied: no tie diameter is entered on this page\), half the smallest section dimension = (\S+) mm, and 150 mm\. Of those, (.+?) governs, so (\S+) mm is an upper bound on s0\.$""") {
            "تباعد الكانات s0 (6-8-2-3-2): الأقل من 8 أمثال قطر أصغر سيخ طولي = ${it.groupValues[1]} مم، " +
                "و24 مثل قطر كانة العمود (غير مطبَّق: قطر الكانة غير مُدخل في هذه الصفحة)، " +
                "ونصف أصغر بعد لقطاع العمود = ${it.groupValues[2]} مم، و150 مم. " +
                "الحاكم منها ${tieTerm(it.groupValues[3])}، لذا فإن ${it.groupValues[4]} مم حد أعلى لـ s0."
        },
        rule("""^\s*Tie spacing s0 \(6-8-2-3-2\): the least of 8 x the smallest longitudinal bar = (\S+) mm, 24 x the tie bar diameter = (\S+) mm, half the smallest section dimension = (\S+) mm, and 150 mm\. Of those, (.+?) governs, so s0 = (\S+) mm\.$""") {
            "تباعد الكانات s0 (6-8-2-3-2): الأقل من 8 أمثال قطر أصغر سيخ طولي = ${it.groupValues[1]} مم، " +
                "و24 مثل قطر كانة العمود = ${it.groupValues[2]} مم، " +
                "ونصف أصغر بعد لقطاع العمود = ${it.groupValues[3]} مم، و150 مم. " +
                "الحاكم منها ${tieTerm(it.groupValues[4])}، لذا فإن s0 = ${it.groupValues[5]} مم."
        },
        rule("""^Wall shear \(ECP 203 Eq 6-65\), critical zone: qu = 1\.25 Q/\(bw d\) = (\S+) N/mm2; concrete term 0\.9 ac sqrt\(fcu/gc\) = (\S+) \(ac = (\S+), hw/Lw = (\S+)\); mu_st = (\S+); qumax = (\S+) N/mm2\. Vu entered is taken as the shear from earthquake loads\.$""") {
            "قص الحائط (ECP 203 معادلة 6-65)، المنطقة الحرجة: qu = 1.25 Q/(bw d) = ${it.groupValues[1]} نيوتن/مم²؛ " +
                "حد الخرسانة 0.9 ac √(fcu/gc) = ${it.groupValues[2]} (ac = ${it.groupValues[3]}، hw/Lw = ${it.groupValues[4]})؛ " +
                "mu_st = ${it.groupValues[5]}؛ qumax = ${it.groupValues[6]} نيوتن/مم². القص المُدخل Vu مأخوذ كقص ناتج عن أحمال الزلازل."
        },
        rule("""^Pu = (\S+) kN is below 0\.05 fcu Ac = (\S+) kN, so 6-8-3-5 neglects the concrete term in the critical regions and the design shear is carried by the reinforcement alone\.$""") {
            "Pu = ${it.groupValues[1]} ك.ن أقل من 0.05 fcu Ac = ${it.groupValues[2]} ك.ن، فيُهمل البند 6-8-3-5 حد الخرسانة " +
                "في المناطق الحرجة ويحمل تسليح القص قوى القص التصميمية وحدها."
        },
        rule("""^Pu = (\S+) kN is at or above 0\.05 fcu Ac = (\S+) kN, so 6-8-3-5 does not neglect the concrete term in the critical regions\.$""") {
            "Pu = ${it.groupValues[1]} ك.ن يساوي أو يزيد على 0.05 fcu Ac = ${it.groupValues[2]} ك.ن، فلا يُهمل البند 6-8-3-5 " +
                "حد الخرسانة في المناطق الحرجة."
        },
        rule("""^6-5-2-2-1 also sets a floor of 0\.50 % of the concrete area required by design \(Ac,req\); this page does not compute Ac,req, so that floor is not applied here\.$""") {
            "البند 6-5-2-2-1 يضع كذلك حداً أدنى 0.50 % من مساحة الخرسانة المطلوبة بالتصميم (Ac,req)؛ " +
                "وهذه الصفحة لا تحسب Ac,req، فلا يُطبق ذلك الحد هنا."
        },
        rule("""^Vertical steel minimum \(Table 6-14\): the entered grade takes the 240 column, (\S+) % tension-side steel in bending$""") {
            "الحد الأدنى للتسليح الرأسي (جدول 6-14): الرتبة المُدخلة تأخذ عمود 240، " +
                "بنسبة ${it.groupValues[1]} % تسليحاً على جانب الشد في الانحناء"
        },
        rule("""^Horizontal steel minimum \(6-5-2-2-2\): the entered grade takes the 240 column, (\S+) % of the section$""") {
            "الحد الأدنى للتسليح الأفقي (6-5-2-2-2): الرتبة المُدخلة تأخذ عمود 240، " +
                "بنسبة ${it.groupValues[1]} % من المقطع"
        },
        rule("""^Table 6-14 row: section wholly in compression \(c >= Lw\), minimum 0\.40 % of the section, total of both faces\.$""") {
            "صف جدول 6-14: المقطع في ضغط كامل (c ≥ Lw)، الحد الأدنى 0.40 % من المقطع مجموع الوجهين."
        },
        rule("""^Table 6-14 row: bending \(c = (\S+) mm < Lw\), tension-side steel not less than (\S+) % of the section and the total not less than 0\.40 %\.$""") {
            "صف جدول 6-14: انحناء (c = ${it.groupValues[1]} مم < Lw)، تسليح جانب الشد لا يقل عن ${it.groupValues[2]} % من المقطع " +
                "والمجموع لا يقل عن 0.40 %."
        },
        rule("""^Table 6-14: the stress state of a flanged wall is not derived.*$""") {
            "جدول 6-14: حالة الإجهاد لحائط بشفة غير مُستنتجة (انحناء المقطع المشفَّف غير ممثل في هذه الصفحة)، " +
                "فلا تُفحص نسبة جانب الشد في صف الانحناء؛ والمجموع 0.40 % ينطبق في الصفين الممكنين وهو مفحوص أعلاه."
        },
        rule("""^Table 6-14: no flexure state is established \(the axial load is above the force at a = Lw = (\S+) kN, so the block model has no equilibrium depth\), and no state row is selected\. The total 0\.40 % row above still holds\.$""") {
            "جدول 6-14: لم تُثبت حالة انحناء (الحمل المحوري أعلى من القوة عند a = Lw = ${it.groupValues[1]} ك.ن، " +
                "فلا يوجد عمق تعادل لنموذج الكتلة المستطيلة)، ولم يُختَر أي صف حالة. ويظل صف المجموع 0.40 % أعلاه قائماً."
        },
        rule("""^Cross ties \((.+)\): the distributed vertical steel is (\S+) % of the section, above the 1\.00 % that requires closed hoops\.$""") {
            "الكانات المتقاطعة (${it.groupValues[1]}): التسليح الرأسي الموزع ${it.groupValues[2]} % من مساحة المقطع، " +
                "وهو أعلى من 1.00 % التي تُوجب الحبايات المغلقة."
        },
        rule("""^Cross ties \((.+)\): c = (\S+) mm against Lw = (\S+) mm, so the whole section is in compression, which requires closed hoops\.$""") {
            "الكانات المتقاطعة (${it.groupValues[1]}): c = ${it.groupValues[2]} مم مقابل Lw = ${it.groupValues[3]} مم، " +
                "فالمقطع في ضغط كامل، وهذا يُوجب الحبايات المغلقة."
        },
        rule("""^Cross ties \((.+)\): whether the whole section is in compression could not be determined, because flexure did not run, and closed hoops are required where it is\.$""") {
            "الكانات المتقاطعة (${it.groupValues[1]}): لم يمكن تحديد ما إذا كان المقطع في ضغط كامل، لأن الانحناء لم يُشغَّل، " +
                "والحبايات المغلقة مطلوبة حيث يكون المقطع كذلك."
        },
        rule("""^Closed hoops not less than (\d+) mm or 0\.25 x the vertical bar diameter, whichever is greater, tying the vertical and horizontal steel together on both faces through the wall thickness, at least four points per square metre; this page does not schedule them\.$""") {
            "حبايات مغلقة لا يقل قطرها عن ${it.groupValues[1]} مم أو 0.25 من قطر التسليح الرأسي أيهما أكبر، " +
                "تربط التسليح الرأسي والأفقي معاً على جانبي الحائط مخترقة سمك الحائط، بواقع أربع نقاط على الأقل في المتر المسطح؛ " +
                "وهذه الصفحة لا تُدرجها في مخرجاتها."
        },
        rule("""^bw >= hu/10 \(ECP 203(-\d{4})? 6-8-3-2\): hu = (\S+) mm, hu/10 = (\S+) mm, bw = (\S+) mm$""") {
            "bw ≥ hu/10 (ECP 203 بند 6-8-3-2): hu = ${it.groupValues[2]} مم، hu/10 = ${it.groupValues[3]} مم، bw = ${it.groupValues[4]} مم"
        },
        rule("""^Wall shear capacity \(ECP Eq 6-65\): effective depth d not entered \(the code gives no wall d for qu = Q/\(bw d\), Eq 4-24\)$""") {
            "سعة قص الحائط (ECP معادلة 6-65): العمق الفعال d غير مُدخل " +
                "(والكود لا يعطي عمقاً للحائط في qu = Q/(bw d)، معادلة 4-24)"
        },
        rule("""^Wall thickness bw >= hu/10 \(ECP 203(-\d{4})? 6-8-3-2\): clear storey height hu not entered$""") {
            "سمك الحائط bw ≥ hu/10 (ECP 203 بند 6-8-3-2): ارتفاع الدور الصافي hu غير مُدخل"
        },
        rule("""^Flexure capacity: (.+)$""") { "سعة الانحناء: " + flexureReason(it.groupValues[1]) },
        rule("""^Coupling beam: not designed on this page \(the wall itself is designed; the beam between the walls is not part of this page's output\)\. """ +
            """ECP 203-2025 6-8-3-7 prints rules for it, none of which this page checks: the span to depth limit, the diagonal reinforcement route and its bar requirements\.$""") {
            "كمرة الربط: لا تُصمم في هذه الصفحة (الحائط نفسه مصمم؛ والكمرة بين الحائطين ليست من مخرجات هذه الصفحة). " +
                "يورد البند 6-8-3-7 من الكود المصري 203-2025 اشتراطات لها لا تفحص هذه الصفحة أياً منها: حد نسبة البحر إلى العمق، وطريقة التسليح القطري ومتطلبات أسياخه."
        },
        rule("""^End-zone vertical steel \(As,req <= As,prov\)$""") {
            "تسليح منطقة الطرف الرأسي (As,req ≤ As,prov)"
        },

        // ── ACI ─────────────────────────────────────────────────────────────────────────
        rule("""^ACI 318: Shear Wall Design$""") { "ACI 318: تصميم حوائط القص" },
        rule("""^φ_flex = (\S+), φ_comp = (\S+), φ_shear = (\S+)$""") {
            "φ_flex = ${it.groupValues[1]}، φ_comp = ${it.groupValues[2]}، φ_shear = ${it.groupValues[3]}"
        },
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
        rule("""^φPn = (\S+) kN \(Pu = (\S+) kN\)$""") {
            "φPn = ${it.groupValues[1]} ك.ن (Pu = ${it.groupValues[2]} ك.ن)"
        },
        rule("""^Neutral axis c = (\S+) mm, a = β1×c = (\S+) mm$""") {
            "محور التعادل c = ${it.groupValues[1]} مم، a = β1 × c = ${it.groupValues[2]} مم"
        },
        rule("""^ACI 318-14 evaluated from SBC 304-CR-18 text(: .*)?$""") {
            "ACI 318-14 مُقيَّم من نص SBC 304-CR-18"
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
        rule("""^Coupling beam \(ACI 318-14 18\.10\.7\): the beam demand is not computed from the wall analysis, so 18\.10\.7\.1 to 18\.10\.7\.3 are not checked$""") {
            "كمرة الربط (ACI 318-14 بند 18.10.7): الطلب على الكمرة لا يُحسب من تحليل الحائط، فلا تُفحص البنود 18.10.7.1 إلى 18.10.7.3"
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
        // 21.2.4.1: the factor is now chosen by a condition, so the note carries the clause, the factor it produced and
        // the formation behind it. Two shapes, one per branch, and the branch that sized the steel says so.
        rule("""^Wall shear, (SBC 304-CR-18 11\.5\.4|SBC 304-CR-18 18\.10\.4|ACI 318-14 via SBC 304): d = 0\.8 lw = (\S+) mm, Vn = (\S+) kN \(cap (\S+) kN\), phi\*Vn\((\S+)\) = (\S+) kN vs Vu = (\S+) kN\. Entered strength used as f'c, lambda = 1\..*SBC 304-CR-18 21\.2\.4\.1: Vn = (\S+) kN is below the shear at the nominal moment strength, Mn x Vu / Mu = (\S+) x (\S+) / (\S+) = (\S+) kN, so phi = 0\.60, and the steel was sized at 0\.60 because the condition held at the 0\.75 design\.$""") {
            "قص الحائط، ${it.groupValues[1]}: d = 0.8 lw = ${it.groupValues[2]} مم، Vn = ${it.groupValues[3]} ك.ن (الحد ${it.groupValues[4]} ك.ن)، " +
                "phi*Vn(${it.groupValues[5]}) = ${it.groupValues[6]} ك.ن مقابل Vu = ${it.groupValues[7]} ك.ن. المقاومة المُدخلة مستخدمة كـ f'c، lambda = 1. " +
"البند SBC 304-CR-18 21.2.4.1: Vn = ${it.groupValues[8]} ك.ن أقل من القص عند مقاومة العزم الاسمية، " +
                "Mn x Vu / Mu = ${it.groupValues[9]} × ${it.groupValues[10]} / ${it.groupValues[11]} = ${it.groupValues[12]} ك.ن، " +
                "لذا phi = 0.60، وصُمم التسليح على 0.60 لأن الشرط تحقق عند تصميم 0.75."
        },
        rule("""^Wall shear, (SBC 304-CR-18 11\.5\.4|SBC 304-CR-18 18\.10\.4|ACI 318-14 via SBC 304): d = 0\.8 lw = (\S+) mm, Vn = (\S+) kN \(cap (\S+) kN\), phi\*Vn\((\S+)\) = (\S+) kN vs Vu = (\S+) kN\. Entered strength used as f'c, lambda = 1\..*SBC 304-CR-18 21\.2\.4\.1 evaluated: Vn = (\S+) kN is not below the shear at the nominal moment strength, Mn x Vu / Mu = (\S+) x (\S+) / (\S+) = (\S+) kN, so phi = 0\.75\.$""") {
            "قص الحائط، ${it.groupValues[1]}: d = 0.8 lw = ${it.groupValues[2]} مم، Vn = ${it.groupValues[3]} ك.ن (الحد ${it.groupValues[4]} ك.ن)، " +
                "phi*Vn(${it.groupValues[5]}) = ${it.groupValues[6]} ك.ن مقابل Vu = ${it.groupValues[7]} ك.ن. المقاومة المُدخلة مستخدمة كـ f'c، lambda = 1. " +
"البند SBC 304-CR-18 21.2.4.1 مُقيَّم: Vn = ${it.groupValues[8]} ك.ن ليس أقل من القص عند مقاومة العزم الاسمية، " +
                "Mn x Vu / Mu = ${it.groupValues[9]} × ${it.groupValues[10]} / ${it.groupValues[11]} = ${it.groupValues[12]} ك.ن، " +
                "لذا phi = 0.75."
        },
        rule("""^Special/coupled wall shear \(SBC 304 18\.10\.4, phi per 21\.2\.4\.1\): phi could not be selected\. 21\.2\.4\.1 needs the shear at the nominal moment strength, and that needs a nominal moment strength at the entered axial load and a non-zero design moment: (this engine computes no nominal moment strength for this wall|the entered design moment is zero), so the 0\.60 case is not covered by this result and no row is reported\.$""") {
            val why = if (it.groupValues[1].startsWith("this engine"))
                "فهذا المحرك لا يحسب مقاومة عزم اسمية لهذا الحائط" else "فعزم التصميم المُدخل يساوي صفراً"
            "قص الحائط الخاص/المزدوج (SBC 304 18.10.4، ومعامل phi وفق 21.2.4.1): تعذّر اختيار phi. " +
                "البند 21.2.4.1 يحتاج القص عند مقاومة العزم الاسمية، وذلك يحتاج مقاومة عزم اسمية عند القوة المحورية المُدخلة وعزماً تصميماً لا يساوي صفراً: " +
                why + "، لذا لا تغطي هذه النتيجة حالة 0.60 ولا يُعرض صف."
        },
        rule("""^Wall shear, (SBC 304-CR-18 11\.5\.4|SBC 304-CR-18 18\.10\.4|ACI 318-14 via SBC 304): d = 0\.8 lw = (\S+) mm, Vn = (\S+) kN \(cap (\S+) kN\), phi\*Vn\(0\.75\) = (\S+) kN vs Vu = (\S+) kN\. Entered strength used as f'c, lambda = 1\.( .*)?$""") {
            val groupCap = if (it.groupValues[7].isNotEmpty()) {
                " ويُؤخذ الحائط كأحد مقاطع رأسية تشترك في قوة أفقية واحدة، فيحكم حد المجموعة 0.66 Acv (18.10.4.4)؛ " +
                    "ولا يُطبق حد المقطع الواحد 0.83 Acw من البند نفسه."
            } else ""
            "قص الحائط، ${it.groupValues[1]}: d = 0.8 lw = ${it.groupValues[2]} مم، Vn = ${it.groupValues[3]} ك.ن " +
                "(الحد ${it.groupValues[4]} ك.ن)، phi·Vn(0.75) = ${it.groupValues[5]} ك.ن مقابل Vu = ${it.groupValues[6]} ك.ن. " +
                "المقاومة المُدخلة مستخدمة كـ f'c، و lambda = 1.$groupCap"
        },
        rule("""^Special/coupled wall shear \(SBC 304 18\.10\.4, phi per 21\.2\.4\.1\): phi = 0\.75 used\. 21\.2\.4\.1 sets phi = 0\.60 where the nominal shear strength is less than the shear at the nominal moment strength; that shear is not computed here, so the 0\.60 case is not covered by this result and no row is reported\.$""") {
            "قص حائط خاص/مزدوج (SBC 304 بند 18.10.4، و phi حسب 21.2.4.1): استُخدم phi = 0.75. " +
                "والبند 21.2.4.1 يضع phi = 0.60 حيث تقل مقاومة القص الاسمية عن القص عند مقاومة العزم الاسمية؛ " +
                "وهذا القص غير محسوب هنا، فلا تغطي هذه النتيجة حالة 0.60 ولا يُعرض لها صف."
        },
        rule("""^Slenderness: no SBC 304 slenderness limit is applied on this page$""") {
            "النحافة: لا يُطبق حد نحافة من SBC 304 في هذه الصفحة"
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
        rule("""^Wall shear \(SBC 304 11\.5\.4\): Vu exceeds the 0\.83 sqrt\(f'c\) h d limit or inputs invalid; see check row$""") {
            "قص الحائط (SBC 304 بند 11.5.4): Vu يتجاوز حد 0.83 √f'c · h · d أو أن المدخلات غير صحيحة؛ راجع صف الفحص"
        },
        rule("""^Wall shear Vu <= phi Vn \((.+)\)$""") { "قص الحائط Vu ≤ phi Vn (${it.groupValues[1]})" },
        rule("""^Cross ties not required \((.+)\)$""") { "الكانات المتقاطعة غير مطلوبة (${it.groupValues[1]})" },

        // ── check names ─────────────────────────────────────────────────────────────────
        rule("""^Flexure Mu <= Mn \(strain compatibility\)$""") { "الانحناء: Mu ≤ Mn (توافق التشكّل)" },
        rule("""^Axial load within what the block model carries in compression \(ECP 4-2-1-1\)$""") {
            "الحمل المحوري داخل ما يحمله نموذج الكتلة في الضغط (ECP بند 4-2-1-1)"
        },
        rule("""^Wall shear qu <= qumax \(Eq 6-65\)$""") { "قص الحائط: qu ≤ qumax (معادلة 6-65)" },
        rule("""^Minimum wall thickness 120 mm \(6-5-1 item 1\)$""") { "أقل سمك للحائط 120 مم (بند 6-5-1 فقرة 1)" },
        rule("""^Vertical steel, total of both faces \(Table 6-14\)$""") { "التسليح الرأسي، مجموع الوجهين (جدول 6-14)" },
        rule("""^Tension-side vertical steel \(Table 6-14, bending\)$""") { "التسليح الرأسي على جانب الشد (جدول 6-14، انحناء)" },
        rule("""^Thickness \(hu/bw <= 10\)$""") { "السمك (hu/bw ≤ 10)" },
        rule("""^Flexure \(Mu/φMn\)$""") { "الانحناء (Mu/φMn)" },
        rule("""^Axial \(Pu/φPn\)$""") { "المحوري (Pu/φPn)" },
        rule("""^Flexure Mu <= phi Mn \((ACI 318-14 via SBC 304|SBC) 22\.4\)$""") {
            "الانحناء: Mu ≤ phi Mn (${it.groupValues[1]} بند 22.4)"
        },
        rule("""^Axial Pu <= phi Pn,max \((ACI 318-14 via SBC 304|SBC) 22\.4\.2\.1\)$""") {
            "المحوري: Pu ≤ phi Pn,max (${it.groupValues[1]} بند 22.4.2.1)"
        },

        // ── the vertical-steel demand search (6-5-2-1-1 (أ)) ─────────────────────────────
        rule("""^Vertical steel basis \(6-5-2-1-1 \(a\)\): the wall section is designed as a column section under """ +
            """bending moment accompanied by axial compression, and the distributed vertical bars are sized from the """ +
            """entered moment by the strain-compatibility section design this page applies\.$""") {
            "أساس التسليح الرأسي (6-5-2-1-1 (أ)): يُصمم قطاع الحائط كقطاع عمود معرض لعزوم انحناء مصحوبة بقوى " +
                "ضغط محورية، ويُحدد التسليح الرأسي الموزع من العزم المُدخل بطريقة تصميم القطاع بالانفعالات التي " +
                "تطبقها هذه الصفحة."
        },
        rule("""^Vertical steel search: the least layout covering Mu = (\S+) kN\.m, widest spacing and smallest bar """ +
            """first, over Φ(\d+) to Φ(\d+) mm at (\S+) mm spacing steps from (\S+) mm down to (\S+) mm; """ +
            """(\d+)Φ(\d+) @ (\d+) mm gives Mn = (\S+) kN\.m\. The searched range and the order are this app's choice """ +
            """\(no clause read here sets a maximum distributed bar diameter\), and the flexure row above is """ +
            """this layout's own capacity rather than a second opinion\.$""") {
            val g = it.groupValues
            "بحث التسليح الرأسي: أقل توزيع يغطي Mu = ${g[1]} ك.ن.م، بالأولوية للتباعد الأوسع ثم أقل قطر، " +
                "على الأقطار Φ${g[2]} إلى Φ${g[3]} مم بخطوات تباعد ${g[4]} مم من ${g[5]} مم حتى ${g[6]} مم؛ " +
                "${g[7]}Φ${g[8]} @ ${g[9]} مم يعطي Mn = ${g[10]} ك.ن.م. المدى المبحوث وترتيبه اختيار هذا التطبيق " +
                "(ولا يضع أي بند مقروء هنا حداً أقصى لقطر التسليح الموزع)، وسطر الانحناء أعلاه هو مقاومة هذا " +
                "التوزيع نفسه وليس رأياً ثانياً."
        },
        rule("""^Vertical steel search: no layout in the searched range covers Mu = (\S+) kN\.m\. The largest this """ +
            """page can place, (\d+)Φ(\d+) @ (\d+) mm, gives Mn = (\S+) kN\.m; the section or the load has to change, """ +
            """or the vertical steel has to be given outside this page\.$""") {
            val g = it.groupValues
            "بحث التسليح الرأسي: لا يوجد توزيع في المدى المبحوث يغطي Mu = ${g[1]} ك.ن.م. أكبر توزيع تستطيع " +
                "هذه الصفحة وضعه، ${g[2]}Φ${g[3]} @ ${g[4]} مم، يعطي Mn = ${g[5]} ك.ن.م؛ يجب تغيير القطاع أو " +
                "الحمل، أو إعطاء التسليح الرأسي خارج هذه الصفحة."
        }
    )

    /**
     * The Arabic for one engine note, or null when the line is not to be shown. A note no rule covers is
     * returned unchanged rather than lost; the coverage test is what stops an engine note reaching that state.
     */
    fun note(english: String): String? {
        val text = english.trim()
        if (text.isEmpty()) return null
        if (HIDDEN.any { it.matches(text) }) return null
        // The rules are tried first, and the "already Arabic" early exit is gone with them. It tested for any Arabic
        // character, and an English sentence that cites an Arabic item letter - "6-5-3-6 (أ)" - carries one, so the
        // whole line was treated as translated and printed in English on the Arabic page. A rule that matches is now
        // authoritative; a line no rule matches is returned as it stands, Arabic or not, which is what the early exit
        // did for every other case anyway.
        for (r in RULES) {
            val m = r.re.matchEntire(text) ?: continue
            return r.ar(m)
        }
        return text
    }

    fun notes(english: List<String>): List<String> = english.mapNotNull { note(it) }

    /** A safety check's name. The page prints these on their own row, so an English name is a visible defect. */
    fun checkName(english: String): String = note(english) ?: english.trim()

    /** An unassessed reason. Same rule as a note: it is read as part of the result. */
    fun reason(english: String): String = note(english) ?: english.trim()

    private fun wallType(display: String): String = when (display.trim()) {
        "Ordinary Shear Wall" -> "حائط قص عادي"
        "Special Shear Wall" -> "حائط قص خاص"
        "Coupled Shear Wall" -> "حائط قص مزدوج"
        else -> display.trim()
    }

    /** The s0 terms the tie-spacing note names, in the clause's own words. */
    private fun tieTerm(english: String): String = when (english.trim()) {
        "8 x the smallest longitudinal bar" -> "8 أمثال قطر أصغر سيخ طولي"
        "24 x the tie bar diameter" -> "24 مثل قطر كانة العمود"
        "half the smallest section dimension" -> "نصف أصغر بعد لقطاع العمود"
        "150 mm" -> "150 مم"
        else -> english.trim()
    }


    /** Which printed branch of Eq 4-71 the cracking stress took, in Arabic. */
    private fun fCtrBranch(english: String): String = when (english.trim()) {
        "Eq 4-71-b, fy 500 or below" -> "معادلة 4-71-b، fy تساوي 500 أو أقل"
        "Eq 4-71-c, fy above 500" -> "معادلة 4-71-c، fy تزيد على 500"
        else -> english.trim()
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
                "الحمل المحوري أعلى من المدى المحلول (قرب الضغط الصافي، ولا يُطبق شرط e0 = 0.002 من البند 4-2-1-1 فقرة 7)"
            r == "special wall: placement of the concentrated end steel is not specified" ->
                "حائط خاص: موضع تسليح الطرف المركّز غير محدد"
            r == "no vertical layout satisfies rho_l >= 0.0025 with spacing >= 100 mm" ->
                "لا يوجد توزيع رأسي يحقق rho_l ≥ 0.0025 بمسافة ≥ 100 مم"
            r == "phi Pn is not monotonic in c for this section" ->
                "phi Pn غير مطّرد في c لهذا المقطع"
            else -> r
        }
    }
}
