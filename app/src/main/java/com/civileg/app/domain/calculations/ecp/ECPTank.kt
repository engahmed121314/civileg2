package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warnEn

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.TankDesign
import com.civileg.app.domain.calculations.base.TankSteelBasis
import com.civileg.app.domain.calculations.base.TankResult
import com.civileg.app.domain.calculations.base.TankSafetyCheck
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.base.TankCoverInputs
import com.civileg.app.domain.calculations.base.TankEnvironment
import com.civileg.app.domain.calculations.base.TankExposureClass
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ReinforcementResult
import kotlin.math.*
import kotlin.collections.mutableListOf
import com.civileg.app.domain.entities.CheckDirection

/**
 * تصميم خزانات المياه حسب الكود المصري ECP 203
 * يغطي الخزانات المستطيلة والدائرية (أرضية، مرتفعة، تحت الأرض)
 */
class ECPTank : TankDesign {

    companion object {
        private const val GAMMA_C = 1.5       // معامل أمان الخرسانة
        private const val GAMMA_S = 1.15      // معامل أمان الحديد
        private const val GAMMA_W = 9.81      // وزن وحدة الحجم للماء kN/m³
        private const val CONCRETE_DENSITY = 25.0 // كثافة الخرسانة kN/m³
        /**
         * ECP 203-2025 clause 4-3-2-7 item 2: the bottom face of a slab fixed on the ground takes 0.15% of b.t for every
         * thickness; its top face takes item 1. One rule for both base shapes.
         */
        internal const val BASE_BOTTOM_RHO_MIN = 0.0015
        private const val MIN_WALL_THICKNESS = 250.0 // the tank design notes: tw not less than 250 mm (rectangular)
        private const val MIN_BASE_THICKNESS = 250.0 // سمك أدنى للقاعدة mm
        // Rectangular tanks: ECP 203-2025 Eq 3-3: lateral liquid pressure in tanks, 1.60E is replaced by 1.40E.
        // (the tank design notes use 1.5; the 2025 code governs.)
        private const val LOAD_FACTOR_RECT = 1.4
        private const val MAX_CANTILEVER_WALL_H = 3.0 // m, the tank design notes
        // ECP 203-2025 Tables 4-14/4-15 (printed 4-74): حد إجهاد تشغيل الحديد للتحكم في التشرخ،
        // أسطح شد القسمين الثالث والرابع (خزانات). كل زوج: [أقصى قطر سيخ مم، إجهاد تشغيل مسموح ن/مم²]
        private val CRACK_STRESS_HG = arrayOf(
            doubleArrayOf(10.0, 220.0), doubleArrayOf(12.0, 200.0), doubleArrayOf(18.0, 180.0),
            doubleArrayOf(22.0, 160.0), doubleArrayOf(25.0, 140.0), doubleArrayOf(32.0, 120.0)
        )
        private val CRACK_STRESS_MILD = arrayOf(
            doubleArrayOf(16.0, 140.0), doubleArrayOf(20.0, 120.0), doubleArrayOf(32.0, 100.0)
        )

        /**
         * إجهاد التشغيل المسموح من Tables 4-14/4-15، للأقطار والدرجات المجدولة فقط.
         *
         * The tables are printed for fy 240 (Table 4-14) and for fy 350 and 420 (Table 4-15). Any other grade has no
         * printed table and returns null: the old code lent the high-strength column to every grade above 300, which gave
         * fy 400 - the page's default - a limit the code never printed.
         *
         * The tables are steps on a maximum bar diameter per stress row, not a curve between them. A bar therefore takes
         * the highest stress whose maximum diameter still covers it: 16 mm sits on the 18 mm row at 180, not on an
         * interpolated 186.67. A bar above the largest tabulated diameter has no row at all and returns null rather than
         * taking the last row's value.
         */
        internal fun allowableServiceStress(barDiameter: Double, fy: Double): Double? {
            val table = when (fy) {
                240.0 -> CRACK_STRESS_MILD
                350.0, 420.0 -> CRACK_STRESS_HG
                else -> return null
            }
            return table.firstOrNull { barDiameter <= it[0] }?.get(1)
        }

        private const val GAMMA_Q_WATER = 1.4 // ECP 203-2025 §3-2-1-1 Eq 3-3 note (printed 3-3): للسوائل المحصورة داخل عناصر محددة الأبعاد مثل الخزانات تُستبدل 1.60E بالقيمة 1.40E
    }

    /**
     * The design for [type]. The only location the page asks about is whether the tank is underground: that decides the
     * buoyancy ratio and the backfill recommendation. The elevated case (a tank standing on columns) has no model here,
     * the page says so in words, and no branch below pretends to design one.
     */
    override fun calculateTank(
        length: Double,     // mm
        width: Double,      // mm
        height: Double,     // mm
        waterDepth: Double, // mm
        fcu: Double,
        fy: Double,
        type: TankType,
        coverInputs: TankCoverInputs?
    ): TankResult {
        // Two site conditions decide the cover and neither has a default. A blank one stops the design here rather than
        // letting the engine pick a class on the engineer's behalf.
        val coverChoice = coverInputs ?: throw IllegalArgumentException(
            "Cover needs two site inputs and neither has a default: the exposure class (ECP 203-2025 Table 4-11, which " +
                "sets the minimum cover from Table 4-13 at this fcu) and the environmental condition (Table 2-21, which " +
                "sets the durability cover). Choose both and run the design again."
        )
        val coverSel = coverSelection(fcu, coverChoice)
        InputGuard.positive("length", length)
        InputGuard.positive("width", width)
        InputGuard.positive("height", height)
        InputGuard.positive("waterDepth", waterDepth)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)

        val warnList = mutableListOf<Warn>()
        val recommendations = mutableListOf<String>()
        val safetyChecks = mutableListOf<TankSafetyCheck>()
        val codeNotes = mutableListOf<String>()

        // تحويل إلى متر للنمذجة الإنشائية
        val L = length / 1000.0   // m
        val B = width / 1000.0    // m
        val H = height / 1000.0   // m
        val hW = waterDepth / 1000.0 // m

        // 1. حساب السعة
        val capacityM3 = L * B * hW

        // 2. Thickness
        val isCircular = type == TankType.CIRCULAR || type == TankType.CIRCULAR_GROUND ||
                type == TankType.CIRCULAR_ELEVATED || type == TankType.CIRCULAR_UNDERGROUND
        val wallThickness: Double
        val baseThickness: Double
        if (isCircular) {
            // circular: unchanged app rule (the design reference cover rectangular tanks only)
            wallThickness = max(H / 12.0 * 1000, 200.0).let { ceil(it / 25.0) * 25.0 }
            baseThickness = max(B / 10.0 * 1000, MIN_BASE_THICKNESS).let { ceil(it / 25.0) * 25.0 }
        } else {
            // the tank design notes, printed: cantilever wall tw = H/10, not less than 250 mm (h <= 3.0 m);
            // printed: floor slab tf = Ls/16, not less than 250 mm (Ls = shorter span).
            wallThickness = max(H / 10.0 * 1000, MIN_WALL_THICKNESS).let { ceil(it / 25.0) * 25.0 }
            baseThickness = max(min(L, B) / 16.0 * 1000, MIN_BASE_THICKNESS).let { ceil(it / 25.0) * 25.0 }
        }

        // 3. حساب الإجهادات الهيدروستاتيكية
        val maxPressure = GAMMA_W * hW // kN/m² عند القاعدة

        // 4. تصميم الجدران حسب النوع
        val isUnderground = type == TankType.RECTANGULAR_UNDERGROUND || type == TankType.CIRCULAR_UNDERGROUND

