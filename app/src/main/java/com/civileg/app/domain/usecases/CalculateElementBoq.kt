package com.civileg.app.domain.usecases

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import com.civileg.app.domain.entities.*
import javax.inject.Inject
import kotlin.math.PI

/**
 * حساب كميات العناصر الإنشائية من نتائج التصميم
 *
 * ينتج قائمة BoqItem لكل عنصر (عمود، كمرة، بلاطة، قاعدة، سلم، خزان، حائط ساند).
 * الوحدات:
 *   الخرسانة   → m³
 *   الحديد     → ton
 *   الشدة      → m²
 *   الحفر      → m³
 *   المعالجة    → m²
 *
 * أبعاد الإدخال بالملليمتر باستثناء الأطوال (البحور) بالمتر.
 */
class CalculateElementBoq @Inject constructor() {

    // ==============================================================
    // العمود
    // ==============================================================
    fun calculateColumnBoq(
        width: Double,      // mm
        depth: Double,      // mm
        height: Double,     // mm
        reinforcementResult: ReinforcementResult,
        prices: MaterialPrices
    ): List<BoqItem> {
        // ── InputGuard: حراس المدخلات ──
        InputGuard.positive("width", width)          // mm
        InputGuard.positive("depth", depth)          // mm
        InputGuard.positive("height", height)        // mm
        InputGuard.inRange("width", width, 150.0, 2000.0)
        InputGuard.inRange("depth", depth, 150.0, 2000.0)
        InputGuard.inRange("height", height, 500.0, 30000.0)

        val items = mutableListOf<BoqItem>()

        // 1. الخرسانة: V = b × d × h  (mm³ → m³)
        val concreteVolume = width * depth * height / 1e9
        items += concreteItem("COL_CONC_001", "Column Concrete C${reinforcementResult.codeNotes.find { it.contains("fcu") }?.filter { it.isDigit() } ?: "25"}", concreteVolume, prices.concretePerM3, "V = b × d × h")

        // 2. حديد التسليح الرئيسي: W = As × L × 7850 / 1e12  (tons)
        // [PRECISION]: Include standard 7% lap & waste factor for professional site estimates
        val wasteFactor = 1.07
        val steelWeight = reinforcementResult.astProvided * height * 7850.0 / 1e12 * wasteFactor
        if (reinforcementResult.numberOfBars > 0) {
            items += steelItem("COL_REINF_001", "Column rebar ${reinforcementResult.numberOfBars}Ø${reinforcementResult.barDiameter.toInt()}mm (Incl. 7% lap/waste)", steelWeight, prices.steelPerTon)
        }

        // 3. الكانات
        val tiesWeight = calculateTiesWeight(
            width, depth, reinforcementResult.zones,
            heightMm = height,
            fallbackSpacingMm = reinforcementResult.tiesSpacing,
            fallbackDiameterMm = reinforcementResult.tiesDiameter,
            fallbackLegs = reinforcementResult.numLegs
        ) * wasteFactor
        items += steelItem("COL_TIES_001", "Ties Detailed Distribution (Incl. confinement & 7% waste)", tiesWeight, prices.steelPerTon)

        // 4. الشدة الخشبية (2 × عرض + 2 × عمق) × ارتفاع
        val formworkArea = 2.0 * (width + depth) * height / 1e6
        items += formworkItem("COL_FORM_001", "Column formwork ${width.toInt()}×${depth.toInt()}mm", formworkArea, prices.formworkPerM2)
        
        // 5. [NEW] Curing and Maintenance (m2)
        items += BoqItem("COL_CUR_001", "Concrete curing and protection", BoqCategory.FORMWORK, "m²", formworkArea, null)

        return items
    }

