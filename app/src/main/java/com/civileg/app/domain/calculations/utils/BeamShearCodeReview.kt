package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.beam.LinkSteelType
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*
import java.io.Serializable

/** Numeric vertical-link checks for the stated editions. These checks do not
 * establish seismic/torsion, hook anchorage, critical-section location or
 * actual cover applicability. Failure requires redesign, never input clamping.
 */
object BeamShearCodeReview {
    data class Check(val name: String,val value: Double,val limit: Double,val unit: String,
        val passed: Boolean,val clause: String,val redesign: String,
        /**
         * A statement of fact about the section, not a verdict on it. It carries a demand and the clause that places
         * it and no pass or fail, and it stays out of [Review.numericChecksPass]: the demand it reports is already
         * checked by the section-maximum and the adopted-link rows, and a third verdict on the same number with a
         * different limit is how a correct design gets failed.
         */
        val informational: Boolean = false,
        /**
         * True when the row could not be assessed. It is neither a pass nor a fail, and it must not leave the list:
         * dropped, a check that never ran reads as one the design passed. Encoded as a failure it lies the other way,
         * and a reader redraws a section that was never judged. The same two flags and the same [reason] field the
         * shared check types carry, so the page, the card and the report have one shape to read.
         */
        val notAssessed: Boolean = false,
        /** Why the row did not run: the input that is missing or the clause that could not be read. Null when it ran. */
        val reason: String? = null): Serializable {
        /**
         * The two numbers this row is a verdict on, in the row's own unit: what the design used and the limit it was
         * checked against. A row that prints PASS with neither is a verdict the reader cannot check, and on the
         * spacing row the value is the adopted spacing - which the shear design may not have set at all, since a
         * beam the concrete alone carries takes a detailing minimum. The page prints this next to the row name.
         */
        val numbers: String get() {
            fun fmt(v: Double): String =
                if (abs(v - round(v)) < 1e-9) String.format(java.util.Locale.US, "%.0f", v)
                else String.format(java.util.Locale.US, "%.3f", v).trimEnd('0').trimEnd('.')
            // A statement has no limit to print: it reports where the section is, and the rows that compare the
            // demand carry the limits. Printing a NaN limit beside the number would read as a check that broke.
            if (notAssessed) return ""
            if (informational) return fmt(value) + " " + unit
            return fmt(value) + " " + unit + " / " + fmt(limit) + " " + unit
        }
    }
    data class Review(val basis: String,val capacityKn: Double,val checks: List<Check>,
        val unresolved: List<String>,
        /**
         * What this design assumes, as statements rather than warnings. The report prints them as a basis block above
         * its verdict, so a reader sees what the PASS rests on instead of a warning underneath it. They are not
         * unresolved: nothing here is waiting on an answer - the design stands on them, and the report says so.
         */
        val assumptions: List<String> = emptyList()): Serializable {
        /**
         * True when every row that was judged passed, and at least one row was judged.
         *
         * The empty half is not pedantry: `all` over an empty list is true, so a review that produced no rows read as a
         * design that passed every check it was judged on, when it was judged on none. Informational and not-assessed
         * rows are excluded from both halves - they are not verdicts - which is why the first term exists.
         */
        val numericChecksPass: Boolean get()=
            checks.any { !it.informational && !it.notAssessed } &&
                checks.all { it.informational || it.notAssessed || it.passed }
        /**
         * The rows that were judged and did not pass. A not-assessed row is not a failure - it was never judged -
         * and asking that question with `filterNot { it.passed }` gets it wrong, because a not-assessed row carries
         * `passed = false`. That is why this accessor exists rather than a convention: a consumer that has to know
         * about a second field to ask "did anything fail" is a consumer that will eventually forget.
         */
        val failedChecks: List<Check> get()=checks.filter { !it.informational && !it.notAssessed && !it.passed }
        /** The rows that could not be judged, each carrying the input or clause that stopped it. */
        val notAssessedChecks: List<Check> get()=checks.filter { it.notAssessed }
        val codeAcceptanceComplete: Boolean get()=numericChecksPass && unresolved.isEmpty()
    }
    fun review(code: DesignCode,fcu: Double,fy: Double,width: Double,depth: Double,
        effectiveDepth: Double,demandKn: Double,diameterMm: Double,legs: Int,spacingMm: Double,
        bentShearKn: Double = 0.0,
        // ECP 4-2-2-1-6 item أ states the percentage floor in words, keyed to the steel type: 0.15 per cent for
        // ordinary plain steel, 0.10 per cent for high-strength deformed steel. The type is an input, and an
        // undeclared type takes the plain-steel floor and says so in [Review.unresolved].
        linkSteelType: LinkSteelType = LinkSteelType.NOT_ENTERED,
        // The section's own cover. It was missing here, which is why the review could only say the link closure
        // needed case data.
        coverMm: Double = 0.0): Review {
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
        /** A fact about the section that carries no verdict: the number and the clause that places it, nothing else. */
        fun statement(name:String,value:Double,unit:String,clause:String,sentence:String) {
            checks.add(Check(name,value,Double.NaN,unit,true,clause,sentence,informational=true))
        }
        val av=legs*PI*diameterMm*diameterMm/4.0
        val avPerMm=av/spacingMm
        val basis=when(code){DesignCode.ECP->"ECP 203";DesignCode.ACI->"ACI 318";DesignCode.SBC->"SBC 304"}
        val capacity:Double
        if(code==DesignCode.ECP) {
            val vc=0.12*sqrt(fcu/1.5)*width*effectiveDepth/1000
            val vs=avPerMm*minOf(fy,420.0)/1.15*effectiveDepth/1000
            val vmax=minOf(0.7*sqrt(fcu/1.5),4.4)*width*effectiveDepth/1000
            capacity=minOf(vc+vs,vmax)
            maximum("Maximum section shear",demandKn,vmax,"kN","4-27","Increase web width/effective depth or concrete strength; closer links alone cannot fix this limit")
            // The 0.4/fy term stays inside the maxOf: at fy 240 it gives 0.001667 against a 0.0010 floor, so a
            // plain table lookup would understate the minimum exactly where the clause asks for more.
            val tableFloor = linkSteelType.floorRatio
            minimum("Web steel per unit length",avPerMm,maxOf(0.4/minOf(fy,420.0),tableFloor)*width,"mm2/mm","4-40","Increase link area/legs or reduce spacing")
            minimum("Link diameter",diameterMm,8.0,"mm","4-2-2-1-6","Adopt links at least8mm in diameter")
            minimum("Number of link legs",legs.toDouble(),if(width>=400 || width>depth)4.0 else 2.0,"legs","4-2-2-1-6","Provide at least4legs and verify transverse leg spacing at most250mm")
            maximum("Vertical-link longitudinal spacing",spacingMm,200.0,"mm","4-2-2-1-6","Reduce longitudinal link spacing to at most200mm")
        } else {
            // Current app input is cube strength. Conversion is explicitly
            // listed as an unresolved material-basis fact, never code approval.
            val fc=0.8*fcu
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
        // ECP 4-2-4-1-1 (أ): the shear force is in general the one computed at the support faces. Items أ and ب allow
        // d/2 only for an indirect support or for a concentrated load within 2d of the face, and this page carries no
        // input for either, so the face governs and the reduction is refused rather than assumed. Item ج keeps the
        // shear constant between the face and that section, which is why the face value is the whole span's demand.
        // A row taken at d instead would understate the demand by the load over d on every beam - 105.6 kN becomes
        // 86.8 kN on the page's own case - so the row carries the face demand and says which item places it.
        // Each code places the section in its own words, so the row cites its own lane and never another code's
        // provision. SBC 304 9.4.3.1 permits Vu at the face for a beam integral with its supports, and
        // 9.4.3.2 permits d only where the reaction introduces compression into the end region, the loads sit at or
        // near the top surface and no concentrated load falls between the face and the section - none of which this
        // page has an input for, so the face governs there too. ACI 318 9.4.3.1 permits Vu at the face for a beam
        // built integrally with its supports, and 9.4.3.2 permits d only where (a) the reaction introduces compression
        // into the end region, (b) the loads are applied at or near the top surface and (c) no concentrated load falls
        // between the face and the section. Those are the same three conditions, and this page carries an input for
        // none of them, so the face governs on all three codes and each lane cites its own print.
        // A statement, not a verdict. The demand at the face is already checked twice in this review - against the
        // section maximum and against the adopted links - so this row's job is to say where the section is, which the
        // report was silent about. It carries the number, the clause and the refusal, and no pass or fail.
        statement("Shear at the support face",demandKn,"kN",
            when(code){
                DesignCode.ECP -> "4-2-4-1-1 (أ)"
                DesignCode.SBC -> "9.4.3.1"
                DesignCode.ACI -> "9.4.3.1"
                else -> "location provision not yet cited"
            },
            if(code==DesignCode.ECP) "The d/2 reduction of 4-2-4-1-1 items أ and ب is not taken: this page carries no input for an indirect support or for a load within 2d of the face"
            else if(code==DesignCode.SBC) "The d of 9.4.3.2 is not taken: its conditions are not established by any input on this page"
            else if(code==DesignCode.ACI) "The d of 9.4.3.2 is not taken: items (a) to (c) are not established by any input on this page"
            else "The placement of the section in this code is not cited; the face value is not less than the demand at any section further in")
        // The hook the sheet states - 135 degrees, a 4 db bend and an extension of max(6 db, 75 mm) - turns inward
        // across the section. If it does not fit the clear width inside the links, the sheet is drawing a detail the
        // bar cannot make, and that is a fact about this section, not about case data.
        if (coverMm <= 0.0) {
            // Without the cover this row cannot run, and it used to disappear - which on the page reads as a check
            // nothing contradicted. It stays in the list as a third state, with the input it is missing.
            checks.add(Check("Link closure inside the section", 0.0, Double.NaN, "", false, "", "",
                notAssessed = true,
                reason = "The link closure cannot be checked without the section's cover, and this page supplied none"))
        } else {
            val bendMm = 4.0 * diameterMm
            val extensionMm = maxOf(6.0 * diameterMm, 75.0)
            val clearInsideMm = width - 2.0 * coverMm - 2.0 * diameterMm
            minimum("Link closure inside the section",clearInsideMm,bendMm + extensionMm,"mm",
                if(code==DesignCode.ECP) "SBC 304 Table 25.3.2 - no ECP hook provision read"
                else "SBC 304 Table 25.3.2",
                "The hook cannot be formed inside this section: widen it, reduce the cover or use a smaller link")
        }
        // What the design stands on. These are not questions waiting on an answer, so they are not unresolved: the
        // report prints them as a basis block above its verdict, and a reader sees what the PASS rests on.
        val assumptions=buildList {
            // Three different statements, because the floor and the reason for it differ: declared plain steel, declared
            // high-grade deformed steel, or a type nobody entered. One sentence for all three would be false for two.
            if(code==DesignCode.ECP && linkSteelType == LinkSteelType.NOT_ENTERED)
                add("The link steel type is not entered; the minimum ratio uses the plain-steel floor 0.0015 of ECP 4-2-2-1-6 item a, not the 0.0010 high-grade deformed-steel floor")
            if(code==DesignCode.ECP && linkSteelType == LinkSteelType.MILD_PLAIN)
                add("Links are ordinary plain steel: the web-steel floor is 0.15 per cent (0.0015) of ECP 4-2-2-1-6 item a")
            if(code==DesignCode.ECP && linkSteelType == LinkSteelType.HIGH_GRADE_DEFORMED)
                add("Links are high-grade deformed steel: the web-steel floor is 0.10 per cent (0.0010) because ECP 4-2-2-1-6 item a keys it to the steel type, not because the app chose it")
            add("The member is an ordinary nonprestressed gravity beam: no torsion and no seismic design requirement")
            if(code==DesignCode.ECP) add("The shear is taken at the support face under ECP 4-2-4-1-1; the d/2 reduction of items أ and ب is not taken because this page carries no input for an indirect support or for a load within 2d of the face")
            if(code==DesignCode.SBC) add("The shear is taken at the support face under SBC 304 9.4.3.1; the d of 9.4.3.2 is not taken because its conditions - compression introduced into the end region by the reaction, loads at or near the top surface, and no concentrated load between the face and the section - are not established by any input on this page")
            if(code==DesignCode.ACI) add("The shear is taken at the support face under ACI 318 9.4.3.1; the d of 9.4.3.2 is not taken because its conditions (a) to (c) - compression introduced into the end region by the reaction, loads applied at or near the top surface, and no concentrated load between the face and the section - are not established by any input on this page")
            if(code==DesignCode.ECP) add("The link closure is checked against SBC 304 Table 25.3.2 because no ECP hook provision has been read yet; when the ECP detailing clause is read the row cites it and this sentence goes")
        }
        val unresolved=buildList {
            if(code!=DesignCode.ECP) add("Explicit cylinder concrete strength required; existing0.8cube conversion is not verified project material data")
        }
        return Review(basis,capacity,checks.toList(),unresolved,assumptions)
    }
}
