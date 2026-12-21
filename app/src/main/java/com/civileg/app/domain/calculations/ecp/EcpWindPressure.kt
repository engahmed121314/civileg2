package com.civileg.app.domain.calculations.ecp

import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The wind pressure of ECP 201-2012 chapter 7, in the code's own order, with every number traceable to a printed
 * clause or table.
 *
 * Citations are written the way the print writes them, not the way this app writes a chapter and a table elsewhere.
 * ECP 201 prints chapter 7's tables and figures number first - جدول (١-٧) is chapter 7's table 1, شكل (٢-٧) is its
 * figure 2 - while its clauses are chapter first (7-4-1) and its annex is chapter first with a Latin form (Annex
 * 7-A). ECP 203 prints its own tables the other way round: جدول (٤-١) is chapter 4, table 1, which is why the app's
 * Table 4-1 for the concrete code is right as written. One rule applied across both codes would fix one and break
 * the other, so each citation is matched to the label printed on its own page.
 *
 * What is here and where it comes from:
 *  - q, the basic wind pressure: q = 0.5 x 10^-3 rho V^2 C_t C_s (7-4-1, Eq 7-4). rho is printed as a value,
 *    1.25 kg/m^3, not a variable to compute.
 *  - V, the basic wind speed: the 3-second gust at 10 m above ground with a probability of exceeding the design
 *    forces not above 2% in fifty years, from Table 1-7 by location. 7-4-2: a location the table does
 *    not name takes the NEAREST listed location's value.
 *  - C_t, the topographic factor: Table 2-7, seven printed cases carrying five distinct values.
 *  - k, the exposure factor: Table 3-7, three exposure areas defined by the ground roughness length
 *    z0 (7-5-2, ), tabulated against height. 7-5-1: k determines how the wind pressure varies with
 *    height. 7-5-4: the external pressure takes k at the height of the point. 7-5-5: the internal pressure takes k
 *    at a DIFFERENT height - ground level up to the mean level of the floors for a building with separated floors,
 *    and otherwise the weighted average height of the openings on the external walls, Eq 7-5.
 *  - C_i, the internal pressure coefficient: Table 4-7 for rectangular facades, five cases by where the
 *    openings are; Table 5-7 for multi-bay buildings, four cases. Only the "distributed over all four faces" row
 *    carries two signs.
 *  - F, the total wind force where a pressure distribution is not required: F = C_f k q A (7-3-3, Eq 7-3). The
 *    chapter supplies C_f per structure family - walls and hoardings, chimneys and minarets, canopy roofs, lattice
 *    towers and lattice frames - and supplies NO C_f for a rectangular building. A rectangular building is the one
 *    shape with a face-pressure route, so this page takes that route: it computes the four faces and never cites
 *    7-3-3. The equation is here because the chapter is, not because this page has a coefficient to put in it.
 *  - C_s, the structural factor: Annex 7-A. 1.00 for the three cases of item A-2, and Eq A-1
 *    otherwise, never below 1.
 *
 *  - the face pressures: P_e = C_e k q (7-3-1, Eq 7-1) and P_i = C_i k q (7-3-2, Eq 7-2), with C_e
 *    from Figure 2-7 - windward +0.8, leeward -0.5, side walls -0.7 and roof -0.8. The figure is two
 *    diagrams and no table: the -0.8 is the roof in section and the -0.7 the side walls in plan, not two rows of an
 *    h/d table. Each face carries its net P_e - P_i, and on the one opening case whose C_i is +/-0.3 it carries two.
 */
object EcpWindPressure {

    /** Air density, printed as a value in 7-4-1's terms: 1.25 kg/m^3. */
    const val AIR_DENSITY_KG_M3 = 1.25

