// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils
import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.SlabDesignResult
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
class HordiAcceptanceCompatibilityTest {
 @Test fun oldPayloadRemainsUnassessedDespiteLegacyGreenNumericFlag() {
  val g=Gson()
  val old="""{"isSafe":true}"""
  val a=g.fromJson(old,SlabDesignResult::class.java)
  val b=g.fromJson(old,CalculatorEngine.SlabResult::class.java)
  assertTrue(a.isSafe);assertTrue(b.isSafe)
  assertFalse(a.engineeringAcceptance);assertFalse(b.engineeringAcceptance)
  assertNull(a.barBondClass);assertNull(b.barBondClass)
  assertFalse(a.serviceabilityAssessed);assertFalse(b.serviceabilityAssessed)
 }
 @Test fun booleansWithoutKnownMaterialNeverQualifyOrPersistDerivedGetter() {
  val g=Gson()
  for (surface in listOf("null","\"UNKNOWN\"","\"UNRECOGNIZED_LEGACY\"")) {
   val data="""{"isSafe":true,"bondClassAssessed":true,"serviceabilityAssessed":true,"barBondClass":$surface,"engineeringAcceptance":true}"""
   val a=g.fromJson(data,SlabDesignResult::class.java)
   val b=g.fromJson(data,CalculatorEngine.SlabResult::class.java)
   assertFalse(a.engineeringAcceptance);assertFalse(b.engineeringAcceptance)
   assertFalse(g.toJsonTree(a).asJsonObject.has("engineeringAcceptance"))
   assertFalse(g.toJsonTree(b).asJsonObject.has("engineeringAcceptance"))
  }
 }
 @Test fun calculationStepsRoundTripAsStepsNotMaps() {
  // A persisted result carries its steps as a concretely typed List<CalculationStep>, so Gson has a type token and
  // rebuilds the real class. The hazard is a persisted field declared as Any, Object or an interface: Gson then has no
  // token, hands back LinkedTreeMap, and the failure is a clean parse followed by a throw on the first property read.
  // This pins the concrete case so a future edit that loosens the declared type fails here instead of on a user's phone.
  val g=Gson()
  val json="""{"calculationSteps":[{"stepNumber":1,"title":"Step 1","formula":"f","formulaWithValues":"f = 1","result":"1"}]}"""
  val r=g.fromJson(json,CalculatorEngine.SlabResult::class.java)
  assertTrue(r.calculationSteps.isNotEmpty())
  // Held as Any on purpose: the declared element type is concrete, so an `is` check against a map on the typed
  // reference is a compile-time constant and the compiler rejects it as always false. Through Any it is a real check
  // of what Gson built, which is the whole question.
  val first: Any = r.calculationSteps.first()
  assertFalse("step came back as a ${first::class.java.name}",first is com.google.gson.internal.LinkedTreeMap<*,*>)
  assertTrue("step came back as a ${first::class.java.name}",first is CalculationStep)
 }
}
