package br.com.similu.photometry.analysis

import br.com.similu.ies.Photometry
import kotlin.math.*

data class PhotometricZone(
    val gammaStartDeg: Int,
    val gammaEndDeg: Int,
    val fluxLumens: Double,
    val cumulativeFluxLumens: Double,
    val percentOfLuminaireFlux: Double
)

data class PhotometricPlaneAngles(
    val plane: String,
    val beamAngleDeg: Double?,
    val fieldAngleDeg: Double?
)

data class PhotometricSummary(
    val effectiveFluxLumens: Double,
    val inputPowerWatts: Double?,
    val efficacyLmW: Double?,
    val integratedFluxLumens: Double,
    val lorPercent: Double?,
    val maximumCandela: Double,
    val maximumCandelaPerKlm: Double?,
    val maximumC: Double,
    val maximumGamma: Double,
    val planeAngles: List<PhotometricPlaneAngles>,
    val zones: List<PhotometricZone>,
    val dlorPercent: Double,
    val ulorPercent: Double,
    val glareCandelaPerKlm: Map<Int, Double>,
    val cieFluxCode: String,
    val cieDefinitionNote: String = "Classificação indicativa calculada pelas frações de fluxo inferior/superior; confira a norma CIE vigente.",
    val iesCutoff: String,
    val cutoffNote: String = "Classificação indicativa pelos limites cd/klm especificados; confira a norma IES vigente.",
    val lateralDistributionMeasured: String? = null,
    val longitudinalReachMeasured: String? = null,
    val classificationNote: String = "Classes I–V e alcance curto/médio/longo dependem da geometria de montagem e dos critérios completos da IES RP-8; não classificados sem esses dados."
)

/** Análise independente do motor de iluminância. Resultados cacheados por instância e fator de fluxo. */
object PhotometricAnalysis {
    private val cache = java.util.WeakHashMap<Photometry, MutableMap<Long, PhotometricSummary>>()

    @Synchronized
    fun analyze(p: Photometry, fluxoFator: Double = 1.0): PhotometricSummary {
        require(fluxoFator.isFinite() && fluxoFator >= 0.0) { "Fator de fluxo inválido." }
        val key = fluxoFator.toBits()
        cache[p]?.get(key)?.let { return it }
        val effective = p.effectiveFluxLumens().coerceAtLeast(0.0)
        val integrated = integrate(p, 0.0, 180.0)
        val power = p.inputWatts.takeIf { it.isFinite() && it > 0.0 }
        val max = findMaximum(p)
        val cdklm = if (effective > 0.0) max.value * 1000.0 / effective else null
        val zones = mutableListOf<PhotometricZone>()
        var cumulative = 0.0
        for (start in 0 until 180 step 10) {
            val flux = integrate(p, start.toDouble(), (start + 10).toDouble())
            cumulative += flux
            zones += PhotometricZone(start, start + 10, flux, cumulative,
                if (integrated > 0.0) flux / integrated * 100.0 else 0.0)
        }
        val dlor = if (integrated > 0.0) integrate(p, 0.0, 90.0) / integrated * 100.0 else 0.0
        val ulor = if (integrated > 0.0) integrate(p, 90.0, 180.0) / integrated * 100.0 else 0.0
        val angles = listOf(0.0 to "C0–C180", 90.0 to "C90–C270").map { (c, name) ->
            PhotometricPlaneAngles(name, beamWidth(p, c, max.value * .5), beamWidth(p, c, max.value * .1))
        }
        val glare = listOf(70, 80, 85, 88, 90).associateWith { gamma ->
            val peak = (0..359 step 5).maxOf { c -> p.intensity(c.toDouble(), gamma.toDouble()) }
            if (effective > 0.0) peak * 1000.0 / effective else 0.0
        }
        val cie = when {
            ulor < 0.5 -> "N1"
            ulor < 1.5 -> "N2"
            ulor < 3.0 -> "N3"
            ulor < 6.0 -> "N4"
            else -> "N5"
        }
        val c80 = (0..359 step 5).maxOf { p.intensity(it.toDouble(), 80.0) } * if (effective > 0.0) 1000.0 / effective else 0.0
        val c90 = (0..359 step 5).maxOf { p.intensity(it.toDouble(), 90.0) } * if (effective > 0.0) 1000.0 / effective else 0.0
        val cutoff = when {
            c90 <= 0.0 && c80 <= 100.0 -> "Completo"
            c90 <= 25.0 && c80 <= 100.0 -> "Corte"
            c90 <= 50.0 && c80 <= 200.0 -> "Semicorte"
            else -> "Sem corte"
        }
        val summary = PhotometricSummary(
            effectiveFluxLumens = effective,
            inputPowerWatts = power,
            efficacyLmW = power?.let { effective * fluxoFator / it },
            integratedFluxLumens = integrated,
            lorPercent = if (p.lamps > 0 && p.lumensPerLamp > 0.0) integrated / (p.lamps * p.lumensPerLamp) * 100.0 else null,
            maximumCandela = max.value,
            maximumCandelaPerKlm = cdklm,
            maximumC = max.c,
            maximumGamma = max.gamma,
            planeAngles = angles,
            zones = zones,
            dlorPercent = dlor,
            ulorPercent = ulor,
            glareCandelaPerKlm = glare,
            cieFluxCode = cie,
            iesCutoff = cutoff
        )
        cache.getOrPut(p) { mutableMapOf() }[key] = summary
        return summary
    }

    private data class Peak(val value: Double, val c: Double, val gamma: Double)

    private fun findMaximum(p: Photometry): Peak {
        var best = Peak(0.0, 0.0, 0.0)
        for (g in 0..180) for (c in 0 until 360 step 5) {
            val value = p.intensity(c.toDouble(), g.toDouble())
            if (value > best.value) best = Peak(value, c.toDouble(), g.toDouble())
        }
        return best
    }

    private fun integrate(p: Photometry, from: Double, to: Double): Double {
        // Malha fixa: ΔC=5° e Δγ=1°, integração trapezoidal em I·sen(γ).
        var total = 0.0
        val cStep = Math.toRadians(5.0)
        val gStep = Math.toRadians(1.0)
        for (c in 0 until 360 step 5) {
            var previous = p.intensity(c.toDouble(), from) * sin(Math.toRadians(from))
            var g = from + 1.0
            while (g <= to + 1e-9) {
                val current = p.intensity(c.toDouble(), g) * sin(Math.toRadians(g))
                total += (previous + current) * .5 * gStep * cStep
                previous = current
                g += 1.0
            }
        }
        return total.coerceAtLeast(0.0)
    }

    private fun beamWidth(p: Photometry, c: Double, threshold: Double): Double? {
        if (threshold <= 0.0) return null
        val values = (0..180).map { p.intensity(c, it.toDouble()) }
        val peak = values.maxOrNull() ?: return null
        val index = values.indexOfFirst { it == peak }
        if (peak < threshold) return null
        var left = index
        while (left > 0 && values[left] >= threshold) left--
        var right = index
        while (right < 180 && values[right] >= threshold) right++
        if (left == 0 || right == 180) return null
        fun crossing(a: Int, b: Int): Double {
            val va = values[a]; val vb = values[b]
            if (abs(vb - va) < 1e-12) return a.toDouble()
            return a + (threshold - va) / (vb - va)
        }
        return crossing(left, left + 1).let { l -> crossing(right, right - 1).let { r -> abs(l - r) } }
    }
}
