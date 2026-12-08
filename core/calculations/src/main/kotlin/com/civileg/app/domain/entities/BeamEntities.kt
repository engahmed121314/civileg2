package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import kotlin.math.*

/**
 * جميع أنواع الكمرات المدعومة
 */
sealed class BeamType(val displayName: String, val codeReference: String) {
    
    /**
     * كمرة بسيطة Simply Supported
     */
    data class SimplySupported(
        val span: Double  // m
    ) : BeamType("Simply Supported Beam", "ECP 203-4.2 / ACI 318-8.3")
    
    /**
     * كمرة ثابتة Fixed
     */
    data class Fixed(
        val span: Double
    ) : BeamType("Fixed Beam", "ECP 203-4.2 / ACI 318-8.3")
    
    /**
     * كمرة مستمرة Continuous
     */
    data class Continuous(
        val spans: List<Double>,  // m - طول كل بحر
        val supportConditions: List<EndCondition>  // ظروف التثبيت عند كل دعامة
    ) : BeamType("Continuous Beam", "ECP 203-4.2 / ACI 318-8.3")
    
    /**
     * كمرة كابولي Cantilever
     */
    data class Cantilever(
        val length: Double  // m
    ) : BeamType("Cantilever Beam", "ECP 203-4.2 / ACI 318-8.3")
    
    /**
     * كمرة على 4 نقاط (Fixed-Hinged-Roller)
     */
    data class MultiSupport(
        val totalLength: Double,
        val supportPositions: List<Double>,  // m - موقع كل دعامة من البداية
        val supportTypes: List<EndCondition>  // نوع كل دعامة
    ) : BeamType("Multi-Support Beam", "ACI 318-8.3 / Structural Analysis")
    
    /**
     * كمرة متغيرة المقطع Haunched
     */
    data class Haunched(
        val span: Double,
        val depthAtSupport: Double,  // mm
        val depthAtMidspan: Double   // mm
    ) : BeamType("Haunched Beam", "ACI 318-8.3 / Special Section")
    
    /**
     * كمرة Vierendeel (بدون أقطار)
     */
    data class Vierendeel(
        val span: Double,
        val panelWidth: Double,
        val depth: Double
    ) : BeamType("Vierendeel Beam", "AISC 360 / Special Section")
    
    fun getMaxMoment(totalLoad: Double): Double = when (this) {
        is SimplySupported -> totalLoad * span * span / 8
        is Fixed -> totalLoad * span * span / 12
        is Cantilever -> totalLoad * length * length / 2
        is Continuous -> totalLoad * (spans.maxOrNull() ?: 1.0).pow(2) / 10
        is MultiSupport -> totalLoad * totalLength * totalLength / 10
        is Haunched -> totalLoad * span * span / 10
        is Vierendeel -> totalLoad * span * span / 8
    }
    
    fun getMaxShear(totalLoad: Double): Double = when (this) {
        is SimplySupported -> totalLoad * span / 2
        is Fixed -> totalLoad * span / 2
        is Cantilever -> totalLoad * length
        is Continuous -> (spans.maxOrNull() ?: 1.0) * totalLoad * 0.6
        is MultiSupport -> totalLoad * totalLength * 0.6
        is Haunched -> totalLoad * span / 2
        is Vierendeel -> totalLoad * span / 2
    }
}

/**
 * نتيجة تصميم متقدمة للكمرات
 */
data class AdvancedBeamResult(
    val beamType: BeamType,
    val sectionType: BeamSectionType,
    val flexureResult: ReinforcementResult,
    val shearResult: ShearReinforcementResult,
    val deflectionCheck: DeflectionCheckResult,
    val momentDiagram: List<Pair<Double, Double>>,  // (position, moment)
    val shearDiagram: List<Pair<Double, Double>>,   // (position, shear)
    val inventoryAnalysis: InventoryAnalysisResult?,
    val crackWidthCheck: CrackWidthCheckResult?,
    val developmentLengthCheck: DevelopmentLengthCheckResult?,
    val warnings: List<String>,
    val codeNotes: List<String>
)

/**
 * The page's verdict, in one place so the card and any sheet cannot disagree about it.
 *
 * Crack width is a check like any other. A design whose crack width was computed and exceeded the
 * limit must not read as passing checks, and a design whose crack width was never computed - no bar
 * layout, or a path that does not do the check - must not read as passing either. The verdict used
 * to be flexure and shear and deflection only, so a beam could print passing checks with a crack
 * width four times the limit in the card beside it.
 */
val AdvancedBeamResult.passesAllChecks: Boolean
    get() = flexureResult.isSafe && shearResult.isSafe && deflectionCheck.isSafe &&
        crackWidthCheck?.isSafe == true

/** True when the crack width check did not run, so [passesAllChecks] cannot be a pass. */
val AdvancedBeamResult.crackCheckIncomplete: Boolean
    get() = crackWidthCheck == null

enum class BeamSectionType(val displayName: String) {
    RECTANGULAR("Rectangular"),
    T_SECTION("T-Section"),
    L_SECTION("L-Section"),
    CIRCULAR("Circular"),
    COMPOSITE("Composite Steel-Concrete"),
    DEEP_BEAM("Deep Beam")  // ECP 203 §4-2-1-4 / ACI 318 §9.9 / SBC 304 §9.9
}

/**
 * نتيجة تصميم الكمرة المضاعفة التسليح (Doubly-Reinforced Beam)
 * يُستخدم عندما يكون المقطع صغيراً للعزم المطلوب بالتسليح الأحادي فقط
 */
@Parcelize
data class DoublyReinforcedResult(
    val needsCompressionSteel: Boolean,
    val balancedMoment: Double,       // kN.m - العزم المتوازن الذي يتحمله المقطع الأحادي
    val excessMoment: Double,         // kN.m - العزم الزائد الذي يتحمله الحديد الضاغط
    val tensionSteelArea: Double,     // mm² - مساحة حديد الشد الكلية (As)
    val compressionSteelArea: Double, // mm² - مساحة حديد الضغط (As')
    val tensionBars: String,          // e.g. "5Ø20"
    val compressionBars: String,      // e.g. "3Ø16"
    val leverArm: Double,             // mm - ذراع العزم
    val neutralAxisDepth: Double,     // mm - عمق المحور المحايد
    val isSafe: Boolean,
    val utilizationRatio: Double,
    val codeNotes: String
) : Parcelable