    /**
     * The exposure areas of 7-5-2, each with the ground roughness length z0 that defines it and the Table 3-7
     * column it reads.
     */
    enum class Exposure(
        val displayName: String,
        val displayNameAr: String,
        val z0M: Double
    ) {
        OPEN(
            "open exposure, open areas with few obstacles (7-5-2 a)",
            "منطقة تعرض (أ): المناطق المفتوحة والمكشوفة ذات العوائق القليلة",
            0.05
        ),
        SUBURBAN(
            "suburban exposure, areas with medium obstacles such as villages and small-town outskirts (7-5-2 b)",
            "منطقة تعرض (ب): المناطق ذات العوائق المتوسطة مثل القرى وضواحي المدن الصغيرة",
            0.30
        ),
        CITY_CENTRE(
            "city-centre exposure, large and closely spaced obstacles such as city centres (7-5-2 c)",
            "منطقة تعرض (ج): المناطق ذات العوائق الضخمة والمتقاربة مثل مراكز المدن الكبيرة",
            1.00
        );

        /**
         * k at a height z, from Table 3-7. The table is printed in bands and the code prints no interpolation, so
         * the band's own value is returned and nothing is invented between rows. A height above the table's last
         * band (240 m) returns null: the table stops there.
         */
        fun kAt(heightM: Double): Double? {
            if (!heightM.isFinite() || heightM <= 0.0) return null
            val band = TABLE_7_3.firstOrNull { heightM > it.fromM && heightM <= it.toM } ?: return null
            return when (this) {
                OPEN -> band.open
                SUBURBAN -> band.suburban
                CITY_CENTRE -> band.cityCentre
            }
        }
    }

    /** One row of Table 3-7. The printed bands are 0-10, 10-20, 20-30, 30-50, 50-80, 80-120, 120-160, 160-240 m. */
    data class KRow(val fromM: Double, val toM: Double, val open: Double, val suburban: Double, val cityCentre: Double)

    val TABLE_7_3: List<KRow> = listOf(
        KRow(0.0, 10.0, 1.00, 1.00, 1.00),
        KRow(10.0, 20.0, 1.15, 1.00, 1.00),
        KRow(20.0, 30.0, 1.40, 1.00, 1.00),
        KRow(30.0, 50.0, 1.60, 1.05, 1.00),
        KRow(50.0, 80.0, 1.85, 1.30, 1.00),
        KRow(80.0, 120.0, 2.10, 1.50, 1.15),
        KRow(120.0, 160.0, 2.30, 1.70, 1.35),
        KRow(160.0, 240.0, 2.50, 1.85, 1.55)
    )

    /**
     * The seven printed cases of Table 2-7, each carrying its own value. Two values appear twice -
     * 1.00 for flat ground and for the slopes of hills, 1.80 for a slope above 20% and for a peak or a cliff top -
     * and they stay separate entries because a card that printed only the number could not say which site
     * description produced it.
     */
    enum class Topography(
        val displayName: String,
        val displayNameAr: String,
        val ct: Double
    ) {
        FLAT(
            "ground flat around the building, slope not exceeding 5%, over a radius of at least 1 km",
            "أرض مستوية محيطة بالمبنى لا يتجاوز معدل ميلها 5% ومساحة نصف قطرها 1 كم على الأقل",
            1.00
        ),
        SLOPE_5_TO_10(
            "ground not flat in general, slope 5% to 10%",
            "أرض غير مستوية بوجه عام، معدل ميل الأرض من 5% إلى 10%",
            1.20
        ),
        SLOPE_10_TO_15(
            "ground not flat in general, slope 10% to 15%",
            "أرض غير مستوية بوجه عام، معدل ميل الأرض من 10% إلى 15%",
            1.40
        ),
        SLOPE_15_TO_20(
            "ground not flat in general, slope 15% to 20%",
            "أرض غير مستوية بوجه عام، معدل ميل الأرض من 15% إلى 20%",
            1.60
        ),
        SLOPE_OVER_20(
            "ground not flat in general, slope more than 20%",
            "أرض غير مستوية بوجه عام، معدل ميل الأرض أكبر من 20%",
            1.80
        ),
        HILL_SLOPES(
            "slopes of hills and similar places",
            "سفوح الجبال والهضاب والأماكن المشابهة",
            1.00
        ),
        PEAKS_AND_CRESTS(
            "peaks of mountains, tops of cliffs, and the crest of a descending slope",
            "قمم الجبال وأعالي الجروف وعند أعالي التقاء السطوح المنحدرة",
            1.80
        )
    }

