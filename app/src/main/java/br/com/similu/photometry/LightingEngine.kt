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

data class Luminaire(val x: Double, val y: Double, val height: Double, val toward: Double)

data class LightingEvaluation(val average: Double, val minimum: Double, val maximum: Double, val uniformity: Double)

data class Metrics(
    val average: Double, val minimum: Double, val maximum: Double, val uniformity: Double,
    val grid: List<Double>, val nx: Int, val ny: Int,
    val xCoordinates: List<Double> = emptyList(), val yCoordinates: List<Double> = emptyList(),
    val directionLabels: List<String> = emptyList(),
    val visualGrid: List<Double> = emptyList(), val visualNx: Int = 0, val visualNy: Int = 0,
    val visualX: List<Double> = emptyList(), val visualY: List<Double> = emptyList(),
    val luminaires: List<Luminaire> = emptyList()
) {
    fun valueAt(ix: Int, iy: Int): Double = grid[iy * nx + ix]
    fun visualAt(ix: Int, iy: Int): Double = visualGrid[iy * visualNx + ix]
}

object LightingEngine {
    /** Luminárias físicas, em coordenadas x transversal/y longitudinal. */
    fun luminaireLayout(cfg: RoadConfig, firstIndex: Int = -3, lastIndex: Int = 7): List<Luminaire> {
        val width = cfg.roadWidth.coerceAtLeast(0.1)
        val span = cfg.spacing.coerceAtLeast(0.1)
        val dirs = cfg.trafficDirections.coerceIn(1, 2)
        val median = if (dirs == 2) cfg.medianWidth.coerceAtLeast(0.0) else 0.0
        val outerLeft = -width / 2.0 - cfg.sidewalkWidth.coerceAtLeast(0.0) - cfg.curbOffset
        val outerRight = width / 2.0 + cfg.sidewalkWidth.coerceAtLeast(0.0) + cfg.curbOffset
        val arm = cfg.armLength + cfg.outreach
        val result = mutableListOf<Luminaire>()
        for (k in firstIndex..lastIndex) {
            val sides = when (cfg.arrangement) {
                Arrangement.UNILATERAL -> listOf(-1)
                Arrangement.OPPOSITE -> listOf(-1, 1)
                Arrangement.ALTERNATING -> listOf(if (k % 2 == 0) -1 else 1)
            }
            if (cfg.polePlacement != PolePlacement.CENTRAL) {
                for (side in sides) {
                    val poleX = if (side < 0) outerLeft else outerRight
                    val toward = if (side < 0) 1.0 else -1.0
                    result += Luminaire(poleX + toward * arm, k * span,
                        cfg.mountingHeight.coerceAtLeast(0.1), toward)
                }
            }
            if (cfg.polePlacement != PolePlacement.LATERAL && median >= 0.8) {
                val centralDirections = when (cfg.arrangement) {
                    Arrangement.UNILATERAL -> listOf(1.0)
                    Arrangement.OPPOSITE -> listOf(-1.0, 1.0)
                    Arrangement.ALTERNATING -> listOf(if (k % 2 == 0) 1.0 else -1.0)
                }
                for (toward in centralDirections) result += Luminaire(
                    toward * arm, k * span, cfg.mountingHeight.coerceAtLeast(0.1), toward)
            }
        }
        return result.distinctBy { Triple((it.x * 10000).roundToInt(), (it.y * 10000).roundToInt(), it.toward) }
    }

    fun illuminanceAt(x: Double, y: Double, ies: Photometry, luminaires: List<Luminaire>,
                      mf: Double, fluxScale: Double, tilt: Double, rotation: Double): Double {
        val scale = mf.coerceAtLeast(0.0) * fluxScale.coerceAtLeast(0.0) * ies.ballastFactor
        var lux = 0.0
        for (lum in luminaires) {
            val u = y - lum.y
            val v = (x - lum.x) * lum.toward
            val horizontal = (Math.toDegrees(atan2(v, u)) + rotation + 360.0) % 360.0
            val dx = x - lum.x
            val dy = y - lum.y
            val r = sqrt(dx * dx + dy * dy + lum.height * lum.height).coerceAtLeast(1e-6)
            val gamma = (Math.toDegrees(acos((lum.height / r).coerceIn(-1.0, 1.0))) + tilt).coerceIn(0.0, 180.0)
            lux += ies.intensity(horizontal, gamma) * scale * (lum.height / r) / (r * r)
        }
        return lux.coerceAtLeast(0.0)
    }

