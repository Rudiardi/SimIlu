package br.com.similu.ies

import kotlin.math.*

/** Distribuições sintéticas para demonstração; não representam ensaios de laboratório. */
object DidacticPhotometry {
    private val gamma = DoubleArray(19) { it * 10.0 }
    private val cPlanes = DoubleArray(37) { it * 10.0 }
    fun roadAsymmetric(): Photometry = create("Viária assimétrica didática", 80.0) { c, g ->
        if (g > 90.0) 0.0 else {
            val d = signedAngle(c - 62.0)
            val sigma = if (d < 0.0) 48.0 else 82.0
            exp(-0.5 * (d / sigma).pow(2)) * exp(-0.5 * ((g - 68.0) / 27.0).pow(2))
        }
    }
    fun circularSymmetric(): Photometry = create("Simétrica circular didática", 60.0) { _, g ->
        if (g > 90.0) 0.0 else exp(-0.5 * ((g - 58.0) / 31.0).pow(2))
    }
    fun downlight(): Photometry = create("Downlight didático", 35.0) { _, g ->
        if (g >= 90.0) 0.0 else cos(Math.toRadians(g)).coerceAtLeast(0.0).pow(5.0)
    }
    private fun create(label: String, watts: Double, distribution: (Double, Double) -> Double): Photometry {
        val rows = Array(cPlanes.size) { ci ->
            DoubleArray(gamma.size) { gi -> 1050.0 * distribution(cPlanes[ci], gamma[gi]).coerceAtLeast(0.0) }
        }
        return Photometry(
            label, 1, 10000.0, 1.0, gamma.copyOf(), cPlanes.copyOf(), rows, "NONE",
            photometricType = 1, ballastFactor = 1.0, inputWatts = watts,
            info = PhotometryInfo(manufacturer = "SimIlu", luminaire = label,
                other = "Fotometria sintética gerada por fórmula; apenas didática."),
            warnings = listOf("DIDÁTICA: distribuição sintética. Não usar como arquivo de ensaio nem para dimensionamento executivo.")
        )
    }
    private fun signedAngle(value: Double): Double = ((value + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
}