    /**
     * Where the openings are, which is what Table 4-7 keys C_i to for a rectangular-facade building.
     * The values are the table's own; [signs] is one entry where the table gives one signed value and two where it
     * prints +/-.
     */
    enum class Openings(
        val displayName: String,
        val displayNameAr: String,
        val signs: List<Double>
    ) {
        MOST_WINDWARD(
            "most openings on the windward face (Table 4-7 row 1)",
            "أغلب الفتحات في الواجهة المقابلة لاتجاه الرياح (جدول 4-7، البند 1)",
            listOf(0.7)
        ),
        MOST_LEEWARD(
            "most openings on the leeward face (Table 4-7 row 2)",
            "أغلب الفتحات في الواجهة الخلفية (جدول 4-7، البند 2)",
            listOf(-0.5)
        ),
        MOST_BOTH_PARALLEL(
            "most openings on both faces parallel to the wind (Table 4-7 row 3)",
            "أغلب الفتحات في الواجهتين الموازيتين لاتجاه الرياح (جدول 4-7، البند 3)",
            listOf(-0.7)
        ),
        DISTRIBUTED_ALL_FOUR(
            "openings distributed over all four faces (Table 4-7 row 4)",
            "الفتحات موزعة على الأربعة واجهات (جدول 4-7، البند 4)",
            listOf(0.3, -0.3)
        ),
        MOST_WINDWARD_AND_LEEWARD(
            "most openings on the windward and leeward faces together (Table 4-7 row 5)",
            "أغلب الفتحات في الواجهة المقابلة لاتجاه الرياح والواجهة الخلفية (جدول 4-7، البند 5)",
            listOf(-0.2)
        )
    }

    /**
     * The faces of a rectangular-facade building and their external pressure coefficients, from Figure 2-7
     *. The figure is drawn, not tabulated: the vertical section gives the windward +0.8, the
     * leeward -0.5 and the roof -0.8; the plan gives the same windward and leeward and the two side walls -0.7.
     */
    enum class Face(
        val displayName: String,
        val displayNameAr: String,
        val ce: Double
    ) {
        WINDWARD("windward face (Figure 2-7)", "الواجهة المقابلة لاتجاه الرياح (شكل 2-7)", 0.8),
        LEEWARD("leeward face (Figure 2-7)", "الواجهة الخلفية (شكل 2-7)", -0.5),
        SIDE("side wall, both (Figure 2-7 plan)", "الواجهة الجانبية، الاثنتان (مسقط شكل 2-7)", -0.7),
        ROOF("roof (Figure 2-7 vertical section)", "السطح (قطاع شكل 2-7)", -0.8)
    }

    /** One face's pressures: the external one, the internal one for each C_i sign the table gives, and the nets. */
    data class FacePressure(
        val face: Face,
        /** P_e = C_e k q (Eq 7-1), kN/m2. */
        val peKnM2: Double,
        /** P_i = C_i k q (Eq 7-2) at the internal height, one entry per sign Table 4-7 gives. */
        val piKnM2: List<Double>,
        /** P_e - P_i per sign, kN/m2: the pressure the face is designed for. */
        val netKnM2: List<Double>,
        /** The net with the largest magnitude, which is the one that governs the face. */
        val governingNetKnM2: Double
    )

    /** What the calculation needs. Every field is either printed or the engineer's; nothing is defaulted here. */
    data class Input(
        val basicWindSpeedMs: Double,
        val topography: Topography?,
        val exposure: Exposure?,
        /** The height at which the external pressure's k is read (7-5-4). */
        val externalHeightM: Double?,
        /** The height at which the internal pressure's k is read (7-5-5) - a different height, never the same input. */
        val internalHeightM: Double?,
        val openings: Openings?,
        /** The structural factor's inputs; null when C_s is 1.00 by one of the A-2 cases. */
        val structural: StructuralInput?
    )