    // ==============================================================
    // الكمرة
    // ==============================================================
    fun calculateBeamBoq(
        width: Double,          // mm
        depth: Double,          // mm
        span: Double,           // m
        bottomDiaMm: Double,    // mm, the bottom bar set as drawn
        bottomCount: Int,
        topDiaMm: Double,       // mm, 0 when the beam has no top set
        topCount: Int,
        stirrupDiaMm: Double,   // mm
        stirrupLegs: Int,
        stirrupSpacingMm: Double,
        /** The cover the beam was designed with. Required: the takeoff weighs the bars at this cover and nowhere else. */
        coverMm: Double,
        prices: MaterialPrices,
        supportSpacingMm: Double = 0.0,   // 0 = the same spacing over the whole span
        midSpacingMm: Double = 0.0,       // 0 = stirrupSpacingMm
        supportZoneMm: Double = 0.0,      // 0 = the sheet's L/4 fallback
        code: String = "",      // only ECP adds lap splices above the 12 m stock
        fyMpa: Double = 0.0,
        fcuMpa: Double = 0.0
    ): List<BoqItem> {
        // ── InputGuard: حراس المدخلات ──
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.positive("span", span)
        InputGuard.inRange("width", width, 150.0, 2000.0)
        InputGuard.inRange("depth", depth, 150.0, 2000.0)
        InputGuard.inRange("span", span, 0.5, 40.0)

        val items = mutableListOf<BoqItem>()
        val spanMm = span * 1000.0

        // 1. الخرسانة
        val concreteVolume = width * depth * spanMm / 1e9
        items += concreteItem("BEAM_CONC_001", "Beam ${width.toInt()}×${depth.toInt()}mm, L=${span}m", concreteVolume, prices.concretePerM3, "V = b × h × L")

        // 2 and 3. الحديد: من نفس الـ takeoff الذي يقرأه جدول التقريب و الـ BOQ في التقرير (BeamSteelTakeoff),
        // لا من صيغة ثانية. الوزن الأساسي هو وزن الأسياخ المرسومة، و الزيادة 10% تُكتب على السطر نفسه.
        // The three stirrup inputs are optional here: a caller that does not know about a support zone passes nothing,
        // and nothing must mean the uniform spacing it already gave, not a spacing of zero. The takeoff floors a spacing
        // at 50 mm, so handing it 0 would invent a 50 mm stirrup spacing and count four times the stirrups the beam has.
        val sSup = if (supportSpacingMm > 0.0) supportSpacingMm else stirrupSpacingMm
        val sMid = if (midSpacingMm > 0.0) midSpacingMm else stirrupSpacingMm
        val zone = supportZoneMm   // 0.0 still means the takeoff's L/4 fallback
        val takeoff = BeamSteelTakeoff.of(
            spanMm = spanMm, widthMm = width, depthMm = depth, coverMm = coverMm,
            bottomDiaMm = bottomDiaMm, bottomCount = bottomCount,
            topDiaMm = topDiaMm, topCount = topCount,
            stirrupDiaMm = stirrupDiaMm, stirrupLegs = stirrupLegs,
            supportSpacingMm = sSup, midSpacingMm = sMid, supportZoneMm = zone,
            code = code, fyMpa = fyMpa, fcuMpa = fcuMpa
        )
        val wasteFactor = 1.10 // Beams typically have higher lap waste (10%)
        val uplift = ((wasteFactor - 1.0) * 100.0).toInt()

        val mainBarsKg = takeoff.kg("1") + takeoff.kg("2")
        if (bottomCount > 0) {
            val sets = "${bottomCount}Ø${bottomDiaMm.toInt()}mm" +
                (if (topCount > 0 && topDiaMm > 0.0) " + ${topCount}Ø${topDiaMm.toInt()}mm" else "")
            items += steelItem("BEAM_REINF_001",
                "Main bars $sets: takeoff ${oneDp(mainBarsKg)} kg + $uplift% lap/waste = ${oneDp(mainBarsKg * wasteFactor)} kg",
                mainBarsKg / 1000.0 * wasteFactor, prices.steelPerTon)
        }

        val stirrupKg = takeoff.kg("3") + takeoff.kg("4")
        items += steelItem("BEAM_STIR_001",
            "Stirrups Ø${stirrupDiaMm.toInt()} @ ${stirrupSpacingMm.toInt()}mm, ${takeoff.line("3")?.count ?: 0} sets" +
                (if (stirrupLegs > 2) " ($stirrupLegs legs)" else "") +
                ": takeoff ${oneDp(stirrupKg)} kg + $uplift% lap/waste = ${oneDp(stirrupKg * wasteFactor)} kg",
            stirrupKg / 1000.0 * wasteFactor, prices.steelPerTon)

        // 4. الشدة الخشبية (3 وجوه: جانبين + سفل)
        val formworkArea = (2.0 * depth + width) * spanMm / 1e6
        items += formworkItem("BEAM_FORM_001", "Beam formwork (3 sides), L=${span}m", formworkArea, prices.formworkPerM2)

        return items
    }

