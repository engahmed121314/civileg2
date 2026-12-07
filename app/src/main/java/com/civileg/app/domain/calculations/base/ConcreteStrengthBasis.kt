package com.civileg.app.domain.calculations.base

/**
 * Which strength the user entered. ACI designs on f'c, the cylinder strength; an
 * Egyptian or Saudi engineer usually holds a cube strength fcu. The 0.8 factor
 * between them is the app's convention, not a clause, so the reader has to be
 * able to say which number he entered and see both on the sheet.
 */
enum class ConcreteStrengthBasis(val labelEn: String, val labelAr: String) {
    CUBE_FCU("Cube strength fcu (converted f'c = 0.8 fcu)", "مقاومة المكعب fcu (يُحوَّل f'c = 0.8 fcu)"),
    CYLINDER_FC("Cylinder strength f'c (entered directly)", "مقاومة الأسطوانة f'c (تُدخَل مباشرة)")
}
