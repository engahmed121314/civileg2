package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.RawValue
import com.civileg.app.R
import com.civileg.app.utils.LocaleHelper
import kotlin.math.*

// ============================================================================
// Frame Geometry Entities
// ============================================================================

/**
 * عقدة في الهيكل الإنشائي (Node/Joint)
 * @param id معرف العقدة (فريد)
 * @param x الإحداثي الأفقي (متر)
 * @param y الإحداثي الرأسي (متر)
 * @param support نوع الارتكاز (إن وجد)
 */
@Parcelize
data class FrameNode(
    val id: Int,
    val x: Double,
    val y: Double,
    val support: SupportType = SupportType.Free
) : Parcelable

/**
 * أنواع الارتكازات
 */
@Parcelize
enum class SupportType(val displayNameAr: String, val displayNameEn: String) : Parcelable {
    Free("حر", "Free"),
    Pin("مفصلي", "Pin/Fixed Hinge"),
    Roller("بكرة", "Roller"),
    Fixed("تثبيت كامل", "Fixed"),
    VerticalRoller("بكرة رأسية", "Vertical Roller");

    /** Locale-aware display name */
    val displayName: String get() = if (LocaleHelper.isArabic()) displayNameAr else displayNameEn

    fun isRestrained(dx: Boolean, dy: Boolean, rz: Boolean): Boolean = when (this) {
        Free -> false
        Pin -> (dx && dy && !rz)
        Roller -> (!dx && dy && !rz)
        Fixed -> (dx && dy && rz)
        VerticalRoller -> (dx && !dy && !rz)
    }

    val restrainedDOFs: List<Int>
        get() = when (this) {
            Free -> emptyList()
            Pin -> listOf(0, 1)       // dx, dy
            Roller -> listOf(1)        // dy only
            Fixed -> listOf(0, 1, 2)   // dx, dy, rotation
            VerticalRoller -> listOf(0) // dx only
        }
}

/**
 * عضو في الهيكل الإنشائي (Member/Element)
 * @param id معرف العضو
 * @param nodeI معرف العقدة البداية
 * @param nodeJ معرف العقدة النهاية
 * @param sectionType نوع المادة (خرسانة/حديد)
 * @param memberType نوع العضو (عمود/كمرة/عنصر مائل)
 * @param sectionProps خصائص المقطع (حسب نوع المادة)
 * @param name اسم اختياري للعضو
 */
@Parcelize
data class FrameMember(
    val id: Int,
    val nodeI: Int,
    val nodeJ: Int,
    val materialType: FrameMaterialType = FrameMaterialType.Concrete,
    val memberType: FrameMemberType = FrameMemberType.Beam,
    val concreteSection: @RawValue ConcreteSectionProps? = null,
    val steelSectionName: String? = null,
    val name: String = "",
    val releaseI: Boolean = false,
    val releaseJ: Boolean = false,
    /**
     * The effective buckling length of this member in the direction perpendicular to the frame, in mm. A plane analysis
     * cannot produce it - its end-stiffness ratios belong to the plane - so it is an input. Blank means the second
     * direction is not evaluated, and a column with an unevaluated direction carries no verdict.
     */
    val outOfPlaneHeMm: Double? = null
) : Parcelable {
    /** طول العضو (يُحسب من الإحداثيات) */
    fun getLength(nodes: List<FrameNode>): Double {
        val ni = nodes.find { it.id == nodeI } ?: return 0.0
        val nj = nodes.find { it.id == nodeJ } ?: return 0.0
        val dx = nj.x - ni.x
        val dy = nj.y - ni.y
        return sqrt(dx * dx + dy * dy)
    }

    /** جيب زاوية الميل مع الأفقي (sin θ) */
    fun getSinTheta(nodes: List<FrameNode>): Double {
        val ni = nodes.find { it.id == nodeI } ?: return 0.0
        val nj = nodes.find { it.id == nodeJ } ?: return 0.0
        val dx = nj.x - ni.x
        val dy = nj.y - ni.y
        val L = sqrt(dx * dx + dy * dy)
        return if (L > 1e-12) dy / L else 0.0
    }

    /** جيب تمام زاوية الميل مع الأفقي (cos θ) */
    fun getCosTheta(nodes: List<FrameNode>): Double {
        val ni = nodes.find { it.id == nodeI } ?: return 1.0
        val nj = nodes.find { it.id == nodeJ } ?: return 1.0
        val dx = nj.x - ni.x
        val dy = nj.y - ni.y
        val L = sqrt(dx * dx + dy * dy)
        return if (L > 1e-12) dx / L else 1.0
    }
}

/**
 * بعد (Dimension) على الرسم - يُظهر المسافة بين نقطتين
 * @param id معرف البعد
 * @param point1Id معرف النقطة الأولى (عقدة أو نقطة مخصصة)
 * @param point2Id معرف النقطة الثانية
 * @param offsetDistance مسافة خط البعد عن الخط المستقيم (متر) - موجب يعني جانبًا واحدًا
 * @param dimensionType نوع البعد (محاذٍ للعضو، أفقي، رأسي)
 * @param textOverride نص مخصص (اختياري) - إذا فارغ يُحسب تلقائيًا
 */
