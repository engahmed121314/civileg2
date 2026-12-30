package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.EndCondition
import kotlin.math.max
import kotlin.math.min

/**
 * ECP 203-2025 column rules read from the scan (/downloads/file-6f2d5588.pdf), UNTESTED (not compiled in the sandbox).
 * Every constant carries its PDF page / printed page. Nothing here is invented; assumptions are labelled ASSUMPTION.
 */
object EcpColumnRules {
    enum class Position { MIDDLE, EDGE, CORNER }

    /**
     * ECP 203-2025 4-2-1-5 item 4: the yield stress of the longitudinal reinforcement of a column shall not exceed
     * 420 N/mm2. The same cap sits inside the definitions of fy and fyp in the symbol list of 4-2-1-3, so it limits a
     * column's steel as such and not one equation of it.
     */
    const val COLUMN_FY_LIMIT_MPA = 420.0

    /**
     * True when the code caps a column's fy and the value entered is above that cap. ECP is the only code this app
     * carries a column fy cap for; ACI and SBC keep whatever their own codes allow.
     */
    fun columnFyRefused(code: DesignCode, fyMpa: Double): Boolean =
        code == DesignCode.ECP && fyMpa > COLUMN_FY_LIMIT_MPA + 1e-9

    /** The refusal a column design gives when fy is above that cap, in both languages the page is printed in. */
    fun columnFyAboveLimit(fyMpa: Double): String {
        val limit = COLUMN_FY_LIMIT_MPA.toInt()
        val entered = "%.1f".format(fyMpa)
        return "ECP 203 4-2-1-5 item 4 caps the yield stress of a column's longitudinal reinforcement at " +
            "$limit N/mm2, and fy = $entered N/mm2 was entered. No design is reported: enter a grade of $limit N/mm2 or less." +
            " / البند 4-2-1-5 فقرة 4 من الكود المصري 203 يحدد إجهاد خضوع حديد التسليح الطولي للأعمدة بحد أقصى " +
            "$limit ن/مم2، والقيمة المدخلة $entered ن/مم2. لا يتم إصدار تصميم: أدخل رتبة بحد أقصى $limit ن/مم2."
    }

    /**
     * The yield stress a column's steel is designed at, and the only place that value is formed.
     *
     * ECP 203-2025 4-2-1-5 item 4 caps the yield stress of a column's longitudinal reinforcement at 420 N/mm2, and the
     * symbol list of 4-2-1-3 carries the same cap inside the definitions of fy and fyp. A capacity formed at the
     * entered grade above that cap would be a section the code does not allow, and it would disagree with the axial
     * capacity beside it about the same steel: the axial capacity already holds the entered grade to the cap. So every
     * capacity of the column reads fy from here, and what it gets never exceeds [COLUMN_FY_LIMIT_MPA].
     *
     * Capping here is not the app choosing a grade. The pages refuse a grade above the cap at the door
     * (CalculatorEngine.designColumn and ECPAdvancedColumn.designAdvancedColumn, both with [columnFyAboveLimit]), so an
     * engineer who enters 500 is told to enter 420 or less and no design is issued. This function is for the capacities
     * below the door, where the pinned rule is that a higher grade never raises the number
     * (ColumnAxialFormulaTest.theYieldCapIsThePrints).
     *
     * The same 420 ceiling appears in 4-2-2-1-6 item ه for web reinforcement. That is a different family with its own
     * definition: shear, punching and development length do not read this function.
     */
    fun columnFy(fyMpa: Double): Double = min(fyMpa, COLUMN_FY_LIMIT_MPA)

    /** Eq 4-11 / 6-4-3: e_min = max(0.05 x dimension in bending direction, 20 mm). */
    /** Material factors of ECP 203-2025 3-2-1-2 for one bending check. */
    data class MaterialFactors(val gammaC: Double, val gammaS: Double, val eMm: Double, val tMm: Double, val eOverT: Double, val brace: Double) {
        val applied: Boolean get() = brace > 1.0 + 1e-12
        fun note(): String =
            "ECP 203 3-2-1-2, Eq 3-16-a/b (bending with axial compression, e/t >= 0.05): design e = max(Mu, Pu e_min)/Pu = " +
                "${"%.1f".format(eMm)} mm, t = ${"%.0f".format(tMm)} mm, e/t = ${"%.3f".format(eOverT)}, gamma_c = ${"%.3f".format(gammaC)}, gamma_s = ${"%.3f".format(gammaS)}"
    }

