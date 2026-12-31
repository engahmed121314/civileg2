package com.civileg.app.domain.usecases

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import com.civileg.app.domain.entities.*
import javax.inject.Inject
import kotlin.math.PI

/**
 * حساب كميات العناصر الإنشائية من نتائج التصميم
 *
 * ينتج قائمة BoqItem لكل عنصر (كمرة، بلاطة، قاعدة، سلم، خزان، حائط ساند). لا ينتج كميات عمود:
 * كميات العمود تُطبع من إجماليات التصميم المحفوظة في BOQViewModel، لأن ما يحفظه saveColumnDesign لا يحمل ما يكفي لتفصيل.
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
        /**
         * TRUE when the saved design carries a designed bent-up crank. The bars are NOT priced here: their cut length
         * needs a bend allowance the engine does not compute, and the beam sheet says the same thing in the same words
         * ("no hook or bend allowance; not in the cut lengths or weights"). This row states the exclusion so a reader
         * finds it where the weight would have been.
         */
        bentUpDesigned: Boolean = false,
        supportSpacingMm: Double = 0.0,   // 0 = the same spacing over the whole span
        midSpacingMm: Double = 0.0,       // 0 = stirrupSpacingMm
        supportZoneMm: Double = 0.0,      // 0 = the sheet's L/4 fallback
        code: String = "",      // only ECP adds lap splices above the 12 m stock
        fyMpa: Double = 0.0,
        fcuMpa: Double = 0.0,
        /** Side (skin) bars the design issued: bars on each face and their diameter. Zero prices no mark 6. */
        sideBarsPerFace: Int = 0,
        sideBarDiaMm: Double = 0.0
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
            code = code, fyMpa = fyMpa, fcuMpa = fcuMpa,
            sideBarsPerFace = sideBarsPerFace, sideBarDiaMm = sideBarDiaMm
        )
        val wasteFactor = 1.10 // Beams typically have higher lap waste (10%)
        val uplift = ((wasteFactor - 1.0) * 100.0).toInt()

        // Mark 6, the side bars, is weighed with the main bars: it is longitudinal steel, bought and fixed with them.
        // The description names it, because a line whose weight includes something its words do not name cannot be
        // reconciled against the take-off by anyone reading the schedule. The breakdown stays in the take-off, where
        // mark 6 is still its own line, so the total and the breakdown agree by addition.
        val sideBarKg = takeoff.kg("6")
        val mainBarsKg = takeoff.kg("1") + takeoff.kg("2") + sideBarKg
        if (bottomCount > 0) {
            val sideSet = if (sideBarKg > 0.0) {
                " + side bars mark 6: ${2 * sideBarsPerFace}Ø${sideBarDiaMm.toInt()}mm"
            } else ""
            val sets = "${bottomCount}Ø${bottomDiaMm.toInt()}mm" +
                (if (topCount > 0 && topDiaMm > 0.0) " + ${topCount}Ø${topDiaMm.toInt()}mm" else "") + sideSet
            items += steelItem("BEAM_REINF_001",
                "Main bars $sets: takeoff ${oneDp(mainBarsKg)} kg + $uplift% lap/waste = ${oneDp(mainBarsKg * wasteFactor)} kg",
                mainBarsKg / 1000.0 * wasteFactor, prices.steelPerTon)
        }

        if (bentUpDesigned) {
            // One line, in the place the missing weight would sit, in the sheet's words. Not a priced row and not a
            // warning: a zero-quantity item would read as steel that weighs nothing.
            items += BoqItem(
                itemId = "BEAM_BENTUP_NOTE",
                description = "Bent-up bars (the beam's own mark): no hook or bend allowance, so they are not in the " +
                    "cut lengths or weights. They are detailed on the beam sheet and not priced in this schedule.",
                // REINFORCEMENT, not MISCELLANEOUS: the reader with the question is the one looking at the steel
                // and finding no weight for the crank. A zero-quantity row inside the steel section cannot corrupt a
                // subtotal - it carries no quantity and no price - and the description says it is not priced.
                category = BoqCategory.REINFORCEMENT,
                unit = "-",
                quantity = 0.0,
                unitPrice = null
            )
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

        // 5. الشدة الخشبية (الجوانب الأربعة): القاعدة مصبوبة على الخرسانة العادية، فلا وجه سفلي لها
        // The footing is cast on the P.C. layer this same function bills above, so its underside is not formed: the
        // formwork is the four edges at the thickness. The row billed five sides - the edges plus the whole footprint as
        // a soffit - which on a 2 x 2 m footing 500 mm thick is 8.0 m2 against the 4.0 m2 of edge that is built.
        val formArea = 2 * (length + width) * thickness / 1e6
        items += formworkItem("FTG_FORM_001", "Footing formwork (four edges: the base is cast on the P.C. layer)", formArea, prices.formworkPerM2)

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

        // 2. الخرسانة العادية (P.C.) تحت القاعدة
        val pcThickness = 0.10 // 10cm P.C.
        val pcVolume = (tankLength + 0.2) * (tankWidth + 0.2) * pcThickness
        items += concreteItem(
            "TNK_PC_001", "Plain concrete (P.C.) blinding 10cm under the base",
            pcVolume, null, "V = (L + 0.2) × (B + 0.2) × t_pc"
        )

        // 3. خرسانة القاعدة
        val baseConc = lMm * wMm * baseThickness / 1e9
        items += concreteItem("TNK_BASE_001", "Tank base ${tankLength}×${tankWidth}m, t=${baseThickness.toInt()}mm", baseConc, prices.concretePerM3, "V = L × B × t_base")

        // 4. خرسانة الجدران: الغلاف الخارجي ناقص الفراغ
        // The wall is the outer envelope minus the void, not the perimeter times the thickness: the perimeter form counts
        // each of the four corner blocks twice, once in each wall run. On a 4 x 3 m tank with 250 mm walls and 2.5 m high
        // that is 8.125 m3 built against the 8.75 the perimeter form billed.
        val innerL = (lMm - 2 * wallThickness).coerceAtLeast(0.0)
        val innerW = (wMm - 2 * wallThickness).coerceAtLeast(0.0)
        val wallConc = (lMm * wMm - innerL * innerW) * hMm / 1e9
        items += concreteItem("TNK_WALL_001", "Tank walls, t=${wallThickness.toInt()}mm", wallConc, prices.concretePerM3, "V = (L × B - (L - 2t) × (B - 2t)) × H")

        // 5. حديد القاعدة
        val baseBarsX = (wMm / baseRebarSpacing).toInt() + 1
        val baseBarsY = (lMm / baseRebarSpacing).toInt() + 1
        val barArea = PI * baseRebarDia * baseRebarDia / 4.0
        // طبقتين (سفلي + علوي)
        val baseWeight = 2.0 * (baseBarsX * lMm + baseBarsY * wMm) * barArea * 7850.0 / 1e12
        items += steelItem("TNK_REINF_BASE_001", "Base rebar 2 layers Ø${baseRebarDia.toInt()}mm @ ${baseRebarSpacing.toInt()}mm", baseWeight, prices.steelPerTon)

        // 6. حديد الجدران (تقريبي — طبقتين: داخلية + خارجية)
        val wallBarArea = PI * wallRebarDia * wallRebarDia / 4.0
        // عدد السيخ الأفقي لكل جدار
        val hBarsPerWall = (hMm / wallRebarSpacingH).toInt() + 1
        val vBarsPerWall = (lMm / wallRebarSpacingV).toInt() + 1 // تقريبي باستخدام البحر الأطول
        val totalWallLength = 2.0 * (lMm + wMm) // محيط الجدران
        val wallWeight = 2.0 * (hBarsPerWall * totalWallLength + vBarsPerWall * totalWallLength) * wallBarArea * 7850.0 / 1e12
        items += steelItem("TNK_REINF_WALL_001", "Wall rebar 2 layers Ø${wallRebarDia.toInt()}mm", wallWeight, prices.steelPerTon)

        // 7. الشدة: وجهي الجدران + حرف القاعدة
        // A tank wall is cast between two forms, so its formwork is the outer face plus the inner face, each at the height.
        // The base sits on the P.C. layer billed above, so only its edge is formed - there is no soffit to take off. The
        // row billed one wall face plus the whole base footprint.
        val outerWallForm = 2.0 * (lMm + wMm) * hMm
        val innerWallForm = 2.0 * (innerL + innerW) * hMm
        val baseEdgeForm = 2.0 * (lMm + wMm) * baseThickness
        val formArea = (outerWallForm + innerWallForm + baseEdgeForm) / 1e6
        items += formworkItem("TNK_FORM_001", "Tank formwork (walls both faces + base edges)", formArea, prices.formworkPerM2)

        // 8. Waterproofing (base + walls)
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

        // 6. الشدة الخشبية (الجوانب الأربعة): القاعدة مصبوبة على الخرسانة العادية، فلا وجه سفلي لها
        // Cast on the P.C. blinding billed above, so there is no underside to form - the four edges at the thickness.
        val formArea = 2 * (length + width) * thickness / 1e6
        items += formworkItem("CFTG_FORM_001", "Combined footing formwork (four edges: the base is cast on the P.C. layer)", formArea, prices.formworkPerM2)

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

        // 6. الشدة الخشبية (الجوانب الأربعة): القاعدة مصبوبة على الخرسانة العادية، فلا وجه سفلي لها
        // Cast on the P.C. blinding billed above, so there is no underside to form - the four edges at the thickness.
        val formArea = 2 * (length + width) * thickness / 1e6
        items += formworkItem("PCAP_FORM_001", "Pile cap formwork (four edges: the base is cast on the P.C. layer)", formArea, prices.formworkPerM2)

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