    /**
     * What Annex 7-A's Eq A-1 needs beyond the building's own dimensions. [zrM] is the reference height of
     * Figure A-7 (Annex 7-A), which the figure gives by building shape; it is an input because the figure's three
     * shapes are the engineer's statement about the building, not something this engine may pick.
     */
    data class StructuralInput(
        val buildingHeightM: Double,
        val leastPlanDimensionM: Double,
        val dampingRatio: Double,
        val naturalFrequencyHz: Double,
        /** n1 was taken as the print's estimate 30/h rather than from a dynamic analysis (item A-4). */
        val naturalFrequencyIsEstimated: Boolean,
        val zrM: Double
    )

    /** The three cases of item A-2 where C_s is 1.00, and the reason it is not otherwise. */
    enum class CsBasis {
        /** Item A-2 case 1: buildings less than 60 m high. */
        UNDER_60_M,

        /** Item A-2 case 2: lattice towers. */
        LATTICE_TOWER,

        /** Item A-2 case 3: height less than four times the least plan dimension. */
        UNDER_FOUR_TIMES_LEAST_DIMENSION,

        /** Not one of A-2's cases, so Eq A-1 applies. */
        EQUATION_A_1
    }

    data class StructuralFactor(
        val cs: Double,
        val basis: CsBasis,
        /** The A-1 substitution with its numbers, or the A-2 sentence. */
        val basisEn: String,
        val basisAr: String,
        val g: Double? = null,
        val izr: Double? = null,
        val bSquared: Double? = null,
        val rSquared: Double? = null
    )

    data class Result(
        val qKnM2: Double,
        val rhoKgM3: Double,
        val ct: Double,
        val topography: Topography,
        val exposure: Exposure,
        val kExternal: Double,
        val kInternal: Double,
        val externalHeightM: Double,
        val internalHeightM: Double,
        val structuralFactor: StructuralFactor,
        val openings: Openings,
        /** q with the substitution filled in, so a reader can check it without redoing it. */
        val qBasisEn: String,
        val qBasisAr: String,
        /** The four faces, each with its external pressure, its internal pressures and their nets. */
        val faces: List<FacePressure>,
        /** What this calculation does not produce, and why. Empty when it produces everything it was asked for. */
        val unavailableEn: List<String>,
        val unavailableAr: List<String>
    )

