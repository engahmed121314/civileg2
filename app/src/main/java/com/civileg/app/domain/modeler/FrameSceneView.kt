// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.modeler

data class FrameSceneView(
    val scale: Float,
    val panX: Float,
    val panY: Float,
    val width: Int,
    val height: Int,
    val gridMm: Int,
    val layers: ModelerLayerVisibility = ModelerLayerVisibility()
) {
    val isValid: Boolean
        get() = scale.isFinite() && scale > 0f &&
            panX.isFinite() && panY.isFinite() &&
            width > 0 && height > 0
}
