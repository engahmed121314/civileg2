package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.StoreyDriftRow
import java.util.Locale

/**
 * The displacement chain of ECP 201-2012 clause 8-7-4, and the storey drifts it produces.
 *
 * The chain, in the code's own order (clause 8-7-4):
 *  - dc is the displacement of a point computed with the DESIGN response spectrum (8-7-4 item 1, per 8-4-2-5).
 *    This engine's equivalent-SDOF roof displacement is that quantity at the roof.
 *  - ds = 0.7 R dc (Eq. 8-25), R being the response modification factor of Table 8-أ of Annex 8-A, and ds may not
 *    exceed the displacement computed with the ELASTIC horizontal spectrum of 8-4-2-2 (8-7-4 item 1, last line).
 *  - dr is the difference between the average lateral movement at the top of a storey and at its bottom (the
 *    definition of dr under 8-7-4), which on the shape below is ds at the level minus ds at the level under it.
 *
 * The shape: 8-7-2-3-3 item 1 expressly permits approximating the fundamental-mode displacements
 * with horizontal displacements increasing linearly over the full height of the building, and Eq. 8-17 then
 * distributes the forces as Fi = Fb ui Wi / sum(uj Wj) on those displacements. This app's distribution takes
 * ui = Hi, so the linear shape is already the shape its forces are distributed on, and the same shape gives the
 * storey drifts. It is still not a structural analysis, and every note produced here says so.
 */
object ECPStoreyDrift {

    /** The whole chain: one row per storey, and the roof-level anchors it was built from, all in mm. */
    data class Chain(
        val rows: List<StoreyDriftRow>,
        val roofDcMm: Double,
        /** 0.7 R dc at the roof, before the elastic-spectrum upper bound. */
        val roofDsUncappedMm: Double,
        /** The elastic-spectrum roof displacement: the upper bound of 8-7-4. */
        val roofElasticMm: Double,
        /** ds actually used at the roof: the smaller of the two above. */
        val roofDsMm: Double,
        val capGoverned: Boolean,
        val heightM: Double
    ) {
        val maxDrMm: Double get() = rows.maxOfOrNull { it.drMm } ?: 0.0

        /** The storey carrying the largest drift: the one a limit is checked at first. */
        val governing: StoreyDriftRow? get() = rows.maxByOrNull { it.drMm }
    }

    /**
     * Builds the chain on the linear shape of 8-7-2-3-3.
     *
     * @param roofDcMm dc at the roof, mm: the design-spectrum displacement the engine already reports.
     * @param roofDsUncappedMm 0.7 R dc at the roof, mm, with R from Table 8-أ of Annex 8-A.
     * @param roofElasticMm the roof displacement from the elastic horizontal spectrum, mm (8-4-2-2).
     * @param levelHeightsM each floor level's height above the base, m, ascending, the last being the building
     *        height. Returns null when any of these cannot carry the chain, so the caller can say why instead of
     *        printing a drift built on unusable levels.
     */
    fun chain(
        roofDcMm: Double,
        roofDsUncappedMm: Double,
        roofElasticMm: Double,
        levelHeightsM: List<Double>
    ): Chain? {
        if (levelHeightsM.isEmpty()) return null
        if (levelHeightsM.any { !it.isFinite() || it <= 0.0 }) return null
        if (levelHeightsM.zipWithNext().any { (below, above) -> above <= below }) return null
        if (!roofDcMm.isFinite() || roofDcMm <= 0.0) return null
        if (!roofDsUncappedMm.isFinite() || roofDsUncappedMm <= 0.0) return null
        if (!roofElasticMm.isFinite() || roofElasticMm <= 0.0) return null

        val h = levelHeightsM.last()
        // Both ds and its upper bound scale with the level height on a linear shape, so one comparison at the roof
        // decides every storey and the drifts scale with it.
        val roofDs = minOf(roofDsUncappedMm, roofElasticMm)

        var levelUnder = 0.0
        var dsUnder = 0.0
        val rows = levelHeightsM.mapIndexed { index, level ->
            val row = StoreyDriftRow(
                storey = index + 1,
                levelHeightM = level,
                storeyHeightM = level - levelUnder,
                dcMm = roofDcMm * level / h,
                dsMm = roofDs * level / h,
                drMm = (roofDs * level / h) - dsUnder
            )
            levelUnder = level
            dsUnder = row.dsMm
            row
        }

        return Chain(
            rows = rows,
            roofDcMm = roofDcMm,
            roofDsUncappedMm = roofDsUncappedMm,
            roofElasticMm = roofElasticMm,
            roofDsMm = roofDs,
            capGoverned = roofDsUncappedMm > roofElasticMm,
            heightM = h
        )
    }