    // ==============================================================
    // البلاطة
    // ==============================================================
    fun calculateSlabBoq(
        spanX: Double,       // m (البحر القصير)
        spanY: Double,       // m (البحر الطويل)
        thickness: Double,   // mm
        mainDia: Double,     // mm
        mainSpacing: Double, // mm
        distDia: Double,     // mm
        distSpacing: Double, // mm
        cover: Double = 25.0,// mm
        prices: MaterialPrices
    ): List<BoqItem> {
        // ── InputGuard: حراس المدخلات ──
        InputGuard.positive("spanX", spanX)
        InputGuard.positive("spanY", spanY)
        InputGuard.positive("thickness", thickness)
        InputGuard.inRange("spanX", spanX, 0.5, 20.0)
        InputGuard.inRange("spanY", spanY, 0.5, 20.0)
        InputGuard.inRange("thickness", thickness, 100.0, 1000.0)
        InputGuard.positive("mainDia", mainDia)
        InputGuard.positive("mainSpacing", mainSpacing)
        InputGuard.positive("distDia", distDia)
        InputGuard.positive("distSpacing", distSpacing)

        val items = mutableListOf<BoqItem>()
        val lxMm = spanX * 1000.0
        val lyMm = spanY * 1000.0

        // 1. الخرسانة
        val concreteVolume = lxMm * lyMm * thickness / 1e9
        items += concreteItem("SLAB_CONC_001", "Solid slab ${spanX}m × ${spanY}m × ${thickness.toInt()}mm", concreteVolume, prices.concretePerM3, "V = Lx × Ly × t")

        // 1.1 Drop Panels (if any)
        // [PROFESSIONAL]: Assuming 1 drop panel per 25m2 if not specified
        val numDrops = (lxMm * lyMm / 25e6).toInt()
        val dropVol = numDrops * (2.0 * 2.0 * 0.10) // 2x2m, 10cm thick placeholder
        if (numDrops > 0) {
            items += concreteItem("SLAB_DROP_001", "Drop Panels ($numDrops pcs)", dropVol, prices.concretePerM3, "V = n × w × l × t_drop")
        }

        // 2. حديد التسليح الرئيسي (اتجاه Lx — البحر القصير)
        val wasteFactor = 1.05 // Slabs typically have lower waste (5%)
        val mainBarsCount = (lyMm / mainSpacing).toInt() + 1
        val mainBarArea = PI * mainDia * mainDia / 4.0
        val mainWeight = mainBarsCount * mainBarArea * lxMm * 7850.0 / 1e12 * wasteFactor
        items += steelItem("SLAB_MAIN_001", "Slab main Ø${mainDia.toInt()}mm @ ${mainSpacing.toInt()}mm (Incl. 5% waste)", mainWeight, prices.steelPerTon)

        // 3. حديد التوزيع (اتجاه Ly — البحر الطويل)
        val distBarsCount = (lxMm / distSpacing).toInt() + 1
        val distBarArea = PI * distDia * distDia / 4.0
        val distWeight = distBarsCount * distBarArea * lyMm * 7850.0 / 1e12 * wasteFactor
        items += steelItem("SLAB_DIST_001", "Slab dist Ø${distDia.toInt()}mm @ ${distSpacing.toInt()}mm", distWeight, prices.steelPerTon)

        // 4. الشدة الخشبية (سفل فقط للبلاطة)
        val formworkArea = lxMm * lyMm / 1e6
        items += formworkItem("SLAB_FORM_001", "Slab soffit formwork ${spanX}m × ${spanY}m", formworkArea, prices.formworkPerM2)

        return items
    }

    // ==============================================================
    // القاعدة المنفردة
    // ==============================================================
    fun calculateFootingBoq(
        length: Double,      // mm
        width: Double,       // mm
        thickness: Double,   // mm
        concreteGrade: Double,
        astBottomX: Double,  // mm² (حديد سفلي اتجاه X)
        astBottomY: Double,  // mm² (حديد سفلي اتجاه Y)
        rebarDia: Double,    // mm
        rebarSpacingX: Double, // mm
        rebarSpacingY: Double, // mm
        prices: MaterialPrices,
        excavationDepth: Double = 0.0, // m
        concreteCover: Double = 75.0 // mm
    ): List<BoqItem> {
        // ── InputGuard: حراس المدخلات ──
        InputGuard.positive("length", length)
        InputGuard.positive("width", width)
        InputGuard.positive("thickness", thickness)
        InputGuard.inRange("length", length, 300.0, 10000.0)
        InputGuard.inRange("width", width, 300.0, 10000.0)
        InputGuard.inRange("thickness", thickness, 150.0, 3000.0)
        InputGuard.positive("rebarDia", rebarDia)
        InputGuard.positive("rebarSpacingX", rebarSpacingX)
        InputGuard.positive("rebarSpacingY", rebarSpacingY)

        val items = mutableListOf<BoqItem>()

        // 1. الحفر (Excavation)
        // [AUDIT: PRECISION] Add 0.5m offset on each side for worker access (shoring/formwork space)
        val workingSpace = 0.5 
        if (excavationDepth > 0) {
            val excVolume = (length / 1000.0 + 2 * workingSpace) * (width / 1000.0 + 2 * workingSpace) * excavationDepth
            items += excavationItem("FTG_EXCAV_001", "Footing excavation with 0.5m offset for access", excVolume, prices.excavationPerM3)
        }

        // 2. الخرسانة العادية (P.C.) - Placeholder for Lean Concrete
        val pcThickness = 0.10 // 10cm P.C.
        val pcVolume = (length / 1000.0 + 0.2) * (width / 1000.0 + 0.2) * pcThickness
        items += BoqItem("FTG_PC_001", "Plain concrete (P.C.) layer 10cm", BoqCategory.CONCRETE, "m³", pcVolume, null)

        // 3. الخرسانة المسلحة (R.C.)
        val concVolume = length * width * thickness / 1e9
        items += concreteItem("FTG_CONC_001", "Footing R.C. concrete", concVolume, prices.concretePerM3, "V = L × B × t")

        // 3. حديد سفلي اتجاه X (البحر الطولي)
        val wasteFactor = 1.08 // Footings have ~8% waste due to hooks and chair bars
        val bottomBarsX = (width / rebarSpacingX).toInt() + 1
        val barArea = PI * rebarDia * rebarDia / 4.0
        val bottomWeightX = bottomBarsX * barArea * length * 7850.0 / 1e12 * wasteFactor
        items += steelItem("FTG_REINF_X_001", "Footing bars Ø${rebarDia.toInt()}mm @ ${rebarSpacingX.toInt()}mm (X-dir, Incl. 8% waste)", bottomWeightX, prices.steelPerTon)

        // 4. حديد سفلي اتجاه Y (البحر العرضي)
        val bottomBarsY = (length / rebarSpacingY).toInt() + 1
        val bottomWeightY = bottomBarsY * barArea * width * 7850.0 / 1e12 * wasteFactor
        items += steelItem("FTG_REINF_Y_001", "Footing bars Ø${rebarDia.toInt()}mm @ ${rebarSpacingY.toInt()}mm (Y-dir)", bottomWeightY, prices.steelPerTon)

        // 5. الشدة الخشبية (الجوانب + السفل = 5 وجوه للقاعدة المكشوفة)
        val formArea = (2 * (length + width) * thickness + length * width) / 1e6
        items += formworkItem("FTG_FORM_001", "Footing formwork (5 sides)", formArea, prices.formworkPerM2)

        return items
    }

