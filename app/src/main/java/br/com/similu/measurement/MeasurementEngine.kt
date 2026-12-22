package br.com.similu.measurement

import kotlin.math.abs

data class MeasurementMetrics(
    val average: Double,
    val minimum: Double,
    val maximum: Double,
    val uniformity: Double,
    val validCount: Int,
    val emptyCount: Int,
    val values: List<Double?>,
    val rows: Int,
    val columns: Int
)

data class MetricDifference(
    val absolute: Double,
    val percent: Double
)

data class MetricsComparison(
    val average: MetricDifference,
    val minimum: MetricDifference,
    val maximum: MetricDifference,
    val uniformity: MetricDifference
)

object MeasurementEngine {
    /**
     * Lê dados colados de planilhas. Aceita tabulação (Excel), ponto e vírgula
     * ou quebra de linha; vírgula é aceita como separador decimal.
     * Células vazias são preservadas como null.
     */
    fun parseClipboard(text: String): List<List<Double?>> {
        val normalized = text.trimEnd('\n', '\r')
        if (normalized.isBlank()) return emptyList()
        val lines = normalized.split(Regex("\\r?\\n"))
        return lines.map { line ->
            val delimiter = if ('\t' in line) '\t' else if (';' in line) ';' else null
            val cells = if (delimiter != null) line.split(delimiter) else line.split(Regex("\\s+"))
            cells.map { raw ->
                val value = raw.trim()
                if (value.isEmpty()) null
                else value.replace(',', '.').toDoubleOrNull()
                    ?: throw IllegalArgumentException("Valor inválido na matriz: $value")
            }
        }
    }

    fun calculate(rows: Int, columns: Int, values: List<Double?>): MeasurementMetrics {
        require(rows in 1..50 && columns in 1..50) { "A matriz deve ter de 1 a 50 linhas e colunas." }
        require(values.size == rows * columns) { "Quantidade de células incompatível com a matriz." }
        require(values.filterNotNull().all { it.isFinite() && it >= 0.0 }) {
            "As iluminâncias devem ser números finitos e não negativos."
        }
        val valid = values.filterNotNull()
        require(valid.isNotEmpty()) { "Informe pelo menos uma medição." }
        val average = valid.average()
        val minimum = valid.minOrNull() ?: 0.0
        val maximum = valid.maxOrNull() ?: 0.0
        return MeasurementMetrics(
            average, minimum, maximum,
            if (average > 0.0) minimum / average else 0.0,
            valid.size, values.size - valid.size, values, rows, columns
        )
    }

    fun compare(measured: MeasurementMetrics, simulated: List<Double>): MetricsComparison {
        require(simulated.size == measured.values.size) {
            "A simulação deve conter exatamente o mesmo número de pontos da medição."
        }
        require(simulated.all { it.isFinite() && it >= 0.0 }) { "Valores simulados inválidos." }
        val measuredValues = measured.values.map { it ?: 0.0 }
        fun difference(a: Double, b: Double): MetricDifference {
            val delta = abs(a - b)
            return MetricDifference(delta, if (abs(a) > 1e-9) delta / abs(a) * 100.0 else if (delta == 0.0) 0.0 else Double.POSITIVE_INFINITY)
        }
        val simAverage = simulated.average()
        val simMin = simulated.minOrNull() ?: 0.0
        val simMax = simulated.maxOrNull() ?: 0.0
        val simU0 = if (simAverage > 0.0) simMin / simAverage else 0.0
        return MetricsComparison(
            difference(measured.average, simAverage),
            difference(measured.minimum, simMin),
            difference(measured.maximum, simMax),
            difference(measured.uniformity, simU0)
        )
    }

    /** Interpolação IDW para desenhar uma superfície suave sem alterar os dados medidos. */
    fun interpolate(values: List<Double?>, rows: Int, columns: Int, x: Double, y: Double): Double {
        require(values.size == rows * columns)
        val px = x.coerceIn(0.0, 1.0) * (columns - 1)
        val py = y.coerceIn(0.0, 1.0) * (rows - 1)
        val points = mutableListOf<Triple<Double, Double, Double>>()
        for (r in 0 until rows) for (c in 0 until columns) {
            val v = values[r * columns + c] ?: continue
            val dx = c - px
            val dy = r - py
            val d2 = dx * dx + dy * dy
            if (d2 < 1e-12) return v
            points += Triple(d2, v, 1.0 / d2)
        }
        val weight = points.sumOf { it.third }
        return if (weight > 0.0) points.sumOf { it.second * it.third } / weight else 0.0
    }
}
