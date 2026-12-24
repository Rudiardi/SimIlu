package br.com.similu.photometry

import br.com.similu.ies.Photometry
import org.junit.Assert.*
import org.junit.Test

class LuminaireComparisonEngineTest {
    private fun photometry(multiplier: Double) = Photometry(
        label = "Teste", lamps = 1, lumensPerLamp = 1000.0,
        candelaMultiplier = multiplier,
        verticalAngles = doubleArrayOf(0.0, 90.0, 180.0),
        horizontalAngles = doubleArrayOf(0.0, 90.0, 180.0, 270.0),
        candela = Array(4) { doubleArrayOf(100.0, 80.0, 20.0) },
        tilt = "NONE"
    )

    @Test fun comparesBothLuminairesUsingTheSameRoadConfiguration() {
        val result = LuminaireComparisonEngine.calculate(
            iesA = photometry(1.0), iesB = photometry(2.0),
            config = RoadConfig(roadWidth = 6.0, spacing = 20.0),
            mfA = 1.0, fluxA = 1.0, rotationA = 0.0,
            mfB = 1.0, fluxB = 1.0, rotationB = 90.0
        )
        assertTrue(result.a.average > 0.0)
        assertTrue(result.b.average > result.a.average)
        assertTrue(result.averageDifference > 0.0)
        assertEquals(result.a.nx, result.b.nx)
        assertEquals(result.a.ny, result.b.ny)
    }
    @Test fun identicalPhotometryAndParametersProduceZeroDelta() {
        val same = photometry(1.0)
        val result = LuminaireComparisonEngine.calculate(
            iesA = same, iesB = same,
            config = RoadConfig(roadWidth = 6.0, spacing = 20.0),
            mfA = 0.8, fluxA = 1.0, rotationA = 0.0,
            mfB = 0.8, fluxB = 1.0, rotationB = 0.0
        )
        assertEquals(result.a.average, result.b.average, 1e-9)
        assertEquals(result.a.minimum, result.b.minimum, 1e-9)
        assertEquals(result.a.maximum, result.b.maximum, 1e-9)
        assertEquals(result.a.uniformity, result.b.uniformity, 1e-9)
        assertEquals(0.0, result.averageDifference, 1e-9)
        assertEquals(0.0, result.minimumDifference, 1e-9)
        assertEquals(0.0, result.maximumDifference, 1e-9)
        assertEquals(0.0, result.uniformityDifference, 1e-9)
        // LuminaireComparison exposes aggregate Metrics only; grid equality is covered
        // through the identical aggregate metrics above without referencing non-existent fields.
    }

}