    /** The sentence that goes on the result: what the chain is and what it is not. */
    fun basis(chain: Chain, r: Double): Pair<String, String> {
        val governing = chain.governing
        val storey = governing?.storey ?: 0
        val maxDr = governing?.drMm ?: 0.0
        val storeyH = governing?.storeyHeightM ?: 0.0
        val ar = String.format(
            Locale.US,
            "الإزاحة التصميمية ds = 0.7 R dc (بند \u200e8-7-4\u200e، معادلة \u200e8-25\u200e) وR = %.2f من الجدول 8-أ قبل تخفيض 85%% " +
                "الذي حُسب به القص، وdc من الطيف التصميمي. ds عند القمة = %.1f مم قبل الحد الأعلى، وحدُّها الأعلى " +
                "الإزاحة من الطيف المرن %.1f مم (بند \u200e8-4-2-2\u200e)%s. حُسبت إزاحات المستويات والإزاحة النسبية للدور " +
                "على الشكل الخطي المتزايد على كامل الارتفاع الذي يسمح به البند \u200e8-7-2-3-3\u200e (وهو الشكل نفسه الذي " +
                "توزَّع به القوى، معادلة \u200e8-17\u200e)، وليس على تحليل إنشائي. أقصى إزاحة نسبية dr = %.1f مم في الدور %d " +
                "(h = %.0f مم)",
            r, chain.roofDsUncappedMm, chain.roofElasticMm,
            if (chain.capGoverned) " فحكم الحد الأعلى وصارت ds = %.1f مم".format(Locale.US, chain.roofDsMm) else "",
            maxDr, storey, storeyH * 1000.0
        )
        val en = String.format(
            Locale.US,
            "Design displacement ds = 0.7 R dc (8-7-4, Eq. 8-25) with R = %.2f from Table 8-أ, before the 85%% " +
                "reduction the base shear was computed with, and dc from the design spectrum. ds at the roof = %.1f mm " +
                "before the upper bound, and its upper bound is the elastic-spectrum displacement %.1f mm (8-4-2-2)%s. " +
                "The level displacements and the storey drifts are computed on the horizontal displacements increasing " +
                "linearly over the full height that 8-7-2-3-3 permits (the same shape the forces are distributed on, " +
                "Eq. 8-17), not on a structural analysis. Largest storey drift dr = %.1f mm at storey %d (h = %.0f mm)",
            r, chain.roofDsUncappedMm, chain.roofElasticMm,
            if (chain.capGoverned) ", which governed and made ds = %.1f mm".format(Locale.US, chain.roofDsMm) else "",
            maxDr, storey, storeyH * 1000.0
        )
        return ar to en
    }

    /**
     * The four cases of ECP 201-2012 8-8-2-2 items 2 to 5 for the P-Delta sensitivity
     * coefficient theta = Ptot dr / (Vtot h) of Eq. 8-29. The print states theta <= 0.10 in item 2 and
     * 0.10 <= theta <= 0.20 in item 3, so the two meet at exactly 0.10; the boundary is read as item 2 states it,
     * where the second-order effects need not be considered at all.
     */
    enum class ThetaBand {
        /** theta <= 0.10: second-order (P-Delta) effects need not be considered (8-8-2-2 item 2). */
        NEGLIGIBLE,

        /** 0.10 < theta <= 0.20: may be taken approximately by multiplying the seismic forces by 1/(1-theta) (item 3). */
        AMPLIFY,

        /** 0.20 < theta <= 0.30: the analysis must be carried out with a P-Delta method (item 4). */
        PDELTA_ANALYSIS,

        /** theta > 0.30: not permitted (item 5). */
        NOT_PERMITTED
    }

    /** Which of the code's four cases a theta falls in. */
    fun band(theta: Double): ThetaBand = when {
        !theta.isFinite() -> ThetaBand.NOT_PERMITTED
        theta <= 0.10 -> ThetaBand.NEGLIGIBLE
        theta <= 0.20 -> ThetaBand.AMPLIFY
        theta <= 0.30 -> ThetaBand.PDELTA_ANALYSIS
        else -> ThetaBand.NOT_PERMITTED
    }

