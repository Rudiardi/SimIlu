package br.com.similu.photometry.analysis

import br.com.similu.ies.Photometry
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

class PhotometricAnalysisTest {
    private fun sphere(power: Double = 100.0) = Photometry(
        label = "Esfera uniforme", lamps = 1, lumensPerLamp = 4.0 * PI * 100.0,
        candelaMultiplier = 1.0, verticalAngles = doubleArrayOf(0.0, 90.0, 180.0),
        horizontalAngles = doubleArrayOf(0.0),
        candela = arrayOf(doubleArrayOf(100.0, 100.0, 100.0)),
        tilt = "NONE", inputWatts = power
    )

    @Test fun uniformSphereIntegratesToFourPiIAndHasHalfFluxUpward() {
        val result = PhotometricAnalysis.analyze(sphere())
        assertEquals(4.0 * PI * 100.0, result.integratedFluxLumens, 0.05)
        assertEquals(50.0, result.dlorPercent, 0.1)
        assertEquals(50.0, result.ulorPercent!!, 0.1)
    }

    @Test fun zonesSumToOneHundredPercentAndEfficacyUsesFluxFactor() {
        val result = PhotometricAnalysis.analyze(sphere(), 0.8)
        assertEquals(100.0, result.zones.sumOf { it.percentOfLuminaireFlux }, 0.05)
        assertEquals(result.integratedFluxLumens, result.zones.sumOf { it.fluxLumens }, 0.05)
        assertEquals(result.effectiveFluxLumens / 100.0, result.efficacyLmW!!, 1e-9)
    }

    @Test fun lcsZonesAccountForAllSphericalFluxAndExposeFourGlareAngles() {
        val result = PhotometricAnalysis.analyze(sphere())
        val sum = result.lcsZones.sumOf { it.fluxLumens ?: 0.0 }
        assertEquals(result.integratedFluxLumens, sum, 0.1)
        assertEquals(setOf(70, 80, 88, 90), result.glareCandelaPerKlm.keys)
        assertTrue(result.lcsZones.all { it.fluxLumens != null })
    }

    @Test fun cieCodeUsesConeRatiosAndLampOutputRatio() {
        val result = PhotometricAnalysis.analyze(sphere())
        assertEquals(50.0, result.cieFluxComponents["N4"]!!, 0.1)
        assertEquals(100.0, result.cieFluxComponents["N5"]!!, 0.1)
        assertNotNull(result.cieFluxComponents["N1"])
        assertTrue(result.cieFluxCode.contains("N1"))
    }

    @Test fun missingUpperHemisphereDoesNotInventBugZonesOrCutoffClass() {
        val incomplete = Photometry(
            label = "IES incompleto", lamps = 1, lumensPerLamp = 1000.0, candelaMultiplier = 1.0,
            verticalAngles = doubleArrayOf(0.0, 45.0, 90.0), horizontalAngles = doubleArrayOf(0.0),
            candela = arrayOf(doubleArrayOf(100.0, 80.0, 30.0)), tilt = "NONE"
        )
        val result = PhotometricAnalysis.analyze(incomplete)
        assertFalse(result.upperHemisphereComplete)
        assertNull(result.ulorPercent)
        assertNull(result.lcsZones.first { it.code == "UL" }.fluxLumens)
        assertEquals("Não classificado", result.cutoffClass)
        assertNull(result.cieFluxComponents["N4"])
    }

    @Test fun missingPowerHasNoEfficacy() {
        val result = PhotometricAnalysis.analyze(sphere(0.0))
        assertNull(result.efficacyLmW)
        assertNull(result.inputPowerWatts)
    }

    @Test fun identicalLuminaireAnalysisIsDeterministicAndCached() {
        val p = sphere()
        assertEquals(PhotometricAnalysis.analyze(p), PhotometricAnalysis.analyze(p))
    }
}
