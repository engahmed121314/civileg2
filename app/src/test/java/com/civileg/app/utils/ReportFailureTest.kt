package com.civileg.app.utils

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.R
import com.civileg.app.trial.TrialEndedException
import com.civileg.app.trial.TrialKind
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReportFailureTest {

    private val base: Context get() = ApplicationProvider.getApplicationContext()
    private fun localized(tag: String): Context =
        base.createConfigurationContext(Configuration().apply { setLocale(Locale.forLanguageTag(tag)) })
    private fun isArabic(s: String) = s.any { it in '\u0600'..'\u06FF' }

    // ---- classification: by type, and the quota check comes first ----

    @Test fun `a spent quota is QUOTA even though it is an IOException`() {
        val e = TrialEndedException(TrialKind.REPORT, "ended")
        assertTrue(e is IOException)
        assertEquals(ReportFailureKind.QUOTA, classifyReportFailure(e))
    }

    @Test fun `other IO failures are STORAGE`() {
        assertEquals(ReportFailureKind.STORAGE, classifyReportFailure(IOException("anything")))
        assertEquals(ReportFailureKind.STORAGE, classifyReportFailure(FileNotFoundException("x")))
    }

    @Test fun `everything else is OTHER, whatever the message says`() {
        assertEquals(ReportFailureKind.OTHER, classifyReportFailure(IllegalStateException("No space left on device")))
        assertEquals(ReportFailureKind.OTHER, classifyReportFailure(Error("boom")))
    }

    @Test fun `a real unwritable output path is classified STORAGE`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "civileg-unwritable-${System.nanoTime()}").apply { mkdirs() }
        val result = ProfessionalEnglishPdfReporter.generateReport(
            reportType = ProfessionalEnglishPdfReporter.ReportType.GENERIC,
            title = "t", subtitle = "", designCode = "", inputs = emptyMap(), results = emptyMap(),
            safetyChecks = emptyList(), isSafe = true,
            outputPath = dir.absolutePath // a directory, so the writer cannot open it as a file
        )
        assertEquals(ReportResult.Failed(ReportFailureKind.STORAGE), result)
        assertNull(result.fileOrNull)
    }

    // ---- the one mapping from kind to sentence ----

    @Test fun `QUOTA has no sentence, its own dialog speaks`() {
        assertNull(reportFailureNotice(localized("en"), ReportFailureKind.QUOTA))
    }

    @Test fun `STORAGE tells the user to free space, in both languages, without claiming the disk is full`() {
        val en = reportFailureNotice(localized("en"), ReportFailureKind.STORAGE)!!
        val ar = reportFailureNotice(localized("ar"), ReportFailureKind.STORAGE)!!
        assertEquals(localized("en").getString(R.string.export_failed_storage), en)
        assertEquals(localized("ar").getString(R.string.export_failed_storage), ar)
        assertTrue(en.contains("space", ignoreCase = true))
        assertFalse(en.contains("full", ignoreCase = true))
        assertTrue(isArabic(ar)); assertFalse(isArabic(en))
    }

    @Test fun `OTHER says only that no report was made, and gives no instruction`() {
        val en = reportFailureNotice(localized("en"), ReportFailureKind.OTHER)!!
        val ar = reportFailureNotice(localized("ar"), ReportFailureKind.OTHER)!!
        assertEquals(localized("en").getString(R.string.export_report_failed), en)
        assertEquals(localized("ar").getString(R.string.export_report_failed), ar)
        assertFalse(en.contains("try again", ignoreCase = true))
        assertFalse(ar.contains("حاول"))
        assertTrue(isArabic(ar)); assertFalse(isArabic(en))
    }

    @Test fun `the three kinds do not share a sentence`() {
        val s = ReportFailureKind.values().mapNotNull { reportFailureNotice(localized("en"), it) }
        assertEquals(s.size, s.toSet().size)
    }

    // ---- what the host is handed ----

    private fun announced(block: () -> Unit): List<String> {
        val got = mutableListOf<String>()
        runBlocking {
            val job = launch(Dispatchers.Unconfined) { ExportFailures.failed.collect { got += it } }
            block()
            job.cancel()
        }
        return got
    }

    @Test fun `a failure is announced once with its kind's sentence`() {
        val ctx = localized("ar")
        assertEquals(
            listOf(ctx.getString(R.string.export_failed_storage)),
            announced { announceReportFailure(ctx, ReportResult.Failed(ReportFailureKind.STORAGE)) }
        )
        assertEquals(
            listOf(ctx.getString(R.string.export_report_failed)),
            announced { announceReportFailure(ctx, ReportResult.Failed(ReportFailureKind.OTHER)) }
        )
    }

    @Test fun `a created report and a quota failure announce nothing`() {
        assertTrue(announced { announceReportFailure(localized("en"), ReportResult.Created(File("x.pdf"))) }.isEmpty())
        assertTrue(announced { announceReportFailure(localized("en"), ReportResult.Failed(ReportFailureKind.QUOTA)) }.isEmpty())
    }

    @Test fun `every report stage is entered, in order, on a successful run`() {
        val out = File(System.getProperty("java.io.tmpdir"), "civileg-stages-${System.nanoTime()}.pdf")
        val seen = mutableListOf<ReportStage>()
        val result = ProfessionalEnglishPdfReporter.generateReport(
            reportType = ProfessionalEnglishPdfReporter.ReportType.GENERIC,
            title = "t", subtitle = "", designCode = "", inputs = emptyMap(), results = emptyMap(),
            safetyChecks = emptyList(), isSafe = true,
            outputPath = out.absolutePath,
            onStage = { seen += it }
        )
        assertTrue("report was not created: $result", result is ReportResult.Created)
        assertEquals(ReportStage.values().toList(), seen)
        out.delete()
    }

    @Test fun `a failure logs the stage it was in`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "civileg-stage-fail-${System.nanoTime()}").apply { mkdirs() }
        val seen = mutableListOf<ReportStage>()
        ProfessionalEnglishPdfReporter.generateReport(
            reportType = ProfessionalEnglishPdfReporter.ReportType.GENERIC,
            title = "t", subtitle = "", designCode = "", inputs = emptyMap(), results = emptyMap(),
            safetyChecks = emptyList(), isSafe = true,
            outputPath = dir.absolutePath, onStage = { seen += it }
        )
        assertEquals(listOf(ReportStage.CREATE_DOCUMENT), seen)
    }
}
