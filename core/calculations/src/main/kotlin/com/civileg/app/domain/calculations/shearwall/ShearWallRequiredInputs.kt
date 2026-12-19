package com.civileg.app.domain.calculations.shearwall

/**
 * What the wall page must have before it designs anything, and the sentence it says when it does not have it.
 *
 * hu is a simple input - geometry every wall has - so the page refuses to design without it. The effective depth d is
 * not: a simple user does not know the wall's shear depth, and the code gives none, which is why the field exists. So
 * d does not refuse the page. The row that needs it waits instead: with no d the wall-shear row is simply not there,
 * rather than the page demanding an answer to a question the user cannot answer before it will design his wall.
 *
 * Neither is defaulted. The engine's own note says the code gives no wall d for qu = Q/(bw d), Eq 4-24, so a depth
 * cannot be invented; and hu is the clear height between restraints, not the storey height, so nothing on the page can
 * be used to derive it.
 *
 * The messages live here rather than in the screen so a test can assert the sentence a reader will actually see.
 */
object ShearWallRequiredInputs {

    enum class Field { CLEAR_HEIGHT, SHEAR_DEPTH }

    /** [field] is the one to mark in error; [messageAr] and [messageEn] are what the page shows. */
    data class Refusal(val field: Field, val messageAr: String, val messageEn: String)

    const val CLEAR_HEIGHT_REQUIRED_EN =
        "Not calculated. Enter the clear storey height hu: the clear height between restraints, which is not the storey height."
    const val CLEAR_HEIGHT_REQUIRED_AR =
        "لم يتم الحساب، أدخل الارتفاع الصافي للدور hu: هو الارتفاع الصافي بين القيود، وليس ارتفاع الدور"

    const val SHEAR_DEPTH_INVALID_EN =
        "Not calculated. Effective depth d must be greater than 0 and not more than the wall length."
    const val SHEAR_DEPTH_INVALID_AR =
        "لم يتم الحساب، العمق الفعال d يجب أن يكون أكبر من صفر ولا يزيد عن طول الحائط"

    /**
     * Null when the page may design; a refusal otherwise.
     *
     * A blank depth is never a refusal, whatever the wall type: the wall-shear row is absent until it is given. A
     * typed depth still has to be in range, because a number out of range is a mistake rather than an omission.
     */
    fun check(
        clearHeightText: String,
        shearDepthText: String,
        ductile: Boolean,
        wallLengthMm: Double
    ): Refusal? {
        val hu = clearHeightText.trim()
        if (hu.isEmpty()) {
            return Refusal(Field.CLEAR_HEIGHT, CLEAR_HEIGHT_REQUIRED_AR, CLEAR_HEIGHT_REQUIRED_EN)
        }
        val huValue = hu.toDoubleOrNull()
        if (huValue == null || huValue <= 0.0) {
            return Refusal(
                Field.CLEAR_HEIGHT,
                "لم يتم الحساب، الارتفاع الصافي للدور hu يجب أن يكون أكبر من صفر",
                "Not calculated. Clear storey height hu must be greater than 0 mm."
            )
        }

        val d = shearDepthText.trim()
        if (d.isEmpty()) return null
        val dValue = d.toDoubleOrNull()
        if (dValue == null || dValue <= 0.0 || dValue > wallLengthMm) {
            return Refusal(Field.SHEAR_DEPTH, SHEAR_DEPTH_INVALID_AR, SHEAR_DEPTH_INVALID_EN)
        }
        return null
    }
}