        if (!isCircular) {
            val hMax = max(H, hW)
            val inHeight = hMax <= MAX_CANTILEVER_WALL_H + 1e-9
            safetyChecks.add(TankSafetyCheck(
                "Cantilever Wall Scope (h <= 3.0 m)", hMax, MAX_CANTILEVER_WALL_H, "m", inHeight,
                "NOT ASSESSED above 3.0 m: an open-top tank has no roof/top beam, only the cantilever wall (the tank design notes) is sourced",
                notAssessed = !inHeight
            ))
            val fyTabulated = betaCrTabulated(fy)
            safetyChecks.add(TankSafetyCheck(
                "Crack-Control Table Grade (fy 240/350/420)", fy, 420.0, "N/mm2", fyTabulated,
                "NOT ASSESSED for other grades: ECP 203-2025 Tables 4-14/4-15 exist for fy = 240, 350, 420 only; no interpolation; Section 3 needs fy <= 420",
                notAssessed = !fyTabulated
            ))
            // The base is designed as a floor slab carried on the four wall lines (the tank design notes). That model has a
            // printed source for a floor spanning between walls; a base bearing on soil has none, and both the ground and
            // the underground tank sit on soil. So the row names the model that produced the base steel and the app does
            // not judge the base as a code check. It no longer depends on a location the user picks: the elevated case is
            // off the page, and the two rows that used to gate on it went with it.
            safetyChecks.add(TankSafetyCheck(
                "Base Model (floor on wall supports)", 1.0, 1.0, "-", false,
                "The base is designed as a floor slab carried on the four wall lines, the model the tank design notes print; a base bearing on soil has no sourced model in the references held, so the app does not judge the base",
                notAssessed = true
            ))
            codeNotes.add("Exposure: class ${coverChoice.exposureClass.label} (ECP 203-2025 Table 4-11, chosen on the page); environmental condition ${coverChoice.environment.label} (Table 2-21)")
        } else {
            safetyChecks.add(TankSafetyCheck(
                "Circular Tank Method", 0.0, 1.0, "-", false,
                "NOT ASSESSED: circular wall/base model (hoop M = γh³/15, H/12 thickness) has no printed source; factor 1.40 (Eq 3-3) and the clause 6-5-2-2 minimum steel are applied",
                notAssessed = true
            ))
        }
        // The clause lines the sheet and the report print: only rules this run applied, plus the one model that is the
        // app's own. Each is a clause or table number, never a page. Built before the walls because the wall design is
        // where a per-run line is written, and this list is the only one the sheet and the report read: the wall's own
        // codeNotes list has no field on TankResult to reach a surface through.
        val codeRefs = mutableListOf(
            "COVER ${coverSel.mm.toInt()} mm: ECP 203-2025 ${coverSel.governingTable.uppercase()} (TABLE 4-13 BY EXPOSURE CLASS OF THE TENSION SURFACE, TABLE 2-21 BY ENVIRONMENTAL CONDITION), GREATER GOVERNS.",
            "LIQUID LOAD FACTOR 1.40: ECP 203-2025 EQ 3-3.",
            "WALL MINIMUM STEEL: ECP 203-2025 CLAUSE 4-3-2-7 ITEM 1 (BAND PER FACE, EACH DIRECTION).",
            "CRACK CONTROL: ECP 203-2025 TABLES 4-14 / 4-15 (SERVICE STEEL STRESS), NOT A CRACK-WIDTH CALCULATION.",
            "SHEAR: ECP 203-2025 EQ 4-29.",
            "BASE MINIMUM STEEL: ECP 203-2025 CLAUSE 4-3-2-7 ITEM 1 (TOP FACE) AND ITEM 2 (BOTTOM FACE, 0.15%)."
        )
        if (isCircular) {
            codeRefs.add("CIRCULAR WALL AND BASE MODEL (HOOP TENSION, t = H/12, M = gw h^3/15) IS THE APP'S OWN MODEL, NOT A CODE RULE.")
        }
        codeRefs.add("WALL VERTICAL MINIMUM: ECP 203-2025 CLAUSE 6-5-2-2-1 ALSO FLOORS THE TOTAL AT 0.50% OF Ac,req, THE SECTION THE DESIGN REQUIRED. Ac,req IS TAKEN HERE AS b x d_req, THE DEPTH THE GOVERNING MOMENT REQUIRES AT TABLE 4-1's kMax - AN APP READING: THE PRINT NAMES Ac,req AND DOES NOT DEFINE IT.")
        // ECP 203-2025 clause 6-5-2-2-1 gives the vertical ratio at fcu 30 and at fcu 40 and takes it between them from
        // the linear relation. When this run falls between the two, the sheet names the value that relation produced.
        if (fy >= 350.0 && fcu > 30.0 && fcu < 40.0) {
            codeRefs.add("WALL VERTICAL MINIMUM AT fcu ${fcu.toInt()}: ECP 203-2025 CLAUSE 6-5-2-2-1 GIVES 0.15% AT fcu 30 AND 0.18% AT fcu 40 AND TAKES THE RATIO BETWEEN THEM FROM THE LINEAR RELATION; ${"%.3f".format(table614TensionFace(fy, fcu) * 100)}% IS APPLIED.")
        }

        val wallDesignResult = if (isCircular) {
            designCircularWall(L, B, H, hW, fcu, fy, wallThickness, warnList, codeNotes, safetyChecks, codeRefs, coverSel)
        } else {
            designRectangularWall(L, B, H, hW, fcu, fy, wallThickness, warnList, codeNotes, safetyChecks, coverSel)
        }

        // 5. تصميم القاعدة
        val baseDesignResult = designBase(
            L, B, H, hW, fcu, fy, baseThickness, wallThickness,
            isCircular, isUnderground, warnList, codeNotes, safetyChecks, coverSel
        )

        // The cover the design used, and the table it came from. Table 4-13 sets a minimum by exposure class and Table
        // 2-21 by environmental condition; both apply at once, so the greater governs and the row names it.
        safetyChecks.add(TankSafetyCheck(
            "Concrete Cover", coverSel.mm, coverSel.mm, "mm", true,
            "Table 4-13 class ${coverChoice.exposureClass.label} gives ${coverSel.table413Mm.toInt()} mm; Table 2-21 " +
                "${coverChoice.environment.label} gives ${coverSel.table221Mm.toInt()} mm on the normal-concrete column; " +
                "${coverSel.governingTable} governs",
            direction = CheckDirection.MINIMUM
        ))
        val largestBar = listOf(
            wallDesignResult.barDiameter, wallDesignResult.tiesDiameter,
            baseDesignResult.barDiameter, baseDesignResult.tiesDiameter
        ).maxOrNull() ?: 0.0
        safetyChecks.add(TankSafetyCheck(
            "Cover vs Largest Bar", coverSel.mm, largestBar, "mm", coverSel.mm >= largestBar - 1e-9,
            "ECP 203-2025 Table 4-13 footnote: the cover is in no case less than the largest bar diameter in use",
            direction = CheckDirection.MINIMUM
        ))

        // 6. حساب الكميات
        val wallThicknessM = wallThickness / 1000.0
        val baseThicknessM = baseThickness / 1000.0
        val wallArea = if (isCircular) {
            val radius = min(L, B) / 2.0
            2 * PI * radius * H * wallThicknessM
        } else {
            2 * (L + B) * H * wallThicknessM
        }
        val baseArea = L * B * baseThicknessM
        val concreteVolume = wallArea + baseArea // m³
        val steelWeightKgPerM3 = TankSteelBasis.KG_PER_M3 // the one home of the ratio (base/TankDesign.kt)
        val steelWeight = concreteVolume * steelWeightKgPerM3 // kg
        val cost = 0.0  // not priced: no verified unit rates; a cost exists only from user-entered prices

        // 7. فحص السلامة (computed after the uplift check below): isSafe = no supported check failed; scope gaps are notAssessed checks

        // 8. التحقق من الرفع للخزانات تحت الأرض
        var upliftFS = 0.0
        if (isUnderground) {
            val tankWeight = concreteVolume * CONCRETE_DENSITY
            val upliftForce = L * B * H * GAMMA_W
            upliftFS = tankWeight / upliftForce
            // Computed forces stay informational: the 1.25 acceptance limit has no printed source, so no pass/fail is claimed.
            safetyChecks.add(TankSafetyCheck(
                "Uplift Safety Factor (informational)", upliftFS, 1.25, "-",
                false, "NOT ASSESSED: weight/buoyancy ratio is computed (groundwater at the surface assumed); the 1.25 acceptance limit is an app value, not a code value",
                notAssessed = true
            ))
        }

        val isSafe = safetyChecks.none { !it.isSafe && !it.notAssessed }