    /**
     * Fills each storey with Vtot, Ptot and theta from Eq. 8-29, keeping the drifts the chain produced.
     *
     * @param floorWeightsKn the weight of each storey, in the same order as the chain's rows.
     * @param storeyShearsKn the shear in each storey from the distribution the page used, same order.
     * Returns null when the weights or shears cannot carry the check (wrong count, a non-positive shear), so the
     * caller says why instead of printing a coefficient built on nothing.
     */
    fun stability(chain: Chain, floorWeightsKn: List<Double>, storeyShearsKn: List<Double>): Chain? {
        val n = chain.rows.size
        if (floorWeightsKn.size != n || storeyShearsKn.size != n) return null
        if (floorWeightsKn.any { !it.isFinite() || it <= 0.0 }) return null
        if (storeyShearsKn.any { !it.isFinite() || it <= 0.0 }) return null

        var weightAbove = 0.0
        val above = DoubleArray(n)
        for (i in n - 1 downTo 0) {
            weightAbove += floorWeightsKn[i]
            above[i] = weightAbove
        }
        val rows = chain.rows.mapIndexed { i, row ->
            val shear = storeyShearsKn[i]
            val hMm = row.storeyHeightM * 1000.0
            row.copy(
                shearKn = shear,
                weightAboveKn = above[i],
                theta = if (shear > 0.0 && hMm > 0.0) above[i] * row.drMm / (shear * hMm) else 0.0
            )
        }
        return chain.copy(rows = rows)
    }

    /** The storey carrying the largest theta: the one the code's four cases are read at first. */
    fun governingTheta(chain: Chain): StoreyDriftRow? =
        chain.rows.filter { it.theta != null }.maxByOrNull { it.theta!! }

    /**
     * The sentence that goes on the result: theta at its governing storey, the numbers under it, and which of the
     * code's four cases it falls in. It says what this page does not do with that number, because the code's
     * remedies - amplifying the forces by 1/(1-theta), or a P-Delta analysis - are design actions this page
     * does not perform.
     */
    fun thetaNote(chain: Chain, inScope: Boolean = true): Pair<String, String> {
        val row = governingTheta(chain) ?: return "" to ""
        val theta = row.theta ?: return "" to ""
        val b = band(theta)
        val arCase = when (b) {
            ThetaBand.NEGLIGIBLE ->
                if (inScope) "فإذا تحققت شروط البند \u200e8-7-3-2-1\u200e (وهذه الصفحة لا تؤكدها) فهو لا يوجب أخذ التأثيرات الثانوية (P-Δ) في الاعتبار (فقرة 2)"
                else "وهو يقع في نطاق الفقرة 2، لكن الطريقة خارج نطاقها المقرر (انظر ملاحظة النطاق)، فهذا ليس حكماً بإمكان إهمال التأثيرات الثانوية"
            ThetaBand.AMPLIFY ->
                if (inScope) "وإذا تحققت شروط البند \u200e8-7-3-2-1\u200e (وهذه الصفحة لا تؤكدها) فيمكن أخذ التأثيرات الثانوية تقريبياً بضرب قوى الزلزال في المعامل 1/(1-θ) = %.3f (فقرة 3)، وهذه " +
                    "الصفحة لا تضرب القوى ولا تعدّل القص القاعدي بهذا المعامل"
                else "وهي تقع في نطاق الفقرة 3، لكن الطريقة خارج نطاقها المقرر (انظر ملاحظة النطاق)، فلا يُعرض معامل تكبير، والصفحة لا تضرب القوى"
            ThetaBand.PDELTA_ANALYSIS ->
                "وبافتراض شروط البند \u200e8-7-3-2-1\u200e (وهذه الصفحة لا تؤكدها) يجب أن يتم التحليل بطريقة P-Δ (فقرة 4)، وهذه الصفحة لا تجري تحليل P-Δ"
            ThetaBand.NOT_PERMITTED ->
                "وإن تحققت شروط البند \u200e8-7-3-2-1\u200e (وهذه الصفحة لا تؤكدها) فهو يزيد على 0.30 الذي لا يسمح به الكود (فقرة 5)"
        }
        val enCase = when (b) {
            ThetaBand.NEGLIGIBLE ->
                if (inScope) "so, if the conditions of 8-7-3-2-1 hold (this page does not confirm regularity), the second-order (P-Delta) effects need not be considered (item 2)"
                else "which falls in the band of item 2, but the method is outside its stated scope (see the scope note), so this is not a finding that second-order effects may be neglected"
            ThetaBand.AMPLIFY ->
                if (inScope) "so, if the conditions of 8-7-3-2-1 hold (this page does not confirm regularity), they may be taken approximately by multiplying the seismic forces by 1/(1-theta) = %.3f (item 3); " +
                    "this page does not amplify the forces or change the base shear by that factor"
                else "which falls in the band of item 3, but the method is outside its stated scope (see the scope note), so no factor is offered; this page does not amplify the forces"
            ThetaBand.PDELTA_ANALYSIS ->
                "so, taking the conditions of 8-7-3-2-1 as given (this page does not confirm them), the analysis must be carried out with a P-Delta method (item 4); this page does not run a P-Delta analysis"
            ThetaBand.NOT_PERMITTED ->
                "which, if the conditions of 8-7-3-2-1 hold (this page does not confirm them), is above the 0.30 the code does not permit (item 5)"
        }
        val factor = if (theta < 1.0) 1.0 / (1.0 - theta) else Double.POSITIVE_INFINITY
        val ar = String.format(
            Locale.US,
            "معامل حساسية الإزاحة النسبية θ = Ptot dr / (Vtot h) (بند \u200e8-8-2-2\u200e، معادلة \u200e8-29\u200e): Ptot وزن ما هو أعلى " +
                "الدور، وVtot قص الدور من توزيع القوى في هذه الصفحة، وdr من الشكل الخطي أعلاه. أقصى قيمة θ = %.3f في " +
                "الدور %d (Ptot = %.1f كيلونيوتن، Vtot = %.1f كيلونيوتن، dr = %.1f مم، h = %.0f مم)، " +
                arCase.format(Locale.US, factor),
            theta, row.storey, row.weightAboveKn, row.shearKn, row.drMm, row.storeyHeightM * 1000.0
        )
        val en = String.format(
            Locale.US,
            "P-Delta sensitivity coefficient theta = Ptot dr / (Vtot h) (8-8-2-2, Eq. 8-29): Ptot is the weight at " +
                "and above the storey, Vtot the storey shear from the distribution this page used, and dr the drift " +
                "of the linear shape above. Largest theta = %.3f at storey %d (Ptot = %.1f kN, Vtot = %.1f kN, " +
                "dr = %.1f mm, h = %.0f mm), " + enCase.format(Locale.US, factor),
            theta, row.storey, row.weightAboveKn, row.shearKn, row.drMm, row.storeyHeightM * 1000.0
        )
        return ar to en
    }

