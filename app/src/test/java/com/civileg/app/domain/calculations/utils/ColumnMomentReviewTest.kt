// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils
import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test
class ColumnMomentReviewTest {
 // Hand calc, ECP 203-2025 6-4-6-2 item 5, Eq [6-47], with Table 6-12-ج read as printed.
 // Pu,applied/Pu = 1000/2000 = 0.50 lies between the 0.40 row (1.20) and the 0.60 row (1.25). The table carries no
 // interpolation, so the largest tabulated ratio not above the demand governs: alpha_c = 1.20, not 1.225.
 // 0.5^1.20 = 0.435275, so u = 0.870551 <= 1 and the column passes.
 // An interpolating implementation returns 0.855625 here; this test fails on it, which is the point.
 @Test fun ecpContourTakesTheLowerTabulatedAlphaBetweenRows() {
  val r=ColumnMomentReview.assess(DesignCode.ECP,200.0,150.0,400.0,300.0,1000.0,2000.0)
  assertTrue(r.assessed);assertTrue(r.passed)
  assertEquals(0.870551,r.utilization,1e-6)
  assertTrue(r.basis.contains("1.20"));assertTrue(r.basis.contains("no interpolation"))
 }
 // Table 6-12-ج as printed: each row's alpha_c holds until the next tabulated ratio is reached.
 @Test fun table612JehIsSteppedNotInterpolated() {
  assertEquals(1.20,EcpColumnRules.alphaN(0.0),0.0)
  assertEquals(1.20,EcpColumnRules.alphaN(0.40),0.0)
  assertEquals(1.20,EcpColumnRules.alphaN(0.50),0.0)
  assertEquals(1.20,EcpColumnRules.alphaN(0.59),0.0)
  assertEquals(1.25,EcpColumnRules.alphaN(0.60),0.0)
  assertEquals(1.25,EcpColumnRules.alphaN(0.79),0.0)
  assertEquals(1.30,EcpColumnRules.alphaN(0.80),0.0)
  assertEquals(1.30,EcpColumnRules.alphaN(0.99),0.0)
  assertEquals(1.40,EcpColumnRules.alphaN(1.00),0.0)
 }
 // Same code and same table node: Pu,applied/Pu = 0.8 -> alpha_c = 1.30.
 // 0.75^1.30 = 0.687986 and 0.833333^1.30 = 0.788977, so u = 1.476963 > 1: the column fails.
 @Test fun ecpContourFailsAtHandCheckedValue() {
  val r=ColumnMomentReview.assess(DesignCode.ECP,300.0,250.0,400.0,300.0,1600.0,2000.0)
  assertTrue(r.assessed);assertFalse(r.passed)
  assertEquals(1.476963,r.utilization,1e-6)
 }
 // No verdict without a capacity to compare against: a refusal with a reason, never a number.
 @Test fun ecpWithoutCapacityIsRefusedNotPassed() {
  for(c in listOf(0.0,Double.NaN,Double.POSITIVE_INFINITY,-1.0)) {
   val r=ColumnMomentReview.assess(DesignCode.ECP,10.0,10.0,c,100.0)
   assertFalse(r.assessed);assertFalse(r.passed)
   assertEquals(0.0,r.utilization,0.0)
   assertTrue(r.reason!!.isNotBlank());assertEquals("",r.basis)
  }
 }
 @Test fun zeroDemandIsAnAssessedZero() {
  val r=ColumnMomentReview.assess(DesignCode.ECP,0.0,0.0,400.0,300.0,1000.0,2000.0)
  assertTrue(r.assessed);assertTrue(r.passed);assertEquals(0.0,r.utilization,0.0)
 }
 // ACI and SBC: no biaxial method in the code body, and the commentary that carries one is not held.
 // The row must say so and carry no number and no pass.
 @Test fun aciAndSbcReportNoVerdict() {
  for(code in listOf(DesignCode.ACI,DesignCode.SBC)) {
   for(axial in listOf(0.0,1000.0)) {
    val r=ColumnMomentReview.assess(code,200.0,150.0,400.0,300.0,axial,2000.0)
    assertFalse("$code must not report a biaxial verdict",r.assessed)
    assertFalse(r.passed)
    assertEquals(0.0,r.utilization,0.0)
    assertEquals("",r.basis)
    val reason=r.reason!!
    assertTrue(reason.contains("commentary"))
    assertTrue(reason.contains(if(code==DesignCode.SBC) "SBC 304" else "ACI 318"))
   }
  }
 }
}