@Parcelize
data class Dimension(
    val id: Int,
    val point1Id: Int,
    val point2Id: Int,
    val offsetDistance: Double = 0.5, // متر
    val dimensionType: DimensionType = DimensionType.Aligned,
    val textOverride: String = ""
) : Parcelable {

    /** نص البعد للعرض */
    fun getDisplayText(nodes: List<FrameNode>): String {
        if (textOverride.isNotBlank()) return textOverride
        val p1 = nodes.find { it.id == point1Id }
        val p2 = nodes.find { it.id == point2Id }
        if (p1 == null || p2 == null) return "?"
        val dx = p2.x - p1.x
        val dy = p2.y - p1.y
        val length = sqrt(dx * dx + dy * dy)
        return String.format(java.util.Locale.ROOT, "%.2f m", length)
    }
}

@Parcelize
enum class DimensionType(val displayNameAr: String, val displayNameEn: String) : Parcelable {
    Aligned("محاذٍ", "Aligned"),
    Horizontal("أفقي", "Horizontal"),
    Vertical("رأسي", "Vertical");

    /** Locale-aware display name */
    val displayName: String get() = if (LocaleHelper.isArabic()) displayNameAr else displayNameEn
}

@Parcelize
enum class FrameMaterialType(val displayNameAr: String, val displayNameEn: String) : Parcelable {
    Concrete("خرسانة", "Concrete"),
    Steel("حديد", "Steel");

    /** Locale-aware display name */
    val displayName: String get() = if (LocaleHelper.isArabic()) displayNameAr else displayNameEn
}

/**
 * The member names this app writes itself, in both languages.
 *
 * A name matching one of these is not the engineer's. The frame templates wrote their own names into
 * [FrameMember.name] in whichever language the page was in, so a project saved under the Arabic page carries the
 * Arabic words and a project saved under the English page carries the English ones - and an English sheet printed
 * the Arabic ones for a frame the app had created. Matching both languages is the migration: no saved project has to
 * be rewritten, and an old project draws and prints exactly as a new one does.
 */
val FRAME_GENERATED_MEMBER_NAMES: List<Regex> = listOf(
    // The single-bay template.
    Regex("^عمود أيسر$"), Regex("^عمود أيمن$"), Regex("^كمر سقف$"),
    Regex("^Left column$"), Regex("^Right column$"), Regex("^Roof beam$"),
    // The multi-storey template, whose names carry the axis and the storey.
    Regex("^عمود \\d+ طابق \\d+$"), Regex("^كمر \\d+ طابق \\d+$"),
    Regex("^Column \\d+, storey \\d+$"), Regex("^Beam \\d+, storey \\d+$")
)

/**
 * The engineer's own name for this member, or empty when the field holds nothing of theirs.
 *
 * Anchored to the exact shapes this app wrote, so a name that merely starts like one of them is still the
 * engineer's - "Left column at grid B" is a typed name and comes back whole.
 */
fun FrameMember.typedName(): String {
    val typed = name.trim()
    if (typed.isEmpty()) return ""
    return if (FRAME_GENERATED_MEMBER_NAMES.any { it.matches(typed) }) "" else typed
}

@Parcelize
enum class FrameMemberType(private val displayNameArRes: Int, val displayNameEn: String) : Parcelable {
    Beam(R.string.frame_member_type_beam, "Beam"),
    Column(R.string.frame_member_type_column, "Column"),
    Brace(R.string.frame_member_type_brace, "Brace");

    /** Arabic display name, resolved from string resources; English name if the app context is not yet available. */
    val displayNameAr: String
        get() = LocaleHelper.getAppContext()?.getString(displayNameArRes) ?: displayNameEn

    /** Locale-aware display name */
    val displayName: String get() = if (LocaleHelper.isArabic()) displayNameAr else displayNameEn
}

/**
 * خصائص المقطع الخرساني
 */
@Parcelize
data class ConcreteSectionProps(
    val width: Double,         // mm - عرض المقطع (b)
    val depth: Double,         // mm - عمق المقطع (h)
    val fcu: Double = 25.0,    // MPa - مقاومة الضغط للخرسانة
    val fy: Double = 400.0,    // MPa - مقاومة التسليح
    val cover: Double = 50.0   // mm - غطاء الخرسانة
) : Parcelable {
    val effectiveDepth: Double get() = depth - cover - 10.0 // تقريباً (خصم الغطاء + نصف قطر السيخ)
    val area: Double get() = width * depth                    // mm²
    val inertia: Double get() = width * depth.pow(3) / 12.0   // mm⁴ (عزم القصور الذاتي)
}

// ============================================================================
// Load Entities
// ============================================================================

/**
 * حمولة على عقدة
 */
@Parcelize
data class NodalLoad(
    val nodeId: Int,
    val fx: Double = 0.0,      // kN - قوة أفقية
    val fy: Double = 0.0,      // kN - قوة رأسية (موجب لأعلى)
    val mz: Double = 0.0,      // kN.m - عزم دوران
    val loadCase: String = "DL" // DL, LL, WL
) : Parcelable

/**
 * حمولة على عضو
 */