    /**
     * The calculation. Returns null only when an input is missing in a way that cannot be worked around - a null
     * topography, exposure, openings, or a height outside Table 3-7 - so the caller says which input is missing
     * rather than printing a number built on nothing.
     */
    fun calculate(input: Input): Result? {
        val topography = input.topography ?: return null
        val exposure = input.exposure ?: return null
        val openings = input.openings ?: return null
        val v = input.basicWindSpeedMs
        if (!v.isFinite() || v <= 0.0) return null
        val zExt = input.externalHeightM ?: return null
        val zInt = input.internalHeightM ?: return null
        val kExt = exposure.kAt(zExt) ?: return null
        val kInt = exposure.kAt(zInt) ?: return null

        // C_s needs V and k as well as the building's own numbers: A-5c's Vm(zr) = 0.67 V sqrt(k) is what A-5b's
        // frequency ratio divides by, so the structural factor is read with the same V and the same terrain as q.
        val kAtZr = input.structural?.let { exposure.kAt(it.zrM) }
        val structuralFactor = if (input.structural == null) {
            structuralFactor(null)
        } else if (kAtZr == null) {
            return null
        } else {
            structuralFactor(input.structural, v, kAtZr, exposure.z0M)
        }

        val q = 0.5e-3 * AIR_DENSITY_KG_M3 * v * v * topography.ct * structuralFactor.cs
        val qBasisEn = String.format(
            Locale.US,
            "q = 0.5 x 10^-3 x %.2f x %.1f^2 x %.2f x %.3f = %.4f kN/m2 (ECP 201 7-4-1, Eq 7-4; rho printed as %.2f kg/m3, C_t from Table 2-7, C_s from Annex 7-A)",
            AIR_DENSITY_KG_M3, v, topography.ct, structuralFactor.cs, q, AIR_DENSITY_KG_M3
        )
        val qBasisAr = String.format(
            Locale.US,
            "q = 0.5 x 10^-3 x %.2f x %.1f^2 x %.2f x %.3f = %.4f كيلونيوتن/م2 (بند 7-4-1، معادلة 7-4؛ وكثافة الهواء %.2f كجم/م3 كما وردت في البند، وC_t من جدول 2-7، وC_s من الملحق 7-أ)",
            AIR_DENSITY_KG_M3, v, topography.ct, structuralFactor.cs, q, AIR_DENSITY_KG_M3
        )

        val kExtQ = kExt * q
        val kIntQ = kInt * q
        val faces = Face.entries.map { face ->
            val pe = face.ce * kExtQ
            val pi = openings.signs.map { it * kIntQ }
            val net = pi.map { pe - it }
            FacePressure(
                face = face,
                peKnM2 = pe,
                piKnM2 = pi,
                netKnM2 = net,
                governingNetKnM2 = net.maxByOrNull { kotlin.math.abs(it) } ?: 0.0
            )
        }
        val unavailableEn = emptyList<String>()
        val unavailableAr = emptyList<String>()

        return Result(
            qKnM2 = q,
            rhoKgM3 = AIR_DENSITY_KG_M3,
            ct = topography.ct,
            topography = topography,
            exposure = exposure,
            kExternal = kExt,
            kInternal = kInt,
            externalHeightM = zExt,
            internalHeightM = zInt,
            structuralFactor = structuralFactor,
            openings = openings,
            faces = faces,
            qBasisEn = qBasisEn,
            qBasisAr = qBasisAr,
            unavailableEn = unavailableEn,
            unavailableAr = unavailableAr
        )
    }

    /**
     * C_s from Annex 7-A. Item A-2's three cases give 1.00 and are named; anything else is Eq A-1, and the result
     * is never below 1 (item A-1's own ">= 1"). A null [structural] is the caller stating an A-2 case it has
     * already established; this function never asserts one on its own.
     *
     * @param v the basic wind speed, m/s - A-5c needs it.
     * @param kAtZr k at the reference height zr, from the same exposure as the rest of the calculation - A-5c.
     * @param z0M the ground roughness length of that exposure - A-3's I_zr and A-4b's alpha.
     */
    fun structuralFactor(
        structural: StructuralInput?,
        v: Double = 0.0,
        kAtZr: Double = 1.0,
        z0M: Double = 0.05
    ): StructuralFactor {
        if (structural == null) {
            return StructuralFactor(
                cs = 1.0,
                basis = CsBasis.UNDER_60_M,
                basisEn = "C_s = 1.00: the building is under 60.0 m (Annex 7-A item A-2 case 1)",
                basisAr = "C_s = 1.00 لأن ارتفاع المبنى أقل من 60.0 م (الملحق 7-أ، البند أ-2، الحالة 1)"
            )
        }
        val h = structural.buildingHeightM
        val b = structural.leastPlanDimensionM
        val csCase = when {
            h < 60.0 -> CsBasis.UNDER_60_M
            h < 4.0 * b -> CsBasis.UNDER_FOUR_TIMES_LEAST_DIMENSION
            else -> CsBasis.EQUATION_A_1
        }
        if (csCase != CsBasis.EQUATION_A_1) {
            val en = when (csCase) {
                CsBasis.UNDER_60_M ->
                    String.format(Locale.US, "C_s = 1.00: the height H = %.1f m is under 60.0 m (Annex 7-A item A-2 case 1)", h)
                else ->
                    String.format(
                        Locale.US,
                        "C_s = 1.00: the height H = %.1f m is less than four times the least plan dimension b = %.1f m (Annex 7-A item A-2 case 3)",
                        h, b
                    )
            }
            val ar = when (csCase) {
                CsBasis.UNDER_60_M ->
                    String.format(Locale.US, "C_s = 1.00 لأن الارتفاع H = %.1f م أقل من 60.0 م (الملحق 7-أ، البند أ-2، الحالة 1)", h)
                else ->
                    String.format(
                        Locale.US,
                        "C_s = 1.00 لأن الارتفاع H = %.1f م أقل من أربعة أمثال أقل بعد أفقي في المسقط b = %.1f م (الملحق 7-أ، البند أ-2، الحالة 3)",
                        h, b
                    )
            }
            return StructuralFactor(cs = 1.0, basis = csCase, basisEn = en, basisAr = ar)
        }
        return structuralFactorA1(structural, v, kAtZr, z0M)
    }

