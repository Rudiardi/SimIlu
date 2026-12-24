package br.com.similu.comparison.ui

import br.com.similu.photometry.RoadConfig
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class MapBitmapRendererTest {
    private data class GridCase(
        val name: String,
        val a: List<Double>,
        val b: List<Double>,
        val nx: Int,
        val ny: Int
    )

    @Test
    fun heatmapCurtainAndDifferenceHandleValidEmptyAndZeroDimensionGrids() {
        val cases = listOf(
            GridCase("grade válida", listOf(0.5, 1.0, 2.0, 4.0), listOf(1.0, 2.0, 3.0, 5.0), 2, 2),
            GridCase("grade vazia", emptyList(), emptyList(), 0, 0),
            GridCase("nx zero", emptyList(), emptyList(), 0, 4),
            GridCase("ny zero", emptyList(), emptyList(), 4, 0)
        )
        cases.forEach { grid ->
            val config = RoadConfig()
            val heatmap = MapBitmapRenderer.heatmap(
                grid.a, grid.nx, grid.ny, config, null, false, false, 64, 64
            )
            assertNotNull("heatmap: ${grid.name}", heatmap)
            heatmap.recycle()

            val curtain = MapBitmapRenderer.curtain(
                grid.a, grid.b, grid.nx, grid.ny, config, null, 0.5f, false, 64, 64
            )
            assertNotNull("cortina: ${grid.name}", curtain)
            curtain.recycle()

            val difference = MapBitmapRenderer.difference(
                emptyList(), grid.a, grid.b, grid.nx, grid.ny, config,
                5.0, false, null, false, 64, 64
            )
            assertNotNull("diferença: ${grid.name}", difference)
            difference.recycle()
        }
    }
}