@Parcelize
data class MemberLoad(
    val memberId: Int,
    val loadType: MemberLoadType = MemberLoadType.UDL,
    val value: Double = 0.0,     // kN/m أو kN حسب النوع
    val position: Double = 0.0,  // موقع الحمولة من بداية العضو (متر) — ولنوع Trapezoidal: طول الارتفاع من كل طرف (0 < position ≤ L/2)
    val loadCase: String = "DL"  // DL, LL, WL
) : Parcelable

@Parcelize
enum class MemberLoadType(val displayNameAr: String, val displayNameEn: String) : Parcelable {
    UDL("توزيع منتظم", "Uniform Distributed Load"),
    PointLoad("حمولة مركزة", "Point Load"),
    Moment("عزم", "Applied Moment"),
    LinearVarying("متغير خطياً", "Linearly Varying Load"),
    /**
     * المرحلة الثالثة (P4-1): حمل شبه منحرف متماثل — الشكل الكلاسيكي الدقيق
     * لتوزيع أحمال البلاطات ثنائية الاتجاه على كمرات الحواف.
     *
     * الشكل: صفر عند الطرفين، ارتفاع خطي على مسافة [position] من كل طرف،
     * ثم هضبة شدتها [value] بين position و L-position.
     *   p(x) = value · min(1, min(x, L−x)/position)
     *   - position = L/2 يتحول إلى مثلث متماثل (ذروة value عند منتصف البحر)
     *     → حمل الكمرات القصيرة في التوزيع ثنائي الاتجاه.
     *   - position → 0 يتحول إلى UDL قيمته value.
     *
     * الوحدات: value = kN/m (هابط)، position = م (0 < position ≤ L/2).
     */
    Trapezoidal("شبه منحرف (بلاطة)", "Trapezoidal (two-way slab)");

    /** Locale-aware display name */
    val displayName: String get() = if (LocaleHelper.isArabic()) displayNameAr else displayNameEn
}

// ============================================================================
// Results Entities
// ============================================================================

/**
 * نتيجة تحليل العقدة (إزاحات + ردود الأفعال)
 */
@Parcelize
data class NodeResult(
    val nodeId: Int,
    val dx: Double = 0.0,        // m - الإزاحة الأفقية
    val dy: Double = 0.0,        // m - الإزاحة الرأسية
    val rz: Double = 0.0,        // rad - الدوران
    val reactionFx: Double = 0.0, // kN - رد فعل أفقي
    val reactionFy: Double = 0.0, // kN - رد فعل رأسي
    val reactionMz: Double = 0.0  // kN.m - رد فعل عزم
) : Parcelable

/**
 * نتيجة تحليل العضو (قوى داخلية عند النهايات)
 */
@Parcelize
data class MemberEndForces(
    val memberId: Int,
    // قوى عند بداية العضو (Node I)
    val fi_x: Double = 0.0,     // kN - LOCAL axial (along the member axis) at I
    val fi_y: Double = 0.0,     // kN - LOCAL shear (across the member axis) at I
    val mi_z: Double = 0.0,     // kN.m - عزم عند I
    // قوى عند نهاية العضو (Node J)
    val fj_x: Double = 0.0,     // kN - LOCAL axial at J
    val fj_y: Double = 0.0,     // kN - LOCAL shear at J
    val mj_z: Double = 0.0,     // kN.m - عزم عند J
    // The same end forces resolved on the GLOBAL axes. Before this change fi_x..fj_y held these and were
    // read as axial and shear, which is wrong for any member that is not horizontal.
    val gi_x: Double = 0.0,
    val gi_y: Double = 0.0,
    val gj_x: Double = 0.0,
    val gj_y: Double = 0.0
) : Parcelable {
    val maxMoment: Double get() = maxOf(kotlin.math.abs(mi_z), kotlin.math.abs(mj_z))
    val maxShear: Double get() = maxOf(kotlin.math.abs(fi_y), kotlin.math.abs(fj_y))
    val axialForce: Double get() = kotlin.math.abs(fi_x)
}

/**
 * نقطة على مخطط القوى الداخلية (للرسم)
 */
@Parcelize
data class DiagramPoint(
    val x: Double,   // الموقع على العضو (من 0 إلى L)
    val value: Double // قيمة القوة (عزم/قص/محوري)
) : Parcelable

/**
 * مخطط القوى الداخلية لعضو واحد
 */
@Parcelize
data class MemberDiagram(
    val memberId: Int,
    val momentDiagram: List<DiagramPoint> = emptyList(),     // kN.m
    val shearDiagram: List<DiagramPoint> = emptyList(),      // kN
    val axialDiagram: List<DiagramPoint> = emptyList(),      // kN
    val maxMoment: Double = 0.0,
    val maxShear: Double = 0.0,
    val maxAxial: Double = 0.0
) : Parcelable

/**
 * Column design for one frame member, from the frame's own analysis (see FrameColumnDesign).
 *
 * A column is not designed as a beam standing up: the numbers here come from the code's column engine at the concurrent
 * (M, N) pairs the analysis produced, with the effective length the frame's own stiffness gives and the second-order moment
 * at that length. When [assessed] is false, [reason] names the input that is missing and no number on this object is a result.
 */
