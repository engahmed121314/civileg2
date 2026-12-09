package com.civileg.app.domain.calculations.detailing

/**
 * One bar's cut to the stock length, with the lap splice at each joint. This lived inside the drawing class, where it
 * was written for the sheets; it is a rule about steel, not about drawing, so it lives next to the lap it depends on and
 * every member that issues a schedule reads it here.
 *
 * The bodies are unchanged by the move: declarations, doc comments and constants are as they were in
 * ElementDxfDrawings.Detailing, and the callers in the drawing file now name this object instead.
 */
object StockSplice {

    const val STOCK_MM = 12000.0 // 12 m commercial stock bar length, the project owner's rule (Dec 3); not a code value

    /** Tension development length, SBC 304-CR-2018 Table 25.4.2.2 (good-spacing row), psi_e = 1, lambda = 1. */
    fun ld(db: Double, fyMpa: Double, fcPrimeMpa: Double, top: Boolean): Double {
        val k = if (db <= 20.0) 2.1 else 1.7
        val psiT = if (top) 1.3 else 1.0
        val psiS = if (db <= 20.0) 0.8 else 1.0
        val base = fyMpa * psiT * 1.0 * psiS / (k * kotlin.math.sqrt(fcPrimeMpa)) * db
        return maxOf(base, 300.0)
    }

    /**
     * Tension development length from cube strength, ECP 203-2025 clause 4-2-5-4-1 (Eq. 4-66/4-67 with
     * Tables 4-7, 4-8 and 4-9; minimum the greater of 40 db and 300 mm). One-line delegate to
     * [com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension], the canonical ECP
     * implementation - no second copy of the formula here.
     */
    fun ldEcp(db: Double, fyMpa: Double, fcuMpa: Double, top: Boolean): Double =
        com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension(fcuMpa, fyMpa, db, top).length

    /** Largest bar diameter that may be lap spliced, ECP 203-2025 4-2-5-4-1; larger bars take welded or mechanical splices. */
    const val MAX_LAP_DIA_MM = 32.0

    /**
     * ECP lap splice length = 1.3 x lb, ECP 203-2025 4-2-5-4-1 (verified on the code scan, printed
     * eq. 4-57/4-58): every cut lands all splices of the bar at the same section, the case that takes
     * the 1.3 multiplier. Bars over [MAX_LAP_DIA_MM] may not be lap spliced at all (coupler or weld) -
     * [ecpStockWire] turns that case into a printed warning instead of a lapped schedule.
     */
    fun lapEcp(db: Double, fyMpa: Double, fcuMpa: Double, top: Boolean): Double = 1.3 * ldEcp(db, fyMpa, fcuMpa, top)

    /**
     * ECP production wiring of one bar to the 12 m stock: the split to schedule, or the warning the sheet
     * prints instead. A null pair for any other code, missing strengths, or a bar that fits the stock, so
     * non-ECP sheets stay byte-identical. A bar over [MAX_LAP_DIA_MM] longer than the stock may not be lap
     * spliced (ECP 203-2025 4-2-5-4-1): no split is computed and the warning sends the fabricator to
     * welded or mechanical splices.
     */
    fun ecpStockWire(code: String, mark: String, requiredMm: Double, db: Double, fyMpa: Double, fcuMpa: Double, top: Boolean): Pair<StockSplit?, String?> {
        if (code != "ECP" || fyMpa <= 0.0 || fcuMpa <= 0.0 || requiredMm <= STOCK_MM) return null to null
        if (db > MAX_LAP_DIA_MM) {
            return null to ("MARK " + mark + " Ø" + Math.round(db) + ": BAR " + Math.round(requiredMm) + " mm LONGER THAN THE 12 m STOCK; LAP SPLICES NOT PERMITTED OVER Ø" + Math.round(MAX_LAP_DIA_MM) + " (ECP 203-2025 4-2-5-4-1): WELDED OR MECHANICAL SPLICES, SEGMENTATION NOT COMPUTED")
        }
        return stockSplit(requiredMm, db, fyMpa, fcuMpa, 0.0, top) to null
    }

    /** Real cut of one bar that must cover [requiredMm]: segments of at most [STOCK_MM] joined by lap splices. */
    data class StockSplit(
        val lapMm: Double,
        val laps: Int,
        /** Segment lengths in mm, each at most STOCK_MM, summing to requiredMm + laps x lapMm. */
        val segments: List<Double>,
        /** Splice centre positions in mm from the bar start. */
        val spliceCentres: List<Double>
    ) {
        val totalCutMm: Double get() = segments.sum()
    }

    /**
     * Splits a bar of required length [requiredMm] into stock segments with laps. ECP (fcuMpa > 0) uses
     * [lapEcp]; SBC/ACI (fcPrimeMpa > 0) uses Class B = 1.3 ld (Table 25.5.2.1, at least 300 mm).
     * Null when no strength is known or the bar fits the stock: nothing is invented then.
     */
    fun stockSplit(requiredMm: Double, db: Double, fyMpa: Double, fcuMpa: Double, fcPrimeMpa: Double, top: Boolean): StockSplit? {
        if (requiredMm <= STOCK_MM || fyMpa <= 0.0 || (fcuMpa <= 0.0 && fcPrimeMpa <= 0.0)) return null
        val lap = if (fcuMpa > 0.0) lapEcp(db, fyMpa, fcuMpa, top) else maxOf(1.3 * ld(db, fyMpa, fcPrimeMpa, top), 300.0)
        if (lap >= STOCK_MM) return null
        val laps = kotlin.math.ceil((requiredMm - STOCK_MM) / (STOCK_MM - lap)).toInt()
        val segs = ArrayList<Double>()
        var remaining = requiredMm + laps * lap
        while (remaining > STOCK_MM) { segs += STOCK_MM; remaining -= STOCK_MM }
        segs += remaining
        val centres = (1..laps).map { it * STOCK_MM - lap / 2.0 }
        return StockSplit(lap, laps, segs, centres)
    }

