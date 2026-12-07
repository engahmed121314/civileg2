package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.warnEn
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
        val rho = result.steelRatio
        if (rho < 0.1) warn(warnings,
            "نسبة حديد التسليح منخفضة جدًا ($rho%). تحقق من تحقيق الحد الأدنى لحديد الانكماش.",
            "Steel ratio is very low ($rho%). Ensure the minimum shrinkage reinforcement is met.")
        if (rho > 4.0) warn(warnings,
            "نسبة حديد التسليح عالية ($rho%). قد يحدث تكدس أثناء الصب.",
            "Steel ratio is high ($rho%). Congestion may occur during casting.")
        
        // 4. Professional Audit: Utilization > 90%
        if (result.utilizationRatio > 0.90 && result.isSafe) {
            warn(warnings,
                "التصميم عالي الكفاءة (90%+). تحقق من تفاوتات التنفيذ بالموقع.",
                "The design is highly efficient (90%+). Verify site execution tolerances.")
        }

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
            warn(warnings,
                "نسبة حديد التسليح ($rho%) أقل من الحد الأدنى الذي يطبّقه التطبيق ($minRho%)",
                "Reinforcement ratio ($rho%) is below the minimum this app applies ($minRho%)")
        }
        if (rho > 8.0) {
            warn(errors,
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
            warnEn(errors, "CRITICAL: Riser and tread must be positive values.")
        } else {
            // 2*R + G = 600-640mm rule
            val sum = 2 * result.riser + result.tread
            if (sum < 550 || sum > 700) {
                warnEn(warnings, "Logic Warning: 2R+G = ${String.format(java.util.Locale.US, "%.0f", sum)}mm is outside the typical comfort range (550-700mm).")
            }
        }

        // 2. Thickness reasonableness
        if (result.thickness < 100.0) {
            warnEn(warnings, "Logic Warning: Stair slab thickness (${result.thickness}mm) is very thin. Minimum 120-150mm recommended.")
        }

        // 3. Non-zero concrete volume
        if (result.concreteVolume <= 0) {
            if (result.isSafe) warnEn(errors, "CRITICAL: Concrete volume is zero or negative but element marked SAFE.")
        }

        // 4. Utilization check
        if (result.utilizationRatio > 0.95 && result.isSafe) {
            warnEn(warnings, "Warning: Stair design is at 95%+ utilization. Consider increasing thickness.")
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
        if (result.length <= 0) warnEn(errors, "CRITICAL: Tank length must be positive.")
        if (result.width <= 0) warnEn(errors, "CRITICAL: Tank width must be positive.")
        if (result.height <= 0) warnEn(errors, "CRITICAL: Tank height must be positive.")

        // 2. Reasonable wall/base thickness ratio
        if (result.wallThickness > 0 && result.baseThickness > 0) {
            val ratio = result.wallThickness / result.baseThickness
            if (ratio > 2.0) {
                warnEn(warnings, "Logic Warning: Wall-to-base thickness ratio ($ratio) is very high. Consider increasing base thickness.")
            }
            if (ratio < 0.3) {
                warnEn(warnings, "Logic Warning: Wall-to-base thickness ratio ($ratio) is very low. Verify design assumptions.")
            }
        }

        // 3. Non-zero concrete volume
        if (result.concreteVolume <= 0) {
            if (result.isSafe) warnEn(errors, "CRITICAL: Concrete volume is zero or negative but tank is marked SAFE.")
        }

        // 4. Reinforcement ratio within 0.1%-4%
        val wallReinfArea = result.wallReinforcement.area // mm² per meter
        val wallSection = result.wallThickness * 1000.0 // mm² per meter (b=1000mm)
        if (wallSection > 0) {
            val rho = (wallReinfArea / wallSection) * 100.0
            if (rho < 0.1) warnEn(warnings, "Logic Warning: Wall reinforcement ratio (${String.format(java.util.Locale.US, "%.2f", rho)}%) is below 0.1%. Ensure minimum shrinkage/temp reinforcement.")
            if (rho > 4.0) warnEn(warnings, "Logic Warning: Wall reinforcement ratio (${String.format(java.util.Locale.US, "%.2f", rho)}%) exceeds 4%. Congestion risk.")
        }

        // 5. Water-tightness: minimum wall thickness
        if (result.wallThickness < 200.0) {
            warnEn(warnings, "Logic Warning: Wall thickness (${result.wallThickness}mm) is less than recommended 200mm for water-tightness.")
        }

        // 6. Check structural weight vs uplift for underground tanks
        if (result.type == TankType.UNDERGROUND) {
            val upliftCheck = result.suggestions.find { it.contains("Uplift") }
            if (upliftCheck != null && upliftCheck.contains("Unsafe")) {
                warnEn(errors, "CRITICAL: Underground tank fails uplift check. Needs more weight or mechanical anchors.")
            }
        }

        // 7. High utilization audit
        if (result.utilizationRatio > 0.95 && result.isSafe) {
            warnEn(warnings, "Warning: Section is at 95%+ capacity. Consider increasing thickness for better crack control in water structures.")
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
        if (result.height <= 0) warnEn(errors, "CRITICAL: Wall height must be positive.")
        if (result.stemThickness <= 0) warnEn(errors, "CRITICAL: Stem thickness must be positive.")
        if (result.baseWidth <= 0) warnEn(errors, "CRITICAL: Base width must be positive.")

        // 2. Base width >= stem thickness
        if (result.baseWidth > 0 && result.stemThickness > 0 && result.baseWidth < result.stemThickness) {
            warnEn(errors, "CRITICAL: Base width (${result.baseWidth}mm) is less than stem thickness (${result.stemThickness}mm).")
        }

        // 3. Overturning stability (FS > 1.5)
        if (result.factorOfSafetyOverturning < 1.5) {
            if (result.isSafe) warnEn(errors, "CRITICAL: Wall fails overturning check (FS=${String.format(java.util.Locale.US, "%.2f", result.factorOfSafetyOverturning)} < 1.5)")
        }

        // 4. Sliding stability (FS > 1.5)
        if (result.factorOfSafetySliding < 1.5) {
            if (result.isSafe) warnEn(errors, "CRITICAL: Wall fails sliding check (FS=${String.format(java.util.Locale.US, "%.2f", result.factorOfSafetySliding)} < 1.5)")
        }

        // 5. Bearing pressure within allowable
        if (result.bearingFS < 2.5) {
            warnEn(warnings, "Logic: Bearing safety factor (${String.format(java.util.Locale.US, "%.2f", result.bearingFS)}) is below standard 2.5-3.0 range.")
        }
        if (result.maxBearingPressure > 0 && result.bearingFS > 0) {
            val allowablePressure = result.maxBearingPressure * result.bearingFS
            // If bearingFS is the actual factor, maxBearingPressure * bearingFS should be the soil capacity
            // The check is indirect via bearingFS, but we also verify no negative (tension) bearing
            if (result.minBearingPressure < 0) {
                warnEn(errors, "CRITICAL: Negative bearing pressure detected (toe lift-off). Base width may be insufficient.")
            }
        }

        // 6. Geometrical consistency
        if (result.baseWidth < result.height * 0.4) {
            warnEn(warnings, "Logic: Base width is very narrow compared to wall height (< 0.4H).")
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
            // A member the code does not cover has nothing to check: the report says why it is not valid, in the reason's own words.
            is SteelMemberResult -> result.refusal?.let { ValidationReport(false, listOf(Warn(it, it)), emptyList()) }
                ?: notValidated("SteelMemberResult")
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
