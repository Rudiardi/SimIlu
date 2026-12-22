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
}
