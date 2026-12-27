// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.DesignCodeStore
import com.civileg.app.ui.defaultDesignCode
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * How the stored Default Design Code is read. One stored value, two readers: the SettingsManager getter and the
 * DesignCodeStore that the advanced screens seed from. Both are read while a page is opening, so both must survive a
 * stored name the enum no longer knows: a throw there takes the page down before it renders anything.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultDesignCodeReadTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Write the stored value directly, the way an older build or a hand-edited prefs file would leave it. */
    private fun store(name: String?) {
        val edit = context.getSharedPreferences(DesignCodeStore.PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (name == null) edit.remove(DesignCodeStore.KEY_DESIGN_CODE)
        else edit.putString(DesignCodeStore.KEY_DESIGN_CODE, name)
        edit.commit()
    }

    @Test
    fun settingsManagerReadsTheStoredCode() {
        store(DesignCode.SBC.name)
        assertEquals(DesignCode.SBC, SettingsManager(context).defaultDesignCode)
    }

    @Test
    fun settingsManagerFallsBackOnAnUnknownStoredName() {
        store("NOT_A_DESIGN_CODE")
        assertEquals(DesignCode.ECP, SettingsManager(context).defaultDesignCode)
    }

    @Test
    fun settingsManagerDefaultsToEcpWhenNothingIsStored() {
        store(null)
        assertEquals(DesignCode.ECP, SettingsManager(context).defaultDesignCode)
    }

    @Test
    fun theSeedReturnsTheStoredCode() {
        store(DesignCode.ACI.name)
        assertEquals(DesignCode.ACI, DesignCodeStore.load(context))
        assertEquals(DesignCode.ACI, defaultDesignCode())
    }

    @Test
    fun theSeedFallsBackOnAnUnknownStoredName() {
        store("NOT_A_DESIGN_CODE")
        assertEquals(DesignCode.ECP, DesignCodeStore.load(context))
        assertEquals(DesignCode.ECP, defaultDesignCode())
    }
}
