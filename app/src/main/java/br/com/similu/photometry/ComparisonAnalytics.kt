package br.com.similu.photometry

import br.com.similu.ies.Photometry
import kotlin.math.abs
import kotlin.math.sin

data class ComparisonIndicators(
    val mean: Double, val minimum: Double, val maximum: Double,
    val u0: Double, val ud: Double, val maxMean: Double,
    val effectiveFluxLm: Double, val inputPowerW: Double?, val efficacyLmW: Double?,
    val ulorPercent: Double, val dlorPercent: Double,
    val i70CdKlM: Double, val i80CdKlM: Double, val i90CdKlM: Double, val iMaxCdKlM: Double,
    val utilizationFactor: Double, val wattsPerSquareMeter: Double?, val dp: Double?,
    val polesPerKm: Double, val kwPerKm: Double?, val lumensPerKm: Double,
    val roadSurface: SurfaceStats, val sidewalkSurface: SurfaceStats?
)

data class ProfileSeries(val longitudinal: List<Double>, val underPole: List<Double>, val midSpan: List<Double>)
data class SurfaceStats(val average: Double, val minimum: Double, val maximum: Double, val u0: Double, val ud: Double, val maxMean: Double)
data class DistributionData(val thresholds: List<Double>, val areaPercentAtOrAbove: List<Double>, val histogram: List<Int>)
data class SpanSweepPoint(val spacing: Double, val emA: Double, val eminA: Double, val u0A: Double, val emB: Double, val eminB: Double, val u0B: Double, val udA: Double, val udB: Double)

object ComparisonAnalytics {
    /** Percentual de pontos da grade da pista em que A supera B; calçadas não entram no denominador. */
    fun percentAreaWhereAGreaterThanB(a: Metrics, b: Metrics): Double? {
        if (a.nx <= 0 || a.ny <= 0 || a.nx != b.nx || a.ny != b.ny) return null
        val countLong = a.nx.toLong() * a.ny.toLong()
        if (countLong <= 0L || countLong > Int.MAX_VALUE.toLong()) return null
        val count = countLong.toInt()
        if (a.grid.size < count || b.grid.size < count) return null
        return 100.0 * (0 until count).count { a.grid[it] > b.grid[it] } / count
    }

    fun indicators(metrics: Metrics, ies: Photometry, config: RoadConfig, fluxFactor: Double, inputPowerW: Double?): ComparisonIndicators {
        val flux = ies.effectiveFluxLumens() * fluxFactor.coerceAtLeast(0.0)
        val power = inputPowerW?.takeIf { it > 0.0 }
        val efficacy = power?.let { flux / it }
        val area = config.roadWidth.coerceAtLeast(0.0) * config.spacing.coerceAtLeast(0.0)
        val lumPerSpan = luminairesPerSpan(config)
        val utilization = if (flux > 0.0 && lumPerSpan > 0.0) metrics.average * area / (lumPerSpan * flux) else 0.0
        val wattsPerArea = power?.takeIf { area > 0.0 }?.let { it * lumPerSpan / area }
        val dp = if (metrics.average > 0.0 && area > 0.0 && power != null) power * lumPerSpan / (metrics.average * area) else null
        val polesKm = poleCountPerKm(config)
        val kwKm = power?.let { it * lumPerSpan / config.spacing.coerceAtLeast(0.1) }
        val lumensKm = flux * lumPerSpan * 1000.0 / config.spacing.coerceAtLeast(0.1)
        val (down, up) = fluxByHemisphere(ies)
        val total = down + up
        val ulor = if (total > 0.0) 100.0 * up / total else 0.0
        val dlor = if (total > 0.0) 100.0 * down / total else 0.0
        val norm = if (ies.effectiveFluxLumens() > 0.0) 1000.0 / ies.effectiveFluxLumens() else 0.0
        fun imax(gamma: Double) = ies.horizontalAngles.maxOfOrNull { ies.intensity(it, gamma) }?.times(norm) ?: 0.0
        val globalMax = ies.horizontalAngles.maxOfOrNull { c -> ies.verticalAngles.maxOfOrNull { g -> ies.intensity(c, g) } ?: 0.0 }?.times(norm) ?: 0.0
        return ComparisonIndicators(metrics.average, metrics.minimum, metrics.maximum,
            if (metrics.average > 0.0) metrics.minimum / metrics.average else 0.0,
            if (metrics.maximum > 0.0) metrics.minimum / metrics.maximum else 0.0,
            if (metrics.average > 0.0) metrics.maximum / metrics.average else 0.0,
            flux, power, efficacy, ulor, dlor, imax(70.0), imax(80.0), imax(90.0), globalMax,
            utilization, wattsPerArea, dp, polesKm, kwKm, lumensKm,
            surfaceStats(metrics, config, false)!!, surfaceStats(metrics, config, true))
    }

