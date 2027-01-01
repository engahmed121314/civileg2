package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The confinement and detailing rules of SBC 304-CR-18 18.6.4 (beams) and 18.7.5 (columns), compared against the
 * transverse reinforcement the design actually provides.
 *
 * The print, clause by clause:
 *  - 18.6.4.1: hoops over a length of twice the beam depth from the face of the supporting column toward midspan, at
 *    both ends of the beam.
 *  - 18.6.4.4: the first hoop within 50 mm of the face of the support, and hoop spacing not exceeding the least of
 *    d/4, six diameters of the smallest primary flexural bar (skin reinforcement excluded), and 150 mm.
 *  - 18.7.5.1: transverse reinforcement over lo, the GREATEST of the member depth at the joint face, one-sixth of the
 *    clear span, and 450 mm.
 *  - 18.7.5.3: spacing not exceeding the least of one-quarter of the smallest column dimension,
 *    six diameters of the smallest longitudinal bar, and so = 100 + (350 - hx)/3, with so not more than 150 mm and
 *    need not be less than 100 mm. hx is the spacing of the longitudinal bars laterally supported by a hoop corner
 *    or a seismic hook.
 *  - 18.7.5.4 and Table 18.7.5.4: Ash/(s bc) for a rectilinear hoop, as the greater of 0.3(Ag/Ach - 1)(f'c/fyt) and
 *    0.09 f'c/fyt where Pu does not exceed 0.3 Ag f'c and f'c is not above 70 MPa, and as the greatest of those two
 *    and 0.2 kf kn Pu/(fyt Ach) otherwise. kf = f'c/175 + 0.6, not less than 1.0, and kn = nl/(nl - 2) where nl is
 *    the number of perimeter longitudinal bars laterally supported by a hoop corner.
 *
 * Where the two prints differ, and which one is used: Table 18.7.5.4's second condition extracts from the SBC text
 * layer as "Pu > 0.3 Ag f'c AND f'c > 70 MPa" and prints in ACI 318M-14 as "OR". The OR reading is used here, because
 * it puts more columns into the greatest-of-three branch and so never asks for less confinement than the AND reading.
 * A two-column table cell is the likeliest reason for the difference, and the conservative reading is the one to be
 * wrong in.
 *
 * What is formed, and what is not:
 *  - The comparison is against the reinforcement the design carries (stirrup diameter, spacing and legs, and the
 *    longitudinal bar diameter), so a design that passes shear but is too loosely confined fails here, which is the
 *    whole point of the row.
 *  - hx is NOT measured here, and must not be: it is the spacing of the longitudinal bars laterally supported by a
 *    hoop corner or a seismic hook, which is a detailing decision. A bar layout says where the bars are, not which of
 *    them a crosstie supports, so a count taken from it would be a guess that reads like an input. so is therefore
 *    taken at its 100 mm floor - the end 18.7.5.3(c) prints as "need not be less than 100 mm" - and the row says so.
 *    SBCColumn.hoopSo takes the same floor for the same reason.
 *  - fyt is taken as the section's fy: the app carries one bar grade, and a different transverse grade would have to
 *    be an input before this row could use it. The row says so.
 *  - The clear span of a column is its own length between nodes: the app models no beam depths to subtract from it, so
 *    one-sixth of that length is a slightly long reading of the clear span, which makes lo slightly long and the
 *    requirement slightly more onerous. That direction is deliberate.
 *  - This is detailing, not strength: nothing here changes a design. A failing row says what the design would have to
 *    provide.
 */
object SbcCh18Confinement {

    /** 18.6.4.1: hoops over twice the beam depth. */
    const val BEAM_ZONE_FACTOR = 2.0

    /** 18.6.4.4: the first hoop within this distance of the face of the support. */
    const val FIRST_HOOP_MAX_MM = 50.0

    /** 18.6.4.4(c) and 18.7.5.3(c) cap on the spacing. */
    const val SPACING_CAP_MM = 150.0

    /** 18.7.5.1(c): the least lo a column may have. */
    const val COLUMN_LO_MIN_MM = 450.0

    /** 18.7.5.3: the bounds on so. */
    const val SO_MIN_MM = 100.0
    const val SO_MAX_MM = 150.0

    data class Row(
        val memberId: Int,
        val memberName: String,
        val isColumn: Boolean,
        /** The length over which the rule applies, mm: 2h for a beam, lo for a column. */
        val zoneLengthMm: Double,
        /** Which clause gave that length, in the words a reader needs. */
        val zoneBasis: String,
        /** The hoop spacing the design carries, mm. */
        val providedSpacingMm: Double,
        /** The largest spacing the clause allows, mm. */
        val maxSpacingMm: Double,
        /** Which of the clause's limits produced that maximum. */
        val spacingBasis: String,
        /** Ash/(s bc) the design provides. Zero for a beam, whose clause sets no amount. */
        val providedRatio: Double,
        /** Ash/(s bc) the clause requires. Zero for a beam. */
        val requiredRatio: Double,
        /** Which expression of Table 18.7.5.4 governed, or empty for a beam. */
        val ratioBasis: String,
        val spacingPasses: Boolean,
        val amountPasses: Boolean,
        val notFormed: List<String>,
        val consequence: String,
        val clause: String,
        /**
         * The same four basis fields as pieces - which rule won, its clause reference and the numbers it names - so a
         * surface can word them in its own language. Null means the row was built without them and the prose above is
         * the only wording there is; nothing that reads the prose changes when this is set.
         */
        val basisPieces: ConfinementNoteArabic.BasisPieces? = null,
        /**
         * Index-parallel with [notFormed]: the same sentences as pieces, so a surface can word them. Empty when the
         * row was built without them, and nothing that reads [notFormed] changes.
         */
        val notFormedPieces: List<ConfinementSentenceArabic.NotFormedPieces> = emptyList(),
        /** The consequence above as pieces, or null when the row passes and prints none. */
        val consequencePieces: ConfinementSentenceArabic.ConsequencePieces? = null
    )

    data class Result(
        val assessed: Boolean,
        val reason: String = "",
        val rows: List<Row> = emptyList(),
        /** The reason above as pieces, so a surface can word it. Null = prose only. */
        val reasonPieces: ConfinementSentenceArabic.ReasonPieces? = null
    )

    /**
     * What Table 18.7.5.4 asks of a column's hoops, with the expressions it chose between.
     *
     * [a], [b] and [c] are the three expressions themselves. The sentence in [basis] names them, and until this field
     * existed the requirement kept the ratio and the sentence but not the numbers the sentence was formed from - so it
     * could be neither re-worded in another language nor re-checked against the ratio it claims to explain. A stored
     * sentence that has lost its values is a second source of truth that can no longer be audited.
     */
    data class AmountRequirement(
        val ratio: Double,
        /** Which expressions were in play, in the words a reader needs. */
        val basis: String,
        /** True when Pu passes 0.3 Ag f'c or f'c passes 70 MPa, so the third expression joins the comparison. */
        val highAxialOrStrongConcrete: Boolean,
        val a: Double = 0.0,
        val b: Double = 0.0,
        val c: Double = 0.0
    )

    fun check(
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        designs: List<ConcreteMemberDesignResult>,
        isPartOfSfrs: Boolean
    ): Result {
        if (!isPartOfSfrs) return Result(
            false,
            "The frame is not designated as part of the seismic-force-resisting system, so the confinement rules of " +
                "SBC 304 18.6.4 and 18.7.5 do not apply to its members (18.6.1.1, 18.7.1.1).",
            reasonPieces = ConfinementSentenceArabic.ReasonPieces(
                ConfinementSentenceArabic.ReasonKind.NOT_SFRS_CONFINEMENT
            )
        )
        val byNode = nodes.associateBy { it.id }
        val rows = mutableListOf<Row>()
        val notFormed = mutableListOf<String>()
        val notFormedPieces = mutableListOf<ConfinementSentenceArabic.NotFormedPieces>()

        for (design in designs.sortedBy { it.memberId }) {
            val member = members.firstOrNull { it.id == design.memberId } ?: continue
            if (design.memberType != FrameMemberType.Beam && design.memberType != FrameMemberType.Column) continue
            val s = design.section
            val tie = design.stirrupDia
            val spacing = design.stirrupSpacing
            val db = design.barDia
            if (tie <= 0.0 || spacing <= 0.0 || db <= 0.0 || s.width <= 0.0 || s.depth <= 0.0) {
                notFormed += "${design.memberName}: no transverse or longitudinal bar size, or no section, so the " +
                    "spacing rule cannot be applied"
                notFormedPieces += ConfinementSentenceArabic.NotFormedPieces(
                    ConfinementSentenceArabic.NotFormedKind.MISSING_BAR_OR_SECTION, memberName = design.memberName
                )
                continue
            }
            val fc = 0.8 * s.fcu
            val fyt = s.fy
            val notes = mutableListOf<String>()
            val notePieces = mutableListOf<ConfinementSentenceArabic.NotFormedPieces>()
            notes += "fyt is the section's fy: the app carries one bar grade, and a transverse grade of its own would " +
                "have to be an input before this row could use it"
            notePieces += ConfinementSentenceArabic.NotFormedPieces(ConfinementSentenceArabic.NotFormedKind.FYT_NOTE)

            if (design.memberType == FrameMemberType.Beam) {
                val d = s.depth - s.cover - tie - db / 2.0
                val limits = listOf(
                    Triple(d / 4.0, "d/4 with d = ${fmt(d)} mm", ConfinementNoteArabic.SpacingRule.D_OVER_FOUR),
                    Triple(6.0 * db, "6 db with db = ${fmt(db)} mm", ConfinementNoteArabic.SpacingRule.SIX_DB),
                    Triple(SPACING_CAP_MM, "the 150 mm cap", ConfinementNoteArabic.SpacingRule.CAP_150)
                )
                val chosen = limits.minByOrNull { it.first }!!
                val maxSpacing = chosen.first
                val basis = chosen.second
                val spacingRule = chosen.third
                val zone = BEAM_ZONE_FACTOR * s.depth
                rows += Row(
                    memberId = design.memberId, memberName = design.memberName, isColumn = false,
                    zoneLengthMm = zone,
                    zoneBasis = "twice the beam depth from the face of support, at both ends (18.6.4.1)",
                    providedSpacingMm = spacing,
                    maxSpacingMm = maxSpacing,
                    spacingBasis = "least of d/4, 6 db and 150 mm (18.6.4.4), here $basis",
                    providedRatio = 0.0, requiredRatio = 0.0, ratioBasis = "",
                    spacingPasses = spacing <= maxSpacing + 1e-9,
                    amountPasses = true,
                    notFormed = notes,
                    notFormedPieces = notePieces,
                    consequencePieces = if (spacing <= maxSpacing + 1e-9) null else
                        ConfinementSentenceArabic.ConsequencePieces(
                            ConfinementSentenceArabic.ConsequenceKind.BEAM_SPACING,
                            memberName = design.memberName,
                            spacingMm = spacing,
                            zoneMm = zone,
                            maxSpacingMm = maxSpacing,
                            firstHoopMm = FIRST_HOOP_MAX_MM
                        ),
                    consequence = if (spacing <= maxSpacing + 1e-9) "" else
                        "18.6.4.4: ${design.memberName} carries hoops at ${fmt(spacing)} mm over the ${fmt(zone)} mm " +
                            "confinement zone at each end, against a limit of ${fmt(maxSpacing)} mm. The design has to " +
                            "provide ${fmt(maxSpacing)} mm or closer there; the first hoop within " +
                            "${fmt(FIRST_HOOP_MAX_MM)} mm of the face (18.6.4.4).",
                    clause = "SBC 304 18.6.4",
                    basisPieces = ConfinementNoteArabic.BasisPieces(
                        zoneRule = ConfinementNoteArabic.ZoneRule.BEAM_TWICE_DEPTH,
                        spacingRule = spacingRule,
                        dMm = d,
                        dbMm = db
                    )
                )
                continue
            }

            // Column.
            val n0 = byNode[member.nodeI]
            val n1 = byNode[member.nodeJ]
            val length = if (n0 != null && n1 != null)
                Math.hypot(n1.x - n0.x, n1.y - n0.y) else 0.0
            if (length <= 0.0) {
                notFormed += "${design.memberName}: the member's length cannot be read from its nodes, so one-sixth of " +
                    "the clear span cannot be formed"
                notFormedPieces += ConfinementSentenceArabic.NotFormedPieces(
                    ConfinementSentenceArabic.NotFormedKind.LENGTH_UNREADABLE, memberName = design.memberName
                )
                continue
            }
            val loOptions = listOf(
                Triple(s.depth, "the member depth at the joint face", ConfinementNoteArabic.LoComponent.MEMBER_DEPTH),
                Triple(length / 6.0, "one-sixth of the clear span", ConfinementNoteArabic.LoComponent.CLEAR_SPAN_SIXTH),
                Triple(COLUMN_LO_MIN_MM, "the 450 mm floor", ConfinementNoteArabic.LoComponent.FLOOR_450)
            )
            val loChosen = loOptions.maxByOrNull { it.first }!!
            val lo = loChosen.first
            val loBasis = loChosen.second
            val loComponent = loChosen.third

            // 18.7.5.3(c): so = 100 + (350 - hx)/3, not over 150 mm and need not be less than
            // 100 mm. Nothing in the design result records hx - a bar layout says where the bars are, not which of
            // them a crosstie or hoop leg supports - so it is null here and so is formed at its floor.
            val hxMm: Double? = null
            val soTerm = soOf(hxMm)
            val so = soTerm.mm
            val soBasis = soTerm.basis
            val limits = listOf(
                Triple(
                    min(s.width, s.depth) / 4.0,
                    "one-quarter of the smallest column dimension",
                    ConfinementNoteArabic.SpacingRule.QUARTER_SMALLEST_DIMENSION
                ),
                Triple(6.0 * db, "6 db with db = ${fmt(db)} mm", ConfinementNoteArabic.SpacingRule.SIX_DB),
                Triple(so, soBasis, ConfinementNoteArabic.SpacingRule.SO)
            )
            val spacingChosen = limits.minByOrNull { it.first }!!
            val maxSpacing = spacingChosen.first
            val spacingBasis = spacingChosen.second
            val spacingRule = spacingChosen.third
            // The note earns its line only where the floor is what sets the limit. On a row where a quarter of the
            // dimension or 6 db governs, the floor is doing no work and a reader learns nothing from being told it.
            if (spacingRule == ConfinementNoteArabic.SpacingRule.SO) {
                notes += "the spacing is set by 18.7.5.3(c) at its 100 mm floor because hx is not recorded by the " +
                    "design result"
                notePieces += ConfinementSentenceArabic.NotFormedPieces(ConfinementSentenceArabic.NotFormedKind.HX_NOTE)
            }

            val bc = max(1.0, s.width - 2.0 * s.cover)
            val pu = abs(design.axialForce)   // kN, compression positive
            val requirement = requiredAshRatio(design, pu)
            val required = requirement.ratio
            val ratioBasis = requirement.basis
            val ash = design.stirrupLegs * PI * tie * tie / 4.0
            val provided = ash / (spacing * bc)

            rows += Row(
                memberId = design.memberId, memberName = design.memberName, isColumn = true,
                zoneLengthMm = lo,
                zoneBasis = "lo, the greatest of the member depth, one-sixth of the clear span and 450 mm " +
                    "(18.7.5.1), here $loBasis",
                providedSpacingMm = spacing,
                maxSpacingMm = maxSpacing,
                spacingBasis = "least of a quarter of the smallest dimension, 6 db and so (18.7.5.3), here $spacingBasis",
                providedRatio = provided,
                requiredRatio = required,
                ratioBasis = ratioBasis,
                spacingPasses = spacing <= maxSpacing + 1e-9,
                amountPasses = provided >= required - 1e-9,
                notFormed = notes,
                notFormedPieces = notePieces,
                consequencePieces = if (spacing <= maxSpacing + 1e-9 && provided >= required - 1e-9) null else
                    ConfinementSentenceArabic.ConsequencePieces(
                        ConfinementSentenceArabic.ConsequenceKind.COLUMN_SPACING_AND_AMOUNT,
                        memberName = design.memberName,
                        spacingMm = spacing,
                        maxSpacingMm = maxSpacing,
                        legs = design.stirrupLegs,
                        tieDiaMm = tie,
                        loMm = lo,
                        providedRatio = provided,
                        requiredRatio = required
                    ),
                consequence = if (spacing <= maxSpacing + 1e-9 && provided >= required - 1e-9) "" else
                    "18.7.5: ${design.memberName} carries ${design.stirrupLegs} legs of Dia ${fmt(tie)} at " +
                        "${fmt(spacing)} mm over lo = ${fmt(lo)} mm. The spacing limit is ${fmt(maxSpacing)} mm and the " +
                        "amount is Ash/(s bc) ${fmt4(provided)} against ${fmt4(required)} required. The design has to " +
                        "satisfy both over that length; this row changes nothing in it.",
                clause = "SBC 304 18.7.5",
                basisPieces = ConfinementNoteArabic.BasisPieces(
                    zoneRule = ConfinementNoteArabic.ZoneRule.COLUMN_LO,
                    spacingRule = spacingRule,
                    loComponent = loComponent,
                    soRule = soTerm.rule,
                    dbMm = db,
                    hxMm = hxMm,
                    amount = ConfinementNoteArabic.AmountPieces(
                        a = requirement.a, b = requirement.b, c = requirement.c,
                        highAxialOrStrongConcrete = requirement.highAxialOrStrongConcrete
                    )
                )
            )
        }

        if (rows.isEmpty()) return Result(
            false,
            if (notFormed.isEmpty()) "No designed concrete beam or column is in this frame, so there is no confinement " +
                "rule to apply."
            else notFormed.distinct().joinToString("; "),
            reasonPieces = if (notFormed.isEmpty()) ConfinementSentenceArabic.ReasonPieces(
                ConfinementSentenceArabic.ReasonKind.NO_CONFINEMENT_MEMBERS
            ) else null
        )
        return Result(true, "", rows)
    }

    /**
     * The so term of SBC 304-CR-18 18.7.5.3(c): "so = 100 + (350 - hx)/3, not over 150 mm and need not be less than
     * 100 mm", where hx is the spacing of the longitudinal bars laterally supported by a hoop corner
     * or a seismic hook.
     *
     * hx is null because nothing in the design result records it: a bar layout says where the bars are, not which of
     * them a crosstie or hoop leg supports, so there is nothing to pass. Null therefore takes the FLOOR, 100 mm, which
     * is the end of the clause that asks for the closer spacing - the same answer SBCColumn.hoopSo gives for the same
     * reason. A count taken from the bar layout is not an hx: it would usually succeed, and the number it produced
     * could not be told from a measured one, which is worse than having none.
     *
     * The number, the words for it and the branch it is at are formed together so they cannot describe different
     * rules.
     */
    fun soOf(hxMm: Double?): SoTerm =
        if (hxMm == null) SoTerm(
            SO_MIN_MM,
            "so, at its 100 mm floor because hx is not recorded",
            ConfinementNoteArabic.SoRule.FLOOR
        ) else SoTerm(
            (100.0 + (350.0 - hxMm) / 3.0).coerceIn(SO_MIN_MM, SO_MAX_MM),
            "so = 100 + (350 - hx)/3 with hx = ${fmt(hxMm)} mm",
            ConfinementNoteArabic.SoRule.FORMULA
        )

    /** 18.7.5.3(c)'s so: the value, the words for it, and which end of the clause it is at. */
    data class SoTerm(val mm: Double, val basis: String, val rule: ConfinementNoteArabic.SoRule)

    /**
     * Ash/(s bc) required by Table 18.7.5.4 for a column's rectilinear hoop, with the expressions it compared.
     *
     * One implementation, used by the member row and by the joint row of 18.8.3: the clause 18.8.3 borrows this
     * requirement and halves it under a condition of its own, so a second copy of these expressions would be two
     * owners of one rule.
     */
    fun requiredAshRatio(design: ConcreteMemberDesignResult, puKn: Double): AmountRequirement {
        val s = design.section
        val fc = 0.8 * s.fcu
        val fyt = s.fy
        val ag = s.width * s.depth
        val ach = max(1.0, (s.width - 2.0 * s.cover) * (s.depth - 2.0 * s.cover))
        val db = design.barDia
        val count = max(4, (design.asProvided / (PI * db * db / 4.0)).roundToInt())
        val nl = max(4, count)
        val kf = max(1.0, fc / 175.0 + 0.6)
        val kn = nl / (nl - 2.0)
        val pu = abs(puKn)
        val a = 0.3 * (ag / ach - 1.0) * (fc / fyt)
        val b = 0.09 * (fc / fyt)
        val c = 0.2 * kf * kn * (pu * 1000.0) / (fyt * ach)
        val high = pu * 1000.0 > 0.3 * ag * fc || fc > 70.0
        val ratio = if (high) maxOf(a, b, c) else maxOf(a, b)
        val basis = if (high)
            "greatest of (a) ${fmt4(a)}, (b) ${fmt4(b)} and (c) ${fmt4(c)} - Pu above 0.3 Ag f'c or f'c above 70 MPa"
        else "greater of (a) ${fmt4(a)} and (b) ${fmt4(b)}"
        return AmountRequirement(ratio, basis, high, a, b, c)
    }


    /** One joint's 18.8.3 row: what the hoops inside it must be, against what the column at it carries. */
    data class JointRow(
        val nodeId: Int,
        val columnName: String,
        /** Faces framed by beams and confined by them, 0 to 4 (18.8.4.2). */
        val confinedSides: Int,
        /** True only when 18.8.3.2's own condition is met, computed - never a default. */
        val reductionApplies: Boolean,
        /** Why the reduction did or did not apply, in the words a reader needs. */
        val reductionBasis: String,
        val providedSpacingMm: Double,
        val maxSpacingMm: Double,
        val providedRatio: Double,
        val requiredRatio: Double,
        /** The requirement before any 18.8.3.2 reduction, so the reduction is visible rather than implied. */
        val unreducedRatio: Double,
        val spacingPasses: Boolean,
        val amountPasses: Boolean,
        val notFormed: List<String>,
        val consequence: String,
        val clause: String = "SBC 304 18.8.3",
        /** The reduction branch and the width its sentence names, so a surface can word it. Null = prose only. */
        val reductionPieces: ConfinementNoteArabic.ReductionPieces? = null,
        /** Index-parallel with [notFormed]: the same sentences as pieces. */
        val notFormedPieces: List<ConfinementSentenceArabic.NotFormedPieces> = emptyList(),
        /** The consequence above as pieces, or null when the row passes and prints none. */
        val consequencePieces: ConfinementSentenceArabic.ConsequencePieces? = null
    )

    data class JointsResult(
        val assessed: Boolean,
        val reason: String = "",
        val rows: List<JointRow> = emptyList(),
        /** The reason above as pieces, so a surface can word it. Null = prose only. */
        val reasonPieces: ConfinementSentenceArabic.ReasonPieces? = null
    )

    /**
     * 18.8.3: the transverse reinforcement inside a beam-column joint.
     *
     * 18.8.3.1 makes the joint take the column rules of 18.7.5.2, 18.7.5.3, 18.7.5.4 and 18.7.5.7, except as 18.8.3.2
     * permits. 18.8.3.2 permits two relaxations, and only where beams frame into ALL FOUR sides of the joint and each
     * beam is at least three-quarters of the column width: the amount required by 18.7.5.4 may be halved, and the
     * spacing required by 18.7.5.3 may be increased to 150 mm within the depth of the shallowest framing beam.
     *
     * The reduction is a computed branch on a named condition, and the row prints the unreduced requirement beside the
     * reduced one so the half cannot be mistaken for the clause's own number. Where the condition cannot be decided -
     * no out-of-plane beam entered, so the app cannot know whether all four sides are framed - the reduction is NOT
     * applied and the row says exactly that, because a default here would either invent confinement the joint does not
     * have or cost the engineer a joint that qualifies.
     */
    fun checkJoints(
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        designs: List<ConcreteMemberDesignResult>,
        transverse: List<JointTransverseBeams>,
        isPartOfSfrs: Boolean
    ): JointsResult {
        if (!isPartOfSfrs) return JointsResult(
            false,
            "The frame is not designated as part of the seismic-force-resisting system, so the joint requirements of " +
                "SBC 304 18.8.3 do not apply (18.8.1.1).",
            reasonPieces = ConfinementSentenceArabic.ReasonPieces(
                ConfinementSentenceArabic.ReasonKind.NOT_SFRS_JOINTS
            )
        )
        val byId = designs.associateBy { it.memberId }
        val rows = mutableListOf<JointRow>()
        val skipped = mutableListOf<String>()
        val skippedPieces = mutableListOf<ConfinementSentenceArabic.NotFormedPieces>()

        for (node in nodes.sortedBy { it.id }) {
            val atNode = members.filter { it.nodeI == node.id || it.nodeJ == node.id }
            val beams = atNode.filter { it.memberType == FrameMemberType.Beam }
            val columns = atNode.filter { it.memberType == FrameMemberType.Column }
            if (beams.isEmpty() || columns.isEmpty()) continue
            val columnDesigns = columns.mapNotNull { byId[it.id] }
            if (columnDesigns.isEmpty()) {
                skipped += "joint ${node.id}: the column has no design, so its hoops are unknown"
                skippedPieces += ConfinementSentenceArabic.NotFormedPieces(
                    ConfinementSentenceArabic.NotFormedKind.JOINT_COLUMN_NO_DESIGN, nodeId = node.id
                )
                continue
            }
            val column = columnDesigns.minByOrNull { it.section.width * it.section.depth } ?: continue
            val s = column.section
            val tie = column.stirrupDia
            val spacing = column.stirrupSpacing
            val db = column.barDia
            if (tie <= 0.0 || spacing <= 0.0 || db <= 0.0) {
                skipped += "joint ${node.id}: the column carries no hoop size or spacing, so the joint cannot be checked"
                skippedPieces += ConfinementSentenceArabic.NotFormedPieces(
                    ConfinementSentenceArabic.NotFormedKind.JOINT_COLUMN_NO_HOOPS, nodeId = node.id
                )
                continue
            }
            val notes = mutableListOf<String>()
            val notePieces = mutableListOf<ConfinementSentenceArabic.NotFormedPieces>()
            val columnWidth = s.width
            val columnDepth = s.depth

            // 18.8.4.2's test, face by face: a face is confined when the beam there is at least three-quarters of that
            // face's effective joint width. The in-plane beams meet the two faces across the column width; the other
            // two need out-of-plane beams, which are an input.
            val inPlaneWide = beams.count { (it.concreteSection?.width ?: 0.0) >= 0.75 * columnWidth }
            val tr = transverse.firstOrNull { it.nodeId == node.id }
            val transverseWide = if (tr == null || tr.widthMm <= 0.0 || tr.widthMm < 0.75 * columnDepth) 0
                else min(2, tr.count)
            val confinedSides = min(2, inPlaneWide) + transverseWide

            // 18.8.3.2's condition, computed rather than assumed: four sides framed, and every one of those beams at
            // least three-quarters of the column width.
            val framedOnAllFourSides = tr != null && tr.count >= 2 && beams.size >= 2
            val everyBeamWideEnough = beams.all { (it.concreteSection?.width ?: 0.0) >= 0.75 * columnWidth } &&
                tr != null && tr.widthMm >= 0.75 * columnWidth
            val reductionApplies = framedOnAllFourSides && everyBeamWideEnough
            val reductionRule: ConfinementNoteArabic.ReductionRule
            val reductionBasis = when {
                reductionApplies -> {
                    reductionRule = ConfinementNoteArabic.ReductionRule.APPLIES
                    "18.8.3.2 applies: beams frame into all four sides and every one is at least three-quarters of " +
                        "the ${fmt(columnWidth)} mm column width, so the amount is halved and the spacing may be " +
                        "150 mm within the joint"
                }
                tr == null -> {
                    reductionRule = ConfinementNoteArabic.ReductionRule.NO_OUT_OF_PLANE_BEAM
                    "18.8.3.2 not applied: no out-of-plane beam is entered at this joint, so the app cannot know " +
                        "whether all four sides are framed. The reduction is not assumed in either direction"
                }
                !framedOnAllFourSides -> {
                    reductionRule = ConfinementNoteArabic.ReductionRule.NOT_FRAMED_ALL_SIDES
                    "18.8.3.2 not applied: the joint is not framed on all four sides, so neither relaxation is permitted"
                }
                else -> {
                    reductionRule = ConfinementNoteArabic.ReductionRule.BEAM_TOO_NARROW
                    "18.8.3.2 not applied: a beam framing into this joint is narrower than three-quarters of the " +
                        "${fmt(columnWidth)} mm column width, so neither relaxation is permitted"
                }
            }

            val requirement = requiredAshRatio(column, abs(column.axialForce))
            val required = if (reductionApplies) requirement.ratio / 2.0 else requirement.ratio
            val bc = max(1.0, s.width - 2.0 * s.cover)
            val ash = column.stirrupLegs * PI * tie * tie / 4.0
            val provided = ash / (spacing * bc)

            // 18.8.3.1 makes the joint take 18.7.5.2 to 18.7.5.4, so its so is the column's: same input, same floor.
            val hxMm: Double? = null
            val so = soOf(hxMm).mm
            val quarterOfSmallest = min(s.width, s.depth) / 4.0
            val sixDb = 6.0 * db
            // The same rule as the member row: the line appears only where so is the term that sets the limit.
            if (so < quarterOfSmallest && so < sixDb) {
                notes += "the spacing is set by 18.7.5.3(c) at its 100 mm floor because hx is not recorded by the " +
                    "design result"
                notePieces += ConfinementSentenceArabic.NotFormedPieces(ConfinementSentenceArabic.NotFormedKind.HX_NOTE)
            }
            val clauseSpacing = minOf(quarterOfSmallest, sixDb, so)
            val maxSpacing = if (reductionApplies) max(clauseSpacing, SPACING_CAP_MM) else clauseSpacing
            notes += "the joint's hoops are the column's: 18.8.3.1 makes the joint take 18.7.5.2 to 18.7.5.4, and this " +
                "row reads the column's stirrup diameter, spacing and legs as the hoops inside it"
            notePieces += ConfinementSentenceArabic.NotFormedPieces(
                ConfinementSentenceArabic.NotFormedKind.JOINT_HOOPS_ARE_COLUMNS
            )
            notes += "18.8.3.1 also brings in 18.7.5.2 and 18.7.5.7, which are detailing requirements rather than " +
                "spacing or amount, and are not formed here"
            notePieces += ConfinementSentenceArabic.NotFormedPieces(
                ConfinementSentenceArabic.NotFormedKind.DETAILING_NOT_FORMED
            )

            val spacingOk = spacing <= maxSpacing + 1e-9
            val amountOk = provided >= required - 1e-9
            rows += JointRow(
                nodeId = node.id,
                columnName = column.memberName,
                confinedSides = confinedSides,
                reductionApplies = reductionApplies,
                reductionBasis = reductionBasis,
                reductionPieces = ConfinementNoteArabic.ReductionPieces(reductionRule, columnWidth),
                providedSpacingMm = spacing,
                maxSpacingMm = maxSpacing,
                providedRatio = provided,
                requiredRatio = required,
                unreducedRatio = requirement.ratio,
                spacingPasses = spacingOk,
                amountPasses = amountOk,
                notFormed = notes,
                notFormedPieces = notePieces,
                consequencePieces = if (spacingOk && amountOk) null else
                    ConfinementSentenceArabic.ConsequencePieces(
                        ConfinementSentenceArabic.ConsequenceKind.JOINT_HOOPS,
                        nodeId = node.id,
                        spacingMm = spacing,
                        maxSpacingMm = maxSpacing,
                        legs = column.stirrupLegs,
                        tieDiaMm = tie,
                        providedRatio = provided,
                        requiredRatio = required,
                        halvedBy18832 = reductionApplies
                    ),
                consequence = if (spacingOk && amountOk) "" else
                    "18.8.3: the hoops inside joint ${node.id} are Dia ${fmt(tie)} at ${fmt(spacing)} mm, " +
                        "${column.stirrupLegs} legs. Ash/(s bc) is ${fmt4(provided)} against ${fmt4(required)} " +
                        "required${if (reductionApplies) " after the 18.8.3.2 half" else ""}, and the spacing limit is " +
                        "${fmt(maxSpacing)} mm. The column design has to satisfy both inside the joint as well as " +
                        "over lo; this row changes nothing in it."
            )
        }

        if (rows.isEmpty()) return JointsResult(
            false,
            if (skipped.isEmpty()) "No joint in this frame has a beam and a column framing into it, so there is no " +
                "joint to check."
            else skipped.distinct().joinToString("; "),
            reasonPieces = if (skipped.isEmpty()) ConfinementSentenceArabic.ReasonPieces(
                ConfinementSentenceArabic.ReasonKind.NO_JOINT_TO_CHECK
            ) else null
        )
        return JointsResult(true, "", rows)
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.ROOT, "%.0f", v)
    private fun fmt4(v: Double): String = String.format(java.util.Locale.ROOT, "%.5f", v)
}
