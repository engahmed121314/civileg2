package com.civileg.app.domain.calculations.beam

/**
 * Which member ECP 203-2025 4-2-2-1-6(د)(٢) is being asked about.
 *
 * The clause requires the elements it names to be designed on the basis that shear is resisted by the concrete alone,
 * per Eq (4-29): footings and slabs generally, flat slabs under 250 mm, and beams whose height does not exceed 250 mm,
 * 2.5 x the flange thickness or half the web width, whichever is greater. It names buried beams and hollow slabs as
 * that beam case. Nothing on the beam page can tell which of the two a beam is, so the page asks.
 *
 * [NOT_ENTERED] is an unanswered input, not the mildest case: while it stands the case is not taken and the links are
 * the clause's minimum for a beam.
 */
enum class ConcreteOnlyShearCase(val labelEn: String, val labelAr: String) {
    NOT_ENTERED(
        "not entered",
        "لم يُدخَل"
    ),
    BURIED_BEAM(
        "buried beam",
        "كمرة مدفونة"
    ),
    HOLLOW_SLAB(
        "hollow slab",
        "بلاطة مفرغة"
    )
}
