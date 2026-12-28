package com.civileg.app.domain.plan2d

/**
 * One element's result, as the plan can state it: what the page that designed it saved, and the bars that design put in
 * it.
 *
 * Every number here is one a design produced. The verdict, the utilization and the code are the saved design row's own
 * fields; the bars are the plan's bar schedule for that element's mark, which the engine generated from the same design.
 * Nothing is computed, defaulted or rounded here, and an element the page has not designed has no verdict and no bars -
 * it says so rather than carrying a zero, which would read as a measured one.
 *
 * The inputs are plain records rather than the quantities table and the bar schedule themselves, so this file depends on
 * the plan and nothing else: the screen hands it the rows it already has, and a test can hand it its own.
 */

/** What a design says about an element, in the four states the plan can be in. */
enum class ResultVerdict {
    /** The page saved a design and it passes. */
    SAFE,

    /** The page saved a design and it does not pass. */
    NOT_SAFE,

    /** The page saved a design but did not measure a utilization, so no ratio is claimed. */
    NOT_MEASURED,

    /** The element has no saved design, and the page that designs it can save one: his to do. */
    NOT_LINKED,

    /**
     * The element has no saved design because its page cannot save one yet: the hordi page's Save is disabled until the
     * detailing and quantity basis it adopts can be preserved. The raft page gained its save path and is off this list;
     * a kind leaves it only together with the link that records what it saved.
     *
     * The same words for this as for [NOT_LINKED] would blame the engineer for a gap in the app: a man who designed the
     * raft, watched it compute and then read "not linked yet" would go back and design it again.
     */
    NOT_SAVEABLE
}

/**
 * Where a saved design's utilization came from, in the three states its row can be in.
 *
 * The row records whether the engine measured the ratio, and null on a row written before that record existed is a third
 * state on purpose: such a row is neither measured nor a known stand-in, and a surface that prints it says so rather than
 * picking one.
 */
enum class RatioState {
    /** The engine measured this ratio. */
    MEASURED,

    /** The row says the engine measured no ratio: the value it holds is a stand-in, and no ratio is claimed. */
    NOT_MEASURED,

    /** The row was written before the record existed, so nothing is known about the ratio it holds. */
    NOT_RECORDED,

    /** There is no saved design, so there is no ratio at all. */
    NONE
}

/**
 * The facts a saved design carries, as the plan reads them.
 *
 * A small record rather than the database row: the plan reads three fields of it, and keeping them here lets the results
 * be built and tested without a database. The screen maps its `Design` rows onto this, field for field.
 */
data class DesignFacts(
    val isSafe: Boolean,
    /** The utilization the design row holds. */
    val utilization: Double?,
    /** Whether the row records that ratio as measured; null on a row written before it recorded that. */
    val measured: Boolean?,
    /** The code the design was run to, as the page wrote it. */
    val code: String
)

/**
 * Whether the page that designs an element of this kind can save a design today.
 *
 * One page cannot: the hordi page's Save is disabled until the detailing and quantity basis it adopts can be preserved.
 * That is a gap in the app, not something the engineer can fix by designing again, so the results tab words it
 * differently from an element he simply has not designed. The raft page gained its save path, so it is off this list -
 * and it came off in the same commit that gave it a link to the plan, because a flag that says a page can save while
 * nothing records the design it saved would replace an honest "cannot save" with a false "not designed yet".
 */
fun PlanElementKind.pageCanSaveDesign(): Boolean = when (this) {
    PlanElementKind.COLUMN, PlanElementKind.FOOTING -> true
    PlanElementKind.BEAM_X, PlanElementKind.BEAM_Y -> true
    PlanElementKind.RAFT -> true
    PlanElementKind.HORDI -> false
}

/** One row of the quantities table, as the results tab needs it: what to name, not what to measure. */
data class ResultRowInput(val mark: String, val kind: PlanElementKind, val typeName: String)