    /**
     * The three cases of 8-8-3-2, in the clause's own words.
     *
     * Cases (أ) and (ب) classify the STRUCTURAL elements of the building; only case (ج) is about the
     * non-structural ones. The page therefore asks for a description of the structure and derives the case from it,
     * instead of offering the three limits as a pick. While it was a pick, a building with brittle non-ductile
     * structural elements could be given case (ج)'s 0.0100 h, which the clause gives to a ductile structure whose
     * non-structural elements are fixed so they do not interfere with its movement.
     */
    enum class DriftCase(
        val displayName: String,
        val displayNameAr: String,
        /** The 8-30 / 8-31 / 8-32 limit as a fraction of the storey height h. */
        val limitRatio: Double,
        /** The equation the print states the limit in. */
        val equation: String
    ) {
        BRITTLE_STRUCTURAL(
            "brittle non-ductile structural elements, such as unreinforced masonry buildings (Eq. 8-30)",
            "عناصر إنشائية غير مطيلة هشة، مثل المباني الطوب غير المسلحة (معادلة \u200e8-30\u200e)",
            0.0050,
            "8-30"
        ),
        DUCTILE_STRUCTURAL(
            "ductile structural elements (Eq. 8-31)",
            "عناصر إنشائية مطيلة (معادلة \u200e8-31\u200e)",
            0.0075,
            "8-31"
        ),
        NON_INTERFERING(
            "non-structural elements fixed so they do not interfere with the structural movement of the building (Eq. 8-32)",
            "عناصر غير إنشائية مثبتة بحيث تمنع التداخل مع الحركة الإنشائية للمبنى (معادلة \u200e8-32\u200e)",
            0.0100,
            "8-32"
        )
    }

