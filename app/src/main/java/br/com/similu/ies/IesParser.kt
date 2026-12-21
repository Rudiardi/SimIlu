package br.com.similu.ies

import kotlin.math.*

data class Photometry(
    val label: String, val lamps: Int, val lumensPerLamp: Double,
    val candelaMultiplier: Double, val verticalAngles: DoubleArray,
    val horizontalAngles: DoubleArray, val candela: Array<DoubleArray>,
    val tilt: String
) {
    fun intensity(c: Double, gamma: Double): Double {
        val h = normalize(c)
        val c0 = bracket(horizontalAngles, h)
        val g = bracket(verticalAngles, gamma.coerceIn(verticalAngles.first(), verticalAngles.last()))
        val c0v = interpolate(candela[c0.first], verticalAngles, gamma.coerceIn(verticalAngles.first(), verticalAngles.last()))
        val c1v = interpolate(candela[c0.second], verticalAngles, gamma.coerceIn(verticalAngles.first(), verticalAngles.last()))
        val hc = if (horizontalAngles.size == 1 || c0.first == c0.second) 0.0 else
            ((h - horizontalAngles[c0.first]) / (horizontalAngles[c0.second] - horizontalAngles[c0.first])).coerceIn(0.0, 1.0)
        return (c0v + (c1v - c0v) * hc) * candelaMultiplier
    }
    private fun normalize(a: Double): Double {
        if (horizontalAngles.size == 1) return horizontalAngles[0]
        val max = horizontalAngles.last()
        var x = ((a % 360.0) + 360.0) % 360.0
        if (max <= 90.0) x = min(x, 180.0 - x).coerceAtLeast(0.0)
        return x.coerceIn(horizontalAngles.first(), max)
    }
    private fun bracket(a: DoubleArray, x: Double): Pair<Int, Int> {
        if (a.size < 2 || x <= a.first()) return 0 to 0
        if (x >= a.last()) return a.lastIndex to a.lastIndex
        val i = (0 until a.lastIndex).first { x >= a[it] && x <= a[it + 1] }
        return i to i + 1
    }
    private fun interpolate(values: DoubleArray, angles: DoubleArray, angle: Double): Double {
        val (i, j) = bracket(angles, angle)
        if (i == j) return values[i]
        val t = ((angle - angles[i]) / (angles[j] - angles[i])).coerceIn(0.0, 1.0)
        return values[i] + (values[j] - values[i]) * t
    }
}

object IesParser {
    fun parse(text: String): Photometry {
        require(text.isNotBlank()) { "Arquivo IES vazio." }
        val clean = text.replace("\r", "")
        val tiltMatch = Regex("(?im)^TILT\\s*=\\s*([^\\n]+)").find(clean)
            ?: throw IllegalArgumentException("Cabeçalho LM-63 inválido: TILT não encontrado.")
        val tilt = tiltMatch.groupValues[1].trim()
        require(tilt.equals("NONE", true)) { "TILT=$tilt ainda não é suportado. Use um IES com TILT=NONE." }
        val marker = Regex("(?i)TILT\\s*=\\s*[^\\n]+").find(clean)!!.range.last + 1
        val tokens = clean.substring(marker).trim().split(Regex("\\s+"))
        var p = 0
        fun next(name: String): Double = tokens.getOrNull(p++)?.toDoubleOrNull()
            ?: throw IllegalArgumentException("Dados IES incompletos ou inválidos ($name).")
        val lamps = next("número de lâmpadas").toInt()
        val lumens = next("lúmens por lâmpada")
        val multiplier = next("multiplicador")
        val nv = next("ângulos verticais").toInt()
        val nh = next("ângulos horizontais").toInt()
        val photometricType = next("tipo fotométrico").toInt()
        next("unidades"); next("largura"); next("comprimento"); next("altura")
        next("ballast factor"); next("future use"); next("input watts")
        require(lamps > 0 && nv in 2..721 && nh in 1..361 && photometricType in 1..3) { "Dimensões ou tipo fotométrico fora do intervalo suportado." }
        val vertical = DoubleArray(nv) { next("ângulo vertical") }
        val horizontal = DoubleArray(nh) { next("ângulo horizontal") }
        require(vertical.asList().zipWithNext().all { (a, b) -> a <= b } && horizontal.asList().zipWithNext().all { (a, b) -> a <= b }) { "Sequência de ângulos não ordenada." }
        val cd = Array(nh) { DoubleArray(nv) { next("candela") } }
        return Photometry(clean.substringBefore('\n').take(100), lamps, lumens, multiplier, vertical, horizontal, cd, tilt)
    }
}
