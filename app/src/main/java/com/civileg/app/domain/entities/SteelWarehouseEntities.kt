// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.RawValue

@Parcelize
data class SteelWarehouseInputs(
    val span: Double,              // m
    val length: Double,            // m
    val eaveHeight: Double,        // m
    val ridgeHeight: Double,       // m
    val baySpacing: Double,        // m
    val numberOfStories: Int = 1,
    val slope: Double = 0.1,       // tan(theta)
    val code: DesignCode = DesignCode.ECP,
    val deadLoad: Double = DEFAULT_DEAD_LOAD_KN_M2,    // kN/m2, roof dead load EXCLUDING the cladding
    val liveLoad: Double = DEFAULT_LIVE_LOAD_KN_M2,    // kN/m2
    // Entered basic wind speed, km/h. NOT used by any calculation: wind is not designed (SBC 301-CR-2018 Ch.26-28 not implemented).
    // Never store a speed in a pressure field.
    val windSpeedKmh: Double? = null,
    val snowLoad: Double = 0.0,    // kN/m2
    // Roof cladding weight, kN/m2. Added to the roof dead load the frame is designed on (CalculatorEngine.designSteelWarehouse);
    // wall cladding hangs on the columns and is not in this number.
    val claddingWeight: Double = DEFAULT_CLADDING_WEIGHT_KN_M2, // kN/m2
    val usePurlins: Boolean = true,
    val purlinSpacing: Double = 1.5, // m
    val useBracing: Boolean = true,
    
    // Mezzanine / Multi-story
    val numberOfMezzanines: Int = 0,
    val mezzanineHeight: Double = 3.5, // m
    val mezzanineLiveLoad: Double = 3.0, // kN/m2
    
    // Manual Overrides
    val overrideColumnSection: SteelSectionType? = null,
    val overrideRafterSection: SteelSectionType? = null,
    val overridePurlinSection: SteelSectionType? = null,
    // Brace section entered by the user. No default: null means bracing is NOT ISSUED (nothing sizes the brace).
    val overrideBraceSection: SteelSectionType? = null,

    // Allowable soil bearing, kN/m2. Required for the footing plan size; no default is assumed.
    val allowableSoilBearingKnM2: Double? = null,

    // X-bracing: braced bay numbers (1-based along the length); null = default end bays.
    val bracedBays: List<Int>? = null,
    // Lateral load carried by ONE braced panel (kN), entered by the user; null = force NOT ASSESSED.
    val bracingLateralLoadKn: Double? = null,
    // Brace material and net section, entered by the user (AISC D2 tension check). No defaults are assumed.
    val braceFyMpa: Double? = null,
    val braceFuMpa: Double? = null,
    val braceNetAreaMm2: Double? = null
) : Parcelable {
    companion object {
        // One definition each, and the only literals for these three numbers in the app: the data class defaults
        // above and the hangar screen both read them. Before this the screen opened at 0.25 and 0.60 while the
        // entity defaulted to 0.2 and 0.5, so the same "default hangar" was two different structures depending
        // on which path built it. 0.25 and 0.60 are kept because they are the values the page has always opened
        // with, so no user sees a different starting number; whether 0.25 is the right roof dead load is a
        // print question (ECP 201 unit weights) and is not settled here.
        const val DEFAULT_DEAD_LOAD_KN_M2 = 0.25
        const val DEFAULT_LIVE_LOAD_KN_M2 = 0.60
        const val DEFAULT_CLADDING_WEIGHT_KN_M2 = 0.15
    }
}

@Parcelize
data class SteelWarehouseAnalysisResult(
    val mainFrame: MainFrameResult,
    val secondaryMembers: SecondaryMembersResult,
    val connections: List<SteelConnectionDetail>,
    val totalWeight: Double,       // Tons
    val totalCladdingArea: Double, // m2
    val weightPerM2: Double,       // kg/m2
    val resultsByCode: String,
    val safetyStatus: Boolean,
    val recommendations: List<String>,
    val materialTakeoff: Map<String, Double>, // Section Name to Quantity/Weight
    val loadDiagram: LoadDiagramData? = null,
    
    // Cost: null = NOT ISSUED (no verified unit rate). Never 0.0, which would read as a free structure. ROI and net profit are removed.
    val estimatedTotalCost: Double? = null,
    val costPerM2: Double? = null,
    
    // Mezzanine Result
    val mezzanineArea: Double = 0.0,
    val mezzanineSteelWeight: Double = 0.0,
    val calculationTrace: @RawValue List<String> = emptyList(),
    val footingPreliminary: FootingPlanPreliminary? = null,
    val bracing: BracingPreliminary? = null,
    /** Everything this result does NOT design or check. A pass is never a complete structural design while this is non-empty. */
    val notDesigned: List<String> = emptyList(),
    /** Which members the totalWeight / weightPerM2 / claddingless figures cover. PARTIAL: never a complete-project total. */
    val weightBasis: String = ""
) : Parcelable