    /**
     * Eq 3-16-a/b: gamma_c = 1.5 {7/6 - (e/t)/3} >= 1.5 and gamma_s = 1.15 {7/6 - (e/t)/3} >= 1.15, condition e/t >= 0.05.
     * e is the DESIGN eccentricity max(Mu, Pu e_min)/Pu: the demand e gives the larger, more conservative factor than the e of a
     * capacity point. t is the dimension in the bending direction. e/t below 0.05 is taken as 0.05. Pu = 0 keeps the flat
     * 1.5 and 1.15 (pure bending, Eq 3-15-a/b). puN in N, muNmm in N.mm.
     */
    fun bendingWithAxialFactors(puN: Double, muNmm: Double, tMm: Double): MaterialFactors {
        if (!(puN > 0.0) || !(tMm > 0.0)) return MaterialFactors(1.5, 1.15, 0.0, tMm, 0.0, 1.0)
        val e = max(muNmm, puN * minEccentricity(tMm)) / puN
        val ratio = max(e / tMm, 0.05)
        val brace = max(7.0 / 6.0 - ratio / 3.0, 1.0)
        return MaterialFactors(1.5 * brace, 1.15 * brace, e, tMm, e / tMm, brace)
    }

    fun minEccentricity(bendingDimension: Double): Double = max(0.05 * bendingDimension, 20.0)

    /** Eq 6-32a: rectangular i = 0.30 b. */
    fun radiusRect(dimension: Double): Double = 0.30 * dimension

    /** Eq 6-32b: circular i = 0.25 D. */
    fun radiusCircular(diameter: Double): Double = 0.25 * diameter

    /** Table 6-7, rectangular column, lambda_t = He/t or lambda_b = He/b: 15 braced, 10 unbraced. */
    fun shortLimitLambdaT(braced: Boolean): Double = if (braced) 15.0 else 10.0

    /** Table 6-7, circular column, lambda_D = He/D: 12 braced, 8 unbraced. */
    fun shortLimitLambdaD(braced: Boolean): Double = if (braced) 12.0 else 8.0

    /** Table 6-8, upper limit for slender columns, rectangular lambda_t or lambda_b: 30 braced, 23 unbraced. */
    fun maxLambdaT(braced: Boolean): Double = if (braced) 30.0 else 23.0

    /** Table 6-8, upper limit for slender columns, circular lambda_D: 25 braced, 18 unbraced. */
    fun maxLambdaD(braced: Boolean): Double = if (braced) 25.0 else 18.0

    /**
     * Table 6-8, upper limit for slender columns, general section lambda_u = He/i: 100 braced, 70 unbraced
     * (the table's third numeric column, headed معامل النحافة λu).
     *
     * Table 6-8 is printed for three shapes and this is the third: lambda_t or lambda_b for a rectangular section,
     * lambda_D for a circular one, lambda_u for a section that is neither. The app held the first two and not this one,
     * so a general section was read against the rectangular 30 on the advanced column page - held outside a limit the
     * code sets at 100 - and the page named its shape rectangular while doing it.
     */
    fun maxLambdaI(braced: Boolean): Double = if (braced) 100.0 else 70.0

    /**
     * ECP 203-2025 6-4-5-ب (printed page 6-43): a column under axial load and primary moments whose e/t does not
     * exceed 0.05 may go past the slenderness of Tables 6-7 and 6-8 up to the lambda of Table 6-9, provided
     * Pu,applied/Pu is not above the tabulated ratio. e is the eccentricity of the first-order moment on that axis and
     * t the depth in that axis. The line prints (e/t), read from the scan; it is not lambda/t.
     */
    const val extensionEccentricityLimit: Double = 0.05

    /** One row of Table 6-9: the lambda that is allowed, and the largest Pu,applied/Pu at which it is allowed. */
    data class LambdaExtension(val lambda: Double, val maxLoadRatio: Double)