    /** The structural elements, which are the first thing 8-8-3-2 asks about the building. */
    enum class StructuralElements(val displayName: String, val displayNameAr: String) {
        DUCTILE("Ductile", "مطيلة"),
        BRITTLE_NON_DUCTILE(
            "Brittle and non-ductile, such as unreinforced masonry",
            "غير مطيلة هشة، مثل المباني الطوب غير المسلحة"
        )
    }

    /**
     * The description of the structure that 8-8-3-2 classifies, and the case it yields.
     *
     * The second question is put only to a ductile structure: a brittle non-ductile structure is case (أ) whatever
     * its non-structural elements are, because that case's limit protects the structural elements themselves.
     * Nothing is defaulted - while an answer is missing [driftCase] is null, so no limit is applied and no verdict
     * is given.
     */
    data class StructureDescription(
        val structuralElements: StructuralElements? = null,
        /** Whether the non-structural elements are fixed so they do not interfere with the structural movement. */
        val nonStructuralInterferenceFree: Boolean? = null
    ) {
        /** Whether the second question is the building's to answer at all. */
        val asksNonStructural: Boolean get() = structuralElements == StructuralElements.DUCTILE

        /** The case 8-8-3-2 gives this description, or null while the description is incomplete. */
        fun driftCase(): DriftCase? = when (structuralElements) {
            null -> null
            StructuralElements.BRITTLE_NON_DUCTILE -> DriftCase.BRITTLE_STRUCTURAL
            StructuralElements.DUCTILE -> when (nonStructuralInterferenceFree) {
                null -> null
                true -> DriftCase.NON_INTERFERING
                false -> DriftCase.DUCTILE_STRUCTURAL
            }
        }

        /** The answer still missing, for a note that has to say why no case was applied. */
        fun missingAnswerAr(): String? = when {
            structuralElements == null -> "لم يُذكر نوع العناصر الإنشائية (مطيلة أم غير مطيلة هشة)"
            asksNonStructural && nonStructuralInterferenceFree == null ->
                "لم يُذكر ما إذا كانت العناصر غير الإنشائية مثبتة بحيث لا تتعارض مع حركة المبنى"
            else -> null
        }

        /** English twin of [missingAnswerAr]. */
        fun missingAnswerEn(): String? = when {
            structuralElements == null -> "the structural elements are not stated (ductile or brittle non-ductile)"
            asksNonStructural && nonStructuralInterferenceFree == null ->
                "it is not stated whether the non-structural elements are fixed so they do not interfere with the building's movement"
            else -> null
        }
    }

    /** The sentence that names the answers the case was derived from. Empty while the description is incomplete. */
    fun derivation(description: StructureDescription): Pair<String, String> {
        val case = description.driftCase() ?: return "" to ""
        val ar = when (case) {
            DriftCase.BRITTLE_STRUCTURAL ->
                "والفئة المطبقة هي (أ): عناصر إنشائية غير مطيلة هشة، وهي الفئة الأولى في البند ويسري حدها مهما كانت العناصر غير الإنشائية"
            DriftCase.DUCTILE_STRUCTURAL ->
                "والفئة المطبقة هي (ب): عناصر إنشائية مطيلة، والعناصر غير الإنشائية غير مثبتة على نحو يمنع التداخل مع حركة المبنى"
            DriftCase.NON_INTERFERING ->
                "والفئة المطبقة هي (ج): عناصر إنشائية مطيلة، والعناصر غير الإنشائية مثبتة بحيث لا تتعارض مع حركة المبنى"
        }
        val en = when (case) {
            DriftCase.BRITTLE_STRUCTURAL ->
                "The case applied is (أ): brittle non-ductile structural elements, the clause's first case, whose limit holds whatever the non-structural elements are"
            DriftCase.DUCTILE_STRUCTURAL ->
                "The case applied is (ب): ductile structural elements, with the non-structural elements not fixed so as to prevent interference with the building's movement"
            DriftCase.NON_INTERFERING ->
                "The case applied is (ج): ductile structural elements, with the non-structural elements fixed so they do not interfere with the building's movement"
        }
        return ar to en
    }

    /**
     * nu of Table 8-10, the displacement reduction factor, read off the importance group that the
     * importance factor of Table 8-9 stands for: I 1.40 -> 0.4, II 1.20 -> 0.4, III 1.00 -> 0.5, IV 0.80 -> 0.5.
     * Returns null when the importance factor is not one of Table 8-9's four values, because then the group is not
     * known and nu cannot be read from the table - inventing a nu would put a number under the limit that the code
     * does not give.
     */
    fun nu(importanceFactor: Double): Double? = when {
        !importanceFactor.isFinite() -> null
        kotlin.math.abs(importanceFactor - 1.40) < 1e-9 -> 0.4
        kotlin.math.abs(importanceFactor - 1.20) < 1e-9 -> 0.4
        kotlin.math.abs(importanceFactor - 1.00) < 1e-9 -> 0.5
        kotlin.math.abs(importanceFactor - 0.80) < 1e-9 -> 0.5
        else -> null
    }

