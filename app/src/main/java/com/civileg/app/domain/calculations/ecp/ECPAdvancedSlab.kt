package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.WaffleFormwork
import com.civileg.app.domain.calculations.exposure.CoverOutcome
import com.civileg.app.domain.calculations.exposure.EcpColumnCover
import com.civileg.app.domain.calculations.exposure.EcpCoverGroup
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.warnFmt
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.domain.calculations.slab.EcpStripServiceability
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.usecases.AnalyzeRebarInventory
import kotlin.math.*

class ECPAdvancedSlab {
    
    /**
     * The strip engine the solid, one-way, two-way, flat-plate, flat-slab and precast paths design through. It forms
     * its own effective depth from its constructor's cover (d = t - cover - db/2), so it is rebuilt for each pass on
     * the cover this page computed: otherwise the sheet would state a cover the steel was not designed on.
     */
    private var baseSlab = ECPSlab()

    // The cover loop's bounds. The two starting bars are the minima of the catalogues this class designs from:
    // ECPSlab designs with 8, 10, 12 and 14 mm bars, and the precast path below with 10, 12, 14 and 16 mm.
    private val minSlabBarMm = 8.0
    private val minPrecastBarMm = 10.0
    private val maxCoverPasses = 3

    // One text for the three K-method paths: the clause, the grade row the ceiling came from, K against K,max, and
    // the three remedies. The sibling ECPSlab message already says this for the paths that were on kMax(fy).
    private fun warnOverReinforced(list: MutableList<Warn>, fy: Double, k: Double, kBal: Double) {
        warnFmt(
            list,
            "القطاع مُفرَط التسليح عند درجة الفولاذ fy = %.0f: K = %.3f مقابل K,max = %.3f (جدول 4-1، صف الدرجة %.0f، Rmax = %.3f، والمعادلة 4-4: K,max = Rmax/γc). زِد سماكة البلاطة أو ارفع fcu أو صمّم حديد ضغط.",
            "Section over-reinforced at fy = %.0f: K = %.3f against K,max = %.3f (Table 4-1 row fy %.0f, Rmax = %.3f; Eq 4-4, K,max = Rmax/gamma_c). Increase the slab thickness, raise fcu, or design compression steel.",
            fy, k, kBal, ECP2025Flexure.rowGrade(fy), ECP2025Flexure.rMax(fy)
        )
    }

    /**
     * تصميم شامل لجميع أنواع البلاطات حسب الكود المصري ECP 203
     */
    fun designSlab(
        slabType: SlabType,
        fcu: Double,
        fy: Double,
        deadLoad: Double,     // kN/m²
        liveLoad: Double,     // kN/m²
        inventory: RebarInventory?,
        loadCombination: LoadCombination,
        /** The exposure class of the tension surface, ECP 203-2025 Table 4-11, classes 1 to 4. Required: the cover
         *  of Table 4-13 is read from it and there is no class the page may assume. */
        exposureClass: EcpExposureClass,
        /** The environment row of Tables 2-21 to 2-23, clause 2-4-3-2-7's floor on the cover. Required, for the
         *  same reason: the chloride and sea-water rows print 45, 50 and 60 mm against a table that tops out at 45. */
        durability: EcpDurabilityRow,
        /** What the user declared about serviceability, passed only when the optional deflection check was switched
         *  on. NULL means it was not requested: the check then does not run, reports nothing, and holds nothing
         *  back. When it is on, a declaration still missing is named in the notes instead of being assumed. */
        serviceability: EcpStripServiceability.Declarations? = null
    ): AdvancedSlabResult {
        // Cover and bar are circular: the footnote of Table 4-13 makes the cover not less than the largest bar, and
        // the largest bar comes out of a design that needs the cover. The loop breaks it the way an engineer does,
        // by assuming a bar, designing, and checking the assumption, instead of asking for a bar the page cannot
        // know before the design runs. It starts at the smallest bar the path's own catalogue allows, so the first
        // pass is the cheap one, and it only ever corrects upward, because the cover grows when the bar does.
        var assumedBarMm = startingBarMm(slabType)
        var pass = 0
        while (true) {
            pass++
            val coverMm = coverOn(exposureClass, fcu, assumedBarMm, durability)
            val result = designOnce(
                slabType, fcu, fy, deadLoad, liveLoad, inventory, loadCombination, coverMm, serviceability
            )
            val designedBarMm = largestBarMm(result)
            if (designedBarMm <= assumedBarMm) {
                return result.copy(
                    codeNotes = result.codeNotes + coverNote(exposureClass, fcu, coverMm, assumedBarMm, pass)
                )
            }
            if (pass >= maxCoverPasses) {
                throw IllegalArgumentException(
                    String.format(
                        java.util.Locale.US,
                        "Cover and bar did not settle in %d passes: the cover was computed on a %.0f mm bar, the " +
                            "design chose %.0f mm, and that bar needs more cover and so another design. Refused " +
                            "rather than returning the last pass / لم يستقر الغطاء والقطر في %d محاولات: حُسب الغطاء " +
                            "على سيخ %.0f مم واختار التصميم %.0f مم، وهذا يحتاج غطاءً أكبر وتصميماً آخر. يُرفض بدل " +
                            "إرجاع آخر محاولة",
                        maxCoverPasses, assumedBarMm, designedBarMm, maxCoverPasses, assumedBarMm, designedBarMm
                    )
                )
            }
            assumedBarMm = designedBarMm
        }
    }

    /**
     * The cover of this slab: Table 4-13 by exposure class and fcu, raised to the largest bar by the table's
     * footnote and to Tables 2-21 to 2-23 by clause 2-4-3-2-7. Read from EcpColumnCover, so this class holds no
     * copy of the table; the group is explicit because a slab reads the walls-and-solid-slabs columns and the
     * general columns are 5 mm larger at exposure classes 2 to 4.
     */
    private fun coverOn(
        exposureClass: EcpExposureClass,
        fcu: Double,
        barMm: Double,
        durability: EcpDurabilityRow
    ): Double =
        when (val cover = EcpColumnCover.cover(exposureClass, fcu, barMm, durability, EcpCoverGroup.WALLS_AND_SOLID_SLABS)) {
            is CoverOutcome.Cover -> cover.mm
            is CoverOutcome.Refused -> throw IllegalArgumentException(cover.reasonEn + " / " + cover.reasonAr)
        }

    /**
     * What the sheet says about the cover the design was run on: the class, fcu, the cover itself, the bar it was
     * computed on, and the passes it took to settle. A reader who sees a depth and no cover cannot tell whether the
     * app read Table 4-13 or kept a constant.
     */
    private fun coverNote(
        exposureClass: EcpExposureClass,
        fcu: Double,
        coverMm: Double,
        barMm: Double,
        passes: Int
    ): String = String.format(
        java.util.Locale.US,
        "Cover %.0f mm: ECP 203-2025 Table 4-13, exposure class %d, fcu %.0f N/mm2, not less than the largest bar " +
            "%.0f mm; the cover and the bar settled in %d pass%s",
        coverMm, exposureClass.number, fcu, barMm, passes, if (passes == 1) "" else "es"
    )

    /**
     * The largest bar the design actually chose. This class's layout mirrors the flexure result's bar into both the
     * top and the bottom layer (see createReinforcementLayout), so the bar the design chose is the flexure bar. A
     * layout that ever gives the top layer its own, larger bar has to be folded in here, or the cover would follow
     * the bottom steel.
     */
    private fun largestBarMm(result: AdvancedSlabResult): Double = result.flexureResult.barDiameter

