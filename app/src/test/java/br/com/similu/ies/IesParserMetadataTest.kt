package br.com.similu.ies

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IesParserMetadataTest {
    private val sample = """
        [TEST] LM-63 sample
        [TESTLAB] Laboratório de fotometria
        [MANUFAC] Fabricante Exemplo
        [LUMCAT] CAT-123
        [LUMINAIRE] Luminária viária
        [LAMP] LED 100 W
        [OTHER] Campo adicional
        TILT=NONE
        1 1000 1 3 2 1 1 2 3 1 0.9 1 0
        0 90 180
        0 90
        100 100 100
        100 100 100
    """.trimIndent()

    @Test
    fun parsesHeaderTagsAndConvertsFeetToMeters() {
        val result = IesParser.parse(sample)
        assertEquals("Fabricante Exemplo", result.info.manufacturer)
        assertEquals("CAT-123", result.info.catalog)
        assertEquals("Laboratório de fotometria", result.info.testLab)
        assertEquals(0.6096, result.info.apertureWidthM!!, 1e-6)
        assertEquals(0.9144, result.info.apertureLengthM!!, 1e-6)
    }

    @Test
    fun reportsMissingPowerAndNonUnityBallast() {
        val result = IesParser.parse(sample)
        assertTrue(result.warnings.any { it.contains("Potência") })
        assertTrue(result.warnings.any { it.contains("Ballast factor") })
    }
}
