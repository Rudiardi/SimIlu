package br.com.similu.photometry.analysis

import br.com.similu.ies.Photometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import kotlin.math.PI

class PhotometricAnalysisTest {
    private fun sphere(power: Double = 100.0) = Photometry(
        label = "Esfera uniforme",
        lamps = 1,
        lumensPerLamp = 4.0 * PI * 100.0,
        candelaMultiplier = 1.0,
        verticalAngles = doubleArrayOf(0.0, 90.0, 180.0),
        horizontalAngles = doubleArrayOf(0.0),
        candela = arrayOf(doubleArrayOf(100.0, 100.0, 100.0)),
        tilt = "NONE",
        inputWatts = power
    )

    @Test
    fun uniformSphereIntegratesToFourPiIAndHasHalfFluxUpward() {
        val result = PhotometricAnalysis.analyze(sphere())
        assertEquals(4.0 * PI * 100.0, result.integratedFluxLumens, 0.05)
        assertEquals(50.0, result.dlorPercent, 0.1)
        assertEquals(50.0, result.ulorPercent, 0.1)
    }

    @Test
    fun zonesSumToOneHundredPercentAndEfficacyUsesFluxFactor() {
        val result = PhotometricAnalysis.analyze(sphere(), 0.8)
        assertEquals(100.0, result.zones.sumOf { it.percentOfLuminaireFlux }, 0.05)
        assertEquals(result.integratedFluxLumens, result.zones.sumOf { it.fluxLumens }, 0.05)
        assertEquals(result.effectiveFluxLumens * 0.8 / 100.0, result.efficacyLmW!!, 1e-9)
    }

    @Test
    fun missingPowerHasNoEfficacy() {
        val result = PhotometricAnalysis.analyze(sphere(0.0))
        org.junit.Assert.assertNull(result.efficacyLmW)
        org.junit.Assert.assertNull(result.inputPowerWatts)
    }

    @Test
    fun identicalLuminaireAnalysisIsDeterministicAndCached() {
        val p = sphere()
        val first = PhotometricAnalysis.analyze(p)
        val second = PhotometricAnalysis.analyze(p)
        assertEquals(first, second)
        assertNotNull(second)
    }
}