    /**
     * The smallest bar of the catalogue the path draws from: ECPSlab designs with 8, 10, 12 and 14 mm bars and the
     * precast path with 10, 12, 14 and 16 mm. Starting at the minimum keeps the first pass cheap, and the loop
     * corrects upward from there.
     */
    private fun startingBarMm(slab: SlabType): Double = when (slab) {
        is SlabType.Precast -> minPrecastBarMm
        else -> minSlabBarMm
    }

    private fun designOnce(
        slabType: SlabType,
        fcu: Double,
        fy: Double,
        deadLoad: Double,
        liveLoad: Double,
        inventory: RebarInventory?,
        loadCombination: LoadCombination,
        coverMm: Double,
        serviceability: EcpStripServiceability.Declarations?
    ): AdvancedSlabResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.notNull("slabType", slabType)
        InputGuard.notNull("loadCombination", loadCombination)

        // The strip paths below design through ECPSlab, which builds d from its own cover. Hand it the same number
        // this pass was computed on, so the depth, the steel and the note all come from one cover.
        baseSlab = ECPSlab(coverMm)

        val warnings = mutableListOf<String>()
        val warningsEn = mutableListOf<String>()
        fun addBoth(text: String) { warnings.add(text); warningsEn.add(text) }
        val codeNotes = mutableListOf<String>()
        
        // الحمل الكلي (Ultimate Load)
        val totalLoad = (deadLoad + liveLoad) * loadCombination.getFactorForCode(DesignCode.ECP)
        
        // النتيجة الأساسية حسب نوع البلاطة
        val flexureResult = when (slabType) {
            is SlabType.Solid -> designSolidSlab(slabType, fcu, fy, totalLoad, loadCombination)
            is SlabType.OneWay -> designOneWaySlabType(slabType, fcu, fy, totalLoad, loadCombination)
            is SlabType.TwoWay -> designTwoWaySlabType(slabType, fcu, fy, totalLoad, loadCombination)
            is SlabType.Hordi -> designHordiSlab(slabType, fcu, fy, totalLoad, slabType.supportConditions, coverMm)
            is SlabType.Waffle -> designWaffleSlab(slabType, fcu, fy, totalLoad, coverMm)
            is SlabType.PostTensioned -> designPostTensionedSlab(slabType, fcu, fy, totalLoad)
            is SlabType.Precast -> designPrecastSlab(slabType, fcu, fy, totalLoad, coverMm)
            is SlabType.FlatPlate -> designFlatPlate(slabType, fcu, fy, totalLoad)
            is SlabType.FlatSlab -> designFlatSlab(slabType, fcu, fy, totalLoad)
        }
        
        // التحقق من القص العادي (Beam-like Shear)
        val shearCheck = checkSlabShear(slabType, fcu, totalLoad, loadCombination, coverMm)
        
        // التحقق من الانحراف (Deflection) — optional. It runs only when the user switched it on by declaring the
        // serviceability inputs; a simply supported one-way strip is then computed from the ECP text. Every other
        // member, and a strip whose declarations are still incomplete, reports no number and no verdict: the reason
        // goes in the notes, and nothing is added to the missing-input list, so an optional check never holds the
        // page back.
        val deflection = checkSlabDeflection(slabType, fcu, fy, deadLoad, liveLoad, flexureResult, serviceability, coverMm)
        val deflectionCheck = deflection.check
        codeNotes.addAll(deflection.notes)
        // The section at the drop edge is a second critical section, not a detail of the column section: the slab is
        // thinner there (d from the slab's own depth) and the loaded perimeter is the drop's plan size. The solid-slab
        // page checks both under ECP 203-2025 4-2-2-3; this page has to as well, or a drop result reads as having
        // checked a section it never looked at.
        val dropEdge = if (slabType is SlabType.FlatSlab) checkPunchingOutsideDrop(slabType, fcu, totalLoad, coverMm) else null
        // A refusal is not a failed check: it travels in the structured missing-input field the verdict readers
        // use, so it cannot be read as "the slab failed" and cannot be lost among ordinary warnings.
        val flexureFinal = if (dropEdge?.refusal == null) flexureResult else flexureResult.copy(
            missingInputWarnings = (flexureResult.missingInputWarnings ?: emptyList()) + listOfNotNull(dropEdge.refusal)
        )
        
        // التحقق من القص الاختراقي (Punching Shear) للبلاطات المسطحة
        // Punching only exists for a column-supported panel, and only from entered geometry: no default panel, no default column.
        val punchingCheck = when (slabType) {
            is SlabType.FlatPlate -> checkPunchingShear(slabType.panelLength * slabType.panelWidth, slabType.columnSize, slabType.thickness, fcu, totalLoad, coverMm)
            is SlabType.FlatSlab -> checkPunchingShear(slabType.panelLength * slabType.panelWidth, slabType.columnSize, slabType.thickness + slabType.dropPanelThickness, fcu, totalLoad, coverMm)
            else -> null
        }
        dropEdge?.let { edge ->
            codeNotes.addAll(edge.notes)
            val edgeWarnings = edge.result?.warnings ?: emptyList()
            warnings.addAll(edgeWarnings)
            warningsEn.addAll(edgeWarnings)
        }
        
        // حساب الكميات
        val concreteVolume = calculateConcreteVolume(slabType)
        val formworkArea = calculateFormworkArea(slabType)
        formworkNote(slabType)?.let { codeNotes.add(it) }
        
        // تحليل المخزون
        val inventoryAnalysis = inventory?.let { inv ->
            analyzeSlabInventory(flexureFinal, slabType, inv)
        }
        
        // حسابات البوست تنشن
        val postTensionCalc = if (slabType is SlabType.PostTensioned) {
            calculatePostTension(slabType, fcu, fy)
        } else null
        
        if (flexureFinal.warnings.isNotEmpty()) {
            warnings.addAll(flexureFinal.warnings)
            warningsEn.addAll(flexureFinal.warningsEn?.takeIf { it.size == flexureFinal.warnings.size } ?: flexureFinal.warnings)
        }
        if (!shearCheck.isSafe) addBoth("⚠️ Slab shear capacity exceeded!")
        if (deflectionCheck != null && !deflectionCheck.isSafe) addBoth("⚠️ Deflection limit exceeded! Increase thickness.")
        punchingCheck?.let { p ->
            warnings.addAll(p.warnings)
            warningsEn.addAll(p.warnings)
            // A refusal carries its own reason above; the failure line is only for a real, positive demand.
            if (!p.isSafe && p.appliedShear > 0.0) addBoth("⚠️ Punching shear failure! Increase thickness or use shear reinforcement")
        }
        
        codeNotes.add(getCodeReference(slabType))
        
