package eg.civil.core

data class BeamInput(val widthMm: Double, val depthMm: Double, val muKnm: Double, val fcu: Double, val fy: Double)

object BeamCalc {
    fun requiredSteelAreaMm2(input: BeamInput): Double {
        val d = input.depthMm - 50.0
        val muNmm = input.muKnm * 1.0e6
        val jd = 0.826 * d
        return muNmm / (input.fy / 1.15 * jd)
    }
    fun version(): String = "minikmp-ohos-0.1"
}