    // ==============================================================
    // السلم
    // ==============================================================
    fun calculateStairBoq(
        stairWidth: Double,   // mm
        totalHeight: Double,  // mm (ارتفاع السلم الكلي)
        stairLength: Double,  // mm (طول السلم الأفقي)
        slabThickness: Double, // mm
        waistThickness: Double, // mm
        riserHeight: Double,  // mm
        treadWidth: Double,   // mm
        mainRebarArea: Double, // mm²
        mainRebarDia: Double, // mm
        numMainBars: Int,
        stirrupDia: Double = 8.0,
        stirrupSpacing: Double = 200.0,
        prices: MaterialPrices
    ): List<BoqItem> {
        // ── InputGuard: حراس المدخلات ──
        InputGuard.positive("stairWidth", stairWidth)
        InputGuard.positive("totalHeight", totalHeight)
        InputGuard.positive("stairLength", stairLength)
        InputGuard.positive("waistThickness", waistThickness)
        InputGuard.positive("riserHeight", riserHeight)
        InputGuard.positive("treadWidth", treadWidth)

        val items = mutableListOf<BoqItem>()
        val slope = kotlin.math.sqrt(totalHeight * totalHeight + stairLength * stairLength) / stairLength
        val inclinedLength = kotlin.math.sqrt(totalHeight * totalHeight + stairLength * stairLength)

        // 1. الخرسانة (بلاطة + خرسانة الدرج + الأرضية)
        //    مساحة البلاطة المائلة × السماكة
        val slabArea = inclinedLength * stairWidth / 1e6 // m²
        val concreteVolume = slabArea * waistThickness / 1000.0 // m³
        items += concreteItem("STR_CONC_001", "Stair waist slab ${stairWidth.toInt()}mm wide, t=${waistThickness.toInt()}mm", concreteVolume, prices.concretePerM3, "V = inclined_area × t")

        // 2. حديد التسليح الرئيسي
        val mainWeight = mainRebarArea * inclinedLength * 7850.0 / 1e12
        items += steelItem("STR_REINF_001", "Main ${numMainBars}Ø${mainRebarDia.toInt()}mm (inclined)", mainWeight, prices.steelPerTon)

        // 3. الكانات
        // approximate: use average section width for perimeter
        val avgWidth = (stairWidth + waistThickness) / 2.0
        val defaultZones = listOf(StirrupZone("Stair Stirrups", 0.0, inclinedLength, stirrupSpacing, 2, stirrupDia.toInt(), "${(1000/stirrupSpacing).toInt()}Ø${stirrupDia.toInt()}/m'"))
        val stirrupsWeight = calculateStirrupsWeight(avgWidth, waistThickness, defaultZones)
        items += steelItem("STR_STIR_001", "Stirrups Ø${stirrupDia.toInt()}mm @ ${stirrupSpacing.toInt()}mm", stirrupsWeight, prices.steelPerTon)

        // 4. الشدة (سفل + جانب واحد)
        val formworkArea = (stairWidth + slabThickness) * inclinedLength / 1e6
        items += formworkItem("STR_FORM_001", "Stair formwork (soffit + 1 side)", formworkArea, prices.formworkPerM2)

        return items
    }

