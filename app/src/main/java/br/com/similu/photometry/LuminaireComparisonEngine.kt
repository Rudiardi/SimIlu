package br.com.similu.photometry

import br.com.similu.ies.Photometry
import kotlin.math.abs

data class LuminaireComparison(
    val a: Metrics,
    val b: Metrics,
    val averageDifference: Double,
    val minimumDifference: Double,
    val maximumDifference: Double,
    val uniformityDifference: Double
)

object LuminaireComparisonEngine {
    /** Executa o mesmo motor fotométrico para A e B; não altera a física do cálculo. */
    fun calculate(
        iesA: Photometry, iesB: Photometry, config: RoadConfig,
        mfA: Double, fluxA: Double, rotationA: Double,
        mfB: Double, fluxB: Double, rotationB: Double,
        tilt: Double = 0.0, refined: Boolean = false
    ): LuminaireComparison {
        val a = LightingEngine.calculate(iesA, config, mfA, fluxA, tilt, rotationA, refined)
        val b = LightingEngine.calculate(iesB, config, mfB, fluxB, tilt, rotationB, refined)
        return LuminaireComparison(
            a, b,
            abs(a.average - b.average),
            abs(a.minimum - b.minimum),
            abs(a.maximum - b.maximum),
            abs(a.uniformity - b.uniformity)
        )
    }
}
