// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import android.content.Context
import org.json.JSONObject

/**
 * Stores the section's advanced settings per project.
 *
 * They are kept beside the plan rather than inside it because they are not the plan: a storey's height is the
 * building, while the standard storey height is what the section falls back to when the building has none. Keeping
 * them separate also means a plan saved before this page existed reads back exactly as it did.
 *
 * A value that cannot be read falls back to the standard, never to a number invented here: the standards live in
 * [SectionSettings] with the pages they came from.
 */
object Plan2DSectionSettingsStore {

    private const val PREFS = "plan2d_section_settings"

    fun load(context: Context, projectId: Long): SectionSettings {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(projectId), null)
            ?: return SectionSettings()
        return runCatching {
            val o = JSONObject(raw)
            val d = SectionSettings()
            SectionSettings(
                storeyHeightMm = o.optDouble("storeyHeightMm", d.storeyHeightMm),
                foundationDepthMm = o.optDouble("foundationDepthMm", d.foundationDepthMm),
                slabDeadLoadKnm2 = o.numberOrNull("slabDeadLoadKnm2") ?: d.slabDeadLoadKnm2,
                slabLiveLoadKnm2 = o.numberOrNull("slabLiveLoadKnm2") ?: d.slabLiveLoadKnm2,
                beamDeadLoadKnm = o.numberOrNull("beamDeadLoadKnm") ?: d.beamDeadLoadKnm,
                beamLiveLoadKnm = o.numberOrNull("beamLiveLoadKnm") ?: d.beamLiveLoadKnm,
                slabTrialThicknessMm = o.optDouble("slabTrialThicknessMm", d.slabTrialThicknessMm),
                slabBarDiameterMm = o.optInt("slabBarDiameterMm", d.slabBarDiameterMm),
                beamWidthMm = o.optDouble("beamWidthMm", d.beamWidthMm),
                beamDepthMm = o.optDouble("beamDepthMm", d.beamDepthMm),
                beamBarDiameterMm = o.optInt("beamBarDiameterMm", d.beamBarDiameterMm)
            )
        }.getOrDefault(SectionSettings())
    }

    fun save(context: Context, projectId: Long, settings: SectionSettings) {
        val o = JSONObject()
            .put("storeyHeightMm", settings.storeyHeightMm)
            .put("foundationDepthMm", settings.foundationDepthMm)
            .put("slabTrialThicknessMm", settings.slabTrialThicknessMm)
            .put("slabBarDiameterMm", settings.slabBarDiameterMm)
            .put("beamWidthMm", settings.beamWidthMm)
            .put("beamDepthMm", settings.beamDepthMm)
            .put("beamBarDiameterMm", settings.beamBarDiameterMm)
        // A null load is written as JSON null and read back as null: a load the engineer cleared must not come back
        // as the standard on the next open, because the design would then run on a number he removed.
        o.put("slabDeadLoadKnm2", settings.slabDeadLoadKnm2 ?: JSONObject.NULL)
        o.put("slabLiveLoadKnm2", settings.slabLiveLoadKnm2 ?: JSONObject.NULL)
        o.put("beamDeadLoadKnm", settings.beamDeadLoadKnm ?: JSONObject.NULL)
        o.put("beamLiveLoadKnm", settings.beamLiveLoadKnm ?: JSONObject.NULL)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key(projectId), o.toString()).apply()
    }

    private fun key(projectId: Long) = "project_$projectId"

    private fun JSONObject.numberOrNull(name: String): Double? {
        if (!has(name) || isNull(name)) return null
        return optDouble(name).takeIf { !it.isNaN() }
    }
}
