// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * How a compression element of a section behaves before it buckles: compact, non-compact or slender.
 *
 * The verdict is one word and it means the same thing in every code - a compact element reaches its plastic moment,
 * a slender one does not reach yield in the element - so it belongs to no single engine. It was declared inside the
 * AISC engine, which made every other code's classification look like a borrowed AISC idea: an ECP classifier
 * returning a type owned by the AISC engine is the same defect as an ECP card printing AISC limits, wearing a
 * different coat.
 *
 * The limits that produce the verdict are the code's own - AISC Table B4.1 for AISC, ECP 205 Table 2.12 for ECP -
 * and they stay in their own engines.
 */
@Parcelize
enum class ElementClassification : Parcelable { COMPACT, NONCOMPACT, SLENDER }
