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
data class Metrics(val average: Double, val minimum: Double, val maximum: Double, val uniformity: Double, val grid: List<Double>, val nx: Int, val ny: Int)

object LightingEngine {
    fun calculate(ies: Photometry, cfg: RoadConfig, mf: Double, fluxScale: Double, tilt: Double, azimuth: Double, nx: Int = 25, ny: Int = 31): Metrics {
        val values = ArrayList<Double>(nx * ny)
        val lumensScale = mf.coerceIn(0.0, 1.0) * fluxScale.coerceAtLeast(0.0)
        for (iy in 0 until ny) for (ix in 0 until nx) {
            val x = cfg.roadWidth * ix / (nx - 1).coerceAtLeast(1)
            val y = cfg.spacing * iy / (ny - 1).coerceAtLeast(1)
            var e = 0.0
            val poleXs = when (cfg.arrangement) {
                Arrangement.UNILATERAL -> listOf(-cfg.curbOffset)
                Arrangement.OPPOSITE -> listOf(-cfg.curbOffset, cfg.roadWidth + cfg.curbOffset)
                Arrangement.ALTERNATING -> if (iy < ny / 2) listOf(-cfg.curbOffset) else listOf(cfg.roadWidth + cfg.curbOffset)
            }
            for (px in poleXs) for (py in listOf(0.0, cfg.spacing)) {
                val dx = x - (px + cfg.outreach)
                val dy = y - py
                val dz = -cfg.mountingHeight
                val r = sqrt(dx*dx + dy*dy + dz*dz).coerceAtLeast(0.1)
                val az = (atan2(dy, dx) * 180.0 / PI + azimuth + 360.0) % 360.0
                val gamma = acos((-dz / r).coerceIn(-1.0, 1.0)) * 180.0 / PI
                val g = (gamma + tilt).coerceIn(0.0, 180.0)
                val intensity = ies.intensity(az, g) * lumensScale
                e += intensity * (cfg.mountingHeight / r) / (r*r)
            }
            values += e
        }
        val avg = values.average()
        val min = values.minOrNull() ?: 0.0
        val max = values.maxOrNull() ?: 0.0
        return Metrics(avg, min, max, if (avg > 0) min / avg else 0.0, values, nx, ny)
    }
}