    fun surfaceStats(metrics: Metrics, config: RoadConfig, sidewalk: Boolean): SurfaceStats? {
        if (!sidewalk) {
            return SurfaceStats(metrics.average, metrics.minimum, metrics.maximum,
                metrics.uniformity, if (metrics.maximum > 0.0) metrics.minimum / metrics.maximum else 0.0,
                if (metrics.average > 0.0) metrics.maximum / metrics.average else 0.0)
        }
        if (metrics.visualNx <= 0 || metrics.visualNy <= 0 || metrics.visualGrid.size < metrics.visualNx * metrics.visualNy) return null
        val halfRoad = config.roadWidth / 2.0
        val indices = metrics.visualX.indices.filter { index ->
            val x = metrics.visualX[index]
            if (sidewalk) x < -halfRoad || x > halfRoad else x in -halfRoad..halfRoad
        }
        if (indices.isEmpty()) return null
        val values = buildList {
            for (y in 0 until metrics.visualNy) for (x in indices) add(metrics.visualGrid[y * metrics.visualNx + x])
        }
        if (values.isEmpty()) return null
        val avg = values.average()
        val min = values.minOrNull() ?: 0.0
        val max = values.maxOrNull() ?: 0.0
        return SurfaceStats(avg, min, max, if (avg > 0.0) min / avg else 0.0, if (max > 0.0) min / max else 0.0, if (avg > 0.0) max / avg else 0.0)
    }

    fun profiles(metrics: Metrics, selectedColumn: Int? = null): ProfileSeries {
        if (metrics.nx <= 0 || metrics.ny <= 0 || metrics.grid.size < metrics.nx * metrics.ny)
            return ProfileSeries(emptyList(), emptyList(), emptyList())
        val nx = metrics.nx
        val firstLabel = metrics.directionLabels.firstOrNull()
        val firstChange = if (firstLabel == null) -1 else metrics.directionLabels.indexOfFirst { it != firstLabel }
        val rowsPerDirection = (if (firstChange < 0) metrics.ny else firstChange).coerceIn(1, metrics.ny)
        val col = (selectedColumn ?: nx / 2).coerceIn(0, nx - 1)
        val longitudinal = (0 until rowsPerDirection).map { row -> metrics.grid[row * nx + col] }
        val midRow = (rowsPerDirection / 2).coerceIn(0, rowsPerDirection - 1)
        val underPole = (0 until nx).map { metrics.grid[it] }
        val midSpan = (0 until nx).map { metrics.grid[midRow * nx + it] }
        return ProfileSeries(longitudinal, underPole, midSpan)
    }

    fun distribution(values: List<Double>, maxLux: Double? = null, bins: Int = 20): DistributionData {
        if (values.isEmpty()) return DistributionData(emptyList(), emptyList(), emptyList())
        val maximum = (maxLux ?: values.maxOrNull() ?: 0.0).coerceAtLeast(0.0)
        val count = bins.coerceIn(1, 100)
        val thresholds = (0..count).map { maximum * it / count }
        val cumulative = thresholds.map { threshold -> 100.0 * values.count { it >= threshold } / values.size }
        val histogram = MutableList(count) { 0 }
        val step = if (maximum > 0.0) maximum / count else 1.0
        values.forEach { value -> histogram[(value / step).toInt().coerceIn(0, count - 1)]++ }
        return DistributionData(thresholds, cumulative, histogram)
    }

    fun luminairesPerSpan(config: RoadConfig): Double {
        val sides = when (config.arrangement) {
            Arrangement.UNILATERAL, Arrangement.ALTERNATING -> 1.0
            Arrangement.OPPOSITE -> 2.0
        }
        val lateral = if (config.polePlacement == PolePlacement.CENTRAL) 0.0 else sides
        val central = if (config.polePlacement == PolePlacement.LATERAL || config.medianWidth < 0.8) 0.0 else sides
        return lateral + central
    }

