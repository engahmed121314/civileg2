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

enum class BeamSectionType(val displayName: String) {
    RECTANGULAR("Rectangular"),
    T_SECTION("T-Section"),
    L_SECTION("L-Section"),
    CIRCULAR("Circular"),
    COMPOSITE("Composite Steel-Concrete"),
    DEEP_BEAM("Deep Beam")  // ECP 203 §4-2-1-4 / ACI 318 §9.9 / SBC 304 §9.9
}

/**
 * The doubly reinforced design one section produces, shared by the three code engines.
 *
 * The ECP, ACI and SBC engines each used to declare a class of this name in their own package, field for
 * field identical. One definition here is what lets the page hold one typed seam over them; the engines
 * keep their own typealias so their code reads unchanged.
 */
@Parcelize
data class DoublyReinforcedBeamResult(
    val mu: Double,                        // Applied ultimate moment (kN.m)
    val muMaxSingle: Double,               // Max moment for singly reinforced (kN.m)
    val needsCompressionSteel: Boolean,
    val k: Double,                         // Design factor K = Mu / (fcu * b * d^2)
    val kBal: Double,                      // Balanced K
    val r: Double,                         // R = Mu / (fcu/gamma_c * b * d^2)
    val rBal: Double,                      // Balanced R
    val asRequired: Double,                // Total tension steel area (cm^2)
    val asCompression: Double,             // Compression steel area (cm^2)
    val asTensionFromConcrete: Double,     // Tension steel balanced with concrete (cm^2)
    val asTensionFromCompression: Double,  // Additional tension steel for compression steel (cm^2)
    val asMin: Double,                     // Minimum steel area (cm^2)
    val asMax: Double,                     // Maximum steel area (cm^2)
    val tensionBars: String,               // e.g. "5\u03A620"
    val compressionBars: String,           // e.g. "3\u03A616"
    val tensionBarCount: Int,
    val tensionBarDia: Int,
    val compressionBarCount: Int,
    val compressionBarDia: Int,
    val d: Double,                         // effective depth (mm)
    val dPrime: Double,                    // depth to compression steel (mm)
    val na: Double,                        // Neutral axis depth (mm)
    val isSafe: Boolean,
    val utilizationRatio: Double,
    val warnings: List<String>
) : Parcelable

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