/** One bar line of the schedule, in the schedule's own units: a length per bar in mm, a weight in kg. */
data class BarInput(
    val memberMark: String,
    val diameterMm: Int,
    val count: Int,
    val totalLengthPerBarMm: Double,
    val weightKg: Double
)

/** One line of an element's reinforcement: a diameter, how many bars, their length and their weight. */
data class BarLine(val diameterMm: Int, val barCount: Int, val lengthM: Double, val weightKg: Double)

/** One element's result row. */
data class ElementResult(
    val mark: String,
    /** The placed element this row is: the tap on the row opens the page that designed it. */
    val elementId: Int?,
    val kind: PlanElementKind,
    val typeName: String,
    /** The design row this result came from, or null when nothing has been saved for the element. */
    val designId: Long?,
    val verdict: ResultVerdict,
    /** The utilization the design measured; null when it measured none, and when there is no design at all. */
    val utilization: Double?,
    /** Where that number came from, so a legacy row is never printed as a measured one. */
    val ratioState: RatioState,
    /** The code the design ran to; null when there is no design. */
    val code: String?,
    /** The bars that design put in the element, by diameter, in the schedule's own order. */
    val reinforcement: List<BarLine>
) {
    val hasDesign: Boolean get() = designId != null
    val hasReinforcement: Boolean get() = reinforcement.isNotEmpty()
}

/**
 * The results of the plan's elements, one per row of the quantities table, in that table's order.
 *
 * [designs] is keyed by the design id the plan remembered for the element, so an element whose design row is missing
 * from the map is reported as not linked rather than borrowing another element's design.
 */
fun PlanState.results(
    rows: List<ResultRowInput>,
    bars: List<BarInput>,
    designs: Map<Long, DesignFacts>
): List<ElementResult> = rows.map { row ->
    val element = elements.firstOrNull { markOf(it) == row.mark }
    val remembered = element?.let { elementDesigns[it.id] }
    val facts = remembered?.let { designs[it] }
    val linked = remembered != null && facts != null
    val verdict = when {
        !linked && !row.kind.pageCanSaveDesign() -> ResultVerdict.NOT_SAVEABLE
        !linked -> ResultVerdict.NOT_LINKED
        facts!!.utilization == null -> ResultVerdict.NOT_MEASURED
        facts.isSafe -> ResultVerdict.SAFE
        else -> ResultVerdict.NOT_SAFE
    }
    // A row written before the record existed is neither measured nor a known stand-in: it keeps its number and says its
    // provenance was not recorded, rather than being printed as measured.
    val ratioState = when {
        !linked -> RatioState.NONE
        facts!!.measured == false -> RatioState.NOT_MEASURED
        facts.measured == null -> RatioState.NOT_RECORDED
        facts.utilization == null -> RatioState.NOT_MEASURED
        else -> RatioState.MEASURED
    }
    ElementResult(
        mark = row.mark,
        elementId = element?.id,
        kind = row.kind,
        typeName = row.typeName,
        designId = if (linked) remembered else null,
        verdict = verdict,
        utilization = when (ratioState) {
            RatioState.MEASURED, RatioState.NOT_RECORDED -> facts!!.utilization
            RatioState.NOT_MEASURED, RatioState.NONE -> null
        },
        ratioState = ratioState,
        code = if (linked) facts!!.code else null,
        // An element with no design has no bars of its own to show, whatever the schedule carries under its mark.
        reinforcement = if (!linked) emptyList() else bars
            .filter { it.memberMark == row.mark }
            .groupBy { it.diameterMm }
            .toSortedMap()
            .map { (diameter, entries) ->
                BarLine(
                    diameterMm = diameter,
                    barCount = entries.sumOf { it.count },
                    lengthM = entries.sumOf { it.count * it.totalLengthPerBarMm } / 1000.0,
                    weightKg = entries.sumOf { it.weightKg }
                )
            }
    )
}