    /** Avaliação numérica leve: mesma malha e luminárias da média do calculate(), sem grade visual. */
    fun evaluate(ies: Photometry, cfg: RoadConfig, mf: Double, fluxScale: Double,
                 tilt: Double, azimuth: Double, refined: Boolean = false): LightingEvaluation {
        require(ies.photometricType == 1) { "Fotometria incompatível: o SimIlu aceita somente arquivos IES tipo C (LM-63)." }
        val span = cfg.spacing.coerceAtLeast(0.1)
        val width = cfg.roadWidth.coerceAtLeast(0.1)
        val directions = cfg.trafficDirections.coerceIn(1, 2)
        val median = if (directions == 2) cfg.medianWidth.coerceAtLeast(0.0) else 0.0
        val segment = (width - median).coerceAtLeast(0.1) / directions
        val luminaires = luminaireLayout(cfg, firstIndex = -5, lastIndex = 5)
        val nx = if (refined) 19 else 17
        val nyPer = if (refined) max(31, ceil(span).toInt() + 1) else max(10, ceil(span / 3.0).toInt() + 1)
        var sum = 0.0
        var minimum = Double.POSITIVE_INFINITY
        var maximum = 0.0
        var count = 0
        for (d in 0 until directions) {
            val start = -width / 2.0 + d * (segment + median)
            for (iy in 0 until nyPer) {
                val y = -span / 2.0 + iy * span / (nyPer - 1).coerceAtLeast(1)
                for (ix in 0 until nx) {
                    val x = start + (ix + 0.5) * segment / nx
                    val lux = illuminanceAt(x, y, ies, luminaires, mf, fluxScale, tilt, azimuth)
                    sum += lux
                    minimum = minOf(minimum, lux)
                    maximum = maxOf(maximum, lux)
                    count++
                }
            }
        }
        val average = if (count > 0) sum / count else 0.0
        val min = if (minimum.isFinite()) minimum else 0.0
        return LightingEvaluation(average, min, maximum, if (average > 0.0) min / average else 0.0)
    }

    fun calculate(ies: Photometry, cfg: RoadConfig, mf: Double, fluxScale: Double,
                  tilt: Double, azimuth: Double, refined: Boolean = false): Metrics {
        require(ies.photometricType == 1) { "Fotometria incompatível: o SimIlu aceita somente arquivos IES tipo C (LM-63)." }
        val span = cfg.spacing.coerceAtLeast(0.1)
        val width = cfg.roadWidth.coerceAtLeast(0.1)
        val directions = cfg.trafficDirections.coerceIn(1, 2)
        val median = if (directions == 2) cfg.medianWidth.coerceAtLeast(0.0) else 0.0
        val segment = (width - median).coerceAtLeast(0.1) / directions
        val evaluationLuminaires = luminaireLayout(cfg, firstIndex = -5, lastIndex = 5)
        val visibleLuminaires = luminaireLayout(cfg, firstIndex = -2, lastIndex = 1).map { it.copy(y = it.y + span / 2.0) }
        // Resultados: exatamente um vão entre postes, de y=0 a y=S.
        val nx = if (refined) 19 else 17
        val nyPer = if (refined) max(31, ceil(span).toInt() + 1) else max(10, ceil(span / 3.0).toInt() + 1)
        val xs = List(nx) { i -> -width / 2.0 + (i + 0.5) * width / nx }
        val ys = List(nyPer * directions) { i -> -span / 2.0 + (i % nyPer) * span / (nyPer - 1).coerceAtLeast(1) }
        val labels = List(directions) { d -> List(nyPer) { if (directions == 1) "Via" else if (d == 0) "IDA" else "VOLTA" } }.flatten()
        val values = ArrayList<Double>(nx * ys.size)
        for (d in 0 until directions) {
            val start = -width / 2.0 + d * (segment + median)
            for (iy in 0 until nyPer) for (ix in 0 until nx) {
                val x = start + (ix + 0.5) * segment / nx
                values += illuminanceAt(x, ys[d * nyPer + iy], ies, evaluationLuminaires, mf, fluxScale, tilt, azimuth)
            }
        }
        val avg = values.average()
        // Malha independente para o mapa: 4 vãos, calçadas e canteiro, passo <= 0,5 m.
        val totalWidth = width + 2.0 * cfg.sidewalkWidth.coerceAtLeast(0.0)
        val vx = max(2, ceil(totalWidth / 0.5).toInt() + 1)
        val vy = max(2, ceil(4.0 * span / 0.5).toInt() + 1)
        val x0 = -width / 2.0 - cfg.sidewalkWidth.coerceAtLeast(0.0)
        val y0 = -2.0 * span
        val visualX = List(vx) { x0 + totalWidth * it / (vx - 1) }
        val visualY = List(vy) { y0 + 4.0 * span * it / (vy - 1) }
        val visual = ArrayList<Double>(vx * vy)
        for (y in visualY) for (x in visualX) {
            visual += illuminanceAt(x, y, ies, visibleLuminaires, mf, fluxScale, tilt, azimuth)
        }
        val min = values.minOrNull() ?: 0.0
        val max = values.maxOrNull() ?: 0.0
        return Metrics(avg, min, max, if (avg > 0.0) min / avg else 0.0,
            values, nx, ys.size, xs, ys, labels, visual, vx, vy, visualX, visualY, visibleLuminaires)
    }
}
