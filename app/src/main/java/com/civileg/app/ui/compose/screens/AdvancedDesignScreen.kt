package com.civileg.app.ui.compose.screens

import com.civileg.app.ui.responsive.dimens
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.CollapsibleCard
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.ui.defaultDesignCode

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.civileg.app.domain.calculations.slab.EcpStripServiceability
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.domain.calculations.compositebeam.CompositeBeamDesign
import com.civileg.app.domain.calculations.compositebeam.CompositeBeamDesignResult
import com.civileg.app.domain.calculations.compositebeam.CompositeBeamInput
import com.civileg.app.domain.calculations.aci.ACIAdvancedBeam
import com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
import com.civileg.app.domain.calculations.aci.ACIAdvancedSlab
import com.civileg.app.domain.calculations.compositebeam.CompositeDesignCode
import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.calculations.exposure.EcpColumnInputs
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpDurabilityTable
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.calculations.ecp.ECPAdvancedColumn
import com.civileg.app.domain.calculations.ecp.ECPAdvancedSlab
import com.civileg.app.domain.calculations.sbc.SBCAdvancedBeam
import com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
import com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab
import com.civileg.app.domain.calculations.exposure.SurfaceExposure
import com.civileg.app.domain.entities.AdvancedBeamResult
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.AdvancedColumnResult
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.AdvancedSlabResult
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.PrestressType
import com.civileg.app.domain.entities.PrecastSpanDirection
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import com.civileg.app.domain.entities.TendonType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.calculations.deepbeam.DeepBeamCode
import com.civileg.app.domain.calculations.deepbeam.DeepBeamDesign
import com.civileg.app.domain.calculations.deepbeam.DeepBeamInput
import com.civileg.app.domain.calculations.deepbeam.DeepBeamResult
import com.civileg.app.domain.calculations.fireresistance.FireCode
import com.civileg.app.domain.calculations.fireresistance.FireElementType
import com.civileg.app.domain.calculations.fireresistance.FireResistanceDesign
import com.civileg.app.domain.calculations.fireresistance.FireResistanceInput
import com.civileg.app.domain.calculations.fireresistance.FireResistanceResult
import com.civileg.app.domain.calculations.pilegroup.PileGroupAnalysis
import com.civileg.app.domain.calculations.pilegroup.PileGroupInput
import com.civileg.app.domain.calculations.pilegroup.PileGroupResult
import com.civileg.app.domain.calculations.settlement.SettlementAnalysis
import com.civileg.app.domain.calculations.settlement.SettlementInput
import com.civileg.app.domain.calculations.settlement.SettlementResult
import com.civileg.app.utils.LocaleHelper

private enum class AdvancedModule(val title: String, val titleAr: String) {
    Beam("Beam", "كمرة"),
    Column("Column", "عمود"),
    Slab("Slab", "بلاطة"),
    CompositeBeam("Composite", "مركبة"),
    FireResistance("Fire", "حريق"),
    DeepBeam("Deep Beam", "كمرة عميقة"),
    PileGroup("Piles", "خوازيق"),
    Settlement("Settlement", "هبوط")
}

private data class UiCheck(
    val name: String,
    val calculated: Double,
    val limit: Double,
    val unit: String,
    val passed: Boolean,
    val labelA: String? = null,
    val labelB: String? = null
)

/**
 * One line of a checks card. The two numbers are named whenever the check names them: a requirement against a supply
 * reads the same as a demand against a capacity when they are two bare numbers, and the reader has to guess.
 */
private fun checkLine(check: UiCheck): String =
    if (check.labelA != null && check.labelB != null)
        "${check.name}: ${check.labelA} ${fmt(check.calculated)} / ${check.labelB} ${fmt(check.limit)} ${check.unit}"
    else "${check.name}: ${fmt(check.calculated)} / ${fmt(check.limit)} ${check.unit}"

/** أنواع الكمرات المدعومة في تبويب الكمرة المتقدمة. */
private enum class BeamKind(val title: String) {
    SIMPLY_SUPPORTED("\u2066Simple / \u2067بسيطة\u2069\u2069"),
    FIXED("\u2066Fixed / \u2067ثابتة\u2069\u2069"),
    CANTILEVER("\u2066Cantilever / \u2067كابولي\u2069\u2069")
}

/** حالة إدخال واحدة لكل الوحدات حتى لا تُفقد القيم عند تبديل التبويبات. */
private class AdvancedFormState {
    // Advanced beam (ECP/SBC/ACI)
    // Seeded from the user's Default Design Code, like the column and slab pickers below, so the whole advanced tab
    // opens on the code the user set once instead of on ECP.
    var beamCode by mutableStateOf(defaultDesignCode())
    var beamKind by mutableStateOf(BeamKind.SIMPLY_SUPPORTED)
    var beamCombo by mutableStateOf(LoadCombination.DEAD_LIVE)
    var bSpan by mutableStateOf("6.0")
    var bWidth by mutableStateOf("250")
    var bDepth by mutableStateOf("600")
    var bSupportC1 by mutableStateOf("")
    var bSupportC2 by mutableStateOf("")
    // The exposure class of the tension surface (ECP 203 Table 4-11). Unset on purpose: it is the one input the
    // crack-width allowable of Table 4-12 comes from, so an unset class means the check cannot be assessed, not 0.30.
    var bExposure by mutableStateOf<EcpExposureClass?>(null)
    var bFcu by mutableStateOf("30")
    var bFy by mutableStateOf("400")
    var bDead by mutableStateOf("20")
    var bLive by mutableStateOf("10")

    // Advanced column (ECP/SBC/ACI)
    // Seeded from the user's Default Design Code, the same value every other advanced screen seeds with, so a user
    // whose default is SBC or ACI does not open an ECP form and switch it on every visit. A reset returns to the same
    // setting (ColumnViewModel.reset).
    var colCode by mutableStateOf(defaultDesignCode())
    var colCombo by mutableStateOf(LoadCombination.DEAD_LIVE)
    var colTop by mutableStateOf(EndCondition.PINNED)
    var colBottom by mutableStateOf(EndCondition.FIXED)
    var colSlab by mutableStateOf(ConnectedSlabType.SOLID)
    // No position is preselected. The position decides two numbers: the punching perimeter (alpha 4 interior, 3 edge,
    // 2 corner) and the maximum longitudinal steel (4, 5 or 6 per cent of Ag). A preselected INTERIOR is the most
    // favourable of the three on the punching alpha and the strictest on the steel, so a corner column left at the
    // default was handed the largest punching capacity in the code on a number nobody entered. A default that is the
    // most favourable answer is never allowed, whatever it is labelled; the design refuses until the engineer says
    // where the column sits.
    var colPosition by mutableStateOf<ColumnPosition?>(null)
    var colEdgeOffset by mutableStateOf("")
    var colHasCap by mutableStateOf(true)
    var colSeismicZone by mutableStateOf(false)
    // SBC 304 Table 20.6.1.3.1 keys a column's cover on where the surface is and on the bar size, never on seismicity.
    // The seismic switch above used to move the cover from 40 to 50 mm, which was the app's choice standing where the
    // code's requirement belongs; the switch now declares the member and the cover comes from here. INTERIOR is the row
    // this page had before the input existed (40 mm), so a design that does not touch it does not move.
    var colExposure by mutableStateOf(SurfaceExposure.INTERIOR)
    // No bracing condition is preselected. ECP Tables 6-7 and 6-8 are indexed by it, and a braced column is allowed a
    // slimmer section than the same column unbraced - 15/30 against 10/23 rectangular - so a preselected "braced" hands
    // an unbraced column the favourable answer on the one input that decides whether second-order effects are
    // considered. The ECP design refuses until the engineer says which it is.
    var colBracing by mutableStateOf<Boolean?>(null)
    // No exposure class and no durability row are preselected for the column either. ECP Table 4-13 gives a column its
    // cover from the class of its tension surface and from fcu, and clause 2-4-3-2-7 floors that at Tables 2-21 to
    // 2-23. The engine sized every advanced column on 40 mm, which is Table 2-21's last row standing for every
    // environment - above the print for a dry column and below it for a chloride or sea-water one - so both inputs are
    // chips of the print's own rows and the design refuses until they are chosen.
    var colExposureClass by mutableStateOf<EcpExposureClass?>(null)
    var colDurabilityRow by mutableStateOf<EcpDurabilityRow?>(null)
    // SBC 304 6.6.4.4.4 and ACI 318 6.6.4.4.4: beta_dns, the ratio of the maximum factored sustained axial load to the
    // maximum factored axial load for the same combination. Both engines take it as a parameter with a default of 1.0
    // (the conservative end - a larger beta_dns gives a smaller EI and a larger delta), and this page passed neither, so
    // a designer had no way to enter the real ratio on this door. Blank means the engine's 1.0.
    var colBetaDns by mutableStateOf("")
    // ACI's punching check needs the slab's effective depth, and this page had no field for it, so every column on the
    // ACI door was checked against the engine's 200 mm whatever slab it actually sits in. Blank means 200 mm.
    var colSlabDepth by mutableStateOf("")
    var colSlabBarDia by mutableStateOf("")
    var colWidth by mutableStateOf("300")
    var colDepth by mutableStateOf("600")
    var colFcu by mutableStateOf("30")
    var colFy by mutableStateOf("400")
    var colAxial by mutableStateOf("1500")
    var colMx by mutableStateOf("50")
    var colMy by mutableStateOf("0")
    var colLength by mutableStateOf("3.0")

    // Advanced slab (ECP/SBC/ACI)
    // Seeded from the user's Default Design Code, like the beam and column pickers above.
    var slabCode by mutableStateOf(defaultDesignCode())
    // The SBC 304-CR-18 Table 20.6.1.3.1 row the slab is covered by. The engines pick no row and hold no cover
    // of their own, so this is the only place the exposure is stated, and both the SBC and the ACI page read it.
    var slabCoverRow by mutableStateOf(SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER)
    // ECP reads a slab's cover from the exposure class of its tension surface (Table 4-11) and from fcu in Table 4-13,
    // and clause 2-4-3-2-7 floors it at Tables 2-21 to 2-23. Neither is preselected: a pre-filled class would put the
    // hard-coded 20 mm back through the UI, so both start null and the ECP design refuses until they are chosen.
    var slExposureClass by mutableStateOf<EcpExposureClass?>(null)
    var slDurabilityRow by mutableStateOf<EcpDurabilityRow?>(null)
    var slabKind by mutableStateOf(SlabKind.SOLID)
    var slabCombo by mutableStateOf(LoadCombination.DEAD_LIVE)
    var slWaffleMoment by mutableStateOf("")
    var slWaffleD by mutableStateOf("")
    var slWaffleAs by mutableStateOf("")
    var slWaffleVu by mutableStateOf("")
    var slFcu by mutableStateOf("30")
    var slFy by mutableStateOf("400")
    var slDead by mutableStateOf("6")
    var slLive by mutableStateOf("4")
    var slThickness by mutableStateOf("200")
    // SBC advanced slab only: multiplier on the deflection result (flat plate) and on the Hordi minimum thickness. Default is the former constant.
    var slHotDeflection by mutableStateOf(com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab.DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR.toString())
    var slSpan1 by mutableStateOf("5.0")
    var slSpan2 by mutableStateOf("6.0")
    var slWidth by mutableStateOf("1.0")
    var slRibWidth by mutableStateOf("120")
    var slRibSpacing by mutableStateOf("500")
    var slRibDepth by mutableStateOf("280")
    var slBlockWidth by mutableStateOf("380")
    var slBlockHeight by mutableStateOf("200")
    var slColumnSize by mutableStateOf("400")
    var slDropThickness by mutableStateOf("300")
    var slDropSize by mutableStateOf("2.0")
    var slEdge by mutableStateOf(EdgeCondition.SIMPLY_SUPPORTED)
    // SBC 304-CR-18 6.5.1 (d) and (e), read by the SBC one-way engine only. Off means the user has not stated the
    // condition, and the engine then refuses Table 6.5.2 rather than assuming the member is continuous: the page asks
    // what the CONTINUOUS claim already made rests on, it does not ask a new question.
    var slTwoSpans by mutableStateOf(false)
    var slAdjacentSpans by mutableStateOf(false)
    var slDropPanel by mutableStateOf(false)
    var slColCapital by mutableStateOf(false)
    var slTendon by mutableStateOf(TendonType.BONDED)
    var slPrestressForce by mutableStateOf("1000")
    var slEccentricity by mutableStateOf("50")
    var slTendonArea by mutableStateOf("")
    var slTendonStrength by mutableStateOf("")
    var slTopping by mutableStateOf("50")
    var slPrestressType by mutableStateOf(PrestressType.POSTTENSIONED)
    var slPrecastSpan by mutableStateOf(PrecastSpanDirection.LENGTH)
    // Serviceability declarations for the ECP deflection calculation (Eqs 4-73, 4-77..4-80).
    // Empty text and null enums mean NOT DECLARED. A declared zero in the compression-steel
    // field is a different fact from an undeclared one: zero says there is no compression
    // steel, undeclared says nobody has said.
    /** Deflection is optional and on by default: the page computes it where the code supports it, and the switch
     *  turns it off. Off means nothing is declared, so nothing is reported. */
    var slDeflectionOn by mutableStateOf(true)
    var slSustainedLive by mutableStateOf("")
    var slCompSteel by mutableStateOf("")
    var slCompSteelDepth by mutableStateOf("")
    var slHorizon by mutableStateOf<EcpStripServiceability.Duration?>(null)
    var slAttached by mutableStateOf<EcpStripServiceability.AttachedElements?>(null)
    var slFinishesAt by mutableStateOf<EcpStripServiceability.Duration?>(null)

    // Composite beam
    var compositeCode by mutableStateOf(CompositeDesignCode.ECP)
    var cSpan by mutableStateOf("8.0")
    var cSpacing by mutableStateOf("3.0")
    var cSlab by mutableStateOf("120")
    var cSteelDepth by mutableStateOf("450")
    var cSteelArea by mutableStateOf("7200")
    var cSteelInertia by mutableStateOf("210000000")
    var cSteelFy by mutableStateOf("355")
    var cFcu by mutableStateOf("30")
    var cLive by mutableStateOf("5.0")
    var cSuperDead by mutableStateOf("2.0")
    var cFlangeWidth by mutableStateOf("200")
    var cFlangeThickness by mutableStateOf("0")
    var cWebThickness by mutableStateOf("0")
    var cPartial by mutableStateOf("1.0")
    var cDeflection by mutableStateOf("360")
    var cStuds by mutableStateOf("0")

    // Fire resistance
    var fireCode by mutableStateOf(FireCode.ECP)
    var fireElement by mutableStateOf(FireElementType.BEAM)
    var fireRating by mutableStateOf("120")
    var fireCover by mutableStateOf("40")
    var fireWidth by mutableStateOf("300")
    var fireDepth by mutableStateOf("700")
    var fireFcu by mutableStateOf("30")
    var fireFy by mutableStateOf("420")
    var fireRho by mutableStateOf("0.010")

    // Deep beam
    var deepCode by mutableStateOf(DeepBeamCode.ECP)
    var deepContinuous by mutableStateOf(false)
    var dSpan by mutableStateOf("2.4")
    var dWidth by mutableStateOf("300")
    var dDepth by mutableStateOf("1200")
    var dFcu by mutableStateOf("30")
    var dFy by mutableStateOf("400")
    var dDead by mutableStateOf("12.0")
    var dLive by mutableStateOf("8.0")
    var dPoint by mutableStateOf("0.0")
    var dCover by mutableStateOf("40")
    var dBearing by mutableStateOf("300")
    var dTieArea by mutableStateOf("0")
    var dStirrupLegs by mutableStateOf("2")
    var dStirrupDia by mutableStateOf("8")
    var dStirrupSpacing by mutableStateOf("200")

    // Pile group
    var pNx by mutableStateOf("3")
    var pNy by mutableStateOf("3")
    var pSx by mutableStateOf("1800")
    var pSy by mutableStateOf("1800")
    var pDia by mutableStateOf("600")
    var pLength by mutableStateOf("18.0")
    var pCapacity by mutableStateOf("1200")
    var pLoad by mutableStateOf("8000")
    var pMx by mutableStateOf("0.0")
    var pMy by mutableStateOf("0.0")
    var pH by mutableStateOf("0.0")
    var pModulus by mutableStateOf("25000")
    var pColW by mutableStateOf("600")
    var pColD by mutableStateOf("600")
    var pAllowSettle by mutableStateOf("25")

    // Settlement
    var sWidth by mutableStateOf("2.5")
    var sLength by mutableStateOf("2.5")
    var sPressure by mutableStateOf("180")
    var sModulus by mutableStateOf("25")
    var sPoisson by mutableStateOf("0.30")
    var sInfluence by mutableStateOf("1.0")
    var sLayer by mutableStateOf("4.0")
    var sCc by mutableStateOf("0.30")
    var sCr by mutableStateOf("0.0")
    var sE0 by mutableStateOf("0.90")
    var sSigma0 by mutableStateOf("100")
    var sSigmaP by mutableStateOf("0")
    var sCv by mutableStateOf("2.0")
    var sDrainage by mutableStateOf("2.0")
    var sTime by mutableStateOf("1.0")
    var sAllowSettle by mutableStateOf("25")
}

private fun inputSignature(vararg values: Any?): String =
    values.joinToString(separator = "\u001F") { it.toString() }

private fun AdvancedFormState.compositeSignature() = inputSignature(
    compositeCode, cSpan, cSpacing, cSlab, cSteelDepth, cSteelArea, cSteelInertia,
    cSteelFy, cFcu, cLive, cSuperDead, cFlangeWidth, cPartial, cDeflection, cStuds,
    cFlangeThickness, cWebThickness
)