    // ==============================================================
    // خزان المياه (تقريبي)
    // ==============================================================
    fun calculateTankBoq(
        tankLength: Double,   // m
        tankWidth: Double,    // m
        tankHeight: Double,   // m
        wallThickness: Double, // mm
        baseThickness: Double, // mm
        wallRebarDia: Double, // mm
        wallRebarSpacingH: Double, // mm (أفقي)
        wallRebarSpacingV: Double, // mm (عمودي)
        baseRebarDia: Double, // mm
        baseRebarSpacing: Double, // mm
        prices: MaterialPrices,
        excavationDepth: Double = 0.5 // m
    ): List<BoqItem> {
        // ── InputGuard: حراس المدخلات ──
        InputGuard.positive("tankLength", tankLength)
        InputGuard.positive("tankWidth", tankWidth)
        InputGuard.positive("tankHeight", tankHeight)
        InputGuard.positive("wallThickness", wallThickness)
        InputGuard.positive("baseThickness", baseThickness)

        val items = mutableListOf<BoqItem>()
        val lMm = tankLength * 1000.0
        val wMm = tankWidth * 1000.0
        val hMm = tankHeight * 1000.0

        // 1. الحفر
        val excVolume = (tankLength + 0.5) * (tankWidth + 0.5) * excavationDepth
        items += excavationItem("TNK_EXCAV_001", "Tank pit excavation ${tankLength}×${tankWidth}m", excVolume, prices.excavationPerM3)

        // 2. خرسانة القاعدة
        val baseConc = lMm * wMm * baseThickness / 1e9
        items += concreteItem("TNK_BASE_001", "Tank base ${tankLength}×${tankWidth}m, t=${baseThickness.toInt()}mm", baseConc, prices.concretePerM3, "V = L × B × t_base")

        // 3. خرسانة الجدران (4 جدران تقريباً)
        val wallConc = 2.0 * (lMm + wMm) * hMm * wallThickness / 1e9
        items += concreteItem("TNK_WALL_001", "Tank walls, t=${wallThickness.toInt()}mm", wallConc, prices.concretePerM3, "V = Perimeter × H × t_wall")

        // 4. حديد القاعدة
        val baseBarsX = (wMm / baseRebarSpacing).toInt() + 1
        val baseBarsY = (lMm / baseRebarSpacing).toInt() + 1
        val barArea = PI * baseRebarDia * baseRebarDia / 4.0
        // طبقتين (سفلي + علوي)
        val baseWeight = 2.0 * (baseBarsX * lMm + baseBarsY * wMm) * barArea * 7850.0 / 1e12
        items += steelItem("TNK_REINF_BASE_001", "Base rebar 2 layers Ø${baseRebarDia.toInt()}mm @ ${baseRebarSpacing.toInt()}mm", baseWeight, prices.steelPerTon)

        // 5. حديد الجدران (تقريبي — طبقتين: داخلية + خارجية)
        val wallBarArea = PI * wallRebarDia * wallRebarDia / 4.0
        // عدد السيخ الأفقي لكل جدار
        val hBarsPerWall = (hMm / wallRebarSpacingH).toInt() + 1
        val vBarsPerWall = (lMm / wallRebarSpacingV).toInt() + 1 // تقريبي باستخدام البحر الأطول
        val totalWallLength = 2.0 * (lMm + wMm) // محيط الجدران
        val wallWeight = 2.0 * (hBarsPerWall * totalWallLength + vBarsPerWall * totalWallLength) * wallBarArea * 7850.0 / 1e12
        items += steelItem("TNK_REINF_WALL_001", "Wall rebar 2 layers Ø${wallRebarDia.toInt()}mm", wallWeight, prices.steelPerTon)

        // 6. الشدة
        val formArea = (2.0 * (lMm + wMm) * hMm + lMm * wMm) / 1e6 // جدران + قاعدة
        items += formworkItem("TNK_FORM_001", "Tank formwork (walls + base)", formArea, prices.formworkPerM2)

        // 7. Waterproofing (base + walls)
        val waterproofArea = tankLength * tankWidth + 2.0 * (tankLength + tankWidth) * tankHeight
        items += BoqItem(
            "TNK_WP_001", "Tank waterproofing (base + walls)",
            BoqCategory.MISCELLANEOUS, "m2", waterproofArea, prices.waterproofingPerM2
        )

        return items
    }