    /**
     * Table 6-9-أ (rectangular, printed 6-43) and 6-9-ب (circular, printed 6-44): the rows that carry a column state -
     * rectangular 35 @ 0.50 braced and 25 @ 0.50 unbraced, circular 28 @ 0.50 braced and 20 @ 0.50 unbraced. The row
     * returned is the one with the largest lambda among those whose ratio the column does not exceed; null when it
     * exceeds every row, which is the case 6-4-5-ب does not cover at all.
     *
     * Each printed table carries a third row - 30 @ 0.30 rectangular, 23 @ 0.30 circular - whose حالة العمود cell is
     * ruled and EMPTY on the print, read at 900 dpi on both pages. The print does not say whether that row is the braced
     * or the unbraced case, so it cannot be applied to a member whose bracing condition is known: the app does not use
     * it. It was previously listed as unbraced, which handed out a relief the print does not support at a load ratio of
     * 0.30 or less. Dropping it here, in the helper, is deliberate: a call-site check leaves the wrong row in the one
     * place the next caller will look.
     */
    fun lambdaExtension(circular: Boolean, braced: Boolean, loadRatio: Double): LambdaExtension? {
        val rows = if (circular) {
            if (braced) listOf(28.0 to 0.50) else listOf(20.0 to 0.50)
        } else {
            if (braced) listOf(35.0 to 0.50) else listOf(25.0 to 0.50)
        }
        return rows.filter { loadRatio <= it.second + 1e-12 }
            .maxByOrNull { it.first }
            ?.let { LambdaExtension(it.first, it.second) }
    }

    /**
     * Eq 6-33 a/b (braced): He = H0 [0.7 + 0.05 (a1 + a2)] or H0 [0.85 + 0.05 a_min], each <= H0; the smaller governs.
     * alpha = sum(Ec Ic / H0) / sum(Ec Ib / Lb) (Eq 6-35), taken between 1 (fully fixed) and 10 (hinged).
     */
    fun effectiveLengthBraced(h0: Double, alpha1: Double, alpha2: Double): Double {
        val a1 = alpha1.coerceIn(1.0, 10.0); val a2 = alpha2.coerceIn(1.0, 10.0)
        return min(h0, min(h0 * (0.7 + 0.05 * (a1 + a2)), h0 * (0.85 + 0.05 * min(a1, a2))))
    }

    /** Eq 6-34 a/b (unbraced): He = H0 [1.0 + 0.15 (a1 + a2)] or H0 [2.0 + 0.3 a_min], each >= H0; the smaller governs. */
    fun effectiveLengthUnbraced(h0: Double, alpha1: Double, alpha2: Double): Double {
        val a1 = alpha1.coerceIn(1.0, 10.0); val a2 = alpha2.coerceIn(1.0, 10.0)
        return max(h0, min(h0 * (1.0 + 0.15 * (a1 + a2)), h0 * (2.0 + 0.3 * min(a1, a2))))
    }

    /**
     * The end-stiffness ratio alpha of Eq 6-35 for one end condition, as 6-4-5-1 defines it on printed page 6-44: the
     * maximum value of alpha is 10 for a member hinged at the end and the minimum is 1 for a member fully fixed there.
     *
     * This is the app's one selection for that number: the columns page's ColumnSlendernessInputs.alphas uses the same
     * two ends of the range (FIXED_FIXED 1 to 1, FIXED_PINNED 1 to 10, PINNED_PINNED 10 to 10), and the advanced column
     * asks here so the two pages cannot pick different alphas for the same end condition.
     *
     * Null for a partially fixed end and for a free end. The clause's range runs from fully fixed to hinged, and
     * neither of those two conditions is on it: a partially fixed end is a stiffness the page never collected, and a
     * free end is not a restraint at all. Returning a number for either would be inventing one, so a caller that gets
     * null keeps whatever rule it had and says so.
     */
    fun alphaForEndCondition(condition: EndCondition): Double? = when (condition) {
        EndCondition.FIXED -> 1.0
        EndCondition.PINNED, EndCondition.ROLLER -> 10.0
        EndCondition.PARTIAL_FIXED, EndCondition.FREE -> null
    }

    /**
     * Table 6-7 (short-column limit) and Table 6-8 (upper limit for a slender column) for ONE section, selected in one
     * place: a rectangular section is compared on lambda_t = He/t with t the smaller side, a circular one on lambda_D =
     * He/D (6-4-4), a general one on lambda_i = He/i (6-4-4), which takes the third numeric column of both tables:
     * lambda_i 50 for the short-column limit and lambda_u 100 for the ceiling. No caller picks a limit by hand, so a
     * wrong shape or bracing selection is one line here instead of a number copied into a screen or an engine. The
     * numbers are the functions above, unchanged.
     */
    data class SlendernessLimits(val shortLimit: Double, val maxLimit: Double)

    /** The three shapes Tables 6-7 and 6-8 are printed for: rectangular, circular, and every other section. */
    enum class SlendernessShape { RECTANGULAR, CIRCULAR, GENERAL }

