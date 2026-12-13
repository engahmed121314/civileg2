package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.SteelMemberResult

import com.civileg.app.domain.calculations.utils.CalculatorEngine.*

/**
 * Utility class to validate the consistency and correctness of engineering calculations.
 * Ensures that the reported "isSafe" status matches the actual numerical results.
 *
 * Every finding is a [Warn] pair, not a bare string: the same finding is shown on the page and printed in the
 * report, the page is Arabic and the report is English, and a string cannot be both. A finding composed as a
 * String has already lost one of the two by the time it is stored.
 *
 * These are the app's own consistency checks, not code checks: "marked safe but Mu > Mn" is not a clause. A
 * finding that does restate a code limit names that limit in its own text; nothing here borrows a clause
 * number to look authoritative. See [com.civileg.app.domain.calculations.ValidationNotes].
 */
object CalculationValidator {

    data class ValidationReport(
        val isConsistent: Boolean,
        val errors: List<Warn>,
        val warnings: List<Warn>,
        /** false when no validator exists for the result: the report then says so and [isConsistent] is false. */
        val validated: Boolean = true
    ) {
        /** The English sides, for a PDF or DXF that is English-only. */
        val errorsEn: List<String> get() = errors.map { it.en }
        val warningsEn: List<String> get() = warnings.map { it.en }
    }

