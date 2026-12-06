package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode

/**
 * A zone-based seismic design was asked for a code that defines no zones.
 *
 * SBC 301-CR-2018 has no zone map: its seismic input is Ss, S1 and TL, and the engine for it is
 * [com.civileg.app.domain.calculations.sbc.SbcSeismic301], reached through
 * [com.civileg.app.domain.calculations.sbc.SbcSeismic301Adapter]. The zone interface cannot express that
 * basis, so this is a refusal and not a fallback: substituting an ECP zone for an SBC design would invent
 * an input the code does not have.
 *
 * Typed so a caller can tell it apart from a bad input, and carries the code it refused.
 */
class SeismicBasisRefusal(val code: DesignCode) : IllegalArgumentException(
    "${code.name} ${code.version} defines no seismic zones: this zone-based design cannot run on it. " +
        "SBC 301-CR-2018 takes Ss, S1 and TL through SbcSeismic301, not a zone."
)