    /**
     * The shape a [ColumnType] is read as in those two tables. The four special sections - L, T, composite, tubular -
     * are the GENERAL case, which is the table's third column and not a rectangular section with an odd outline.
     */
    fun slendernessShape(columnType: ColumnType): SlendernessShape = when (columnType) {
        is ColumnType.Rectangular -> SlendernessShape.RECTANGULAR
        is ColumnType.Circular -> SlendernessShape.CIRCULAR
        else -> SlendernessShape.GENERAL
    }

    fun slendernessLimits(braced: Boolean, shape: SlendernessShape): SlendernessLimits = when (shape) {
        SlendernessShape.RECTANGULAR -> SlendernessLimits(shortLimitLambdaT(braced), maxLambdaT(braced))
        SlendernessShape.CIRCULAR -> SlendernessLimits(shortLimitLambdaD(braced), maxLambdaD(braced))
        SlendernessShape.GENERAL -> SlendernessLimits(shortLimitLambdaI(braced), maxLambdaI(braced))
    }

    /** The two shapes this overload has always answered for; a general section asks with [SlendernessShape.GENERAL]. */
    fun slendernessLimits(braced: Boolean, circular: Boolean = false): SlendernessLimits =
        slendernessLimits(braced, if (circular) SlendernessShape.CIRCULAR else SlendernessShape.RECTANGULAR)

    /**
     * Table 6-7, third column: lambda_i = He/i, the slenderness coefficient for a general section, which is the case
     * the table's other two columns do not cover (lambda_t = He/t for a rectangular section, lambda_D = He/D for a
     * circular one). Short-column limit: 50 braced, 35 unbraced; [maxLambdaI] holds the ceiling above it, 100 and 70.
     * The same lambda_i enters the slender-column minimum steel through Eq 6-48 as (0.25 + 0.015 lambda_i) per cent of
     * the required concrete area, which is [minSteelArea]. One coefficient, one short limit, one ceiling.
     */
    fun shortLimitLambdaI(braced: Boolean): Double = if (braced) 50.0 else 35.0

    /**
     * The same position rule in the vocabulary the punching check already uses, so a page that collected the column's
     * position for punching does not collect it again for the steel ceiling. One fact, one name:
     * [ColumnPosition.INTERIOR] is the middle column of the table, [ColumnPosition.EDGE] the edge column and
     * [ColumnPosition.CORNER] the corner column.
     */
    fun steelPosition(position: ColumnPosition): Position = when (position) {
        ColumnPosition.INTERIOR -> Position.MIDDLE
        ColumnPosition.EDGE -> Position.EDGE
        ColumnPosition.CORNER -> Position.CORNER
    }

    /** The same mapping backwards, for the surfaces that speak [ColumnPosition] (the punching check, the interface). */
    fun columnPosition(position: Position): ColumnPosition = when (position) {
        Position.MIDDLE -> ColumnPosition.INTERIOR
        Position.EDGE -> ColumnPosition.EDGE
        Position.CORNER -> ColumnPosition.CORNER
    }

    /** The position as a sentence needs it, so a limit and its basis are printed from one place. */
    fun positionLabel(position: Position): String = when (position) {
        Position.MIDDLE -> "an interior column"
        Position.EDGE -> "an edge column"
        Position.CORNER -> "a corner column"
    }

    /** Max longitudinal steel: 4% middle, 5% edge, 6% corner columns; 8% only at laps. */
    fun maxSteelRatio(position: Position, atLap: Boolean = false): Double =
        if (atLap) 0.08 else when (position) {
            Position.MIDDLE -> 0.04
            Position.EDGE -> 0.05
            Position.CORNER -> 0.06
        }

    /**
     * Min steel, tied columns. requiredConcreteArea is the hand-calculated required area;
     * ASSUMPTION: the app has no such quantity, callers pass Ag, so the 0.6%-of-actual floor equals 0.6% Ag.
     * Within Table 6-7: 0.80% of required area, not below 0.60% of actual area.
     * Above Table 6-7 (rectangular, Eq 6-49): (0.25 + 0.052 lambda_b)% of required area.
     * General sections use Eq 6-48 (0.25 + 0.015 lambda_i); pass lambdaI for those.
     */
    fun minSteelArea(requiredConcreteArea: Double, actualArea: Double, slender: Boolean,
                     lambdaB: Double = 0.0, lambdaI: Double? = null): Double {
        val base = if (!slender) 0.0080 * requiredConcreteArea
        else if (lambdaI != null) (0.25 + 0.015 * lambdaI) / 100.0 * requiredConcreteArea
        else (0.25 + 0.052 * lambdaB) / 100.0 * requiredConcreteArea
        return max(base, 0.0060 * actualArea)
    }

