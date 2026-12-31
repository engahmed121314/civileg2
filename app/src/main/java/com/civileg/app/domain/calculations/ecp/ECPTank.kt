package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.RebarSubsets

import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warnEn

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.TankDesign
import com.civileg.app.domain.calculations.base.TankSheetBarLine
import com.civileg.app.domain.calculations.base.TankBondLengths
import com.civileg.app.domain.calculations.base.TankSteelBasis
import com.civileg.app.domain.calculations.base.TankResult
import com.civileg.app.domain.calculations.base.TankSafetyCheck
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
        private const val MIN_WALL_THICKNESS = 250.0 // app value, no printed basis in the references held
        private const val MIN_BASE_THICKNESS = 250.0 // سمك أدنى للقاعدة mm
        // Rectangular tanks: ECP 203-2025 Eq 3-3: lateral liquid pressure in tanks, 1.60E is replaced by 1.40E.
        // (1.5 is an app value with no printed basis in the references held; the 2025 code governs.)
        private const val LOAD_FACTOR_RECT = 1.4
        private const val MAX_CANTILEVER_WALL_H = 3.0 // m, app value, no printed basis in the references held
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

        private const val GAMMA_Q_WATER = 1.4 // ECP 203 §3-2-1-1 Eq 3-3 note (printed 3-3): للسوائل المحصورة داخل عناصر محددة الأبعاد مثل الخزانات تُستبدل 1.60E بالقيمة 1.40E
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
        type: TankType
    ): TankResult {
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

        val isCircular = type == TankType.CIRCULAR || type == TankType.CIRCULAR_GROUND ||
                type == TankType.CIRCULAR_ELEVATED || type == TankType.CIRCULAR_UNDERGROUND

        // The plan area of the shape the user asked for. On a circular tank the side the engine is handed is the
        // DIAMETER (CalculatorEngine sizes it as sqrt(4A/pi)), so the area is pi D^2/4 and not D^2: the bounding square
        // over-reported a 6 m circular tank's capacity by 27 per cent, and its base concrete and steel with it. L and B
        // stay the bounding box wherever the code asks for the footprint - the wall's radius is D/2 either way.
        val planAreaM2 = if (isCircular) PI * min(L, B) * min(L, B) / 4.0 else L * B

        // 1. حساب السعة
        val capacityM3 = planAreaM2 * hW

        // 2. Thickness
        val wallThickness: Double
        val baseThickness: Double
        // The governing minimum, before the 25 mm module rounding, kept so the calculation step can print the limit the
        // thickness was measured against instead of naming a rule the page does not show.
        val wallMinMm = if (isCircular) max(H / 12.0 * 1000, 200.0) else max(H / 10.0 * 1000, MIN_WALL_THICKNESS)
        if (isCircular) {
            // circular: app rule, no printed basis. The circular-tank chapter in the references held prints coefficient
            // tables for the ring tension, the wall moment and the base slab, and no thickness rule of any kind.
            wallThickness = wallMinMm.let { ceil(it / 25.0) * 25.0 }
            // app rule with no printed basis, the same as the wall: see TankThicknessBasis.BASE_CIRC_NOTE
            baseThickness = max(B / 10.0 * 1000, MIN_BASE_THICKNESS).let { ceil(it / 25.0) * 25.0 }
        } else {
            // app values, no printed basis in the references held: cantilever wall tw = H/10, not less than 250 mm
            // (h <= 3.0 m); floor slab tf = Ls/16, not less than 250 mm (Ls = shorter span). The circular-tank chapter
            // sizes the wall at the base from the fixing moment through a coefficient table indexed on H²/Dt, not by a ratio of H.
            wallThickness = wallMinMm.let { ceil(it / 25.0) * 25.0 }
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
                "NOT ASSESSED above 3.0 m: an open-top tank has no roof/top beam, so only the cantilever wall is modelled - an app assumption with no printed basis in the references held",
                notAssessed = !inHeight
            ))
            val fyTabulated = betaCrTabulated(fy)
            safetyChecks.add(TankSafetyCheck(
                "Crack-Control Table Grade (fy 240/350/420)", fy, 420.0, "N/mm2", fyTabulated,
                "NOT ASSESSED for other grades: ECP 203 Tables 4-14/4-15 exist for fy = 240, 350, 420 only; no interpolation; Section 3 needs fy <= 420",
                notAssessed = !fyTabulated
            ))
            // The base is designed as a floor slab carried on the four wall lines. That is an app model with no printed
            // basis in the references held; a base bearing on soil has no model either, and both the ground and the
            // underground tank sit on soil. So the row names the model that produced the base steel and the app does
            // not judge the base as a code check. It no longer depends on a location the user picks: the elevated case is
            // off the page, and the two rows that used to gate on it went with it.
            safetyChecks.add(TankSafetyCheck(
                "Base Model (floor on wall supports)", 1.0, 1.0, "-", false,
                "The base is designed as a floor slab carried on the four wall lines, an app model with no printed basis in the references held; a base bearing on soil has no sourced model either, so the app does not judge the base",
                notAssessed = true
            ))
            codeNotes.add("Exposure: water-retaining tank = Section 3 (ECP 203 Table 4-11 item c); seawater/aggressive exposure (Section 4) is not modelled")
        } else {
            safetyChecks.add(TankSafetyCheck(
                "Circular Tank Method", 0.0, 1.0, "-", false,
                "NOT ASSESSED: circular wall/base model (hoop M = γh³/15, H/12 thickness) has no printed source; factor 1.40 (Eq 3-3) and the minimum steel of clause 4-3-2-7 item 1 are applied",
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
            isCircular, isUnderground, warnList, codeNotes, safetyChecks
        )

        // 6. حساب الكميات
        val wallThicknessM = wallThickness / 1000.0
        val baseThicknessM = baseThickness / 1000.0
        // The wall's concrete is the outer envelope minus the void, not the perimeter times the thickness. The perimeter
        // form counts each of the four corner blocks twice, once in each wall run: on a 4 x 3 m tank with 250 mm walls
        // and 2.5 m high it billed 8.75 m3 where 8.13 is built, 0.63 m3 of concrete that does not exist. Both terms are
        // volumes - they were called wallArea and baseArea, and a sum of two areas reads as a solid block to anyone who
        // takes the names at their word, which is how this line was mistaken for one for a year.
        val wallVolume = if (isCircular) {
            val radius = min(L, B) / 2.0
            val innerRadius = max(radius - wallThicknessM, 0.0)
            PI * (radius * radius - innerRadius * innerRadius) * H
        } else {
            val innerL = max(L - 2 * wallThicknessM, 0.0)
            val innerB = max(B - 2 * wallThicknessM, 0.0)
            (L * B - innerL * innerB) * H
        }
        val baseVolume = planAreaM2 * baseThicknessM
        // No roof term: this page models an open-top tank only - no top slab, no roof beam - and its own wall check says
        // so in words. A design with a roof would need its slab added here, and the page does not offer one.
        val concreteVolume = wallVolume + baseVolume // m³
        // The steel figure is not computed here. It is the bar schedule's own total, set in CalculatorEngine.designTank
        // once the schedule can be built from this result: a volumetric ratio printed beside a schedule that lists the
        // bars is two answers to one question, and the BOQ row took the ratio.
        val steelWeight = 0.0 // kg, until the schedule totals it
        val cost = 0.0  // not priced: no verified unit rates; a cost exists only from user-entered prices

        // 7. فحص السلامة (computed after the uplift check below): isSafe = no supported check failed; scope gaps are notAssessed checks

        // 8. التحقق من الرفع للخزانات تحت الأرض
        var upliftFS = 0.0
        if (isUnderground) {
            val tankWeight = concreteVolume * CONCRETE_DENSITY
            val upliftForce = planAreaM2 * H * GAMMA_W
            upliftFS = tankWeight / upliftForce
            // Computed forces stay informational: the 1.25 acceptance limit has no printed source, so no pass/fail is claimed.
            safetyChecks.add(TankSafetyCheck(
                "Uplift Safety Factor (informational)", upliftFS, 1.25, "-",
                false, "NOT ASSESSED: weight/buoyancy ratio is computed (groundwater at the surface assumed); the 1.25 acceptance limit is an app value, not a code value",
                notAssessed = true
            ))
        }

        // The verdict is taken after the anchorage rows below, which need the bond lengths: a check added after this line
        // would print on the page and never reach the verdict.

        // 9. التوصيات
        recommendations.add("استخدام SBR أو Water-stop في المفاصل الإنشائية")
        recommendations.add("الغطاء ${tankCover(fcu).toInt()}mm: يحكمه صف البلل شبه المستمر والجفاف في جدول 2-21 (نسبة ماء/أسمنت 0.55، أسمنت 350 كجم/م3، مقاومة 30، غطاء 35 و45 لسابقة الإجهاد)، وهو أكبر من غطاء التحكم في الشروخ (جدول 4-13، القسم 3) وأكبر منه عند كل مقاومة يقبلها المحرك. تطبيق ${tankCover(fcu).toInt()}mm على كل الأوجه قرار من التطبيق (محافظ) لأن النص قُرئ على أنه يخص وجه الماء فقط، ووجه خزان ممتلئ دائمًا يقع تحت صف البلل الدائم في الجدول نفسه ويعطي 25 مم. القيمة لخزانات المياه العذبة من القسم 3 فقط.")
        codeNotes.add("Cover ${tankCover(fcu).toInt()} mm: the durability row that governs is the near-continuous wetting and drying row of Table 2-21 (w/c 0.55, cement 350 kg/m3, strength 30, cover 35 and 45 for prestressed), which exceeds the crack-control cover (Table 4-13, Section 3) and exceeds it at every fcu this engine accepts. ${tankCover(fcu).toInt()} mm on every face is an app decision (conservative): the print was read as applying to the water-side face only, and the face of a permanently full tank falls under the permanently wet row of the same table, which gives 25 mm. The value covers fresh-water Section 3 tanks only.")
        recommendations.add("معالجة بمياه نظيفة لمدة 7 أيام على الأقل")
        recommendations.add("اختبار التسريب قبل الردم (للخزانات تحت الأرض)")
        if (isUnderground) recommendations.add("توفير طبقة ردم نظيفة حول الخزان")
        if (wallThickness > 350) recommendations.add("اعتبار استخدام سائل إضافي بلاستيكي (Superplasticizer) للقذف")

        // The clause and table lines this run actually applied, in this engine's own wording. The sheet prints these
        // (base/TankDesign.kt TankSheetClauses) instead of a list kept beside the page: that list named Table 4-13 as
        // the cover source while the cover below comes from Table 2-21, and called the minimum-steel rule an app value
        // while the design applies clause 4-3-2-7 item 1.
        val coverUsed = tankCover(fcu)
        val sheetRefs = mutableListOf<String>()
        sheetRefs += "COVER ${coverUsed.toInt()} mm: ECP 203 TABLE 2-21 (NEAR-CONTINUOUS WETTING AND DRYING, 35 mm), ABOVE TABLE 4-13 SECTION 3 (${coverSection3(fcu).toInt()} mm AT fcu ${fcu.toInt()}); EVERY FACE IS AN APP DECISION."
        sheetRefs += "LIQUID LOAD FACTOR 1.40: ECP 203 EQ 3-3."
        if (!isCircular) {
            sheetRefs += "MIN STEEL EACH FACE AND DIRECTION: ECP 203 CLAUSE 4-3-2-7 ITEM 1, ${"%.3f".format(rhoMinSection3(wallThickness) * 100)}% OF b x t AT t = ${wallThickness.toInt()} mm."
            sheetRefs += "BASE BOTTOM FACE MIN STEEL: ECP 203 CLAUSE 4-3-2-7 ITEM 2, 0.15% OF b x t."
            sheetRefs += "SHEAR: ECP 203 EQ 4-29."
            if (betaCrTabulated(fy)) sheetRefs += "CRACK CONTROL: ECP 203 TABLES 4-14/4-15, SERVICE STEEL STRESS BY BAR DIAMETER."
            sheetRefs += "5 BARS OF 12 mm PER METRE MINIMUM FLOOR: THE TANK DESIGN NOTES, NOT A CODE CLAUSE."
        } else {
            sheetRefs += "HOOP MIN STEEL: ECP 203 CLAUSE 4-3-2-7 ITEM 1, EACH FACE, EACH DIRECTION; THE EQUAL SPLIT BETWEEN THE TWO FACES IS AN APP DECISION."
            // The percentage is not derivable from the rows without arithmetic, so the line states it and the limits the
            // bars were chosen under.
            sheetRefs += "WALL HOOP BARS, TWO LAYERS EACH (INSIDE AND OUTSIDE FACE): ${wallDesignResult.numberOfBars} BARS OF ${wallDesignResult.barDiameter.toInt()} mm AT ${wallDesignResult.spacing.toInt()} mm = ${"%.3f".format(wallDesignResult.astProvided / 2.0 / (1000.0 * wallThickness) * 100)}% PER LAYER, BOTH LAYERS ${"%.3f".format(wallDesignResult.astProvided / (1000.0 * wallThickness) * 100)}% OF b.t (ECP 203 CLAUSE 6-5-2-2-2: TOTAL NOT LESS THAN ${"%.2f".format(horizontalTotalMin(fy) * 100)}%, DIAMETER NOT LESS THAN ${max(8.0, 0.25 * wallDesignResult.tiesDiameter).toInt()} mm, SPACING NOT MORE THAN ${min(15.0 * wallDesignResult.tiesDiameter, 200.0).toInt()} mm). THE BOOK'S CLAUSE IS FOR A WALL IN COMPRESSION, WHERE THE HORIZONTAL STEEL TIES THE VERTICAL; APPLIED HERE AS A FLOOR TO A WATER-RETAINING WALL IN BENDING - AN APP DECISION."
            sheetRefs += "HOOP AND BASE SHEAR: ECP 203 EQ 4-29."
            sheetRefs += if (betaCrTabulated(fy))
                "HOOP CRACK CONTROL: ECP 203 TABLE 4-15 SERVICE STEEL STRESS LIMIT."
            else
                "HOOP CRACK CONTROL: NO ROW AT fy ${fy.toInt()} IN TABLES 4-14/4-15 - THE HOOP VERDICT RESTS ON THE AREA CHECK."
        }

        // The lengths a bar is cut to (ECP 203-2025 clause 4-2-5-1 Eq 4-66 with Eq 4-67, and clause 4-2-5-4-1 for the
        // lap). alpha is Table (4-7)'s straight end, 1.00: the engine designs no hook geometry, and the straight end is
        // the longest row of that table, so the number errs long rather than short. eta is clause 4-2-5-1 (ب): 1.30 for
        // a horizontal bar in tension with more than 300 mm of concrete cast below it, 1.00 otherwise. A wall's
        // horizontal or hoop bars stand under the whole height of the lift, and a base bar under the base slab, so the
        // concrete below them is the wall height and the base thickness; a base of 300 mm or less takes 1.00, which is
        // the clause read rather than a fixed 1.30.
        // Both groups are taken as spliced at one section, the conservative reading of a construction joint. At a
        // splicedFraction of 1.0 the clause 4-2-5-4-1 area test cannot allow a plain lap, so the areas passed for a
        // group the engine keeps no separate pair for cannot change that group's answer.
        // Circular: barDiameter is the hoop bar (circumferential, horizontal) and tiesDiameter the vertical bar.
        // Rectangular: barDiameter is the wall vertical bar and tiesDiameter the horizontal bar.
        val baseEta = if (baseThickness > 300.0) EcpTankBondLength.ETA_HORIZONTAL else EcpTankBondLength.ETA_OTHER
        val verticalLd = EcpTankBondLength.developmentLengthMm(
            if (isCircular) wallDesignResult.tiesDiameter else wallDesignResult.barDiameter,
            fcu, fy, eta = EcpTankBondLength.ETA_OTHER
        )
        val horizontalLd = EcpTankBondLength.developmentLengthMm(
            if (isCircular) wallDesignResult.barDiameter else wallDesignResult.tiesDiameter,
            fcu, fy, eta = EcpTankBondLength.ETA_HORIZONTAL
        )
        val baseLd = EcpTankBondLength.developmentLengthMm(
            baseDesignResult.barDiameter, fcu, fy, eta = baseEta
        )
        val bondLengths = TankBondLengths(
            wallVerticalDevelopmentMm = verticalLd,
            wallVerticalLapMm = EcpTankBondLength.lapLengthMm(
                verticalLd, wallDesignResult.astProvided, wallDesignResult.astRequired, 1.0
            ),
            wallHorizontalDevelopmentMm = horizontalLd,
            wallHorizontalLapMm = EcpTankBondLength.lapLengthMm(
                horizontalLd, wallDesignResult.astProvided, wallDesignResult.astRequired, 1.0
            ),
            baseDevelopmentMm = baseLd,
            baseLapMm = EcpTankBondLength.lapLengthMm(
                baseLd, baseDesignResult.astProvided, baseDesignResult.astRequired, 1.0
            )
        )
        if (bondLengths.isRecorded) {
            val across = if (isCircular) "HOOP" else "HORIZONTAL"
            sheetRefs += "DEVELOPMENT AND LAP: ECP 203 EQ 4-66 WITH EQ 4-67 AND THE 40-PHI FLOOR OF CLAUSE 4-2-5-1; LAP 1.3 Ld BY CLAUSE 4-2-5-4-1. VERTICAL Ld ${bondLengths.wallVerticalDevelopmentMm.roundToInt()} mm, LAP ${bondLengths.wallVerticalLapMm.roundToInt()} mm; $across Ld ${bondLengths.wallHorizontalDevelopmentMm.roundToInt()} mm, LAP ${bondLengths.wallHorizontalLapMm.roundToInt()} mm; BASE Ld ${bondLengths.baseDevelopmentMm.roundToInt()} mm, LAP ${bondLengths.baseLapMm.roundToInt()} mm."
        }

        // The lengths were computed and printed, and nothing asked whether the design has room for them: a lap that does
        // not fit in the wall, or a base bar that cannot develop inside the base, printed a number a detailer would then
        // draw. Both comparisons are the design's own geometry against the length the code formula requires - no
        // coefficient enters here that is not already in the length.
        if (bondLengths.isRecorded) {
            // The joint draws its lap from the top of the base upward, so the length the wall has to carry it in is the
            // wall's height above the base top.
            val wallAboveBaseMm = H * 1000.0
            safetyChecks.add(TankSafetyCheck(
                "Wall-Base Lap Within The Wall", wallAboveBaseMm, bondLengths.wallVerticalLapMm, "mm",
                wallAboveBaseMm + 1e-6 >= bondLengths.wallVerticalLapMm,
                "ECP 203 CLAUSE 4-2-5-4-1: the lap the wall-base joint draws (1.3 Ld) against the wall's height above the " +
                    "base top, which is the length that has to carry it. Available ${wallAboveBaseMm.roundToInt()} mm.",
                direction = CheckDirection.MINIMUM
            ))
            // The base bar runs from the wall face to the base edge, less the cover that end sits at.
            val baseRunMm = (min(L, B) * 1000.0 - wallThickness) / 2.0 - coverUsed
            safetyChecks.add(TankSafetyCheck(
                "Base Bar Development Within The Base", baseRunMm, bondLengths.baseDevelopmentMm, "mm",
                baseRunMm + 1e-6 >= bondLengths.baseDevelopmentMm,
                "ECP 203 CLAUSE 4-2-5-1 EQ 4-66: the base bar's development length against the run it has from the wall " +
                    "face to the base edge less the cover. Available ${baseRunMm.roundToInt()} mm.",
                direction = CheckDirection.MINIMUM
            ))
        }

        val isSafe = safetyChecks.none { !it.isSafe && !it.notAssessed }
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
            waterDepthMm = hW * 1000.0,
            bondLengths = bondLengths,
            minWallThicknessMm = wallMinMm,
            codeRefs = sheetRefs
        )
    }

    /**
     * Rectangular wall: cantilever strip fixed at the base, triangular water load. The cantilever is sound engineering
     * but no printed basis for it is in the references held, so it is an app model; h <= 3.0 m is an app limit, and the
     * open-top tank has no roof beam, so two-way / one-way-vertical walls (which need a top support) are not modelled and
     * a warning is raised above 3.0 m.
     * Working M = gamma_w*h^3/6, shear V = gamma_w*h^2/2, Mu = 1.4 M (ECP 203-2025 Eq 3-3).
     * Steel: As = Mu/(betaCr*fy/gamma_s*z) (app method; betaCr = ECP 203-2025 Tables 4-14/4-15), min rho per ECP 203-2025.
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
        // ECP 203 clause 6-5-2-2-1 floors the TOTAL vertical steel at 0.50% of Ac,req beside the table's ratios; the floor
        // is carried into the per-face ratio this path designs to, so the design and the row cannot disagree.
        val asVertFloorAcReq = verticalFloorAcReq(b, Mu * 1e6, fcu, fy)
        val rhoFaceMin = max(rhoMinWallVerticalFace(wallThickness, fy, fcu), asVertFloorAcReq / (2.0 * b * wallThickness))
        // 4-2-1-2-ح item 1: a section in bending takes the rule behind Eq [4-9] - Eq [4-9] on b.d as a threshold, the
        // minimum 1.3 x the calculated steel and not above Eq [4-9], that clause's floors under both. The wall's
        // vertical steel is that section, so the rule is a third minimum beside the band and Table 6-14, on b.d and
        // governed by the same greater-of rule. The engine evaluates it; the caller only says that it applies.
        val des = designWaterFlexure(Mu * 1e6, fcu, fy, wallThickness, cover, rhoFaceMin, applyFlexuralMin = true)
        val d = des.d
        val K_bal = ECP2025FlexureLimits.kMax(fy)   // ECP 203 Table 4-1
        if (des.K > K_bal) warnList += Warn("المقطع مفرط التسليح - يُنصح بزيادة سمك الجدار", "Section is over-reinforced - increase wall thickness")
        if (!betaCrTabulated(fy)) warnList += Warn("fy = ${fy.toInt()} ليس في جداول βcr (240/350/420): التسليح استرشادي (بدون ضبط الشروخ) ولا يُعتمد", "fy = ${fy.toInt()} is not in the beta_cr tables (240/350/420): reinforcement is indicative (no crack control) and not for approval")
        if (des.minGoverned) codeNotes.add("حكم التسليح الأدنى: max(ρmin = ${"%.3f".format(des.rhoMin * 100)}%·b·t (ECP 203 البند 4-3-2-7 وجدول 6-14), 5Φ12/m (app value, no printed basis in the references held))")

        val barDiameter = des.dia
        val spacing = des.spacing
        val asRequired = des.asRequired
        val asProvided = des.asProvided
        val barsPerMeter = ceil(1000.0 / spacing).toInt()

        // Horizontal steel, ECP 203 clause 6-5-2-2: the TOTAL of the two faces is not less than 0.25% of the gross
        // section at fy >= 350 (0.30% at fy 240); the bar diameter is not less than 0.25 x the vertical bar diameter and
        // not less than 8 mm (5 mm for welded mesh); the spacing is not more than 15 x the vertical bar diameter or 200 mm,
        // whichever is smaller. The 4-3-2-7 band still applies to each face on its own.
        val rhoHorizontalTotal = horizontalTotalMin(fy)
        val asHorizontalFace = max(
            max(rhoMinSection3(wallThickness) * b * wallThickness, rhoHorizontalTotal * b * wallThickness / 2.0),
            5.0 * PI * 10.0 * 10.0 / 4.0   // >= 5Φ10/m secondary steel (app value, no printed basis in the references held)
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
            "ECP 203 clause 6-5-2-2: total horizontal steel of the two faces not less than 0.25% (fy >= 350) or 0.30% (fy 240) of b·t",
            direction = CheckDirection.MINIMUM
        ))
        safetyChecks.add(TankSafetyCheck(
            "Wall Horizontal Spacing", hSpacing, hSpacingCap, "mm",
            hSpacing <= hSpacingCap + 1e-9,
            "ECP 203 clause 6-5-2-2: spacing not more than 15 x the vertical bar diameter or 200 mm, whichever is smaller; horizontal bar diameter not less than ${hDiaMin.toInt()} mm"
        ))

        // ECP 203 clause 6-5-2-2-1's four limits on the vertical steel, beside the table's ratios.
        addVerticalClauseRows(safetyChecks, b, wallThickness, barDiameter, spacing, 2.0 * asProvided, asVertFloorAcReq)

        val qcu = 0.16 * sqrt(fcu / GAMMA_C)  // ECP 203 Eq 4-29 (printed 4-19)
        val vuWall = maxShear * LOAD_FACTOR_RECT
        val concreteShearCapacity = qcu * b * d / 1000.0
        val shearCheck = vuWall <= concreteShearCapacity
        safetyChecks.add(TankSafetyCheck(
            "Wall Shear Capacity", vuWall, concreteShearCapacity, "kN/m",
            shearCheck, "ECP 203 Eq 4-29: Vu = 1.4·γw·h²/2 vs Vc = 0.16·√(fcu/γc)·b·d"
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
                fsService <= fsAllowable, "ECP 203 Tables 4-14/4-15: service fs limit by bar diameter, exposure 3&4; the tables print a row for fy 240, 350 and 420 only",
                notAssessed = !crackAssessed
            ))
        }

        val rho = asProvided / (b * wallThickness)
        // Table 6-14 puts its 0.40% floor on the sum of the two faces, and that floor is already one of the terms the face
        // limit takes below (half of it, because the wall carries the same bars on both faces). A separate two-face row
        // could therefore never fail while the face row passed: it would be a restatement of the face row, not a second
        // check, so the sum is reported in this row's own text and in the notes instead of as a row of its own.
        val rhoBothFaces = 2.0 * rho
        // Which of the wall's three minimums governs, named from the numbers rather than assumed: the face ratio on b.t,
        // Eq [4-9] on b.d, or five 12 mm bars per metre (an app value).
        // Read off the design, not recomputed: the row prints the area the design applied and the rule it came from, so
        // the label and the number cannot come from different rules.
        val faceArea = rhoFaceMin * b * wallThickness
        val eq49Area = des.flexuralMinArea
        val fiveBarsArea = 5.0 * PI * 12.0 * 12.0 / 4.0
        val governingArea = des.governingMinArea
        val governingRatio = governingArea / (b * wallThickness)
        val governingRule = des.governingMinRule + " = ${"%.0f".format(governingArea)} mm²/m = ${"%.3f".format(governingRatio * 100)}% of b·t" + when {
            des.governingMinRule.contains("five bars") -> ", above the face minimum of ${"%.3f".format(rhoFaceMin * 100)}% and Eq [4-9]'s ${"%.0f".format(eq49Area)} mm²/m"
            des.governingMinRule.contains("Eq [4-9]") -> ", ${"%.3f".format(eq49Area / (b * des.d) * 100)}% of b·d (1.3 x the calculated steel, capped by Eq [4-9]), above the face minimum of ${"%.3f".format(rhoFaceMin * 100)}% on b·t"
            eq49Area > governingArea - 1e-9 -> " (the greater of the clause 4-3-2-7 band 0.15% below 200 mm to 0.30% from 600 mm, the Table 6-14 tension-face value and half of the Table 6-14 0.40% two-face total)"
            else -> " (the greater of the clause 4-3-2-7 band 0.15% below 200 mm to 0.30% from 600 mm, the Table 6-14 tension-face value and half of the Table 6-14 0.40% two-face total), above Eq [4-9]'s ${"%.0f".format(eq49Area)} mm²/m"
        }
        safetyChecks.add(TankSafetyCheck(
            "Wall Reinforcement Ratio", rho * 100.0, governingRatio * 100.0, "%",
            rho >= governingRatio - 1e-9,
            "ECP 203: the governing minimum is " + governingRule +
                "; over both faces ${"%.3f".format(rhoBothFaces * 100)}% against the Table 6-14 0.40% total",
            direction = CheckDirection.MINIMUM
        ))
        codeNotes.add("Governing wall minimum: " + governingRule + ".")
        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("Wall: cantilever, M = γw·h³/6, Mu = 1.4·M (app model, no printed basis in the references held; factor ECP 203 Eq 3-3)")
        codeNotes.add("As = Mu/(βcr·fy/γs·z), βcr = ${"%.2f".format(des.beta)} (ECP 203 Tables 4-14/4-15); cover ${cover.toInt()} mm (Table 2-21 over Table 4-13)")
        val barNotes = mutableListOf<String>()
        barNotes.addAll(TankSheetBarLine.notes("VERTICAL", barsPerMeter, barDiameter.toInt(), spacing.toInt()))
        codeNotes.add("Vertical minimum for one face: ${"%.3f".format(rhoFaceMin * 100)}% of b·t = ${"%.0f".format(rhoFaceMin * b * wallThickness)} mm²/m, the greater of the clause 4-3-2-7 band, the Table 6-14 tension-face value and half the Table 6-14 0.40% two-face total; provided on the face ${"%.3f".format(rho * 100)}%")
        codeNotes.add("Vertical, both faces: ${"%.3f".format(rhoBothFaces * 100)}% of b·t, not less than 0.40% (ECP 203 Table 6-14 bending row footnote)")
        barNotes.addAll(TankSheetBarLine.notes("HORIZONTAL, EACH FACE (MIN STEEL)", hBarsPerMeter, hBarDia.toInt(), hSpacing.toInt()))
        codeNotes.add("Horizontal minimum: both faces ${"%.3f".format(rhoHorizontalBothFaces * 100)}% of b·t, not less than ${"%.2f".format(rhoHorizontalTotal * 100)}% (ECP 203 clause 6-5-2-2, total of the two faces); bar diameter not less than ${hDiaMin.toInt()} mm, spacing not more than ${hSpacingCap.toInt()} mm")

        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = barsPerMeter,
            tiesDiameter = hBarDia,
            tiesSpacing = hSpacing,
            isSafe = shearCheck && crackSafe && rho >= rhoFaceMin - 1e-9 &&
                rhoHorizontalBothFaces >= rhoHorizontalTotal - 1e-9 && hSpacing <= hSpacingCap + 1e-9,
            utilizationRatio = asRequired / asProvided,
            spacing = spacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            barNotes = barNotes,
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
        val leverArm = tankLeverArm(K, d)
        var asVerticalRequired = Mu_Nmm / (fs * leverArm)

        // Clause 4-3-2-7 item 1 (walls of Sections 3 and 4): rhoMinSection3(t) of b.t on each face, each direction.
        // The old 0.4% tension-member rule is gone from the wall. Hoop total = both faces; vertical = the one modelled layer.
        // Vertical bars are the bending direction (base fixity): the Table 6-14 bending row applies per face, and the sum
        // of the two faces is not less than 0.40%. Hoop bars are the horizontal direction and keep the 4-3-2-7 basis.
        // ECP 203 clause 6-5-2-2-1 floors the TOTAL vertical steel at 0.50% of Ac,req as well as the table's ratios.
        val asVertFloorAcReq = verticalFloorAcReq(b, Mu_Nmm, fcu, fy)
        val rhoVertFace = rhoMinWallVerticalFace(wallThickness, fy, fcu)
        asHoopRequired = max(asHoopRequired, 2.0 * rhoMinSection3(wallThickness) * b * wallThickness)
        // The vertical steel is the wall's flexural steel, so it carries all three minimums: the face ratio on b.t, the
        // Ac,req floor, and 4-2-1-2-ح item 1 on b.d through [EcpMinSteel.minimumArea] - Eq [4-9] is a threshold there,
        // the minimum is 1.3 x the CALCULATED steel and not above Eq [4-9], with the clause's floors under both. The
        // greater governs.
        val eq49Vert = EcpMinSteel.minimumArea(asVerticalRequired, b, d, wallThickness, fcu, fy)
        asVerticalRequired = max(
            asVerticalRequired,
            max(max(rhoVertFace * b * wallThickness, asVertFloorAcReq / 2.0), eq49Vert)
        )

        // اختيار الأسياخ العمودية
        val (vertBarDia, vertSpacing) = selectBarsSafeECP(asVerticalRequired)
        val vertBarArea = PI * vertBarDia * vertBarDia / 4
        val vertBarsPerMeter = ceil(1000.0 / vertSpacing).toInt()

        // Two layers (inside and outside face). No clause read states how hoop tension steel is distributed between the
        // faces, so the required total is split equally: an app decision with no clause behind it. Each layer is chosen alone.
        // ECP 203 clause 6-5-2-2 governs these bars as the horizontal direction: the diameter is not less than 0.25 x the
        // vertical bar diameter and not less than 8 mm, and the spacing is not more than 15 x the vertical bar diameter or
        // 200 mm, whichever is smaller. Both are applied to the chosen bars, and the two layers are checked against the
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
            "ECP 203 clause 6-5-2-2: total horizontal steel of the wall not less than 0.25% (fy >= 350) or 0.30% (fy 240) of b·t",
            direction = CheckDirection.MINIMUM
        ))
        safetyChecks.add(TankSafetyCheck(
            "Wall Hoop Bar Diameter", hoopBarDia, hoopDiaMin, "mm",
            hoopBarDia >= hoopDiaMin - 1e-9,
            "ECP 203 clause 6-5-2-2: horizontal bar diameter not less than 0.25 x the vertical bar diameter and not less than 8 mm",
            direction = CheckDirection.MINIMUM
        ))
        safetyChecks.add(TankSafetyCheck(
            "Wall Hoop Spacing", hoopSpacing, hoopSpacingCap, "mm",
            hoopSpacing <= hoopSpacingCap + 1e-9,
            "ECP 203 clause 6-5-2-2: spacing not more than 15 x the vertical bar diameter or 200 mm, whichever is smaller"
        ))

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
            codeNotes.add("Hoop bar ${hoopBarDia.toInt()} mm at fy = ${fy.toInt()}: ECP 203 Tables 4-14/4-15 print service-stress rows for fy 240, 350 and 420, up to a 32 mm bar; hoop steel stress ${"%.1f".format(steelStress)} MPa (service, unfactored).")
            codeNotes.add("حديد الحلقات ${hoopBarDia.toInt()} مم عند fy = ${fy.toInt()}: جداول ECP 203 4-14/4-15 تعطي إجهاد التشغيل للدرجات 240 و350 و420 حتى قطر 32 مم؛ إجهاد تشغيل الحديد الحلقي ${"%.1f".format(steelStress)} ن/مم² (غير مضروب).")
        }

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("ECP 203: hoop tension, loads per §3-2-1-1 Eq 3-3 note; min steel clause 4-3-2-7 item 1; crack per Table 4-15")
        codeNotes.add("Max Hoop Tension T = γw×H×R = ${String.format("%.1f", maxHoopTension)} kN/m")
        val barNotes = mutableListOf<String>()
        barNotes.addAll(TankSheetBarLine.notes("HOOP, TWO LAYERS (INSIDE AND OUTSIDE FACE), EACH", hoopBarsPerMeter, hoopBarDia.toInt(), hoopSpacing.toInt()))
        codeNotes.add("The required hoop area is split equally between the two faces. This is an app decision: no clause read states how hoop tension steel is distributed between the two faces.")
        barNotes.addAll(TankSheetBarLine.notes("حديد الحلقات في طبقتين (الوجه الداخلي والخارجي)، كل طبقة",
            hoopBarsPerMeter, hoopBarDia.toInt(), hoopSpacing.toInt()))
        codeNotes.add("المساحة الحلقية المطلوبة مقسومة بالتساوي بين الوجهين. هذا قرار من التطبيق: لم يُقرأ بند ينص على توزيع حديد شد الحلقات بين الوجهين")
        barNotes.addAll(TankSheetBarLine.notes("VERTICAL", vertBarsPerMeter, vertBarDia.toInt(), vertSpacing.toInt()))
        val asVertProvided = (1000.0 / vertSpacing) * vertBarArea
        codeNotes.add("Vertical minimum for one face: ${"%.3f".format(rhoVertFace * 100)}% of b·t = ${"%.0f".format(rhoVertFace * b * wallThickness)} mm²/m (ECP 203 Table 6-14 bending row); provided on the face ${"%.3f".format(asVertProvided / (b * wallThickness) * 100)}%")
        codeNotes.add("Vertical, both faces: ${"%.3f".format(2.0 * asVertProvided / (b * wallThickness) * 100)}% of b·t, not less than 0.40% (ECP 203 Table 6-14 bending row footnote)")

        // ECP 203 clause 6-5-2-2-1's four limits on the vertical steel, beside the table's ratios.
        addVerticalClauseRows(safetyChecks, b, wallThickness, vertBarDia, vertSpacing, 2.0 * asVertProvided, asVertFloorAcReq)

        if (!isCrackSafe) {
            warnList += Warn("التسليح الحلقي الموجود أقل من المطلوب - راجع الاختيار", "Provided hoop reinforcement is less than required - review the selection")
        }

        return ReinforcementResult(
            astRequired = asHoopRequired,
            astProvided = asHoopProvided,
            // The vertical steel the page's clause rows judge, carried out beside the hoop area rather than left to be
            // recomputed: per face and over the two faces, the same two numbers the rows above compare.
            verticalProvidedPerFaceMm2 = asVertProvided,
            verticalProvidedTotalMm2 = 2.0 * asVertProvided,
            barDiameter = hoopBarDia,
            numberOfBars = hoopBarsPerMeter,
            tiesDiameter = vertBarDia,
            tiesSpacing = vertSpacing,
            isSafe = isCrackSafe,
            utilizationRatio = asHoopRequired / asHoopProvided,
            spacing = hoopSpacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            barNotes = barNotes,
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
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val b = 1000.0
        if (!isCircular) return designRectBase(L, B, hW, fcu, fy, baseThickness, wallThickness, warnList, codeNotes)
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
        val Mu_Nmm = maxMomentBase * GAMMA_Q_WATER * 1e6 // ECP 203 Eq 3-3 note (printed 3-3): 1.40 for tanks

        // K-method حسب ECP 203 البند 4-2-2-1
        val K = Mu_Nmm / (fcu * b * d * d)
        val leverArm = tankLeverArm(K, d)

        var asRequired = Mu_Nmm / (fs * leverArm)
        // Clause 4-3-2-7 item 1: the tension face of the cantilever base (the top face) takes rho_min of b.t per face,
        // never less than five 12 mm bars per metre (an app value, no printed basis in the references held).
        val rhoTop = rhoMinSection3(baseThickness)
        val asMin = max(rhoTop * b * baseThickness, 5.0 * PI * 12.0 * 12.0 / 4.0)
        if (asRequired < asMin) {
            asRequired = asMin
            codeNotes.add("تم تطبيق التسليح الأدنى للسطح العلوي للقاعدة ρmin = ${"%.3f".format(rhoTop * 100)}% (ECP 203 البند 4-3-2-7)")
        }
        val asBottomMin = max(BASE_BOTTOM_RHO_MIN * b * baseThickness, 5.0 * PI * 12.0 * 12.0 / 4.0)
        codeNotes.add("Circular base bottom face: minimum ${"%.0f".format(asBottomMin)} mm²/m each way (0.15% of b·t, ECP 203 clause 4-3-2-7 item 2). The circular base is modelled with one layer, so this bottom layer is a stated value and is not in the bar schedule.")
        codeNotes.add("السطح السفلي للقاعدة الدائرية: التسليح الأدنى ${"%.0f".format(asBottomMin)} مم²/م في كل اتجاه (0.15% من b·t، ECP 203 البند 4-3-2-7 فقرة 2). القاعدة الدائرية مصممة بطبقة واحدة، لذلك هذه الطبقة السفلية قيمة مذكورة وليست في جدول التسليح")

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
            baseShearSafe, "ECP 203 Eq 4-29: qsu = 0.16*sqrt(fcu/gamma_c) at d from wall face"
        ))
        if (!baseShearSafe) warnEn(warnList, "ECP 203: Base one-way shear FAILED — increase base thickness")

        val barNotes = mutableListOf<String>()

        barNotes.addAll(TankSheetBarLine.notes("BASE, EACH WAY", barsPerMeter, barDiameter.toInt(), spacing.toInt()))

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

barNotes = barNotes,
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

    /**
     * ECP 203-2025 clause 4-3-2-7 item هـ-1: 0.15% (t < 200) .. 0.30% (t >= 600), linear between, per face, per
     * direction.
     *
     * Provenance, so the number is not "verified" by a comment that never saw the page: the supplied scan is missing the
     * page that carries this clause's heading - a page of Tables 4-14/4-15, footed 4-84, sits in its place - so the
     * number rests on two readings of the item itself, both of which record it as 4-3-2-7 with items هـ-1 and هـ-2. The
     * structure agrees: the crack-control clause before it already spends its item هـ, so a different clause starts on
     * the missing page. The number stands until a copy carrying that page settles it, and only the number would change.
     */
    internal fun rhoMinSection3(t: Double): Double = when {
        t < 200.0 -> 0.0015
        t >= 600.0 -> 0.0030
        else -> 0.0015 + 0.0015 * (t - 200.0) / 400.0
    }

    /**
     * The lever arm of a tank section in bending, ECP 203-2025 clause 4-2-1-2-4-أ: Eq [4-2] gives the block depth a, and
     * the sentence under it states that a/d is not less than 0.1 and that the lever arm z is not more than 0.95 d in any
     * case. The expression alone runs to d as the moment falls, and on a lightly loaded section that under-provides:
     * b 1000, d 307, Mu 39.26 kN.m/m gives 372.7 mm2/m uncapped against 387.0 at the cap, and at b 1000, d 159,
     * Mu 30 kN.m/m the schedule moves from 12 mm at 200 mm (565.5 mm2/m, below the 571.0 the capped arm requires) to
     * 12 mm at 160 mm (706.9 mm2/m).
     *
     * The 0.7 d taken when the root goes imaginary is not this clause's and is unchanged here: past K = Rmax/gamma_c
     * (0.126 at fy 400, Table 4-1) the section is outside the singly-reinforced range, and the print's answer there is a
     * larger section or compression steel, not another lever arm.
     */
    internal fun tankLeverArm(K: Double, d: Double): Double = min(
        0.95 * d,
        if (0.25 - K / 0.893 > 0) d * (0.5 + sqrt(0.25 - K / 0.893)) else d * 0.7
    )

    /**
     * ECP 203 clause 6-5-2-2-2: the TOTAL horizontal steel of a wall is not less than 0.30% of the gross section at
     * fy = 240 and 0.25% at fy >= 350. A grade between 240 and 350 takes the mild column (onerous): an app decision.
     *
     * Two things about the citation. The number is 6-5-2-2-2 and not 6-5-2-2: the book prints this rule under "التسليح
     * الأفقي" inside the simplified wall method, and the sheet cited the parent clause, which is the method and not the
     * minimum. And the clause is written for a wall in compression, where the horizontal steel contains the vertical; a
     * tank wall is a member in bending under water pressure, so applying this floor to it is an app decision, and the
     * sheet says so beside the number.
     */
    internal fun horizontalTotalMin(fy: Double): Double = if (fy < 350.0) 0.0030 else 0.0025

    /**
     * ECP 203 Table 6-14, minimum percentage of vertical wall reinforcement, bending row.
     * The print's three columns are fy = 240, fy >= 350 with fcu >= 40 and fy >= 350 with fcu <= 30, and the row gives
     * the tension-face value: 0.25%, 0.15% and 0.18%. A grade between 240 and 350 takes the mild column (onerous): an
     * app decision, the print has no column for it.
     */
    internal fun table614TensionFace(fy: Double, fcu: Double): Double = when {
        fy < 350.0 -> 0.0025
        fcu >= 40.0 -> 0.0015
        else -> 0.0018
    }

    /** ECP 203 Table 6-14, bending row footnote: the total of the two faces is not less than 0.40%. */
    internal fun table614BothFacesTotal(): Double = 0.0040

    /**
     * Ac,req of ECP 203 clause 6-5-2-2-1: the concrete section the design required. The clause names Ac,req and does not
     * define it, so this app reads it as b x d_req, where d_req is the effective depth the governing moment requires at
     * Table 4-1's kMax (the same kMax the beam, slab and flat-slab engines use). That is an app reading and the notes
     * say so; if the print is read as defining Ac,req another way, this is the one place to change.
     */
    internal fun acReqArea(b: Double, muNmm: Double, fcu: Double, fy: Double): Double {
        val kMax = ECP2025FlexureLimits.kMax(fy)
        val dReq = sqrt(muNmm / (kMax * fcu * b))
        return b * dReq
    }

    /** ECP 203 clause 6-5-2-2-1: the TOTAL vertical steel, both faces, not less than 0.50% of Ac,req. */
    internal fun verticalFloorAcReq(b: Double, muNmm: Double, fcu: Double, fy: Double): Double =
        0.0050 * acReqArea(b, muNmm, fcu, fy)

    /** ECP 203 clause 6-5-2-2-1: the TOTAL vertical steel, both faces, not more than 4% of the actual section b.t. */
    internal fun verticalCapGross(b: Double, t: Double): Double = 0.040 * b * t

    /**
     * ECP 203 clause 6-5-2-2-1's four limits on the vertical steel: the total not less than 0.50% of Ac,req and not more
     * than 4% of the actual section, the bar diameter not less than 10 mm, and the spacing not more than 250 mm. The
     * clause also gives 5 mm for welded mesh; this app has no mesh path, so that one is stated in the row text.
     */
    private fun addVerticalClauseRows(
        safetyChecks: MutableList<TankSafetyCheck>, b: Double, t: Double,
        barDia: Double, spacing: Double, asTotal: Double, floorAcReq: Double
    ) {
        safetyChecks.add(TankSafetyCheck(
            "Wall Vertical Steel, Both Faces vs 0.50% of Ac,req", asTotal, floorAcReq, "mm2/m",
            asTotal >= floorAcReq - 1e-9,
            "ECP 203 clause 6-5-2-2-1: total vertical steel not less than 0.50% of Ac,req, the section the design " +
                "required. Ac,req is taken here as b x d_req at Table 4-1's kMax - an app reading, because the print " +
                "names Ac,req and does not define it",
            direction = CheckDirection.MINIMUM
        ))
        val cap = verticalCapGross(b, t)
        safetyChecks.add(TankSafetyCheck(
            "Wall Vertical Steel, Both Faces vs 4% of b.t", asTotal, cap, "mm2/m",
            asTotal <= cap + 1e-9,
            "ECP 203 clause 6-5-2-2-1: total vertical steel not more than 4% of the actual section b.t"
        ))
        safetyChecks.add(TankSafetyCheck(
            "Wall Vertical Bar Diameter", barDia, 10.0, "mm", barDia >= 10.0 - 1e-9,
            "ECP 203 clause 6-5-2-2-1: vertical bar diameter not less than 10 mm (5 mm for welded wire fabric, " +
                "which this engine does not model)",
            direction = CheckDirection.MINIMUM
        ))
        safetyChecks.add(TankSafetyCheck(
            "Wall Vertical Spacing", spacing, 250.0, "mm", spacing <= 250.0 + 1e-9,
            "ECP 203 clause 6-5-2-2-1: spacing between vertical bars not more than 250 mm"
        ))
    }

    /**
     * The minimum for the vertical bars of one wall face: the 4-3-2-7 band, the Table 6-14 tension-face value, and half
     * of the Table 6-14 two-face total, because the wall carries one set of vertical bars on each face.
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
        val d: Double, val beta: Double, val lever: Double, val K: Double, val rhoMin: Double, val minGoverned: Boolean,
        /** The minimum area this design applied, and which rule set it, so a row can print the number and its rule together. */
        val governingMinArea: Double = 0.0,
        val governingMinRule: String = "",
        /** The 4-2-1-2-ح item 1 term on b x d as this design evaluated it, 0 where the caller asked for no flexural minimum. */
        val flexuralMinArea: Double = 0.0
    )

    /**
     * Flexural steel for a water-retaining 1 m strip: As = Mu / (betaCr * fy/gamma_s * z) (an app method; betaCr from
     * ECP 203-2025 Tables 4-14/4-15), not less than rho_min * b * t (ECP 203-2025).
     * The bar diameter is chosen first because betaCr and d depend on it.
     */
    internal fun designWaterFlexure(
        muNmm: Double, fcu: Double, fy: Double, t: Double, cover: Double, rhoMinOverride: Double? = null,
        /**
         * Whether the flexural minimum of 4-2-1-2-ح item 1 applies on b x d. A wall passes true: its vertical steel is
         * flexural steel and carries that rule as a third minimum. The rule itself needs the calculated steel, which is
         * only known inside the loop below, so the caller passes the decision and not a ratio.
         */
        applyFlexuralMin: Boolean = false
    ): FlexureDesign {
        val b = 1000.0
        val fs = fy / GAMMA_S
        val rhoMin = rhoMinOverride ?: rhoMinSection3(t)
        // app value: tank slabs/walls, 5-10 bars per metre, minimum main steel 5Φ12/m on the tension side. Sound as a
        // floor for tank walls, but no printed basis for it is in the references held
        val fiveBars = 5.0 * PI * 12.0 * 12.0 / 4.0
        var last: FlexureDesign? = null
        for (dia in RebarSubsets.BARS_12_TO_25.diameters) {
            val d = t - cover - dia / 2.0
            // The three minimums a wall's flexural steel carries, all evaluated: the face ratio on b.t (clause 4-3-2-7's
            // band and Table 6-14's terms), clause 4-2-1-2-ح item 1's Eq [4-9] on b.d, and five 12 mm bars per metre. The
            // greater governs, and the caller names which one did.
            val faceArea = rhoMin * b * t
            val K = muNmm / (fcu * b * d * d)
            val z = tankLeverArm(K, d)
            val beta = betaCr(dia, fy)
            val asFlex = muNmm / (beta * fs * z)
            // 4-2-1-2-ح item 1 through [EcpMinSteel.minimumArea]: Eq [4-9] on b.d is a threshold, the minimum is 1.3 x
            // the CALCULATED steel and not above Eq [4-9], and that clause's floors sit under both. It is evaluated on
            // the steel this diameter produced, which is why it is computed here and not passed in.
            val flexuralArea = if (applyFlexuralMin) EcpMinSteel.minimumArea(asFlex, b, d, t, fcu, fy) else 0.0
            val asMin = max(max(faceArea, flexuralArea), fiveBars)
            val minRule = when {
                fiveBars >= asMin - 1e-9 -> "five 12 mm bars per metre (app value, no printed basis in the references held)"
                flexuralArea >= asMin - 1e-9 -> "clause 4-2-1-2-ح item 1 on b·d (1.3 x the calculated steel, capped by Eq [4-9])"
                else -> "the face minimum on b·t"
            }
            val asReq = max(asFlex, asMin)
            val area = PI * dia * dia / 4.0
            val n = max(5, ceil(asReq / area).toInt())
            val sp = (1000.0 / n).let { floor(it / 10.0) * 10.0 }
            val des = FlexureDesign(asReq, dia, min(sp.coerceAtLeast(50.0), 300.0), (1000.0 / min(sp.coerceAtLeast(50.0), 300.0)) * area, d, beta, z, K, rhoMin, asMin >= asFlex, asMin, minRule, flexuralArea)
            last = des
            if (sp >= 100.0) return des
        }
        return last!!
    }


    /**
     * Rectangular ELEVATED tank floor (an app model; no printed basis in the references held): wf = tf*gamma_c + gamma_w*h,
     * strip load alpha*wf over the short span Ls (alpha = r^4/(1+r^4), r = L/Ls, one-way alpha = 1 for r >= 2; both ends taken as simple, m = 1).
     * Support moment = wall base moment (gamma_w h^3/6); span moment = alpha*wf*Ls^2/8 - support moment. Mu = 1.4 M (ECP 203-2025 Eq 3-3),
     * governing of the two moments designed (one bar set used both ways), betaCr route, cover Table 4-13, rho_min.
     * Floors on soil have no sourced model: the "Base Model Applicability" check fails and the steel below is indicative only.
     */
    private fun designRectBase(
        L: Double, B: Double, hW: Double, fcu: Double, fy: Double, baseThickness: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>
    ): ReinforcementResult {
        val cover = tankCover(fcu)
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
        if (des.minGoverned) codeNotes.add("حكم التسليح الأدنى للقاعدة ρmin = ${"%.3f".format(des.rhoMin * 100)}% (ECP 203)")
        codeNotes.add("Base floor: wf = ${"%.2f".format(wf)} kN/m², α = ${"%.2f".format(alpha)}, M_span = ${"%.2f".format(spanM)}, M_support = ${"%.2f".format(supportM)} kN.m/m (app model, no printed basis in the references held)")
        val barNotes = mutableListOf<String>()
        barNotes.addAll(TankSheetBarLine.notes("BASE, EACH WAY", barsPerMeter, des.dia.toInt(), des.spacing.toInt()))
        codeNotes.add("βcr = ${"%.2f".format(des.beta)}")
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
            barNotes = barNotes,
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
        val availableBars = RebarSubsets.BARS_10_TO_25.diameters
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