    /**
     * Eq A-1 with its terms, for a building outside A-2's three cases.
     */
    fun structuralFactorA1(structural: StructuralInput, v: Double, kAtZr: Double, z0M: Double): StructuralFactor {
        val h = structural.buildingHeightM
        val b = structural.leastPlanDimensionM
        val zr = structural.zrM
        val n1 = structural.naturalFrequencyHz
        val beta = structural.dampingRatio
        require(h > 0.0 && b > 0.0 && zr > 0.0 && z0M > 0.0) { "A-1 needs positive h, b, zr and z0" }
        require(n1 > 0.0 && beta > 0.0) { "A-1 needs a positive n1 and damping ratio" }
        require(v > 0.0 && kAtZr > 0.0) { "A-1 needs a positive V and k at zr for Vm(zr)" }
        require(zr > z0M) { "A-1 needs zr above z0: ln(zr/z0) must be positive" }

        val izr = 1.0 / ln(zr / z0M)                                    // A-3
        val alpha = 0.67 + 0.05 * ln(z0M)                               // A-4b
        val lengthScale = 300.0 * (zr / 200.0).pow(alpha)               // A-4a, Lt = 300 m, zt = 200 m
        val bSquared = 1.0 / (1.0 + 0.9 * ((b + h) / lengthScale).pow(0.63)) // A-4
        val vm = 0.67 * v * sqrt(kAtZr)                                 // A-5c
        val fL = n1 * lengthScale / vm                                  // A-5b
        val sL = 6.8 * fL / (1.0 + 10.2 * fL).pow(5.0 / 3.0)            // A-5a
        val rh = rl(4.6 * h * fL / lengthScale)                         // A-5e into A-5d
        val rb = rl(4.6 * b * fL / lengthScale)                         // A-5f into A-5d
        val rSquared = (Math.PI / (4.0 * beta)) * sL * rh * rb          // A-5
        val nuCross = n1 * sqrt(rSquared / (bSquared + rSquared))       // A-2a
        val gArg = 3600.0 * nuCross                                     // T = 3600 s, A-2
        require(gArg > 1.0) { "A-2's ln(T nu) is not positive for n1 = $n1 Hz" }
        val root = sqrt(2.0 * ln(gArg))
        val g = root + 0.6 / root                                        // A-2
        val csRaw = (1.0 + 2.0 * g * izr * sqrt(bSquared + rSquared)) / (1.0 + 7.0 * izr) // A-1
        val cs = if (csRaw < 1.0) 1.0 else csRaw
        val en = String.format(
            Locale.US,
            "C_s from Eq A-1: I_zr = 1/ln(%.1f/%.2f) = %.4f (A-3); Vm(zr) = 0.67 x %.1f x sqrt(%.3f) = %.3f m/s (A-5c); " +
                "f_L = %.4f (A-5b); S_L = %.4f (A-5a); R_h = %.4f, R_b = %.4f (A-5e, A-5f); B^2 = %.4f (A-4); " +
                "R^2 = %.4f (A-5); nu = %.4f Hz (A-2a); g = %.3f (A-2); so C_s = %.4f%s",
            zr, z0M, izr, v, kAtZr, vm, fL, sL, rh, rb, bSquared, rSquared, nuCross, g, cs,
            if (csRaw < 1.0) ", raised to the 1.00 floor of item A-1" else ""
        )
        val ar = String.format(
            Locale.US,
            "C_s من المعادلة أ-1: I_zr = 1/ln(%.1f/%.2f) = %.4f (أ-3)؛ وVm(zr) = 0.67 x %.1f x جذر(%.3f) = %.3f م/ث (أ-5ج)؛ " +
                "وf_L = %.4f (أ-5ب)؛ وS_L = %.4f (أ-5أ)؛ وR_h = %.4f وR_b = %.4f (أ-5هـ، أ-5و)؛ وB^2 = %.4f (أ-4)؛ " +
                "وR^2 = %.4f (أ-5)؛ وν = %.4f هرتز (أ-2أ)؛ وg = %.3f (أ-2)؛ ومنها C_s = %.4f%s",
            zr, z0M, izr, v, kAtZr, vm, fL, sL, rh, rb, bSquared, rSquared, nuCross, g, cs,
            if (csRaw < 1.0) " بعد رفعها إلى الحد الأدنى 1.00 في البند أ-1" else ""
        )
        return StructuralFactor(
            cs = cs, basis = CsBasis.EQUATION_A_1, basisEn = en, basisAr = ar,
            g = g, izr = izr, bSquared = bSquared, rSquared = rSquared
        )
    }