@Parcelize
data class FrameColumnDesign(
    val memberId: Int,
    val assessed: Boolean = false,
    val reason: String = "",
    val governingCombination: String = "",
    val governingEnd: String = "",
    val axialKn: Double = 0.0,               // compression positive, at the governing pair
    val momentKnM: Double = 0.0,             // first-order end moment of the governing pair
    val maddKnM: Double = 0.0,               // ECP 6-4-5 additional moment
    val designMomentKnM: Double = 0.0,       // moment the section was designed for
    val asRequiredMm2: Double = 0.0,
    val asProvidedMm2: Double = 0.0,
    val barDia: Double = 0.0,
    val numBars: Int = 0,
    val tiesDia: Double = 0.0,
    val tiesSpacingMm: Double = 0.0,
    val axialCapacityKn: Double = 0.0,
    val axialUtilization: Double = 0.0,
    val axialAssessed: Boolean = false,      // ECP Eq 4-12-a holds only for e <= max(0.05t, 20 mm)
    // What the axial row states when the check did not hold: the eccentricity against its own limit, so the card names
    // the two numbers instead of a bare verdict. 0 = the values were not derived (no axial demand, or no section).
    // The biaxial check of Eq 6-47 with Table 6-12-c, when the minor axis is slender and both axes carry a moment.
    val biaxial: com.civileg.app.domain.calculations.FrameColumnBiaxial.Result? = null,
    val axialEccentricityMm: Double = 0.0,
    val axialEccentricityLimitMm: Double = 0.0,
    val pmUtilization: Double = 0.0,
    val shearKn: Double = 0.0,
    val shearCapacityKn: Double = 0.0,
    val shearUtilization: Double = 0.0,
    val shearComputed: Boolean = false,
    val slendernessClass: SlendernessClass? = null,
    val slendernessBasis: String = "",      // how He, t and lambda were formed, with the equation
    val lambda: Double = 0.0,
    val heMm: Double = 0.0,
    val hoMm: Double = 0.0,
    val inPlaneSideMm: Double = 0.0,
    // ---- Out-of-plane direction -------------------------------------------------------
    // A plane frame designs one axis. The other direction is declared, evaluated and shown, or the column carries no
    // verdict at all: an unevaluated direction must never read as a passed one.
    val outOfPlaneEvaluated: Boolean = false,
    val outOfPlaneBracing: ColumnBracing? = null,
    /** The in-plane declaration this result was computed with, so a verdict cannot be read under another one. */
    val inPlaneBracing: ColumnBracing? = null,
    val outOfPlaneSideMm: Double = 0.0,
    val heOutOfPlaneMm: Double = 0.0,
    val lambdaOutOfPlane: Double = 0.0,
    val outOfPlaneShortLimit: Double = 0.0,
    val outOfPlaneMaxLimit: Double = 0.0,
    val outOfPlaneSlender: Boolean = false,
    /** ECP Eq 6-36/6-37 with t = the section width: the second-order moment about the minor axis at the governing pair. */
    val maddOutOfPlaneKnM: Double = 0.0,
    val outOfPlaneNote: String = "",
    val codeNotes: List<String> = emptyList(),
    /** The display (Arabic) side of the warnings, which is what the page prints. */
    val warnings: List<String> = emptyList(),
    /**
     * The English twin of [warnings], index-parallel with it: the sheets are English-only and the page is not, so a
     * warning composed bilingually keeps both sides from the moment it is built (see Warn in WarningText.kt).
     * Empty on a result built before the pair existed, and the export then prints [warnings] as it always did.
     */
    val warningsEn: List<String> = emptyList(),
    val isSafe: Boolean = false,
    /** A check that ran and failed in the frame plane, distinct from an incomplete minor-axis assessment. */
    val confirmedInPlaneFailure: Boolean = false
) : Parcelable {
    val verdict: FrameVerdict get() = when {
        !assessed -> FrameVerdict.NOT_ASSESSED
        confirmedInPlaneFailure -> FrameVerdict.UNSAFE
        !outOfPlaneEvaluated -> FrameVerdict.NOT_ASSESSED
        isSafe -> FrameVerdict.SAFE
        else -> FrameVerdict.UNSAFE
    }
}

/**
 * نتيجة التصميم لعضو خرساني
 */
