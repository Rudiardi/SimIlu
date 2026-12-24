package br.com.similu.photometry

import br.com.similu.ies.Photometry
import br.com.similu.photometry.ui.PhotometricSolidProjection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class PhotometricSolidProjectionTest {
    @Test fun meshHasExpectedSamplingDensity() {
        val mesh = PhotometricSolidProjection.buildVertices(uniformPhotometry(250.0))
        assertEquals(1332, mesh.size)
    }

    @Test fun uniformSphereHasConstantRadius() {
        val mesh = PhotometricSolidProjection.buildVertices(uniformPhotometry(250.0))
        mesh.forEach { vertex ->
            val radius = sqrt(vertex.x * vertex.x + vertex.y * vertex.y + vertex.z * vertex.z)
            assertEquals(250.0, radius, 1e-6)
        }
        assertEquals(-250.0, mesh[0].y, 1e-6)
        assertEquals(250.0, mesh[36 * 36].y, 1e-6)
    }

    @Test fun projectionIsDeterministicAndCentersOrigin() {
        val center = PhotometricSolidProjection.project(
            0.0, 0.0, 0.0, 35.0, 28.0, 4.2, 120.0, 80.0, 50.0
        )
        assertEquals(120f, center.x, 1e-5f)
        assertEquals(80f, center.y, 1e-5f)
        assertTrue(center.depth.isFinite())
    }

    private fun uniformPhotometry(cd: Double): Photometry {
        val vertical = doubleArrayOf(0.0, 5.0, 10.0, 15.0, 20.0, 25.0, 30.0, 35.0, 40.0,
            45.0, 50.0, 55.0, 60.0, 65.0, 70.0, 75.0, 80.0, 85.0, 90.0, 95.0,
            100.0, 105.0, 110.0, 115.0, 120.0, 125.0, 130.0, 135.0, 140.0, 145.0,
            150.0, 155.0, 160.0, 165.0, 170.0, 175.0, 180.0)
        val horizontal = DoubleArray(36) { it * 10.0 }
        val candela = Array(36) { DoubleArray(37) { cd } }
        return Photometry(
            label = "Esfera uniforme",
            lamps = 1,
            lumensPerLamp = -1.0,
            candelaMultiplier = 1.0,
            verticalAngles = vertical,
            horizontalAngles = horizontal,
            candela = candela,
            tilt = "NONE"
        )
    }
}
