// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.security

import android.content.Context
import android.util.Log
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityTokenRequest

/**
 * Play Integrity token request.
 *
 * `play` distribution flavor only. This is the one place in the app that touches
 * `com.google.android.play.core`, and it needs Play services on the device, so it lives in
 * `src/play` and the free (AppGallery/sideload) build neither compiles it nor carries the
 * dependency. `PlaySafetyChecker.getSecurityReport()`, which both flavors run from
 * `CivilEGApplication`, never calls Play.
 *
 * Developer: Eng. Ahmed Magdy | engahmed121314@gmail.com
 */
object PlayIntegrityChecker {

    /**
     * Request an integrity token from Google Play.
     * Note: Full security requires server-side verification of this token.
     */
    fun checkIntegrity(context: Context, cloudProjectNumber: Long) {
        val integrityManager = IntegrityManagerFactory.create(context)

        val integrityTokenRequest = IntegrityTokenRequest.builder()
            .setCloudProjectNumber(cloudProjectNumber)
            .build()

        integrityManager.requestIntegrityToken(integrityTokenRequest)
            .addOnSuccessListener { response ->
                val token = response.token()
                Log.d("PlaySafety", "Integrity token received successfully")
                // Here you would send the token to your backend for verification
            }
            .addOnFailureListener { e ->
                Log.w("PlaySafety", "Integrity check failed: ${e.message}")
            }
    }
}