@Parcelize
data class ConcreteMemberDesignResult(
    val memberId: Int,
    val memberName: String,
    val memberType: FrameMemberType,
    val section: ConcreteSectionProps,
    val maxMoment: Double,
    val maxShear: Double,
    val axialForce: Double,
    // تصميم الانحناء
    val asRequired: Double = 0.0,        // mm²
    val asProvided: Double = 0.0,        // mm²
    val barDia: Double = 0.0,            // mm
    val numBarsTop: Int = 0,
    val numBarsBot: Int = 0,
    val asTop: Double = 0.0,             // mm²
    val asBot: Double = 0.0,             // mm²
    // تصميم القص
    val stirrupDia: Double = 0.0,        // mm
    val stirrupSpacing: Double = 0.0,    // mm
    val stirrupLegs: Int = 2,            // عدد فروع الكانة (ECP 4-2-2-1-6 ب: 4+ للكمرات العريضة)
    val vuCapacity: Double = 0.0,        // kN
    //checks
    val momentUtilization: Double = 0.0,
    val shearUtilization: Double = 0.0,
    // Non-null when the shear check could not run, in the words the card prints instead of a ratio. A member whose
    // analysis shear is zero has no shear check: 999.0 used to stand in for that and printed 99900%.
    val shearNotAssessedReason: String? = null,
    /**
     * Non-null when this member is not designed at all, in the words the card prints instead of a verdict. A brace is
     * the case: the model carries no restraint at its ends, so there is no effective length to form a slenderness ratio
     * or a compression capacity on, and the member is refused rather than designed as a beam and called safe.
     *
     * The third state, beside PASS and FAIL: a surface that finds this non-null prints the sentence and no verdict,
     * exactly as a column whose type could not be assessed does.
     */
    val notDesignedReason: String? = null,
    // Governing load combination per force when the design read the load envelope ("" = base solve, no combination).
    val governingMomentCombination: String = "",
    val governingShearCombination: String = "",
    val governingAxialCombination: String = "",
    val forcesFromEnvelope: Boolean = false,
    // No verdict by omission: every construction site passes the flag from the checks that ran, and a result built without
    // it is not green. A result that was never asked whether it is safe must not print as safe.
    val isSafe: Boolean = false,
    // Why a pass is PRELIMINARY, in the words the sheet prints: what this result actually checked, written by the engine
    // that produced it. Null when the engine cannot say, and the sheet then states that the verdict carries no basis
    // rather than composing one of its own.
    val basis: String? = null,
    val warnings: List<String> = emptyList(),
    /** The English twin of [warnings], index-parallel with it; empty when the result has no bilingual pair. */
    val warningsEn: List<String> = emptyList(),
    val codeNotes: List<String> = emptyList(),
    // Present when the member was designed by the column route; the beam fields above (top/bottom bars, rho_min on b*d)
    // then carry the column's own numbers and the card and exports print the column rows instead.
    val column: FrameColumnDesign? = null,
    /**
     * Non-null when the moment check could not be formed at all, in the words the card prints instead of a ratio.
     *
     * Two cases reach it and both are the same failure: no reinforcement layout was issued for the member, so there is
     * no steel to form a capacity with; or the section needs compression steel for this moment, so demand over the
     * singly-reinforced capacity is not a number. The old line turned the second into the ratio 999.0, which the card
     * printed as 99900% - an invented measurement over a section the page had just said it could not design.
     *
     * Last in the list on purpose: several tests build this result positionally, and a field inserted in the middle
     * would rebind their arguments one place to the left without a compile error.
     */
    val momentNotAssessedReason: String? = null
) : Parcelable

/**
 * نتيجة التصميم لعضو معدني
 */
@Parcelize
data class SteelMemberDesignResult(
    val memberId: Int,
    val memberName: String,
    val memberType: FrameMemberType,
    val selectedSection: String,
    val sectionIx: Double,          // cm⁴
    val sectionSx: Double,          // cm³
    val sectionZx: Double,          // cm³
    val sectionArea: Double,        // cm²
    val sectionWeight: Double,      // kg/m
    val maxMoment: Double,
    val maxShear: Double,
    val axialForce: Double,
    val flexuralCapacity: Double,   // kN.m
    val shearCapacity: Double,      // kN
    val axialCapacity: Double,      // kN
    val flexuralUtilization: Double,
    val shearUtilization: Double,
    val axialUtilization: Double,
    val combinedUtilization: Double,
    // Governing load combination per force when the design read the load envelope ("" = base solve, no combination).
    val governingMomentCombination: String = "",
    val governingShearCombination: String = "",
    val governingAxialCombination: String = "",
    val forcesFromEnvelope: Boolean = false,
    // No verdict by omission, same as the concrete result: both construction sites pass this from their own utilizations.
    val isSafe: Boolean = false,
    // Same contract as ConcreteMemberDesignResult.basis: the engine states what the pass rests on, and the sheet prints
    // it instead of a sentence of its own.
    val basis: String? = null,
    // False when a check the member's type requires could not run (no buckling length for a compression member) or when the
    // member is not of a type this route designs (a beam whose axial demand makes it a beam-column). The card and the sheet
    // then print the reason instead of a verdict, so no member reads as passed on a check that did not run.
    val assessed: Boolean = false,
    val reason: String = "",
    // The effective buckling length the compression check used, in mm. 0 = no compression check ran for this member.
    val klMm: Double = 0.0,
    val warnings: List<String> = emptyList(),
    val codeNotes: List<String> = emptyList()
) : Parcelable

/**
 * One load combination's own solve, kept beside the envelope so the page can show and design each combination
 * separately instead of only the worst of them.
 *
 * These are the same numbers the envelope is built from (maxMoment, minMoment, maxShear, minShear, maxAxial, minAxial
 * per member, and the concurrent end sets). The envelope is a summary of this list, never a source of new values.
 * Held in memory only: the saved record does not read a result back (loadFrameDesign re-solves), so a save strips it.
 */
