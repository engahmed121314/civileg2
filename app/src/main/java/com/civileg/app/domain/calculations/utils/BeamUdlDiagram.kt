// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

/** Elastic UDL equilibrium, fixed end is x=0. Uses the solved shear, including self-weight. */
object BeamUdlDiagram {
 data class Sample(val xM: Double,val momentKnM: Double,val shearKn: Double)
 fun samples(spanM: Double, appliedShearKn: Double, support: CalculatorEngine.SupportType, intervals: Int=100): List<Sample> {
  require(spanM.isFinite() && spanM>0 && appliedShearKn.isFinite() && appliedShearKn>=0 && intervals>0)
  // Exhaustive over the enum, with no else arm: a support added later must be given a shape here before this
  // compiles, instead of falling into the simply supported shape. Hinged-hinged and roller-hinged are both
  // simply supported.
  val w=appliedShearKn/spanM * when(support) {
   CalculatorEngine.SupportType.CANTILEVER -> 1.0
   CalculatorEngine.SupportType.FIXED_HINGED -> 8.0/5.0
   CalculatorEngine.SupportType.FIXED_FIXED,
   CalculatorEngine.SupportType.HINGED_HINGED,
   CalculatorEngine.SupportType.ROLLER_HINGED -> 2.0
  }
  return (0..intervals).map { i ->
   val x=spanM*i/intervals
   val (m,v)=when(support) {
    CalculatorEngine.SupportType.CANTILEVER -> Pair(-w*(spanM-x)*(spanM-x)/2,w*(spanM-x))
    CalculatorEngine.SupportType.FIXED_FIXED -> Pair(-w*spanM*spanM/12+w*spanM*x/2-w*x*x/2,w*spanM/2-w*x)
    CalculatorEngine.SupportType.FIXED_HINGED -> Pair(-w*spanM*spanM/8+5*w*spanM*x/8-w*x*x/2,5*w*spanM/8-w*x)
    CalculatorEngine.SupportType.HINGED_HINGED,
    CalculatorEngine.SupportType.ROLLER_HINGED -> Pair(w*x*(spanM-x)/2,w*spanM/2-w*x)
   }
   Sample(x,m,v)
  }
 }
}