    /** R_L of Eq A-5d, the aerodynamic admittance function. */
    fun rl(eta: Double): Double {
        if (eta <= 0.0) return 1.0
        return 1.0 / eta - (1.0 / (2.0 * eta * eta)) * (1.0 - exp(-2.0 * eta))
    }

    /**
     * The basis block a sheet opens with, in order: the clause and the equation before any number, then the
     * substitution, then the case behind every coefficient, then the two heights with the k each one read.
     *
     * One statement at the head rather than a suffix on every row: a reader meets the standard first and the
     * numbers after, and the two heights are shown separately because the whole point of 7-5-4 against 7-5-5 is
     * that they give two different k values.
     */
    fun sheetBasis(r: Result): List<String> = listOf(
        "ECP 201 - wind pressure, clause 7-4-1, Eq 7-4; external pressure 7-3-1, Eq 7-1; internal pressure 7-3-2, Eq 7-2",
        r.qBasisEn,
        String.format(
            java.util.Locale.US,
            "C_t = %.2f: %s (Table 2-7)",
            r.ct, r.topography.displayName
        ),
        String.format(
            java.util.Locale.US,
            "Exposure: %s, z0 = %.2f m (7-5-2, Table 3-7)",
            r.exposure.displayName, r.exposure.z0M
        ),
        String.format(
            java.util.Locale.US,
            "k = %.2f at the external height %.1f m (7-5-4, Table 3-7); k = %.2f at the internal height %.1f m (7-5-5, Table 3-7)",
            r.kExternal, r.externalHeightM, r.kInternal, r.internalHeightM
        ),
        r.structuralFactor.basisEn,
        String.format(
            java.util.Locale.US,
            "C_i = %s: %s (Table 4-7)",
            r.openings.signs.joinToString(" and ") { String.format(java.util.Locale.US, "%+.1f", it) },
            r.openings.displayName
        )
    )

