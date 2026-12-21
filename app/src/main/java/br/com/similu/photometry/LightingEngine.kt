package br.com.similu.photometry

import br.com.similu.ies.Photometry
import kotlin.math.*

data class RoadConfig(
    val roadWidth: Double = 7.0, val spacing: Double = 30.0, val mountingHeight: Double = 9.0,
    val poleHeight: Double = 9.0, val armLength: Double = 1.5, val outreach: Double = 1.0,
    val armRise: Double = 0.4, val sidewalkWidth: Double = 1.5, val curbOffset: Double = 0.5,
    val medianWidth: Double = 0.0, val arrangement: Arrangement = Arrangement.UNILATERAL,
    val trafficDirections: Int = 1, val lanesPerDirection: Int = 2,
    val polePlacement: PolePlacement = PolePlacement.LATERAL
)
enum class Arrangement { UNILATERAL, ALTERNATING, OPPOSITE }
enum class PolePlacement { LATERAL, CENTRAL, BOTH }

/** Valores em ordem de linhas longitudinais; cada linha contém os pontos transversais. */
data class Metrics(
    val average: Double, val minimum: Double, val maximum: Double, val uniformity: Double,
    val grid: List<Double>, val nx: Int, val ny: Int,
    val xCoordinates: List<Double> = emptyList(), val yCoordinates: List<Double> = emptyList(),
    val directionLabels: List<String> = emptyList()
) {
    fun valueAt(ix: Int, iy: Int): Double = grid[iy * nx + ix]
}

object LightingEngine {
    /**
     * Matriz detalhada: 17 pontos transversais e 10 longitudinais por sentido
     * para S <= 30 m. Para S > 30 m, N aumenta para manter D = S/N <= 3 m.
     * A matriz detalhada é uma malha de análise do aplicativo, não uma declaração
     * automática de conformidade normativa.
     */
    fun calculate(
        ies: Photometry, cfg: RoadConfig, mf: Double, fluxScale: Double,
        tilt: Double, azimuth: Double, refined: Boolean = false
    ): Metrics {
        val width = cfg.roadWidth.coerceAtLeast(0.1)
        val span = cfg.spacing.coerceAtLeast(0.1)
        val directions = cfg.trafficDirections.coerceIn(1, 2)
        // Malha detalhada: 17 pontos transversais e 10 longitudinais por sentido.
        // Para vãos maiores que 30 m, aumenta-se o número longitudinal para manter
        // espaçamento máximo de 3 m entre pontos.
        val nx = if (refined) 19 else 17
        val pointsPerDirection = if (refined) max(31, ceil(span / 1.0).toInt() + 1)
            else if (span <= 30.0) 10 else ceil(span / 3.0).toInt()
        val ny = pointsPerDirection * directions
        val median = if (directions == 2) cfg.medianWidth.coerceIn(0.0, width * 0.8) else 0.0
        val segmentWidth = (width - median) / directions
        val xs = List(nx) { segmentWidth * (it + 0.5) / nx }
        val ysPerDirection = List(pointsPerDirection) { span * (it + 0.5) / pointsPerDirection }
        val ys = List(directions) { ysPerDirection }.flatten()
        val directionLabels = List(directions) { direction ->
            List(pointsPerDirection) { if (directions == 1) "Via" else if (direction == 0) "IDA" else "VOLTA" }
        }.flatten()
        val values = ArrayList<Double>(nx * ny)
        val scale = mf.coerceIn(0.0, 1.5) * fluxScale.coerceAtLeast(0.0)
        val luminaires = ArrayList<Pair<Double, Double>>()
        for (direction in 0 until directions) {
            val segmentStart = -width / 2.0 + direction * (segmentWidth + median)
            val outer = segmentStart + if (direction == 0) 0.0 else segmentWidth
            val inner = if (direction == 0) segmentStart + segmentWidth else segmentStart
            val useOuter = cfg.polePlacement != PolePlacement.CENTRAL
            val useInner = cfg.polePlacement != PolePlacement.LATERAL && median > 0.0
            val left = if (useOuter) outer + if (direction == 0) cfg.curbOffset else -cfg.curbOffset else Double.NaN
            val right = if (useInner) inner + if (direction == 0) -cfg.curbOffset else cfg.curbOffset else Double.NaN
            val positions = listOfNotNull(left.takeIf { it.isFinite() }, right.takeIf { it.isFinite() })
            when (cfg.arrangement) {
                Arrangement.UNILATERAL -> positions.forEach { px -> luminaires.add(px to 0.0); luminaires.add(px to span) }
                Arrangement.OPPOSITE -> positions.forEach { px -> luminaires.add(px to 0.0); luminaires.add(px to span) }
                Arrangement.ALTERNATING -> if (positions.size >= 2) { luminaires.add(positions[0] to 0.0); luminaires.add(positions[1] to span) } else positions.firstOrNull()?.let { luminaires.add(it to 0.0); luminaires.add(it to span) }
            }
        }
        // Cada bloco de 10 linhas representa um sentido. Em via de mão dupla,
        // a largura é dividida em duas pistas e cada bloco é calculado na sua metade.
        for (direction in 0 until directions) {
            val xOffset = -width / 2.0 + direction * (segmentWidth + median)
            for (y in ysPerDirection) for (localX in xs) {
                val x = xOffset + localX
                var lux = 0.0
                for ((poleX, poleY) in luminaires) {
                    val dx = x - poleX
                    val dy = y - poleY
                    val dz = -cfg.mountingHeight.coerceAtLeast(0.1)
                    val r = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.1)
                    val c = (atan2(dy, dx) * 180.0 / PI + azimuth + 360.0) % 360.0
                    val gamma = (acos((-dz / r).coerceIn(-1.0, 1.0)) * 180.0 / PI + tilt).coerceIn(0.0, 180.0)
                    val intensity = ies.intensity(c, gamma) * scale
                    lux += intensity * (cfg.mountingHeight / r) / (r * r)
                }
                values += lux.coerceAtLeast(0.0)
            }
        }
        val avg = values.average()
        val min = values.minOrNull() ?: 0.0
        val max = values.maxOrNull() ?: 0.0
        return Metrics(avg, min, max, if (avg > 0.0) min / avg else 0.0,
            values, nx, ny, xs, ys, directionLabels)
    }
}