    /**
     * Applies the 8-8-3-2 limit of [elements] to every storey: drv = dr nu against limitRatio h.
     *
     * Returns null when the chain carries no drift or no storey height to compare against.
     */
    fun applyLimit(chain: Chain, elements: DriftCase, nu: Double): Chain? {
        if (chain.rows.isEmpty()) return null
        if (!nu.isFinite() || nu <= 0.0) return null
        val rows = chain.rows.map { row ->
            val hMm = row.storeyHeightM * 1000.0
            if (hMm <= 0.0) return null
            val limit = elements.limitRatio * hMm
            val drv = row.drMm * nu
            row.copy(nu = nu, drvMm = drv, limitMm = limit, ratio = if (limit > 0.0) drv / limit else 0.0)
        }
        return chain.copy(rows = rows)
    }

    /** The storey with the largest drv / limit: the one the code's limit is read at first. */
    fun governingRatio(chain: Chain): StoreyDriftRow? =
        chain.rows.filter { it.ratio != null }.maxByOrNull { it.ratio!! }

    /**
     * The sentence that goes on the result: which answers the case was derived from, which limit it carries, and the
     * numbers at the governing storey.
     */
    fun limitNote(
        chain: Chain,
        description: StructureDescription,
        elements: DriftCase,
        nu: Double,
        importanceFactor: Double
    ): Pair<String, String> {
        val row = governingRatio(chain) ?: return "" to ""
        val ratio = row.ratio ?: return "" to ""
        val limit = row.limitMm ?: return "" to ""
        val drv = row.drvMm ?: return "" to ""
        val within = ratio <= 1.0
        val (derivationAr, derivationEn) = derivation(description)
        val ar = String.format(
            Locale.US,
            "مقارنة مشروطة للإزاحة النسبية بين الأدوار (بند \u200e8-8-3-2\u200e، معادلات \u200e8-30\u200e و\u200e8-31\u200e و\u200e8-32\u200e). لا تصح إلا إذا حققت المنشأة " +
                "شروط الانتظام والزمن الدوري في البند \u200e8-7-3-2-1\u200e ولم تضع أكواد تصميم المواد حداً للإزاحة النسبية، والصفحة لا " +
                "تؤكد أياً منهما، وهي تحسب زمناً دورياً واحداً فهي فحص أولي في اتجاه واحد ولا تقول شيئاً عن الاتجاه الآخر. drv = dr·ν، وν = %.2f من " +
                "الجدول \u200e8-10\u200e لمجموعة الأهمية التي يقابلها γI = %.2f، والحد المطبق هو حد الفئة (%s) = %.4f·h في المعادلة \u200e%s\u200e. وفي الدور %d: " +
                "dr = %.1f مم، drv = %.1f مم، h = %.0f مم، الحد = %.1f مم، والنسبة drv/الحد = %.2f، أي أنه إن تحققت تلك الشروط فإن drv %s. %s. " +
                "وعلى الشكل الخطي تكون نسبة dr/h واحدة في كل الأدوار، فهذه النسبة الواحدة هي الفحص. " +
                "والبند \u200e8-8-3-2\u200e احتياطي: يُطبَّق حيث لا تضع أكواد تصميم المواد حدوداً للإزاحة النسبية بين الأدوار، فهو " +
                "الحد الذي تفحصه الصفحة عند غياب حد المواد، لا القاعدة الحاكمة للتصميم. وهو فحص واحد للإزاحة " +
                "النسبية وليس اعتماداً للتصميم الزلزالي.",
            nu, importanceFactor, elements.displayNameAr, elements.limitRatio, elements.equation,
            row.storey, row.drMm, drv, row.storeyHeightM * 1000.0, limit, ratio,
            if (within) "في حدود البند" else "يتجاوز حد البند",
            derivationAr
        )
        val en = String.format(
            Locale.US,
            "Conditional interstorey drift comparison (8-8-3-2, Eqs 8-30, 8-31 and 8-32). It holds only if the structure meets " +
                "the regularity and period conditions of 8-7-3-2-1 and the design codes of the materials set no interstorey " +
                "drift limit, and this page confirms neither. It computes one period, so it is a single-direction screening comparison and says nothing for the other direction. drv = dr nu, with nu = %.2f from Table 8-10 for " +
                "the importance group that gamma_I = %.2f stands for, and the limit applied is the one of case (%s) = " +
                "%.4f h, Eq. %s. At storey %d: dr = %.1f mm, drv = %.1f mm, h = %.0f mm, limit = %.1f mm, drv/limit = " +
                "%.2f, so, if those conditions hold, drv %s. %s. On the linear shape dr/h is the same at every storey, so this one ratio is the check. " +
                "And 8-8-3-2 is a fallback: it applies where the design codes of " +
                "the materials do not set interstorey drift limits, so it is not the governing rule of the design. " +
                "This is one comparison and not an approval of the seismic design.",
            nu, importanceFactor, elements.displayName, elements.limitRatio, elements.equation,
            row.storey, row.drMm, drv, row.storeyHeightM * 1000.0, limit, ratio,
            if (within) "is within the code's limit" else "exceeds the code's limit",
            derivationEn
        )
        return ar to en
    }