    /**
     * Min longitudinal steel, spiral columns: ECP 203-2025 6-4-7 (أ-٢).
     *
     * "في الأعمدة ذات الكانات الحلزونية يكون الحد الأدنى للتسليح الطولي 1% من مساحة القطاع الكلي أو 1.20% من مساحة
     * القلب المحدد بالكانات الحلزونية أيهما أكبر" - 1.00% of the gross section or 1.20% of the core bounded by the
     * spiral, whichever is greater.
     *
     * This is a different rule from [minSteelArea], not a variant of it: the tied minimum is 0.80% of the required
     * area with a 0.60%-of-actual floor, and it is written for normal ties. A spiral column checked against the tied
     * rule is under-checked, because on a 600 mm column with 40 mm cover the spiral rule asks 2827 mm2 where the tied
     * rule asks 2262 mm2.
     *
     * @param grossArea the gross concrete section, mm2
     * @param coreArea the area inside the spiral, mm2 - the core as the spiral bounds it, not the gross area
     */
    fun spiralMinSteelArea(grossArea: Double, coreArea: Double): Double =
        max(0.010 * grossArea, 0.012 * coreArea)

    /**
     * ECP 203 Eq 4-12-a's printed coefficient on fcu (Ac - Asc), for a column with separate ties.
     *
     * The coefficient is the code's, not a factor the app applies: the equation compares its left side with Pu(applied)
     * and the symbol list beside it names Pu(applied) as the largest load under the ultimate combinations of Chapter 3,
     * so the resistance the equation states is a design resistance with gamma_c, gamma_s and the 0.8 of the
     * approximation already inside these two numbers. Nothing is applied on top of them.
     */
    const val EQ_4_12_A_CONCRETE = 0.35

    /** ECP 203 Eq 4-12-a's printed coefficient on fy Asc, for a column with separate ties. */
    const val EQ_4_12_A_STEEL = 0.67

    /**
     * ECP 203 Eq 4-12-a, the design axial resistance of a column with separate ties:
     *
     *     Pu = 0.35 fcu (Ac - Asc) + 0.67 fy Asc
     *
     * with Ac the gross concrete area of the section and Asc the longitudinal steel area, both from the symbol list that
     * belongs to Eq 4-12, and fy held to its 420 N/mm2 ceiling by [columnFy].
     *
     * Written out instead of printed, the same two coefficients are 0.8 x 0.67 fcu / 1.5 = 0.3573 fcu and
     * 0.8 x fy / 1.15 = 0.6957 fy. Those are 2.1 and 3.8 per cent ABOVE the printed pair, so forming the equation that
     * way reports a capacity the code does not state, and the advanced column page used to do exactly that while the
     * columns page used the printed coefficients: one column, two axial capacities, 2.7 per cent apart on the worked
     * case in EcpColumnAxialCapacityOnePathTest. The printed pair is the number.
     *
     * ONE definition. ECPColumn.calculateAxialCapacity and ECPAdvancedColumn.nominalAxialCapacity both call this, so the
     * two pages cannot report the same section at two capacities again.
     *
     * @return the design axial resistance in N
     */
    fun eq412aAxialCapacity(fcuMpa: Double, fyMpa: Double, concreteAreaMm2: Double, steelAreaMm2: Double): Double =
        EQ_4_12_A_CONCRETE * fcuMpa * (concreteAreaMm2 - steelAreaMm2) +
            EQ_4_12_A_STEEL * columnFy(fyMpa) * steelAreaMm2

    /**
     * The clause [eq412aAxialCapacity] is formed at, as a sheet prints it beside the number. One string, so the two
     * pages name the equation the same way and a reader can trace the number to it.
     */
    fun eq412aAxialCapacityClause(): String =
        "ECP 203 Eq 4-12-a: 0.35 fcu (Ac - Asc) + 0.67 fy Asc"

    /**
     * The eccentricity domain Eq 4-12-a is written for: e not above max(0.05 t, 20 mm), t the dimension in the bending
     * direction (Eq 4-11, the same page as 4-12-a). Inside it the equation answers the design of that column; outside it
     * the same number is the axial capacity at zero eccentricity, which is what a biaxial check forms its exponent on
     * and not what a design at the entered eccentricity may be read as.
     */
    fun eq412aCoversEccentricity(eMm: Double, bendingDimensionMm: Double): Boolean =
        eMm <= minEccentricity(bendingDimensionMm) + 1e-9

