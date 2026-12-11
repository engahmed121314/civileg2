package com.civileg.app.domain.calculations.utils

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A saved slab row stores gson.toJson(result) and an empty inputData, so there is nothing to recompute from: the
 * master bar bending schedule can only be built by deserializing the saved result and handing it to the same
 * generateSlabBbs the page and the PDF call. That route is sound only if every field the generator reads survives
 * the round trip, so this prints each one with the value the deserialized object carried and fails on any that
 * does not come back.
 *
 * The print is the point: the CI log carries the field list and its values, so a passing run is evidence rather
 * than a claim. Fields below are exactly the ones generateSlabBbs reads.
 */
class SlabResultRoundTripTest {

    @Test
    fun aSavedSlabResultSurvivesGsonWithTheFieldsTheBbsReads() {
        val gson = Gson()
        val written = CalculatorEngine.SlabResult(
            thickness = 200.0,
            reinforcementMain = CalculatorEngine.ReinforcementBar(diameter = 12, spacing = 150.0),
            reinforcementSecondary = CalculatorEngine.ReinforcementBar(diameter = 10, spacing = 200.0),
            topMeshBar = CalculatorEngine.ReinforcementBar(diameter = 8, spacing = 250.0),
            coverMm = 25.0
        )
        val read = gson.fromJson(gson.toJson(written), CalculatorEngine.SlabResult::class.java)

        val doubles = listOf(
            Triple("thickness", written.thickness, read.thickness),
            Triple("reinforcementMain.spacing", written.reinforcementMain.spacing, read.reinforcementMain.spacing),
            Triple("reinforcementSecondary.spacing", written.reinforcementSecondary.spacing, read.reinforcementSecondary.spacing),
            Triple("topMeshBar.spacing", written.topMeshBar.spacing, read.topMeshBar.spacing),
            Triple("coverMm", written.coverMm, read.coverMm)
        )
        val ints = listOf(
            Triple("reinforcementMain.diameter", written.reinforcementMain.diameter, read.reinforcementMain.diameter),
            Triple("reinforcementSecondary.diameter", written.reinforcementSecondary.diameter, read.reinforcementSecondary.diameter),
            Triple("topMeshBar.diameter", written.topMeshBar.diameter, read.topMeshBar.diameter)
        )

        for ((name, w, r) in doubles) println("ROUNDTRIP $name: written=$w read=$r")
        for ((name, w, r) in ints) println("ROUNDTRIP $name: written=$w read=$r")

        for ((name, w, r) in doubles) assertEquals("$name did not survive Gson", w, r, 0.0)
        for ((name, w, r) in ints) assertEquals("$name did not survive Gson", w, r)
    }
}