    /** Cutting length with lap splices when the bar exceeds the stock length (see [stockSplit]). */
    fun withLaps(cut: Double, db: Double, fyMpa: Double, fcPrimeMpa: Double, top: Boolean): Pair<Double, Int> {
        val sp = stockSplit(cut, db, fyMpa, 0.0, fcPrimeMpa, top) ?: return cut to 0
        return sp.totalCutMm to sp.laps
    }

    /** Largest bar diameter that may be lap spliced, SBC 304-CR-2018 25.5.1.1: bars larger than Dia 36 take welded or mechanical splices. Separate from [MAX_LAP_DIA_MM] because the two codes set different limits. */
    const val MAX_LAP_DIA_SBC_MM = 36.0

    /** Cube-to-cylinder conversion the app uses when a page holds only fcu: f'c = 0.8 fcu. A convention, not a clause, so [stockWire] prints it with the row. */
    const val FC_FROM_FCU = 0.8

    /** A number printed the way the sheets print it: whole where it is whole, one decimal otherwise. */
    private fun fmt(v: Double): String =
        if (kotlin.math.abs(v - Math.round(v).toDouble()) < 0.05) Math.round(v).toString() else String.format(java.util.Locale.US, "%.1f", v)

    /**
     * SBC Class B tension lap, SBC 304-CR-2018 25.5.2.1 with Table 25.5.2.1: the greater of 1.3 ld and 300 mm.
     * Class B is the class because a stock split puts every splice of the bar at one section, so 100 per cent of the
     * bars are spliced within the required lap length. ld is 25.4.2.1(a) by Table 25.4.2.2, which is [ld].
     */
    fun lapSbc(db: Double, fyMpa: Double, fcPrimeMpa: Double, top: Boolean): Double =
        maxOf(1.3 * ld(db, fyMpa, fcPrimeMpa, top), 300.0)

    /**
     * Production wiring of one bar to the 12 m stock, for every code. Returns the split to schedule and the line the
     * sheet prints with the row, or null to null for a bar that fits the stock.
     *  - ECP splits with [lapEcp] and refuses a lap over [MAX_LAP_DIA_MM] (ECP 203-2025 4-2-5-4-1).
     *  - SBC splits with [lapSbc] and refuses a lap over [MAX_LAP_DIA_SBC_MM] (SBC 304-CR-2018 25.5.1.1), and the row
     *    states the class, the clause and the strength the lap was computed from.
     *  - ACI computes nothing: no ACI reference is held in this app, and a splice length is not something to invent.
     *    The row says the bar as drawn is longer than the stock and the splice is left to the detailer.
     */
    fun stockWire(code: String, mark: String, requiredMm: Double, db: Double, fyMpa: Double, fcuMpa: Double, fcPrimeMpa: Double, top: Boolean): Pair<StockSplit?, String?> {
        if (requiredMm <= STOCK_MM || fyMpa <= 0.0) return null to null
        val head = "MARK " + mark + " Ø" + Math.round(db) + ": BAR " + Math.round(requiredMm) + " mm LONGER THAN THE 12 m STOCK; "
        if (code == "ECP") {
            if (fcuMpa <= 0.0) return null to (head + "NO LAP SPLICE IS COMPUTED (no concrete strength on this record)")
            if (db > MAX_LAP_DIA_MM) {
                return null to (head + "LAP SPLICES NOT PERMITTED OVER Ø" + Math.round(MAX_LAP_DIA_MM) + " (ECP 203-2025 4-2-5-4-1): WELDED OR MECHANICAL SPLICES, SEGMENTATION NOT COMPUTED")
            }
            return stockSplit(requiredMm, db, fyMpa, fcuMpa, 0.0, top) to null
        }
        if (code == "SBC") {
            val fcGiven = fcPrimeMpa > 0.0
            val fc = if (fcGiven) fcPrimeMpa else FC_FROM_FCU * fcuMpa
            if (fc <= 0.0) return null to (head + "NO LAP SPLICE IS COMPUTED (no concrete strength on this record)")
            if (db > MAX_LAP_DIA_SBC_MM) {
                return null to (head + "LAP SPLICES NOT PERMITTED OVER Dia " + Math.round(MAX_LAP_DIA_SBC_MM) + " (SBC 304-CR-2018 25.5.1.1): WELDED OR MECHANICAL SPLICES, SEGMENTATION NOT COMPUTED")
            }
            val split = stockSplit(requiredMm, db, fyMpa, 0.0, fc, top)
            val strength = if (fcGiven) "f'c = " + fmt(fc) + " MPa (the value entered)" else "f'c = 0.8 x " + fmt(fcuMpa) + " = " + fmt(fc) + " MPa (f'c is derived from the fcu = " + fmt(fcuMpa) + " MPa entered, fcu being a cube strength)"
            val rule = "SBC 304-CR-2018 25.5.2.1, Table 25.5.2.1: Class B tension lap = greater of 1.3 ld and 300 mm, the class that applies because a stock split lands every splice at one section (100 per cent spliced); ld by 25.4.2.1(a) from Table 25.4.2.2; " + strength
            return split to rule
        }
        // ACI and any code without a splice rule in hand: the bar is stated, not spliced.
        return null to (head + "NO SPLICE IS COMPUTED ON THIS SHEET: THE BAR AS DRAWN CANNOT BE SUPPLIED IN ONE PIECE, AND THE SPLICE IS LEFT TO THE DETAILER")
    }
}
