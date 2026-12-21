package br.com.similu.photometry

import br.com.similu.ies.Photometry
import kotlin.math.*

data class RoadConfig(
    val roadWidth: Double = 7.0, val spacing: Double = 30.0, val mountingHeight: Double = 9.0,
    val poleHeight: Double = 9.0, val armLength: Double = 1.5, val outreach: Double = 1.0,
    val armRise: Double = 0.4, val sidewalkWidth: Double = 1.5, val curbOffset: Double = 0.5,
    val medianWidth: Double = 0.0, val arrangement: Arrangement = Arrangement.UNILATERAL
)
enum class Arrangement { UNILATERAL, ALTERNATING, OPPOSITE }

/** Valores em ordem de linhas longitudinais; cada linha contém os pontos transversais. */
data class Metrics(
    val average: Double, val minimum: Double, val maximum: Double, val uniformity: Double,
    val grid: List<Double>, val nx: Int, val ny: Int,
    val xCoordinates: List<Double> = emptyList(), val yCoordinates: List<Double> = emptyList()
) {
    fun valueAt(ix: Int, iy: Int): Double = grid[iy * nx + ix]
}

object LightingEngine {
    /**
     * Malha normativa de pista: 3 pontos transversais e 10 pontos longitudinais
     * para S <= 30 m. Para S > 30 m, N é escolhido para que D = S/N <= 3 m.
     * A opção refinada é apenas para visualização e não substitui a malha normativa.
     */
    fun calculate(
        ies: Photometry, cfg: RoadConfig, mf: Double, fluxScale: Double,
        tilt: Double, azimuth: Double, refined: Boolean = false
    ): Metrics {
        val width = cfg.roadWidth.coerceAtLeast(0.1)
        val span = cfg.spacing.coerceAtLeast(0.1)
        val nx = if (refined) 19 else 3
        val ny = if (refined) max(31, ceil(span / 1.0).toInt() + 1) else if (span <= 30.0) 10 else ceil(span / 3.0).toInt()
        val xs = if (refined) List(nx) { width * (it + 0.5) / nx } else listOf(width / 6.0, width / 2.0, width * 5.0 / 6.0)
        val ys = if (refined) List(ny) { span * (it + 0.5) / ny } else List(ny) { span * (it + 0.5) / ny }
        val values = ArrayList<Double>(nx * ny)
        val scale = mf.coerceIn(0.0, 1.5) * fluxScale.coerceAtLeast(0.0)
        val luminaireXs = when (cfg.arrangement) {
            Arrangement.UNILATERAL -> listOf(-cfg.curbOffset + cfg.outreach)
            Arrangement.OPPOSITE -> listOf(-cfg.curbOffset + cfg.outreach, width + cfg.curbOffset - cfg.outreach)
            Arrangement.ALTERNATING -> listOf(-cfg.curbOffset + cfg.outreach, width + cfg.curbOffset - cfg.outreach)
        }
        // Duas posições de luminárias delimitam o vão avaliado. Em arranjo alternado,
        // cada lado contribui em uma extremidade, sem duplicar luminárias no mesmo ponto.
        for (y in ys) for (x in xs) {
            var lux = 0.0
            for ((index, poleX) in luminaireXs.withIndex()) {
                val poleY = if (cfg.arrangement == Arrangement.ALTERNATING && index == 1) span else if (index == 0) 0.0 else span
                val dx = x - poleX
                val dy = y - poleY
                val dz = -cfg.mountingHeight.coerceAtLeast(0.1)
                val r = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.1)
                val c = (atan2(dy, dx) * 180.0 / PI + azimuth + 360.0) % 360.0
                val gamma = (acos((-dz / r).coerceIn(-1.0, 1.0)) * 180.0 / PI + tilt).coerceIn(0.0, 180.0)
                val intensity = ies.intensity(c, gamma) * scale
                // Iluminância horizontal: E = I(C,gamma) * cos(gamma) / r².
                lux += intensity * (cfg.mountingHeight / r) / (r * r)
            }
            values += lux.coerceAtLeast(0.0)
        }
        val avg = values.average()
        val min = values.minOrNull() ?: 0.0
        val max = values.maxOrNull() ?: 0.0
        return Metrics(avg, min, max, if (avg > 0.0) min / avg else 0.0, values, nx, ny, xs, ys)
    }
}
