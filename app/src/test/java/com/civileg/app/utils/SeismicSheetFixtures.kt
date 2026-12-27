package com.civileg.app.utils

import com.civileg.app.domain.calculations.exportWarnings
import com.civileg.app.domain.calculations.base.SeismicSpectrumType
import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.base.SoilType
import com.civileg.app.domain.calculations.base.SpectrumValue
import com.civileg.app.domain.calculations.ecp.ECPSeismic
import com.civileg.app.domain.entities.DesignCode
import java.util.Locale

/**
 * Seismic sheet fixtures, built through the page's own calculation path rather than from numbers typed into a test.
 *
 * [ecpFiveStoreys] reproduces the run the device report recorded (5 storeys at 3.0 m, W = 5000 kN, Zone 3, soil C,
 * R = 5.00 with the limited-ductility detailing unconfirmed), so a change in the engine moves these tests with it.
 */
object SeismicSheetFixtures {

    fun ecpFiveStoreys(spectrumType: SeismicSpectrumType = SeismicSpectrumType.TYPE_1): SeismicSheetData =
        ecp(storeys = 5, storeyHeightM = 3.0, weightKn = 5000.0, spectrumType = spectrumType)

    /** The same building with the site stated on the Red Sea coast, so 8-4-2-1 item 4's floor is in the result. */
    fun ecpRedSeaCoast(zone: SeismicZone = SeismicZone.ZONE_1): SeismicSheetData =
        ecp(storeys = 5, storeyHeightM = 3.0, weightKn = 5000.0, zone = zone, redSeaCoast = true)

    fun ecp(storeys: Int, storeyHeightM: Double, weightKn: Double,
            spectrumType: SeismicSpectrumType = SeismicSpectrumType.TYPE_1,
            nonStructural: com.civileg.app.domain.calculations.ecp.ECPStoreyDrift.NonStructuralElements? = null,
            zone: SeismicZone = SeismicZone.ZONE_3,
            redSeaCoast: Boolean = false): SeismicSheetData =
        ecpVariedHeights(List(storeys) { storeyHeightM }, weightKn, spectrumType, nonStructural, zone, redSeaCoast)

    /** A building whose storeys are not all the same height, for the case where the sheet must say they vary. */
    fun ecpVariedHeights(storeyHeightsM: List<Double>, weightKn: Double,
                         spectrumType: SeismicSpectrumType = SeismicSpectrumType.TYPE_1,
                         nonStructural: com.civileg.app.domain.calculations.ecp.ECPStoreyDrift.NonStructuralElements? = null,
                         zone: SeismicZone = SeismicZone.ZONE_3,
                         redSeaCoast: Boolean = false): SeismicSheetData {
        val storeys = storeyHeightsM.size
        val engine = ECPSeismic(ct = 0.075, storeys = storeys, meetsLimitedDuctilityDetailing = false,
            spectrumType = spectrumType, redSeaCoast = redSeaCoast)
        // The engine takes each level's height above the base, so the heights accumulate.
        val levelHeights = storeyHeightsM.runningReduce { acc, h -> acc + h }
        val height = levelHeights.last()
        val raw = engine.calculateBaseShear(
            totalWeight = weightKn,
            seismicZone = zone,
            soilType = SoilType.C,
            importanceFactor = 1.0,
            responseModificationFactor = 5.0,
            buildingHeight = height
        )
        // سلسلة الإزاحات في البند 8-7-4 على الشكل الخطي الذي يسمح به البند 8-7-2-3-3: الإزاحة النسبية تحتاج
        // مناسيب الأدوار، فتُطلب من المحرك هنا كما تطلبها الشاشة، لا أن تُخترع من ارتفاع المبنى.
        val result = engine.assessStoreyDrift(raw, List(storeys) { weightKn / storeys }, levelHeights, nonStructural)
        // The R the base shear was computed with (0.85 of the typed 5.00 while 6-8-2-2 is unconfirmed), which is
        // also the R the plotted spectrum is drawn with: the page plots the curve the base shear came from.
        val r = result.responseModification
        val spectrum = (1..50).map { i ->
            val t = i * 0.06
            SpectrumValue(
                spectralAcceleration = engine.designSpectrumSd(t, zone, SoilType.C, 1.0, r),
                period = t,
                dampingRatio = 0.05,
                description = "ECP 201 design spectrum Sd(T)"
            )
        }
        val forces = engine.distributeSeismicForces(
            baseShear = result.baseShear,
            floorWeights = List(storeys) { weightKn / storeys },
            floorHeights = levelHeights,
            fundamentalPeriod = result.fundamentalPeriod
        )
        return SeismicSheetData(
            code = DesignCode.ECP,
            codeLabel = "ECP 201",
            // Taken from the result the engine returned, not from the argument: the sheet cannot name a spectrum
            // type the numbers were not computed on.
            spectrumLabel = result.spectrumType?.let { "SPECTRUM ${it.displayName.uppercase(Locale.US)}" } ?: "",
            // The result's own label, so the sheet prints the zone and ag the numbers were computed at (and the
            // clause when 8-4-2-1 item 4 floored it) rather than a string typed into a test.
            zoneLabel = result.zoneAndAgLabel ?: "",
            codeReference = result.codeReference,
            calculationFormula = result.calculationFormula,
            baseShearKn = result.baseShear,
            totalWeightKn = weightKn,
            zoneFactor = result.zoneFactor,
            soilFactor = result.soilFactor,
            importanceFactor = result.importanceFactor,
            responseModification = r,
            fundamentalPeriodS = result.fundamentalPeriod,
            spectralAccelAtT1G = engine.designSpectrumSd(result.fundamentalPeriod, SeismicZone.ZONE_3, SoilType.C, 1.0, r),
            buildingHeightM = height,
            spectrum = spectrum,
            storeyForces = forces,
            warningsEn = exportWarnings(result.governingWarnings, result.governingWarningsEn) +
                exportWarnings(result.warnings, result.warningsEn)
        )
    }
}
