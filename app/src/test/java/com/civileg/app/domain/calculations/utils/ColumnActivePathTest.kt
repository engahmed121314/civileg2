package com.civileg.app.domain.calculations.utils
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test
class ColumnActivePathTest {
 private fun engine(): CalculatorEngine {
  // No SettingsManager field is used by the path under test. Avoid a compile-time
  // dependency on JDK-internal packages that Android's unit-test bootclasspath hides.
  val type=Class.forName("sun.misc.Unsafe")
  val field=type.getDeclaredField("theUnsafe").apply { isAccessible=true }
  return type.getMethod("allocateInstance",Class::class.java)
   .invoke(field.get(null),CalculatorEngine::class.java) as CalculatorEngine
 }

 @Test fun unavailableCapacityWithDemandDoesNotPass() {
  for(c in listOf(0.0,Double.NaN,Double.POSITIVE_INFINITY,-1.0)) {
   val r=ColumnMomentReview.assess(DesignCode.ECP,10.0,0.0,c,100.0)
   assertFalse(r.passed);assertFalse(r.assessed)
  }
 }
 @Test fun unusedAxisCapacityDoesNotInvalidateAssessedAxis() {
  val r=ColumnMomentReview.assess(DesignCode.ECP,10.0,0.0,100.0,0.0)
  assertTrue(r.passed);assertTrue(r.assessed)
 }
 @Test fun biaxialSumStillGoverns() {
  assertFalse(ColumnMomentReview.assess(DesignCode.ECP,80.0,80.0,100.0,100.0).passed)
  assertTrue(ColumnMomentReview.assess(DesignCode.ECP,50.0,50.0,100.0,100.0).passed)
 }
 // Hand calc: 8 bars phi20 -> As = 8 * pi * 20^2 / 4 = 8 * 314.159 = 2513.27 mm2 (gross 400x400 = 160000, 1.57 percent).
 // Entered bars must be returned as entered and be the steel used by the checks; they never become automatic bars.
 @Test fun manualBarsAreAppliedAsEntered() {
  for(code in DesignCode.values()) {
   val r=engine().designColumn(400.0,400.0,1000.0,10.0,10.0,30.0,400.0,code,
     clearHeight=1000.0,autoOptimize=false,manualNumBars=8,preferredDiameter=20)
   assertEquals(8,r.reinforcement.numBars)
   assertEquals(20,r.reinforcement.diameter)
   assertEquals(8*Math.PI*400.0/4.0, 2513.27, 0.01)
   assertEquals(2513.27*1000.0*7850.0/1e9, r.reinforcement.weightKg, 0.01)
   assertTrue(r.warnings.any{it.contains("Entered bars")})
  }
 }
 // Ties follow the entered bar. ECP 203-2025 Sec 6-4-7 (g,h): dia >= max(8, bar/4), s <= min(15 x bar, 200).
 // phi12: 15*12 = 180 mm (below the 200 cap); phi20: 15*20 = 300 -> 200. App keeps its 10 mm tie floor.
 // SBC 304-CR-18 25.7.2.1-2: s <= min(16 db, 48 dtie, smallest dimension); phi12: 16*12 = 192 mm, tie dia 10 (bars <= 32).
 @Test fun manualBarsSizeTheTiesFromTheEnteredDiameter() {
  val ecp=engine().designColumn(400.0,400.0,1000.0,10.0,10.0,30.0,400.0,DesignCode.ECP,
    clearHeight=1000.0,autoOptimize=false,manualNumBars=8,preferredDiameter=12)
  assertEquals(10,ecp.stirrups.diameter)
  assertEquals(180.0,ecp.stirrups.spacing,0.01)
  val sbc=engine().designColumn(400.0,400.0,1000.0,10.0,10.0,30.0,400.0,DesignCode.SBC,
    clearHeight=1000.0,autoOptimize=false,manualNumBars=8,preferredDiameter=12)
  assertEquals(10,sbc.stirrups.diameter)
  assertEquals(192.0,sbc.stirrups.spacing,0.01)
 }
 @Test fun incompleteAssessmentIsNeverConfirmedSafe() {
  for(code in DesignCode.values()) {
   val r=engine().designColumn(400.0,400.0,500.0,10.0,10.0,30.0,400.0,code,clearHeight=3000.0)
   // set by the computation: complete exactly when every bar was placed at its layout position
   assertEquals(code==DesignCode.ECP,r.assessmentComplete) // ECP: bars placed and hand case pinned; ACI/SBC: gated until their hand case is pinned
   if(code!=DesignCode.ECP) assertTrue(r.momentBasisNote!!.contains("not confirmed for"))
   assertEquals(r.isSafe && r.assessmentComplete,r.confirmedSafe)
  }
  val round=engine().designColumn(400.0,400.0,500.0,10.0,10.0,30.0,400.0,DesignCode.ECP,isCircular=true,clearHeight=3000.0)
  assertFalse("a circular section is not placed by the layout rule",round.assessmentComplete)
  assertFalse(round.confirmedSafe)
  val big=engine().designColumn(300.0,300.0,3000.0,0.0,0.0,25.0,400.0,DesignCode.ECP,clearHeight=3000.0)
  assertFalse(big.confirmedSafe)
 }

 // The page prints the refusal in place of the numbers, and the row name carries no method when no method ran.
 @Test fun engineRowRefusesForAciAndSbcAndNamesTheMethodForEcp() {
  for(code in DesignCode.values()) {
   val r=engine().designColumn(400.0,400.0,1000.0,10.0,10.0,30.0,400.0,code,clearHeight=3000.0)
   val row=r.safetyChecks.first{it.name=="Biaxial Moment"}
   if(code==DesignCode.ECP) {
    assertFalse("ECP: the contour ran",row.notAssessed)
    assertNull(row.reason)
    assertTrue(row.value>0.0)
   } else {
    assertTrue("$code: the row must not run",row.notAssessed)
    assertFalse(row.isSafe)
    assertEquals(0.0,row.value,0.0)
    assertTrue(row.reason!!.contains("No biaxial moment verdict"))
   }
  }
 }
}