        return AdvancedSlabResult(
            slabType = slabType,
            flexureResult = flexureFinal,
            shearCheck = shearCheck,
            deflectionCheck = deflectionCheck,
            punchingShearCheck = punchingCheck,
            punchingOutsideDropCheck = dropEdge?.result,
            reinforcementLayout = createReinforcementLayout(flexureFinal, slabType),
            concreteVolume = concreteVolume,
            formworkArea = formworkArea,
            perMetreOfWidth = slabType is SlabType.Hordi,
            inventoryAnalysis = inventoryAnalysis,
            postTensionCalculations = postTensionCalc,
            warnings = warnings,
            warningsEn = warningsEn,
            codeNotes = codeNotes
        )
    }
    
    private fun designHordiSlab(
        slab: SlabType.Hordi,
        fcu: Double,
        fy: Double,
        totalLoad: Double,
        supportConditions: SlabSupportConditions,
        coverMm: Double
    ): SlabDesignResult {
        val warnings = mutableListOf<Warn>()
        val codeNotes = mutableListOf<String>()
        // The page asks for the edge condition, so the design has to read it. This path computes one moment,
        // w L^2 / 8, the simply supported span moment; it designs no support negative moment, and a fixed edge is
        // exactly a support moment. Refusing it is a statement about this app, not about the code: nothing in
        // ECP 203 chapter 6 forbids a fixed edge on a hollow-block slab, and the refusal says so in those words
        // instead of borrowing a thickness table that says nothing about supports.
        val edges = listOf(
            supportConditions.edgeA, supportConditions.edgeB,
            supportConditions.edgeC, supportConditions.edgeD
        )
        require(edges.none { it == EdgeCondition.FIXED }) {
            "A fixed edge on a hollow-block slab needs a support negative moment, and this page designs only the " +
                "span moment w L^2/8: no support moment is formed here, so a fixed edge is refused rather than " +
                "designed as a simple span. Use a continuous edge if the support moment is designed elsewhere, or " +
                "the One-Way slab page for a fixed-end member / " +
                "الطرف المثبّت يحتاج عزوم ركيزة وهذه الصفحة تحسب عزم البحر فقط: استخدم طرفًا مستمرًا أو صفحة البلاطة باتجاه واحد"
        }
        val ribSpacing = slab.ribSpacing / 1000.0  // m
        val loadPerRib = totalLoad * ribSpacing     // kN/m (الحمولة التصميمية لكل كمرتة)
        
        // عزم الانحناء الأقصى - ECP 203 البند 6-4
        val maxMoment = loadPerRib * slab.span * slab.span / 8.0 // kN.m/rib
        val effectiveDepth = slab.totalThickness - coverMm - 10.0  // d = h - cover - bar/2
        
        // K-method حسب ECP 203 البند 4-2-2-1
        val Mu_Nmm = maxMoment * 1e6  // N.mm
        val K = Mu_Nmm / (fcu * slab.ribWidth * effectiveDepth * effectiveDepth)
        // Table 4-1: the K ceiling is the Rmax row of the design steel grade divided by gamma_c (Eq 4-4),
        // so it moves with fy instead of standing at the fy 420 row for every grade.
        val K_bal = ECP2025Flexure.kLimit(fy)
        
        if (K > K_bal) warnOverReinforced(warnings, fy, K, K_bal)
        
        // z = d × (0.5 + √(0.25 - K/0.893))  — 0.893 = γc/(2×0.67) per ECP 203
        val leverArm = effectiveDepth * (0.5 + sqrt(max(0.001, 0.25 - K / 0.893)))
        val fs = fy / 1.15
        val astRequired = Mu_Nmm / (fs * leverArm)
        
        // ECP 203-2025 6-2-1-2-3 item 1: the main-direction ratio is not less than 0.6/fy of the actual concrete area
        // Ac, and not less than 0.25 per cent of Ac for mild steel or 0.15 to 0.18 per cent by fcu. Ac for a rib is
        // b x the total thickness. The bare 0.15 per cent that stood here was the high-grade floor alone: it dropped
        // 0.6/fy, which governs for every fy below 400, and the mild-steel floor, which is 0.25 per cent.
        val Ac = slab.ribWidth * slab.totalThickness
        val asMin = EcpMinSteel.ratioSlab(fcu, fy) * Ac
        val asFinal = max(astRequired, asMin)
        
        // اختيار التسليح
        val barArea = PI * 144.0 / 4.0  // 12mm
        val numBars = max(ceil(asFinal / barArea).toInt(), 1)
        val asProvided = numBars * barArea
        
        codeNotes.add("ECP 203: Hordi Slab (Section 6.4)")
        codeNotes.add(
            if (edges.any { it == EdgeCondition.CONTINUOUS })
                "The moment used is the simply supported span moment w L^2/8. The continuous edge is read and " +
                    "reported, but this page forms no support negative moment for it, so the continuity is not " +
                    "designed: a support moment has to come from a page that computes one."
            else
                "Edge condition read: simply supported on all four edges, which is the condition this page's " +
                    "w L^2/8 span moment is formed for."
        )
        codeNotes.add(String.format("Ribs: %.0fmm c/c, Load/rib: %.1f kN/m", slab.ribSpacing, loadPerRib))
        codeNotes.add(String.format("Mu = %.1f kN.m, K = %.3f", maxMoment, K))
        
        return SlabDesignResult(
            requiredReinforcement = asFinal,
            providedReinforcement = asProvided,
            barDiameter = 12.0,
            barSpacing = ribSpacing * 1000.0,
            minThickness = slab.totalThickness,
            shearCapacity = 0.0,
            isSafe = K <= K_bal,
            utilizationRatio = K / K_bal,
            warnings = warnings.map { it.display },
            warningsEn = warnings.map { it.en },
            codeNotes = codeNotes
        )
    }

    private fun designWaffleSlab(
        slab: SlabType.Waffle,
        fcu: Double,
        fy: Double,
        totalLoad: Double,
        coverMm: Double
    ): SlabDesignResult {
        val warnings = mutableListOf<Warn>()
        val codeNotes = mutableListOf<String>()
        val ribSpacing = slab.ribSpacing / 1000.0
        val loadPerRib = totalLoad * ribSpacing
        // عزم البلاطة ذات الاتجاهين (معامل 10 للبلاطات المستمرة)
        val maxMoment = loadPerRib * slab.shortSpan * slab.shortSpan / 10.0
        
        val effectiveDepth = slab.totalThickness - coverMm - 10.0
        
        // K-method حسب ECP 203
        val Mu_Nmm = maxMoment * 1e6
        val K = Mu_Nmm / (fcu * slab.ribWidth * effectiveDepth * effectiveDepth)
        // Table 4-1: the K ceiling is the Rmax row of the design steel grade divided by gamma_c (Eq 4-4),
        // so it moves with fy instead of standing at the fy 420 row for every grade.
        val K_bal = ECP2025Flexure.kLimit(fy)
        
        if (K > K_bal) warnOverReinforced(warnings, fy, K, K_bal)
        
        val leverArm = effectiveDepth * (0.5 + sqrt(max(0.001, 0.25 - K / 0.893)))
        val fs = fy / 1.15
        val astRequired = Mu_Nmm / (fs * leverArm)
        
        // As above: 6-2-1-2-3 item 1's max(0.6/fy, the class floor) on Ac, not the bare 0.15 per cent.
        val Ac = slab.ribWidth * slab.totalThickness
        val asMin = EcpMinSteel.ratioSlab(fcu, fy) * Ac
        val asFinal = max(astRequired, asMin)
        
        val barArea = PI * 144.0 / 4.0
        val numBars = max(ceil(asFinal / barArea).toInt(), 1)
        val asProvided = numBars * barArea
        
        codeNotes.add("ECP 203: Waffle Slab (Section 6.4)")
        codeNotes.add(String.format("Mu = %.1f kN.m/rib, K = %.3f", maxMoment, K))
        
        return SlabDesignResult(
            requiredReinforcement = asFinal,
            providedReinforcement = asProvided,
            barDiameter = 12.0,
            barSpacing = ribSpacing * 1000.0,
            minThickness = slab.totalThickness,
            shearCapacity = 0.0,
            isSafe = K <= K_bal,
            utilizationRatio = K / K_bal,
            warnings = warnings.map { it.display },
            warningsEn = warnings.map { it.en },
            codeNotes = codeNotes
        )
    }

    private fun designPostTensionedSlab(
        slab: SlabType.PostTensioned,
        fcu: Double,
        fy: Double,
        totalLoad: Double
    ): SlabDesignResult {
        // This engine cannot design a post-tensioned slab. It used to report isSafe = true off a net-load shortcut
        // (totalLoad - 0.1 * prestressForce) with a fixed utilisation of 0.5, which is a verdict with no check behind it.
        // Nothing here computes the tendon's service stresses (ECP 203 / ACI 24.5), the ultimate flexure with Aps and fpu
        // (ACI 20.3.2.3), the prestress losses or the shear with the prestress contribution. So it refuses by name and the
        // verdict stays incomplete. Pe is kN per metre of width, as documented on SlabType.PostTensioned.
        val reason = "Post-tensioned slab is not implemented in the ECP engine: no service-stress check, no ultimate flexure with the tendon, no prestress losses and no shear check. Use the SBC page, which computes it per ACI 318 / SBC 304 / البلاطة مسبقة الإجهاد غير مطبقة في محرك ECP: استخدم صفحة SBC"
        return SlabDesignResult(
            requiredReinforcement = 0.0,
            providedReinforcement = 0.0,
            barDiameter = 0.0,
            barSpacing = 0.0,
            minThickness = slab.thickness,
            shearCapacity = 0.0,
            isSafe = false,
            utilizationRatio = 0.0,
            warnings = listOf(reason),
            codeNotes = listOf("ECP post-tensioned slab: NOT ASSESSED, see the warnings for the reason. Pe is kN per metre of width"),
            assessedFailure = false,
            missingInputWarnings = listOf(reason),
            failedCheckReasons = emptyList()
        )
    }

    private fun calculateConcreteVolume(slab: SlabType): Double {
        // A waffle is the one kind whose concrete is not area x a thickness: the topping covers the plan and the ribs
        // stand below it in both directions. SlabTakeOff holds that geometry once, for both codes.
        if (slab is SlabType.Waffle) return SlabTakeOff.waffleVolumeM3(slab)
        if (slab is SlabType.Hordi) {
            // Per metre of width, from the section the page collects: topping (t - blockHeight) plus the rib web
            // fraction blockHeight x ribWidth / ribSpacing. This replaces an invented 10 m width (span * 10.0),
            // which printed 7.50 m3 for a 6 m strip on a page where no width is entered, and the t - blockHeight / 2
            // effective thickness, which had no derivation and read 31% high on a 200/150 section.
            val ribFraction = if (slab.ribSpacing > 0.0) slab.blockHeight * slab.ribWidth / slab.ribSpacing else 0.0
            val equivalentThicknessMm = (slab.totalThickness - slab.blockHeight) + ribFraction
            return slab.span * equivalentThicknessMm / 1000.0
        }
        val area = when (slab) {
            is SlabType.Solid -> slab.shortSpan * slab.longSpan
            is SlabType.OneWay -> slab.span * slab.width
            is SlabType.TwoWay -> slab.shortSpan * slab.longSpan
            is SlabType.Hordi -> throw IllegalStateException("Hordi is returned before this when")
            is SlabType.Waffle -> slab.shortSpan * slab.longSpan
            is SlabType.PostTensioned -> slab.shortSpan * slab.longSpan
            is SlabType.Precast -> slab.length * slab.width
            is SlabType.FlatPlate -> slab.panelLength * slab.panelWidth
            is SlabType.FlatSlab -> slab.panelLength * slab.panelWidth
        }
        // A printed volume is the geometry the page collects. The fallback this replaces was 200 mm for every kind
        // the when did not name, so a 400 mm flat plate printed half its concrete and a 250 mm one 20 per cent low,
        // on the quantities card, for the most ordinary slab type on the page. A flat plate and a post-tensioned
        // slab are plain slabs in plan and depth: area x entered thickness. A precast plank carries its topping.
        // Hordi is returned above, so it is named here only to keep the when exhaustive.
        val thickness = when (slab) {
            is SlabType.Solid -> slab.thickness
            is SlabType.OneWay -> slab.thickness
            is SlabType.TwoWay -> slab.thickness
            is SlabType.Waffle -> throw IllegalStateException("Waffle is returned before this when")
            is SlabType.FlatSlab -> slab.thickness + SlabTakeOff.dropShareThicknessMm(slab)
            is SlabType.FlatPlate -> slab.thickness
            is SlabType.PostTensioned -> slab.thickness
            is SlabType.Precast -> slab.thickness + slab.toppingThickness
            is SlabType.Hordi -> throw IllegalStateException("Hordi is returned before this when")
        }
        return (area * thickness) / 1000.0
    }

    /**
     * Formwork area in m2, from entered geometry only. It reaches the BOQ as a quantity, so a kind whose area cannot be formed
     * from what the page collects returns 0.0 and [formworkNote] says so instead of the row carrying a number.
     */
    private fun calculateFormworkArea(slab: SlabType): Double {
        return when (slab) {
            is SlabType.Solid -> slab.shortSpan * slab.longSpan
            is SlabType.OneWay -> slab.span * slab.width
            is SlabType.TwoWay -> slab.shortSpan * slab.longSpan
            is SlabType.FlatPlate -> slab.panelLength * slab.panelWidth
            is SlabType.FlatSlab -> slab.panelLength * slab.panelWidth
            is SlabType.PostTensioned -> slab.shortSpan * slab.longSpan
            is SlabType.Precast -> slab.length * slab.width
            // Soffit plus the two faces of every rib, from the one function the SBC review and the ACI page call too.
            is SlabType.Waffle -> WaffleFormwork.areaM2(slab.shortSpan, slab.longSpan, slab.ribDepth, slab.ribSpacing)
            is SlabType.Hordi -> slab.span                            // soffit per metre of width
        }
    }

    /** The formwork row's explanation when the area could not be computed, else null. */
    private fun formworkNote(slab: SlabType): String? = when (slab) {
        is SlabType.Hordi -> "Formwork: soffit per metre of width, span x 1 m. Pans and edge forms are not included"
        is SlabType.Waffle -> WaffleFormwork.note(slab.shortSpan, slab.longSpan, slab.ribDepth, slab.ribSpacing)
        else -> null
    }

    /** Result of the drop-edge check plus the note lines it contributes. A refusal carries no result. */
    private data class DropEdgeCheck(
        val result: PunchingShearCheckResult?,
        val refusal: String?,
        val notes: List<String>
    )

    /**
     * The second punching section, at d/2 outside the drop panel (ECP 203-2025 4-2-2-3, the clause the solid-slab page
     * cites for the same section). d there is the slab's own depth, not the drop's, and the loaded perimeter is the
     * drop's plan size. dropPanelSize is a single square value on this page, so it is used in both directions.
     */
    private fun checkPunchingOutsideDrop(slab: SlabType.FlatSlab, fcu: Double, qu: Double, coverMm: Double): DropEdgeCheck {
        val dOut = slab.thickness - coverMm - 10.0
        if (dOut <= 0.0) {
            return DropEdgeCheck(
                result = null,
                refusal = String.format(
                    java.util.Locale.US,
                    "Punching at the drop edge: the slab depth %.0f mm leaves no effective depth (d = %.0f mm), so the section at the drop edge cannot be formed / الثقب عند حد لوحة السقوط: سماكة البلاطة %.0f mm لا تترك عمقاً فعالاً (d = %.0f mm)، فلا يمكن تكوين المقطع",
                    slab.thickness, dOut, slab.thickness, dOut
                ),
                notes = emptyList()
            )
        }
        if (slab.dropPanelSize <= 0.0) {
            return DropEdgeCheck(
                result = null,
                refusal = "Punching at the drop edge: the drop panel's plan size was not entered, so the second critical section (ECP 203 4-2-2-3) cannot be located / الثقب عند حد لوحة السقوط: لم تُدخَل أبعاد لوحة السقوط، فلا يمكن تحديد المقطع الحرج الثاني (ECP 203 4-2-2-3)",
                notes = emptyList()
            )
        }
        val panelAreaM2 = slab.panelLength * slab.panelWidth
        val insideAreaM2 = (slab.dropPanelSize + dOut) * (slab.dropPanelSize + dOut) / 1e6
        if (panelAreaM2 <= insideAreaM2) {
            return DropEdgeCheck(
                result = null,
                refusal = String.format(
                    java.util.Locale.US,
                    "Punching at the drop edge: the entered panel %.2f m2 does not exceed the area inside the drop-edge perimeter %.2f m2 (drop %.0f mm, d = %.0f mm), so no demand can be formed and the check is refused / مساحة البلاطة %.2f م2 لا تتجاوز المساحة داخل محيط حد لوحة السقوط %.2f م2، لذلك لا يمكن تكوين قوة اختراق والفحص مرفوض",
                    panelAreaM2, insideAreaM2, slab.dropPanelSize, dOut, panelAreaM2, insideAreaM2
                ),
                notes = emptyList()
            )
        }
        val vu = qu * (panelAreaM2 - insideAreaM2)                  // kN, panel less the load inside the perimeter
        val bo = 4.0 * (slab.dropPanelSize + dOut)                  // mm, d/2 outside the drop edge
        // Eq 4-46-a/b/c with lambda_s and the 1.70 ceiling, from the shared helper - the same call the column section
        // above makes. The bare 0.316 sqrt(fcu/gc) was the (c) term alone: it carried no ceiling (1.824 against 1.70 at
        // fcu 50) and it skipped the (a) term entirely, which is the one that governs when the loaded area is large
        // against the perimeter, as a drop panel's is. The loaded area at this section is the drop panel, so its side
        // is the drop size; panel position is not an input on this page, so the helper's interior default is used.
        val capacity = ECP2025ConcreteShear.punchingQcup(
            fcu = fcu, d = dOut, b0 = bo,
            sideA = slab.dropPanelSize, sideB = slab.dropPanelSize
        )                                                            // MPa
        val vc = capacity * bo * dOut / 1000.0                      // kN
        val util = if (vc > 0.0) vu / vc else Double.POSITIVE_INFINITY
        val isSafe = vu <= vc
        val notes = mutableListOf<String>()
        notes.add(String.format(
            java.util.Locale.US,
            "Punching at the drop edge (second critical section, ECP 203 4-2-2-3): d = %.0f mm (the slab's own depth, not the drop's), bo = %.0f mm, Vu = %.1f kN, Vc = %.1f kN, U = %.2f -> %s / الثقب عند حد لوحة السقوط (المقطع الحرج الثاني، ECP 203 4-2-2-3): d = %.0f mm (سماكة البلاطة وحدها)، bo = %.0f mm، Vu = %.1f kN، Vc = %.1f kN، U = %.2f",
            dOut, bo, vu, vc, util, if (isSafe) "OK" else "FAIL",
            dOut, bo, vu, vc, util
        ))
        notes.add(String.format(
            java.util.Locale.US,
            "The drop panel is one square value on this page (%.0f mm), so the same plan size is used in both directions / لوحة السقوط هنا قيمة واحدة مربعة (%.0f mm)، وتُستخدم في الاتجاهين",
            slab.dropPanelSize, slab.dropPanelSize
        ))
        // 6-2-5-2-d, second condition: the drop's thickness below the slab is not less than a quarter
        // of the slab thickness. This path never checked it, so a 25 mm drop on a 200 mm slab was accepted without a
        // word. Like the extent, failing it does not make the panel something else - it stops being a drop panel.
        val minProjection = slab.thickness / 4.0
        if (slab.dropPanelThickness < minProjection - 1e-9) {
            notes.add(String.format(
                java.util.Locale.US,
                "The drop projects %.0f mm below the slab, less than the t/4 = %.0f mm that ECP 203 6-2-5-2-d requires, so it is not a drop panel under the code; the section above is checked as entered / بروز السقوط أسفل البلاطة %.0f مم أقل من t/4 = %.0f مم المطلوبة في 6-2-5-2-d، فليس سقوطاً معتمداً حسب الكود؛ والمقطع أعلاه محسوب كما هو مُدخل",
                slab.dropPanelThickness, minProjection, slab.dropPanelThickness, minProjection))
        }
        val minExtent = min(slab.panelLength, slab.panelWidth) * 1000.0 / 3.0
        if (slab.dropPanelSize < minExtent) {
            notes.add(String.format(
                java.util.Locale.US,
                "The drop panel does not meet ECP 203 6-2-5-2-d: its extent %.0f mm is less than L/3 = %.0f mm, so it is not a drop panel under the code; the section above is checked as entered / لوحة السقوط لا تحقق 6-2-5-2-d: الامتداد %.0f mm أقل من L/3 = %.0f mm، فليست لوحة سقوط حسب الكود؛ والمقطع أعلاه محسوب كما هو مُدخل",
                slab.dropPanelSize, minExtent, slab.dropPanelSize, minExtent
            ))
        }
        return DropEdgeCheck(
            result = PunchingShearCheckResult(
                appliedShear = vu,
                shearCapacity = vc,
                utilizationRatio = util,
                isSafe = isSafe,
                criticalPerimeter = bo,
                shearHeadsRequired = false,
                codeReference = "4-2-2-3 (section outside the drop panel)",
                warnings = if (isSafe) emptyList() else listOf(String.format(
                    java.util.Locale.US,
                    "Punching shear FAILED at the drop edge (second critical section, ECP 203 4-2-2-3): %.1f kN > %.1f kN. Enlarge the drop panel or thicken the slab; studs are not provided outside the drop / فشل القص الثاقب عند حد لوحة السقوط (المقطع الحرج الثاني، ECP 203 4-2-2-3): كبّر لوحة السقوط أو زِد سماكة البلاطة؛ لا تُوفَّر مسامير قص خارج لوحة السقوط",
                    vu, vc, vu, vc
                ))
            ),
            refusal = null,
            notes = notes
        )
    }

    private fun checkPunchingShear(
        panelAreaM2: Double,
        columnSideMm: Double,
        thicknessMm: Double,
        fcu: Double,
        qu: Double,
        coverMm: Double
    ): PunchingShearCheckResult {
        // Every value here is entered: the panel from the page, the column from the page, the thickness of the kind.
        val d = thicknessMm - coverMm - 10.0  // effective depth
        // محيط الاختراق عند بعد d/2 من وجه العمود (ECP 203 البند 4-2-2-3)
        val criticalPerimeter = 2.0 * (columnSideMm + columnSideMm) + 4.0 * d  // bo = 2(c1+c2) + 4d
        val criticalAreaM2 = (columnSideMm + d) * (columnSideMm + d) / 1e6     // m², inside the critical perimeter
        val reference = "ECP 203: Section 4-2-2-3 (Punching Shear)"

        // A panel that does not exceed the critical area gives a negative net area, hence a negative demand, and a negative
        // demand would read as a pass. It is refused by name instead: there is no punching check to make on this geometry.
        if (panelAreaM2 <= criticalAreaM2) {
            return PunchingShearCheckResult(
                appliedShear = 0.0,
                shearCapacity = 0.0,
                utilizationRatio = 0.0,
                isSafe = false,
                criticalPerimeter = criticalPerimeter,
                shearHeadsRequired = false,
                codeReference = reference,
                warnings = listOf(
                    String.format(
                        java.util.Locale.US,
                        "Punching: the entered panel %.2f m2 does not exceed the critical area %.2f m2 around a %.0f mm column (d = %.0f mm), so no punching demand can be formed and the check is refused / مساحة البلاطة %.2f م2 لا تتجاوز المساحة الحرجة %.2f م2 حول عمود %.0f مم، لذلك لا يمكن تكوين قوة اختراق والفحص مرفوض",
                        panelAreaM2, criticalAreaM2, columnSideMm, d, panelAreaM2, criticalAreaM2, columnSideMm
                    )
                )
            )
        }

        val netArea = panelAreaM2 - criticalAreaM2          // m²
        val Vu = qu * netArea                               // kN
        val shearStress = (Vu * 1000.0) / (criticalPerimeter * d)  // N/mm² = MPa

        // Punching capacity: the smallest of Eq 4-46-a/b/c with the 1.70 N/mm2 ceiling, from the shared helper the
        // rest of the codebase uses. The bare 0.316 sqrt(fcu/gc) was the (c) term alone and carried no ceiling, which
        // overstates the capacity above fcu about 43 MPa (1.824 MPa against the 1.70 ceiling at fcu 50). Panel
        // position is not an input on this page, so the helper's interior default is used; it enters the (a) term
        // only, which does not govern for a column-sized loaded area.
        val capacity = ECP2025ConcreteShear.punchingQcup(
            fcu = fcu, d = d, b0 = criticalPerimeter,
            sideA = columnSideMm, sideB = columnSideMm
        )  // MPa
        val isSafe = shearStress <= capacity

        return PunchingShearCheckResult(
            appliedShear = Vu,
            shearCapacity = capacity * criticalPerimeter * d / 1000.0,  // kN
            utilizationRatio = shearStress / capacity,
            isSafe = isSafe,
            criticalPerimeter = criticalPerimeter,
            shearHeadsRequired = shearStress > capacity,
            codeReference = reference,
            warnings = if (!isSafe) listOf(String.format("قص الاختراق %.2f MPa > %.2f MPa - زِد السمك أو أضف رأس عمود", shearStress, capacity)) else emptyList()
        )
    }

    private fun analyzeSlabInventory(result: SlabDesignResult, slab: SlabType, inventory: RebarInventory): InventoryAnalysisResult {
        val analyzer = AnalyzeRebarInventory()
        val areaRequired = result.requiredReinforcement
        val span = when (slab) {
            is SlabType.OneWay -> slab.span
            is SlabType.Solid -> slab.shortSpan
            else -> 5.0
        }
        return analyzer.analyze(
            requiredArea = areaRequired,
            requiredLength = span,
            inventory = inventory,
            designCode = DesignCode.ECP,
            elementLength = span
        )
    }

    private fun createReinforcementLayout(result: SlabDesignResult, slab: SlabType): ReinforcementLayout {
        return ReinforcementLayout(
            topBars = BarLayout(result.barDiameter, result.barSpacing, BarDirection.BOTH, 5.0, 50),
            bottomBars = BarLayout(result.barDiameter, result.barSpacing, BarDirection.BOTH, 5.0, 50),
            distributionBars = null,
            additionalBars = emptyList()
        )
    }

    private fun getCodeReference(slab: SlabType): String = when (slab) {
        is SlabType.Solid -> CodeReference.ECP.SLAB_ONE_WAY
        is SlabType.TwoWay -> CodeReference.ECP.SLAB_TWO_WAY
        is SlabType.Hordi -> "ECP 203: Section 6.4 (Hollow Block)"
        is SlabType.PostTensioned -> "ECP 203: Section 9 (Prestressed Concrete)"
        else -> CodeReference.ECP.SLAB_ONE_WAY
    }

    private fun designSolidSlab(slab: SlabType.Solid, fcu: Double, fy: Double, totalLoad: Double, loadCombination: LoadCombination): SlabDesignResult {
        return baseSlab.designOneWaySlab(fcu, fy, slab.thickness, slab.shortSpan * 1000, 
            totalLoad * slab.shortSpan * slab.shortSpan / 8, totalLoad * slab.shortSpan / 2, loadCombination)
    }

    private fun designOneWaySlabType(slab: SlabType.OneWay, fcu: Double, fy: Double, totalLoad: Double, loadCombination: LoadCombination): SlabDesignResult {
        return baseSlab.designOneWaySlab(fcu, fy, slab.thickness, slab.span * 1000,
            totalLoad * slab.span * slab.span / 8, totalLoad * slab.span / 2, loadCombination)
    }

    private fun designTwoWaySlabType(slab: SlabType.TwoWay, fcu: Double, fy: Double, totalLoad: Double, loadCombination: LoadCombination): SlabDesignResult {
        val res = baseSlab.designTwoWaySlab(fcu, fy, slab.thickness, slab.shortSpan * 1000, slab.longSpan * 1000, slab.supportConditions, totalLoad, loadCombination)
        return res.shortDirection
    }

    private fun designFlatPlate(slab: SlabType.FlatPlate, fcu: Double, fy: Double, totalLoad: Double): SlabDesignResult {
        return baseSlab.designOneWaySlab(fcu, fy, slab.thickness, slab.panelLength * 1000, 
            totalLoad * slab.panelLength * slab.panelLength / 10, totalLoad * slab.panelLength / 2, LoadCombination.DEAD_LIVE)
    }

    private fun designFlatSlab(slab: SlabType.FlatSlab, fcu: Double, fy: Double, totalLoad: Double): SlabDesignResult {
        return baseSlab.designOneWaySlab(fcu, fy, slab.thickness, slab.panelLength * 1000,
            totalLoad * slab.panelLength * slab.panelLength / 12, totalLoad * slab.panelLength / 2, LoadCombination.DEAD_LIVE)
    }

    private fun designPrecastSlab(slab: SlabType.Precast, fcu: Double, fy: Double, totalLoad: Double, coverMm: Double): SlabDesignResult {
        val warnings = mutableListOf<Warn>()
        val codeNotes = mutableListOf<String>()

        // تصميم البلاطة المسبقة الصب - ECP 203 البند 8 (العناصر المسبقة الصب)
        // السمك الكلي = سمك البلاطة + سمك التوبينج
        val totalThickness = slab.thickness + slab.toppingThickness
        val effectiveDepth = totalThickness - coverMm - 6.0  // cover + bar/2

        // عزم الانحناء (بسيط: بسيط الدعم أو مستمر)
        // The page's dimensions are in metres and the span direction is an entered fact: the plank spans one dimension and is
        // loaded over the other. Before, the length was always the span and both were divided by 1000, so a 6.0 m x 1.2 m plank
        // was designed as a 0.006 m span loaded over 0.0012 m.
        val span_m = if (slab.spanDirection == PrecastSpanDirection.LENGTH) slab.length else slab.width
        val width_m = if (slab.spanDirection == PrecastSpanDirection.LENGTH) slab.width else slab.length
        val loadPerMeter = totalLoad * width_m  // kN/m

        // عزم للبساطة: M = wL²/8
        val maxMoment = loadPerMeter * span_m * span_m / 8.0  // kN.m
        val Mu_Nmm = maxMoment * 1e6  // N.mm

        // K-method حسب ECP 203
        val b = 1000.0  // mm per meter
        val K = Mu_Nmm / (fcu * b * effectiveDepth * effectiveDepth)
        // Table 4-1: the K ceiling is the Rmax row of the design steel grade divided by gamma_c (Eq 4-4),
        // so it moves with fy instead of standing at the fy 420 row for every grade.
        val K_bal = ECP2025Flexure.kLimit(fy)

        if (K > K_bal) warnOverReinforced(warnings, fy, K, K_bal)

        // ذراع القوة
        val leverArm = effectiveDepth * (0.5 + sqrt(max(0.001, 0.25 - K / 0.893)))
        val fs = fy / 1.15
        val astRequired = Mu_Nmm / (fs * leverArm)

        // الحد الأدنى للتسليح للعناصر المسبقة: 0.15% Ag (ECP 203 جدول 4-8)
        val asMin = 0.0015 * b * totalThickness
        val asFinal = max(astRequired, asMin)

        // اختيار القضبان
        val availableBars = listOf(10.0, 12.0, 14.0, 16.0)
        val barDiameter = availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4.0
            val spacing = area * 1000.0 / asFinal
            spacing <= 200.0 && spacing >= 75.0
        } ?: 12.0

        val barArea = PI * barDiameter * barDiameter / 4.0
        val barSpacing = if (asFinal > 0) {
            (barArea * 1000.0 / asFinal).coerceIn(75.0, 200.0)
        } else 200.0
        val astProvided = barArea * 1000.0 / barSpacing

        // فحص القص - ECP 203-2025 Eq 4-29: qcu = 0.16 sqrt(fcu/gc); slabs and footings resist shear
        // by concrete only. 0.24 is Eq 4-39, the cap on q_sub carried by bent-up bars, not a
        // concrete resistance.
        val qcu = ECP2025ConcreteShear.oneWayQcu(fcu)  // MPa
        val shearCapacity = qcu * b * effectiveDepth / 1000.0  // kN/m
        val Vu = loadPerMeter * span_m / 2.0

        if (Vu > shearCapacity) {
            warn(warnings,
                "قص الخرسانة يتجاوز القدرة - زِد السمك",
                "Concrete shear exceeds the capacity - increase the thickness")
        }

        // فحص طول التماسك للعناصر المسبقة (أهم من البلاطات المصبوبة موقعياً)
        // Bond length from the shared object, which implements ECP 203 Eq 4-66 with Eq 4-67's fbu = 0.30 sqrt(fcu/gc)
        // and the item (ج) minimum. The inline form that stood here, max(12 phi, fs phi / 3.5 sqrt(fcu)), was a second
        // copy with no equation behind it, and it came out 2.7 times shorter than the clause at fcu 30.
        val ldResult = RcDevelopmentLength.ecpTension(fcuMpa = fcu, fyMpa = fy, dbMm = barDiameter)
        val Ld = ldResult.length
        val availableLength = span_m * 1000.0 * 0.8  // 80% من البحر

        codeNotes.add("ECP 203: Precast Slab (Section 8)")
        codeNotes.add(String.format("Total: %.0f + %.0f = %.0f mm", slab.thickness, slab.toppingThickness, totalThickness))
        codeNotes.add(String.format("Mu = %.1f kN.m, K = %.3f", maxMoment, K))
        codeNotes.add(String.format("Ld = %.0f mm (%.0f mm from the formula, minimum %.0f mm), Available = %.0f mm", Ld, ldResult.formulaLength, ldResult.minimum, availableLength))
        codeNotes.add("Ld basis: " + ldResult.basis)
        if (Ld > availableLength) {
            warnFmt(warnings,
                "طول التماسك المطلوب %.0f مم يتجاوز المتاح - استخدم هوك أو تعشيقة",
                "Required bond length %.0f mm exceeds the available length - use a hook or a lap", Ld)
        }

        return SlabDesignResult(
            requiredReinforcement = asFinal,
            providedReinforcement = astProvided,
            barDiameter = barDiameter,
            barSpacing = barSpacing,
            minThickness = totalThickness,
            shearCapacity = shearCapacity,
            isSafe = K <= K_bal && Vu <= shearCapacity,
            utilizationRatio = K / K_bal,
            warnings = warnings.map { it.display },
            warningsEn = warnings.map { it.en },
            codeNotes = codeNotes
        )
    }

    private fun checkSlabShear(slab: SlabType, fcu: Double, totalLoad: Double, loadCombination: LoadCombination, coverMm: Double): ShearCheckResult {
        val span = when (slab) {
            is SlabType.OneWay -> slab.span
            is SlabType.Solid -> slab.shortSpan
            is SlabType.FlatPlate -> slab.panelLength
            is SlabType.FlatSlab -> slab.panelLength
            is SlabType.TwoWay -> slab.shortSpan
            is SlabType.Hordi -> slab.span
            is SlabType.Waffle -> slab.shortSpan
            else -> 5.0
        }
        val thickness = when (slab) {
            is SlabType.OneWay -> slab.thickness
            is SlabType.Solid -> slab.thickness
            is SlabType.FlatPlate -> slab.thickness
            is SlabType.FlatSlab -> slab.thickness
            is SlabType.TwoWay -> slab.thickness
            else -> 200.0
        }
        val d = thickness - coverMm - 6.0  // effective depth (cover + bar/2)
        val Vu = totalLoad * span / 2.0  // kN/m (القوة القصية التصميمية)
        // ECP 203-2025 Eq 4-29: qcu = 0.16 × √(fcu/γc) MPa. Slabs and footings resist shear by
        // concrete only. 0.24 is Eq 4-39, the cap on q_sub carried by bent-up bars, not a
        // concrete resistance.
        val qcu = ECP2025ConcreteShear.oneWayQcu(fcu)  // MPa
        val capacity = qcu * 1000.0 * d / 1000.0  // kN/m
        return ShearCheckResult(
            appliedShear = Vu,
            shearCapacity = capacity,
            isSafe = Vu <= capacity,
            utilizationRatio = Vu / capacity.coerceAtLeast(0.1),
            warnings = if (Vu > capacity) listOf(String.format("قص الخرسانة %.2f kN/m يتجاوز القدرة %.2f kN/m", Vu, capacity)) else emptyList()
        )
    }

    /** [check] is null when the optional calculation did not run; [notes] then say why, in the notes list. */
    private data class Deflection(val check: DeflectionCheckResult?, val notes: List<String> = emptyList())

    private fun checkSlabDeflection(
        slab: SlabType,
        fcu: Double,
        fy: Double,
        deadLoad: Double,
        liveLoad: Double,
        flexure: SlabDesignResult,
        declarations: EcpStripServiceability.Declarations?,
        coverMm: Double
    ): Deflection {
        // Optional, and switched off: nothing is reported for a member the page could compute. A member the page
        // has no model for still says so, because that absence is a fact about the page and not a choice the user
        // made by turning the switch off.
        if (declarations == null) {
            return if (slab is SlabType.OneWay && slab.endCondition == EdgeCondition.SIMPLY_SUPPORTED) Deflection(null)
            else Deflection(null, listOf(DEFLECTION_NO_MODEL_EN + slab.displayName + ".", DEFLECTION_NO_MODEL_AR))
        }
        val missing = declarations.missing()
        if (missing.isNotEmpty()) {
            return Deflection(
                null,
                listOf(DEFLECTION_NEEDS_INPUTS_EN + missing.joinToString(", ") + ".", DEFLECTION_NEEDS_INPUTS_AR)
            )
        }
        // A simply supported one-way strip is the member shape this engine can compute a deflection for from the
        // ECP text: cracked section, Eq 4-70 to 4-73, live deflection by Eq 4-77, limits 4-78 and 4-79, incremental
        // 4-80.
        if (slab is SlabType.OneWay && slab.endCondition == EdgeCondition.SIMPLY_SUPPORTED) {
            return checkOneWayStripDeflection(slab, fcu, fy, deadLoad, liveLoad, flexure, declarations, coverMm)
        }
        // Everything else has no sourced model on this page, so it reports no number rather than an estimate.
        return Deflection(null, listOf(DEFLECTION_NO_MODEL_EN + slab.displayName + ".", DEFLECTION_NO_MODEL_AR))
    }

    /**
     * The simply supported one-way strip, ECP 203-2025 Eqs 4-70 to 4-80, on a 1 m wide strip.
     *
     * The old estimate this replaces took a fixed 5 kN/m2 live load, a fixed steel ratio of 0.005, half the gross
     * inertia as the cracked inertia and a fixed (1 + 2.0) long-term multiplier. None of those four came from the
     * design or from the code, so the number it produced could not be defended. Every value here comes from the
     * entered loads, the steel the flexure design chose, or a declaration the user made; when a declaration is
     * missing the check refuses and names it.
     */
    private fun checkOneWayStripDeflection(
        slab: SlabType.OneWay,
        fcu: Double,
        fy: Double,
        deadLoad: Double,
        liveLoad: Double,
        flexure: SlabDesignResult,
        declarations: EcpStripServiceability.Declarations,
        coverMm: Double
    ): Deflection {
        val spanMm = slab.span * 1000.0 // the page's span is axis to axis, in metres

        // Nothing here is a number the user could have typed: each is a fact about the section the design produced,
        // so the check reports nothing and the note says which fact is missing.
        fun notRun(reason: String) = Deflection(null, listOf(reason))

        // providedReinforcement is the steel ECPSlab.designSlabStrip actually provides (astProvided from the bar
        // spacing it selects), not the required area: the deflection follows the steel that is there.
        if (flexure.providedReinforcement <= 0.0 || flexure.barDiameter <= 0.0) {
            return notRun(DEFLECTION_NO_SECTION_EN)
        }
        // The cover and the bar are the ones the flexure design used, so the deflection section is the section that
        // was designed rather than a second one.
        val effectiveDepth = slab.thickness - coverMm - flexure.barDiameter / 2.0
        if (effectiveDepth <= 0.0) return notRun(DEFLECTION_BAR_DOES_NOT_FIT_EN)

        val input = EcpStripServiceability.Input(
            analysisSpanMm = spanMm,
            widthMm = 1000.0,
            thicknessMm = slab.thickness,
            effectiveDepthMm = effectiveDepth,
            tensionSteelMm2 = flexure.providedReinforcement,
            compressionSteelMm2 = requireNotNull(declarations.compressionSteelMm2),
            compressionSteelDepthMm = declarations.compressionSteelDepthMm,
            elasticModulusMpa = 4400.0 * sqrt(fcu), // ECP 203 4-1-1-1
            steelModulusMpa = 200000.0,
            fcuMpa = fcu,
            fyMpa = fy,
            deadLoadKpa = deadLoad,
            liveLoadKpa = liveLoad,
            sustainedLiveFraction = requireNotNull(declarations.sustainedLiveFraction),
            horizon = requireNotNull(declarations.horizon),
            attachedElements = requireNotNull(declarations.attachedElements),
            finishesInstalledAt = declarations.finishesInstalledAt
        )
        val r = try {
            EcpStripServiceability.calculate(input)
        } catch (e: IllegalArgumentException) {
            return notRun(DEFLECTION_DECLARED_SECTION_INVALID_EN + (e.message ?: ""))
        }

        val parts = mutableListOf("total ${fmt(r.totalMm)} mm vs L/250 = ${fmt(r.totalLimitMm)} mm")
        r.liveLimitMm?.let { parts.add("live ${fmt(r.liveOnlyMm)} mm vs L/360 = ${fmt(it)} mm") }
        r.incrementalMm?.let { parts.add("incremental ${fmt(it)} mm vs ${fmt(r.incrementalLimitMm ?: 0.0)} mm") }
        return Deflection(
            DeflectionCheckResult(
                immediateDeflection = r.totalImmediate.deflectionMm,
                longTermDeflection = r.totalMm,
                calculatedDeflection = r.totalMm,
                allowableDeflection = r.totalLimitMm,
                ratio = if (r.totalLimitMm > 0.0) r.totalMm / r.totalLimitMm else 0.0,
                isSafe = r.passes,
                message = "ECP 203 Eqs 4-70 to 4-80 on a 1 m strip: " + parts.joinToString("; ") +
                    "; alpha = ${fmt(r.alpha, 3)}, As = ${fmt(flexure.providedReinforcement, 0)} mm2/m, d = ${fmt(effectiveDepth, 0)} mm",
                recommendation = if (r.passes) "" else "Increase the thickness or the designed steel, or change the declared duration or attached elements"
            )
        )
    }

    private fun fmt(v: Double, decimals: Int = 1): String = String.format(java.util.Locale.US, "%.${decimals}f", v)

    private fun calculatePostTension(slab: SlabType.PostTensioned, fcu: Double, fy: Double): PostTensionCalculations {
        // ECP 203 5-4-3 gives a formula for every loss, and every one of them needs an input this page does not
        // collect: 5-4-3-2-3-b fixes k by duct type, 5-4-3-2-3-c fixes mu and needs the tendon profile for the
        // cumulative angle, 5-4-3-2-1 needs the anchorage slip, 5-4-3-2-2 the modulus at transfer, 5-4-3-3-3 the
        // relaxation class, 5-4-3-3-1 and 5-4-3-3-2 the transfer age. The tendon length is not entered either, only
        // the two spans.
        //
        // This block used to answer with percentages and with 0.05 rad of curvature on every tendon: at 7.5 m it
        // reported 9.97 percent of friction where 5-4-3-2-3-b, for a straight tendon at the normal-case k, gives
        // 2.44 percent, and the curvature it added was a profile nobody entered. So the losses are reported as not
        // computed and the reason names what the page has to ask for.
        val Pj = slab.prestressForce  // kN, entered on the page

        val notComputed = "ECP 5-4-3 losses are not computed on this page. 5-4-3-2-3-b needs the duct type for k " +
            "and 5-4-3-2-3-c the tendon profile for the cumulative angle, 5-4-3-2-1 the anchorage slip, " +
            "5-4-3-2-2 the modulus at transfer, 5-4-3-3-3 the relaxation class, 5-4-3-3-1 and 5-4-3-3-2 the " +
            "transfer age, and the tendon length is not entered either."

        // At transfer the force is the jacking force the page enters, so this stress needs no loss figure.
        val A = 1000.0 * slab.thickness  // mm2 per metre width
        val stressAtTransfer =
            (Pj * 1000.0 / A) + (Pj * 1000.0 * slab.eccentricity / (A * slab.thickness / 6.0))  // MPa

        return PostTensionCalculations(
            prestressForce = 0.0,
            losses = PrestressLosses(notComputedReason = notComputed),
            equivalentLoad = 0.0,
            camber = 0.0,
            stressAtTransfer = stressAtTransfer,
            stressAtService = 0.0,
            isSafe = false,
            notComputedReason = notComputed
        )
    }
}

