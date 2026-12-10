package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*
import java.io.Serializable

/** Numeric vertical-link checks for the stated editions. Failure requires redesign, never input clamping.
 *
 * Every row this review returns is a comparison the code prints and the review computed: value, limit, unit and
 * the clause it came from. [Review.codeAcceptanceComplete] needs both halves: every numeric row passed AND every
 * caveat the case left open was answered.
 *
 * The caveats are the assumptions a check rests on - a cube-to-cylinder conversion, an undeclared link steel, a
 * gravity case nobody confirmed, detailing that needs the real drawing. Each one is listed only while its own
 * [CaseDeclarations] flag is false, so it is a question the case can answer, not a sentence that is always there.
 * A review that dropped them entirely would clear a verdict while the concrete strength was never confirmed as
 * project data, which is a silence, not a pass.
 */
object BeamShearCodeReview {
    data class Check(val name: String,val value: Double,val limit: Double,val unit: String,
        val passed: Boolean,val clause: String,val redesign: String): Serializable
    data class Review(val basis: String,val capacityKn: Double,val checks: List<Check>,
        val unresolved: List<String>,
        /**
         * The same open caveats, worded for the sheet: what the number rests on, not what is missing. A report that
         * prints a floor or a conversion without saying so is a number a reader cannot check, and the general band
         * ("the basis is not yet audited") does not say which assumption is behind which row.
         */
        val basisNotes: List<String> = emptyList()): Serializable {
        val numericChecksPass: Boolean get()=checks.all { it.passed }
        val codeAcceptanceComplete: Boolean get()=numericChecksPass && unresolved.isEmpty()
    }

    /**
     * What the case declared beyond its numbers. Each flag answers one caveat, and each false flag keeps its
     * caveat on the review, so the default is the same conservative review this engine has always returned.
     */
    data class CaseDeclarations(
        /** The strength entered IS the project's cylinder strength, not a cube value converted by 0.8. */
        val cylinderStrengthFromProjectData: Boolean = false,
        /** The links are high-grade deformed steel, so the plain-steel minimum ratio 0.0015 is not the basis. */
        val linkSteelIsHighGradeDeformed: Boolean = false,
        /** The case confirms an ordinary nonprestressed gravity beam, with no torsion or seismic requirement. */
        val gravityNoTorsionNoSeismic: Boolean = false,
        /** Effective depth, link anchorage/closure, leg arrangement and critical section come from case data. */
        val detailingFromCaseData: Boolean = false
    )

    /**
     * One assumption a check rests on, in both wordings: [question] is what the page shows while the case has not
     * answered it, [basis] is the line the sheet prints so a reader knows what the number rests on. One list, so the
     * two cannot drift apart.
     */
    private data class Caveat(val answered: Boolean, val question: String, val basis: String)

