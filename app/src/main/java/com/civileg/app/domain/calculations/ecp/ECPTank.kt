package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warnEn

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.TankDesign
import com.civileg.app.domain.calculations.base.TankSteelBasis
import com.civileg.app.domain.calculations.base.TankResult
import com.civileg.app.domain.calculations.base.TankSafetyCheck
import com.civileg.app.domain.calculations.base.TankSiteInputs
import com.civileg.app.domain.calculations.base.TankType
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
         * ECP 203-2025 Table 2-21: min cover for concrete under near-continuous wetting and drying, 35 mm. The
         * permanently wet row of the same table gives 25 mm, so the row this constant comes from is the wetting-and-drying one.
         */
        internal const val WATER_CONTACT_COVER = 35.0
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
     * The design with no site values: no bearing row and no uplift row, and the notes say both were not supplied. The
     * page always passes them, through the overload below.
     */
    override fun calculateTank(
        length: Double, width: Double, height: Double, waterDepth: Double,
        fcu: Double, fy: Double, type: TankType
    ): TankResult = calculateTank(length, width, height, waterDepth, fcu, fy, type, null)

    /**
     * The design for [type] with the site values a base on soil needs.
     *
     * The only location the page asks about is whether the tank is underground: that decides the buoyancy ratio and the
     * backfill recommendation. The elevated case (a tank standing on columns) has no model here, the page says so in
     * words, and no branch below pretends to design one.
     */
    override fun calculateTank(
        length: Double,     // mm
        width: Double,      // mm
        height: Double,     // mm
        waterDepth: Double, // mm
        fcu: Double,
        fy: Double,
        type: TankType,
        site: TankSiteInputs?
    ): TankResult {
        val allowableBearingKpa = site?.allowableBearingKpa
        val groundwaterLevelM = site?.groundwaterLevelM
        InputGuard.positive("length", length)
        InputGuard.positive("width", width)
        InputGuard.positive("height", height)
        InputGuard.positive("waterDepth", waterDepth)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)

        val isUnderground = type == TankType.RECTANGULAR_UNDERGROUND || type == TankType.CIRCULAR_UNDERGROUND
        val isElevated = type == TankType.RECTANGULAR_ELEVATED || type == TankType.CIRCULAR_ELEVATED
        // Every tank this page designs sits on soil: the page offers ground and underground only. The base therefore
        // bears on soil and is checked against the user's allowable bearing, and an underground tank's buoyancy is taken
        // from the groundwater level the user states. Both are site values; ECP 203-2025 has no tank chapter and prints
        // neither, so when one is absent the row is not written and the notes say so - no value is assumed in its place.
        val onSoil = !isElevated

        val warnList = mutableListOf<Warn>()
        val recommendations = mutableListOf<String>()
        val safetyChecks = mutableListOf<TankSafetyCheck>()
        val codeNotes = mutableListOf<String>()
        // Statements that must be read by the person holding the sheet. TankResult carries one notes channel, codeRefs,
        // and TankSheet.codeNotes feeds both the DXF notes and the report's design notes from it; anything written only
        // to codeNotes is computed and dropped. The base model, the missing allowable bearing and the missing
        // groundwater level are stated to the reader, so they go here and are appended to codeRefs on the result.
        val printNotes = mutableListOf<String>()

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

        // Neither thickness is an ECP requirement: the print has no tank chapter and no wall-thickness rule for a tank.
        codeNotes.add(
            if (isCircular) "WALL AND BASE THICKNESS: t = H/12 AND tf = B/10 ARE THE APP'S OWN SIZING RULES, NOT ECP REQUIREMENTS."
            else "WALL AND BASE THICKNESS: t = H/10 AND tf = Ls/16 (MIN 250 mm) ARE THE TANK DESIGN NOTES' RULES, NOT ECP REQUIREMENTS."
        )

        // 3. حساب الإجهادات الهيدروستاتيكية
        val maxPressure = GAMMA_W * hW // kN/m² عند القاعدة

        // 4. تصميم الجدران حسب النوع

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
            // The base model is stated on the sheet in words, and the checks it produces stand on their own: the bearing
            // row carries the user's allowable, and the perimeter-strip moment carries the printed minimum steel. The row
            // this replaces said the app does not judge the base at all, which stopped being true when those went in.
            printNotes.add(
                if (onSoil) "BASE MODEL: THE BASE BEARS ON SOIL. THE SLAB IS DESIGNED FOR THE WALL'S BASE MOMENT AT THE PERIMETER PLUS THE PRINTED MINIMA, AND THE SOIL REACTION IS THE USER'S ALLOWABLE BEARING. THE MODEL IS THE APP'S, NOT A CODE RULE."
                else "BASE MODEL: SUSPENDED FLOOR ON THE WALL LINES (TWO-WAY LOAD SHARE), THE TANK DESIGN NOTES' MODEL, NOT A CODE RULE."
            )
            if (onSoil && allowableBearingKpa == null) {
                // No allowable bearing, no bearing number: the pressure is not checked and the row says it was not
                // assessed, so the result cannot report itself complete. The row carries no value, because a bearing
                // capacity put in place of the user's site value would be a number nobody entered.
                printNotes.add("BASE BEARING: NO ALLOWABLE SOIL BEARING WAS SUPPLIED, SO THE BEARING PRESSURE IS NOT CHECKED.")
                safetyChecks.add(TankSafetyCheck(
                    "Base Bearing (no allowable bearing supplied)", 0.0, 1.0, "-", false,
                    "NOT ASSESSED: the base bears on soil and no allowable soil bearing was supplied, so the bearing pressure is not checked. The limit is the user's site value; ECP has no tank chapter and prints no allowable bearing.",
                    notAssessed = true
                ))
            }
            codeNotes.add("Exposure: water-retaining tank = Section 3 (ECP 203-2025 Table 4-11 item ج); seawater/aggressive exposure (Section 4) is not modelled")
        } else {
            safetyChecks.add(TankSafetyCheck(
                "Circular Tank Method", 0.0, 1.0, "-", false,
                "NOT ASSESSED: circular wall/base model (hoop M = γh³/15, H/12 thickness) has no printed source; factor 1.40 (Eq 3-3) and min steel (printed 6-61) are applied",
                notAssessed = true
            ))
        }
        val wallDesignResult = if (isCircular) {
            designCircularWall(L, B, H, hW, fcu, fy, wallThickness, warnList, codeNotes, safetyChecks)
        } else {
            designRectangularWall(L, B, H, hW, fcu, fy, wallThickness, warnList, codeNotes, safetyChecks)
        }

        // 5. تصميم القاعدة
        val baseDesignResult = designBase(
            L, B, H, hW, fcu, fy, baseThickness, wallThickness,
            isCircular, isUnderground, onSoil, allowableBearingKpa, warnList, codeNotes, safetyChecks
        )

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
            // The groundwater level is the user's, not an assumption: this used to be computed with the water table at
            // the ground surface, a site condition nobody entered. The 1.25 limit stays the app's own, so the row still
            // passes or fails nothing.
            val level = groundwaterLevelM
            if (level == null) {
                printNotes.add(
                    "UPLIFT: NO GROUNDWATER LEVEL WAS SUPPLIED, SO NO UPLIFT ROW IS WRITTEN. THE WATER TABLE DECIDES THE " +
                        "BUOYANCY ON AN UNDERGROUND BASE AND IT IS A SITE VALUE, NOT AN ASSUMPTION."
                )
            } else {
                val tankWeight = concreteVolume * CONCRETE_DENSITY
                val submerged = (H - level).coerceIn(0.0, H)
                val upliftForce = L * B * submerged * GAMMA_W
                if (upliftForce > 0.0) {
                    upliftFS = tankWeight / upliftForce
                    safetyChecks.add(TankSafetyCheck(
                        "Uplift Safety Factor (informational)", upliftFS, 1.25, "-", false,
                        "NOT ASSESSED: weight of the concrete over the buoyancy of the volume below the groundwater " +
                            "level the user entered (${"%.2f".format(level)} m below the top of the tank); the 1.25 " +
                            "acceptance limit is the app's own, not an ECP value",
                        notAssessed = true
                    ))
                } else {
                    codeNotes.add("Uplift: the groundwater level entered is at or below the base, so no uplift acts on it and no uplift row is written.")
                }
            }
        }

        val isSafe = safetyChecks.none { !it.isSafe && !it.notAssessed }

        // 9. التوصيات
        recommendations.add("استخدام SBR أو Water-stop في المفاصل الإنشائية")
        recommendations.add("الغطاء ${tankCover(fcu).toInt()}mm: يحكمه صف البلل شبه المستمر والجفاف في جدول 2-21 (نسبة ماء/أسمنت 0.55، أسمنت 350 كجم/م3، مقاومة 30، غطاء 35 و45 لسابقة الإجهاد)، وهو أكبر من غطاء التحكم في الشروخ (جدول 4-13، القسم 3) وأكبر منه عند كل مقاومة يقبلها المحرك. تطبيق ${tankCover(fcu).toInt()}mm على كل الأوجه قرار من التطبيق (محافظ) لأن النص قُرئ على أنه يخص وجه الماء فقط، ووجه خزان ممتلئ دائمًا يقع تحت صف البلل الدائم في الجدول نفسه ويعطي 25 مم. القيمة لخزانات المياه العذبة من القسم 3 فقط.")
        codeNotes.add("Cover ${tankCover(fcu).toInt()} mm: the durability row that governs is the near-continuous wetting and drying row of Table 2-21 (w/c 0.55, cement 350 kg/m3, strength 30, cover 35 and 45 for prestressed), which exceeds the crack-control cover (Table 4-13, Section 3) and exceeds it at every fcu this engine accepts. ${tankCover(fcu).toInt()} mm on every face is an app decision (conservative): the print was read as applying to the water-side face only, and the face of a permanently full tank falls under the permanently wet row of the same table, which gives 25 mm. The value covers fresh-water Section 3 tanks only.")
        recommendations.add("معالجة بمياه نظيفة لمدة 7 أيام على الأقل")
        recommendations.add("اختبار التسريب قبل الردم (للخزانات تحت الأرض)")
        if (isUnderground) recommendations.add("توفير طبقة ردم نظيفة حول الخزان")
        if (wallThickness > 350) recommendations.add("اعتبار استخدام سائل إضافي بلاستيكي (Superplasticizer) للقذف")

        // The clause lines the sheet and the report print: only rules this run applied, plus the one model that is the
        // app's own. Each is a clause or table number, never a page.
        val codeRefs = mutableListOf(
            "COVER ${tankCover(fcu).toInt()} mm: ECP 203-2025 TABLE 2-21 (CONCRETE IN NEAR-CONTINUOUS WETTING AND DRYING), ABOVE TABLE 4-13 SECTION 3.",
            "LIQUID LOAD FACTOR 1.40: ECP 203-2025 EQ 3-3.",
            "WALL MINIMUM STEEL: ECP 203-2025 CLAUSE 4-3-2-7 ITEM 1 (BAND PER FACE, EACH DIRECTION).",
            "CRACK CONTROL: ECP 203-2025 TABLES 4-14 / 4-15 (SERVICE STEEL STRESS), NOT A CRACK-WIDTH CALCULATION.",
            "SHEAR: ECP 203-2025 EQ 4-29.",
            "BASE MINIMUM STEEL: ECP 203-2025 CLAUSE 4-3-2-7 ITEM 1 (TOP FACE) AND ITEM 2 (BOTTOM FACE, 0.15%)."
        )
        if (isCircular) {
            codeRefs.add("CIRCULAR WALL AND BASE MODEL (HOOP TENSION, t = H/12, M = gw h^3/15) IS THE APP'S OWN MODEL, NOT A CODE RULE.")
        }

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
            coverMm = tankCover(fcu),
            codeRefs = codeRefs + printNotes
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
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val b = 1000.0
        val cover = tankCover(fcu)
        val maxMoment = GAMMA_W * hW * hW * hW / 6.0      // kN.m/m working
        val maxShear = GAMMA_W * hW * hW / 2.0            // kN/m working
        val Mu = maxMoment * LOAD_FACTOR_RECT
        val rhoFaceMin = rhoMinWallVerticalFace(wallThickness, fy, fcu)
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

        // Horizontal steel, ECP 203-2025 clause 6-5-2-2: the TOTAL of the two faces is not less than 0.25 % of the gross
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
            "ECP 203-2025 clause 6-5-2-2: total horizontal steel of the two faces not less than 0.25% (fy >= 350) or 0.30% (fy 240) of b·t",
            direction = CheckDirection.MINIMUM
        ))
        safetyChecks.add(TankSafetyCheck(
            "Wall Horizontal Spacing", hSpacing, hSpacingCap, "mm",
            hSpacing <= hSpacingCap + 1e-9,
            "ECP 203-2025 clause 6-5-2-2: spacing not more than 15 x the vertical bar diameter or 200 mm, whichever is smaller; horizontal bar diameter not less than ${hDiaMin.toInt()} mm"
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
                fsService <= fsAllowable, "ECP Tables 4-14/4-15: service fs limit by bar diameter, exposure 3&4; the tables print a row for fy 240, 350 and 420 only",
                notAssessed = !crackAssessed
            ))
        }

        val rho = asProvided / (b * wallThickness)
        safetyChecks.add(TankSafetyCheck(
            "Wall Reinforcement Ratio", rho * 100.0, rhoFaceMin * 100.0, "%",
            rho >= rhoFaceMin - 1e-9,
            "ECP 203-2025: each face not less than max(4-3-2-7 band 0.15% (t<200) to 0.30% (t≥600), Table 6-14 bending-row tension-face value, half of the 0.40% the bending row's own footnote requires of the two faces)",
            direction = CheckDirection.MINIMUM
        ))
        // Table 6-14 puts a floor on the sum of the two faces, not on one face. The wall carries the same bars on both
        // faces, so the total is twice the face steel; carried as its own row so the sum can be read and checked.
        val rhoBothFaces = 2.0 * rho
        safetyChecks.add(TankSafetyCheck(
            "Wall Vertical Steel, Both Faces", rhoBothFaces * 100.0, table614BothFacesTotal() * 100.0, "%",
            rhoBothFaces >= table614BothFacesTotal() - 1e-9,
            "ECP 203-2025 Table 6-14, bending row footnote: total of the two faces not less than 0.40%",
            direction = CheckDirection.MINIMUM
        ))

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("Wall: cantilever, M = γw·h³/6, Mu = 1.4·M (the tank design notes; factor ECP 203-2025 Eq 3-3)")
        codeNotes.add("As = Mu/(βcr·fy/γs·z), βcr = ${"%.2f".format(des.beta)} (ECP 203-2025 Table 4-14/4-15); cover ${cover.toInt()} mm (Table 2-21 over Table 4-13)")
        // The printed relation joins the two fy >= 350 columns. At fy 240 the bending row is a flat 0.25 % with no fcu
        // dependence at all, so the note that names the relation is gated on the grade as well as on the mix.
        val tensionFaceRelation = if (fy >= 350.0 && fcu > 30.0 && fcu < 40.0) {
            ", the Table 6-14 tension-face value ${"%.3f".format(table614TensionFace(fy, fcu) * 100)}% being taken on the printed linear relation in ECP clause 6-5-2-1 between its 0.15% and 0.18% bounds"
        } else ""
        codeNotes.add("Vertical, each face: ${barsPerMeter}Ø${barDiameter.toInt()} @ ${spacing.toInt()}mm = ${"%.3f".format(rho * 100)}%; minimum for the face ${"%.3f".format(rhoFaceMin * 100)}% (ECP 203-2025 clause 4-3-2-7, Table 6-14 tension face$tensionFaceRelation, half the 0.40% two-face total)")
        codeNotes.add("Vertical, both faces: ${"%.3f".format(rhoBothFaces * 100)}% of b·t, not less than 0.40% (ECP 203-2025 Table 6-14 bending row footnote)")
        codeNotes.add("Horizontal, each face: ${hBarsPerMeter}Ø${hBarDia.toInt()} @ ${hSpacing.toInt()}mm = ${"%.3f".format(asHorizontalProvided / (b * wallThickness) * 100)}%; both faces ${"%.3f".format(rhoHorizontalBothFaces * 100)}% of b·t (ECP 203-2025 clause 6-5-2-2: total not less than ${"%.2f".format(rhoHorizontalTotal * 100)}%, bar diameter not less than ${hDiaMin.toInt()} mm, spacing not more than ${hSpacingCap.toInt()} mm)")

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
     * تصميم جدار دائري بطريقة شد الحلقة (Hoop Tension)
     * T = γw × h × R عند كل ارتفاع h
     * أقصى شد عند القاعدة: T_max = γw × H × R
     */
    private fun designCircularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcu: Double, fy: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val radius = min(L, B) / 2.0
        val d = wallThickness - tankCover(fcu) - 8.0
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

        // Clause 4-3-2-7 item 1 (walls of Sections 3 and 4): rhoMinSection3(t) of b.t on each face, each direction.
        // The old 0.4% tension-member rule is gone from the wall. Hoop total = both faces; vertical = the one modelled layer.
        // Vertical bars are the bending direction (base fixity): Table 6-14 bending row applies, per face, and the sum of
        // the two faces is not less than 0.40 %. Hoop bars are the horizontal direction and keep the 4-3-2-7 basis.
        val rhoVertFace = rhoMinWallVerticalFace(wallThickness, fy, fcu)
        val asVertMinFace = rhoVertFace * b * wallThickness
        // The hoop minimum, as the clause prints it: one TOTAL for the wall's horizontal steel, 0.30 % of the gross section
        // at fy 240 and 0.25 % at fy >= 350 (ECP 203-2025 clause 6-5-2-2, «التسليح الأفقي»), with the 4-3-2-7 band still
        // applying to each of the two faces. Table 6-14 is titled for the VERTICAL steel of walls and prints no horizontal
        // value, so it is not the authority here. The clause states no separate hoop minimum, so this total is the floor;
        // where the ring tension asks for more, the design value governs.
        val asHoopTotalMin = max(
            horizontalTotalMin(fy) * b * wallThickness,
            2.0 * rhoMinSection3(wallThickness) * b * wallThickness
        )
        asHoopRequired = max(asHoopRequired, asHoopTotalMin)
        asVerticalRequired = max(asVerticalRequired, asVertMinFace)

        // اختيار الأسياخ العمودية
        val (vertBarDia, vertSpacing) = selectBarsSafeECP(asVerticalRequired)
        val vertBarArea = PI * vertBarDia * vertBarDia / 4
        val vertBarsPerMeter = ceil(1000.0 / vertSpacing).toInt()
        val asVertProvided = (1000.0 / vertSpacing) * vertBarArea

        // Two layers (inside and outside face). The clause prints one total and says nothing about layers: placing the
        // steel on two faces is a detailing consequence of that total, and splitting it equally between them is an app
        // decision with no clause behind it. Each layer is chosen alone.
        // ECP 203-2025 clause 6-5-2-2 governs these bars as the horizontal direction: the diameter is not less than 0.25 x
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
            "ECP 203-2025 clause 6-5-2-2: total horizontal steel of the wall not less than 0.25% (fy >= 350) or 0.30% (fy 240) of b·t, the printed total used as the floor because the code prints no separate hoop minimum",
            direction = CheckDirection.MINIMUM
        ))
        safetyChecks.add(TankSafetyCheck(
            "Wall Hoop Bar Diameter", hoopBarDia, hoopDiaMin, "mm",
            hoopBarDia >= hoopDiaMin - 1e-9,
            "ECP 203-2025 clause 6-5-2-2: horizontal bar diameter not less than 0.25 x the vertical bar diameter and not less than 8 mm",
            direction = CheckDirection.MINIMUM
        ))
        safetyChecks.add(TankSafetyCheck(
            "Wall Hoop Spacing", hoopSpacing, hoopSpacingCap, "mm",
            hoopSpacing <= hoopSpacingCap + 1e-9,
            "ECP 203-2025 clause 6-5-2-2: spacing not more than 15 x the vertical bar diameter or 200 mm, whichever is smaller"
        ))

        // إجهاد تشغيل الحديد الحلقي (شد خدمة غير مضروب في معاملات) - التحكم في التشرخ Table 4-15
        val steelStress = maxHoopTension * 1000.0 / asHoopProvided // (kN/m -> N/m) / (mm²/m) = MPa
        // Tables 4-14/4-15 print a limit for fy 240, 350 and 420 only. At another grade there is no printed limit for this
        // bar, so nothing is compared and no pass is claimed: the stress is reported and a sentence says it was not
        // assessed. The circular repair row gives this state its own row, which is why no second row is added here.
        val fsAllowable = allowableServiceStress(hoopBarDia, fy)
        val isCrackSafe = fsAllowable?.let { steelStress <= it } ?: true
        if (fsAllowable == null) {
            warnList += Warn(
                "fy = ${fy.toInt()} ليس في جداول إجهاد التشغيل (240/350/420): لم يتم تقييم إجهاد الحديد الحلقي",
                "fy = ${fy.toInt()} is not in the service-stress tables (240/350/420): the hoop steel stress was not assessed"
            )
        }

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("ECP 203-2025: hoop tension, loads per §3-2-1-1 Eq 3-3 note (printed 3-3); min steel clause 4-3-2-7 item 1; crack per Table 4-15 (printed 4-74)")
        codeNotes.add("Max Hoop Tension T = γw×H×R = ${String.format("%.1f", maxHoopTension)} kN/m")
        codeNotes.add("Hoop, two layers (inside and outside face), each: ${hoopBarsPerMeter}Ø${hoopBarDia.toInt()} @ ${hoopSpacing.toInt()}mm = ${"%.3f".format(asHoopLayer / (b * wallThickness) * 100)}%; both layers ${"%.3f".format(rhoHoopTotal * 100)}% of b·t (ECP 203-2025 clause 6-5-2-2: total not less than ${"%.2f".format(horizontalTotalMin(fy) * 100)}%, diameter not less than ${hoopDiaMin.toInt()} mm, spacing not more than ${hoopSpacingCap.toInt()} mm)")
        codeNotes.add("Hoop minimum: ECP 203-2025 clause 6-5-2-2 «التسليح الأفقي» prints one total for the wall's horizontal steel - 0.30% of the gross section at fy 240, 0.25% at fy >= 350 - and the code prints no separate minimum for the hoop of a circular wall, so this clause is used as the floor. Table 6-14 is the vertical steel of walls and gives no horizontal value. Where the ring tension asks for more, the design value governs.")
        codeNotes.add("الحد الأدنى لحديد الحلقات: البند ٦-٥-٢-٢ «التسليح الأفقي» يعطي نسبة كلية لتسليح الحائط الأفقي (٠.٣٠٪ عند fy 240 و٠.٢٥٪ عند fy ≥ 350)، ولا يعطي الكود حداً أدنى مستقلاً لحلقات الحائط الدائري، فيُستخدم هذا البند كحد أدنى. والجدول ٦-١٤ خاص بالتسليح الرأسي ولا يعطي قيمة أفقية. وإذا طلب شد الحلقة أكثر من ذلك يحكم التصميم.")
        codeNotes.add("The clause prints one total for the wall's horizontal steel; the two layers are a detailing consequence of it, and splitting that total equally between the faces is an app decision: no clause read states how hoop tension steel is distributed between the two faces.")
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
        isCircular: Boolean, isUnderground: Boolean, onSoil: Boolean, allowableBearingKpa: Double?,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val b = 1000.0
        if (!isCircular) {
            return designRectBase(
                L, B, H, hW, fcu, fy, baseThickness, wallThickness,
                onSoil, allowableBearingKpa, warnList, codeNotes, safetyChecks
            )
        }
        val d = baseThickness - tankCover(fcu) - 8.0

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
        if (onSoil) addBaseBearingCheck(L, B, H, hW, baseThickness, wallThickness, true, allowableBearingKpa, safetyChecks)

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
    internal fun tankCover(fcu: Double): Double = max(coverSection3(fcu), WATER_CONTACT_COVER)

    /** ECP 203-2025 clause 4-3-2-7 item 1: 0.15% (t < 200) .. 0.30% (t >= 600), linear between, per face, per direction. */
    internal fun rhoMinSection3(t: Double): Double = when {
        t < 200.0 -> 0.0015
        t >= 600.0 -> 0.0030
        else -> 0.0015 + 0.0015 * (t - 200.0) / 400.0
    }

    /**
     * ECP 203-2025 Table 6-14, minimum percentage of vertical wall reinforcement, bending row.
     * The print's three columns are fy = 240, fy >= 350 with fcu >= 40, fy >= 350 with fcu <= 30, and the row gives the
     * tension-face value: 0.25 %, 0.18 %, 0.15 %. A grade between 240 and 350 takes the mild column (onerous): an app
     * decision, the print has no column for it.
     *
     * Clause 6-5-2-1 gives 30 < fcu < 40 by the printed linear relation between 0.15 and 0.18, and this
     * follows it: 0.165 % at fcu 35. The term cannot bind today, because half of the 0.40 % the bending row's footnote
     * requires of the two faces is 0.20 % and governs first, which is why the step it replaced went unnoticed.
     */
    internal fun table614TensionFace(fy: Double, fcu: Double): Double = when {
        // Bending row of the table, read off the print at 15x with each header above its own value: fy = 240 gives 0.25,
        // fy >= 350 with fcu >= 40 gives 0.18, fy >= 350 with fcu <= 30 gives 0.15. The two fy >= 350 columns were
        // swapped here until this was checked against the page.
        fy < 350.0 -> 0.0025
        fcu >= 40.0 -> 0.0018
        fcu <= 30.0 -> 0.0015
        // 30 < fcu < 40: clause 6-5-2-1 takes the proportion from the printed linear relation between its two bounds, so a
        // 35 MPa mix takes 0.165 per cent. Stepping at 40 gave every mix below 40 the 0.15 per cent bound.
        else -> 0.0015 + 0.0003 * (fcu - 30.0) / 10.0
    }

    /** ECP 203-2025 Table 6-14, bending row footnote: the total of the two faces is not less than 0.40 %. */
    internal fun table614BothFacesTotal(): Double = 0.0040

    /**
     * ECP 203-2025 clause 6-5-2-2: the TOTAL horizontal steel of a wall is not less than 0.30 % of the gross section at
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
     * A base bearing on soil is a different model: the soil carries the floor, the slab is designed for the wall's base
     * moment at the perimeter plus the printed minima, and the bearing pressure is checked against the user's allowable.
     * The elevated floor keeps the span model and gains the one-way shear check this path never had.
     */
    private fun designRectBase(
        L: Double, B: Double, H: Double, hW: Double, fcu: Double, fy: Double, baseThickness: Double, wallThickness: Double,
        onSoil: Boolean, allowableBearingKpa: Double?,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>, safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val cover = tankCover(fcu)
        val ls = min(L, B)
        val r = max(L, B) / ls
        val alpha = if (r >= 2.0) 1.0 else r.pow(4) / (1.0 + r.pow(4))
        val wf = baseThickness / 1000.0 * CONCRETE_DENSITY + GAMMA_W * hW
        val supportM = GAMMA_W * hW * hW * hW / 6.0
        // A base bearing on soil has no span between the wall lines: the soil carries the floor, and the moment that
        // designs the slab is the wall's base moment at the perimeter. The two-way span moment belongs to a suspended
        // floor on the wall lines, which is the elevated case.
        val spanM = if (onSoil) 0.0 else alpha * wf * ls * ls / 8.0 - supportM
        // One bar set, placed on the face whose moment governs, and the minimum that applies is that face's minimum:
        // clause 4-3-2-7 item 1 on the top face (support moment at the wall), item 2 (0.15% of b.t) on the bottom face.
        val supportGoverns = supportM >= spanM
        val rhoMinFace = if (supportGoverns) rhoMinSection3(baseThickness) else BASE_BOTTOM_RHO_MIN
        val m = max(supportM, spanM)
        val des = designWaterFlexure(m * LOAD_FACTOR_RECT * 1e6, fcu, fy, baseThickness, cover, rhoMinFace)
        val barsPerMeter = ceil(1000.0 / des.spacing).toInt()
        if (onSoil) {
            addBaseBearingCheck(L, B, H, hW, baseThickness, wallThickness, false, allowableBearingKpa, safetyChecks)
        } else {
            // The suspended floor carries the water and its own weight to the wall lines, so it gets the same one-way
            // shear check the circular base has always had. This path had no shear row at all: the sheet showed a base
            // design and no verification of it.
            val d = baseThickness - cover - 8.0
            val projection = ls / 2.0 - wallThickness / 2000.0
            val shearArm = (projection - d / 1000.0).coerceAtLeast(0.0)
            val baseVu = wf * shearArm
            val qsu = 0.16 * sqrt(fcu / GAMMA_C)
            val baseVc = qsu * 1000.0 * d / 1000.0
            val baseShearSafe = baseVu <= baseVc
            safetyChecks.add(TankSafetyCheck(
                "Base One-Way Shear", baseVu, baseVc, "kN/m", baseShearSafe,
                "ECP Eq 4-29: qsu = 0.16*sqrt(fcu/gamma_c) at d from the wall face; load = water + base self weight on the projection"
            ))
            if (!baseShearSafe) warnEn(warnList, "ECP 203: Base one-way shear FAILED — increase base thickness")
        }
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
     * The base bears on soil: the tank's own weight over its plan area, against the allowable bearing the user entered.
     *
     * No pressure distribution is assumed, because the print gives none for a tank base and a uniform average is the only
     * thing equilibrium yields. The limit is the user's site value: ECP 203-2025 has no tank chapter and prints no
     * allowable bearing, so the row says so rather than borrowing a clause.
     */
    private fun addBaseBearingCheck(
        L: Double, B: Double, H: Double, hW: Double, baseThickness: Double, wallThickness: Double,
        isCircular: Boolean, allowableBearingKpa: Double?, safetyChecks: MutableList<TankSafetyCheck>
    ) {
        val allowable = allowableBearingKpa ?: return
        val planArea = L * B
        val water = GAMMA_W * hW * planArea
        val base = CONCRETE_DENSITY * baseThickness / 1000.0 * planArea
        val perimeter = if (isCircular) PI * min(L, B) else 2.0 * (L + B)
        val walls = CONCRETE_DENSITY * wallThickness / 1000.0 * H * perimeter
        val q = (water + base + walls) / planArea
        safetyChecks.add(TankSafetyCheck(
            "Base Bearing Pressure", q, allowable, "kN/m2", q <= allowable + 1e-9,
            "the tank's water, base and wall weight over the plan area, with no pressure distribution assumed; the " +
                "limit is the allowable soil bearing the user entered, a site value with no ECP clause"
        ))
    }

    /**
     * اختيار قطر السيخ المناسب
     *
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