    /** The same basis block in Arabic, line for line. */
    fun sheetBasisAr(r: Result): List<String> = listOf(
        "ECP 201 - أحمال الرياح، بند 7-4-1، معادلة 7-4؛ والضغط الخارجي بند 7-3-1، معادلة 7-1؛ والضغط الداخلي بند 7-3-2، معادلة 7-2",
        r.qBasisAr,
        String.format(java.util.Locale.US, "C_t = %.2f: %s (جدول 2-7)", r.ct, r.topography.displayNameAr),
        String.format(
            java.util.Locale.US,
            "منطقة التعرض: %s، وz0 = %.2f م (بند 7-5-2، جدول 3-7)",
            r.exposure.displayNameAr, r.exposure.z0M
        ),
        String.format(
            java.util.Locale.US,
            "k = %.2f عند الارتفاع الخارجي %.1f م (بند 7-5-4، جدول 3-7)؛ وk = %.2f عند الارتفاع الداخلي %.1f م (بند 7-5-5، جدول 3-7)",
            r.kExternal, r.externalHeightM, r.kInternal, r.internalHeightM
        ),
        r.structuralFactor.basisAr,
        String.format(
            java.util.Locale.US,
            "C_i = %s: %s (جدول 4-7)",
            r.openings.signs.joinToString(" و ") { String.format(java.util.Locale.US, "%+.1f", it) },
            r.openings.displayNameAr
        )
    )

    /** One row of the result card: a label and the value it carries, in both languages. */
    data class CardRow(val labelEn: String, val valueEn: String, val labelAr: String, val valueAr: String)

    /**
     * The result card's rows, in the order a reader checks them: q, then the two k values with the height each was
     * read at, then the structural factor's case, then the openings case, then one row per face with its external
     * pressure and its net or nets. Both signs are shown where Table 4-7 gives both - a card that showed one and
     * told the engineer to work out the other would be doing half the job.
     */
    fun cardRows(r: Result): List<CardRow> {
        val rows = mutableListOf<CardRow>()
        rows += CardRow(
            "Basic wind pressure q", String.format(java.util.Locale.US, "%.4f kN/m2", r.qKnM2),
            "ضغط الرياح الأساسي q", String.format(java.util.Locale.US, "%.4f كيلونيوتن/م2", r.qKnM2)
        )
        rows += CardRow(
            "k at the external height", String.format(java.util.Locale.US, "%.2f at %.1f m", r.kExternal, r.externalHeightM),
            "k عند الارتفاع الخارجي", String.format(java.util.Locale.US, "%.2f عند %.1f م", r.kExternal, r.externalHeightM)
        )
        rows += CardRow(
            "k at the internal height", String.format(java.util.Locale.US, "%.2f at %.1f m", r.kInternal, r.internalHeightM),
            "k عند الارتفاع الداخلي", String.format(java.util.Locale.US, "%.2f عند %.1f م", r.kInternal, r.internalHeightM)
        )
        rows += CardRow(
            "Structural factor C_s",
            String.format(java.util.Locale.US, "%.3f - %s", r.structuralFactor.cs, r.structuralFactor.basis.name),
            "معامل المنشأ C_s",
            String.format(java.util.Locale.US, "%.3f - %s", r.structuralFactor.cs, r.structuralFactor.basis.name)
        )
        rows += CardRow(
            "Internal pressure case C_i",
            r.openings.signs.joinToString(" and ") { String.format(java.util.Locale.US, "%+.1f", it) },
            "حالة الضغط الداخلي C_i",
            r.openings.signs.joinToString(" و ") { String.format(java.util.Locale.US, "%+.1f", it) }
        )
        r.faces.forEach { f ->
            val netsEn = f.netKnM2.joinToString(" / ") { String.format(java.util.Locale.US, "%.4f", it) }
            val netsAr = f.netKnM2.joinToString(" / ") { String.format(java.util.Locale.US, "%.4f", it) }
            rows += CardRow(
                "${f.face.displayName} - net",
                String.format(java.util.Locale.US, "%s kN/m2 (P_e %.4f)", netsEn, f.peKnM2),
                "${f.face.displayNameAr} - الصافي",
                String.format(java.util.Locale.US, "%s كيلونيوتن/م2 (P_e %.4f)", netsAr, f.peKnM2)
            )
        }
        return rows
    }

    /** The openings' C_i values, in the table's order, one entry where it prints one sign and two where it prints +/-. */
    fun ciValues(openings: Openings): List<Double> = openings.signs
}