    fun review(code: DesignCode,fcu: Double,fy: Double,width: Double,depth: Double,
        effectiveDepth: Double,demandKn: Double,diameterMm: Double,legs: Int,spacingMm: Double,
        bentShearKn: Double = 0.0,declared: CaseDeclarations = CaseDeclarations()): Review {
        require(listOf(fcu,fy,width,depth,effectiveDepth,diameterMm,spacingMm).all { it.isFinite() && it>0 })
        require(demandKn.isFinite() && demandKn>=0 && legs>=2 && effectiveDepth<depth)
        require(bentShearKn.isFinite() && bentShearKn>=0)
        // The links answer the demand less the shear the bent-up bars carry; every section limit answers the whole demand.
        val linkDemandKn=maxOf(0.0,demandKn-bentShearKn)
        val checks=mutableListOf<Check>()
        fun maximum(name:String,value:Double,limit:Double,unit:String,clause:String,fix:String) {
            checks.add(Check(name,value,limit,unit,value<=limit+1e-9,clause,fix))
        }
        fun minimum(name:String,value:Double,limit:Double,unit:String,clause:String,fix:String) {
            checks.add(Check(name,value,limit,unit,value+1e-9>=limit,clause,fix))
        }
        val av=legs*PI*diameterMm*diameterMm/4.0
        val avPerMm=av/spacingMm
        val basis=when(code){DesignCode.ECP->"ECP203-2020";DesignCode.ACI->"ACI318M-14";DesignCode.SBC->"SBC304-CR-2018"}
        val capacity:Double
        if(code==DesignCode.ECP) {
            val vc=0.12*sqrt(fcu/1.5)*width*effectiveDepth/1000
            val vs=avPerMm*minOf(fy,420.0)/1.15*effectiveDepth/1000
            val vmax=minOf(0.7*sqrt(fcu/1.5),4.4)*width*effectiveDepth/1000
            capacity=minOf(vc+vs,vmax)
            maximum("Maximum section shear",demandKn,vmax,"kN","4-27","Increase web width/effective depth or concrete strength; closer links alone cannot fix this limit")
            // 4-2-2-1-6 with Eq [4-40]: the minimum web steel is 0.4/fy, and not less than 0.15% of b, or 0.10%
            // when the links are high-grade deformed. A case that declares high-grade links takes the clause's
            // 0.10% floor, not no floor: 0.4/fy is 0.000952 at fy 420, so a zero floor gave the declared case
            // 0.000952 b where the clause asks 0.0010 b, about 5% less web steel than the code requires.
            val shearFloor=if(declared.linkSteelIsHighGradeDeformed)0.0010 else 0.0015
            minimum("Web steel per unit length",avPerMm,maxOf(0.4/minOf(fy,420.0),shearFloor)*width,"mm2/mm","4-40","Increase link area/legs or reduce spacing")
            minimum("Link diameter",diameterMm,8.0,"mm","4-2-2-6(a)","Adopt links at least8mm in diameter")
            minimum("Number of link legs",legs.toDouble(),if(width>=400 || width>depth)4.0 else 2.0,"legs","4-2-2-6(b)","Provide at least4legs and verify transverse leg spacing at most250mm")
            maximum("Vertical-link longitudinal spacing",spacingMm,200.0,"mm","4-2-2-6(f)","Reduce longitudinal link spacing to at most200mm")
        } else {
            // The app's input is cube strength unless the case declared the entered value as the project's own
            // cylinder strength. The conversion is an assumption, so it is listed as an unresolved material-basis
            // fact while it is applied, and it is not applied when the case answered the question.
            val fc=if(declared.cylinderStrengthFromProjectData)fcu else 0.8*fcu
            val vc=0.17*sqrt(fc)*width*effectiveDepth/1000
            val vs=avPerMm*minOf(fy,420.0)*effectiveDepth/1000
            val vmax=0.75*(vc+0.66*sqrt(fc)*width*effectiveDepth/1000)
            capacity=minOf(0.75*(vc+vs),vmax)
            maximum("Maximum section shear",demandKn,vmax,"kN","22.5.1/22.5.10","Increase web width/effective depth or concrete strength; do not rely on more links alone")
            val requiredVs=maxOf(0.0,linkDemandKn/0.75-vc)
            val maxSpacing=if(maxOf(requiredVs,vs)<=0.33*sqrt(fc)*width*effectiveDepth/1000)minOf(effectiveDepth/2,600.0) else minOf(effectiveDepth/4,300.0)
            maximum("Vertical-link longitudinal spacing",spacingMm,maxSpacing,"mm","Table9.7.6.2.2","Reduce adopted spacing to computed maximum")
            if(demandKn>0.5*0.75*vc) minimum("Web steel per unit length",avPerMm,maxOf(0.062*sqrt(fc),0.35)*width/minOf(fy,420.0),"mm2/mm","Table9.6.3.3","Increase link area/legs or reduce spacing")
        }
        maximum("Adopted-link shear resistance",linkDemandKn,capacity,"kN",if(code==DesignCode.ECP)"4-30/4-34" else "22.5.10.5.3","Increase links or section within maximum-shear limit, then recalculate")
        // Each caveat carries both of its wordings; the ones this case has not answered are listed in both forms.
        val caveats=buildList {
            if(code!=DesignCode.ECP) add(Caveat(declared.cylinderStrengthFromProjectData,
                "Explicit cylinder concrete strength required; existing0.8cube conversion is not verified project material data",
                "Basis: the entered concrete strength is a cube value, and cylinder strength is taken as 0.8 of it. No project cylinder strength was supplied."))
            if(code==DesignCode.ECP) add(Caveat(declared.linkSteelIsHighGradeDeformed,
                "Link steel type is not asked on this page; the minimum web steel assumes plain-steel links and uses the 0.15% floor of 4-2-2-1-6 (Eq 4-40), not the 0.10% high-grade floor",
                "Basis: the page does not ask for the link steel type, so the minimum web steel assumes plain-steel links and takes the 0.15% floor of 4-2-2-1-6 (Eq 4-40) rather than the 0.10% floor for high-grade deformed links."))
            add(Caveat(declared.gravityNoTorsionNoSeismic,
                "Confirm ordinary nonprestressed gravity beam applicability, no torsion/seismic design requirement",
                "Basis: the design assumes an ordinary nonprestressed gravity beam, with no torsion and no seismic requirement."))
            add(Caveat(declared.detailingFromCaseData,
                "Actual effective depth, link anchorage/closure, transverse leg arrangement and critical-section/load position require case data",
                "Basis: effective depth, link anchorage and closure, transverse leg arrangement and critical-section position are taken from the entered geometry, not from case data."))
        }
        return Review(basis,capacity,checks.toList(),
            caveats.filterNot { it.answered }.map { it.question },
            caveats.filterNot { it.answered }.map { it.basis })
    }
}