    /**
     * What the number [eq412aAxialCapacity] returns IS, in the words a sheet reads beside it: the equation, that it is
     * the axial capacity at zero eccentricity, and the limit of the domain with the entered e against it. Two shapes,
     * because the same number answers two different questions - a design inside the domain and a reference value outside
     * it - and a reader has to be able to tell which one they are looking at without knowing the clause.
     */
    fun eq412aAxialCapacityLabel(eMm: Double, bendingDimensionMm: Double): String {
        val limit = minEccentricity(bendingDimensionMm)
        val clause = eq412aAxialCapacityClause()
        val domain = "valid for e not above max(0.05 t, 20 mm) = ${"%.0f".format(limit)} mm, and e = ${"%.0f".format(eMm)} mm"
        return if (eq412aCoversEccentricity(eMm, bendingDimensionMm))
            "$clause at zero eccentricity; $domain is inside it"
        else
            "$clause at zero eccentricity, a reference value; $domain is above it, so this is not the capacity at the entered eccentricity"
    }

    /**
     * ECP 203 Eq 4-12-a solved for the steel it demands, mm2: As = (Pu - 0.35 fcu Ac) / (0.67 fy - 0.35 fcu), with fy
     * taken at its 420 N/mm2 ceiling. Positive infinity when the steel gain per mm2 is not positive, which is the case the
     * equation cannot answer.
     *
     * One definition, so the engine's guard and the test that pins it cannot drift apart. The engine's branch is a guard
     * rather than a live rule: the comment at its call site carries the two pairs that show it. The coefficients are the
     * ones [eq412aAxialCapacity] forms the capacity at, so the two directions of the same equation cannot disagree.
     */
    fun eq412aAxialSteelDemand(puN: Double, fcuMpa: Double, concreteAreaMm2: Double, fyMpa: Double): Double {
        val perMm2 = EQ_4_12_A_STEEL * columnFy(fyMpa) - EQ_4_12_A_CONCRETE * fcuMpa
        return if (perMm2 > 0.0) max(0.0, (puN - EQ_4_12_A_CONCRETE * fcuMpa * concreteAreaMm2) / perMm2)
        else Double.POSITIVE_INFINITY
    }

    /** Ties: spacing <= min(15 x smallest long. bar dia, 200 mm). */
    fun tieMaxSpacing(smallestBarDia: Double): Double = min(15.0 * smallestBarDia, 200.0)

    /** Ties: dia >= max(8 mm, 1/4 largest long. bar). */
    fun tieMinDia(largestBarDia: Double): Double = max(8.0, largestBarDia / 4.0)

    /**
     * Table 6-12-ج: alpha_c by Pu,applied/Pu: <=0.40: 1.20, 0.6: 1.25, 0.8: 1.30, 1.0: 1.40.
     *
     * Read as printed: the row at the largest tabulated ratio not above the demand governs, and no interpolation is
     * applied. The table carries no interpolation wording, and a straight line drawn between two of its rows is a
     * number the code does not contain. It would also be the unconservative direction, lifting alpha_c above the lower
     * tabulated value and so admitting a larger moment pair than the print allows.
     *
     * The cells were read at native from the ECP 203-2025 full scan on 28 Dec 2026, and one thing in the print is worth
     * stating because the code has to decide it: the first column's heading is "<= 0.40", not "<= 0.6", so the printed
     * table has NO cell between 0.40 and 0.6. This function holds the 1.20 cell across that whole band, which is the
     * lower of the two neighbouring cells and therefore the conservative reading of a gap the print leaves open. The
     * boundary at 0.6 in the code is that decision, not a tabulated row.
     */
    fun alphaN(puOverPo: Double): Double {
        val r = puOverPo.coerceIn(0.0, 1.0)
        return when {
            r < 0.6 -> 1.20
            r < 0.8 -> 1.25
            r < 1.0 -> 1.30
            else -> 1.40
        }
    }

    /**
     * Minimum number of longitudinal bars (ECP 203-2025 clause 6-4-7, item و): six in a
     * circular section, four in a rectangular one (item ج: a bar in every corner of the section).
     */
    fun minLongitudinalBars(circular: Boolean): Int = if (circular) 6 else 4
}
