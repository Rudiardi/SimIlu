package br.com.similu.ies

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI

class PhotometryFluxTest {
    @Test fun reportedLumensAreMultipliedByLampCount() {
        val ies = IesParser.parse(sampleIes(lamps = 3, lumens = 1200.0, watts = 80.0))
        assertEquals(80.0, ies.inputWatts, 0.0)
        assertEquals(3600.0, ies.effectiveFluxLumens(), 0.01)
    }

    @Test fun absolutePhotometryIntegratesCandelaDistribution() {
        val ies = IesParser.parse(sampleIes(lamps = 1, lumens = -1.0, watts = 60.0))
        assertEquals(60.0, ies.inputWatts, 0.0)
        assertEquals(4.0 * PI * 100.0, ies.effectiveFluxLumens(), 0.1)
    }

    private fun sampleIes(lamps: Int, lumens: Double, watts: Double) = """
        IESNA:LM-63-2002
        [TEST] Flux test
        TILT=NONE
        $lamps $lumens 1 3 1 1 1 0 0 0 1 1 $watts
        0 90 180
        0
        100 100 100
    """.trimIndent()
}