    fun poleCountPerKm(config: RoadConfig, spacing: Double = config.spacing): Double {
        val sides = when (config.arrangement) {
            Arrangement.UNILATERAL, Arrangement.ALTERNATING -> 1.0
            Arrangement.OPPOSITE -> 2.0
        }
        val lateral = if (config.polePlacement == PolePlacement.CENTRAL) 0.0 else sides
        val central = if (config.polePlacement == PolePlacement.LATERAL || config.medianWidth < 0.8) 0.0 else 1.0
        return (lateral + central) * 1000.0 / spacing.coerceAtLeast(0.1)
    }

    private fun fluxByHemisphere(ies: Photometry): Pair<Double, Double> {
        val gamma = (ies.verticalAngles.toList() + 90.0).distinct().sorted()
        val horizontal = ies.horizontalAngles
        if (gamma.size < 2 || horizontal.isEmpty()) return 0.0 to 0.0
        val horizontalFactor = when {
            horizontal.first() == 0.0 && horizontal.last() == 90.0 -> 4.0
            horizontal.first() == 0.0 && horizontal.last() == 180.0 -> 2.0
            horizontal.first() == 90.0 && horizontal.last() == 270.0 -> 2.0
            else -> 1.0
        }
        fun integrate(from: Double, to: Double): Double {
            val gs = ((0..180).map { it.toDouble() }.filter { it in from..to } + gamma.filter { it in from..to } + from + to).distinct().sorted()
            var total = 0.0
            horizontal.forEachIndexed { ci, c ->
                var verticalIntegral = 0.0
                for (i in 0 until gs.lastIndex) {
                    val g0 = Math.toRadians(gs[i]); val g1 = Math.toRadians(gs[i + 1])
                    val v0 = ies.intensity(c, gs[i]) * sin(g0)
                    val v1 = ies.intensity(c, gs[i + 1]) * sin(g1)
                    verticalIntegral += (v0 + v1) * 0.5 * (g1 - g0)
                }
                val weight = when {
                    horizontal.size == 1 -> 1.0
                    ci == 0 -> (horizontal[1] - horizontal[0]) / 2.0
                    ci == horizontal.lastIndex -> (horizontal[ci] - horizontal[ci - 1]) / 2.0
                    else -> (horizontal[ci + 1] - horizontal[ci - 1]) / 2.0
                }
                total += verticalIntegral * weight
            }
            return total * horizontalFactor * ies.candelaMultiplier
        }
        return integrate(0.0, 90.0).coerceAtLeast(0.0) to integrate(90.0, 180.0).coerceAtLeast(0.0)
    }
}

data class MetricComparisonRow(val label: String, val valueA: Double?, val valueB: Double?, val higherIsBetter: Boolean?) {
    val deltaAbsolute: Double? get() = if (valueA != null && valueB != null) valueA - valueB else null
    val deltaPercent: Double? get() = if (valueA != null && valueB != null && abs(valueB) > 1e-12) (valueA - valueB) / abs(valueB) * 100.0 else null
    val winner: String? get() = when {
        valueA == null || valueB == null || higherIsBetter == null || valueA == valueB -> null
        (valueA > valueB) == higherIsBetter -> "A"
        else -> "B"
    }
}

object ComparisonNarrative {
    fun sentences(emA: Double, emB: Double, powerA: Double?, powerB: Double?, efficacyA: Double?, efficacyB: Double?, u0A: Double, u0B: Double): List<String> {
        val result = mutableListOf<String>()
        if (emB > 0.0) {
            val change = (emA - emB) / emB * 100.0
            result += "A entrega " + String.format(java.util.Locale.US, "%+.0f%%", change) + " de Em em relação a B."
        }
        if (powerA != null && powerB != null && powerB > 0.0) {
            val change = (powerA - powerB) / powerB * 100.0
            result += when {
                change < 0.0 -> "A consome " + String.format(java.util.Locale.US, "%.0f%%", -change) + " menos potência que B."
                change > 0.0 -> "A consome " + String.format(java.util.Locale.US, "%.0f%%", change) + " mais potência que B."
                else -> "A e B consomem a mesma potência."
            }
        } else result += "Eficácia lm/W indisponível: informe a potência de entrada de A e B."
        if (efficacyA != null && efficacyB != null) result += (if (efficacyA >= efficacyB) "A" else "B") + " apresenta maior eficácia luminosa (lm/W)."
        result += "U₀: A " + String.format(java.util.Locale.US, "%.3f", u0A) + "; B " + String.format(java.util.Locale.US, "%.3f", u0B) + "."
        return result.take(5)
    }
}
