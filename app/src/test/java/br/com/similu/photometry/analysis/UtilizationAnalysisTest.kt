package br.com.similu.photometry.analysis

import br.com.similu.ies.Photometry
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.atan

class UtilizationAnalysisTest {
    private fun uniformSphere() = Photometry(
        label = "Esfera", lamps = 1, lumensPerLamp = 4.0 * PI * 100.0,
        candelaMultiplier = 1.0, verticalAngles = doubleArrayOf(0.0, 90.0, 180.0),
        horizontalAngles = doubleArrayOf(0.0),
        candela = arrayOf(doubleArrayOf(100.0, 100.0, 100.0)), tilt = "NONE"
    )

    @Test fun halfPlaneUtilizationMatchesAnalyticalUniformSphere() {
        val result = UtilizationAnalysis.calculate(uniformSphere(), 4.0, 0.0, 4.0, 4.0)
        val expected = atan(1.0) / (2.0 * PI)
        assertEquals(expected, result.streetValues[0], 0.004)
        assertEquals(expected, result.sidewalkValues[0], 0.004)
    }

    @Test fun utilizationIncreasesWithWidthAndIsSymmetricForUniformPhotometry() {
        val result = UtilizationAnalysis.calculate(uniformSphere(), 6.0, 0.0, 12.0, 12.0)
        for (i in 1 until result.streetValues.size) {
            assertTrue(result.streetValues[i] >= result.streetValues[i - 1])
            assertEquals(result.streetValues[i], result.sidewalkValues[i], 1e-9)
        }
        assertEquals(result.configuredStreetFactor, result.configuredSidewalkFactor, 1e-9)
    }

    @Test fun configuredWidthsArePreserved() {
        val result = UtilizationAnalysis.calculate(uniformSphere(), 8.0, 0.0, 5.5, 2.0)
        assertEquals(5.5, result.configuredStreetWidth, 1e-9)
        assertEquals(2.0, result.configuredSidewalkWidth, 1e-9)
    }
}
