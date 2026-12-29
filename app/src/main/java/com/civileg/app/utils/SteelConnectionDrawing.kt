package com.civileg.app.utils

import com.civileg.app.domain.entities.ConnectionDesignResult
import com.civileg.app.domain.entities.ConnectionType
import kotlin.math.roundToInt

/**
 * Derives the parameters used by the steel drawing (screen + PDF) from the actual connection design result.
 *
 * The state comes first, because a bolt is not a drawing style: a fabricator drills it. This object used to fall back to
 * 20 mm bolts in a count of four whenever [ConnectionType] was not Bolted or Hybrid, which includes Welded - so a
 * connection the design welded was drawn with four 20 mm bolts no design placed, and the same defaults covered the case
 * where no connection had been designed at all. Three states, and the drawing may only draw a bolt in the first:
 *
 *  - BOLTED: the design's own bolt diameter and count, from the connection type it selected.
 *  - WELDED: no bolts at all, and the weld the design states.
 *  - NOT_DESIGNED: no bolts, no weld, and a sentence saying the connection is not designed.
 *
 * Gauge and pitch are not stored on [ConnectionType]; they are derived from the bolt diameter using the AISC 360 J3.3
 * preferred spacing of 3.d (minimum 2.67.d), rounded to the nearest 5 mm, and they are 0 when there is no bolt.
 */
object SteelConnectionDrawing {

    enum class State {
        /** The design selected a bolted (or hybrid) connection and states its bolts. */
        BOLTED,

        /** The design welded the connection: there are no bolts to draw. */
        WELDED,

        /** No connection was designed, so nothing is drawn as one and the sheet says so. */
        NOT_DESIGNED
    }

    data class Params(
        val boltDia: Double,
        val boltCount: Int,
        val boltGauge: Double,
        val boltPitch: Double,
        val weldSize: Double,
        val state: State,
        /** The sentence the sheet prints beside the connection, empty when the design states everything it draws. */
        val note: String
    )

    fun from(connectionDesign: ConnectionDesignResult?): Params {
        val connection = connectionDesign?.connectionType
        val bolted = when (connection) {
            is ConnectionType.Bolted -> connection
            is ConnectionType.Hybrid -> connection.bolted
            else -> null
        }
        val weld = when (connection) {
            is ConnectionType.Welded -> connection.weldSize
            is ConnectionType.Hybrid -> connection.welded.weldSize
            else -> null
        }

        if (bolted != null) {
            val dia = bolted.boltDiameter
            val spacing = (3.0 * dia / 5.0).roundToInt() * 5.0
            return Params(
                boltDia = dia,
                boltCount = bolted.numberOfBolts,
                boltGauge = spacing,
                boltPitch = spacing,
                weldSize = weld ?: 0.0,
                state = State.BOLTED,
                note = ""
            )
        }
        if (weld != null) {
            return Params(
                boltDia = 0.0,
                boltCount = 0,
                boltGauge = 0.0,
                boltPitch = 0.0,
                weldSize = weld,
                state = State.WELDED,
                note = "WELDED CONNECTION: NO BOLTS. THE DESIGN WELDED THIS JOINT; THE WELD SIZE IS THE ONE IT STATES."
            )
        }
        return Params(
            boltDia = 0.0,
            boltCount = 0,
            boltGauge = 0.0,
            boltPitch = 0.0,
            weldSize = 0.0,
            state = State.NOT_DESIGNED,
            note = "CONNECTION NOT DESIGNED: NO BOLTS AND NO WELD ARE SHOWN. DESIGN THE CONNECTION BEFORE THIS SHEET IS ISSUED."
        )
    }
}