    // ==============================================================
    // حائط ساند
    // ==============================================================
    fun calculateRetainingWallBoq(
        wallLength: Double,    // m (الطول الأفقي للحائط)
        totalHeight: Double,   // m (الارتفاع الكلي من أساس إلى قمة الحائط)
        baseWidth: Double,     // m (عرض القاعدة)
        baseThickness: Double, // mm (سماكة القاعدة)
        stemTopThickness: Double, // mm (سماكة الحائط من أعلى)
        stemBottomThickness: Double, // mm (سماكة الحائط من أسفل)
        mainRebarDia: Double,  // mm
        verticalRebarSpacing: Double, // mm
        horizontalRebarDia: Double = 12.0,
        horizontalRebarSpacing: Double = 200.0,
        prices: MaterialPrices,
        excavationDepth: Double = 0.0,
        backfillLength: Double = 0.0, // m (طول الردم خلف الحائط)
        // When the caller has the wall engine's own steel figure (the saved-design path: the bar schedule,
        // whole wall), it becomes the single steel row and the dia/spacing params above are ignored: a bar
        // layout the engine did not design must never be synthesized here. steelIsDesigned picks the label.
        designedSteelKg: Double? = null,
        steelIsDesigned: Boolean = false
    ): List<BoqItem> {
        // ── InputGuard: حراس المدخلات ──
        InputGuard.positive("wallLength", wallLength)
        InputGuard.positive("totalHeight", totalHeight)
        InputGuard.positive("baseWidth", baseWidth)
        InputGuard.positive("baseThickness", baseThickness)
        if (designedSteelKg == null) InputGuard.positive("mainRebarDia", mainRebarDia)

        val items = mutableListOf<BoqItem>()
        val lMm = wallLength * 1000.0
        val hMm = totalHeight * 1000.0
        val avgStemT = (stemTopThickness + stemBottomThickness) / 2.0

        // 1. الحفر
        if (excavationDepth > 0 && backfillLength > 0) {
            val excVolume = wallLength * backfillLength * excavationDepth
            items += excavationItem("RW_EXCAV_001", "RW excavation ${wallLength}m long", excVolume, prices.excavationPerM3)
        }

        // 2. خرسانة القاعدة
        val baseConc = lMm * (baseWidth * 1000.0) * baseThickness / 1e9
        items += concreteItem("RW_BASE_001", "RW base ${wallLength}m × ${baseWidth}m, t=${baseThickness.toInt()}mm", baseConc, prices.concretePerM3, "V = L × B_base × t_base")

        // 3. خرسانة الحائط (شريطي متغير السماكة — نستخدم المتوسط)
        val stemConc = lMm * hMm * avgStemT / 1e9
        items += concreteItem("RW_STEM_001", "RW stem ${wallLength}m × ${totalHeight}m, avg t=${avgStemT.toInt()}mm", stemConc, prices.concretePerM3, "V = L × H × t_avg")

        if (designedSteelKg != null) {
            // steelItem labels its quantity ton: pass kg / 1000.
            items += steelItem(
                "RW_REINF_001",
                "Reinforcement steel - retaining wall " + if (steelIsDesigned) "(designed bars from the bar schedule)" else "(indicative ratio, not designed bars)",
                designedSteelKg / 1000.0, prices.steelPerTon
            )
        } else {
        // 4. حديد التسليح الرئيسي (عمودي — جانب الأرض)
        val mainBarArea = PI * mainRebarDia * mainRebarDia / 4.0
        val vertBarsCount = (lMm / verticalRebarSpacing).toInt() + 1
        val mainWeight = vertBarsCount * mainBarArea * hMm * 7850.0 / 1e12
        items += steelItem("RW_REINF_V_001", "Vertical main Ø${mainRebarDia.toInt()}mm @ ${verticalRebarSpacing.toInt()}mm", mainWeight, prices.steelPerTon)

        // 5. حديد التوزيع الأفقي
        val horBarArea = PI * horizontalRebarDia * horizontalRebarDia / 4.0
        val horBarsCount = (hMm / horizontalRebarSpacing).toInt() + 1
        val horWeight = horBarsCount * horBarArea * lMm * 7850.0 / 1e12
        items += steelItem("RW_REINF_H_001", "Horizontal dist Ø${horizontalRebarDia.toInt()}mm @ ${horizontalRebarSpacing.toInt()}mm", horWeight, prices.steelPerTon)
        }

        // 6. الشدة
        val formArea = (lMm * hMm + lMm * (baseWidth * 1000.0)) / 1e6
        items += formworkItem("RW_FORM_001", "RW formwork (stem + base)", formArea, prices.formworkPerM2)

        // 7. Waterproofing (earth face)
        val waterproofArea = wallLength * totalHeight
        items += BoqItem(
            "RW_WP_001", "RW waterproofing (earth face)",
            BoqCategory.MISCELLANEOUS, "m2", waterproofArea, prices.waterproofingPerM2
        )

        return items
    }

    // ==============================================================
    // القاعدة المشتركة (Combined Footing)
    // Similar to isolated footing but with rectangular base.
    // ==============================================================
    fun calculateCombinedFootingBoq(
        length: Double,      // mm (البحر الطولي)
        width: Double,       // mm (البحر العرضي)
        thickness: Double,   // mm (السماكة)
        concreteGrade: Double,
        astBottomX: Double,  // mm² (حديد سفلي اتجاه X — البحر الطولي)
        astBottomY: Double,  // mm² (حديد سفلي اتجاه Y — البحر العرضي)
        rebarDia: Double,    // mm
        rebarSpacingX: Double, // mm
        rebarSpacingY: Double, // mm
        prices: MaterialPrices,
        excavationDepth: Double = 0.0, // m
        concreteCover: Double = 75.0 // mm
    ): List<BoqItem> {
        // ── InputGuard: حراس المدخلات ──
        InputGuard.positive("length", length)
        InputGuard.positive("width", width)
        InputGuard.positive("thickness", thickness)
        InputGuard.inRange("length", length, 300.0, 10000.0)
        InputGuard.inRange("width", width, 300.0, 10000.0)
        InputGuard.inRange("thickness", thickness, 150.0, 3000.0)
        InputGuard.positive("rebarDia", rebarDia)
        InputGuard.positive("rebarSpacingX", rebarSpacingX)
        InputGuard.positive("rebarSpacingY", rebarSpacingY)

        val items = mutableListOf<BoqItem>()

        // 1. الحفر (Excavation)
        val workingSpace = 0.5
        if (excavationDepth > 0) {
            val excVolume = (length / 1000.0 + 2 * workingSpace) * (width / 1000.0 + 2 * workingSpace) * excavationDepth
            items += excavationItem("CFTG_EXCAV_001", "Combined footing excavation with 0.5m offset for access", excVolume, prices.excavationPerM3)
        }

        // 2. الخرسانة العادية (P.C. blinding)
        val pcThickness = 0.10 // 10cm P.C.
        val pcArea = (length / 1000.0 + 0.2) * (width / 1000.0 + 0.2)
        items += BoqItem("CFTG_PC_001", "Plain concrete (P.C.) blinding 10cm", BoqCategory.CONCRETE, "m²", pcArea, null)

        // 3. الخرسانة المسلحة (R.C.)
        val concVolume = length * width * thickness / 1e9
        items += concreteItem("CFTG_CONC_001", "Combined footing R.C. concrete", concVolume, prices.concretePerM3, "V = L × B × t")

        // 4. حديد سفلي اتجاه X (البحر الطولي)
        val wasteFactor = 1.08 // ~8% waste due to hooks and chair bars
        val bottomBarsX = (width / rebarSpacingX).toInt() + 1
        val barArea = PI * rebarDia * rebarDia / 4.0
        val bottomWeightX = bottomBarsX * barArea * length * 7850.0 / 1e12 * wasteFactor
        items += steelItem("CFTG_REINF_X_001", "Combined footing bars Ø${rebarDia.toInt()}mm @ ${rebarSpacingX.toInt()}mm (X-dir, Incl. 8% waste)", bottomWeightX, prices.steelPerTon)

        // 5. حديد سفلي اتجاه Y (البحر العرضي)
        val bottomBarsY = (length / rebarSpacingY).toInt() + 1
        val bottomWeightY = bottomBarsY * barArea * width * 7850.0 / 1e12 * wasteFactor
        items += steelItem("CFTG_REINF_Y_001", "Combined footing bars Ø${rebarDia.toInt()}mm @ ${rebarSpacingY.toInt()}mm (Y-dir)", bottomWeightY, prices.steelPerTon)

        // 6. الشدة الخشبية (الجوانب + السفل = 5 وجوه)
        val formArea = (2 * (length + width) * thickness + length * width) / 1e6
        items += formworkItem("CFTG_FORM_001", "Combined footing formwork (5 sides)", formArea, prices.formworkPerM2)

        return items
    }