        // 9. التوصيات
        recommendations.add("استخدام SBR أو Water-stop في المفاصل الإنشائية")
        recommendations.add("الغطاء ${coverSel.mm.toInt()} مم: القسم ${coverChoice.exposureClass.labelAr} في جدول 4-13 يعطي ${coverSel.table413Mm.toInt()} مم، والحالة البيئية ${coverChoice.environment.labelAr} في جدول 2-21 تعطي ${coverSel.table221Mm.toInt()} مم للخرسانة العادية، والأكبر هو المعتمد (${coverSel.governingTable}).")
        codeNotes.add("Cover ${coverSel.mm.toInt()} mm: Table 4-13 class ${coverChoice.exposureClass.label} gives ${coverSel.table413Mm.toInt()} mm at fcu ${fcu.toInt()}; Table 2-21 ${coverChoice.environment.label} gives ${coverSel.table221Mm.toInt()} mm on the normal-concrete column; ${coverSel.governingTable} governs. The cover is applied on every face: the print was read as applying it to the water-side face, and applying it to both is the app's conservative reading.")
        recommendations.add("معالجة بمياه نظيفة لمدة 7 أيام على الأقل")
        recommendations.add("اختبار التسريب قبل الردم (للخزانات تحت الأرض)")
        if (isUnderground) recommendations.add("توفير طبقة ردم نظيفة حول الخزان")
        if (wallThickness > 350) recommendations.add("اعتبار استخدام سائل إضافي بلاستيكي (Superplasticizer) للقذف")

