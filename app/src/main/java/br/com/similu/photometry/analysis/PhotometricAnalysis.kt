package br.com.similu.photometry.analysis

import br.com.similu.ies.Photometry
import kotlin.math.*

data class PhotometricZone(
    val gammaStartDeg: Int, val gammaEndDeg: Int, val fluxLumens: Double,
    val cumulativeFluxLumens: Double, val percentOfLuminaireFlux: Double,
    val available: Boolean = true
)
data class PhotometricLcsZone(val code: String, val description: String, val fluxLumens: Double?, val percentOfLuminaireFlux: Double?)
data class PhotometricSummary(
    val effectiveFluxLumens: Double, val inputPowerWatts: Double?, val efficacyLmW: Double?,
    val integratedFluxLumens: Double, val lorPercent: Double?, val maximumCandela: Double,
    val maximumCandelaPerKlm: Double?, val maximumC: Double, val maximumGamma: Double,
    val zones: List<PhotometricZone>, val dlorPercent: Double, val ulorPercent: Double?,
    val glareCandelaPerKlm: Map<Int, Double?>, val cieFluxComponents: Map<String, Double?>,
    val cieFluxCode: String, val cieDefinitionNote: String, val iesType: String?,
    val iesTypeMeasured: String, val longitudinalReach: String?, val longitudinalReachMeasured: Double?,
    val longitudinalNote: String, val cutoffClass: String, val cutoffNote: String,
    val lcsZones: List<PhotometricLcsZone>, val upperHemisphereComplete: Boolean,
    val lateralLeftLumens: Double, val lateralRightLumens: Double, val lampFluxLumens: Double?
)

object PhotometricAnalysis {
    private data class CacheKey(val flux: Long, val height: Long, val rotation: Long)
    private val cache = java.util.WeakHashMap<Photometry, MutableMap<CacheKey, PhotometricSummary>>()