@Parcelize
data class CombinationSolve(
    val combination: String,
    val nodeResults: List<NodeResult> = emptyList(),
    val memberEndForces: List<MemberEndForces> = emptyList(),
    val memberDiagrams: List<MemberDiagram> = emptyList(),
    // This combination's own envelope: one entry per member, folded from this combination's diagrams alone. The page
    // classifies and designs a combination against this, never against the envelope over every combination, so a
    // verdict for one combination is never printed beside a classification taken across all of them.
    val envelopes: List<MemberForceEnvelope> = emptyList(),
    // The member designs computed for this combination only, from its own forces, diagrams and envelope.
    val concreteDesignResults: List<ConcreteMemberDesignResult> = emptyList(),
    val steelDesignResults: List<SteelMemberDesignResult> = emptyList()
) : Parcelable

/**
 * نتيجة التحليل الكاملة
 */
@Parcelize
data class FrameAnalysisResult(
    val nodeResults: List<NodeResult> = emptyList(),
    val memberEndForces: List<MemberEndForces> = emptyList(),
    val memberDiagrams: List<MemberDiagram> = emptyList(),
    val concreteDesignResults: List<ConcreteMemberDesignResult> = emptyList(),
    val steelDesignResults: List<SteelMemberDesignResult> = emptyList(),
    val isSolved: Boolean = false,
    val errorMessage: String? = null,
    // ── المرحلة الثانية (C8): متبقيات الاتزان العام (يُتوقع ≈ 0) ──
    // resFx = ΣRx + ΣFx,applied ، resFy = ΣRy + ΣFy,applied ،
    // resMz = Σ(Mz,R + x·Ry − y·Rx) + Σ(Mz,applied + x·Fy − y·Fx)
    val equilibriumFx: Double = 0.0,
    val equilibriumFy: Double = 0.0,
    val equilibriumMz: Double = 0.0,
    // ── المرحلة الثانية (C9): مغلف القوى عبر توافيق الأحمال ──
    val loadEnvelopes: List<MemberForceEnvelope> = emptyList(),
    // Each combination's own solve, in the order the settings list them. Empty when no combination was defined, in
    // which case the base solve above is the only result there is.
    val combinationSolves: List<CombinationSolve> = emptyList(),
    // Which combination the member designs were computed for. Null = the designs are the envelope design over every
    // combination, which is the base result the engine builds first; a name means the designs belong to that one
    // combination only. A surface that prints a verdict or a basis line reads this, never a separately chosen label,
    // so the two cannot drift apart.
    val designCombination: String? = null
) : Parcelable {
    /** True when the designs cover every combination rather than one named one. */
    val designedOnEnvelope: Boolean get() = designCombination == null
    /**
     * The same result with one combination's own solve standing in for the base solve, so every surface that reads
     * nodeResults, memberEndForces or memberDiagrams shows that combination. The design results are the ones already
     * computed and are not re-run here.
     *
     * The combination's envelope and its designs move together with its forces. Swapping the forces alone would print
     * that combination's numbers beside a verdict and a classification computed over all of them, which is the shape
     * this exists to remove; swapping the designs alone would do the same with the sides reversed. A combination whose
     * designs were never computed (the result predates the design pass, or the combination carries no members) is
     * shown unchanged rather than half-swapped. A name that is not in [combinationSolves] returns the result unchanged.
     */
    fun forCombination(name: String?): FrameAnalysisResult {
        if (name == null) return this
        val chosen = combinationSolves.firstOrNull { it.combination == name } ?: return this
        val designed = chosen.concreteDesignResults.isNotEmpty() || chosen.steelDesignResults.isNotEmpty()
        return copy(
            nodeResults = chosen.nodeResults,
            memberEndForces = chosen.memberEndForces,
            memberDiagrams = chosen.memberDiagrams,
            loadEnvelopes = if (designed) chosen.envelopes.ifEmpty { loadEnvelopes } else loadEnvelopes,
            concreteDesignResults = if (designed) chosen.concreteDesignResults else concreteDesignResults,
            steelDesignResults = if (designed) chosen.steelDesignResults else steelDesignResults,
            designCombination = if (designed) chosen.combination else designCombination
        )
    }

    val hasResults: Boolean get() = isSolved && errorMessage == null

    /**
     * The verdict a saved record may carry, derived from the members that were designed. SAFE needs at least one
     * designed member and every designed member assessed and safe; one unsafe member makes it UNSAFE, and a member with
     * no design (a column whose direction could not be formed, say) makes it NOT_ASSESSED rather than safe or failed.
     * Nothing here is a placeholder: a record with no member designs has no verdict.
     */
    fun frameVerdict(): FrameVerdict {
        if (concreteDesignResults.isEmpty() && steelDesignResults.isEmpty()) return FrameVerdict.NOT_ASSESSED
        val concreteVerdicts = concreteDesignResults.map { cr ->
            cr.column?.verdict ?: if (cr.isSafe) FrameVerdict.SAFE else FrameVerdict.UNSAFE
        }
        val unassessed = FrameVerdict.NOT_ASSESSED in concreteVerdicts
        val unsafe = FrameVerdict.UNSAFE in concreteVerdicts || steelDesignResults.any { !it.isSafe }
        return when {
            unsafe -> FrameVerdict.UNSAFE
            unassessed -> FrameVerdict.NOT_ASSESSED
            else -> FrameVerdict.SAFE
        }
    }

    /** The largest utilization any designed member reported, or null when no member reported one. */
    fun maxMemberUtilization(): Double? {
        val concrete = concreteDesignResults.flatMap { cr ->
            val col = cr.column
            if (col != null && col.assessed) listOf(col.pmUtilization, col.axialUtilization, col.shearUtilization)
            else listOf(cr.momentUtilization, cr.shearUtilization)
        }
        val steel = steelDesignResults.map { it.combinedUtilization }
        return (concrete + steel).filter { it.isFinite() }.maxOrNull()
    }
}