    /** The unstated sentence without the three limits: printed when there is no storey to quote them at. */
    private const val CATEGORY_UNSTATED_SHORT_EN =
        "The category of non-structural elements is not stated, so no drift limit is applied and no drift verdict " +
            "is given (8-8-3-2)."
    private const val CATEGORY_UNSTATED_SHORT_AR =
        "\u0644\u0645 \u062a\u064f\u0630\u0643\u0631 \u0641\u0626\u0629 \u0627\u0644\u0639\u0646\u0627\u0635\u0631 " +
            "\u063a\u064a\u0631 \u0627\u0644\u0625\u0646\u0634\u0627\u0626\u064a\u0629\u060c \u0641\u0644\u0645 " +
            "\u064a\u064f\u0637\u0628\u0651\u0642 \u0623\u064a \u062d\u062f \u0644\u0644\u0625\u0632\u0627\u062d\u0629 " +
            "\u0627\u0644\u0646\u0633\u0628\u064a\u0629 \u0648\u0644\u0645 \u064a\u064f\u0639\u0637\u064e \u062d\u0643\u0645 " +
            "\u0639\u0644\u064a\u0647\u0627 (\u0628\u0646\u062f \u200e8-8-3-2\u200e)."

    /**
     * The sentence for a result whose description of the structure is incomplete. No case is derived, no limit is
     * applied and no verdict is given: the clause classifies the building, and this page does not assume an answer
     * nobody gave. All three limits are printed at the governing storey's height so the information is there without
     * a boolean deciding a case nobody chose.
     */
    fun unstatedNote(chain: Chain, description: StructureDescription): Pair<String, String> {
        // No governing storey is not the same as nothing to say. A sheet whose chain came back empty still has a
        // reader who needs to know why there is no drift verdict, and silence reads as "drift is fine". The three
        // limits are quoted only when there is a storey to quote them at; the refusal itself always prints.
        val row = chain.governing ?: return CATEGORY_UNSTATED_SHORT_AR to CATEGORY_UNSTATED_SHORT_EN
        val hMm = row.storeyHeightM * 1000.0
        val brittle = DriftCase.BRITTLE_STRUCTURAL.limitRatio * hMm
        val ductile = DriftCase.DUCTILE_STRUCTURAL.limitRatio * hMm
        val free = DriftCase.NON_INTERFERING.limitRatio * hMm
        val missingAr = description.missingAnswerAr() ?: "لم يكتمل وصف المنشأ"
        val missingEn = description.missingAnswerEn() ?: "the description of the structure is incomplete"
        val ar = String.format(
            Locale.US,
            "لم يكتمل وصف المنشأ الذي يصنّف به البند \u200e8-8-3-2\u200e المنشأة: %s. فلا فئة ولا حد ولا حكم على الإزاحة النسبية. " +
                "والكود يعطي ثلاثة حدود على drv = dr·ν في الدور %d (h = %.0f مم): %.1f مم للعناصر الإنشائية غير المطيلة الهشة (معادلة " +
                "8-30، وهي الأشد)، و%.1f مم للعناصر الإنشائية المطيلة (\u200e8-31\u200e)، و%.1f مم للعناصر غير الإنشائية المثبتة بحيث لا تتعارض مع حركة المبنى (\u200e8-32\u200e). " +
                "والفئة لا تُختار بل تُستنتج من وصف المنشأ. والبند \u200e8-8-3-2\u200e احتياطي: يُطبَّق حيث لا تضع أكواد تصميم المواد " +
                "حدوداً للإزاحة النسبية بين الأدوار، فلا يُعرض على أنه القاعدة الحاكمة.",
            missingAr, row.storey, hMm, brittle, ductile, free
        )
        val en = String.format(
            Locale.US,
            "The description of the structure that 8-8-3-2 classifies is incomplete: %s. No case is derived, so no drift " +
                "limit is applied and no drift verdict is given. The code gives three limits on drv = dr nu at storey %d " +
                "(h = %.0f mm): %.1f mm for brittle non-ductile structural elements (Eq. 8-30, the strictest), %.1f mm " +
                "for ductile structural elements (8-31), and %.1f mm for non-structural elements fixed so they do not " +
                "interfere with the building's movement (8-32). The case is derived from the description, not chosen. " +
                "And 8-8-3-2 is a fallback: it applies where the design codes of the materials do not set interstorey " +
                "drift limits, so it is not presented as the governing rule.",
            missingEn, row.storey, hMm, brittle, ductile, free
        )
        return ar to en
    }