        return TankResult(
            wallThickness = wallThickness,
            baseThickness = baseThickness,
            wallReinforcement = wallDesignResult,
            baseReinforcement = baseDesignResult,
            capacityM3 = capacityM3,
            concreteVolume = concreteVolume,
            steelWeight = steelWeight,
            cost = cost,
            isSafe = isSafe,
            pressure = maxPressure,
            maxMomentWall = if (isCircular) GAMMA_W * hW * hW * hW / 15.0 else GAMMA_W * hW * hW * hW / 6.0,
            maxMomentBase = if (!isCircular) {
                val ls = min(L, B); val rr = max(L, B) / ls
                val al = if (rr >= 2.0) 1.0 else rr.pow(4) / (1.0 + rr.pow(4))
                val sup = GAMMA_W * hW * hW * hW / 6.0
                max(sup, al * (baseThickness / 1000.0 * CONCRETE_DENSITY + GAMMA_W * hW) * ls * ls / 8.0 - sup)
            } else { val baseSelfWeight = baseThickness / 1000.0 * CONCRETE_DENSITY; val waterPressureOnBase = GAMMA_W * hW; val totalPressure = waterPressureOnBase + baseSelfWeight; val projection = if (isCircular) min(L, B) / 2.0 else min(L, B) / 2.0 - wallThickness / 2000.0; totalPressure * projection * projection / 2.0 },
            maxShearWall = GAMMA_W * hW * hW / 2.0,
            factorOfSafetyUplift = upliftFS,
            structuralSystem = when(type) {
                TankType.RECTANGULAR_GROUND -> "Ground Rectangular - Cantilever Wall Analysis"
                TankType.CIRCULAR_GROUND -> "Ground Circular - Hoop Tension Analysis"
                // Reachable only from a record saved before the elevated case came off the page: it has no model here.
                TankType.RECTANGULAR_ELEVATED -> "Elevated Rectangular - floor framing and column support not modelled"
                TankType.CIRCULAR_ELEVATED -> "Elevated Circular - floor framing and column support not modelled"
                TankType.RECTANGULAR_UNDERGROUND -> "Underground Rectangular - Soil + Hydrostatic"
                TankType.CIRCULAR_UNDERGROUND -> "Underground Circular - Soil + Hydrostatic"
                TankType.RECTANGULAR -> "Rectangular Tank - Cantilever Method"
                TankType.CIRCULAR -> "Circular Tank - Hoop Tension Method"
            },
            recommendations = recommendations,
            safetyChecks = safetyChecks,
            warnings = warnList.map { it.display }, warningsEn = warnList.map { it.en },
            coverMm = coverSel.mm,
            codeRefs = codeRefs
        )
    }

    /**
     * Rectangular wall: cantilever strip fixed at the base, triangular water load (the tank design notes, printed,
     * h <= 3.0 m; the open-top tank has no roof beam, so the notes' two-way / one-way-vertical walls (which need a top support)
     * are not modelled and a warning is raised above 3.0 m).
     * Working M = gamma_w*h^3/6, shear V = gamma_w*h^2/2, Mu = 1.4 M (ECP 203-2025 Eq 3-3).
     * Steel: As = Mu/(betaCr*fy/gamma_s*z) (notes; betaCr = ECP 203-2025 Tables 4-14/4-15), min rho per ECP 203-2025.
     * Horizontal steel: the same minimum, each face (ECP 203-2025, per face and per direction).
     */
    private fun designRectangularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcu: Double, fy: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>, coverSel: CoverSelection
    ): ReinforcementResult {
        val b = 1000.0
        val cover = coverSel.mm
        val maxMoment = GAMMA_W * hW * hW * hW / 6.0      // kN.m/m working
        val maxShear = GAMMA_W * hW * hW / 2.0            // kN/m working
        val Mu = maxMoment * LOAD_FACTOR_RECT
        // ECP 203-2025 clause 6-5-2-2-1 floors the TOTAL vertical steel at 0.50 % of Ac,req beside the table's ratios;
        // the floor is carried into the per-face ratio this path designs to, so the design and the row cannot disagree.
        val asVertFloorAcReq = verticalFloorAcReq(b, Mu * 1e6, fcu, fy)
        val rhoFaceMin = max(rhoMinWallVerticalFace(wallThickness, fy, fcu), asVertFloorAcReq / (2.0 * b * wallThickness))
        val des = designWaterFlexure(Mu * 1e6, fcu, fy, wallThickness, cover, rhoFaceMin)
        val d = des.d
        val K_bal = ECP2025FlexureLimits.kMax(fy)   // ECP 203-2025 Table 4-1
        if (des.K > K_bal) warnList += Warn("المقطع مفرط التسليح - يُنصح بزيادة سمك الجدار", "Section is over-reinforced - increase wall thickness")
        if (!betaCrTabulated(fy)) warnList += Warn("fy = ${fy.toInt()} ليس في جداول βcr (240/350/420): التسليح استرشادي (بدون ضبط الشروخ) ولا يُعتمد", "fy = ${fy.toInt()} is not in the beta_cr tables (240/350/420): reinforcement is indicative (no crack control) and not for approval")
        if (des.minGoverned) codeNotes.add("حكم التسليح الأدنى: max(ρmin = ${"%.3f".format(des.rhoMin * 100)}%·b·t (ECP 203-2025 clause 4-3-2-7 / Table 6-14), 5Φ12/m (the tank design notes))")

        val barDiameter = des.dia
        val spacing = des.spacing
        val asRequired = des.asRequired
        val asProvided = des.asProvided
        val barsPerMeter = ceil(1000.0 / spacing).toInt()

        // Horizontal steel, ECP 203-2025 clause 6-5-2-2-2: the TOTAL of the two faces is not less than 0.25 % of the gross
        // section at fy >= 350 (0.30 % at fy 240); the bar diameter is not less than 0.25 x the vertical bar diameter and
        // not less than 8 mm (5 mm for welded mesh); the spacing is not more than 15 x the vertical bar diameter or 200 mm,
        // whichever is smaller. The 4-3-2-7 band still applies to each face on its own.
        val rhoHorizontalTotal = horizontalTotalMin(fy)
        val asHorizontalFace = max(
            max(rhoMinSection3(wallThickness) * b * wallThickness, rhoHorizontalTotal * b * wallThickness / 2.0),
            5.0 * PI * 10.0 * 10.0 / 4.0   // >= 5Φ10/m secondary steel (the tank design notes)
        )
        val hDiaMin = max(8.0, 0.25 * barDiameter)
        val hBarDia = max(selectBarsSafeECP(asHorizontalFace).first, hDiaMin)
        val hBarArea = PI * hBarDia * hBarDia / 4.0
        val hSpacingCap = min(15.0 * barDiameter, 200.0)
        val hCount = max(5, ceil(asHorizontalFace / hBarArea).toInt())
        val hSpacing = min((1000.0 / hCount).let { floor(it / 10.0) * 10.0 }, hSpacingCap)
        val hBarsPerMeter = ceil(1000.0 / hSpacing).toInt()
        val asHorizontalProvided = (1000.0 / hSpacing) * hBarArea
        val rhoHorizontalBothFaces = 2.0 * asHorizontalProvided / (b * wallThickness)
        safetyChecks.add(TankSafetyCheck(
            "Wall Horizontal Steel, Both Faces", rhoHorizontalBothFaces * 100.0, rhoHorizontalTotal * 100.0, "%",
            rhoHorizontalBothFaces >= rhoHorizontalTotal - 1e-9,
            "ECP 203-2025 clause 6-5-2-2-2: total horizontal steel of the two faces not less than 0.25% (fy >= 350) or 0.30% (fy 240) of b·t",
            direction = CheckDirection.MINIMUM
        ))
        safetyChecks.add(TankSafetyCheck(
            "Wall Horizontal Spacing", hSpacing, hSpacingCap, "mm",
            hSpacing <= hSpacingCap + 1e-9,
            "ECP 203-2025 clause 6-5-2-2-2: spacing not more than 15 x the vertical bar diameter or 200 mm, whichever is smaller; horizontal bar diameter not less than ${hDiaMin.toInt()} mm"
        ))

        val qcu = 0.16 * sqrt(fcu / GAMMA_C)  // ECP 203-2025 Eq 4-29 (printed 4-19)
        val vuWall = maxShear * LOAD_FACTOR_RECT
        val concreteShearCapacity = qcu * b * d / 1000.0
        val shearCheck = vuWall <= concreteShearCapacity
        safetyChecks.add(TankSafetyCheck(
            "Wall Shear Capacity", vuWall, concreteShearCapacity, "kN/m",
            shearCheck, "ECP 203-2025 Eq 4-29 (printed 4-19): Vu = 1.4·γw·h²/2 vs Vc = 0.16·√(fcu/γc)·b·d"
        ))

        // Crack control by service steel stress limit, ECP 203-2025 Tables 4-14/4-15, unfactored moment
        val fsService = maxMoment * 1e6 / (asProvided * des.lever)
        val fsAllowable = allowableServiceStress(barDiameter, fy)
        // Assessed only where the print gives a row to assess against: a tabulated grade (fy 240/350/420), a bar the
        // table covers, and a wall height inside the stack's sourced scope of 3.0 m. Outside it the row is not written at
        // all - a row needs a limit, and the fy warning above already says crack control is indicative at this grade.
        val crackAssessed = fsAllowable != null && max(H, hW) <= MAX_CANTILEVER_WALL_H + 1e-9
        val crackSafe = !crackAssessed || fsService <= fsAllowable!!
        if (fsAllowable != null) {
            safetyChecks.add(TankSafetyCheck(
                "Service Steel Stress (Crack)", fsService, fsAllowable, "MPa",
                fsService <= fsAllowable, "ECP 203-2025 Tables 4-14/4-15: service fs limit by bar diameter, exposure 3&4; the tables print a row for fy 240, 350 and 420 only",
                notAssessed = !crackAssessed
            ))
        }

        val rho = asProvided / (b * wallThickness)
        safetyChecks.add(TankSafetyCheck(
            "Wall Reinforcement Ratio", rho * 100.0, rhoFaceMin * 100.0, "%",
            rho >= rhoFaceMin - 1e-9,
            "ECP 203-2025 clause 6-5-2-2-1: each face not less than max(4-3-2-7 band 0.15% (t<200) to 0.30% (t≥600), the Table 6-14 tension-face value, half of the Table 6-14 0.40% two-face total)",
            direction = CheckDirection.MINIMUM
        ))
        // Table 6-14 puts a floor on the sum of the two faces, not on one face. The wall carries the same bars on both
        // faces, so the total is twice the face steel; carried as its own row so the sum can be read and checked.
        val rhoBothFaces = 2.0 * rho
        safetyChecks.add(TankSafetyCheck(
            "Wall Vertical Steel, Both Faces", rhoBothFaces * 100.0, table614BothFacesTotal() * 100.0, "%",
            rhoBothFaces >= table614BothFacesTotal() - 1e-9,
            "ECP 203-2025 clause 6-5-2-2-1 and Table 6-14 bending row footnote: total of the two faces not less than 0.40%",
            direction = CheckDirection.MINIMUM
        ))
        // ECP 203-2025 clause 6-5-2-2-1's four limits on the vertical steel, beside the table's ratios.
        addVerticalClauseRows(safetyChecks, b, wallThickness, barDiameter, spacing, 2.0 * asProvided, asVertFloorAcReq)

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("Wall: cantilever, M = γw·h³/6, Mu = 1.4·M (the tank design notes; factor ECP 203-2025 Eq 3-3)")
        codeNotes.add("As = Mu/(βcr·fy/γs·z), βcr = ${"%.2f".format(des.beta)} (ECP 203-2025 Table 4-14/4-15); cover ${cover.toInt()} mm (Table 2-21 over Table 4-13)")
        codeNotes.add("Vertical, each face: ${barsPerMeter}Ø${barDiameter.toInt()} @ ${spacing.toInt()}mm = ${"%.3f".format(rho * 100)}%; minimum for the face ${"%.3f".format(rhoFaceMin * 100)}% (ECP 203-2025 clause 6-5-2-2-1, Table 6-14 tension face, half the 0.40% two-face total)")
        codeNotes.add("Vertical, both faces: ${"%.3f".format(rhoBothFaces * 100)}% of b·t, not less than 0.40% (ECP 203-2025 clause 6-5-2-2-1, Table 6-14 bending row footnote)")
        codeNotes.add("Horizontal, each face: ${hBarsPerMeter}Ø${hBarDia.toInt()} @ ${hSpacing.toInt()}mm = ${"%.3f".format(asHorizontalProvided / (b * wallThickness) * 100)}%; both faces ${"%.3f".format(rhoHorizontalBothFaces * 100)}% of b·t (ECP 203-2025 clause 6-5-2-2-2: total not less than ${"%.2f".format(rhoHorizontalTotal * 100)}%, bar diameter not less than ${hDiaMin.toInt()} mm, spacing not more than ${hSpacingCap.toInt()} mm)")

        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = barsPerMeter,
            tiesDiameter = hBarDia,
            tiesSpacing = hSpacing,
            isSafe = shearCheck && crackSafe && rho >= des.rhoMin - 1e-9,
            utilizationRatio = asRequired / asProvided,
            spacing = spacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            description = "V: ${barsPerMeter}Ø${barDiameter.toInt()}@${spacing.toInt()}mm, H: ${hBarsPerMeter}Ø${hBarDia.toInt()}@${hSpacing.toInt()}mm"
        )
    }

    /**
     * ECP 203-2025 clause 6-5-2-2-1's four limits on the vertical steel: the total not less than 0.50 % of Ac,req and not
     * more than 4 % of the actual section, the bar diameter not less than 10 mm, and the spacing not more than 250 mm. The
     * clause also gives 5 mm for welded mesh; this app has no mesh path, so that one is stated in the row text, not applied.
     */
    private fun addVerticalClauseRows(
        safetyChecks: MutableList<TankSafetyCheck>, b: Double, t: Double,
        barDia: Double, spacing: Double, asTotal: Double, floorAcReq: Double
    ) {
        safetyChecks.add(TankSafetyCheck(
            "Wall Vertical Steel, Both Faces vs 0.50% of Ac,req", asTotal, floorAcReq, "mm2/m",
            asTotal >= floorAcReq - 1e-9,
            "ECP 203-2025 clause 6-5-2-2-1: total vertical steel not less than 0.50% of Ac,req, the section the design " +
                "required. Ac,req is taken here as b x d_req at Table 4-1's kMax - an app reading, because the print " +
                "names Ac,req and does not define it",
            direction = CheckDirection.MINIMUM
        ))
        val cap = verticalCapGross(b, t)
        safetyChecks.add(TankSafetyCheck(
            "Wall Vertical Steel, Both Faces vs 4% of b.t", asTotal, cap, "mm2/m",
            asTotal <= cap + 1e-9,
            "ECP 203-2025 clause 6-5-2-2-1: total vertical steel not more than 4% of the actual section b.t"
        ))
        safetyChecks.add(TankSafetyCheck(
            "Wall Vertical Bar Diameter", barDia, 10.0, "mm", barDia >= 10.0 - 1e-9,
            "ECP 203-2025 clause 6-5-2-2-1: vertical bar diameter not less than 10 mm (5 mm for welded wire fabric, " +
                "which this engine does not model)",
            direction = CheckDirection.MINIMUM
        ))
        safetyChecks.add(TankSafetyCheck(
            "Wall Vertical Spacing", spacing, 250.0, "mm", spacing <= 250.0 + 1e-9,
            "ECP 203-2025 clause 6-5-2-2-1: spacing between vertical bars not more than 250 mm"
        ))
    }

    /**
     * تصميم جدار دائري بطريقة شد الحلقة (Hoop Tension)
     * T = γw × h × R عند كل ارتفاع h
     * أقصى شد عند القاعدة: T_max = γw × H × R
     */
    private fun designCircularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcu: Double, fy: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>,
        /** The clause lines the sheet and the report print. The hoop line goes here, not into codeNotes. */
        codeRefs: MutableList<String>,
        coverSel: CoverSelection
    ): ReinforcementResult {
        val radius = min(L, B) / 2.0
        val d = wallThickness - coverSel.mm - 8.0
        val b = 1000.0 // 1m strip

        // أقصى إجهاد شد حلقي عند القاعدة
        // T = γw × H × R (kN/m)
        val maxHoopTension = GAMMA_W * hW * radius

        // أقصى عزم انحناء رأسي للجدار الدائري المثبت من أسفله
        // M = γw·h³/15: literature coefficient for fixed-base cylindrical walls (Timoshenko shell solution), not a code value
        val maxMoment = GAMMA_W * hW * hW * hW / 15.0

        // تصميم التسليح الحلقي
        val fs = fy / GAMMA_S
        // شد حلقي تصميمي: T × γQ = 1.40 (ECP 203-2025 Eq 3-3 note, printed 3-3 — سوائل محصورة/خزانات)
        var asHoopRequired = maxHoopTension * GAMMA_Q_WATER * 1000.0 / fs // mm²/m

        // تصميم التسليح العمودي (للانحناء) - K-method حسب ECP 203
        val Mu_Nmm = maxMoment * GAMMA_Q_WATER * 1e6
        // K-method حسب ECP 203
        val K = Mu_Nmm / (fcu * b * d * d)
        val leverArm = if (0.25 - K / 0.893 > 0) {
            d * (0.5 + sqrt(0.25 - K / 0.893))
        } else {
            d * 0.7
        }
        var asVerticalRequired = Mu_Nmm / (fs * leverArm)
        // ECP 203-2025 clause 6-5-2-2-1 floors the TOTAL vertical steel at 0.50 % of Ac,req as well as the table's ratios.
        val asVertFloorAcReq = verticalFloorAcReq(b, Mu_Nmm, fcu, fy)

        // Clause 4-3-2-7 item 1 (walls of Sections 3 and 4): rhoMinSection3(t) of b.t on each face, each direction.
        // The old 0.4% tension-member rule is gone from the wall. Hoop total = both faces; vertical = the one modelled layer.
        // Vertical bars are the bending direction (base fixity): Table 6-14 bending row applies, per face, and the sum of
        // the two faces is not less than 0.40 %. Hoop bars are the horizontal direction and keep the 4-3-2-7 basis.
        val rhoVertFace = rhoMinWallVerticalFace(wallThickness, fy, fcu)
        var asVertMinFace = rhoVertFace * b * wallThickness
        asHoopRequired = max(asHoopRequired, 2.0 * rhoMinSection3(wallThickness) * b * wallThickness)
        asVertMinFace = max(asVertMinFace, asVertFloorAcReq / 2.0)
        asVerticalRequired = max(asVerticalRequired, asVertMinFace)

        // اختيار الأسياخ العمودية
        val (vertBarDia, vertSpacing) = selectBarsSafeECP(asVerticalRequired)
        val vertBarArea = PI * vertBarDia * vertBarDia / 4
        val vertBarsPerMeter = ceil(1000.0 / vertSpacing).toInt()
        val asVertProvided = (1000.0 / vertSpacing) * vertBarArea

        // Two layers (inside and outside face). No clause read states how hoop tension steel is distributed between the
        // faces, so the required total is split equally: an app decision with no clause behind it. Each layer is chosen alone.
        // ECP 203-2025 clause 6-5-2-2-2 governs these bars as the horizontal direction: the diameter is not less than 0.25 x
        // the vertical bar diameter and not less than 8 mm, and the spacing is not more than 15 x the vertical bar diameter
        // or 200 mm, whichever is smaller. Both are applied to the chosen bars, and the two layers are checked against the
        // clause's percentage.
        val (hoopSelDia, hoopSelSpacing) = selectBarsSafeECP(asHoopRequired / 2.0)
        val hoopDiaMin = max(8.0, 0.25 * vertBarDia)
        val hoopBarDia = max(hoopSelDia, hoopDiaMin)
        val hoopSpacingCap = min(15.0 * vertBarDia, 200.0)
        val hoopSpacing = min(hoopSelSpacing, hoopSpacingCap)
        val hoopBarArea = PI * hoopBarDia * hoopBarDia / 4
        val hoopBarsPerMeter = ceil(1000.0 / hoopSpacing).toInt()
        val asHoopLayer = (1000.0 / hoopSpacing) * hoopBarArea
        val asHoopProvided = 2.0 * asHoopLayer
        val rhoHoopTotal = 2.0 * asHoopLayer / (b * wallThickness)
        safetyChecks.add(TankSafetyCheck(
            "Wall Hoop Steel, Two Layers", rhoHoopTotal * 100.0, horizontalTotalMin(fy) * 100.0, "%",
            rhoHoopTotal >= horizontalTotalMin(fy) - 1e-9,
            "ECP 203-2025 clause 6-5-2-2-2: total horizontal steel of the wall not less than 0.25% (fy >= 350) or 0.30% (fy 240) of b·t",
            direction = CheckDirection.MINIMUM
        ))
        safetyChecks.add(TankSafetyCheck(
            "Wall Hoop Bar Diameter", hoopBarDia, hoopDiaMin, "mm",
            hoopBarDia >= hoopDiaMin - 1e-9,
            "ECP 203-2025 clause 6-5-2-2-2: horizontal bar diameter not less than 0.25 x the vertical bar diameter and not less than 8 mm",
            direction = CheckDirection.MINIMUM
        ))
        safetyChecks.add(TankSafetyCheck(
            "Wall Hoop Spacing", hoopSpacing, hoopSpacingCap, "mm",
            hoopSpacing <= hoopSpacingCap + 1e-9,
            "ECP 203-2025 clause 6-5-2-2-2: spacing not more than 15 x the vertical bar diameter or 200 mm, whichever is smaller"
        ))
        // ECP 203-2025 clause 6-5-2-2-1's four limits on the vertical steel, beside the table's ratios.
        addVerticalClauseRows(safetyChecks, b, wallThickness, vertBarDia, vertSpacing, 2.0 * asVertProvided, asVertFloorAcReq)


        // إجهاد تشغيل الحديد الحلقي (شد خدمة غير مضروب في معاملات) - التحكم في التشرخ Table 4-15
        val steelStress = maxHoopTension * 1000.0 / asHoopProvided // (kN/m -> N/m) / (mm²/m) = MPa
        // Tables 4-14/4-15 print a limit for fy 240, 350 and 420, up to a 32 mm bar. At another grade, or above that
        // diameter, the print has no row for this bar: the stress is reported as a value, no crack-control row and no
        // crack-control verdict is written, and the hoop verdict rests on the area check. The circular repair row gives
        // that state its own row, which is why no second row is added here.
        val fsAllowable = allowableServiceStress(hoopBarDia, fy)
        val hoopAreaOk = asHoopProvided >= asHoopRequired - 1e-9
        val isCrackSafe = fsAllowable?.let { steelStress <= it } ?: hoopAreaOk
        if (fsAllowable == null) {
            codeNotes.add("Hoop bar ${hoopBarDia.toInt()} mm at fy = ${fy.toInt()}: ECP 203-2025 Tables 4-14/4-15 print service-stress rows for fy 240, 350 and 420, up to a 32 mm bar; hoop steel stress ${"%.1f".format(steelStress)} MPa (service, unfactored).")
            codeNotes.add("حديد الحلقات ${hoopBarDia.toInt()} مم عند fy = ${fy.toInt()}: جداول ECP 203-2025 4-14/4-15 تعطي إجهاد التشغيل للدرجات 240 و350 و420 حتى قطر 32 مم؛ إجهاد تشغيل الحديد الحلقي ${"%.1f".format(steelStress)} ن/مم² (غير مضروب).")
        }

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("ECP 203-2025: hoop tension, loads per §3-2-1-1 Eq 3-3 note (printed 3-3); min steel clause 4-3-2-7 item 1; crack per Table 4-15 (printed 4-74)")
        codeNotes.add("Max Hoop Tension T = γw×H×R = ${String.format("%.1f", maxHoopTension)} kN/m")
        // On the clause lines, not on codeNotes: this list is what the sheet's notes block and the report's design notes
        // print, and the percentage below is not derivable from the three rows without arithmetic.
        codeRefs.add("WALL HOOP BARS, TWO LAYERS EACH (INSIDE AND OUTSIDE FACE): ${hoopBarsPerMeter}Ø${hoopBarDia.toInt()} @ ${hoopSpacing.toInt()}mm = ${"%.3f".format(asHoopLayer / (b * wallThickness) * 100)}% PER LAYER, BOTH LAYERS ${"%.3f".format(rhoHoopTotal * 100)}% OF b.t (ECP 203-2025 CLAUSE 6-5-2-2-2: TOTAL NOT LESS THAN ${"%.2f".format(horizontalTotalMin(fy) * 100)}%, DIAMETER NOT LESS THAN ${hoopDiaMin.toInt()} mm, SPACING NOT MORE THAN ${hoopSpacingCap.toInt()} mm)")
        codeNotes.add("The required hoop area is split equally between the two faces. This is an app decision: no clause read states how hoop tension steel is distributed between the two faces.")
        codeNotes.add("حديد الحلقات في طبقتين (الوجه الداخلي والخارجي)، كل طبقة: ${hoopBarsPerMeter}Ø${hoopBarDia.toInt()} @ ${hoopSpacing.toInt()}mm")
        codeNotes.add("المساحة الحلقية المطلوبة مقسومة بالتساوي بين الوجهين. هذا قرار من التطبيق: لم يُقرأ بند ينص على توزيع حديد شد الحلقات بين الوجهين")
        codeNotes.add("Vertical, each face: ${vertBarsPerMeter}Ø${vertBarDia.toInt()} @ ${vertSpacing.toInt()}mm = ${"%.3f".format(asVertProvided / (b * wallThickness) * 100)}%; minimum for the face ${"%.3f".format(rhoVertFace * 100)}% (ECP 203-2025 Table 6-14 bending row)")
        codeNotes.add("Vertical, both faces: ${"%.3f".format(2.0 * asVertProvided / (b * wallThickness) * 100)}% of b·t, not less than 0.40% (ECP 203-2025 Table 6-14 bending row footnote)")

        if (!isCrackSafe) {
            warnList += Warn("التسليح الحلقي الموجود أقل من المطلوب - راجع الاختيار", "Provided hoop reinforcement is less than required - review the selection")
        }

        return ReinforcementResult(
            astRequired = asHoopRequired,
            astProvided = asHoopProvided,
            barDiameter = hoopBarDia,
            numberOfBars = hoopBarsPerMeter,
            tiesDiameter = vertBarDia,
            tiesSpacing = vertSpacing,
            isSafe = isCrackSafe,
            utilizationRatio = asHoopRequired / asHoopProvided,
            spacing = hoopSpacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            description = "Hoop (2 layers, each): ${hoopBarsPerMeter}Ø${hoopBarDia.toInt()}@${hoopSpacing.toInt()}mm, Vert: ${vertBarsPerMeter}Ø${vertBarDia.toInt()}@${vertSpacing.toInt()}mm"
        )
    }

    /**
     * تصميم قاعدة الخزان
     * للقواعد المستطيلة: تصميم كبلاطة باتجاه واحد (ناتئ من الوجه الداخلي للجدار)
     * للقواعد الدائرية: تصميم كبلاطة دائرية
     */
    private fun designBase(
        L: Double, B: Double, H: Double, hW: Double,
        fcu: Double, fy: Double, baseThickness: Double, wallThickness: Double,
        isCircular: Boolean, isUnderground: Boolean,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>, coverSel: CoverSelection
    ): ReinforcementResult {
        val b = 1000.0
        if (!isCircular) return designRectBase(L, B, hW, fcu, fy, baseThickness, wallThickness, warnList, codeNotes, coverSel)
        val d = baseThickness - coverSel.mm - 8.0

        // حمولة القاعدة: وزن الماء + الوزن الذاتي، كناتئ من وجه الجدار (نموذج محافظ؛ قاعدة الخزان الأرضي على التربة
        // لا تتعرض فعليًا لعزم بهذا الحجم). ملاحظة: حمولة التربة والمياه الجوفية للخزانات تحت الأرض غير مضافة (isUnderground
        // لا يغيّر حمولة القاعدة في هذا النموذج).
        val baseSelfWeight = baseThickness / 1000.0 * CONCRETE_DENSITY
        val waterPressureOnBase = GAMMA_W * hW
        val totalPressure = waterPressureOnBase + baseSelfWeight

        // العزم التصميمي: ناتئ من الوجه الداخلي للجدار
        //projection length (from wall face to center of base)
        val projection = if (isCircular) {
            min(L, B) / 2.0
        } else {
            min(L, B) / 2.0 - wallThickness / 2000.0
        }
        val maxMomentBase = totalPressure * projection * projection / 2.0

        // تصميم الانحناء بطريقة K حسب ECP 203 البند 4-2-2-1
        val fs = fy / GAMMA_S
        val Mu_Nmm = maxMomentBase * GAMMA_Q_WATER * 1e6 // ECP 203-2025 Eq 3-3 note (printed 3-3): 1.40 for tanks

        // K-method حسب ECP 203 البند 4-2-2-1
        val K = Mu_Nmm / (fcu * b * d * d)
        val leverArm = if (0.25 - K / 0.893 > 0) {
            d * (0.5 + sqrt(0.25 - K / 0.893))
        } else {
            d * 0.7
        }

        var asRequired = Mu_Nmm / (fs * leverArm)
        // Clause 4-3-2-7 item 1: the tension face of the cantilever base (the top face) takes rho_min of b.t per face,
        // never less than the tank notes' 5 bars of 12 mm per metre.
        val rhoTop = rhoMinSection3(baseThickness)
        val asMin = max(rhoTop * b * baseThickness, 5.0 * PI * 12.0 * 12.0 / 4.0)
        if (asRequired < asMin) {
            asRequired = asMin
            codeNotes.add("تم تطبيق التسليح الأدنى للسطح العلوي للقاعدة ρmin = ${"%.3f".format(rhoTop * 100)}% (ECP 203-2025 البند 4-3-2-7)")
        }
        val asBottomMin = max(BASE_BOTTOM_RHO_MIN * b * baseThickness, 5.0 * PI * 12.0 * 12.0 / 4.0)
        codeNotes.add("Circular base bottom face: minimum ${"%.0f".format(asBottomMin)} mm²/m each way (0.15% of b·t, ECP 203-2025 clause 4-3-2-7 item 2). The circular base is modelled with one layer, so this bottom layer is a stated value and is not in the bar schedule.")
        codeNotes.add("السطح السفلي للقاعدة الدائرية: التسليح الأدنى ${"%.0f".format(asBottomMin)} مم²/م في كل اتجاه (0.15% من b·t، ECP 203-2025 البند 4-3-2-7 فقرة 2). القاعدة الدائرية مصممة بطبقة واحدة، لذلك هذه الطبقة السفلية قيمة مذكورة وليست في جدول التسليح")

        // اختيار التسليح
        val (barDiameter, spacing) = selectBarsSafeECP(asRequired)
        val barArea = PI * barDiameter * barDiameter / 4
        val barsPerMeter = ceil(1000.0 / spacing).toInt()
        val asProvided = (1000.0 / spacing) * barArea

        // فحص القص في اتجاه واحد للقاعدة عند مسافة d من وجه الحائط —
        // نفس معادلة قص البلاطات بالكود (Eq 4-29, printed 4-19): qsu = 0.16*sqrt(fcu/gamma_c)
        val shearArm = (projection - d / 1000.0).coerceAtLeast(0.0)
        val baseVu = totalPressure * shearArm  // kN/m
        val qsu = 0.16 * sqrt(fcu / GAMMA_C)   // MPa
        val baseVc = qsu * 1000.0 * d / 1000.0 // kN/m (b = 1000 mm)
        val baseShearSafe = baseVu <= baseVc
        safetyChecks.add(TankSafetyCheck(
            "Base One-Way Shear", baseVu, baseVc, "kN/m",
            baseShearSafe, "ECP 203-2025 Eq 4-29 (printed 4-19): qsu = 0.16*sqrt(fcu/gamma_c) at d from wall face"
        ))
        if (!baseShearSafe) warnEn(warnList, "ECP 203: Base one-way shear FAILED — increase base thickness")

        codeNotes.add("Base: ${barsPerMeter}Ø${barDiameter.toInt()} @ ${spacing.toInt()}mm (each way)")

        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = barsPerMeter,
            tiesDiameter = barDiameter, // same both ways
            tiesSpacing = spacing,
            isSafe = asProvided >= asRequired - 1e-6 && baseShearSafe,
            utilizationRatio = asRequired / asProvided,
            spacing = spacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            description = "${barsPerMeter}Ø${barDiameter.toInt()} @ ${spacing.toInt()}mm (each way)"
        )
    }


    /** ECP 203-2025 Table 4-13: min cover, Section 3 walls/slabs: 30 mm (fcu <= 25), 25 mm (fcu > 25). */
    internal fun coverSection3(fcu: Double): Double = if (fcu <= 25.0) 30.0 else 25.0

    /**
     * The one cover every tank path uses (design depth, shear depth, bar schedule, sheet and drawing). The code asks for the
     * crack-control cover (Table 4-13) and the durability cover at once, so the larger governs: 35 mm, which is the
     * near-continuous wetting and drying row of Table 2-21 (the permanently wet row of the same table gives 25 mm).
     * Applying it on every face is an app decision (conservative): the print was read as applying to the water side only.
     */
    /**
     * ECP 203-2025 Table 4-13, minimum cover for a WALL, by the exposure class of the tension surface. The print gives a
     * general column and a wall-and-solid-slab column at fcu <= 25 and fcu > 25; the wall column is used here: class one
     * 20/20, two 25/20, three 30/25, four 40/35.
     */
    internal fun table413WallCover(cls: TankExposureClass, fcu: Double): Double {
        val lowGrade = fcu <= 25.0
        return when (cls) {
            TankExposureClass.ONE -> 20.0
            TankExposureClass.TWO -> if (lowGrade) 25.0 else 20.0
            TankExposureClass.THREE -> if (lowGrade) 30.0 else 25.0
            TankExposureClass.FOUR -> if (lowGrade) 40.0 else 35.0
        }
    }

    /**
     * ECP 203-2025 Table 2-21, minimum cover by environmental condition. The table prints a bracketed value for normal
     * concrete and a second for prestressed concrete; a reinforced tank takes the bracketed one: 20, 25, 35, 35, 40 mm
     * in the print's row order.
     */
    internal fun table221Cover(env: TankEnvironment): Double = when (env) {
        TankEnvironment.SEVERE_DRY -> 20.0
        TankEnvironment.DRY_OR_PERMANENTLY_WET -> 25.0
        TankEnvironment.NEAR_CONTINUOUS_WETTING -> 35.0
        TankEnvironment.MODERATE_HUMIDITY -> 35.0
        TankEnvironment.WETTING_DRYING_CYCLES -> 40.0
    }

    /**
     * The cover the design uses: the greater of the Section 3 crack-control floor of Table 4-13, the Table 4-13 class
     * row and the Table 2-21 environmental row. The selection carries the table that governed, so the row and the sheet
     * can name it instead of the engine carrying a constant.
     */
    internal fun coverSelection(fcu: Double, inputs: TankCoverInputs): CoverSelection {
        val table413 = max(coverSection3(fcu), table413WallCover(inputs.exposureClass, fcu))
        val table221 = table221Cover(inputs.environment)
        val governing = when {
            table221 > table413 -> "Table 2-21"
            table413 > table221 -> "Table 4-13"
            else -> "Tables 4-13 and 2-21 (equal)"
        }
        return CoverSelection(max(table413, table221), table413, table221, governing)
    }

    /** The cover a run used, both table values, and which table governed. */
    internal data class CoverSelection(
        val mm: Double,
        val table413Mm: Double,
        val table221Mm: Double,
        val governingTable: String
    )

    /** ECP 203-2025 clause 4-3-2-7 item 1: 0.15% (t < 200) .. 0.30% (t >= 600), linear between, per face, per direction. */
    internal fun rhoMinSection3(t: Double): Double = when {
        t < 200.0 -> 0.0015
        t >= 600.0 -> 0.0030
        else -> 0.0015 + 0.0015 * (t - 200.0) / 400.0
    }

    /**
     * ECP 203-2025 Table 6-14, minimum percentage of vertical wall reinforcement, bending row.
     * The print's three columns are fy = 240, fy >= 350 with fcu >= 40, fy >= 350 with fcu <= 30, and the row gives the
     * tension-face value: 0.25 %, 0.15 %, 0.18 %. A grade between 240 and 350 takes the mild column (onerous): an app
     * decision, the print has no column for it.
     */
    /**
     * ECP 203-2025 clause 6-5-2-2-1 with Table 6-14: the minimum vertical ratio on the tension face. Mild steel takes
     * 0.25%. High-strength steel takes 0.15% at fcu <= 30 and 0.18% at fcu >= 40, and the clause says the ratio between
     * the two is taken from the linear relation of the two, so the gap is the print's rule and not an app choice.
     */
    internal fun table614TensionFace(fy: Double, fcu: Double): Double = when {
        fy < 350.0 -> 0.0025
        fcu <= 30.0 -> 0.0015
        fcu >= 40.0 -> 0.0018
        else -> 0.0015 + (fcu - 30.0) / 10.0 * (0.0018 - 0.0015)
    }

    /** ECP 203-2025 Table 6-14, bending row footnote: the total of the two faces is not less than 0.40 %. */
    internal fun table614BothFacesTotal(): Double = 0.0040

    /**
     * Ac,req of ECP 203-2025 clause 6-5-2-2-1: the concrete section the design required. The clause names Ac,req and does
     * not define it anywhere in 6-5, so this app reads it as b x d_req, where d_req is the effective depth the governing
     * moment requires at Table 4-1's kMax (Eq 4-4, the same kMax the beam, slab and flat-slab engines use). That is an
     * app reading and the sheet says so; if the print is read as defining it another way, this is the one place to change.
     */
    internal fun acReqArea(b: Double, muNmm: Double, fcu: Double, fy: Double): Double {
        val kMax = ECP2025FlexureLimits.kMax(fy)
        val dReq = sqrt(muNmm / (kMax * fcu * b))
        return b * dReq
    }

    /** ECP 203-2025 clause 6-5-2-2-1: the TOTAL vertical steel, both faces, not less than 0.50 % of Ac,req. */
    internal fun verticalFloorAcReq(b: Double, muNmm: Double, fcu: Double, fy: Double): Double =
        0.0050 * acReqArea(b, muNmm, fcu, fy)

    /** ECP 203-2025 clause 6-5-2-2-1: the TOTAL vertical steel, both faces, not more than 4 % of the actual section b.t. */
    internal fun verticalCapGross(b: Double, t: Double): Double = 0.040 * b * t

    /**
     * ECP 203-2025 clause 6-5-2-2-2: the TOTAL horizontal steel of a wall is not less than 0.30 % of the gross section at
     * fy = 240 and 0.25 % at fy >= 350. A grade between 240 and 350 takes the mild column (onerous): an app decision.
     */
    internal fun horizontalTotalMin(fy: Double): Double = if (fy < 350.0) 0.0030 else 0.0025

    /**
     * The minimum for the vertical bars of one wall face: the 4-3-2-7 band, the Table 6-14 tension-face value, and half of
     * the Table 6-14 two-face total, because the wall carries one set on each face.
     */
    internal fun rhoMinWallVerticalFace(t: Double, fy: Double, fcu: Double): Double =
        max(rhoMinSection3(t), max(table614TensionFace(fy, fcu), table614BothFacesTotal() / 2.0))

    /**
     * ECP 203-2025 Tables 4-14 / 4-15, Section 3 and 4 bar-diameter columns.
     * Table 4-14 (mild 240): 16->1.00, 20->0.84, 32->0.69.
     * Table 4-15 (fy 350 / fy 420): 10->1.00/0.92, 12->0.93/0.83, 18->0.85/0.75, 22->0.75/0.67, 25->0.65/0.58, 32->0.56/0.50.
     * A diameter between two tabulated ones takes the next larger tabulated value (lower beta, conservative). No fy interpolation or bucketing.
     */
    internal fun betaCrTabulated(fy: Double): Boolean = fy == 240.0 || fy == 350.0 || fy == 420.0

    /** betaCr for a tabulated fy only. Any other fy returns 1.0 (no crack-control reduction, indicative: the fy applicability check fails). */
    /**
     * betaCr for a tabulated fy only. Any other fy returns 1.0 (no crack-control reduction, indicative: the fy applicability check fails).
     *
     * The rows are steps on a maximum bar diameter, so a bar takes the first row whose diameter covers it. A bar above the
     * largest row (32 mm in both tables) has no row at all and is refused rather than given the last row's value: the print
     * gives no beta there, and a borrowed one would lower the steel. Latent today - the flexure loop only tries 12 to 25 mm -
     * and refused anyway so it cannot become a silent value later.
     */
    internal fun betaCr(dia: Double, fy: Double): Double {
        val rows: List<Pair<Double, Double>> = when (fy) {
            240.0 -> listOf(16.0 to 1.00, 20.0 to 0.84, 32.0 to 0.69)
            350.0 -> listOf(10.0 to 1.00, 12.0 to 0.93, 18.0 to 0.85, 22.0 to 0.75, 25.0 to 0.65, 32.0 to 0.56)
            420.0 -> listOf(10.0 to 0.92, 12.0 to 0.83, 18.0 to 0.75, 22.0 to 0.67, 25.0 to 0.58, 32.0 to 0.50)
            else -> return 1.0
        }
        val row = rows.firstOrNull { it.first >= dia }
            ?: throw IllegalArgumentException(
                "beta_cr has no row for a ${dia.toInt()} mm bar: the tables stop at ${rows.last().first.toInt()} mm, " +
                    "and a value from the last row would be a beta the print does not give"
            )
        return row.second
    }

    internal class FlexureDesign(
        val asRequired: Double, val dia: Double, val spacing: Double, val asProvided: Double,
        val d: Double, val beta: Double, val lever: Double, val K: Double, val rhoMin: Double, val minGoverned: Boolean
    )

    /**
     * Flexural steel for a water-retaining 1 m strip: As = Mu / (betaCr * fy/gamma_s * z) (the tank design notes printed with
     * betaCr from ECP 203-2025 Tables 4-14/4-15), not less than rho_min * b * t (ECP 203-2025).
     * The bar diameter is chosen first because betaCr and d depend on it.
     */
    internal fun designWaterFlexure(
        muNmm: Double, fcu: Double, fy: Double, t: Double, cover: Double, rhoMinOverride: Double? = null
    ): FlexureDesign {
        val b = 1000.0
        val fs = fy / GAMMA_S
        val rhoMin = rhoMinOverride ?: rhoMinSection3(t)
        // the tank design notes: tank slabs/walls, 5-10 bars per metre, minimum main steel 5Φ12/m on the tension side
        val asMin = max(rhoMin * b * t, 5.0 * PI * 12.0 * 12.0 / 4.0)
        var last: FlexureDesign? = null
        for (dia in listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)) {
            val d = t - cover - dia / 2.0
            val K = muNmm / (fcu * b * d * d)
            val z = if (0.25 - K / 0.893 > 0) d * (0.5 + sqrt(0.25 - K / 0.893)) else d * 0.7
            val beta = betaCr(dia, fy)
            val asFlex = muNmm / (beta * fs * z)
            val asReq = max(asFlex, asMin)
            val area = PI * dia * dia / 4.0
            val n = max(5, ceil(asReq / area).toInt())
            val sp = (1000.0 / n).let { floor(it / 10.0) * 10.0 }
            val des = FlexureDesign(asReq, dia, min(sp.coerceAtLeast(50.0), 300.0), (1000.0 / min(sp.coerceAtLeast(50.0), 300.0)) * area, d, beta, z, K, rhoMin, asMin >= asFlex)
            last = des
            if (sp >= 100.0) return des
        }
        return last!!
    }


    /**
     * Rectangular ELEVATED tank floor (the tank design notes, printed and Example 1): wf = tf*gamma_c + gamma_w*h,
     * strip load alpha*wf over the short span Ls (alpha = r^4/(1+r^4), r = L/Ls, one-way alpha = 1 for r >= 2; both ends taken as simple, m = 1).
     * Support moment = wall base moment (gamma_w h^3/6); span moment = alpha*wf*Ls^2/8 - support moment. Mu = 1.4 M (ECP 203-2025 Eq 3-3),
     * governing of the two moments designed (one bar set used both ways), betaCr route, cover Table 4-13, rho_min.
     * Floors on soil have no sourced model: the "Base Model Applicability" check fails and the steel below is indicative only.
     */
    private fun designRectBase(
        L: Double, B: Double, hW: Double, fcu: Double, fy: Double, baseThickness: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>, coverSel: CoverSelection
    ): ReinforcementResult {
        val cover = coverSel.mm
        val ls = min(L, B)
        val r = max(L, B) / ls
        val alpha = if (r >= 2.0) 1.0 else r.pow(4) / (1.0 + r.pow(4))
        val wf = baseThickness / 1000.0 * CONCRETE_DENSITY + GAMMA_W * hW
        val supportM = GAMMA_W * hW * hW * hW / 6.0
        val spanM = alpha * wf * ls * ls / 8.0 - supportM
        // One bar set, placed on the face whose moment governs, and the minimum that applies is that face's minimum:
        // clause 4-3-2-7 item 1 on the top face (support moment at the wall), item 2 (0.15% of b.t) on the bottom face.
        val supportGoverns = supportM >= spanM
        val rhoMinFace = if (supportGoverns) rhoMinSection3(baseThickness) else BASE_BOTTOM_RHO_MIN
        val m = max(supportM, spanM)
        val des = designWaterFlexure(m * LOAD_FACTOR_RECT * 1e6, fcu, fy, baseThickness, cover, rhoMinFace)
        val barsPerMeter = ceil(1000.0 / des.spacing).toInt()
        if (des.minGoverned) codeNotes.add("حكم التسليح الأدنى للقاعدة ρmin = ${"%.3f".format(des.rhoMin * 100)}% (ECP 203-2025)")
        codeNotes.add("Base floor: wf = ${"%.2f".format(wf)} kN/m², α = ${"%.2f".format(alpha)}, M_span = ${"%.2f".format(spanM)}, M_support = ${"%.2f".format(supportM)} kN.m/m (the tank design notes)")
        codeNotes.add("Base: ${barsPerMeter}Ø${des.dia.toInt()} @ ${des.spacing.toInt()}mm (each way), βcr = ${"%.2f".format(des.beta)}")
        codeNotes.add(
            "Base minimum steel: " + (if (supportGoverns) "top face, clause 4-3-2-7 item 1, " + "%.3f".format(rhoMinFace * 100) + "% of b.t" else "bottom face, clause 4-3-2-7 item 2, 0.15% of b.t")
                + "; the 5 bars of 12 mm per metre floor applies on top of it"
        )
        return ReinforcementResult(
            astRequired = des.asRequired,
            astProvided = des.asProvided,
            barDiameter = des.dia,
            numberOfBars = barsPerMeter,
            tiesDiameter = des.dia,
            tiesSpacing = des.spacing,
            isSafe = des.asProvided >= des.asRequired - 1e-6,
            utilizationRatio = des.asRequired / des.asProvided,
            spacing = des.spacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            description = "${barsPerMeter}Ø${des.dia.toInt()} @ ${des.spacing.toInt()}mm (each way)"
        )
    }

    /**
     * اختيار قطر السيخ المناسب
     */
    /**
     * Chooses diameter + spacing so provided steel is never below required:
     * smallest market diameter needing spacing >= 100mm after rounding DOWN to
     * 10mm. The previous count clamp coerceIn(.., 20) under-provided whenever
     * the thickness-based cap allowed 21-25 bars/m, and the 16mm fallback was
     * unchecked.
     */
    private fun selectBarsSafeECP(asRequired: Double): Pair<Double, Double> {
        val availableBars = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        for (dia in availableBars) {
            val area = PI * dia * dia / 4
            val n = ceil(asRequired / area).toInt()
            val sp = (1000.0 / n).let { floor(it / 10.0) * 10.0 }
            if (sp >= 100.0) return dia to min(sp, 300.0)
        }
        val dia = availableBars.last()
        val area = PI * dia * dia / 4
        val n = ceil(asRequired / area).toInt()
        return dia to max((1000.0 / n).let { floor(it / 10.0) * 10.0 }, 50.0)  // congested but never under-provided
    }
}