private fun AdvancedFormState.fireSignature() = inputSignature(
    fireCode, fireElement, fireRating, fireCover, fireWidth, fireDepth, fireFcu, fireFy, fireRho
)

private fun AdvancedFormState.deepSignature() = inputSignature(
    deepCode, deepContinuous, dSpan, dWidth, dDepth, dFcu, dFy, dDead, dLive, dPoint,
    dCover, dBearing, dTieArea, dStirrupLegs, dStirrupDia, dStirrupSpacing
)

private fun AdvancedFormState.pileSignature() = inputSignature(
    pNx, pNy, pSx, pSy, pDia, pLength, pCapacity, pLoad, pMx, pMy, pH, pModulus,
    pColW, pColD, pAllowSettle
)

private fun AdvancedFormState.beamSignature() = inputSignature(
    beamCode, beamKind, beamCombo, bSpan, bWidth, bDepth, bSupportC1, bSupportC2, bFcu, bFy, bDead, bLive, bExposure
)

private fun AdvancedFormState.columnSignature() = inputSignature(
    colCode, colCombo, colTop, colBottom, colSlab, colHasCap, colSeismicZone, colBracing, colPosition, colEdgeOffset,
    colWidth, colDepth, colFcu, colFy, colAxial, colMx, colMy, colLength, colBetaDns, colSlabDepth, colExposure,
    colExposureClass, colDurabilityRow, colSlabBarDia
)

private fun AdvancedFormState.slabSignature(): String {
    val base = inputSignature(
        slabCode, slabKind, slabCombo, slabCoverRow, slExposureClass, slDurabilityRow, slFcu, slFy, slDead, slLive, slThickness,
        slSpan1, slSpan2, slWidth, slRibWidth, slRibSpacing, slRibDepth,
        slBlockWidth, slBlockHeight, slColumnSize, slDropThickness, slDropSize,
        slEdge, slTwoSpans, slAdjacentSpans, slDropPanel, slColCapital, slTendon, slPrestressForce,
        slEccentricity, slTendonArea, slTendonStrength, slTopping, slPrestressType, slPrecastSpan, slWaffleMoment, slWaffleD, slWaffleAs, slWaffleVu
    )
    // The six serviceability declarations are read by the ECP engine only, so they take part in the signature only
    // when the code selector is ECP. Otherwise an ACI or SBC result would be invalidated by a field nothing in that
    // engine reads.
    return if (slabCode == DesignCode.ECP) {
        inputSignature(base, slDeflectionOn, slSustainedLive, slCompSteel, slCompSteelDepth, slHorizon, slAttached, slFinishesAt)
    } else if (slabCode == DesignCode.SBC) {
        inputSignature(base, slHotDeflection)
    } else base
}

private fun AdvancedFormState.settlementSignature() = inputSignature(
    sWidth, sLength, sPressure, sModulus, sPoisson, sInfluence, sLayer, sCc, sCr,
    sE0, sSigma0, sSigmaP, sCv, sDrainage, sTime, sAllowSettle
)

private fun durationLabel(d: EcpStripServiceability.Duration): String = when (d) {
    EcpStripServiceability.Duration.THREE_MONTHS -> "3 mo"
    EcpStripServiceability.Duration.SIX_MONTHS -> "6 mo"
    EcpStripServiceability.Duration.TWELVE_MONTHS -> "12 mo"
    EcpStripServiceability.Duration.FIVE_YEARS_OR_MORE -> "5 yr or more"
}

private fun attachedLabel(a: EcpStripServiceability.AttachedElements): String = when (a) {
    EcpStripServiceability.AttachedElements.NONE -> "None"
    EcpStripServiceability.AttachedElements.NOT_SENSITIVE -> "Not sensitive"
    EcpStripServiceability.AttachedElements.SENSITIVE -> "Sensitive"
}

/**
 * Saves only the serviceability declarations. They are facts about the building that a user
 * should not have to retype after the process is killed; the rest of this form keeps the
 * existing non-saved behaviour, which is unchanged by this saver.
 */