    /**
     * Conditions the print states for the method this page uses, that this page can read: (1) Annex 8-B method B-1
     * is stated for structures up to 60.0 m; (2) 8-7-3-2-1 item b requires T1 not above 4.0 Tc or 2.0 s. The print
     * joins the two with "or", so item b is met when T1 is within either limit, in each direction. This page has one
     * period, so it can show only that the one period fails both; it says nothing for another direction, and a period
     * within either limit is not a finding that the condition is met. Regularity (8-7-3-2-1 item a, by 8-6-3-2 and 8-6-3-3) is a third condition the page
     * does not ask for, so it is never reported as met: it is carried by the label of every comparison instead.
     */
    fun scopeReasons(heightM: Double, t1S: Double, tcS: Double?): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        if (heightM > 60.0) out += String.format(
            Locale.US,
            "ارتفاع المنشأ H = %.1f م يزيد على 60.0 م التي تُقرَّر لها طريقة الملحق 8-ب B-1، فالزمن الدوري T1 مأخوذ من طريقة خارج نطاقها.",
            heightM
        ) to String.format(
            Locale.US,
            "the height H = %.1f m is above the 60.0 m that Annex 8-B method B-1 is stated for, so T1 comes from a method outside its range.",
            heightM
        )
        val hi = if (tcS != null && tcS > 0.0) maxOf(2.0, 4.0 * tcS) else 2.0
        if (t1S > hi) out += String.format(
            Locale.US,
            "الزمن الدوري T1 = %.3f ث يزيد على كلٍّ من 4.0Tc و2.0 ث في البند \u200e8-7-3-2-1\u200e (ب)، وهو شرط بديل (أو) ولم يتحقق أي طرفيه (الحد الأكبر %.3f ث). وهذه الصفحة تحسب زمناً دورياً واحداً، والشرط يسري في كل اتجاه.",
            t1S, hi
        ) to String.format(
            Locale.US,
            "T1 = %.3f s is above both 4.0 Tc and 2.0 s in 8-7-3-2-1 item b, an either/or condition of which neither branch is met (the larger limit is %.3f s). This page computes one period; the condition applies in each direction.",
            t1S, hi
        )
        return out
    }

    /** The note that replaces a verdict when [scopeReasons] is not empty: the drift is shown with no limit and no verdict. */
    fun scopeNote(reasons: List<Pair<String, String>>): Pair<String, String> {
        val ar = "الإزاحة النسبية معروضة بلا حد وبلا حكم لأن الطريقة خارج نطاقها المقرر: " +
            reasons.joinToString(" ") { it.first } +
            " ولذلك لا تُقارن الإزاحة بحد البند \u200e8-8-3-2\u200e ولا يُعطى حكم على θ يجيز إهمال التأثيرات الثانوية."
        val en = "The drift is reported with no limit and no verdict because the method is outside its stated scope: " +
            reasons.joinToString(" ") { it.second.replaceFirstChar { c -> c.uppercase() } } +
            " The drift is therefore not compared with the 8-8-3-2 limit, and no theta band is read as a finding that " +
            "second-order effects may be neglected."
        return ar to en
    }
}