    @Synchronized
    fun analyze(p: Photometry, fluxoFator: Double = 1.0, mountingHeight: Double = 9.0, rotationDeg: Double = 0.0): PhotometricSummary {
        require(fluxoFator.isFinite() && fluxoFator >= 0.0) { "Fator de fluxo inválido." }
        val h = mountingHeight.coerceAtLeast(0.1)
        val key = CacheKey(fluxoFator.toBits(), h.toBits(), rotationDeg.toBits())
        cache[p]?.get(key)?.let { return it }
        val scale = fluxoFator * p.ballastFactor.coerceAtLeast(0.0)
        val lampFlux = if (p.lamps > 0 && p.lumensPerLamp > 0.0) p.lamps * p.lumensPerLamp * scale else null
        val effective = p.effectiveFluxLumens().coerceAtLeast(0.0) * scale
        val upperComplete = hasCompleteUpperHemisphere(p)
        val measuredEnd = minOf(180.0, p.verticalAngles.lastOrNull() ?: 0.0)
        val downEnd = minOf(90.0, measuredEnd)
        val totalRaw = integrate(p, 0.0, measuredEnd)
        val downRaw = integrate(p, 0.0, downEnd)
        val upRaw = if (upperComplete) integrate(p, 90.0, 180.0) else 0.0
        val total = totalRaw * scale
        val down = downRaw * scale
        val power = p.inputWatts.takeIf { it.isFinite() && it > 0.0 }
        val peak = findMaximum(p)
        val cdklmDenominator = if (effective > 0.0) effective else total
        val maxCdKlm = if (cdklmDenominator > 0.0) peak.value * scale * 1000.0 / cdklmDenominator else null

        val bands = mutableListOf<PhotometricZone>()
        var cumulative = 0.0
        for (start in 0 until 180 step 10) {
            val available = start + 10 <= measuredEnd + 1e-9 || (start >= 90 && upperComplete)
            val bandStart = minOf(start.toDouble(), measuredEnd)
            val bandEnd = minOf((start + 10).toDouble(), measuredEnd)
            val flux = if (available && bandEnd > bandStart) integrate(p, bandStart, bandEnd) * scale else 0.0
            cumulative += flux
            bands += PhotometricZone(start, start + 10, flux, cumulative, if (total > 0.0) flux / total * 100.0 else 0.0, available)
        }
        fun zone(code: String, description: String, c0: Double, c1: Double, g0: Double, g1: Double): PhotometricLcsZone {
            if ((g0 >= 90.0 && !upperComplete) || (g1 > measuredEnd + 1e-9 && g0 < 90.0))
                return PhotometricLcsZone(code, description, null, null)
            val bandStart = minOf(g0, measuredEnd)
            val bandEnd = minOf(g1, measuredEnd)
            val flux = if (bandEnd > bandStart) integrate(p, bandStart, bandEnd, c0, c1) * scale else 0.0
            return PhotometricLcsZone(code, description, flux, if (total > 0.0) flux / total * 100.0 else 0.0)
        }
        val lcs = listOf(
            zone("FL", "Frontal baixo · 0–30°", 0.0, 180.0, 0.0, 30.0),
            zone("FM", "Frontal médio · 30–60°", 0.0, 180.0, 30.0, 60.0),
            zone("FH", "Frontal alto · 60–80°", 0.0, 180.0, 60.0, 80.0),
            zone("FVH", "Frontal muito alto · 80–90°", 0.0, 180.0, 80.0, 90.0),
            zone("BL", "Traseiro baixo · 0–30°", 180.0, 360.0, 0.0, 30.0),
            zone("BM", "Traseiro médio · 30–60°", 180.0, 360.0, 30.0, 60.0),
            zone("BH", "Traseiro alto · 60–80°", 180.0, 360.0, 60.0, 80.0),
            zone("BVH", "Traseiro muito alto · 80–90°", 180.0, 360.0, 80.0, 90.0),
            zone("UL", "Ascendente baixo · 90–100°", 0.0, 360.0, 90.0, 100.0),
            zone("UH", "Ascendente alto · 100–180°", 0.0, 360.0, 100.0, 180.0)
        )
        val lateralLeft = integrate(p, 0.0, 90.0, 45.0, 135.0) * scale
        val lateralRight = integrate(p, 0.0, 90.0, 225.0, 315.0) * scale
        val glare = listOf(70, 80, 88, 90).associateWith { gamma ->
            if (cdklmDenominator <= 0.0 || gamma > measuredEnd + 1e-9) null else (0..359).maxOf { c -> p.intensity(c.toDouble(), gamma.toDouble()) } * scale * 1000.0 / cdklmDenominator
        }
        val cie = linkedMapOf<String, Double?>()
        if (downRaw > 0.0 && downEnd >= 90.0) {
            cie["N1"] = 100.0 * integrate(p, 0.0, 41.4) / downRaw
            cie["N2"] = 100.0 * integrate(p, 0.0, 60.0) / downRaw
            cie["N3"] = 100.0 * integrate(p, 0.0, 75.5) / downRaw
        } else {
            cie["N1"] = null; cie["N2"] = null; cie["N3"] = null
        }
        cie["N4"] = if (upperComplete && totalRaw > 0.0) 100.0 * downRaw / totalRaw else null
        cie["N5"] = if (upperComplete && lampFlux != null && lampFlux > 0.0) 100.0 * total / lampFlux else null
        val cieText = cie.entries.joinToString(" · ") { (name, value) -> name + " " + (value?.let { String.format(java.util.Locale.US, "%.1f%%", it) } ?: "N/A") }
        val cutoff = cutoffClassification(p, lampFlux, scale, upperComplete)
        val reach = longitudinalReach(peak, rotationDeg)
        val type = iesType(p, peak, rotationDeg)
        val summary = PhotometricSummary(
            effective, power, if (power != null) effective / power else null, total,
            if (upperComplete && lampFlux != null && lampFlux > 0.0) total / lampFlux * 100.0 else null,
            peak.value * scale, maxCdKlm, peak.c, peak.gamma, bands,
            if (totalRaw > 0.0) downRaw / totalRaw * 100.0 else 0.0,
            if (upperComplete && totalRaw > 0.0) upRaw / totalRaw * 100.0 else null,
            glare, cie, cieText,
            "N1=FC1/FC4 (cone 41,4°); N2=FC2/FC4 (60°); N3=FC3/FC4 (75,5°); N4=FC4/F (fluxo descendente/total); N5=F/Φlâmpadas (rendimento).",
            type.first, type.second, reach.first, reach.second,
            "O ponto de máxima candela é projetado no piso e dividido pela altura de montagem (MH). Curto: 1–2,25 MH; médio: 2,25–3,75 MH; longo: 3,75–6 MH. Fora dessa faixa: muito curto/muito longo.",
            cutoff.first, cutoff.second, lcs, upperComplete, lateralLeft, lateralRight, lampFlux
        )
        cache.getOrPut(p) { mutableMapOf() }[key] = summary
        return summary
    }