private val advancedFormSaver = listSaver<AdvancedFormState, String>(
    save = { f ->
        listOf(
            f.slSustainedLive, f.slCompSteel, f.slCompSteelDepth,
            f.slHorizon?.name ?: "", f.slAttached?.name ?: "", f.slFinishesAt?.name ?: "",
            if (f.slDeflectionOn) "1" else "0",
            // 7 beta_dns, 8 slab depth, 9 exposure. The order is the order of this list and the restore below reads the
            // same three positions: a field appended ahead of another restores three values into each other's slots,
            // which compiles, saves, and comes back wrong.
            f.colBetaDns, f.colSlabDepth, f.colExposure.name, f.colSlabBarDia
        )
    },
    restore = { v ->
        AdvancedFormState().apply {
            slSustainedLive = v[0]
            slCompSteel = v[1]
            slCompSteelDepth = v[2]
            slHorizon = v[3].takeIf { it.isNotEmpty() }?.let { EcpStripServiceability.Duration.valueOf(it) }
            slAttached = v[4].takeIf { it.isNotEmpty() }?.let { EcpStripServiceability.AttachedElements.valueOf(it) }
            slFinishesAt = v[5].takeIf { it.isNotEmpty() }?.let { EcpStripServiceability.Duration.valueOf(it) }
            slDeflectionOn = v.getOrNull(6) == "1"
            colBetaDns = v.getOrNull(7) ?: ""
            colSlabDepth = v.getOrNull(8) ?: ""
            // Appended, never inserted: the comment above the save list says why.
            colSlabBarDia = v.getOrNull(10) ?: ""
            colExposure = v.getOrNull(9)?.takeIf { it.isNotEmpty() }
                ?.let { runCatching { SurfaceExposure.valueOf(it) }.getOrNull() } ?: SurfaceExposure.INTERIOR
        }
    }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedDesignScreen(onNavigateBack: () -> Unit = {}) {
    val form = rememberSaveable(saver = advancedFormSaver) { AdvancedFormState() }
    var moduleIndex by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var compositeResult by remember { mutableStateOf<CompositeBeamDesignResult?>(null) }
    var fireResult by remember { mutableStateOf<FireResistanceResult?>(null) }
    var deepResult by remember { mutableStateOf<DeepBeamResult?>(null) }
    var pileResult by remember { mutableStateOf<PileGroupResult?>(null) }
    var settlementResult by remember { mutableStateOf<SettlementResult?>(null) }
    var compositeResultSignature by remember { mutableStateOf<String?>(null) }
    var fireResultSignature by remember { mutableStateOf<String?>(null) }
    var deepResultSignature by remember { mutableStateOf<String?>(null) }
    var pileResultSignature by remember { mutableStateOf<String?>(null) }
    var settlementResultSignature by remember { mutableStateOf<String?>(null) }
    var beamResult by remember { mutableStateOf<AdvancedBeamResult?>(null) }
    var beamResultSignature by remember { mutableStateOf<String?>(null) }
    var columnResult by remember { mutableStateOf<AdvancedColumnResult?>(null) }
    var columnResultSignature by remember { mutableStateOf<String?>(null) }
    var slabResult by remember { mutableStateOf<AdvancedSlabResult?>(null) }
    var slabResultSignature by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            errorMessage = null
        }
    }

    fun calculateComposite() {
        val signature = form.compositeSignature()
        compositeResult = null
        compositeResultSignature = null
        runCatching {
            CompositeBeamInput(
                code = form.compositeCode,
                spanM = form.cSpan.num("span"),
                beamSpacingM = form.cSpacing.num("beam spacing"),
                slabThicknessMm = form.cSlab.num("slab thickness"),
                steelBeamDepthMm = form.cSteelDepth.num("steel depth"),
                steelBeamAreaMm2 = form.cSteelArea.num("steel area"),
                steelBeamInertiaMm4 = form.cSteelInertia.num("steel inertia"),
                steelYieldStrengthMPa = form.cSteelFy.num("steel fy"),
                concreteStrengthMPa = form.cFcu.num("concrete strength"),
                liveLoadKPa = form.cLive.num("live load"),
                superimposedDeadLoadKPa = form.cSuperDead.num("superimposed dead load"),
                steelFlangeWidthMm = form.cFlangeWidth.num("flange width"),
                partialShearConnectionRatio = form.cPartial.num("partial shear ratio"),
                deflectionLimitRatio = form.cDeflection.num("deflection limit"),
                providedStuds = form.cStuds.intOrNull("provided studs"),
                steelFlangeThicknessMm = form.cFlangeThickness.num("flange thickness").takeIf { it > 0.0 },
                steelWebThicknessMm = form.cWebThickness.num("web thickness").takeIf { it > 0.0 }
            )
        }.mapCatching { CompositeBeamDesign.design(it) }
            .onSuccess {
                compositeResult = it
                compositeResultSignature = signature
            }
            .onFailure { errorMessage = it.message?.let(LocaleHelper::pickLanguage) ?: "Composite beam calculation failed" }
    }

    fun calculateBeam() {
        val signature = form.beamSignature()
        beamResult = null
        beamResultSignature = null
        runCatching {
            val span = form.bSpan.num("span")
            val beamType = when (form.beamKind) {
                BeamKind.SIMPLY_SUPPORTED -> BeamType.SimplySupported(span)
                BeamKind.FIXED -> BeamType.Fixed(span)
                BeamKind.CANTILEVER -> BeamType.Cantilever(span)
            }
            val fcu = form.bFcu.num("fcu")
            val fy = form.bFy.num("fy")
            val dead = form.bDead.num("dead load")
            val live = form.bLive.num("live load")
            val width = form.bWidth.num("width")
            val depth = form.bDepth.num("depth")
            requireValidBeamGeometry(form.beamCode, width, depth)
            when (form.beamCode) {
                DesignCode.ECP -> ECPAdvancedBeam().designBeam(
                    beamType, BeamSectionType.RECTANGULAR, fcu, fy, dead, live, width, depth,
                    inventory = null, loadCombination = form.beamCombo, exposureClass = form.bExposure
                )
                DesignCode.SBC -> SBCAdvancedBeam().designBeam(
                    beamType, BeamSectionType.RECTANGULAR, fcu, fy, dead, live, width, depth,
                    inventory = null, loadCombination = form.beamCombo,
                    supportC1Mm = form.bSupportC1.numOrNull(),
                    supportC2Mm = form.bSupportC2.numOrNull()
                )
                DesignCode.ACI -> ACIAdvancedBeam().designBeam(
                    beamType, BeamSectionType.RECTANGULAR, fcu, fy, dead, live, width, depth,
                    inventory = null, loadCombination = form.beamCombo
                )
            }
        }.onSuccess {
            beamResult = it
            beamResultSignature = signature
        }.onFailure { errorMessage = it.message?.let(LocaleHelper::pickLanguage) ?: "Beam calculation failed" }
    }

    fun calculateColumn() {
        val signature = form.columnSignature()
        columnResult = null
        columnResultSignature = null
        runCatching {
            val colWidth = form.colWidth.num("column width")
            val colDepth = form.colDepth.num("column depth")
            requireValidColumnGeometry(colWidth, colDepth)
            val section = ColumnType.Rectangular(width = colWidth, depth = colDepth)
            val fcu = form.colFcu.num("fcu")
            val fy = form.colFy.num("fy")
            val axial = form.colAxial.num("axial load")
            val mx = form.colMx.num("moment X")
            val my = form.colMy.num("moment Y")
            val length = form.colLength.num("unsupported length")
            val ends = ColumnEndConditions(form.colTop, form.colBottom)
            // One placement for the three engines: the position the engineer picked here, and, for an edge or corner
            // column, the distance to the free edge. A blank distance there is an input error, not a default.
            val position = requireColumnPosition(form.colPosition)
            val placement = ColumnPlacement(
                position,
                if (position == ColumnPosition.INTERIOR) null
                else form.colEdgeOffset.num("distance from the column face to the free edge")
            )
            when (form.colCode) {
                // The cover this design is sized on comes from the two inputs the page now collects: the exposure
                // class of the tension surface (Table 4-11) and the environment row of Tables 2-21 to 2-23. Both are
                // required, and a blank one refuses with the table named rather than letting the engine constant
                // stand in for a class nobody chose.
                DesignCode.ECP -> ECPAdvancedColumn(
                    ecpCover = EcpColumnInputs(
                        exposureClass = requireEcpExposureClass(form.colExposureClass),
                        fcuNmm2 = fcu,
                        durability = requireEcpDurabilityRow(form.colDurabilityRow)
                    )
                ).designAdvancedColumn(
                    section, fcu, fy, axial, mx, my, length, ends,
                    form.colSlab, form.colHasCap, null, form.colCombo, placement,
                    braced = requireBracing(form.colBracing),
                    slabDepthMm = form.colSlabDepth.numOrNull(),
                    slabBarDiameterMm = form.colSlabBarDia.numOrNull()
                )
                DesignCode.SBC -> SBCAdvancedColumn().designAdvancedColumn(
                    section, fcu, fy, axial, mx, my, length, ends,
                    form.colSlab, form.colHasCap, null, form.colCombo, placement,
                    isSeismicZone = form.colSeismicZone,
                    betaDns = form.colBetaDns.numOrNull() ?: 1.0,
                    exposure = form.colExposure,
                    slabDepthMm = form.colSlabDepth.numOrNull(),
                    slabBarDiameterMm = form.colSlabBarDia.numOrNull()
                )
                DesignCode.ACI -> ACIAdvancedColumn().designAdvancedColumn(
                    section, fcu, fy, axial, mx, my, length, ends,
                    form.colSlab, form.colHasCap, null, form.colCombo, placement,
                    isSeismicZone = form.colSeismicZone,
                    betaDns = form.colBetaDns.numOrNull() ?: 1.0,
                    slabDepth = form.colSlabDepth.numOrNull(),
                    slabBarDiameterMm = form.colSlabBarDia.numOrNull()
                )
            }
        }.onSuccess {
            columnResult = it
            columnResultSignature = signature
        }.onFailure { errorMessage = it.message?.let(LocaleHelper::pickLanguage) ?: "Column calculation failed" }
    }

    fun calculateSlab() {
        val signature = form.slabSignature()
        slabResult = null
        slabResultSignature = null
        runCatching {
            val supports = SlabSupportConditions(form.slEdge, form.slEdge, form.slEdge, form.slEdge)
            val type = when (form.slabKind) {
                SlabKind.SOLID -> SlabType.Solid(
                    thickness = form.slThickness.num("thickness"),
                    shortSpan = form.slSpan1.num("short span"),
                    longSpan = form.slSpan2.num("long span"),
                    supportConditions = supports
                )
                SlabKind.ONE_WAY -> SlabType.OneWay(
                    thickness = form.slThickness.num("thickness"),
                    span = form.slSpan1.num("span"),
                    width = form.slWidth.num("width"),
                    endCondition = form.slEdge,
                    atLeastTwoSpans = if (form.slTwoSpans) true else null,
                    adjacentSpansWithin20Percent = if (form.slAdjacentSpans) true else null
                )
                SlabKind.TWO_WAY -> SlabType.TwoWay(
                    thickness = form.slThickness.num("thickness"),
                    shortSpan = form.slSpan1.num("short span"),
                    longSpan = form.slSpan2.num("long span"),
                    supportConditions = supports,
                    dropPanel = form.slDropPanel,
                    columnCapital = form.slColCapital
                )
                SlabKind.HORDI -> SlabType.Hordi(
                    totalThickness = form.slThickness.num("total thickness"),
                    ribWidth = form.slRibWidth.num("rib width"),
                    ribSpacing = form.slRibSpacing.num("rib spacing"),
                    blockWidth = form.slBlockWidth.num("block width"),
                    blockHeight = form.slBlockHeight.num("block height"),
                    span = form.slSpan1.num("span"),
                    supportConditions = supports
                )
                SlabKind.WAFFLE -> SlabType.Waffle(
                    totalThickness = form.slThickness.num("total thickness"),
                    ribWidth = form.slRibWidth.num("rib width"),
                    ribDepth = form.slRibDepth.num("rib depth"),
                    ribSpacing = form.slRibSpacing.num("rib spacing"),
                    shortSpan = form.slSpan1.num("short span"),
                    longSpan = form.slSpan2.num("long span"),
                    supportConditions = supports,
                    analysisMomentKnMPerM = if (form.slWaffleMoment.isBlank()) null else form.slWaffleMoment.num("factored positive analysis moment kNm/m"),
                    adoptedEffectiveDepthMm = if (form.slWaffleD.isBlank()) null else form.slWaffleD.num("adopted effective depth d mm"),
                    adoptedSteelAreaMm2PerRib = if (form.slWaffleAs.isBlank()) null else form.slWaffleAs.num("adopted As mm2 per rib"),
                    analysisShearKnPerM = if (form.slWaffleVu.isBlank()) null else form.slWaffleVu.num("factored shear Vu at the same section, kN per metre of width")
                )
                SlabKind.POST_TENSIONED -> SlabType.PostTensioned(
                    thickness = form.slThickness.num("thickness"),
                    shortSpan = form.slSpan1.num("short span"),
                    longSpan = form.slSpan2.num("long span"),
                    tendonType = form.slTendon,
                    prestressForce = form.slPrestressForce.num("effective prestress force Pe per metre"),
                    eccentricity = form.slEccentricity.num("eccentricity"),
                    supportConditions = supports,
                    tendonAreaMm2PerM = if (form.slTendonArea.isBlank()) null else form.slTendonArea.num("tendon area mm2/m"),
                    tendonStrengthMpa = if (form.slTendonStrength.isBlank()) null else form.slTendonStrength.num("tendon strength fpu")
                )
                SlabKind.FLAT_PLATE -> SlabType.FlatPlate(
                    thickness = form.slThickness.num("thickness"),
                    panelLength = form.slSpan1.num("panel length"),
                    panelWidth = form.slSpan2.num("panel width"),
                    columnSize = form.slColumnSize.num("column size")
                )
                SlabKind.FLAT_SLAB -> SlabType.FlatSlab(
                    thickness = form.slThickness.num("thickness"),
                    dropPanelThickness = form.slDropThickness.num("drop panel thickness"),
                    // Metres on the page, millimetres in the type. The conversion and its reasons live in
                    // dropPanelSizeMm, which has a test.
                    dropPanelSize = dropPanelSizeMm(form.slDropSize),
                    panelLength = form.slSpan1.num("panel length"),
                    panelWidth = form.slSpan2.num("panel width"),
                    columnSize = form.slColumnSize.num("column size")
                )
                SlabKind.PRECAST -> SlabType.Precast(
                    thickness = form.slThickness.num("thickness"),
                    width = form.slWidth.num("width"),
                    length = form.slSpan1.num("length"),
                    toppingThickness = form.slTopping.num("topping thickness"),
                    prestressType = form.slPrestressType,
                    spanDirection = form.slPrecastSpan
                )
                // Carrier only: the cantilever has no SlabType of its own. Read by the SBC cantilever engine below, never by ECP or ACI.
                SlabKind.CANTILEVER -> SlabType.OneWay(
                    thickness = form.slThickness.num("thickness"),
                    span = form.slSpan1.num("cantilever length"),
                    width = form.slWidth.num("width"),
                    endCondition = EdgeCondition.FREE
                )
            }
            val fcu = form.slFcu.num("fcu")
            val fy = form.slFy.num("fy")
            val dead = form.slDead.num("dead load")
            val live = form.slLive.num("live load")
            require(form.slabKind != SlabKind.CANTILEVER || form.slabCode == DesignCode.SBC) {
                "Cantilever slab is implemented for SBC only on this page; choose SBC / الكابولي متاح لكود SBC فقط في هذه الصفحة"
            }
            when (form.slabCode) {
                DesignCode.ECP -> ECPAdvancedSlab().designSlab(
                    type, fcu, fy, dead, live, null, form.slabCombo,
                    requireEcpExposureClass(form.slExposureClass),
                    requireEcpDurabilityRow(form.slDurabilityRow),
                    // Deflection is optional: with the switch off nothing is declared, so the check does not run,
                    // prints no verdict, and the page is complete without it.
                    if (form.slDeflectionOn) EcpStripServiceability.Declarations(
                        sustainedLiveFraction = form.slSustainedLive.numOrNull(),
                        compressionSteelMm2 = form.slCompSteel.numOrNull(),
                        compressionSteelDepthMm = form.slCompSteelDepth.numOrNull(),
                        horizon = form.slHorizon,
                        attachedElements = form.slAttached,
                        finishesInstalledAt = form.slFinishesAt
                    ) else null
                )
                // SBC 304-CR-18 Table 20.6.1.3.1 gives cover by exposure condition and bar size, and the row is
                // now the one the reader picked above. The engines still have no default of their own: a caller that
                // names no row is refused, which is why this call site names one and cannot silently name none.
                DesignCode.SBC -> if (form.slabKind == SlabKind.CANTILEVER) {
                    val c = type as SlabType.OneWay
                    SBCAdvancedSlab().designCantileverKind(c.thickness, c.span, form.slSpan2.num("back span"), c.width, fcu, fy, dead, live, form.slabCombo, coverRow = form.slabCoverRow)
                } else SBCAdvancedSlab().designSlab(type, fcu, fy, dead, live, null, form.slabCombo, coverRow = form.slabCoverRow, hotClimateDeflectionFactor = form.slHotDeflection.num("hot-climate deflection multiplier"))
                DesignCode.ACI -> ACIAdvancedSlab(form.slabCoverRow).designSlab(type, fcu, fy, dead, live, null, form.slabCombo)
            }
        }.onSuccess {
            slabResult = it
            slabResultSignature = signature
        }.onFailure { errorMessage = it.message?.let(LocaleHelper::pickLanguage) ?: "Slab calculation failed" }
    }

    fun calculateFire() {
        val signature = form.fireSignature()
        fireResult = null
        fireResultSignature = null
        runCatching {
            FireResistanceInput(
                code = form.fireCode,
                elementType = form.fireElement,
                requiredRatingMinutes = form.fireRating.int("required rating"),
                coverMm = form.fireCover.num("cover"),
                sectionWidthMm = form.fireWidth.num("section width"),
                sectionDepthMm = form.fireDepth.num("section depth"),
                concreteStrengthMPa = form.fireFcu.num("concrete strength"),
                steelStrengthMPa = form.fireFy.num("steel strength"),
                reinforcementRatio = form.fireRho.num("reinforcement ratio")
            )
        }.mapCatching { FireResistanceDesign.design(it) }
            .onSuccess {
                fireResult = it
                fireResultSignature = signature
            }
            .onFailure { errorMessage = it.message?.let(LocaleHelper::pickLanguage) ?: "Fire resistance calculation failed" }
    }

    fun calculateDeep() {
        val signature = form.deepSignature()
        deepResult = null
        deepResultSignature = null
        runCatching {
            DeepBeamInput(
                code = form.deepCode,
                span = form.dSpan.num("span"),
                width = form.dWidth.num("width"),
                depth = form.dDepth.num("depth"),
                fcu = form.dFcu.num("fcu"),
                fy = form.dFy.num("fy"),
                deadLoad = form.dDead.num("dead load"),
                liveLoad = form.dLive.num("live load"),
                pointLoad = form.dPoint.num("point load"),
                clearCover = form.dCover.num("clear cover"),
                bearingPlateWidth = form.dBearing.num("bearing plate"),
                providedTieArea = form.dTieArea.num("tie area"),
                providedStirrupArea = 0.0,
                stirrupLegs = form.dStirrupLegs.num("stirrup legs").toInt(),
                stirrupBarDiaMm = form.dStirrupDia.num("stirrup bar"),
                stirrupSpacing = form.dStirrupSpacing.num("stirrup spacing"),
                isContinuous = form.deepContinuous
            )
        }.mapCatching { DeepBeamDesign().design(it) }
            .onSuccess {
                deepResult = it
                deepResultSignature = signature
            }
            .onFailure { errorMessage = it.message?.let(LocaleHelper::pickLanguage) ?: "Deep beam calculation failed" }
    }

    fun calculatePile() {
        val signature = form.pileSignature()
        pileResult = null
        pileResultSignature = null
        runCatching {
            PileGroupInput(
                pilesX = form.pNx.int("piles X"),
                pilesY = form.pNy.int("piles Y"),
                spacingX = form.pSx.num("spacing X"),
                spacingY = form.pSy.num("spacing Y"),
                pileDiameter = form.pDia.num("pile diameter"),
                pileLength = form.pLength.num("pile length"),
                pileCapacity = form.pCapacity.num("pile capacity"),
                verticalLoad = form.pLoad.num("vertical load"),
                momentX = form.pMx.num("moment X"),
                momentY = form.pMy.num("moment Y"),
                horizontalLoad = form.pH.num("horizontal load"),
                pileModulus = form.pModulus.num("pile modulus"),
                columnWidth = form.pColW.num("column width"),
                columnDepth = form.pColD.num("column depth"),
                allowableSettlement = form.pAllowSettle.num("allowable settlement")
            )
        }.mapCatching { PileGroupAnalysis().analyze(it) }
            .onSuccess {
                pileResult = it
                pileResultSignature = signature
            }
            .onFailure { errorMessage = it.message?.let(LocaleHelper::pickLanguage) ?: "Pile group analysis failed" }
    }

    fun calculateSettlement() {
        val signature = form.settlementSignature()
        settlementResult = null
        settlementResultSignature = null
        runCatching {
            SettlementInput(
                footingWidth = form.sWidth.num("footing width"),
                footingLength = form.sLength.num("footing length"),
                appliedPressure = form.sPressure.num("applied pressure"),
                elasticModulus = form.sModulus.num("elastic modulus"),
                poissonRatio = form.sPoisson.num("Poisson ratio"),
                influenceFactor = form.sInfluence.num("influence factor"),
                layerThickness = form.sLayer.num("layer thickness"),
                compressionIndex = form.sCc.num("compression index"),
                recompressionIndex = form.sCr.num("recompression index"),
                initialVoidRatio = form.sE0.num("initial void ratio"),
                initialEffectiveStress = form.sSigma0.num("initial effective stress"),
                preconsolidationPressure = form.sSigmaP.num("preconsolidation pressure"),
                coefficientOfConsolidation = form.sCv.num("coefficient of consolidation"),
                drainagePath = form.sDrainage.num("drainage path"),
                timeYears = form.sTime.num("time"),
                allowableSettlement = form.sAllowSettle.num("allowable settlement")
            )
        }.mapCatching { SettlementAnalysis().analyze(it) }
            .onSuccess {
                settlementResult = it
                settlementResultSignature = signature
            }
            .onFailure { errorMessage = it.message?.let(LocaleHelper::pickLanguage) ?: "Settlement analysis failed" }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.home_advanced_design), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            ScrollableTabRow(
                selectedTabIndex = moduleIndex,
                edgePadding = 12.dp
            ) {
                AdvancedModule.entries.forEachIndexed { index, module ->
                    Tab(
                        selected = moduleIndex == index,
                        onClick = { moduleIndex = index },
                        // Tagged so a case selects a tab and reads the selection back: the label is localized, and
                        // a case that taps the wrong tab types into fields the result it reads does not come from.
                        modifier = Modifier.testTag("adv_tab_" + module.name.lowercase()),
                        text = {
                            AppText(
                                if (com.civileg.app.ui.compose.components.common.isArabicUi()) module.titleAr else module.title,
                                fontWeight = if (moduleIndex == index) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { Spacer(Modifier.height(4.dp)) }
                when (AdvancedModule.entries[moduleIndex]) {
                    AdvancedModule.Beam ->                     beamContent(
                        form,
                        beamResult.takeIf { beamResultSignature == form.beamSignature() },
                        ::calculateBeam
                    )
                    AdvancedModule.Column ->                     columnContent(
                        form,
                        columnResult.takeIf { columnResultSignature == form.columnSignature() },
                        ::calculateColumn
                    )
                    AdvancedModule.Slab ->                     slabContent(
                        form,
                        slabResult.takeIf { slabResultSignature == form.slabSignature() },
                        ::calculateSlab
                    )
                    AdvancedModule.CompositeBeam ->                     compositeContent(
                        form,
                        compositeResult.takeIf { compositeResultSignature == form.compositeSignature() },
                        ::calculateComposite
                    )
                    AdvancedModule.FireResistance ->                     fireContent(
                        form,
                        fireResult.takeIf { fireResultSignature == form.fireSignature() },
                        ::calculateFire
                    )
                    AdvancedModule.DeepBeam ->                     deepContent(
                        form,
                        deepResult.takeIf { deepResultSignature == form.deepSignature() },
                        ::calculateDeep
                    )
                    AdvancedModule.PileGroup ->                     pileContent(
                        form,
                        pileResult.takeIf { pileResultSignature == form.pileSignature() },
                        ::calculatePile
                    )
                    AdvancedModule.Settlement ->                     settlementContent(
                        form,
                        settlementResult.takeIf { settlementResultSignature == form.settlementSignature() },
                        ::calculateSettlement
                    )
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

// ───────────────────────────── Advanced beam (ECP/SBC/ACI) ─────────────────────────────

private fun androidx.compose.foundation.lazy.LazyListScope.beamContent(
    form: AdvancedFormState,
    result: AdvancedBeamResult?,
    onCalculate: () -> Unit
) {
    item {
        SectionTitle("Advanced Beam Design", "تصميم كمرة متقدم")
        Spacer(Modifier.height(8.dp))
        CodeChips(
            options = DesignCode.entries,
            selected = form.beamCode,
            label = { it.name },
            onSelected = { form.beamCode = it }
        )
        Spacer(Modifier.height(8.dp))
        CodeChips(
            options = BeamKind.entries,
            selected = form.beamKind,
            label = { AdvancedLocale.loc(it.title) },
            onSelected = { form.beamKind = it }
        )
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("Clear span ln (m)", form.bSpan, Modifier.weight(1f)) { form.bSpan = it }
            NumField("Width (mm)", form.bWidth, Modifier.weight(1f)) { form.bWidth = it }
            NumField("Depth (mm)", form.bDepth, Modifier.weight(1f)) { form.bDepth = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("Column c1 along beam (mm, blank = width)", form.bSupportC1, Modifier.weight(1f)) { form.bSupportC1 = it }
            NumField("Column c2 across beam (mm, blank = width)", form.bSupportC2, Modifier.weight(1f)) { form.bSupportC2 = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("fcu (MPa)", form.bFcu, Modifier.weight(1f)) { form.bFcu = it }
            NumField("fy (MPa)", form.bFy, Modifier.weight(1f)) { form.bFy = it }
        }
    }
    item {
        // Table 4-11's class of the tension surface, the one input the Table 4-12 crack-width allowable comes from.
        // Nothing is selected until the engineer picks a class; with none the crack width is reported as not assessed.
        AppText(
            AdvancedLocale.loc(
                "\u2066Exposure class of the tension surface (Table 4-11): none selected means the crack width cannot be assessed / \u2067فئة التعرض لسطح الشد: بلا اختيار لا يمكن تقييم عرض الشروخ\u2069\u2069"
            )
        )
        Spacer(Modifier.height(6.dp))
        CodeChips(
            options = EcpExposureClass.entries,
            selected = form.bExposure,
            label = { it.number.toString() },
            onSelected = { form.bExposure = if (form.bExposure == it) null else it }
        )
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("Dead (kN/m)", form.bDead, Modifier.weight(1f)) { form.bDead = it }
            NumField("Live (kN/m)", form.bLive, Modifier.weight(1f)) { form.bLive = it }
        }
    }
    item {
        CodeChips(
            options = LoadCombination.entries.toList(),
            selected = form.beamCombo,
            label = { AdvancedLocale.combo(it.name) },
            onSelected = { form.beamCombo = it }
        )
    }
    item { CalculateButton(onCalculate) }
    result?.let { r ->
        // The crack width is one of the checks on this page, so the banner reads it. A width above the allowable is a
        // failure; a width that was never produced is an incomplete assessment, not a pass and not a failure.
        // A shear design that produced no strength is an incomplete assessment, not a pass and not a failure, which
        // is the same rule the crack width below follows.
        val shearIncomplete = r.shearResult.notComputed != null
        val structuralChecksPassed = r.flexureResult.isSafe &&
            (shearIncomplete || r.shearResult.isSafe) && r.deflectionCheck.isSafe
        val crack = r.crackWidthCheck
        val crackFails = crack != null && crack.isComputed && !crack.isSafe
        val crackIncomplete = crack == null || crack.isIncomplete
        item {
            StatusBanner(
                isSafe = structuralChecksPassed && !crackFails,
                incomplete = structuralChecksPassed && !crackFails && (crackIncomplete || shearIncomplete)
            )
        }
        item {
            ResultCard("\u2066Flexure / \u2067الانحناء\u2069\u2069") {
                val flex = r.flexureResult
                // A row whose demand is past the section's singly reinforced limit does not print a requirement: the
                // area is that limit. The label says so, and the demand, the limit moment and the excess sit beside
                // it, so the number cannot be read as the steel this section needs.
                val limitRow = flex.compressionSteelRequired
                // A refused row issues no steel: it says so, rather than printing "0 mm²" beside a label that names a
                // limit. The demand and the limit moment below are what a reader needs to see why.
                val issued = flex.astRequired > 0.0
                ResultRow(
                    when {
                        limitRow && !issued -> "Not issued - compression steel required"
                        limitRow -> "Singly reinforced limit"
                        else -> "As required"
                    },
                    if (limitRow && !issued) "-" else "%.0f mm²".format(flex.astRequired),
                    bold = true
                )
                if (limitRow) {
                    val demand = flex.demandMomentKnm
                    val limitMoment = flex.limitMomentKnm
                    if (demand != null && limitMoment != null) {
                        ResultRow("Demand", "%.1f kN·m".format(demand))
                        ResultRow("Limit moment", "%.1f kN·m".format(limitMoment))
                        ResultRow("Excess", "%.1f kN·m".format(demand - limitMoment))
                    }
                }
                ResultRow("As provided", "%.0f mm²".format(r.flexureResult.astProvided))
                ResultRow("Bars", if (r.flexureResult.numberOfBars > 0) "${r.flexureResult.numberOfBars}Ø${r.flexureResult.barDiameter.toInt()}" else "\u2066No bar layout - see the note / \u2067لا يوجد توزيع - راجع الملاحظات\u2069\u2069")
                ResultRow("Utilization", "%.2f".format(r.flexureResult.utilizationRatio))
            }
        }
        item {
            ResultCard("\u2066Shear / \u2067القص\u2069\u2069") {
                ResultRow("Stirrups", "Ø${r.shearResult.stirrupDiameter.toInt()} @ ${r.shearResult.stirrupSpacing.toInt()} mm", bold = true)
                val shearReason = r.shearResult.notComputed
                if (shearReason == null) {
                    ResultRow("Utilization", "%.2f".format(r.shearResult.utilizationRatio))
                } else {
                    ResultRow("Utilization", "\u2066Not run / \u2067لم يُشغَّل\u2069\u2069", bold = true)
                    ResultRow(
                        "Reason",
                        AdvancedLocale.loc("\u2066${shearReason.labelEn} / \u2067${shearReason.labelAr}\u2069\u2069")
                    )
                }
            }
        }
        item {
            ResultCard("\u2066Deflection / \u2067الترخيم\u2069\u2069") {
                if (r.deflectionCheck.allowableDeflection > 0.0) {
                    ResultRow("Calculated", "%.1f mm".format(r.deflectionCheck.calculatedDeflection), bold = true)
                    ResultRow("Allowable", "%.1f mm".format(r.deflectionCheck.allowableDeflection))
                }
                // The live-load share carries its own limit (Eq 4-76/4-77), so it gets its own row and its own
                // verdict instead of being folded into the total above it.
                if (r.deflectionCheck.liveLoadAllowable > 0.0) {
                    ResultRow("Live-load share", "%.2f mm / %.2f mm".format(r.deflectionCheck.liveLoadDeflection, r.deflectionCheck.liveLoadAllowable))
                    ResultRow("Live-load check", yesNo(r.deflectionCheck.liveLoadOk))
                }
                if (r.deflectionCheck.message.isNotBlank()) ResultRow("Note", r.deflectionCheck.message)
            }
        }
        r.crackWidthCheck?.let { cw ->
            item {
                ResultCard("\u2066Crack width / \u2067عرض الشقوق\u2069\u2069") {
                    val width = cw.calculatedWidth
                    val reason = cw.notComputed
                    if (cw.hasSpacing) {
                        // A spacing is not a width. When the governing code limits spacing (SBC 304-CR-18 and
                        // ACI 318-14 24.3.2), the card shows the spacing and the rule, and there is no width row.
                        ResultRow("Provided spacing", "%.0f mm".format(cw.spacingProvidedMm), bold = true)
                        ResultRow("Table limit", "%.0f mm".format(cw.spacingMaxMm))
                        ResultRow("Check passed?", yesNo(cw.isSafe))
                        ResultRow("Rule", cw.clause)
                        if (cw.codeReference.isNotBlank()) ResultRow("Basis", cw.codeReference)
                    } else if (width != null) {
                        ResultRow("Calculated", "%.3f mm".format(width), bold = true)
                        ResultRow("Allowable", "%.3f mm".format(cw.allowableWidth))
                        ResultRow("Check passed?", yesNo(cw.isSafe))
                    } else {
                        ResultRow("Calculated", "\u2066Not computed / \u2067لم يُحسب\u2069\u2069", bold = true)
                        if (reason != null) {
                            ResultRow(
                                "Reason",
                                AdvancedLocale.loc("\u2066${reason.labelEn} / \u2067${reason.labelAr}\u2069\u2069")
                            )
                        }
                    }
                    if (cw.clause.isNotBlank()) ResultRow("Basis", cw.clause)
                }
            }
        }
        item { NotesCard(r.warnings, r.codeNotes) }
    }
}

// ───────────────────────────── Advanced column (ECP/SBC/ACI) ─────────────────────────────

private fun androidx.compose.foundation.lazy.LazyListScope.columnContent(
    form: AdvancedFormState,
    result: AdvancedColumnResult?,
    onCalculate: () -> Unit
) {
    item {
        SectionTitle("Advanced Column Design", "تصميم عمود متقدم")
        Spacer(Modifier.height(8.dp))
        CodeChips(
            options = DesignCode.entries,
            selected = form.colCode,
            label = { it.name },
            onSelected = { form.colCode = it }
        )
    }
    // The column tab's fields are tagged because their labels are not unique on this page. NumField labels repeat
    // across tabs - "fy (MPa)" four times, "fcu (MPa)", "Width (mm)" and "Depth (mm)" three times each, and
    // "Steel fy (MPa)", "Span (m)", "Rib width (mm)", "Rib spacing (mm)", "Concrete f'c (MPa)" and "Allowable
    // settlement (mm)" twice - so a case that sets a field by its label types into whichever tab's field matches
    // first, and the column result it then reads was computed from numbers it never entered. Set these by tag.
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("Width (mm)", form.colWidth, Modifier.weight(1f).testTag("adv_col_width")) { form.colWidth = it }
            NumField("Depth (mm)", form.colDepth, Modifier.weight(1f).testTag("adv_col_depth")) { form.colDepth = it }
            NumField("Length (m)", form.colLength, Modifier.weight(1f).testTag("adv_col_length")) { form.colLength = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("fcu (MPa)", form.colFcu, Modifier.weight(1f).testTag("adv_col_fcu")) { form.colFcu = it }
            NumField("fy (MPa)", form.colFy, Modifier.weight(1f).testTag("adv_col_fy")) { form.colFy = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("Axial (kN)", form.colAxial, Modifier.weight(1f).testTag("adv_col_axial")) { form.colAxial = it }
            NumField("Mx (kN.m)", form.colMx, Modifier.weight(1f).testTag("adv_col_mx")) { form.colMx = it }
            NumField("My (kN.m)", form.colMy, Modifier.weight(1f).testTag("adv_col_my")) { form.colMy = it }
        }
    }
    // One arrow, and the closed state still says what is inside it: the end conditions, the bracing condition and
    // the slab are what a reader needs to know to read the result, so they are summarised on the header rather than
    // hidden behind it. This is the shape he rejected a plain collapsed section for.
    val advancedSummary = listOfNotNull(
        "${form.colTop.displayName}/${form.colBottom.displayName}",
        if (form.colCode == DesignCode.ECP) (if (form.colBracing == true) "braced" else "unbraced") else null,
        form.colSlab.displayName,
        form.colPosition?.let { columnPositionLabel(it) }
    ).joinToString(" \u00b7 ")
    item {
        CollapsibleCard(
            title = AdvancedLocale.loc("\u2066Ends, bracing and slab / \u2067الأطراف والتقييد والبلاطة\u2069\u2069"),
            subtitle = advancedSummary,
            initiallyExpanded = false
        ) {
        AppText(AdvancedLocale.loc("\u2066Top end / \u2067طرف أعلى\u2069\u2069"), style = MaterialTheme.typography.bodySmall)
        CodeChips(
            options = EndCondition.entries.toList(),
            selected = form.colTop,
            label = { it.displayName },
            onSelected = { form.colTop = it }
        )
        Spacer(Modifier.height(4.dp))
        AppText(AdvancedLocale.loc("\u2066Bottom end / \u2067طرف أسفل\u2069\u2069"), style = MaterialTheme.typography.bodySmall)
        CodeChips(
            options = EndCondition.entries.toList(),
            selected = form.colBottom,
            label = { it.displayName },
            onSelected = { form.colBottom = it }
        )
        CodeChips(
            options = ConnectedSlabType.entries.toList(),
            selected = form.colSlab,
            label = { it.displayName },
            onSelected = { form.colSlab = it }
        )
        Spacer(Modifier.height(4.dp))
        AppText(AdvancedLocale.loc("Column position"), style = MaterialTheme.typography.bodySmall)
        CodeChips(
            options = ColumnPosition.entries.toList(),
            selected = form.colPosition,
            label = { AdvancedLocale.loc(columnPositionLabel(it)) },
            onSelected = { form.colPosition = it }
        )
        if (form.colPosition != null && form.colPosition != ColumnPosition.INTERIOR) {
            Spacer(Modifier.height(4.dp))
            NumField("Free edge (mm)", form.colEdgeOffset, Modifier.fillMaxWidth()) { form.colEdgeOffset = it }
        }
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = form.colHasCap, role = Role.Switch, onValueChange = { form.colHasCap = it }), verticalAlignment = Alignment.CenterVertically) {
            AppText(AdvancedLocale.loc("\u2066Column cap / \u2067تاج عمود\u2069\u2069"), modifier = Modifier.weight(1f))
            Switch(checked = form.colHasCap, onCheckedChange = null)
        }
        Row(modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = form.colSeismicZone, role = Role.Switch, onValueChange = { form.colSeismicZone = it }), verticalAlignment = Alignment.CenterVertically) {
            AppText(AdvancedLocale.loc("\u2066Special moment frame column / \u2067عمود إطار مقاوم للزلازل\u2069\u2069"), modifier = Modifier.weight(1f))
            Switch(checked = form.colSeismicZone, onCheckedChange = null)
        }
        if (form.colCode == DesignCode.SBC) {
            Spacer(Modifier.height(4.dp))
            AppText(
                AdvancedLocale.loc("\u2066Exposure, SBC 304 Table 20.6.1.3.1 (decides the cover) / \u2067التعرض، جدول 20.6.1.3.1 (يحدد الغطاء)\u2069\u2069"),
                style = MaterialTheme.typography.bodySmall
            )
            CodeChips(
                options = SurfaceExposure.entries.toList(),
                selected = form.colExposure,
                label = { AdvancedLocale.loc(it.labelEn) },
                onSelected = { form.colExposure = it }
            )
        }
        if (form.colCode == DesignCode.ECP) {
            Spacer(Modifier.height(4.dp))
            AppText(
                AdvancedLocale.loc("\u2066Bracing condition (decides Tables 6-7 and 6-8) / \u2067حالة التقييد (تحدد الجدولين 6-7 و6-8)\u2069\u2069"),
                style = MaterialTheme.typography.bodySmall
            )
            CodeChips(
                options = listOf(true, false),
                selected = form.colBracing,
                label = {
                    if (it) "\u2066Braced / \u2067مقيد\u2069\u2069" else "\u2066Unbraced / \u2067غير مقيد\u2069\u2069"
                },
                onSelected = { form.colBracing = it }
            )
        }
    // The ECP cover inputs are the COLUMN's: they write form.colExposureClass and
    // form.colDurabilityRow, which the column design requires. They were rendered inside the slab tab,
    // so an ECP column refused for a missing exposure class whose only control was on another tab.
    if (form.colCode == DesignCode.ECP) {
        // ECP cover: the class of the tension surface (Table 4-11) and the environment row of Tables 2-21 to 2-23.
        // Both are chips of the print's own rows, and neither is preselected: a class nobody chose is a fabricated
        // input, and on a cover it stays silent because 40 mm looks plausible. The engine refuses until both are
        // chosen, and the sheet prints the table and the row the cover came from.
        Column(modifier = Modifier.fillMaxWidth()) {
            AppText(
                AdvancedLocale.loc("\u2066Cover: exposure class of the tension surface (Table 4-11) / \u2067الغطاء: قسم تعرض سطح الشد (جدول 4-11)\u2069\u2069"),
                style = MaterialTheme.typography.bodySmall
            )
            CodeChips(
                options = EcpExposureClass.entries.toList(),
                selected = form.colExposureClass,
                label = { "\u2066${it.number} - ${it.labelEn} / \u2067${it.labelAr}\u2069\u2069" },
                onSelected = { form.colExposureClass = it }
            )
            EcpDurabilityTable.entries.forEach { table ->
                Spacer(Modifier.height(6.dp))
                AppText(
                    AdvancedLocale.loc("\u2066Cover: Table ${table.number}, ${table.titleEn} / \u2067الغطاء: جدول ${table.number}، ${table.titleAr}\u2069\u2069"),
                    style = MaterialTheme.typography.bodySmall
                )
                CodeChips(
                    options = EcpDurabilityRow.entries.filter { it.table == table },
                    selected = form.colDurabilityRow,
                    label = { "\u2066${it.labelEn} - ${it.coverMm.toInt()} mm / \u2067${it.labelAr}\u2069\u2069" },
                    onSelected = { form.colDurabilityRow = it }
                )
            }
        }
    }
        // ACI and SBC have no bracing chip here because their engines take no such input: the second-order moment
        // they form is the nonsway one. Said rather than left to the absence of a control, because a reader who designs
        // a sway column on this page would otherwise read these numbers as a sway design's.
        if (form.colCode != DesignCode.ECP) {
            Spacer(Modifier.height(4.dp))
            AppText(
                stringResource(R.string.advanced_column_designed_as_nonsway),
                style = MaterialTheme.typography.bodySmall
            )
        }
        // The two parameters both engines accept and this page never offered. Shown only for the codes that take them,
        // beside the ECP bracing choice that is shown the same way. Blank leaves the engine's own default, which the
        // label names so the reader is not left guessing what a blank field means.
        if (form.colCode == DesignCode.SBC || form.colCode == DesignCode.ACI) {
            Spacer(Modifier.height(4.dp))
            NumField(
                "beta_dns, sustained / total axial (default 1.0)",
                form.colBetaDns,
                Modifier.fillMaxWidth().testTag("adv_col_beta_dns")
            ) { form.colBetaDns = it }
        }
        Spacer(Modifier.height(4.dp))
        // Asked for by all three doors: the punching check needs the slab it passes through, and it used to invent one
        // (200 mm on ECP and ACI, 250 mm on SBC). Left blank, the check reports that it was not evaluated instead.
        NumField(
            "Slab depth for punching (mm, required for a flat slab)",
            form.colSlabDepth,
            Modifier.fillMaxWidth().testTag("adv_col_slab_depth")
        ) { form.colSlabDepth = it }
        // The slab's bars are the second thing this page cannot know about the slab it punches through. Left blank, the
        // check runs on a Dia 20 and the card says that is what it assumed.
        NumField(
            "Slab bar diameter for punching (mm, blank assumes Dia 20)",
            form.colSlabBarDia,
            Modifier.fillMaxWidth().testTag("adv_col_slab_bar_dia")
        ) { form.colSlabBarDia = it }
        }
    }
    item {
        CodeChips(
            options = LoadCombination.entries.toList(),
            selected = form.colCombo,
            label = { AdvancedLocale.combo(it.name) },
            onSelected = { form.colCombo = it }
        )
    }
    item { CalculateButton(onCalculate) }
    result?.let { r ->
        item {
            // Tagged on the status card, which sits inside `result?.let`: it exists if and only if a design ran.
            // The Calculate button would answer the same question with whether the form was scrolled, which is the
            // defect the other pages are being cured of.
            ResultCard("\u2066Status / \u2067الحالة\u2069\u2069", modifier = Modifier.testTag("adv_result_status")) {
                ResultRow("Overall", "\u2066NOT FULLY CHECKED - the rows below name what did not run / \u2067لم يكتمل التحقق: الصفوف أدناه تسمّي ما لم يُحسب\u2069\u2069", bold = true)
                ResultRow("Reinforcement check", if (r.reinforcementResult.isSafe) "\u2066Passes engine check / \u2067يجتاز فحص المحرك\u2069\u2069" else "\u2066Fails engine check / \u2067لا يجتاز فحص المحرك\u2069\u2069")
                val secondOrderDelta = r.secondOrderDelta
                if (secondOrderDelta != null || !r.secondOrderStable) {
                    ResultRow(
                        "Second-order moment (1.4 x first-order limit)",
                        when {
                            !r.secondOrderStable -> "\u2066Design stops: Pu is not below 0.75 Pc, so no finite magnification factor exists and no capacity is shown / \u2067يتوقف التصميم: Pu ليس أقل من 0.75 Pc، فلا يوجد معامل تضخيم منته ولا قدرة تُعرض\u2069\u2069"
                            r.secondOrderOk -> "\u2066delta = %.2f, not above the 1.4 limit / \u2067معامل التضخيم %.2f لا يزيد عن حد 1.4\u2069\u2069".format(secondOrderDelta, secondOrderDelta)
                            else -> "\u2066delta = %.2f is above the 1.4 limit: fails / \u2067معامل التضخيم %.2f يزيد عن حد 1.4: لا يجتاز\u2069\u2069".format(secondOrderDelta, secondOrderDelta)
                        },
                        bold = true
                    )
                }
                ResultRow("Note", "\u2066Moment capacity is not validated for the actual bar positions / \u2067لم تُراجع قدرة العزم على مواضع الأسياخ الفعلية\u2069\u2069")
            }
        }
        if (r.secondOrderStable) {
            item {
                ResultCard("\u2066Capacity / \u2067القدرة\u2069\u2069") {
                    // The number is Eq 4-12-a's axial capacity at zero eccentricity, not the design capacity at the
                    // eccentricity entered, so it is named that way and the clause row states the limit of the domain with
                    // the entered e against it. A code whose engine forms that capacity without one equation (ACI, SBC)
                    // carries no clause and keeps the plain label.
                    val axialClause = r.axialCapacityClause
                    val axialLabel = if (axialClause.isNullOrBlank()) "Axial capacity"
                        else "\u2066Axial capacity at zero eccentricity / \u2067القدرة المحورية عند لامركزية صفر\u2069\u2069"
                    ResultRow(axialLabel, "%.0f kN".format(r.axialCapacity), bold = true)
                    if (!axialClause.isNullOrBlank()) {
                        ResultRow("\u2066Axial clause / \u2067بند القدرة المحورية\u2069\u2069", axialClause)
                    }
                    // A withheld row says so in words and carries the reason with it: a dash or a zero where a number
                    // used to be reads as a number that came out empty, and the reader cannot tell whether the page
                    // lost the figure or decided not to print it.
                    // The reader's language only: the engine carries the reason as a pair, so an Arabic page does not
                    // print an English paragraph above an Arabic one.
                    val withheld = if (com.civileg.app.ui.compose.components.common.isArabicUi())
                        r.momentCapacityWithheldAr else r.momentCapacityWithheldEn
                    if (withheld != null) {
                        ResultRow("Moment capacity X", "\u2066Not reported - see the reason below / \u2067لا تُعرض - راجع السبب أدناه\u2069\u2069")
                        ResultRow("Moment capacity Y", "\u2066Not reported - see the reason below / \u2067لا تُعرض - راجع السبب أدناه\u2069\u2069")
                        ResultRow("Why / \u2067السبب\u2069", withheld)
                    } else {
                        ResultRow("Moment capacity X", "%.1f kN.m".format(r.momentCapacityX))
                        ResultRow("Moment capacity Y", "%.1f kN.m".format(r.momentCapacityY))
                    }
                }
            }
        }
        item {
            // The confined zone a seismic column needs, when its code gives one. Absent on a column with no seismic
            // case and on ECP, whose zone the detailing object carries on its own path.
            r.seismicConfinementZone?.let { z ->
                ResultCard("\u2066Confined zone / \u2067منطقة الحصر\u2069\u2069") {
                    ResultRow("\u2066Length at each end, lo / \u2067طول المنطقة عند كل طرف\u2069\u2069", "%.0f mm".format(z.lengthMm), bold = true)
                    ResultRow("\u2066Tie spacing inside the zone / \u2067تباعد الكانات داخل المنطقة\u2069\u2069", "%.0f mm".format(z.spacingInZoneMm))
                    ResultRow("\u2066Tie spacing between the zones / \u2067تباعد الكانات بين المنطقتين\u2069\u2069", "%.0f mm".format(z.spacingOutsideMm))
                    ResultRow("\u2066Ties in each zone / \u2067عدد الكانات في كل منطقة\u2069\u2069", "%d".format(z.tiesInZone))
                    ResultRow("\u2066Clauses / \u2067البنود\u2069\u2069", z.reference)
                }
            }
            // Chapter 18: the special-moment-frame column limits. Always present after the engines formed them - a
            // member the chapter does not govern prints one row saying so, so a chapter that was not checked never
            // reads as one that passed.
            if (r.chapter18Checks.isNotEmpty()) {
                ResultCard("\u2066Chapter 18 / \u2067الباب 18\u2069\u2069") {
                    r.chapter18Checks.forEach { c ->
                        ResultRow(
                            c.name,
                            if (c.unit == "-" || c.unit.isEmpty()) "%.3f".format(c.calculated)
                            else "%.2f %s / limit %.2f %s".format(c.calculated, c.unit, c.limit, c.unit),
                            bold = !c.isSafe
                        )
                        ResultRow("  Check passed?", if (c.isSafe) "\u2066Yes / \u2067نعم\u2069\u2069" else "\u2066No / \u2067لا\u2069\u2069")
                        ResultRow("  Basis", c.codeRef)
                    }
                }
            }
            ResultCard("\u2066Slenderness / \u2067النحافة\u2069\u2069") {
                ResultRow("Effective length", "%.2f m".format(r.effectiveLength))
                ResultRow("Slenderness ratio", "%.1f".format(r.slendernessRatio), bold = true)
                ResultRow("Slender?", if (r.isSlender) "\u2066Yes / \u2067نعم\u2069\u2069" else "\u2066No / \u2067لا\u2069\u2069")
                // Which mechanism formed the length the ratio above is taken from. The page used to apply a 0.65 end
                // factor that is in neither route the clause permits, and a reader had no way to see which one it was.
                // The tables on the same clause are a permitted alternative and are not used here because choosing
                // between their case 1 and case 2 turns on whether the beams at the joint are at least as deep as the
                // column dimension, which this page does not collect; that reason stays here rather than on the card,
                // where it would be a paragraph among one-line rows.
                if (form.colCode == DesignCode.ECP) {
                    ResultRow(
                        "\u2066Effective length basis / \u2067أساس الطول الفعال\u2069\u2069",
                        stringResource(R.string.adv_col_he_basis)
                    )
                }
                // Which mechanism formed the length the ratio above is taken from, on the one code whose two doors could
                // disagree about it. ACI 318M-14 6.6.4.4.3 permits k = 1.0 for a nonsway member and recommends it for a
                // braced one, and the advanced page now returns exactly that, so the row states the mechanism instead of
                // leaving the reader to guess which route the number came from. The reason the other route is not used -
                // a lower k needs a frame analysis this page does not run - is on the row itself, in one sentence.
                if (form.colCode == DesignCode.ACI) {
                    ResultRow(
                        "\u2066Effective length basis / \u2067أساس الطول الفعال\u2069\u2069",
                        stringResource(R.string.adv_col_he_basis_aci)
                    )
                }
                r.secondOrderDelta?.let { ResultRow("Magnification factor delta", "%.3f".format(it)) }
                // The row names the mechanism the code on the page actually uses. SBC 304 6.6.4.5.1 and ACI 318
                // 6.6.4.5.1 magnify the first-order moment by delta, so "delta x M2" is what the number is. ECP does not
                // magnify that way: 6-4-5-2 adds Madd (Eq 6-36) and 6-38 makes the design moment the largest of M2,
                // M1 + Madd, M1 + Madd/2 and Pu e_min. A row labelled delta x M2 on an ECP page names an equation this
                // code does not have, and the delta row above it is absent for the same reason.
                val designMomentLabelX = if (form.colCode == DesignCode.ECP)
                    "\u2066Design moment X, largest of 6-38 / \u2067عزم التصميم X، أكبر قيمة من 6-38\u2069\u2069"
                else "Design moment X = delta x M2"
                val designMomentLabelY = if (form.colCode == DesignCode.ECP)
                    "\u2066Design moment Y, largest of 6-38 / \u2067عزم التصميم Y، أكبر قيمة من 6-38\u2069\u2069"
                else "Design moment Y = delta x M2"
                r.designMomentX?.let { ResultRow(designMomentLabelX, "%.1f kN.m".format(it), bold = true) }
                r.designMomentY?.let { ResultRow(designMomentLabelY, "%.1f kN.m".format(it), bold = true) }
            }
        }
        item {
            ResultCard("\u2066Reinforcement / \u2067التسليح\u2069\u2069") {
                ResultRow("As required", "%.0f mm²".format(r.reinforcementResult.astRequired), bold = true)
                ResultRow("As provided", "%.0f mm²".format(r.reinforcementResult.astProvided))
                ResultRow("Bars", if (r.reinforcementResult.numberOfBars > 0) "${r.reinforcementResult.numberOfBars}Ø${r.reinforcementResult.barDiameter.toInt()}" else "\u2066No bar layout - see the note / \u2067لا يوجد توزيع - راجع الملاحظات\u2069\u2069")
                // A ratio the engine could not form is a placeholder, not a number: read it through UtilizationDisplay
                // so a marked result prints n/a with the failed check named, and a measured ratio prints unchanged.
                val shownUtilization =
                    com.civileg.app.domain.calculations.utils.UtilizationDisplay
                        .displayRatio(r.reinforcementResult)
                ResultRow(
                    "Utilization",
                    shownUtilization?.let { "%.2f".format(it) }
                        ?: ("n/a - a check failed: " +
                            (com.civileg.app.domain.calculations.utils.UtilizationDisplay
                                .markerCheckName(r.reinforcementResult) ?: "check not named by the engine"))
                )
                r.longitudinalSteelCheck?.let { c ->
                    ResultRow("Longitudinal steel", "%.2f %% of Ag".format(c.ratioPercent), bold = true)
                    ResultRow("Maximum", "%.0f %% of Ag".format(c.limitPercent))
                    ResultRow("Check passed?", yesNo(c.isSafe))
                    ResultRow("Basis", c.clause)
                    }
            }
        }
        item {
            // The member's own quantities, from the one column takeoff the sheet also reads. A page that designs a member
            // and prints no quantity leaves the engineer to work it out from the bars, which is what the advanced page
            // did until now: its steel and concrete fields existed and no row read them. The unit is the member, not the
            // metre, because that is what a quantity is and what every other surface prints.
            if (r.steelKg > 0.0 || r.concreteM3 > 0.0) {
                ResultCard("\u2066Quantities / \u2067الكميات\u2069\u2069") {
                    if (r.steelKg > 0.0) {
                        ResultRow(
                            "\u2066Steel, this member / \u2067حديد هذا العنصر\u2069\u2069",
                            "%.1f kg".format(r.steelKg),
                            bold = true
                        )
                    }
                    if (r.concreteM3 > 0.0) {
                        ResultRow(
                            "\u2066Concrete, this member / \u2067خرسانة هذا العنصر\u2069\u2069",
                            "%.2f m\u00b3".format(r.concreteM3)
                        )
                    }
                }
            }
        }
        r.punchingCheck?.let { p ->
            item {
                ResultCard("\u2066Punching shear / \u2067القص الاختراقي\u2069\u2069") {
                    if (p.assessed) {
                        ResultRow("Applied", "%.1f kN".format(p.appliedShear))
                        ResultRow("Capacity", "%.1f kN".format(p.capacity), bold = true)
                        ResultRow("Critical perimeter", "%.0f mm".format(p.criticalPerimeter))
                        ResultRow("Check passed?", if (p.isSafe) "\u2066Yes / \u2067نعم\u2069\u2069" else "\u2066No / \u2067لا\u2069\u2069")
                    } else {
                        ResultRow("Not evaluated", p.note ?: "\u2066The check could not be evaluated / \u2067لم يُقيَّم الفحص\u2069\u2069", bold = true)
                    }
                    p.note?.takeIf { p.assessed }?.let { ResultRow("Basis", it) }
                }
            }
        }
        item { NotesCard(r.warnings, r.codeNotes) }
    }
}

private fun columnPositionLabel(position: ColumnPosition): String = when (position) {
    ColumnPosition.INTERIOR -> "Interior"
    ColumnPosition.EDGE -> "Edge"
    ColumnPosition.CORNER -> "Corner"
}

// ───────────────────────────── Composite beam ─────────────────────────────

private fun androidx.compose.foundation.lazy.LazyListScope.compositeContent(
    form: AdvancedFormState,
    result: CompositeBeamDesignResult?,
    onCalculate: () -> Unit
) {
    item {
        SectionTitle("Composite Steel–Concrete Beam", "كمرة مركبة من الصلب والخرسانة")
        CodeChips(
            options = CompositeDesignCode.entries,
            selected = form.compositeCode,
            label = { it.code },
            onSelected = { form.compositeCode = it }
        )
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Span (m)", form.cSpan, Modifier.weight(1f)) { form.cSpan = it }
            NumField("Beam spacing (m)", form.cSpacing, Modifier.weight(1f)) { form.cSpacing = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Slab thickness (mm)", form.cSlab, Modifier.weight(1f)) { form.cSlab = it }
            NumField("Steel depth (mm)", form.cSteelDepth, Modifier.weight(1f)) { form.cSteelDepth = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Steel area (mm²)", form.cSteelArea, Modifier.weight(1f)) { form.cSteelArea = it }
            NumField("Steel inertia (mm⁴)", form.cSteelInertia, Modifier.weight(1f)) { form.cSteelInertia = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Steel fy (MPa)", form.cSteelFy, Modifier.weight(1f)) { form.cSteelFy = it }
            NumField("Concrete f'c (MPa)", form.cFcu, Modifier.weight(1f)) { form.cFcu = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Live load (kPa)", form.cLive, Modifier.weight(1f)) { form.cLive = it }
            NumField("Superimposed DL (kPa)", form.cSuperDead, Modifier.weight(1f)) { form.cSuperDead = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Flange width (mm)", form.cFlangeWidth, Modifier.weight(1f)) { form.cFlangeWidth = it }
            NumField("Partial shear ratio", form.cPartial, Modifier.weight(1f)) { form.cPartial = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Flange thickness (0=derived)", form.cFlangeThickness, Modifier.weight(1f)) { form.cFlangeThickness = it }
            NumField("Web thickness (0=derived)", form.cWebThickness, Modifier.weight(1f)) { form.cWebThickness = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Deflection limit L/x", form.cDeflection, Modifier.weight(1f)) { form.cDeflection = it }
            NumField("Provided studs (0=auto)", form.cStuds, Modifier.weight(1f)) { form.cStuds = it }
        }
    }
    item { CalculateButton(onCalculate) }

    if (result != null) {
        item {
            StatusBanner(result.flexureOk && result.shearConnectionOk && result.deflectionOk)
        }
        item {
            ResultCard("\u2066Flexural design / \u2067التصميم للانحناء\u2069\u2069") {
                ResultRow("Effective width", "${fmt(result.effectiveWidthMm, 0)} mm")
                ResultRow("Design moment", "${fmt(result.designMomentKNm)} kN·m")
                ResultRow("Flexural capacity", "${fmt(result.flexuralCapacityKNm)} kN·m")
                ResultRow("Utilization", fmt(result.momentUtilization, 3))
                ResultRow("Concrete block depth", "${fmt(result.compressionBlockDepthMm, 0)} mm")
                ResultRow("Steel plastic moment", "${fmt(result.steelPlasticMomentKNm)} kN·m")
                ResultRow(
                    "Flange / web thickness",
                    "${fmt(result.flangeThicknessMm, 1)} / ${fmt(result.webThicknessMm, 1)} mm"
                )
            }
        }
        item {
            ResultCard("\u2066Shear connection / \u2067وصلة القص\u2069\u2069") {
                ResultRow("Stud capacity", "${fmt(result.shearStudCapacityKN)} kN")
                ResultRow("Required studs", "${result.requiredStuds}")
                ResultRow("Required rows", "${result.requiredStudRows}")
                ResultRow("Provided studs", "${result.providedStuds}")
            }
        }
        item {
            ResultCard("\u2066Serviceability / \u2067الحدود الخدمية\u2069\u2069") {
                ResultRow("Modular ratio", fmt(result.modularRatio, 2))
                ResultRow("Transformed inertia", "${fmt(result.transformedInertiaMm4, 0)} mm⁴")
                ResultRow("Deflection", "${fmt(result.deflectionMm)} mm")
                ResultRow("Limit", "${fmt(result.deflectionLimitMm)} mm")
            }
        }
        item { NotesCard(result.warnings, result.notes) }
    }
}

// ───────────────────────────── Fire resistance ────────────────────────────

private fun androidx.compose.foundation.lazy.LazyListScope.fireContent(
    form: AdvancedFormState,
    result: FireResistanceResult?,
    onCalculate: () -> Unit
) {
    item {
        SectionTitle("Fire Resistance (ISO 834)", "مقاومة الحريق وفق منحنى ISO 834")
        CodeChips(
            options = FireCode.entries,
            selected = form.fireCode,
            label = { it.label },
            onSelected = { form.fireCode = it }
        )
        Spacer(Modifier.height(6.dp))
        CodeChips(
            options = FireElementType.entries,
            selected = form.fireElement,
            label = { AdvancedLocale.loc(it.label) },
            onSelected = { form.fireElement = it }
        )
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Required rating (min)", form.fireRating, Modifier.weight(1f)) { form.fireRating = it }
            NumField("Cover (mm)", form.fireCover, Modifier.weight(1f)) { form.fireCover = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Section width (mm)", form.fireWidth, Modifier.weight(1f)) { form.fireWidth = it }
            NumField("Section depth (mm)", form.fireDepth, Modifier.weight(1f)) { form.fireDepth = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Concrete f'c (MPa)", form.fireFcu, Modifier.weight(1f)) { form.fireFcu = it }
            NumField("Steel fy (MPa)", form.fireFy, Modifier.weight(1f)) { form.fireFy = it }
        }
    }
    item { NumField("Reinforcement ratio ρ", form.fireRho, Modifier.fillMaxWidth()) { form.fireRho = it } }
    item { CalculateButton(onCalculate) }

    if (result != null) {
        item { StatusBanner(result.coverOk && result.dimensionOk && result.ratingOk) }
        item {
            ResultCard("\u2066Fire performance / \u2067الأداء تحت الحريق\u2069\u2069") {
                ResultRow("Required rating", "${result.requiredRatingMinutes} min")
                ResultRow("Achieved rating", "${result.achievedRatingMinutes} min")
                // The gas temperature of the standard fire, named as such. The three rows that used to follow -
                // concrete strength factor, reduced concrete strength, reduced steel strength - were derived from
                // this number as if it were the member's own temperature, which it is not.
                ResultRow("ISO 834 gas temperature", "${fmt(result.iso834TemperatureC, 0)} °C")
            }
        }
        item {
            ResultCard("\u2066Detailing limits / \u2067حدود التفاصيل\u2069\u2069") {
                ResultRow("Minimum cover", "${fmt(result.minimumCoverMm, 0)} mm")
                ResultRow("Actual cover", "${fmt(result.actualCoverMm, 0)} mm")
                ResultRow("Minimum dimension", "${fmt(result.minimumDimensionMm, 0)} mm")
                ResultRow("Actual minimum dimension", "${fmt(result.actualMinimumDimensionMm, 0)} mm")
            }
        }
        item { NotesCard(result.warnings, result.notes) }
    }
}

// ───────────────────────────── Deep beam ─────────────────────────────────

private fun androidx.compose.foundation.lazy.LazyListScope.deepContent(
    form: AdvancedFormState,
    result: DeepBeamResult?,
    onCalculate: () -> Unit
) {
    item {
        SectionTitle("Deep Beam (Strut-and-Tie)", "كمرة عميقة (Strut-and-Tie)")
        CodeChips(
            options = DeepBeamCode.entries,
            selected = form.deepCode,
            label = { "${it.displayName} · ${it.version}" },
            onSelected = { form.deepCode = it }
        )
    }
    item {
        Row(modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = form.deepContinuous, role = Role.Switch, onValueChange = { form.deepContinuous = it }), verticalAlignment = Alignment.CenterVertically) {
            AppText(AdvancedLocale.loc("\u2066Continuous beam / \u2067كمرة مستمرة\u2069\u2069"), modifier = Modifier.weight(1f))
            Switch(checked = form.deepContinuous, onCheckedChange = null)
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Span (m)", form.dSpan, Modifier.weight(1f)) { form.dSpan = it }
            NumField("Width (mm)", form.dWidth, Modifier.weight(1f)) { form.dWidth = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Depth (mm)", form.dDepth, Modifier.weight(1f)) { form.dDepth = it }
            NumField("Clear cover (mm)", form.dCover, Modifier.weight(1f)) { form.dCover = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("fcu (MPa)", form.dFcu, Modifier.weight(1f)) { form.dFcu = it }
            NumField("fy (MPa)", form.dFy, Modifier.weight(1f)) { form.dFy = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Dead load (kN/m)", form.dDead, Modifier.weight(1f)) { form.dDead = it }
            NumField("Live load (kN/m)", form.dLive, Modifier.weight(1f)) { form.dLive = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Point load (kN)", form.dPoint, Modifier.weight(1f)) { form.dPoint = it }
            NumField("Bearing plate (mm)", form.dBearing, Modifier.weight(1f)) { form.dBearing = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Tie area provided (mm²)", form.dTieArea, Modifier.weight(1f)) { form.dTieArea = it }
            NumField("Stirrup legs", form.dStirrupLegs, Modifier.weight(1f)) { form.dStirrupLegs = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Stirrup bar (mm)", form.dStirrupDia, Modifier.weight(1f)) { form.dStirrupDia = it }
            NumField("Stirrup spacing (mm)", form.dStirrupSpacing, Modifier.weight(1f)) { form.dStirrupSpacing = it }
        }
    }
    item { CalculateButton(onCalculate) }

    if (result != null) {
        item { StatusBanner(result.isSafe) }
        item {
            ResultCard("\u2066Analysis / \u2067التحليل\u2069\u2069") {
                ResultRow(
                    "\u2066Factored load wu / \u2067الحمل المصمم wu\u2069\u2069",
                    "${result.loadPair} = ${fmt(result.factoredLoad)} kN/m"
                )
                ResultRow("Classification ln/h", fmt(result.spanToDepthRatio, 2))
                ResultRow("Limit", fmt(result.spanToDepthLimit, 2))
                ResultRow("Deep beam", yesNo(result.isDeepBeam))
                ResultRow("Factored moment", "${fmt(result.factoredMoment)} kN·m")
                ResultRow("Factored shear", "${fmt(result.factoredShear)} kN")
                ResultRow("Strut angle", "${fmt(result.strutAngleDeg, 1)}°")
                ResultRow("Strut force", "${fmt(result.strutForce)} kN")
                ResultRow("Strut capacity", "${fmt(result.strutCapacity)} kN")
            }
        }
        item {
            ResultCard("\u2066Reinforcement / \u2067التسليح\u2069\u2069") {
                ResultRow("Tie force", "${fmt(result.tieForce)} kN")
                ResultRow("Tie area required", "${fmt(result.tieAreaRequired, 0)} mm²")
                ResultRow("Tie area provided", "${fmt(result.tieAreaProvided, 0)} mm²")
                ResultRow("Minimum reinforcement", "${fmt(result.minimumReinforcement, 0)} mm²")
                ResultRow("Shear capacity", "${fmt(result.shearCapacity)} kN")
                ResultRow("Bearing stress", "${fmt(result.bearingStress)} MPa")
                ResultRow("Bearing capacity", "${fmt(result.bearingCapacity)} MPa")
            }
        }
        item { ChecksCard(result.checks.map { UiCheck(it.name, it.calculated, it.limit, it.unit, it.passed, it.labelA, it.labelB) }) }
        item { NotesCard(result.warnings, result.notes) }
    }
}

// ───────────────────────────── Pile group ─────────────────────────────────

private fun androidx.compose.foundation.lazy.LazyListScope.pileContent(
    form: AdvancedFormState,
    result: PileGroupResult?,
    onCalculate: () -> Unit
) {
    item {
        SectionTitle("Pile Group (Rigid Cap)", "مجموعة خوازيق بقاعدة صلبة")
        AppText(
            "Converse–Labarre efficiency and rigid-cap load distribution",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Piles X", form.pNx, Modifier.weight(1f)) { form.pNx = it }
            NumField("Piles Y", form.pNy, Modifier.weight(1f)) { form.pNy = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Spacing X (mm)", form.pSx, Modifier.weight(1f)) { form.pSx = it }
            NumField("Spacing Y (mm)", form.pSy, Modifier.weight(1f)) { form.pSy = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Pile diameter (mm)", form.pDia, Modifier.weight(1f)) { form.pDia = it }
            NumField("Pile length (m)", form.pLength, Modifier.weight(1f)) { form.pLength = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Pile capacity (kN)", form.pCapacity, Modifier.weight(1f)) { form.pCapacity = it }
            NumField("Vertical load (kN)", form.pLoad, Modifier.weight(1f)) { form.pLoad = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Mx (kN·m)", form.pMx, Modifier.weight(1f)) { form.pMx = it }
            NumField("My (kN·m)", form.pMy, Modifier.weight(1f)) { form.pMy = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Horizontal load (kN)", form.pH, Modifier.weight(1f)) { form.pH = it }
            NumField("Pile modulus (MPa)", form.pModulus, Modifier.weight(1f)) { form.pModulus = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Column width (mm)", form.pColW, Modifier.weight(1f)) { form.pColW = it }
            NumField("Column depth (mm)", form.pColD, Modifier.weight(1f)) { form.pColD = it }
        }
    }
    item { NumField("Allowable settlement (mm)", form.pAllowSettle, Modifier.fillMaxWidth()) { form.pAllowSettle = it } }
    item { CalculateButton(onCalculate) }

    if (result != null) {
        item {
            StatusBanner(
                isSafe = result.isSafe,
                incomplete = form.pH.toDoubleOrNull()?.let { it > 0.0 } == true
            )
        }
        item {
            ResultCard("\u2066Group capacity / \u2067قدرة المجموعة\u2069\u2069") {
                ResultRow("Number of piles", "${result.numberOfPiles}")
                ResultRow("Efficiency Eg", fmt(result.efficiency, 3))
                ResultRow("Group capacity", "${fmt(result.groupCapacity)} kN")
                ResultRow("Average pile load", "${fmt(result.averagePileLoad)} kN")
                ResultRow("Maximum pile load", "${fmt(result.maxPileLoad)} kN")
                ResultRow("Minimum pile load", "${fmt(result.minPileLoad)} kN")
                ResultRow("Max utilization", fmt(result.maxPileUtilization, 3))
            }
        }
        item {
            ResultCard("\u2066Cap and settlement / \u2067القاعدة والهبوط\u2069\u2069") {
                ResultRow("Cap moment Mx", "${fmt(result.capMomentX)} kN·m")
                ResultRow("Cap moment My", "${fmt(result.capMomentY)} kN·m")
                ResultRow("Interaction factor", fmt(result.interactionFactor, 3))
                ResultRow("Group settlement factor", fmt(result.groupSettlementFactor, 3))
                ResultRow("Single pile settlement", "${fmt(result.singlePileSettlement)} mm")
                ResultRow("Group settlement", "${fmt(result.groupSettlement)} mm")
                ResultRow("Allowable settlement", "${fmt(result.allowableSettlement)} mm")
            }
        }
        item { ChecksCard(result.checks.map { UiCheck(it.name, it.calculated, it.limit, it.unit, it.passed) }) }
        item { NotesCard(result.warnings, result.notes) }
    }
}

// ───────────────────────────── Settlement ─────────────────────────────────

private fun androidx.compose.foundation.lazy.LazyListScope.settlementContent(
    form: AdvancedFormState,
    result: SettlementResult?,
    onCalculate: () -> Unit
) {
    item {
        SectionTitle("Settlement (Elastic + Consolidation)", "الهبوط (مرن + انضغاطي)")
        AppText(
            "Immediate elastic settlement and 1-D consolidation with time rate",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Footing width B (m)", form.sWidth, Modifier.weight(1f)) { form.sWidth = it }
            NumField("Footing length L (m)", form.sLength, Modifier.weight(1f)) { form.sLength = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Pressure q (kPa)", form.sPressure, Modifier.weight(1f)) { form.sPressure = it }
            NumField("Elastic modulus Es (MPa)", form.sModulus, Modifier.weight(1f)) { form.sModulus = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Poisson ν", form.sPoisson, Modifier.weight(1f)) { form.sPoisson = it }
            NumField("Influence factor Is", form.sInfluence, Modifier.weight(1f)) { form.sInfluence = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Layer thickness H (m)", form.sLayer, Modifier.weight(1f)) { form.sLayer = it }
            NumField("Compression index Cc", form.sCc, Modifier.weight(1f)) { form.sCc = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Recompression Cr (0=0.1Cc)", form.sCr, Modifier.weight(1f)) { form.sCr = it }
            NumField("Initial void ratio e0", form.sE0, Modifier.weight(1f)) { form.sE0 = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("σ'0 (kPa)", form.sSigma0, Modifier.weight(1f)) { form.sSigma0 = it }
            NumField("σ'p (kPa, 0=none)", form.sSigmaP, Modifier.weight(1f)) { form.sSigmaP = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("cv (m²/year)", form.sCv, Modifier.weight(1f)) { form.sCv = it }
            NumField("Drainage path Hd (m)", form.sDrainage, Modifier.weight(1f)) { form.sDrainage = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Time (years)", form.sTime, Modifier.weight(1f)) { form.sTime = it }
            NumField("Allowable settlement (mm)", form.sAllowSettle, Modifier.weight(1f)) { form.sAllowSettle = it }
        }
    }
    item { CalculateButton(onCalculate) }

    if (result != null) {
        item { StatusBanner(result.isSafe) }
        item {
            ResultCard("\u2066Settlement / \u2067الهبوط\u2069\u2069") {
                ResultRow("Immediate settlement", "${fmt(result.immediateSettlement)} mm")
                ResultRow("Consolidation settlement", "${fmt(result.consolidationSettlement)} mm")
                ResultRow("Total settlement", "${fmt(result.totalSettlement)} mm")
                ResultRow("Allowable settlement", "${fmt(result.allowableSettlement)} mm")
                ResultRow("Stress increase", "${fmt(result.stressIncrease)} kPa")
                ResultRow("Consolidation applicable", yesNo(result.isConsolidationApplicable))
            }
        }
        item {
            ResultCard("\u2066Time rate / \u2067معدل الهبوط الزمني\u2069\u2069") {
                ResultRow("Degree of consolidation U", "${fmt(result.degreeOfConsolidation * 100.0, 1)} %")
                ResultRow("Settlement at time t", "${fmt(result.settlementAtTime)} mm")
                ResultRow("Time for 90% consolidation", "${fmt(result.timeFor90Consolidation)} years")
            }
        }
        item { ChecksCard(result.checks.map { UiCheck(it.name, it.calculated, it.limit, it.unit, it.passed) }) }
        item { NotesCard(result.warnings, result.notes) }
    }
}

// ───────────────────────────── Shared UI ─────────────────────────────────

// ───────────────────────────── Advanced slab (ECP/SBC/ACI) ─────────────────────────────

/**
 * Edges offered for a ribbed (Hordi) span. A fixed edge is left out because the rib engine cannot
 * honour one: it refuses the span by name rather than designing a different support condition, and
 * the refusal stays in the engine as the backstop for any other route into it (a stale selection
 * carried over when the kind is switched).
 */
internal fun edgeOptionsForRibbedSpan(): List<EdgeCondition> =
    EdgeCondition.entries.filter { it != EdgeCondition.FIXED }

private enum class SlabKind(val title: String, val titleAr: String) {
    SOLID("Solid", "مصمتة"),
    ONE_WAY("One-Way", "أحادية الاتجاه"),
    TWO_WAY("Two-Way", "ثنائية الاتجاه"),
    HORDI("Hordi", "هوردي"),
    WAFFLE("Waffle", "وافل"),
    POST_TENSIONED("Post-Tensioned", "لاحقة الإجهاد"),
    FLAT_PLATE("Flat Plate", "لاكمرية"),
    FLAT_SLAB("Flat Slab", "فلات سلاب بإسقاطات"),
    PRECAST("Precast", "سابقة الصب"),
    CANTILEVER("Cantilever", "كابولي")
}

/** Kinds whose SBC engine reads the entered strength as the f'c cylinder strength (no cube conversion), like the solid slab page. */
private val sbcCylinderSlabKinds = setOf(SlabKind.ONE_WAY, SlabKind.TWO_WAY, SlabKind.CANTILEVER, SlabKind.POST_TENSIONED, SlabKind.PRECAST)

private fun androidx.compose.foundation.lazy.LazyListScope.slabContent(
    form: AdvancedFormState,
    result: AdvancedSlabResult?,
    onCalculate: () -> Unit
) {
    item {
        SectionTitle("Advanced Slab Design", "تصميم بلاطة متقدم")
        Spacer(Modifier.height(8.dp))
        CodeChips(
            options = DesignCode.entries,
            selected = form.slabCode,
            label = { if (form.slabKind == SlabKind.WAFFLE && it == DesignCode.ACI) "ACI 318 evaluated from SBC 304 text" else it.name },
            onSelected = { form.slabCode = it }
        )
        Spacer(Modifier.height(8.dp))
        CodeChips(
            options = SlabKind.entries,
            selected = form.slabKind,
            label = { if (com.civileg.app.utils.LocaleHelper.isArabic()) it.titleAr else it.title },
            onSelected = { form.slabKind = it }
        )
        // The exposure, because the cover is a table value and not a constant: SBC 304-CR-18 Table 20.6.1.3.1 gives
        // it by exposure condition, member and bar size. The ECP page reads its cover from its own durability inputs.
        if (form.slabCode != DesignCode.ECP) {
            Spacer(Modifier.height(8.dp))
            AppText(
                if (com.civileg.app.utils.LocaleHelper.isArabic()) "التعرض والغطاء الخرساني" else "Exposure and concrete cover"
            )
            Spacer(Modifier.height(4.dp))
            CodeChips(
                options = SBCAdvancedSlab.SbcCoverRow.entries,
                selected = form.slabCoverRow,
                label = { row ->
                    val member = if (com.civileg.app.utils.LocaleHelper.isArabic()) row.memberAr else row.memberEn
                    "${row.coverMm.toInt()} mm - $member"
                },
                onSelected = { form.slabCoverRow = it }
            )
            Spacer(Modifier.height(4.dp))
            AppText(form.slabCoverRow.noteEn)
            Spacer(Modifier.height(4.dp))
        }
        // ECP: the class of the tension surface and the durability row, both of the print's own rows and neither
        // preselected. The design refuses until both are chosen, which is the same rule the column door follows.
        if (form.slabCode == DesignCode.ECP) {
            Spacer(Modifier.height(8.dp))
            AppText("Exposure class of the tension surface, ECP 203-2025 Table 4-11")
            Spacer(Modifier.height(4.dp))
            CodeChips(
                options = EcpExposureClass.entries,
                selected = form.slExposureClass,
                label = { c -> "${c.number} - " + if (com.civileg.app.utils.LocaleHelper.isArabic()) c.labelAr else c.labelEn },
                onSelected = { form.slExposureClass = it }
            )
            EcpDurabilityTable.entries.forEach { table ->
                Spacer(Modifier.height(6.dp))
                AppText(
                    "Cover: Table ${table.number}, " + if (com.civileg.app.utils.LocaleHelper.isArabic()) table.titleAr else table.titleEn,
                    style = MaterialTheme.typography.bodySmall
                )
                CodeChips(
                    options = EcpDurabilityRow.entries.filter { it.table == table },
                    selected = form.slDurabilityRow,
                    label = { row -> "${row.coverMm.toInt()} mm - " + if (com.civileg.app.utils.LocaleHelper.isArabic()) row.labelAr else row.labelEn },
                    onSelected = { form.slDurabilityRow = it }
                )
            }
        }
    }
    if (form.slabCode == DesignCode.SBC) {
        // SBC 304 18.12 governs a slab acting as a diaphragm in SDC D, E or F, and this page has no seismic design
        // category input. The line names the clause, what would switch it on, and the two checks the page therefore
        // does not do - 18.12.9 diaphragm shear and the 18.12.7.2 cap on bonded-tendon stress - so a reader knows what
        // to do outside the page instead of only that nothing here applies.
        item {
            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                AppTextBlock("\u2066SBC 304 18.12 applies to a slab acting as a diaphragm in seismic design category D, E or F. This page does not compute the seismic design category, so the diaphragm provisions are not applied to this result, and two of them are checked nowhere on this page: the diaphragm shear strength of 18.12.9, and the 420 MPa cap of 18.12.7.2 on the stress in bonded tendons. Both have to be done outside this page. / \u2067يطبق البند 18.12 من SBC 304 على البلاطة التي تعمل كحجاب في فئة التصميم الزلزالي D أو E أو F. هذه الصفحة لا تحسب فئة التصميم الزلزالي، ولذلك لا تطبق اشتراطات الحجاب على هذه النتيجة، وفحصان منها لا يجريان في أي موضع في هذه الصفحة: مقاومة القص للحجاب طبقاً للبند 18.12.9، وحد 420 ميجاباسكال في البند 18.12.7.2 على الإجهاد في الكابلات الملتصقة. ويجب إجراؤهما خارج هذه الصفحة.\u2069\u2069",
                    modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField(if ((form.slabKind == SlabKind.WAFFLE && form.slabCode != DesignCode.ECP) || (form.slabCode == DesignCode.SBC && form.slabKind in sbcCylinderSlabKinds)) "f'c cylinder (MPa), entered directly" else "fcu (MPa)", form.slFcu, Modifier.weight(1f)) { form.slFcu = it }
            NumField("fy (MPa)", form.slFy, Modifier.weight(1f)) { form.slFy = it }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("Dead (kN/m²)", form.slDead, Modifier.weight(1f)) { form.slDead = it }
            NumField("Live (kN/m²)", form.slLive, Modifier.weight(1f)) { form.slLive = it }
        }
    }
    if (form.slabCode == DesignCode.ECP) {
        item {
            SectionTitle("Serviceability (deflection, optional)", "الخدمة (الترخيم، اختياري)")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .toggleable(
                        value = form.slDeflectionOn,
                        role = Role.Switch,
                        onValueChange = { form.slDeflectionOn = it }
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Switch(checked = form.slDeflectionOn, onCheckedChange = null)
                AppText(AdvancedLocale.loc("Compute the deflection check"))
            }
        }
        // The declaration fields only exist while the optional check is on, so a page that leaves it off asks for
        // nothing and reports nothing.
        if (form.slDeflectionOn) {
            item {
                Spacer(Modifier.height(8.dp))
                NumField("Sustained live fraction (0 to 1)", form.slSustainedLive, Modifier.fillMaxWidth()) { form.slSustainedLive = it }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Compression steel As' (mm²/m), 0 = declared none", form.slCompSteel, Modifier.weight(1f)) { form.slCompSteel = it }
                    NumField("Compression steel depth d' (mm)", form.slCompSteelDepth, Modifier.weight(1f)) { form.slCompSteelDepth = it }
                }
                Spacer(Modifier.height(8.dp))
                AppText(AdvancedLocale.loc("Load duration for long-term deflection"))
                Spacer(Modifier.height(4.dp))
                CodeChips(
                    options = listOf<EcpStripServiceability.Duration?>(null) + EcpStripServiceability.Duration.entries,
                    selected = form.slHorizon,
                    label = { if (it == null) AdvancedLocale.loc("Not declared") else AdvancedLocale.loc(durationLabel(it)) },
                    onSelected = { form.slHorizon = it }
                )
                Spacer(Modifier.height(8.dp))
                AppText(AdvancedLocale.loc("Attached elements"))
                Spacer(Modifier.height(4.dp))
                CodeChips(
                    options = listOf<EcpStripServiceability.AttachedElements?>(null) + EcpStripServiceability.AttachedElements.entries,
                    selected = form.slAttached,
                    label = { if (it == null) AdvancedLocale.loc("Not declared") else AdvancedLocale.loc(attachedLabel(it)) },
                    onSelected = { form.slAttached = it }
                )
                val attached = form.slAttached
                if (attached != null && attached != EcpStripServiceability.AttachedElements.NONE) {
                    Spacer(Modifier.height(8.dp))
                    AppText(AdvancedLocale.loc("Finishes installation time"))
                    Spacer(Modifier.height(4.dp))
                    CodeChips(
                        options = listOf<EcpStripServiceability.Duration?>(null) + EcpStripServiceability.Duration.entries,
                        selected = form.slFinishesAt,
                        label = { if (it == null) AdvancedLocale.loc("Not declared") else AdvancedLocale.loc(durationLabel(it)) },
                        onSelected = { form.slFinishesAt = it }
                    )
                }
            }
        }
    }
    if (form.slabCode == DesignCode.SBC && (form.slabKind == SlabKind.FLAT_PLATE || form.slabKind == SlabKind.HORDI)) {
        item {
            NumField("\u2066Hot-climate deflection multiplier / \u2067معامل الترخيم للمناخ الحار\u2069\u2069", form.slHotDeflection, Modifier.fillMaxWidth()) { form.slHotDeflection = it }
            AppText(AdvancedLocale.loc("\u2066This is the engineer's choice for hot climate, not a code clause / \u2067هذا اختيار المهندس للمناخ الحار وليس اشتراطاً من الكود\u2069\u2069"))
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("Thickness (mm)", form.slThickness, Modifier.weight(1f)) { form.slThickness = it }
            when (form.slabKind) {
                SlabKind.ONE_WAY ->
                    NumField("Width (m)", form.slWidth, Modifier.weight(1f)) { form.slWidth = it }
                SlabKind.PRECAST ->
                    NumField(
                        if (form.slPrecastSpan == PrecastSpanDirection.LENGTH) "Width (m), loaded direction" else "Width (m), span direction",
                        form.slWidth, Modifier.weight(1f)
                    ) { form.slWidth = it }
                else ->
                    NumField(
                        if (form.slabKind == SlabKind.FLAT_PLATE || form.slabKind == SlabKind.FLAT_SLAB) "Panel length (m)"
                        else if (form.slabKind == SlabKind.CANTILEVER) "Cantilever length (m)" else "Short span (m)",
                        form.slSpan1, Modifier.weight(1f)
                    ) { form.slSpan1 = it }
            }
        }
    }
    if (form.slabKind == SlabKind.ONE_WAY && form.slabCode == DesignCode.SBC && form.slEdge == EdgeCondition.CONTINUOUS) {
        // The two conditions of SBC 304-CR-18 6.5.1 the page cannot compute, sitting under the continuity control they
        // belong to. They are SBC-only, so the ECP and ACI lanes do not grow a field their engines never read.
        item {
            AppText(
                AdvancedLocale.loc("\u2066Table 6.5.2 conditions, SBC 304 6.5.1 / شروط جدول 6.5.2\u2069"),
                style = MaterialTheme.typography.bodySmall
            )
        }
        item {
            Row(modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = form.slTwoSpans, role = Role.Switch, onValueChange = { form.slTwoSpans = it }), verticalAlignment = Alignment.CenterVertically) {
                AppText(AdvancedLocale.loc("\u2066(d) At least two spans / (د) بحران على الأقل\u2069"), modifier = Modifier.weight(1f))
                Switch(checked = form.slTwoSpans, onCheckedChange = null)
            }
        }
        item {
            Row(modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = form.slAdjacentSpans, role = Role.Switch, onValueChange = { form.slAdjacentSpans = it }), verticalAlignment = Alignment.CenterVertically) {
                AppText(AdvancedLocale.loc("\u2066(e) Adjacent spans within 20 per cent / (هـ) بحران متجاوران بفارق لا يزيد على 20%\u2069"), modifier = Modifier.weight(1f))
                Switch(checked = form.slAdjacentSpans, onCheckedChange = null)
            }
        }
    }
    if (form.slabKind != SlabKind.ONE_WAY && form.slabKind != SlabKind.PRECAST) {
        item {
            NumField(
                if (form.slabKind == SlabKind.FLAT_PLATE || form.slabKind == SlabKind.FLAT_SLAB) "Panel width (m)"
                else if (form.slabKind == SlabKind.CANTILEVER) "Back span (m), 0 if unknown" else "Long span (m)",
                form.slSpan2, Modifier.fillMaxWidth()
            ) { form.slSpan2 = it }
        }
    }
    if (form.slabKind == SlabKind.PRECAST) {
        item {
            NumField(
                if (form.slPrecastSpan == PrecastSpanDirection.LENGTH) "Length (m), span direction" else "Length (m), loaded direction",
                form.slSpan1, Modifier.fillMaxWidth()
            ) { form.slSpan1 = it }
            Spacer(Modifier.height(8.dp))
            CodeChips(
                options = PrecastSpanDirection.entries.toList(),
                selected = form.slPrecastSpan,
                label = { it.displayName },
                onSelected = { form.slPrecastSpan = it }
            )
        }
    }
    when (form.slabKind) {
        SlabKind.HORDI -> item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField("Rib width (mm)", form.slRibWidth, Modifier.weight(1f)) { form.slRibWidth = it }
                NumField("Rib spacing (mm)", form.slRibSpacing, Modifier.weight(1f)) { form.slRibSpacing = it }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField("Block width (mm)", form.slBlockWidth, Modifier.weight(1f)) { form.slBlockWidth = it }
                NumField("Block height (mm)", form.slBlockHeight, Modifier.weight(1f)) { form.slBlockHeight = it }
            }
        }
        SlabKind.WAFFLE -> item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField("Rib width (mm)", form.slRibWidth, Modifier.weight(1f)) { form.slRibWidth = it }
                NumField("Rib spacing (mm)", form.slRibSpacing, Modifier.weight(1f)) { form.slRibSpacing = it }
                NumField("Rib depth below topping (mm)", form.slRibDepth, Modifier.weight(1f)) { form.slRibDepth = it }
            }
        }
        SlabKind.TWO_WAY -> item {
            Row(modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = form.slDropPanel, role = Role.Switch, onValueChange = { form.slDropPanel = it }), verticalAlignment = Alignment.CenterVertically) {
                AppText(AdvancedLocale.loc("\u2066Drop panel / \u2067إسقاط\u2069\u2069"), modifier = Modifier.weight(1f))
                Switch(checked = form.slDropPanel, onCheckedChange = null)
            }
            Row(modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = form.slColCapital, role = Role.Switch, onValueChange = { form.slColCapital = it }), verticalAlignment = Alignment.CenterVertically) {
                AppText(AdvancedLocale.loc("\u2066Column capital / \u2067تاج عمود\u2069\u2069"), modifier = Modifier.weight(1f))
                Switch(checked = form.slColCapital, onCheckedChange = null)
            }
        }
        SlabKind.FLAT_PLATE -> item {
            NumField("Column size (mm)", form.slColumnSize, Modifier.fillMaxWidth()) { form.slColumnSize = it }
        }
        SlabKind.FLAT_SLAB -> item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField("Drop thickness (mm)", form.slDropThickness, Modifier.weight(1f)) { form.slDropThickness = it }
                NumField("Drop size (m)", form.slDropSize, Modifier.weight(1f)) { form.slDropSize = it }
                NumField("Column (mm)", form.slColumnSize, Modifier.weight(1f)) { form.slColumnSize = it }
            }
        }
        SlabKind.POST_TENSIONED -> item {
            CodeChips(
                options = TendonType.entries.toList(),
                selected = form.slTendon,
                label = { it.displayName },
                onSelected = { form.slTendon = it }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField("Effective prestress Pe (kN/m)", form.slPrestressForce, Modifier.weight(1f)) { form.slPrestressForce = it }
                NumField("Eccentricity below centroid (mm)", form.slEccentricity, Modifier.weight(1f)) { form.slEccentricity = it }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField("Tendon area Aps (mm2/m, optional)", form.slTendonArea, Modifier.weight(1f)) { form.slTendonArea = it }
                NumField("Tendon strength fpu (MPa, optional)", form.slTendonStrength, Modifier.weight(1f)) { form.slTendonStrength = it }
            }
            Text(
                "Pe is the effective force after losses, per metre of width. Without Aps and fpu the ultimate flexure check (20.3.2.3) is not assessed.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        SlabKind.CANTILEVER -> item {
            NumField("Strip width (m)", form.slWidth, Modifier.fillMaxWidth()) { form.slWidth = it }
        }
        SlabKind.PRECAST -> item {
            CodeChips(
                options = PrestressType.entries.toList(),
                selected = form.slPrestressType,
                label = { it.displayName },
                onSelected = { form.slPrestressType = it }
            )
            Spacer(Modifier.height(8.dp))
            NumField("Topping (mm)", form.slTopping, Modifier.fillMaxWidth()) { form.slTopping = it }
        }
        else -> {}
    }
    if (form.slabKind == SlabKind.SOLID || form.slabKind == SlabKind.ONE_WAY || form.slabKind == SlabKind.TWO_WAY ||
        form.slabKind == SlabKind.HORDI || form.slabKind == SlabKind.WAFFLE ||
        form.slabKind == SlabKind.POST_TENSIONED
    ) {
        item {
            AppText(AdvancedLocale.loc("\u2066Edges (all four) / \u2067الأطراف\u2069\u2069"), style = MaterialTheme.typography.bodySmall)
            CodeChips(
                options = if (form.slabKind == SlabKind.HORDI) edgeOptionsForRibbedSpan() else EdgeCondition.entries.toList(),
                selected = form.slEdge,
                label = { it.name },
                onSelected = { form.slEdge = it }
            )
        }
    }
    item {
        CodeChips(
            options = LoadCombination.entries.toList(),
            selected = form.slabCombo,
            label = { AdvancedLocale.combo(it.name) },
            onSelected = { form.slabCombo = it }
        )
    }
    if (form.slabKind == SlabKind.WAFFLE && form.slabCode != DesignCode.ECP) {
        item {
            ResultCard("Optional adopted section, positive moment only") {
                AppTextBlock("Leave all blank for geometry checks only. Otherwise enter all three, plus Vu to close the rib shear check of 8.8.1.5. Web-only capacity, no bar selection or fabrication approval. Negative moment, axial force and compression steel are out of scope.")
                NumField("Factored positive design moment from analysis (kNm/m)", form.slWaffleMoment, Modifier.fillMaxWidth()) { form.slWaffleMoment = it }
                NumField("Adopted effective depth d (mm)", form.slWaffleD, Modifier.fillMaxWidth()) { form.slWaffleD = it }
                NumField("Adopted tensile steel As (mm² per rib)", form.slWaffleAs, Modifier.fillMaxWidth()) { form.slWaffleAs = it }
                NumField("Factored shear Vu at the same section (kN/m of width)", form.slWaffleVu, Modifier.fillMaxWidth()) { form.slWaffleVu = it }
            }
        }
    }
    item { CalculateButton(onCalculate) }
    result?.waffleReview?.let { review ->
        item { StatusBanner(isSafe = false, incomplete = !review.hasFailure) }
        item { NotesCard(listOf(review.referenceLabel), review.notes) }
        item { ResultCard("SBC two-way joist geometry, removable forms") {
            review.geometryChecks.forEach { check ->
                ResultRow(check.name + " (" + check.source + ")", "${fmt(check.actual)} / ${fmt(check.limit)} ${check.unit}: ${if (check.passed) "PASS" else "FAIL"}")
            }
            ResultRow("Topping temperature minimum only (24.4.3.2)", "${fmt(review.toppingTemperatureMinimumMm2PerM)} mm²/m")
            ResultRow("Temperature spacing maximum (24.4.3.3)", "${fmt(review.toppingTemperatureMaxSpacingMm)} mm")
        } }
        item { ResultCard("Adopted positive-moment web section") {
            val section = review.section
            if (section == null) AppTextBlock("NOT ASSESSED: optional analysis moment, d and As have not been supplied.")
            else {
                ResultRow("Moment demand per rib", "${fmt(section.momentPerRibKnM)} kNm")
                ResultRow("Adopted d / As", "${fmt(section.effectiveDepthMm)} mm / ${fmt(section.steelAreaMm2)} mm²")
                ResultRow("Beta1 / tensile strain / phi", "${fmt(section.beta1,4)} / ${fmt(section.tensileStrain,5)} / ${fmt(section.phi,4)}")
                ResultRow("phi Mn web-only", "${fmt(section.phiMnKnM)} kNm")
                ResultRow("Capacity and strain >= 0.004 (8.3.3.1)", if (section.passed) "PASS, full design INCOMPLETE" else "FAIL, full design INCOMPLETE")
            }
        } }
        return
    }
    result?.let { r ->
        item { StatusBanner(isSafe = r.flexureResult.isSafe) }
        item {
            ResultCard("\u2066Flexure / \u2067الانحناء\u2069\u2069") {
                ResultRow("As required", "%.0f mm²/m".format(r.flexureResult.requiredReinforcement), bold = true)
                ResultRow("As provided", "%.0f mm²/m".format(r.flexureResult.providedReinforcement))
                ResultRow("Bars", "Ø${r.flexureResult.barDiameter.toInt()} @ ${r.flexureResult.barSpacing.toInt()} mm")
                // The number this row shows is the largest requirement, and on the hordi path that includes
                // the application's hot-climate factor, which the code does not require. The label says so
                // rather than leaving a reader to assume the code demanded the value printed.
                ResultRow("Min thickness (requirement, app factors included)", "%.0f mm".format(r.flexureResult.minThickness))
                ResultRow("Utilization", "%.2f".format(r.flexureResult.utilizationRatio))
            }
        }
        item {
            // A declined check is not a failure and its zeros are not measurements: ShearCheckResult says a consumer
            // reads assessed first, so this card shows NOT ASSESSED and the reason rather than a verdict that reads as
            // a fail. A waffle rib reports per rib, not per metre of width.
            val shear = r.shearCheck
            val perRib = r.waffleReview != null
            val shearUnit = if (perRib) "kN per rib" else "kN/m"
            ResultCard(if (perRib) "\u2066Shear per rib / \u2067القص لكل عصب\u2069\u2069" else "\u2066Shear per metre strip / \u2067القص لكل متر عرض\u2069\u2069") {
                if (!shear.assessed) {
                    AppTextBlock("NOT ASSESSED: " + (shear.notAssessedReason ?: "the check did not run"))
                } else {
                    ResultRow("Applied", "%.1f %s".format(shear.appliedShear, shearUnit))
                    ResultRow("Capacity", "%.1f %s".format(shear.shearCapacity, shearUnit), bold = true)
                    ResultRow("Utilization", "%.2f".format(shear.utilizationRatio))
                    ResultRow("Check passed?", if (shear.isSafe) "\u2066Yes / \u2067نعم\u2069\u2069" else "\u2066No / \u2067لا\u2069\u2069")
                    shear.warnings.forEach { AppTextBlock(it) }
                }
            }
        }
        r.postTensionCalculations?.takeIf { it.prestressForce > 0.0 }?.let { pt ->
            item {
                ResultCard("\u2066Post-tensioning, information only / \u2067الشد المسبق، معلومات فقط\u2069\u2069") {
                    ResultRow("Effective prestress Pe", "%.0f kN/m".format(pt.prestressForce))
                    ResultRow("Balanced load 8 Pe e / l²", "%.2f kN/m²".format(pt.equivalentLoad))
                    ResultRow("Elastic camber, uncracked section", "%.2f mm".format(pt.camber))
                    ResultRow("Concrete stress at midspan", "%.2f MPa".format(pt.stressAtService))
                    AppTextBlock("Information only: the balanced load and the camber are not code checks, and the deflection check stays NOT ASSESSED until 24.2 is implemented.")
                }
            }
        }
        item {
            // The check is optional. A member it did not run for has no deflection card at all, so no row here can
            // read as a verdict on a check that never ran.
            val defl = r.deflectionCheck ?: return@item
            ResultCard("\u2066Deflection / \u2067الترخيم\u2069\u2069") {
                ResultRow("Calculated", "%.2f mm".format(defl.calculatedDeflection), bold = true)
                ResultRow("Allowable", "%.2f mm".format(defl.allowableDeflection))
                ResultRow("Ratio", "%.2f".format(defl.ratio), bold = true)
                ResultRow("Check passed?", yesNo(defl.isSafe))
                if (defl.message.isNotBlank()) ResultRow("Note", defl.message)
            }
        }
        r.punchingShearCheck?.let { p ->
            item {
                ResultCard("\u2066Punching shear / \u2067القص الاختراقي\u2069\u2069") {
                    ResultRow("Applied", "%.1f kN".format(p.appliedShear))
                    ResultRow("Capacity", "%.1f kN".format(p.shearCapacity), bold = true)
                    ResultRow("Utilization", "%.2f".format(p.utilizationRatio))
                    ResultRow("Check passed?", if (p.isSafe) "\u2066Yes / \u2067نعم\u2069\u2069" else "\u2066No / \u2067لا\u2069\u2069")
                    // SBC 304 18.14.5.1 is a drift-ratio test on a slab-column connection, and this
                    // page takes no drift ratio. The line names the clause, the threshold and the missing input.
                    if (form.slabCode == DesignCode.SBC &&
                        (form.slabKind == SlabKind.FLAT_PLATE || form.slabKind == SlabKind.FLAT_SLAB)) {
                        AppTextBlock("\u2066SBC 304 18.14.5.1: for a two-way slab without beams, slab shear reinforcement is required at the slab-column connection where the drift ratio Δx/hsx ≥ 0.035 - (1/20)(vug / phi vc). This page takes no drift ratio, so that test does not run here. / \u2067البند 18.14.5.1 من SBC 304: في البلاطات ثنائية الاتجاه بدون كمرات، يشترط تسليح قص عند وصلة البلاطة بالعمود إذا كانت نسبة الإزاحة \u2066Δx/hsx ≥ 0.035 - (1/20)(vug / φvc)\u2069. هذه الصفحة لا تأخذ نسبة إزاحة، ولذلك لا ينفذ هذا الفحص هنا.\u2069\u2069",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        r.punchingOutsideDropCheck?.let { p ->
            item {
                ResultCard("\u2066Punching at the drop edge / \u2067القص الاختراقي عند حد لوحة السقوط\u2069\u2069") {
                    ResultRow("Applied", "%.1f kN".format(p.appliedShear))
                    ResultRow("Capacity", "%.1f kN".format(p.shearCapacity), bold = true)
                    ResultRow("Utilization", "%.2f".format(p.utilizationRatio))
                    ResultRow("Check passed?", if (p.isSafe) "\u2066Yes / \u2067نعم\u2069\u2069" else "\u2066No / \u2067لا\u2069\u2069")
                }
            }
        }
        // A result that is not a complete assessment says so on its own card, in one language, before the rows that
        // could otherwise be read as a finished design. The sentence is the result's, not the page's.
        r.notAssessedReason?.let { reason ->
            item {
                ResultCard("\u2066Assessment / \u2067التقييم\u2069\u2069") {
                    ResultRow("Status", if (com.civileg.app.utils.LocaleHelper.isArabic()) "تقييم غير مكتمل" else "NOT A COMPLETE ASSESSMENT", bold = true)
                    ResultRow("Reason", if (com.civileg.app.utils.LocaleHelper.isArabic()) reason else (r.notAssessedReasonEn ?: reason))
                }
            }
        }
        item {
            ResultCard("\u2066Quantities / \u2067الكميات\u2069\u2069") {
                // A strip page has a span and a section but no panel width, so its quantities are per metre of
                // width: the label says so rather than letting a per-metre number sit under a bare m3.
                val perM = if (r.perMetreOfWidth) "/m of width" else ""
                ResultRow("Concrete", concreteQuantityText(r.concreteVolume, r.perMetreOfWidth, r.quantitiesComputed))
                // The row reads the result's own statement rather than a zero: a path that issued no take-off says so
                // on itself, and "0.0 m2" is what a reader would otherwise take for a measured formwork area.
                if (r.quantitiesComputed && r.formworkArea > 0.0) ResultRow("Formwork", "%.1f m²%s".format(r.formworkArea, perM))
                else ResultRow("Formwork", "NOT COMPUTED, see the notes")
            }
        }
        item { NotesCard(r.warnings, r.codeNotes) }
    }
}

/**
 * The concrete row of the quantities card, as text.
 *
 * A zero volume is not a quantity: the waffle path returns its result from SBCWaffleReview.advanced, which issues
 * no take-off and says so in the notes, so printing "0.00 m3" would state a computed zero for a slab that has
 * concrete. A positive volume prints; a zero prints the pointer to the notes, where the reason already lives.
 * Pure, so a test can hold both branches instead of a reviewer reading them.
 */
internal fun concreteQuantityText(volumeM3: Double, perMetreOfWidth: Boolean, computed: Boolean = true): String {
    val perM = if (perMetreOfWidth) "/m of width" else ""
    return if (computed && volumeM3 > 0.0) "%.2f m³%s".format(volumeM3, perM) else "NOT COMPUTED, see the notes"
}

@Composable
private fun SectionTitle(english: String, arabic: String) {
    // One language per locale (the RTL sweep rule): never stack the English and Arabic titles.
    AppText(
        if (com.civileg.app.utils.LocaleHelper.isArabic()) arabic else english,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
    )
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun <T> CodeChips(
    options: List<T>,
    /** Null means nothing is chosen yet, which some inputs need to stay until the engineer answers them. */
    selected: T?,
    label: (T) -> String,
    onSelected: (T) -> Unit
) {
    // Wrapping, not a plain Row: a Row that runs out of width pushes its last chips past the card edge and their
    // labels are cut mid-string. This is the same combination-chip defect the column page's chip row had.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelected(option) },
                label = { AppText(label(option)) }
            )
        }
    }
}

@Composable
private fun NumField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { AppText(AdvancedLocale.loc(label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier
    )
}

@Composable
private fun CalculateButton(onClick: () -> Unit) {
    AppButton(
        label = AdvancedLocale.loc("\u2066Calculate / \u2067احسب\u2069\u2069"),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        fontWeight = FontWeight.Bold,
        icon = Icons.Default.Calculate
    )
}

@Composable
private fun StatusBanner(isSafe: Boolean, incomplete: Boolean = false) {
    val color = when {
        incomplete -> MaterialTheme.colorScheme.onSurfaceVariant
        isSafe -> MaterialTheme.colorScheme.onSurfaceVariant // passing checks are never shown green: the assessment is not complete
        else -> Color(0xFFC62828)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f)),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Default.Warning,
                contentDescription = null,
                tint = color
            )
            AppText(
                AdvancedLocale.loc(when {
                    incomplete -> "\u2066INCOMPLETE / \u2067غير مكتمل\u2069\u2069"
                    isSafe -> "\u2066PRELIMINARY: the checks run passed; assessment not complete / \u2067أولي: الفحوص المنفذة اجتازت والتقييم غير مكتمل\u2069\u2069"
                    else -> "\u2066A check did not pass / \u2067أحد الفحوص لم يجتز\u2069\u2069"
                }),
                color = color,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ResultCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(shape = RoundedCornerShape(12.dp), modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AppText(AdvancedLocale.loc(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            HorizontalDivider()
            content()
        }
    }
}

@Composable
private fun ResultRow(rawLabel: String, rawValue: String, bold: Boolean = false) {
    val label = AdvancedLocale.loc(rawLabel)
    val value = AdvancedLocale.loc(rawValue)
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AppText(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        AppText(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium
        )
    }
}
}

@Composable
private fun ChecksCard(checks: List<UiCheck>) {
    if (checks.isEmpty()) return
    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AppText(AdvancedLocale.loc("\u2066Design checks / \u2067فحوصات التصميم\u2069\u2069"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            HorizontalDivider()
            checks.forEach { check ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (check.passed) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (check.passed) Color(0xFF2E7D32) else Color(0xFFC62828)
                    )
                    Spacer(Modifier.width(8.dp))
                    AppText(
                        "\u2066${checkLine(check)}\u2069",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun NotesCard(warnings: List<String>, notes: List<String>) {
    if (warnings.isEmpty() && notes.isEmpty()) return
    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (warnings.isNotEmpty()) {
                AppText(AdvancedLocale.loc("\u2066Warnings / \u2067تحذيرات\u2069\u2069"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color(0xFFC62828))
                warnings.forEach { AppTextBlock("• $it", style = MaterialTheme.typography.bodySmall) }
                HorizontalDivider()
            }
            if (notes.isNotEmpty()) {
                AppText(AdvancedLocale.loc("\u2066Notes / \u2067ملاحظات\u2069\u2069"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                notes.forEach { AppTextBlock("• $it", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

private fun fmt(value: Double, decimals: Int = 2): String =
    if (value.isFinite()) "%.${decimals}f".format(value) else "—"

private fun yesNo(value: Boolean): String = AdvancedLocale.loc(if (value) "\u2066Yes / \u2067نعم\u2069\u2069" else "\u2066No / \u2067لا\u2069\u2069")

/** The ECP advanced beam engine fixes the effective depth at (depth - 50 mm); a shallower section gives d <= 0. */
internal fun requireValidBeamGeometry(code: DesignCode, widthMm: Double, depthMm: Double) {
    require(widthMm > 0.0) { "width must be positive" }
    require(depthMm > 0.0) { "depth must be positive" }
    if (code == DesignCode.ECP) {
        require(depthMm > 50.0) { "depth must exceed the 50 mm cover the ECP beam design assumes" }
    }
}

/** A zero section gives zero area and radius of gyration, so slenderness divides by zero. */
/**
 * Where the column sits, which the column design cannot be formed without.
 *
 * ECP 203 6-4-7 (ب) sets the maximum longitudinal steel by position (4 per cent of Ag at an interior column, 5 at an
 * edge, 6 at a corner) and Eq 4-46-a sets the punching alpha by position (4, 3, 2). Both numbers move the answer, and
 * the alpha moves it in the unsafe direction: the interior column gets the largest perimeter and so the largest
 * capacity, so a corner column designed on the interior default was passed on the strength of a number nobody entered.
 * There is therefore no default here, in either direction.
 */
internal fun requireEcpExposureClass(selection: EcpExposureClass?): EcpExposureClass =
    selection ?: error(
        "Cover: choose the exposure class of the tension surface (Table 4-11) before designing. ECP Table 4-13 " +
            "gives a column its cover from that class and from fcu, so a design with no class has no cover from the " +
            "table, and 40 mm standing in for it is the defect this input replaces. No class is assumed. / " +
            "الغطاء: اختر قسم تعرض سطح الشد (جدول 4-11) قبل التصميم. الجدول 4-13 يعطي العمود غطاءه من ذلك القسم ومن " +
            "fcu، فالتصميم بلا قسم لا غطاء له من الجدول، وقيام ٤٠ مم مقامه هو العيب الذي يستبدله هذا الإدخال. " +
            "لا يُفترض قسم."
    )

internal fun requireEcpDurabilityRow(selection: EcpDurabilityRow?): EcpDurabilityRow =
    selection ?: error(
        "Cover: choose the environment row of Tables 2-21 to 2-23 before designing. Clause 2-4-3-2-7 makes the " +
            "cover not less than those tables, and their chloride and sea-water rows print 45, 50 and 60 mm against " +
            "the 40 this engine used for every column. No row is assumed. / " +
            "الغطاء: اختر صف البيئة من الجداول 2-21 إلى 2-23 قبل التصميم. البند 2-4-3-2-7 يجعل الغطاء لا يقل عن تلك " +
            "الجداول، وصفوف الكلوريدات وماء البحر فيها تطبع ٤٥ و٥٠ و٦٠ مم مقابل ٤٠ التي استخدمها المحرك لكل عمود. " +
            "لا يُفترض صف."
    )

internal fun requireBracing(braced: Boolean?): Boolean =
    braced ?: error(
        "Bracing condition: choose braced or unbraced before designing. ECP Tables 6-7 and 6-8 are indexed by it - " +
            "a braced column is allowed a slimmer section than the same column unbraced, 15 and 30 against 10 and 23 " +
            "rectangular - and the Table 6-9 extension rows are picked by it too, so a column designed as braced when " +
            "it is not is one whose second-order effect was never considered. No condition is assumed. / " +
            "حالة التقييد: اختر مقيد أو غير مقيد قبل التصميم. الجدولان 6-7 و6-8 مفهرسان بها - يُسمح للعمود المقيد بمقطع " +
            "أنحف من العمود غير المقيد، ١٥ و٣٠ مقابل ١٠ و٢٣ للمقطع المستطيل - كما تُختار صفوف الجدول 6-9 بها، فتصميم " +
            "عمود كمقيد وهو غير مقيد يعني أن تأثير الرتبة الثانية لم يُعتبر. لا تُفترض أي حالة."
    )

internal fun requireColumnPosition(selection: ColumnPosition?): ColumnPosition =
    selection ?: error(
        "Column position: choose where the column sits before designing. " +
            "The position sets the punching alpha (4 interior, 3 edge, 2 corner) and the maximum longitudinal steel " +
            "(4, 5 or 6 per cent of Ag), so a corner column designed as an interior one is given the largest capacity " +
            "of the three. No position is assumed. / " +
            "موضع العمود: اختر موضع العمود قبل التصميم. " +
            "الموضع يحدد معامل الثقب (٤ داخلي، ٣ حافة، ٢ ركن) والحد الأقصى لحديد التسليح الطولي (٤ أو ٥ أو ٦٪ من مساحة المقطع)، " +
            "لذلك فإن تصميم عمود ركن كعمود داخلي يمنحه أكبر سعة من الثلاثة. لا يُفترض أي موضع."
    )

internal fun requireValidColumnGeometry(widthMm: Double, depthMm: Double) {
    require(widthMm > 0.0) { "column width must be positive" }
    require(depthMm > 0.0) { "column depth must be positive" }
}

/** Western digits and a dot decimal separator, from Arabic-Indic digits and Arabic/comma separators. */
internal fun normalizeNumericText(raw: String): String {
    val sb = StringBuilder()
    for (c in raw.trim()) {
        val piece: String = when (c) {
            in '\u0660'..'\u0669' -> ('0' + (c - '\u0660')).toString()
            in '\u06F0'..'\u06F9' -> ('0' + (c - '\u06F0')).toString()
            '\u066B' -> "."
            '\u066C' -> ""
            else -> c.toString()
        }
        sb.append(piece)
    }
    val t = sb.toString()
    // A single comma with no dot: "2,5" is a decimal comma. "1,250" is ambiguous (1.25 or 1250), so it is
    // left unchanged and fails to parse instead of silently guessing. With a dot, commas are thousands separators.
    if (t.contains('.')) {
        // Dot decimal with comma thousands only: every comma group must be exactly 3 digits and precede the dot.
        // "1.250,5" (European) or "1,25.0" is ambiguous or malformed, so it is left unchanged and fails to parse.
        val intPart = t.substringBefore('.')
        val ok = !t.substringAfter('.').contains(',') && intPart.split(',').drop(1).all { it.length == 3 }
        return if (ok) t.replace(",", "") else t
    }
    if (t.count { it == ',' } == 1) {
        val after = t.substringAfter(',')
        return if (after.length == 3) t else t.replace(',', '.')
    }
    return t
}

internal fun String.numOrNull(): Double? =
    if (normalizeNumericText(this).isEmpty()) null else num("this input")

internal fun String.num(name: String): Double {
    val n = normalizeNumericText(this)
    // Kotlin/Java also accept "2.5f", "1d", "1e5" and hex floats; none of those are valid entries here.
    if (!Regex("[+-]?(\\d+(\\.\\d*)?|\\.\\d+)").matches(n)) throw IllegalArgumentException("Invalid number for $name")
    val v = n.toDoubleOrNull()
        ?: throw IllegalArgumentException("Invalid number for $name")
    // "NaN" and "Infinity" parse as doubles but are never valid inputs.
    if (!v.isFinite()) throw IllegalArgumentException("Invalid number for $name")
    return v
}

internal fun String.int(name: String): Int =
    normalizeNumericText(this).toIntOrNull() ?: throw IllegalArgumentException("Invalid integer for $name")

internal fun String.intOrNull(name: String): Int? {
    val text = normalizeNumericText(this)
    if (text.isEmpty()) return null
    val value = text.toIntOrNull() ?: throw IllegalArgumentException("Invalid integer for $name")
    // Blank or 0 means "not provided". A negative count is a mistake and must not be ignored silently.
    if (value < 0) throw IllegalArgumentException("$name must not be negative")
    return if (value == 0) null else value
}

/**
 * The flat slab page collects the drop panel size in metres - the field is labelled "Drop size (m)" and
 * defaults to 2.0 - and SlabType.FlatSlab carries it in millimetres, which is what every reader divides
 * by 1000 to get metres back: the ACI drop design, the ACI drop-edge punching section, the ECP drop-edge
 * section and the slab drawing.
 *
 * This is the only place the two units meet, so it is a function with a test rather than an expression
 * inside the screen's when block. The boundary between what a person types and what the type holds is
 * where a unit error starts, and this page had one: 2.0 reached the engine as 2 mm, the section outside
 * the drop was checked on a 2 mm square, and the page reported punching failure at a utilization of 2.83
 * on a slab that passes at 0.274.
 *
 * An empty field throws, like every other number on this page. A drop panel that was not entered is not
 * a 0 mm drop, and the design has to be refused by name rather than run silently without one.
 * A value typed in millimetres by mistake - 2000 in a metre field - becomes 2,000,000 mm and is then
 * refused by the engine's fit check, which is the loud outcome. It is not quietly read as 2 m.
 */
internal fun dropPanelSizeMm(typedMetres: String): Double =
    typedMetres.num("drop panel size") * 1000.0
