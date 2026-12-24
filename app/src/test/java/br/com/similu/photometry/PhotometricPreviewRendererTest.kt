package br.com.similu.photometry

import br.com.similu.ies.Photometry
import br.com.similu.photometry.ui.PhotometricPreviewRenderer
import br.com.similu.photometry.ui.PreviewLuxGrid
import br.com.similu.photometry.ui.PreviewPlane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotometricPreviewRendererTest {
    private fun uniformPhotometry(intensity: Double = 100.0) = Photometry(
        label = "Fotometria uniforme",
        lamps = 1,
        lumensPerLamp = -1.0,
        candelaMultiplier = 1.0,
        verticalAngles = doubleArrayOf(0.0, 90.0, 180.0),
        horizontalAngles = doubleArrayOf(0.0, 90.0, 180.0, 270.0),
        candela = Array(4) { doubleArrayOf(intensity, intensity, intensity) },
        tilt = "NONE"
    )

    @Test fun floorCenterUsesCosineCubedIlluminanceLaw() {
        val grid = PhotometricPreviewRenderer.sample(
            uniformPhotometry(), PreviewPlane.FLOOR, 5.0, 5.0, 1.0, resolution = 3
        )
        assertEquals(4.0, grid.lux[4], 1e-8)
    }

    @Test fun wallCenterUsesNormalIncidenceInverseSquareLaw() {
        val grid = PhotometricPreviewRenderer.sample(
            uniformPhotometry(), PreviewPlane.WALL, 5.0, 4.0, 1.0, resolution = 3
        )
        assertEquals(6.25, grid.lux[4], 1e-8)
    }

    @Test fun previewUsesRequestedSquareResolution() {
        val grid = PhotometricPreviewRenderer.sample(
            uniformPhotometry(), PreviewPlane.FLOOR, 5.0, 5.0, 1.0, resolution = 192
        )
        assertEquals(192, grid.width)
        assertEquals(192, grid.height)
        assertEquals(192 * 192, grid.lux.size)
        assertTrue(grid.maximumLux > 0.0)
    }

    @Test fun toneMappingIsBlackAtZeroAndWarmWhiteAtReference() {
        val grid = PreviewLuxGrid(2, 1, doubleArrayOf(0.0, 100.0))
        val pixels = PhotometricPreviewRenderer.colorize(grid, 100.0, 1.0)
        assertEquals(0xFF000000.toInt(), pixels[0])
        assertEquals(0xFFFFF4DC.toInt(), pixels[1])
    }
}