    private data class Peak(val value: Double, val c: Double, val gamma: Double)
    private fun findMaximum(p: Photometry): Peak {
        var best = Peak(0.0, 0.0, 0.0)
        for (g in p.verticalAngles) for (c in 0..359) {
            val value = p.intensity(c.toDouble(), g)
            if (value > best.value) best = Peak(value, c.toDouble(), g)
        }
        return best
    }

    private fun integrate(p: Photometry, from: Double, to: Double, cStart: Double = 0.0, cEnd: Double = 360.0): Double {
        val cStep = 5.0
        val cCount = ceil((cEnd - cStart) / cStep).toInt().coerceAtLeast(1)
        val gCount = ceil((to - from)).toInt().coerceAtLeast(1)
        var total = 0.0
        for (ci in 0 until cCount) {
            val c = cStart + ci * cStep
            if (c >= cEnd) continue
            var previousGamma = from
            var previous = p.intensity(c, from) * sin(Math.toRadians(from))
            for (gi in 1..gCount) {
                val gamma = from + (to - from) * gi / gCount
                val current = p.intensity(c, gamma) * sin(Math.toRadians(gamma))
                total += (previous + current) * 0.5 * Math.toRadians(gamma - previousGamma) * Math.toRadians(cStep)
                previous = current; previousGamma = gamma
            }
        }
        return total.coerceAtLeast(0.0)
    }

    private fun hasCompleteUpperHemisphere(p: Photometry): Boolean {
        if (p.verticalAngles.firstOrNull()?.let { it > 0.0 } != false) return false
        if (p.verticalAngles.lastOrNull()?.let { it >= 180.0 } == true) return true
        val last = p.verticalAngles.lastOrNull() ?: return false
        if (last < 90.0) return false
        return (0..359 step 5).all { c -> p.intensity(c.toDouble(), last) <= 1e-8 }
    }

    private fun cutoffClassification(p: Photometry, lampFlux: Double?, scale: Double, upperComplete: Boolean): Pair<String, String> {
        if (lampFlux == null || lampFlux <= 0.0) return "Não aplicável" to "A classificação legada exige fluxo nominal das lâmpadas; não se aplica à fotometria absoluta."
        if (!upperComplete) return "Não classificado" to "Dados acima do horizonte incompletos; não extrapolamos a curva IES."
        val i80 = maxCandelaAtOrAbove(p, 80.0) * scale * 1000.0 / lampFlux
        val i90 = maxCandelaAtOrAbove(p, 90.0) * scale * 1000.0 / lampFlux
        val label = when {
            i90 <= 1e-9 && i80 <= 100.0 -> "Full cutoff"
            i90 <= 25.0 && i80 <= 100.0 -> "Cutoff"
            i90 <= 50.0 && i80 <= 200.0 -> "Semi-cutoff"
            else -> "Non-cutoff"
        }
        return label to "Critério legado IES: máximos em cd/klm (por 1.000 lm de lâmpada) em γ≥80° e γ≥90°. Sistema deprecated e substituído pelo LCS/BUG."
    }
    private fun maxCandelaAtOrAbove(p: Photometry, minGamma: Double): Double {
        var max = 0.0
        for (c in 0..359) for (g in p.verticalAngles) if (g >= minGamma) max = maxOf(max, p.intensity(c.toDouble(), g))
        return max
    }

