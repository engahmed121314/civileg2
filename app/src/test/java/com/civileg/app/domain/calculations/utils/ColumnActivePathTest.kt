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
   // Complete on all three codes now. It was ECP-only because the ACI and SBC moment capacity had no hand case; it has
   // one now (ColumnMomentCapacityHandCaseTest), so a placed layout is a confirmed capacity there too and the page can
   // print a verdict instead of "NOT FULLY CHECKED" for two codes of three. The invariant this test is named for is the
   // assertion below it, and it is unchanged: confirmed safe needs both.
   assertTrue("$code: a placed layout on a hand-checked capacity is a complete assessment", r.assessmentComplete)
   assertEquals(r.isSafe && r.assessmentComplete,r.confirmedSafe)
  }
  val round=engine().designColumn(400.0,400.0,500.0,10.0,10.0,30.0,400.0,DesignCode.ECP,isCircular=true,clearHeight=3000.0)
  // The ring is placed by the layout rule now, so a circle's assessment is complete like any other section's. The
  // invariant this test is named for is the assertion below it, and it is unchanged: confirmed safe needs both.
  assertTrue("the ring is placed, so the circular assessment is complete",round.assessmentComplete)
  assertEquals(round.isSafe && round.assessmentComplete,round.confirmedSafe)
  val big=engine().designColumn(300.0,300.0,3000.0,0.0,0.0,25.0,400.0,DesignCode.ECP,clearHeight=3000.0)
  assertFalse(big.confirmedSafe)
 }

 // The row runs on every code now, and each code's own method is what produced it. It used to decline for ACI and
 // SBC, which left two thirds of the page without a verdict: the method there is the section's own equilibrium in the
 // demand direction, the same contour the bars were chosen with, and it is named as a stated method because neither
 // code body carries a biaxial method. A circular section still reports no verdict - it is refused outright, and the
 // refusal row is the one that runs.
 @Test fun engineRowRunsForEveryCodeAndNamesItsMethod() {
  for(code in DesignCode.values()) {
   val r=engine().designColumn(400.0,400.0,1000.0,10.0,10.0,30.0,400.0,code,clearHeight=3000.0)
   val row=r.safetyChecks.first{it.name=="Biaxial Moment"}
   assertFalse("$code: the verdict ran",row.notAssessed)
   assertNull("$code: a row that ran carries no did-not-run reason",row.reason)
   assertTrue("$code: and a number",row.value>0.0)
  }
  val round=engine().designColumn(400.0,400.0,1000.0,10.0,10.0,30.0,400.0,DesignCode.ACI,isCircular=true,clearHeight=3000.0)
  // A circle reaches the same row as every other section now. The check still does not run on it - the contour is the
  // rectangular one - so the row says so rather than vanishing, and it carries no ratio: 0.0 against a 100 per cent
  // limit would read as a section with no biaxial demand.
  val biaxial=round.safetyChecks.firstOrNull{it.name=="Biaxial Moment"}
  assertNotNull("a circular section lists the row it did not run",biaxial)
  assertTrue("and says it did not run",biaxial!!.notAssessed)
  // The value stays finite and the flag says "no number": NaN as the marker poisoned every finiteness check on the
  // result, and an unstable column's output has to stay finite. What keeps a plausible zero off the page is the
  // notAssessed flag, which makes the card print the reason instead of the number.
  assertTrue("its value stays finite: ${biaxial.value}",biaxial.value.isFinite())
  assertEquals("and it carries the zero the flag explains",0.0,biaxial.value,0.0)
  assertTrue("and no shape refusal, because the shape designs",round.safetyChecks.none{it.name=="Circular section"})
 }
}
