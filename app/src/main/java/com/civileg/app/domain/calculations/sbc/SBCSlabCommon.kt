package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.slab.SbcSolidSlab
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.entities.*
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Shared parts of the SBC 304-CR-2018 advanced slab kinds (one-way, two-way, cantilever, post-tensioned, precast).
 * Clause numbers follow SBC 304-CR-2018 as printed (the same text the solid slab page uses, see [SbcSolidSlab]); clause numbers marked
 * "ACI 318-14" are the same clause in ACI 318-14, which SBC 304 adopts, and were not re-read in the SBC print.
 * Units: mm, N/mm2, kN, strips per metre width. f'c is the cylinder strength entered on the page (no cube conversion), as on the solid slab page.
 */
internal object SBCSlabCommon {
    const val B = SbcSolidSlab.B
    const val ES = 200000.0
    val BARS = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0)
    /** Bar spacing is rounded down to a multiple of this (mm) and never below [MIN_SPACING]. */
    const val SPACING_STEP = 25.0
    const val MIN_SPACING = 100.0
    /** Unit weight used only for the self-weight warning (kN/m3): not a code value, a floor for reinforced concrete. */
    const val CONCRETE_UNIT_WEIGHT = 24.0

    fun f(v: Double, n: Int = 1): String = String.format(Locale.US, "%.${n}f", v)

    data class Loads(val wu: Double, val ws: Double, val text: String)

    /**
     * SBC 304 Table 5.3.1. Dead + live is Eq (5.3.1b), U = 1.4D + 1.7L + 0.5(Lr or R); this page has no roof
     * live or rain input, so the last term is zero. The reduced 1.2D + 1.6L of note [1] to (5.3.1b) may be used
     * only when a special inspection professional is employed and approved by the authority having jurisdiction.
     * There is no parameter and no screen control for it, deliberately: a control that reduces a load factor
     * changes a number on a sheet for a fact about the project that this app records nothing about, and a
     * parameter nothing can set is the same switch with better manners. The condition is printed with the row
     * instead, in both languages, as information. Other combinations are refused, never averaged.
     */
    fun loads(dead: Double, live: Double, combo: LoadCombination): Loads {
        // The pair is read from CodeProvisions, the one object that holds it: 1.4D + 1.7L for SBC, and the reduced
        // 1.2D + 1.6L of footnote [1] to (5.3.1b) is not reachable from this function at all.
        val gravity = CodeProvisions.forCode(DesignCode.SBC)
        return when (combo) {
            LoadCombination.DEAD_LIVE -> Loads(
                gravity.loadFactorDead * dead + gravity.loadFactorLive * live, dead + live,
                "wu = ${f(gravity.loadFactorDead, 1)}D + ${f(gravity.loadFactorLive, 1)}L = " +
                    "${f(gravity.loadFactorDead * dead + gravity.loadFactorLive * live, 2)} kN/m2 " +
                    "(SBC 304 Table 5.3.1, Eq 5.3.1b; no Lr or R on this page). " +
                    "The reduced 1.2D + 1.6L of note 1 to Eq 5.3.1b is allowed only when a special inspection professional " +
                    "is employed and approved by the authority having jurisdiction, and the app records nothing about that " +
                    "condition, so the table's own factors are used / " +
                    "التركيبة المخفضة 1.2D + 1.6L من ملاحظة 1 على المعادلة 5.3.1ب مسموحة فقط عند وجود مهندس فحص خاص معتمد " +
                    "من الجهة المختصة، والتطبيق لا يسجل شيئاً عن هذا الشرط، لذلك تُستخدم معاملات الجدول كما هي"
            )
            LoadCombination.DEAD_ONLY -> Loads(gravity.loadFactorDead * dead, dead,
                "wu = ${f(gravity.loadFactorDead, 1)}D = ${f(gravity.loadFactorDead * dead, 2)} kN/m2 (SBC 304 Table 5.3.1, Eq 5.3.1a)")
            else -> throw IllegalArgumentException(
                "Load combination ${combo.name} is not implemented for this slab kind: use Dead + Live or Dead only / " +
                    "تركيبة الأحمال غير مدعومة لهذا النوع من البلاطات: استخدم حمل ميت + حي أو حمل ميت فقط"
            )
        }
    }

    /** Self-weight floor warning: entered dead load below the slab's own weight is almost always a missing term.
     *  A pair, because this list reaches the Arabic screen as well as the English sheet. */
    fun selfWeightWarning(dead: Double, h: Double): Warn? {
        val sw = CONCRETE_UNIT_WEIGHT * h / 1000.0
        return if (dead < sw) Warn(
            "الحمل الميت ${f(dead, 2)} kN/m2 أقل من وزن البلاطة الذاتي ${f(sw, 2)} kN/m2 (h = ${f(h, 0)} مم عند ${f(CONCRETE_UNIT_WEIGHT, 0)} kN/m3): تأكد من إدخال الوزن الذاتي",
            "Dead load ${f(dead, 2)} kN/m2 is below the slab self-weight ${f(sw, 2)} kN/m2 (h = ${f(h, 0)} mm at ${f(CONCRETE_UNIT_WEIGHT, 0)} kN/m3): confirm that self-weight is included"
        ) else null
    }

    /** Table 7.3.1.1 value, multiplied by (0.4 + fy/700) (7.3.1.1.1). */
    fun hMin(spanMm: Double, denominator: Double, fy: Double): Double = spanMm / denominator * (0.4 + fy / 700.0)

    data class Strip(
        val label: String,
        /** The same label on the Arabic page: a failure line is shown there, so the label has to exist in both. */
        val labelAr: String,
        val muKnm: Double,
        val bar: Double,
        val spacing: Double,
        val asReq: Double,
        val asProv: Double,
        val d: Double,
        val phi: Double,
        val epsT: Double,
        val ok: Boolean,
        val failure: Warn?
    )

    /**
     * One flexural strip per metre: smallest bar of [BARS] whose spacing (rounded down to 25 mm) is at least 100 mm and at most [maxSpacing].
     * The section is checked with [SbcSolidSlab.flexure] (phi from Table 21.2.2, strain >= 0.004 (7.3.3.1), As >= Table 7.6.1.1).
     */
    fun designStrip(label: String, labelAr: String, muKnm: Double, fc: Double, fy: Double, h: Double, cover: Double, maxSpacing: Double): Strip {
        var lastFailure: Warn? = null
        var lastD = h - cover - BARS.first() / 2.0
        for (db in BARS) {
            val fl = SbcSolidSlab.flexure(muKnm, fc, fy, h, cover, db)
            lastD = fl.d
            if (fl.asReq.isNaN() || !fl.ok) {
                lastFailure = Warn("$labelAr: ${fl.noteAr}", "$label: ${fl.note}")
                continue
            }
            val area = PI * db * db / 4.0
            val sReq = area * B / fl.asReq
            val s = floor(min(sReq, maxSpacing) / SPACING_STEP) * SPACING_STEP
            if (s < MIN_SPACING) {
                lastFailure = Warn(
                    "$labelAr: لا يوجد قطر حتى ${f(BARS.last(), 0)} مم بتباعد 100 مم أو أكثر (As,req ${f(fl.asReq, 0)} mm2/m): زِد السمك",
                    "$label: no bar up to ${f(BARS.last(), 0)} mm fits at 100 mm spacing or more (As,req ${f(fl.asReq, 0)} mm2/m): increase the thickness"
                )
                continue
            }
            return Strip(label, labelAr, muKnm, db, s, fl.asReq, area * B / s, fl.d, fl.phi, fl.epsT, true, null)
        }
        return Strip(label, labelAr, muKnm, BARS.first(), 0.0, 0.0, 0.0, lastD, 0.0, 0.0, false, lastFailure ?: Warn("$labelAr: لم يوجد مقطع", "$label: no section found"))
    }

    /** Distribution bars for [asReq] mm2/m with spacing at most [maxSpacing]. */
    fun distribution(asReq: Double, maxSpacing: Double): Triple<Double, Double, Double> {
        for (db in BARS) {
            val area = PI * db * db / 4.0
            val s = floor(min(area * B / asReq, maxSpacing) / SPACING_STEP) * SPACING_STEP
            if (s >= MIN_SPACING) return Triple(db, s, area * B / s)
        }
        val db = BARS.last()
        val area = PI * db * db / 4.0
        return Triple(db, MIN_SPACING, area * B / MIN_SPACING)
    }

    /** ACI 318-14 25.4.2.3 (Eq 25.4.2.3a, SBC 304-CR-18 same number), cb + Ktr taken as cb (no transverse steel), ratio at most 2.5, ld at least 300 mm (25.4.2.1). */
    fun developmentLength(fc: Double, fy: Double, db: Double, cover: Double, spacing: Double, topBar: Boolean, h: Double): Double {
        val psiT = if (topBar && h > 300.0) 1.3 else 1.0      // 25.4.2.4: more than 300 mm of fresh concrete below the bar
        val psiS = if (db <= 20.0) 0.8 else 1.0                // 25.4.2.4 Table: 0.8 for Dia 20 and smaller bars, 1.0 above it
        val cb = min(cover + db / 2.0, spacing / 2.0)
        val ratio = min(cb / db, 2.5)
        val ld = fy / (1.1 * sqrt(fc)) * psiT * psiS / ratio * db
        return max(ld, 300.0)
    }

    /**
     * The one recommendation the deflection row offers, for every slab kind that prints it.
     *
     * When the family's note is not assessed, the span/depth table does not apply, so the table's own minimum
     * thickness must not be named: a reader told to thicken to a number the table produced would be taking advice
     * from a rule the note had just withdrawn. The calculated-deflection route is what is left, and it is all this
     * says. Empty when the note was assessed: the row's own message carries the verdict then.
     *
     * One function because the sentence used to live in two places - here and in SBCSolidSlabKind - and the second
     * copy had no guard at all.
     */
    fun deflectionRecommendation(note: com.civileg.app.domain.calculations.base.ServiceabilityNote): String =
        if (note.assessed) "" else "Calculate the deflection per " +
            (note.clauses.firstOrNull { it.contains("24.2") } ?: "the calculated-deflection clause") +
            ": the span/depth table does not apply here, so it states no minimum thickness"

    /** The page's deflection row, printed from the family's note: its sentence, its state and its clause. */
    fun deflectionResult(note: com.civileg.app.domain.calculations.base.ServiceabilityNote, h: Double, hMin: Double): DeflectionCheckResult = DeflectionCheckResult(
        ratio = if (hMin > 0.0) h / hMin else 0.0,
        // A check that did not run cannot read as a pass. The old test was "not CALCULATED, or satisfied", which
        // made an unassessed note (state NOT_CALCULATED) return true - a green verdict on a check the engine declined
        // to make. It now requires the note to have been assessed and to have passed.
        isSafe = note.assessed && note.satisfied,
        message = note.line(),
        recommendation = deflectionRecommendation(note)
    )

    /** Builds the SlabDesignResult of the governing strip. [failures] decide isSafe.
     *  [warnings] and [failures] are pair lists: the page shows the Arabic side, the sheet and the PDF print [Warn.en],
     *  and failedCheckReasons stays English because a verdict reads it by name, not as prose.
     *
     *  There is no missing-input list here any more: every kind that filled one was writing a qualification that
     *  belongs on the warning list, so those lines moved there and the empty field stopped being carried. */
    fun flexureResult(
        main: Strip, phiVc: Double, vu: Double, minThickness: Double,
        serviceabilityAssessed: Boolean, codeAcceptance: Boolean,
        failures: List<Warn>, warnings: List<Warn>, notes: List<String>,
        secondary: Triple<Double, Double, Double>?, secondaryAs: Double
    ): SlabDesignResult {
        val shearRatio = if (phiVc > 0.0) vu / phiVc else 0.0
        val steelRatio = if (main.asProv > 0.0) main.asReq / main.asProv else 0.0
        val failed = failures.isNotEmpty()
        return SlabDesignResult(
            requiredReinforcement = main.asReq,
            providedReinforcement = main.asProv,
            barDiameter = main.bar,
            barSpacing = main.spacing,
            minThickness = minThickness,
            shearCapacity = phiVc,
            isSafe = !failed,
            utilizationRatio = max(shearRatio, steelRatio),
            warnings = warnings.map { it.display } + failures.map { it.display },
            warningsEn = warnings.map { it.en } + failures.map { it.en },
            codeNotes = notes,
            serviceabilityAssessed = serviceabilityAssessed,
            serviceabilityCodeAcceptance = codeAcceptance,
            assessedFailure = failed,
            secondaryReinforcement = secondaryAs,
            secondaryBarDiameter = secondary?.first ?: 0.0,
            secondaryBarSpacing = secondary?.second ?: 0.0,
            failedCheckReasons = failures.map { it.en }
        )
    }

    fun shearResult(vu: Double, phiVc: Double, d: Double, failure: Boolean): ShearCheckResult = ShearCheckResult(
        appliedShear = vu, shearCapacity = phiVc, isSafe = !failure,
        utilizationRatio = if (phiVc > 0.0) vu / phiVc else 0.0,
        criticalSection = d, criticalPerimeter = B
    )

    fun bars(dia: Double, spacing: Double, dir: BarDirection, lengthMm: Double, widthMm: Double): BarLayout =
        BarLayout(dia, spacing, dir, lengthMm, if (spacing > 0.0) ceil(widthMm / spacing).toInt() else 0)
}