    private fun longitudinalReach(peak: Peak, rotationDeg: Double): Pair<String?, Double?> {
        if (peak.gamma >= 90.0 || peak.value <= 0.0) return null to null
        val angle = Math.toRadians(peak.c + rotationDeg)
        val reach = abs(tan(Math.toRadians(peak.gamma)) * cos(angle))
        val label = when { reach < 1.0 -> "Muito curto"; reach < 2.25 -> "Curto"; reach < 3.75 -> "Médio"; reach < 6.0 -> "Longo"; else -> "Muito longo" }
        return label to reach
    }

    private fun iesType(p: Photometry, peak: Peak, rotationDeg: Double): Pair<String?, String> {
        if (peak.gamma >= 90.0 || peak.value <= 0.0) return null to "N/A: máximo em γ≥90° ou sem intensidade."
        val octants = (0 until 8).map { integrate(p, 0.0, 90.0, it * 45.0, (it + 1) * 45.0) }
        val average = octants.average().coerceAtLeast(1e-12)
        val octantSpread = (octants.maxOrNull()!! - octants.minOrNull()!!) / average
        var radialSpread = 0.0
        for (g in p.verticalAngles.filter { it > 0.0 && it < 90.0 }) {
            val values = (0..355 step 5).map { p.intensity(it.toDouble(), g) }
            val mean = values.average()
            if (mean > 1e-9) radialSpread = maxOf(radialSpread, (values.maxOrNull()!! - values.minOrNull()!!) / mean)
        }
        if (octantSpread <= 0.10 && radialSpread <= 0.05) return "V" to "Tipo V: simetria radial; variação máxima radial " + String.format(java.util.Locale.US, "%.1f%%", radialSpread * 100.0) + "."
        val peakY = tan(Math.toRadians(peak.gamma)) * cos(Math.toRadians(peak.c + rotationDeg))
        if (peakY < 0.0) return null to "N/A: máxima candela no lado traseiro; confira orientação C0/frente."
        val lower = when { abs(peakY) < 1.0 -> 0.0; abs(peakY) < 2.25 -> 1.0; abs(peakY) < 3.75 -> 2.25; abs(peakY) < 6.0 -> 3.75; else -> 6.0 }
        val upper = when { abs(peakY) < 1.0 -> 1.0; abs(peakY) < 2.25 -> 2.25; abs(peakY) < 3.75 -> 3.75; abs(peakY) < 6.0 -> 6.0; else -> Double.POSITIVE_INFINITY }
        var street = 0.0
        var house = 0.0
        for (g in p.verticalAngles.filter { it < 90.0 }) for (c in 0..359 step 2) {
            if (p.intensity(c.toDouble(), g) < peak.value * 0.5) continue
            val angle = Math.toRadians(c + rotationDeg)
            val radius = tan(Math.toRadians(g))
            val y = radius * cos(angle)
            if (y * directionSign < 0.0 || abs(y) < lower || abs(y) >= upper) continue
            val x = radius * sin(angle)
            if (x >= 0.0) street = maxOf(street, x) else house = maxOf(house, -x)
        }
        val type = when { house <= 1.0 && street <= 1.0 -> "I"; street <= 1.75 -> "II"; street <= 2.75 -> "III"; else -> "IV" }
        return type to "Traço de 50% de Imax no intervalo longitudinal do pico: rua " + String.format(java.util.Locale.US, "%.2f MH", street) + "; fundo " + String.format(java.util.Locale.US, "%.2f MH", house) + "."
    }
}