    private fun n2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
    private fun n1(v: Double) = String.format(java.util.Locale.US, "%.1f", v)
    private fun n0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)

    /**
     * Validates a Beam calculation result with high precision.
     */
    fun validateBeam(result: BeamResult): ValidationReport {
        val errors = mutableListOf<Warn>()
        val warnings = mutableListOf<Warn>()

        // 1. Capacity vs Demand Logic
        if (result.appliedMoment > result.momentCapacity + 0.05) {
            if (result.isSafe) warn(errors,
                "تعارض: العتبة مُعلَّمة آمنة لكن عزم التشغيل ${n2(result.appliedMoment)} أكبر من مقاومة العزم ${n2(result.momentCapacity)}",
                "Inconsistency: beam marked safe but the applied moment ${n2(result.appliedMoment)} exceeds the moment capacity ${n2(result.momentCapacity)}")
        }

        // 2. Deflection logic for professional aesthetics
        if (result.deflection > result.allowableDeflection + 0.01) {
            if (result.isSafe) warn(errors,
                "تعارض: الترخيم ${n2(result.deflection)} يتجاوز الحد المسموح ${n2(result.allowableDeflection)} والعنصر مُعلَّم آمن",
                "Inconsistency: deflection ${n2(result.deflection)} exceeds the allowable ${n2(result.allowableDeflection)} but the element is marked safe")
        }

        // 3. Reinforcement Limits (General)
        // [BeamResult.steelRatio] is the ratio itself, As/(b d), not a percentage: a 0.74 percent beam carries 0.0074.
        // The two sentences below talk in percentages, so the value is converted once and both the comparison and the
        // printed number use that scale. Read as a ratio against a percentage threshold, every ordinary beam came out
        // "very low", and the number printed beside it was the ratio with a percent sign on it, wrong by 100.
        val rhoPct = result.steelRatio * 100.0
        if (rhoPct < 0.1) warn(warnings,
            "نسبة حديد التسليح منخفضة جدًا (${n2(rhoPct)}%). تحقق من تحقيق الحد الأدنى لحديد الانكماش.",
            "Steel ratio is very low (${n2(rhoPct)}%). Ensure the minimum shrinkage reinforcement is met.")
        if (rhoPct > 4.0) warn(warnings,
            "نسبة حديد التسليح عالية (${n2(rhoPct)}%). قد يحدث تكدس أثناء الصب.",
            "Steel ratio is high (${n2(rhoPct)}%). Congestion may occur during casting.")
        
        return ValidationReport(errors.isEmpty(), errors, warnings)
    }

    /**
     * Validates a Column calculation result with code-specific rules.
     */
    fun validateColumn(result: ColumnResult): ValidationReport {
        val errors = mutableListOf<Warn>()
        val warnings = mutableListOf<Warn>()

        // 1. Axial Capacity Consistency
        if (result.appliedAxial > result.axialCapacity + 1.0) {
            if (result.isSafe) warn(errors,
                "تعارض: العمود مُعلَّم آمن لكن الحمل المحوري ${n2(result.appliedAxial)} أكبر من مقاومة الحمل المحوري ${n2(result.axialCapacity)}",
                "Inconsistency: column marked safe but the applied axial load ${n2(result.appliedAxial)} exceeds the axial capacity ${n2(result.axialCapacity)}")
        }

        // 2. Reinforcement Ratio Audit
        val rho = result.reinforcementRatio
        val minRho = if (result.code == DesignCode.ECP) 0.8 else 1.0
        if (rho < minRho - 0.01) {
            if (result.code == DesignCode.SBC) warn(warnings,
                "نسبة حديد التسليح ($rho%) أقل من الحد الأدنى (1%) في SBC 304-CR-2018 10.6.1.1",
                "Reinforcement ratio ($rho%) is below the 1% minimum in SBC 304-CR-2018 10.6.1.1",
                basis = "SBC 304-CR-2018 10.6.1.1")
            else warn(warnings,
                "نسبة حديد التسليح ($rho%) أقل من الحد الأدنى الذي يطبّقه التطبيق ($minRho%)",
                "Reinforcement ratio ($rho%) is below the minimum this app applies ($minRho%)")
        }
        if (rho > 8.0) {
            if (result.code == DesignCode.SBC) warn(errors,
                "نسبة حديد التسليح ($rho%) تتجاوز الحد الأقصى (8%) في SBC 304-CR-2018 10.6.1.1",
                "Reinforcement ratio ($rho%) exceeds the 8% maximum in SBC 304-CR-2018 10.6.1.1",
                basis = "SBC 304-CR-2018 10.6.1.1")
            else warn(errors,
                "نسبة حديد التسليح ($rho%) تتجاوز الحد الأقصى الذي يطبّقه التطبيق (8%)",
                "Reinforcement ratio ($rho%) exceeds the maximum this app applies (8%)")
        }

        return ValidationReport(errors.isEmpty(), errors, warnings)
    }

    /**
     * Validates a Slab calculation result.
     */
    fun validateSlab(result: SlabResult): ValidationReport {
        val errors = mutableListOf<Warn>()
        val warnings = mutableListOf<Warn>()
        
        if (result.thickness < result.minThickness - 0.1) {
             if (result.isSafe) warn(errors,
                 "تعارض: البلاطة مُعلَّمة آمنة لكن سماكتها ${n1(result.thickness)} mm أقل من الحد الأدنى ${n1(result.minThickness)} mm",
                 "Inconsistency: slab marked safe but its thickness ${n1(result.thickness)} mm is below the minimum ${n1(result.minThickness)} mm")
        }

        if (result.type == SlabType.FLAT && !result.punchingSafe) {
            if (result.isSafe) warn(errors,
                "تعارض: البلاطة المسطحة مُعلَّمة آمنة لكن فحص القص الثاقب راسب",
                "Inconsistency: flat slab marked safe but its punching-shear check failed")
        }

        // Logic check: Reinforcement spacing
        if (result.reinforcementMain.spacing > 250.0) {
            warn(warnings,
                "تباعد حديد التسليح الرئيسي ${n0(result.reinforcementMain.spacing)} mm يتجاوز الحد الموصى به لضبط الشروخ (200-250 mm)",
                "Main reinforcement spacing ${n0(result.reinforcementMain.spacing)} mm exceeds the recommended limit for crack control (200-250 mm)")
        }

        return ValidationReport(errors.isEmpty(), errors, warnings)
    }

    /**
     * Validates a Staircase calculation result with focus on geometry and reinforcement.
     */
    fun validateStair(result: StairResult): ValidationReport {
        val errors = mutableListOf<Warn>()
        val warnings = mutableListOf<Warn>()

        // 1. Geometry checks
        if (result.riser <= 0 || result.tread <= 0) {
            warn(errors,
                "خطأ: يجب أن تكون قيمة القائمة والنائمة موجبة.",
                "Error: the riser and the tread must both be positive values.")
        } else {
            // 2*R + G = 600-640mm rule
            val sum = 2 * result.riser + result.tread
            if (sum < 550 || sum > 700) {
                warn(warnings,
                    "تنبيه: 2R+G = ${n0(sum)} mm خارج النطاق المريح المعتاد (550-700 mm).",
                    "2R+G = ${n0(sum)} mm is outside the usual comfortable range (550-700 mm).")
            }
        }

        // 2. Thickness reasonableness
        if (result.thickness < 100.0) {
            warn(warnings,
                "تنبيه: سماكة بلاطة السلم (${n0(result.thickness)} mm) قليلة جدًا. المعتاد ألا تقل عن 120-150 mm.",
                "Stair slab thickness (${n0(result.thickness)} mm) is very thin. 120-150 mm is the usual minimum.")
        }

        // 3. Non-zero concrete volume
        if (result.concreteVolume <= 0) {
            if (result.isSafe) warn(errors,
                "خطأ: حجم الخرسانة صفر أو سالب والعنصر مُعلَّم آمن.",
                "Error: the concrete volume is zero or negative but the element is marked safe.")
        }

        // 4. Utilization check
        if (result.utilizationRatio > 0.95 && result.isSafe) {
            warn(warnings,
                "تنبيه: تصميم السلم عند استغلال 95% أو أكثر. فكّر في زيادة السماكة.",
                "The stair design is at 95% utilization or more. Consider increasing the thickness.")
        }

        return ValidationReport(errors.isEmpty(), errors, warnings)
    }

    /**
     * Validates a Tank (Water Structure) calculation result.
     */
    fun validateTank(result: TankResult): ValidationReport {
        val errors = mutableListOf<Warn>()
        val warnings = mutableListOf<Warn>()

        // 1. Positive dimensions
        if (result.length <= 0) warn(errors, "خطأ: يجب أن يكون طول الخزان موجبًا.", "Error: the tank length must be positive.")
        if (result.width <= 0) warn(errors, "خطأ: يجب أن يكون عرض الخزان موجبًا.", "Error: the tank width must be positive.")
        if (result.height <= 0) warn(errors, "خطأ: يجب أن يكون ارتفاع الخزان موجبًا.", "Error: the tank height must be positive.")

        // 2. Reasonable wall/base thickness ratio
        if (result.wallThickness > 0 && result.baseThickness > 0) {
            val ratio = result.wallThickness / result.baseThickness
            if (ratio > 2.0) {
                warn(warnings,
                    "تنبيه: نسبة سماكة الجدار إلى سماكة القاعدة (${n2(ratio)}) عالية جدًا. فكّر في زيادة سماكة القاعدة.",
                    "The wall-to-base thickness ratio (${n2(ratio)}) is very high. Consider increasing the base thickness.")
            }
            if (ratio < 0.3) {
                warn(warnings,
                    "تنبيه: نسبة سماكة الجدار إلى سماكة القاعدة (${n2(ratio)}) منخفضة جدًا. راجع افتراضات التصميم.",
                    "The wall-to-base thickness ratio (${n2(ratio)}) is very low. Verify the design assumptions.")
            }
        }

        // 3. Non-zero concrete volume
        if (result.concreteVolume <= 0) {
            if (result.isSafe) warn(errors,
                "خطأ: حجم الخرسانة صفر أو سالب والخزان مُعلَّم آمن.",
                "Error: the concrete volume is zero or negative but the tank is marked safe.")
        }

        // 4. Reinforcement ratio within 0.1%-4%
        val wallReinfArea = result.wallReinforcement.area // mm² per meter
        val wallSection = result.wallThickness * 1000.0 // mm² per meter (b=1000mm)
        if (wallSection > 0) {
            val rho = (wallReinfArea / wallSection) * 100.0
            if (rho < 0.1) warn(warnings,
                "تنبيه: نسبة حديد الجدار (${n2(rho)}%) أقل من 0.1%. تحقق من الحد الأدنى لحديد الانكماش والحرارة.",
                "Wall reinforcement ratio (${n2(rho)}%) is below 0.1%. Ensure the minimum shrinkage and temperature reinforcement.")
            if (rho > 4.0) warn(warnings,
                "تنبيه: نسبة حديد الجدار (${n2(rho)}%) تتجاوز 4%. خطر تكدس.",
                "Wall reinforcement ratio (${n2(rho)}%) exceeds 4%. Congestion risk.")
        }

        // 5. Water-tightness: minimum wall thickness
        if (result.wallThickness < 200.0) {
            warn(warnings,
                "تنبيه: سماكة الجدار (${n0(result.wallThickness)} mm) أقل من 200 mm الموصى بها لضمان الإحكام المائي.",
                "Wall thickness (${n0(result.wallThickness)} mm) is below the 200 mm usually recommended for water-tightness.")
        }

        // 6. Check structural weight vs uplift for underground tanks
        if (result.type == TankType.UNDERGROUND) {
            val upliftCheck = result.suggestions.find { it.contains("Uplift") }
            if (upliftCheck != null && upliftCheck.contains("Unsafe")) {
                warn(errors,
                    "خطأ: الخزان الأرضي يرسب في فحص الطفو. يلزم وزن إضافي أو تثبيت ميكانيكي.",
                    "Error: the underground tank fails the uplift check. More weight or mechanical anchors are needed.")
            }
        }

        // 7. High utilization audit
        if (result.utilizationRatio > 0.95 && result.isSafe) {
            warn(warnings,
                "تنبيه: المقطع عند 95% من سعته أو أكثر. فكّر في زيادة السماكة لضبط الشروخ في المنشآت المائية.",
                "The section is at 95% of its capacity or more. Consider increasing the thickness for better crack control in water structures.")
        }

        return ValidationReport(errors.isEmpty(), errors, warnings)
    }

    /**
     * Validates a Retaining Wall calculation result with focus on soil-structure interaction.
     */
    fun validateRetainingWall(result: RetainingWallResult): ValidationReport {
        val errors = mutableListOf<Warn>()
        val warnings = mutableListOf<Warn>()

        // 1. Positive dimensions
        if (result.height <= 0) warn(errors, "خطأ: يجب أن يكون ارتفاع الجدار موجبًا.", "Error: the wall height must be positive.")
        if (result.stemThickness <= 0) warn(errors, "خطأ: يجب أن تكون سماكة الساق موجبة.", "Error: the stem thickness must be positive.")
        if (result.baseWidth <= 0) warn(errors, "خطأ: يجب أن يكون عرض القاعدة موجبًا.", "Error: the base width must be positive.")

        // 2. Base width >= stem thickness
        if (result.baseWidth > 0 && result.stemThickness > 0 && result.baseWidth < result.stemThickness) {
            warn(errors,
                "خطأ: عرض القاعدة (${n0(result.baseWidth)} mm) أقل من سماكة الساق (${n0(result.stemThickness)} mm).",
                "Error: the base width (${n0(result.baseWidth)} mm) is less than the stem thickness (${n0(result.stemThickness)} mm).")
        }

        // 3. Overturning stability (FS > 1.5)
        if (result.factorOfSafetyOverturning < 1.5) {
            if (result.isSafe) warn(errors,
                "خطأ: الجدار يرسب في فحص الانقلاب (FS=${n2(result.factorOfSafetyOverturning)} < 1.5).",
                "Error: the wall fails the overturning check (FS=${n2(result.factorOfSafetyOverturning)} < 1.5).")
        }

        // 4. Sliding stability (FS > 1.5)
        if (result.factorOfSafetySliding < 1.5) {
            if (result.isSafe) warn(errors,
                "خطأ: الجدار يرسب في فحص الانزلاق (FS=${n2(result.factorOfSafetySliding)} < 1.5).",
                "Error: the wall fails the sliding check (FS=${n2(result.factorOfSafetySliding)} < 1.5).")
        }

        // 5. Bearing pressure within allowable
        if (result.bearingFS < 2.5) {
            warn(warnings,
                "تنبيه: معامل أمان التحمل (${n2(result.bearingFS)}) أقل من النطاق المعتاد 2.5-3.0.",
                "The bearing safety factor (${n2(result.bearingFS)}) is below the usual 2.5-3.0 range.")
        }
        if (result.maxBearingPressure > 0 && result.bearingFS > 0) {
            val allowablePressure = result.maxBearingPressure * result.bearingFS
            // If bearingFS is the actual factor, maxBearingPressure * bearingFS should be the soil capacity
            // The check is indirect via bearingFS, but we also verify no negative (tension) bearing
            if (result.minBearingPressure < 0) {
                warn(errors,
                    "خطأ: ضغط تحمل سالب (انفصال مقدمة القاعدة). قد يكون عرض القاعدة غير كافٍ.",
                    "Error: negative bearing pressure (toe lift-off). The base width may be insufficient.")
            }
        }

        // 6. Geometrical consistency
        if (result.baseWidth < result.height * 0.4) {
            warn(warnings,
                "تنبيه: عرض القاعدة ضيق جدًا بالنسبة لارتفاع الجدار (< 0.4H).",
                "The base width is very narrow compared with the wall height (< 0.4H).")
        }

        return ValidationReport(errors.isEmpty(), errors, warnings)
    }

    /**
     * Inspects if Dead Load is reasonably accounted for based on member dimensions.
     * Addressing "تفقد الميت" logic with higher precision.
     */
    fun inspectDeadLoadConsistency(memberType: String, dimensions: Map<String, Double>, reportedDL: Double): ValidationReport {
        val warnings = mutableListOf<Warn>()
        
        // The thickness the slab self-weight was taken at, so the warning can print it.
        var slabThicknessMm = 0.0
        val selfWeight = when(memberType) {
            "BEAM" -> {
                val b = dimensions["width"] ?: 250.0
                val h = dimensions["depth"] ?: 600.0
                (b/1000.0) * (h/1000.0) * 25.0 // kN/m
            }
            "COLUMN" -> {
                val b = dimensions["width"] ?: 300.0
                val d = dimensions["depth"] ?: 300.0
                val h = dimensions["height"] ?: 3.0
                (b/1000.0) * (d/1000.0) * h * 25.0 // kN
            }
            "SLAB" -> {
                slabThicknessMm = dimensions["thickness"] ?: 150.0
                (slabThicknessMm/1000.0) * 25.0 // kN/m2
            }
            else -> 0.0
        }

        // Logic check: if reported DL is significantly lower than self-weight
        if (reportedDL > 0 && reportedDL < selfWeight * 0.95) {
            // A slab warning has to carry the comparison, not a caution: the design runs on the dead
            // load as entered, so the engineer checks the entered value against the slab's own weight.
            when (memberType) {
                "SLAB" -> warn(warnings,
                    "الحمل الميت المُدخل ${n2(reportedDL)} kN/m2 أقل من وزن البلاطة نفسها ${n2(selfWeight)} kN/m2 " +
                        "(${n0(slabThicknessMm)} mm × 25 kN/m3). التصميم يستخدم الحمل الميت كما أُدخل، فأضف وزن البلاطة " +
                        "الذاتي إليه إلا إذا كان المُدخل يتضمنه بالفعل.",
                    "Dead load entered ${n2(reportedDL)} kN/m2 is below this slab's own weight ${n2(selfWeight)} kN/m2 " +
                        "(${n0(slabThicknessMm)} mm x 25 kN/m3). The design uses the dead load as entered, so add the " +
                        "self-weight to it unless the input already includes it.")
                "BEAM" -> warn(warnings,
                    "الحمل الميت المُدخل (${n2(reportedDL)}) أقل من الوزن الذاتي المحسوب (${n2(selfWeight)}). " +
                        "يجب أن يتضمن المُدخل الوزن الذاتي أو يتولاه المحرك.",
                    "Input dead load (${n2(reportedDL)}) is less than the calculated self-weight (${n2(selfWeight)}). " +
                        "The self-weight should be included in the input or handled by the engine.")
                // A footing gets no comparison at all: the value the page passes is the footing's service axial
                // load, not a dead load on a member, and there is no footing definition for this check. Saying so
                // is the honest answer; the column wording that used to fall through here compared a footing's
                // load against a 3 m column's own weight, which is neither the right member nor the right quantity.
                "FOOTING" -> warn(warnings,
                    "لا يُقارن الحمل الميت بوزن الأساس الذاتي هنا: القيمة المُدخلة حمولة خدمة محورية للأساس وليست " +
                        "حملًا ميتًا على عنصر، وليس لهذا الفحص تعريف للأساس. لم يُجرَ هذا الفحص.",
                    "The dead load is not compared with the footing's own weight here: the entered value is the " +
                        "footing's service axial load, not a dead load on a member, and this check has no definition " +
                        "for a footing. This check did not run.")
                else -> warn(warnings,
                    "الحمل الميت المحوري المُدخل (${n2(reportedDL)}) أقل من الوزن الذاتي التقديري للعمود " +
                        "(${n2(selfWeight)}). راجع مسار الأحمال.",
                    "Input axial dead load (${n2(reportedDL)}) is less than the estimated column self-weight " +
                        "(${n2(selfWeight)}). Check the load path.")
            }
        }

        // A warning is not an inconsistency: the result does not contradict itself just because a load deserves a
        // second look. This used to answer warnings.isEmpty(), which made every warned result "inconsistent" the
        // moment a reader existed for it.
        return ValidationReport(true, emptyList(), warnings)
    }

    /** A steel member has no consistency check of its own: the engine's checks are the ones that ran, and it says so. */
    private fun steelNotValidated() = ValidationReport(false, emptyList(), listOf(Warn(
        "لم يُجرَ فحص اتساق داخلي لعضو الصلب: فحوص المحرك هي الوحيدة التي جرت.",
        "No internal consistency check ran for this steel member: the engine's own checks are the only ones that ran."
    )), validated = false)

    /**
     * Validates a pile design result: the result's own numbers against each other, not the design again.
     *
     * Every rule here reads what the result already reports. Nothing re-derives capacity, punching or bar selection -
     * those are the engine's checks and a second copy of them would disagree eventually. What this catches is a result
     * that contradicts itself: a verdict that does not follow its own checks, a utilization lower than the component it
     * summarizes, a settlement printed where none was computed, quantities presented as designed when they are a ratio.
     *
     * Two of the rules the row asked for could not be written as stated, because the field they need is not on the
     * result: the pile spacing is not carried (the sheet parses it from the pattern), so the cap-holds-the-piles rule
     * checks the cap against the pile diameter rather than against the outermost spacing; and the drawing's pile count
     * is compared with the group analysis's count, not with a parsed pattern.
     */
    fun validatePile(result: com.civileg.app.domain.PileDesignResult): ValidationReport {
        val errors = mutableListOf<Warn>()
        val warnings = mutableListOf<Warn>()
        val capacity = result.capacityResult
        val group = result.groupResult
        val settlement = result.settlementResult
        val cap = result.capResult

        // 1. The verdict against its own checks.
        val computedFailures = buildList {
            if (capacity.utilizationRatio > 1.0 + 1e-9) add("capacity" to capacity.utilizationRatio)
            if (group.maxPileUtilization > 1.0 + 1e-9) add("group" to group.maxPileUtilization)
            if (settlement.computed && !settlement.isOk) add("settlement" to settlement.totalSettlement)
            if (!cap.punchingShearOk) add("cap punching" to cap.punchingShearStress)
            if (!cap.beamShearOk) add("cap beam shear" to cap.beamShearStress)
        }
        if (result.isSafe && computedFailures.isNotEmpty()) {
            warn(errors,
                "تعارض: النتيجة معلّمة آمنة بينما فحص ${computedFailures.joinToString("، ") { it.first }} لم يتحقق",
                "Inconsistency: the result is marked safe while the ${computedFailures.joinToString(", ") { it.first }} check did not pass")
        }
        if (!result.isSafe && computedFailures.isEmpty()) {
            warn(warnings,
                "النتيجة غير معلّمة آمنة ولا فحص محسوب فاشل: سبب عدم الأمان غير مذكور في الأرقام",
                "The result is not marked safe and no computed check fails: the numbers do not say why")
        }

        // 2. The utilization is the governing ratio, not a smaller one.
        val ratios = buildList {
            add(capacity.utilizationRatio)
            add(group.maxPileUtilization)
            if (result.lateralLoad > 0.0) add(result.lateralUtilizationRatio)
            if (settlement.computed && settlement.allowableSettlement > 0.0) add(settlement.totalSettlement / settlement.allowableSettlement)
        }
        val governing = ratios.maxOrNull() ?: 0.0
        if (result.utilizationRatio < governing - 1e-6) {
            warn(errors,
                "تعارض: نسبة الاستغلال المعروضة ${n2(result.utilizationRatio)} أقل من أعلى نسبة في مكوّناتها ${n2(governing)}",
                "Inconsistency: the utilization shown ${n2(result.utilizationRatio)} is below the largest of its components ${n2(governing)}")
        }

        // 3. Settlement honesty: a number where none was computed, or none where one was.
        if (!settlement.computed && settlement.totalSettlement > 0.0) {
            warn(errors,
                "تعارض: الهبوط غير محسوب ومع ذلك تُعرض قيمة ${n2(settlement.totalSettlement)} مم",
                "Inconsistency: settlement was not computed yet a value of ${n2(settlement.totalSettlement)} mm is reported")
        }
        if (settlement.computed && settlement.totalSettlement == 0.0) {
            warn(warnings,
                "الهبوط محسوب وقيمته صفر: تحقّق من معامل تربة مُدخل",
                "Settlement is marked computed and its value is zero: check that a soil modulus was entered")
        }

        // 4. A lateral load with no lateral capacity is a check that did not run, not a pass.
        if (result.lateralLoad > 0.0 && result.lateralCapacity <= 0.0) {
            warn(warnings,
                "الحمل الأفقي ${n2(result.lateralLoad)} كيلونيوتن بلا سعة أفقية محسوبة: الفحص لم يجرِ، وليس ناجحًا",
                "Lateral load ${n2(result.lateralLoad)} kN with no computed lateral capacity: the check did not run, and this is not a pass")
        }

        // 5. A negative drag load is not a load.
        if (result.negativeSkinFriction < 0.0) {
            warn(errors,
                "تعارض: الاحتكاك السالب ${n2(result.negativeSkinFriction)} كيلونيوتن بقيمة سالبة",
                "Inconsistency: the negative skin friction is ${n2(result.negativeSkinFriction)} kN, a negative load")
        }

        // 6. The cap holds its pile layout: the outermost pile centres plus one diameter must fit inside it, on both
        // axes. The columns of the pattern run along the cap length and its rows along the cap width, which is the way
        // the sheet lays them out. A cap that cannot hold its layout gets built, and nothing else on the card shows it.
        val grid = Regex("^\\s*(\\d+)\\s*[xX×]\\s*(\\d+)\\s*$").find(result.pilePattern)?.let {
            it.groupValues[1].toInt() to it.groupValues[2].toInt()
        }
        if (result.pileSpacingMm > 0.0 && grid != null) {
            val (cols, rows) = grid
            val needLength = result.pileSpacingMm * (cols - 1).coerceAtLeast(0) + result.pileDiameterMm
            val needWidth = result.pileSpacingMm * (rows - 1).coerceAtLeast(0) + result.pileDiameterMm
            if (cap.capLength + 1e-6 < needLength || cap.capWidth + 1e-6 < needWidth) {
                warn(errors,
                    "تعارض: غطاء ${n0(cap.capLength)}×${n0(cap.capWidth)} مم لا يستوعب توزيع ${result.pilePattern} على مسافة ${n0(result.pileSpacingMm)} مم: المطلوب ${n0(needLength)}×${n0(needWidth)} مم",
                    "Inconsistency: a ${n0(cap.capLength)}x${n0(cap.capWidth)} mm cap does not hold the ${result.pilePattern} layout at ${n0(result.pileSpacingMm)} mm spacing: ${n0(needLength)}x${n0(needWidth)} mm is needed")
            }
        } else {
            // No spacing or no pattern on the record: the diameter test still holds the pile inside the cap, and the
            // report says plainly that the layout check did not run rather than leaving it looking passed.
            val minCap = result.pileDiameterMm * 2.0
            if (cap.capWidth < minCap || cap.capLength < minCap) {
                warn(errors,
                    "تعارض: غطاء ${n0(cap.capLength)}×${n0(cap.capWidth)} مم لا يستوعب خازوق قطر ${n0(result.pileDiameterMm)} مم مع حافة",
                    "Inconsistency: a ${n0(cap.capLength)}x${n0(cap.capWidth)} mm cap cannot hold a ${n0(result.pileDiameterMm)} mm pile with an edge")
            }
            warn(warnings,
                "فحص استيعاب الغطاء لتوزيع الخوازيق لم يجرِ: المسافة أو التوزيع غير مسجّل في النتيجة",
                "The cap-holds-the-pile-layout check did not run: the spacing or the pattern is not recorded on the result")
        }

        // 7. The group against the single pile.
        if (result.numberOfPiles > 0 && group.groupCapacity > capacity.allowableCapacity * result.numberOfPiles + 1e-6) {
            warn(errors,
                "تعارض: سعة المجموعة ${n2(group.groupCapacity)} أكبر من ${result.numberOfPiles} × سعة الخازوق ${n2(capacity.allowableCapacity)}",
                "Inconsistency: group capacity ${n2(group.groupCapacity)} exceeds ${result.numberOfPiles} x the single-pile allowable ${n2(capacity.allowableCapacity)}")
        }
        if (group.efficiency <= 0.0 || group.efficiency > 1.0 + 1e-9) {
            warn(errors,
                "تعارض: كفاءة المجموعة ${n2(group.efficiency)} خارج المدى (٠ إلى ١]",
                "Inconsistency: the group efficiency ${n2(group.efficiency)} is outside (0, 1]")
        }

        // 8. The punching verdict against its own stresses.
        if (cap.punchingShearCapacity > 0.0) {
            val stressOk = cap.punchingShearStress <= cap.punchingShearCapacity + 1e-9
            if (stressOk != cap.punchingShearOk) {
                warn(errors,
                    "تعارض: حكم اختراق الغطاء ${if (cap.punchingShearOk) "ناجح" else "فاشل"} والإجهاد ${n2(cap.punchingShearStress)} مقابل المقاومة ${n2(cap.punchingShearCapacity)} ميجاباسكال يقول غير ذلك",
                    "Inconsistency: the cap punching verdict is ${if (cap.punchingShearOk) "passing" else "failing"} while its stress ${n2(cap.punchingShearStress)} against the capacity ${n2(cap.punchingShearCapacity)} MPa says otherwise")
            }
        }

        // 9. Quantities presented as designed when they are a ratio estimate.
        if (!result.steelIsDesigned) {
            warn(warnings,
                "كميات الحديد تقدير بنسبة وليست من تسليح مصمَّم: لا تُقرأ كجدول تسليح",
                "The steel quantities are a ratio estimate, not designed reinforcement: they are not a bar schedule")
        } else if (cap.steelWeight <= 0.0) {
            warn(errors,
                "تعارض: الحديد معلَّم كمصمَّم ووزن حديد الغطاء صفر",
                "Inconsistency: the steel is marked as designed while the cap steel weight is zero")
        }

        // 10. The piles the group analysed against the piles the result reports.
        if (group.numberOfPiles != result.numberOfPiles) {
            warn(errors,
                "تعارض: النتيجة لعدد ${result.numberOfPiles} خازوق وتحليل المجموعة لعدد ${group.numberOfPiles}",
                "Inconsistency: the result is for ${result.numberOfPiles} piles and the group analysis is for ${group.numberOfPiles}")
        }

        // 11. Every warning carries its kind, so the card can fold on it.
        if (result.warningKinds.isNotEmpty() && result.warningKinds.size != result.warnings.size) {
            warn(warnings,
                "عدد أنواع التحذيرات ${result.warningKinds.size} لا يساوي عدد التحذيرات ${result.warnings.size}: بعضها بلا نوع",
                "The number of warning kinds ${result.warningKinds.size} does not match the number of warnings ${result.warnings.size}: some carry no kind")
        }

        return ValidationReport(
            isConsistent = errors.isEmpty(),
            errors = errors,
            warnings = warnings
        )
    }

    private fun notValidated(type: String) =
        ValidationReport(false, emptyList(), listOf(Warn("Not validated: no validator exists for $type", "Not validated: no validator exists for $type")), validated = false)

    /**
     * General result validation (dispatches to specific types)
     */
    fun validate(result: Any): ValidationReport {
        return when (result) {
            is BeamResult -> validateBeam(result)
            is ColumnResult -> validateColumn(result)
            is SlabResult -> validateSlab(result)
            is StairResult -> validateStair(result)
            is TankResult -> validateTank(result)
            is RetainingWallResult -> validateRetainingWall(result)
            is com.civileg.app.domain.PileDesignResult -> validatePile(result)
            // A member the code does not cover has nothing to check: the report says why it is not valid, in the reason's own words.
            // The refusal is the Arabic original and its English twin is the first of the result's own pairs, which the
            // engine writes index-parallel. Passing the refusal in both slots would print Arabic in an English PDF.
            is SteelMemberResult -> result.refusal?.let { refusal ->
                ValidationReport(false, listOf(Warn(refusal, result.warningsEn.firstOrNull() ?: refusal)), emptyList())
            } ?: steelNotValidated()
            // No consistency check exists for a footing result. It is unvalidated, not inconsistent, and the report
            // says so in the page's own words rather than naming a Kotlin class to an engineer.
            is FootingResult -> ValidationReport(false, emptyList(), listOf(Warn(
                "لم يُجرَ فحص اتساق داخلي لنتيجة الأساس: فحوص المحرك هي الوحيدة التي جرت.",
                "No internal consistency check ran for this footing result: the engine's own checks are the only ones that ran."
            )), validated = false)
            // Everything else has no validator. It is not valid: it is unvalidated, and the report says which type.
            else -> notValidated(result::class.java.simpleName ?: "unknown result type")
        }
    }
}
