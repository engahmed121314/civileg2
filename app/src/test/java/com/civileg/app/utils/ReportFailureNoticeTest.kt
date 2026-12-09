package com.civileg.app.utils

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.R
import com.civileg.app.trial.TrialQuota
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReportFailureNoticeTest {

    private val base: Context get() = ApplicationProvider.getApplicationContext()
    private fun localized(tag: String): Context =
        base.createConfigurationContext(Configuration().apply { setLocale(Locale.forLanguageTag(tag)) })

    @After fun reset() { TrialQuota.enabledOverride = null }

    @Test fun `a null pdf produces the message`() {
        assertNotNull(reportFailureNotice(localized("en"), null))
    }

    @Test fun `a successful export produces no message`() {
        assertNull(reportFailureNotice(localized("en"), File("Column_Report_1.pdf")))
        assertNull(reportFailureNotice(localized("ar"), File("Column_Report_1.pdf")))
    }

    @Test fun `the message is in the app language`() {
        val en = reportFailureNotice(localized("en"), null)!!
        val ar = reportFailureNotice(localized("ar"), null)!!
        assertEquals(localized("en").getString(R.string.export_report_failed), en)
        assertEquals(localized("ar").getString(R.string.export_report_failed), ar)
        assertTrue("the Arabic text must be Arabic", ar.any { it in '\u0600'..'\u06FF' })
        assertTrue("the English text must not be Arabic", en.none { it in '\u0600'..'\u06FF' })
        assertTrue(en != ar)
    }

    @Test fun `a spent free-trial quota is left to the trial dialog`() {
        TrialQuota.enabledOverride = true
        TrialQuota.init(base)
        repeat(TrialQuota.MAX_REPORTS) { TrialQuota.tryExport(com.civileg.app.trial.TrialKind.REPORT) }
        assertNull(reportFailureNotice(localized("en"), null))
    }

    private fun announced(block: () -> Unit): List<String> {
        val got = mutableListOf<String>()
        kotlinx.coroutines.runBlocking {
            val job = launch(kotlinx.coroutines.Dispatchers.Unconfined) { ExportFailures.failed.collect { got += it } }
            block()
            job.cancel()
        }
        return got
    }

    @Test fun `a null pdf is announced once to the host`() {
        val ctx = localized("ar")
        val got = announced { announceReportFailure(ctx, null) }
        assertEquals(listOf(ctx.getString(R.string.export_report_failed)), got)
    }

    @Test fun `a successful export announces nothing`() {
        assertTrue(announced { announceReportFailure(localized("en"), File("x.pdf")) }.isEmpty())
    }
}