/** The three states a saved frame record can be in. There is no fourth: an unrun check is NOT_ASSESSED, never safe. */
enum class FrameVerdict { SAFE, UNSAFE, NOT_ASSESSED }

/**
 * مغلف القوى الداخلية لعضو واحد عبر جميع توافيق الأحمال (C9)
 * القيم signed: maxMoment أقصى عزم موجب (ساغنج)، minMoment أدنى عزم سالب (هوجنج)،
 * maxAxial شد (+) و minAxial ضغط (−).
 *
 * LIMIT, read before building column design on this: M, V and N here are each the extreme over ALL
 * combinations taken independently. The M extreme and the N extreme can come from different
 * combinations, so (M, N) from this envelope is not a force pair that occurs together. That is
 * acceptable for beam flexure and shear, which ignore N. It is NOT acceptable for column design
 * (axial plus bending): a column needs the (M, N) pair of each combination.
 */
@Parcelize
data class MemberForceEnvelope(
    val memberId: Int,
    val maxMoment: Double,          // kN.m — أقصى عزم (موجب/ساغنج)
    val minMoment: Double,          // kN.m — أدنى عزم (سالب/هوجنج)
    val maxShear: Double,           // kN
    val minShear: Double,           // kN
    val maxAxial: Double,           // kN — شد (+)
    val minAxial: Double,           // kN — ضغط (−)
    val governingCombination: String, // اسم التوفيق الحاكم (أقصى |عزم|) — يساوي governingMomentCombination
    // Governing combination for each force separately. The three can differ, and a screen that
    // designs from the envelope must say so instead of naming one combination for everything.
    val governingMomentCombination: String = governingCombination, // largest |M| over the member length
    val governingShearCombination: String = governingCombination,  // largest |V|
    val governingAxialCombination: String = governingCombination,  // largest |N|
    val maxEndMoment: Double = 0.0,    // kN.m, largest |end moment| over all combinations (for support/top steel)
    // M, V and N that occur TOGETHER, one set per combination per member end. maxMoment, maxAxial and maxShear above are
    // independent extremes (possibly from different combinations), so they must not be paired. Column design
    // takes its (M, N) pairs from here. Empty when the envelope was built without them.
    val endForceSets: List<ConcurrentEndForces> = emptyList()
) : Parcelable

/**
 * Forces at one member end under ONE load combination, so M, N and V here are concurrent.
 * Values are the engine's end forces for that combination (same sign convention as MemberEndForces).
 */
@Parcelize
data class ConcurrentEndForces(
    val combinationName: String,
    val atEndJ: Boolean,        // false = node I end, true = node J end
    val momentKnM: Double,
    val axialKn: Double,
    val shearKn: Double
) : Parcelable

/**
 * إعدادات التحليل
 */