    // ==============================================================
    // كرسينة الخرسانة (Pile Cap)
    // ==============================================================
    fun calculatePileCapBoq(
        length: Double,      // mm (البحر الطولي)
        width: Double,       // mm (البحر العرضي)
        thickness: Double,   // mm (سماكة الكرسينة)
        concreteGrade: Double,
        astBottomX: Double,  // mm² (حديد سفلي اتجاه X)
        astBottomY: Double,  // mm² (حديد سفلي اتجاه Y)
        rebarDia: Double,    // mm
        rebarSpacingX: Double, // mm
        rebarSpacingY: Double, // mm
        prices: MaterialPrices,
        excavationDepth: Double = 0.0 // m
    ): List<BoqItem> {
        // ── InputGuard: حراس المدخلات ──
        InputGuard.positive("length", length)
        InputGuard.positive("width", width)
        InputGuard.positive("thickness", thickness)
        InputGuard.inRange("length", length, 300.0, 10000.0)
        InputGuard.inRange("width", width, 300.0, 10000.0)
        InputGuard.inRange("thickness", thickness, 150.0, 3000.0)
        InputGuard.positive("rebarDia", rebarDia)
        InputGuard.positive("rebarSpacingX", rebarSpacingX)
        InputGuard.positive("rebarSpacingY", rebarSpacingY)

        val items = mutableListOf<BoqItem>()

        // 1. الحفر (Excavation)
        val workingSpace = 0.5
        if (excavationDepth > 0) {
            val excVolume = (length / 1000.0 + 2 * workingSpace) * (width / 1000.0 + 2 * workingSpace) * excavationDepth
            items += excavationItem("PCAP_EXCAV_001", "Pile cap excavation with 0.5m offset for access", excVolume, prices.excavationPerM3)
        }

        // 2. P.C. blinding (m²)
        val pcThickness = 0.10
        val pcArea = (length / 1000.0 + 0.2) * (width / 1000.0 + 0.2)
        items += BoqItem("PCAP_PC_001", "Plain concrete (P.C.) blinding 10cm", BoqCategory.CONCRETE, "m²", pcArea, null)

        // 3. الخرسانة المسلحة (R.C.)
        val concVolume = length * width * thickness / 1e9
        items += concreteItem("PCAP_CONC_001", "Pile cap R.C. concrete", concVolume, prices.concretePerM3, "V = L × B × t")

        // 4. حديد سفلي اتجاه X
        val wasteFactor = 1.08
        val bottomBarsX = (width / rebarSpacingX).toInt() + 1
        val barArea = PI * rebarDia * rebarDia / 4.0
        val bottomWeightX = bottomBarsX * barArea * length * 7850.0 / 1e12 * wasteFactor
        items += steelItem("PCAP_REINF_X_001", "Pile cap bars Ø${rebarDia.toInt()}mm @ ${rebarSpacingX.toInt()}mm (X-dir, Incl. 8% waste)", bottomWeightX, prices.steelPerTon)

        // 5. حديد سفلي اتجاه Y
        val bottomBarsY = (length / rebarSpacingY).toInt() + 1
        val bottomWeightY = bottomBarsY * barArea * width * 7850.0 / 1e12 * wasteFactor
        items += steelItem("PCAP_REINF_Y_001", "Pile cap bars Ø${rebarDia.toInt()}mm @ ${rebarSpacingY.toInt()}mm (Y-dir)", bottomWeightY, prices.steelPerTon)

        // 6. الشدة الخشبية (الجوانب + السفل = 5 وجوه)
        val formArea = (2 * (length + width) * thickness + length * width) / 1e6
        items += formworkItem("PCAP_FORM_001", "Pile cap formwork (5 sides)", formArea, prices.formworkPerM2)

        return items
    }

