package com.civileg.app.ui.compose.components.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.civileg.app.R
import com.civileg.app.domain.calculations.base.BeamSteelBasis
import com.civileg.app.domain.calculations.base.FlatSlabSteelBasis
import com.civileg.app.domain.calculations.base.SlabSteelBasis
import com.civileg.app.domain.calculations.base.PileSteelBasis
import com.civileg.app.domain.calculations.base.FootingSteelBasis
import com.civileg.app.domain.calculations.base.StairSteelBasis
import com.civileg.app.domain.calculations.base.ColumnSteelBasis
import com.civileg.app.domain.calculations.base.CombinedFootingSteelBasis
import com.civileg.app.domain.calculations.base.StrapFootingSteelBasis
import com.civileg.app.domain.calculations.base.HordiSlabSteelBasis
import com.civileg.app.domain.calculations.base.TankSteelBasis
import com.civileg.app.domain.calculations.base.AggregateSteelBasis
import com.civileg.app.domain.calculations.base.RetainingWallSteelBasis

/** True when the screen language is Arabic, so the tables lay out right to left with Arabic text. */
@Composable
fun isArabicUi(): Boolean {
    val cfg = LocalConfiguration.current
    return cfg.locales.get(0)?.language == "ar"
}

/**
 * The resource that carries [TankSteelBasis.note]'s sentence for the same two flags.
 *
 * One function beside the other so the English sentence and the Arabic resource cannot be chosen by two different
 * rules: the screen used to pick the resource itself with an if/else on the schedule flag, which had no state for a
 * circular tank.
 */
fun tankSteelNoteRes(fromSchedule: Boolean, isCircular: Boolean): Int = when {
    fromSchedule -> R.string.tank_steel_schedule
    isCircular -> R.string.tank_steel_circular
    else -> R.string.tank_steel_no_schedule
}

/**
 * Display text for a BOQ line. The estimator writes English lines; in the Arabic UI the known
 * phrases are shown from the string resources and the member mark and numbers are kept.
 * A phrase that is not known is shown unchanged.
 */
@Composable
fun localizedBoqText(text: String): String {
    if (!isArabicUi()) return text
    val pairs = listOf(
        // Each page steel basis, whole sentence first: the shorter fragments below match inside these.
        FlatSlabSteelBasis.SCHEDULE_NOTE to stringResource(R.string.fs_steel_basis),
        FlatSlabSteelBasis.NONE_NOTE to stringResource(R.string.fs_steel_basis_none),
        SlabSteelBasis.NOTE to stringResource(R.string.slab_steel_basis),
        SlabSteelBasis.NOTE_NONE to stringResource(R.string.slab_steel_basis_none),
        PileSteelBasis.NOTE to stringResource(R.string.pile_steel_basis),
        PileSteelBasis.CAP_NOTE to stringResource(R.string.pile_cap_steel_basis),
        FootingSteelBasis.NOTE to stringResource(R.string.footing_steel_basis),
        CombinedFootingSteelBasis.NOTE to stringResource(R.string.combined_footing_steel_basis),
        StrapFootingSteelBasis.NOTE to stringResource(R.string.strap_steel_basis),
        // Whole sentences first: PARTIAL_PANEL and ONE_RIB are long, NONE and STRIP are shorter fragments.
        HordiSlabSteelBasis.PARTIAL_PANEL_NOTE to stringResource(R.string.hordi_steel_partial_panel),
        HordiSlabSteelBasis.ONE_RIB_NOTE to stringResource(R.string.hordi_steel_one_rib),
        HordiSlabSteelBasis.TOTAL_NOTE to stringResource(R.string.hordi_steel_total),
        HordiSlabSteelBasis.NONE_NOTE to stringResource(R.string.hordi_steel_none),
        HordiSlabSteelBasis.STRIP_NOTE to stringResource(R.string.hordi_steel_strip),
        TankSteelBasis.SCHEDULE_NOTE to stringResource(R.string.tank_steel_schedule),
        TankSteelBasis.CIRCULAR_NOTE to stringResource(R.string.tank_steel_circular),
        TankSteelBasis.NO_SCHEDULE_NOTE to stringResource(R.string.tank_steel_no_schedule),
        StairSteelBasis.NOTE to stringResource(R.string.stair_steel_basis),
        ColumnSteelBasis.NOTE to stringResource(R.string.column_steel_basis),
        // The project BOQ's stored-aggregate sentences: whole sentences, before the short fragments below them.
        AggregateSteelBasis.FOOTING to stringResource(R.string.agg_steel_footing),
        AggregateSteelBasis.COLUMN to stringResource(R.string.agg_steel_column),
        AggregateSteelBasis.BEAM to stringResource(R.string.agg_steel_beam),
        AggregateSteelBasis.SLAB to stringResource(R.string.agg_steel_slab),
        AggregateSteelBasis.OTHER to stringResource(R.string.agg_steel_other),
        BeamSteelBasis.NOTE to stringResource(R.string.beam_steel_basis),
        RetainingWallSteelBasis.SCHEDULE_NOTE to stringResource(R.string.rw_steel_basis_schedule),
        RetainingWallSteelBasis.ESTIMATE_NOTE to stringResource(R.string.rw_steel_basis_estimate),
        // Long before short: this fragment contains "designed bars", so it must be replaced before any
        // shorter pair that matches inside it.
        "designed bars from the bar schedule" to stringResource(R.string.bx_rw_schedule_steel),
        "Reinforcement steel (rough estimate, not for procurement: no hooks, anchorage, laps or bends; uniform stirrups; full-span top steel)" to stringResource(R.string.bx_steel_rough),
        "indicative ratio, not designed bars" to stringResource(R.string.bx_indicative),
        // BoqEstimator rows state their steel basis; keep after bx_indicative (its text contains "designed bars").
        "designed bars" to stringResource(R.string.bx_designed_bars),
        "Net flight steel only" to stringResource(R.string.bx_net_flight),
        "excludes anchorage, bends, laps, top and landing steel" to stringResource(R.string.bx_excludes),
        "Reinforcement Steel" to stringResource(R.string.bx_steel),
        "Reinforcement steel" to stringResource(R.string.bx_steel),
        "Blinding concrete" to stringResource(R.string.bx_blinding),
        "Concrete" to stringResource(R.string.bx_concrete),
        "Excavation" to stringResource(R.string.bx_excavation),
        "Formwork" to stringResource(R.string.bx_formwork),
        "pads + strap sides" to stringResource(R.string.bx_pads_strap_sides),
        "sides + soffit" to stringResource(R.string.bx_sides_soffit),
        "four faces" to stringResource(R.string.bx_four_faces),
        "both faces" to stringResource(R.string.bx_both_faces),
        "base soffit" to stringResource(R.string.bx_base_soffit),
        "inclined soffit" to stringResource(R.string.bx_inclined_soffit),
        "pile shafts" to stringResource(R.string.bx_pile_shafts),
        "cap sides" to stringResource(R.string.bx_cap_sides),
        "piles + cap" to stringResource(R.string.bx_piles_cap),
        "perimeter" to stringResource(R.string.bx_perimeter),
        "soffit" to stringResource(R.string.bx_soffit)
    )
    var out = text
    for ((en, ar) in pairs) out = out.replace(en, ar)
    return out
}
