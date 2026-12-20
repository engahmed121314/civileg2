package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.StoreyDriftRow
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An unstated non-structural category is said, whether or not the chain has a storey to quote the limits at.
 *
 * The sheet's unstated branch calls unstatedNote for a plan whose category nobody entered. When the chain
 * came back with no rows the note returned an empty pair, so the sheet printed nothing at all - and a sheet that shows
 * drifts and no verdict, with no sentence saying why, reads as "drift is fine". Silence is the one answer this must
 * never give.
 */
class ECPStoreyDriftCategoryUnstatedTest {

    private fun chain(rows: List<StoreyDriftRow>) = ECPStoreyDrift.Chain(
        rows = rows, roofDcMm = 0.0, roofDsUncappedMm = 0.0, roofElasticMm = 0.0,
        roofDsMm = 0.0, capGoverned = false, heightM = 15.0
    )

    @Test fun `an empty chain still says the category is not stated`() {
        val (ar, en) = ECPStoreyDrift.unstatedNote(chain(emptyList()), ECPStoreyDrift.StructureDescription())
        assertTrue("the English sentence must print: '$en'", en.contains("is not stated"))
        assertTrue("the Arabic sentence must print: '$ar'", ar.isNotBlank())
    }

    @Test fun `the sentence without a storey quotes no limit, because it has no storey to quote it at`() {
        val (_, en) = ECPStoreyDrift.unstatedNote(chain(emptyList()), ECPStoreyDrift.StructureDescription())
        assertTrue("no per-storey numbers in the short form: '$en'", !en.contains("storey 0") && !en.contains("h = 0"))
        assertTrue("it still names the clause", en.contains("8-8-3-2"))
    }
}