@Parcelize
data class LoadDiagramData(
    val verticalLoads: List<Pair<Double, Double>>, // Position (x), Load Value (kN/m)
    val horizontalLoads: List<Pair<Double, Double>>, // Height (y), Load Value (kN/m)
    val momentDiagram: List<Pair<Double, Double>>,
    val shearDiagram: List<Pair<Double, Double>>
) : Parcelable

@Parcelize
data class MainFrameResult(
    /** Null when the user entered no column section: no default is assumed, the column is not designed. */
    val columnSection: SteelSectionType?,
    val rafterSection: SteelSectionType,
    val maxMoment: Double,         // kN.m
    val maxShear: Double,          // kN
    val maxAxial: Double,          // kN
    val maxDeflection: Double,     // mm
    val allowableDeflection: Double, // mm
    val isSafe: Boolean,
    val utilizationMoment: Double = 0.0,
    val utilizationShear: Double = 0.0,
    val utilizationAxial: Double = 0.0,
    val floorBeamSection: SteelSectionType? = null,
    val floorBeamMaxMoment: Double = 0.0,
    val floorBeamIsSafe: Boolean = true
) : Parcelable

@Parcelize
data class SecondaryMembersResult(
    /** Entered sections only (null = none entered, not designed). An entered section is not a checked design. */
    val purlinSection: SteelSectionType?,
    val bracingSection: SteelSectionType?,
    /** Geometry only: purlin lines from the purlin spacing input, times bays. */
    val purlinCount: Int
) : Parcelable

@Parcelize
data class SteelConnectionDetail(
    val name: String,
    val type: ConnectionType,
    val capacity: Double,
    val demand: Double,
    val isSafe: Boolean
) : Parcelable

/**
 * Preliminary column footing PLAN size from vertical gravity service load only.
 * Wind uplift, horizontal thrust, overturning, sliding, punching/flexure, thickness and
 * reinforcement are NOT ASSESSED. Null soil bearing => issued=false with a reason.
 */
@Parcelize
data class FootingPlanPreliminary(
    val issued: Boolean,
    val reason: String? = null,
    val serviceLoadPerColumnKn: Double = 0.0,   // kN, (dead+live) tributary + steel self-weight
    val allowableBearingKnM2: Double = 0.0,     // kN/m2, user input
    val requiredAreaM2: Double = 0.0,
    val squareSideMm: Double = 0.0              // rounded up to 50 mm
) : Parcelable

@Parcelize
data class BracingPreliminary(
    val issued: Boolean,
    val reason: String? = null,
    val numBays: Int = 0,
    val bracedBays: List<Int> = emptyList(),
    val usedDefaultBays: Boolean = false,
    val bayM: Double = 0.0,
    val eaveM: Double = 0.0,
    val lengthM: Double = 0.0,
    val angleDeg: Double = 0.0,
    val sectionName: String = "",
    val areaMm2: Double = 0.0,
    val weightKgM: Double = 0.0,
    val weightPerBraceKg: Double = 0.0,
    val braceCount: Int = 0,
    val totalWeightKg: Double = 0.0,
    val slenderness: Double? = null,
    val lateralLoadPerPanelKn: Double? = null,
    val braceForceKn: Double? = null,
    val stressMpa: Double? = null,
    /** Result of the AISC 360-16 D2 tension check: "PASS", "FAIL" or null when NOT ASSESSED. */
    val tensionCheck: String? = null,
    val tensionUtilisation: Double? = null,
    /** ECP 205 Table 2.3 slenderness limit result (ECP selection only), else null. */
    val slendernessCheck: String? = null,
    val lines: List<String> = emptyList()
) : Parcelable