    // ==============================================================
    // Helper factories
    // ==============================================================
    private fun concreteItem(id: String, desc: String, qty: Double, price: Double?, codeRef: String) =
        // [AUDIT: WASTE FACTOR] Standard 3% concrete spillage/bulging factor for site orders
        BoqItem(id, "$desc (Incl. 3% waste)", BoqCategory.CONCRETE, "m³", qty * 1.03, price, codeReference = codeRef)

    /** One decimal for a printed weight: the label shows the takeoff base and the uplift, not a single figure. */
    private fun oneDp(v: Double) = String.format(java.util.Locale.US, "%.1f", v)

    private fun steelItem(id: String, desc: String, qty: Double, price: Double?) =
        BoqItem(id, desc, BoqCategory.REINFORCEMENT, "ton", qty, price)

    private fun formworkItem(id: String, desc: String, qty: Double, price: Double?) =
        BoqItem(id, desc, BoqCategory.FORMWORK, "m²", qty, price)

    private fun excavationItem(id: String, desc: String, qty: Double, price: Double?) =
        BoqItem(id, desc, BoqCategory.EXCAVATION, "m³", qty, price)

    // ==============================================================
    // دوال مساعدة لحساب وزن الكانات والأطواق
    // ==============================================================
    /**
     * حساب وزن الكانات للعمود بناءً على مناطق التوزيع
     */
    private fun calculateTiesWeight(
        colWidth: Double, colDepth: Double,
        zones: List<StirrupZone>,
        /**
         * The column's height, its tie spacing, diameter and leg count. An empty zone list used to price the ties at
         * nothing: the item reads "Ties Detailed Distribution (Incl. confinement & 7% waste)" and carried zero tons for
         * every column, seismic or not, while the schedule printed them. A column with no zone list still has ties at
         * its own spacing over its own height, so that is what the empty case prices.
         */
        heightMm: Double = 0.0,
        fallbackSpacingMm: Double = 0.0,
        fallbackDiameterMm: Double = 0.0,
        fallbackLegs: Int = 2
    ): Double {
        val effectiveZones = zones.ifEmpty {
            if (heightMm > 0.0 && fallbackSpacingMm > 0.0 && fallbackDiameterMm > 0.0)
                listOf(
                    StirrupZone(
                        name = "full height", startLocation = 0.0, endLocation = heightMm,
                        spacing = fallbackSpacingMm, numLegs = fallbackLegs,
                        diameter = fallbackDiameterMm.toInt(),
                        description = "no zone list: one spacing over the height"
                    )
                )
            else emptyList()
        }
        if (effectiveZones.isEmpty()) return 0.0
        var totalWeightKg = 0.0
        val cover = 40.0 // mm
        
        effectiveZones.forEach { zone ->
            val zoneHeight = (zone.endLocation - zone.startLocation)
            if (zoneHeight <= 0) return@forEach
            
            // محيط الكانة: 2*(b+d) + 100mm للخطافين + طول الفروع الداخلية
            val outerPerimeter = 2 * (colWidth - 2 * cover + colDepth - 2 * cover) + 100.0
            val internalLegsLength = if (zone.numLegs > 2) {
                (zone.numLegs - 2) * (minOf(colWidth, colDepth) - 2 * cover) 
            } else 0.0
            
            val tieLength = (outerPerimeter + internalLegsLength) / 1000.0 // m
            val numberOfTies = (zoneHeight / zone.spacing).toInt() + 1
            val barArea = PI * zone.diameter * zone.diameter / 4.0 // mm²
            totalWeightKg += numberOfTies * (barArea / 1e6) * tieLength * 7850.0
        }
        return totalWeightKg / 1000.0 // tons
    }

    /**
     * حساب وزن الكانات للكمرة بناءً على مناطق التوزيع
     */
    private fun calculateStirrupsWeight(
        beamWidth: Double, beamDepth: Double,
        zones: List<StirrupZone>
    ): Double {
        if (zones.isEmpty()) return 0.0
        var totalWeightKg = 0.0
        val cover = 40.0 // mm
        
        zones.forEach { zone ->
            val zoneLen = (zone.endLocation - zone.startLocation)
            if (zoneLen <= 0) return@forEach
            
            val outerPerimeter = 2 * (beamWidth - 2 * cover + beamDepth - 2 * cover) + 100.0
            val internalLegsLength = if (zone.numLegs > 2) {
                (zone.numLegs - 2) * (beamDepth - 2 * cover) 
            } else 0.0
            
            val stirrupLength = (outerPerimeter + internalLegsLength) / 1000.0 // m
            val numberOfStirrups = (zoneLen / zone.spacing).toInt() + 1
            val barArea = PI * zone.diameter * zone.diameter / 4.0 // mm²
            totalWeightKg += numberOfStirrups * (barArea / 1e6) * stirrupLength * 7850.0
        }
        return totalWeightKg / 1000.0 // tons
    }
}