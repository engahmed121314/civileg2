package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode

/**
 * One tank result for the test tree, with its thicknesses in the unit the fields carry: millimetres.
 *
 * Five fixtures across four test files each wrote `wallThickness = 0.25, baseThickness = 0.30` - metres, in a field
 * that carries millimetres. Four of them passed because the code under test never read the field; the fifth failed the
 * moment a BOQ path divided it by 1000, and read as an engine bug rather than a fixture bug. The defect was not five
 * wrong numbers, it was one copy with no single owner, so the numbers live here and a sixth copy cannot be written by
 * accident.
 *
 * A test that passes while ignoring the field it was handed is not a weaker test, it is a test of a different thing:
 * the moment a hoop or radial schedule starts using the wall thickness, every one of those fixtures would have designed
 * a 0.25 mm wall and reported numbers that describe nothing.
 *
 * Defaults are an ordinary tank: a 250 mm wall, a 300 mm base, 4.0 x 3.0 m at 2.5 m high.
 */
fun tankFixture(
    wallMm: Double = 250.0,
    baseMm: Double = 300.0,
    type: CalculatorEngine.TankType = CalculatorEngine.TankType.UNDERGROUND,
    lengthM: Double = 4.0,
    widthM: Double = 3.0,
    heightM: Double = 2.5,
    wallReinforcement: CalculatorEngine.ReinforcementBar = CalculatorEngine.ReinforcementBar(diameter = 12, spacing = 200.0),
    baseReinforcement: CalculatorEngine.ReinforcementBar = CalculatorEngine.ReinforcementBar(diameter = 12, spacing = 200.0),
    concreteVolumeM3: Double = 12.0,
    steelWeightKg: Double = 600.0,
    coverMm: Double = 0.0,
    steelFromSchedule: Boolean = false,
    wallHorizontalBar: CalculatorEngine.ReinforcementBar = CalculatorEngine.ReinforcementBar()
): CalculatorEngine.TankResult = CalculatorEngine.TankResult(
    type = type,
    length = lengthM, width = widthM, height = heightM,
    wallThickness = wallMm, baseThickness = baseMm,
    wallReinforcement = wallReinforcement,
    baseReinforcement = baseReinforcement,
    isSafe = true, concreteVolume = concreteVolumeM3, steelWeight = steelWeightKg, cost = 0.0,
    code = DesignCode.ECP,
    coverMm = coverMm,
    steelFromSchedule = steelFromSchedule,
    wallHorizontalBar = wallHorizontalBar
)