@Parcelize
data class FrameAnalysisSettings(
    val designCode: DesignCode = DesignCode.ECP,
    val steelFy: Double = 355.0,      // MPa - إجهاد الخضوع للحديد
    // C11: القيمة ≈ 25 GPa (Ec للخرسانة) — التعليق القديم "(25 MPa default)" كان خاطئاً ومضللاً.
    // ملاحظة: المحرك لا يستخدم هذا الحقل — يحسب Ec من fcu لكل عضو: Ec = 4700·√fcu (MPa).
    val eColumn: Double = 25e6,      // kN/m² (≈ 25 GPa) - معامل مرونة الخرسانة (غير مستخدم في المحرك)
    // C11: eSteel بوحدة kN/m² مباشرة (200 GPa) — المحرك يستخدمها كما هي بدون أي تحويل.
    val eSteel: Double = 200e6,      // kN/m² (200 GPa) - معامل المرونة للحديد
    val loadCombinations: List<LoadCombinationFrame> = defaultLoadCombinations(DesignCode.ECP),
    // C10: تضمين الوزن الذاتي للأعضاء كحمولة موزعة (خرسانة γ=25 kN/m³، حديد من weight kg/m × g)
    val includeSelfWeight: Boolean = false,
    // ECP 203-2025 6-6 joint inputs. Both are geometry or project facts the plane model cannot hold, not code classes
    // the user picks. Type II only selects the Table 6-15 column; the ductile-frame provisions are not modelled.
    val jointLoadingType: JointLoadingType = JointLoadingType.TypeI,
    val jointTransverseBeams: List<JointTransverseBeams> = emptyList(),
    // Braced or unbraced is an input: the ECP test (Eq 6-31a/b) needs bracing-wall stiffness and the storey count, which the plane model does not hold.
    val columnBracing: ColumnBracing = ColumnBracing.Unbraced,
    // The two directions are declared separately. A plane frame braces the in-plane direction and says nothing about the
    // other one, so a minor axis that was never declared used to read as if it had been checked. Unbraced is the
    // conservative declaration and the page states which one it used.
    val columnBracingMinor: ColumnBracing = ColumnBracing.Unbraced,
    /**
     * Is this frame part of the seismic-force-resisting system? SBC 304 chapter 18 applies to members of special moment
     * frames that form part of it (18.7.1.1, 18.8.1.1), so this is an input and is never inferred from the member types.
     * False, the default, means the chapter is not checked and the page says so.
     */
    val isPartOfSfrs: Boolean = false,
    /** The seismic system row of the governing load code (e.g. SBC 301 Table 12-1 "C4"). Blank = not selected. */
    val seismicSystemCode: String = ""
) : Parcelable {
    companion object {
        /**
         * Code-appropriate ULS gravity/wind combinations (DL/LL/WL schema).
         * Earthquake is intentionally NOT smuggled in as a WL factor — seismic design
         * goes through the spectral path (ECP 201 / ASCE 7 / SBC 301) in SeismicViewModel.
         */
        fun defaultLoadCombinations(code: DesignCode): List<LoadCombinationFrame> = when (code) {
            DesignCode.ECP -> listOf(
                // ECP 203-2025 الباب الثالث
                LoadCombinationFrame("1.4DL + 1.6LL (ECP 203 مع.3-1)", 1.4, 1.6, 0.0, "1.4DL + 1.6LL (ECP 203 Eq 3-1)"),
                // مع.[3-4]: U = 0.8(1.4D+1.6L+1.6W) = 1.12D+1.28L+1.28W
                LoadCombinationFrame("0.8(1.4DL + 1.6LL + 1.6WL) (ECP 203 مع.3-4)", 1.12, 1.28, 1.28, "0.8(1.4DL + 1.6LL + 1.6WL) (ECP 203 Eq 3-4)"),
                // مع.[3-8]: U = 0.9D + 1.3W
                LoadCombinationFrame("0.9DL + 1.3WL (ECP 203 مع.3-8)", 0.9, 0.0, 1.3, "0.9DL + 1.3WL (ECP 203 Eq 3-8)")
            )
            DesignCode.ACI -> listOf(
                // ACI 318-19 البند 5.3 (الرياح بمستوى القوة 1.0W منذ ACI 318-11)
                LoadCombinationFrame("1.2DL + 1.6LL (ACI 318)", 1.2, 1.6, 0.0, "1.2DL + 1.6LL (ACI 318)"),
                LoadCombinationFrame("1.2DL + 1.0LL + 1.0WL (ACI 318)", 1.2, 1.0, 1.0, "1.2DL + 1.0LL + 1.0WL (ACI 318)"),
                LoadCombinationFrame("0.9DL + 1.0WL (ACI 318)", 0.9, 0.0, 1.0, "0.9DL + 1.0WL (ACI 318)")
            )
            DesignCode.SBC -> listOf(
                // SBC 304-CR-2018 جدول 5.3.1: الافتراضي 1.4D+1.7L
                LoadCombinationFrame("1.4DL + 1.7LL (SBC 304 جدول 5.3.1)", 1.4, 1.7, 0.0, "1.4DL + 1.7LL (SBC 304 Table 5.3.1)"),
                // لا يجوز إلا مع مهندس فحص خاص معتمد - ملاحظة [1] من الجدول
                LoadCombinationFrame("1.2DL + 1.6LL (SBC 304 - فحص خاص معتمد فقط)", 1.2, 1.6, 0.0, "1.2DL + 1.6LL (SBC 304, approved special check only)", requiresSpecialCheck = true),
                LoadCombinationFrame("1.2DL + 1.0LL + 1.0WL (SBC 304 جدول 5.3.1)", 1.2, 1.0, 1.0, "1.2DL + 1.0LL + 1.0WL (SBC 304 Table 5.3.1)"),
                LoadCombinationFrame("0.9DL + 1.0WL (SBC 304 جدول 5.3.1)", 0.9, 0.0, 1.0, "0.9DL + 1.0WL (SBC 304 Table 5.3.1)")
            )
        }

        /** True when [combos] is one of the built-in default sets (or the legacy mixed default). */
        fun isDefaultComboSet(combos: List<LoadCombinationFrame>): Boolean =
            DesignCode.entries.any { defaultLoadCombinations(it) == combos } ||
                combos == listOf(
                    LoadCombinationFrame("1.4DL + 1.6LL", 1.4, 1.6, 0.0),
                    LoadCombinationFrame("1.2DL + 1.6LL + 0.5WL", 1.2, 1.6, 0.5)
                )
    }
}

@Parcelize
data class LoadCombinationFrame(
    val name: String,
    val dlFactor: Double,
    val llFactor: Double,
    val wlFactor: Double,
    val nameEn: String = "",                    // English name for the PDF and English UI; empty = use [name]
    val requiresSpecialCheck: Boolean = false   // true: allowed only with an approved special check; the UI must say so
) : Parcelable {
    /**
     * The name to print on a page in [arabic]. The stored [name] carries the citation in the language it was written in -
     * the ECP defaults cite "مع.3-1" there and "Eq 3-1" in [nameEn] - so an English page that prints [name] shows an
     * Arabic citation inside an English label. A name the modeler typed has no [nameEn] and prints as typed.
     */
    fun displayName(arabic: Boolean): String = if (!arabic && nameEn.isNotBlank()) nameEn else name
}