package com.civileg.app.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.SteelInputs
import com.civileg.app.domain.entities.SteelMemberType
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.SettingsManager
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The steel member sheet, from the design to a file on disk, in three steps that fail separately.
 *
 * The page's DXF control existed but wrote nothing on a device (run 48742164314, page steel_member: "no .dxf
 * file appeared in the app documents folder"), and nothing recorded which half failed, because the export path
 * catches a failure into a toast. These three assertions separate the halves:
 *
 *  1. the builder returns a drawing for a designed member - if this fails the export never had anything to write;
 *  2. the exporter writes a non-empty file for that drawing - if this fails the builder was fine and the write is;
 *  3. the written file carries DXF sections and a terminator - a file that exists but is not a drawing is not a sheet.
 *
 * The trial drawing quota in [DxfExporter.exportDxf] returns null without throwing, which is why assertion 2 is
 * separate from assertion 1 and not folded into it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SteelMemberDxfExportTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    /** A designed member: the real engine, a mocked repository and settings manager. */
    private fun designedViewModel(): SteelViewModel {
        val engine = CalculatorEngine(mockk(relaxed = true))
        val vm = SteelViewModel(mockk<DesignRepository>(relaxed = true), engine, mockk<SettingsManager>(relaxed = true))
        val section = engine.getSteelSectionLibrary().values.firstOrNull()?.firstOrNull()
        assertNotNull("the steel section library is empty, so no member can be designed here", section)
        vm.calculateSteelMember(
            section = section!!,
            memberType = SteelMemberType.COLUMN,
            inputs = SteelInputs(
                axialLoad = 500.0, moment = 100.0, shear = 50.0, unbracedLength = 3000.0, length = 3000.0
            ),
            code = DesignCode.ECP
        )
        assertNotNull("the design produced no member result, so there is nothing to export", vm.result.value)
        return vm
    }

    private fun exportedFile(): File {
        val vm = designedViewModel()
        val drawing = vm.buildDxfDrawing()
        assertNotNull("buildDxfDrawing returned no drawing for a designed member", drawing)
        val target = File(context.cacheDir, "steel-member-dxf-test.dxf")
        target.delete()
        val written = DxfExporter.forExport(context).exportDxf(drawing!!, target.absolutePath)
        assertNotNull("the exporter wrote no file: the drawing was built and the write returned null", written)
        assertTrue("the exporter wrote a file of " + written!!.length() + " bytes", written.length() > 1000)
        return written
    }

    @Test
    fun `the member sheet builder returns a drawing for a designed member`() {
        val vm = designedViewModel()
        assertNotNull(
            "buildDxfDrawing returned no drawing for a designed member: the export would write nothing",
            vm.buildDxfDrawing()
        )
    }

    @Test
    fun `the exporter writes a non-empty dxf file for that drawing`() {
        val file = exportedFile()
        assertTrue("the file is empty", file.length() > 0)
    }

    @Test
    fun `the written file carries dxf sections and a terminator`() {
        val file = exportedFile()
        val text = file.readText(Charsets.US_ASCII)
        assertTrue("no SECTION record in the file: it is not a DXF", text.contains("SECTION"))
        assertTrue("no ENTITIES section in the file: it carries no drawing", text.contains("ENTITIES"))
        assertTrue("no EOF terminator in the file: the DXF is truncated", text.trimEnd().endsWith("EOF"))
        assertTrue("the file is " + text.lines().size + " lines, too few for a sheet", text.lines().size > 100)
    }
}