// Deflection notes. The check is optional, so a member it did not run for carries one of these in the notes list
// instead of a number: what the calculation needs, in the words the form uses, and no verdict either way.
private const val DEFLECTION_NEEDS_INPUTS_EN =
    "Deflection was not computed: the ECP 203 strip calculation needs "
private const val DEFLECTION_NEEDS_INPUTS_AR =
    "لم يُحسب الترخيم: حساب الشريط وفق ECP 203 يحتاج بيانات الخدمة الناقصة المذكورة أعلاه."
private const val DEFLECTION_NO_MODEL_EN =
    "Deflection is not computed for "
private const val DEFLECTION_NO_MODEL_AR =
    "الترخيم غير محسوب لهذا العنصر في هذه الصفحة: البند 3-4-1-1 يعطي الطريقة (تحليل مرن بعزم قصور فعال Ie من " +
        "المعادلة 4-70) والبند 3-4-1-2 يعطي الحدود مع أخذ L هو البحر القصير، لكن الكود لا يعطي معاملاً جاهزاً لهذا " +
        "العنصر، وهذه الصفحة لا تنفذ تحليل بلاطة أو إطار."
private const val DEFLECTION_NO_SECTION_EN =
    "Deflection was not computed: the flexure design produced no tension steel to run the cracked-section calculation on."
private const val DEFLECTION_BAR_DOES_NOT_FIT_EN =
    "Deflection was not computed: the designed bar does not fit the entered thickness."
private const val DEFLECTION_DECLARED_SECTION_INVALID_EN =
    "Deflection was not computed: the declared section is not valid. "
