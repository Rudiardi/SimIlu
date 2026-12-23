package br.com.similu.ies

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EulumdatParserTest {
    private fun sample(symmetry: Int, absolute: Boolean = false): String {
        val mc = 8
        val sourceIndices = when (symmetry) {
            0 -> (0 until mc).toList()
            1 -> listOf(0)
            2 -> (0..mc / 2).toList()
            3 -> (3 * mc / 4 until mc).toList() + (0..mc / 4).toList()
            else -> (0..mc / 4).toList()
        }
        val lines = mutableListOf(
            "Fabricante de teste",
            "3",
            symmetry.toString(),
            mc.toString(),
            "45",
            "3",
            "90",
            "Relatório 123",
            "Luminária teste",
            "CAT-42",
            "test.ldt",
            "2026 / laboratório",
            "1000", "200", "100",
            "900", "150",
            "50", "55", "60", "65",
            "80", "90", "1", "0",
            "1",
            if (absolute) "-2" else "2",
            "LED teste",
            "2000",
            "4000",
            "80",
            "100"
        )
        lines += (1..10).joinToString(" ") { "0.5" }
        lines += (0 until mc).joinToString(" ") { (it * 45).toString() }
        lines += "0 90 180"
        sourceIndices.forEach { cIndex ->
            lines += List(3) { (100 + cIndex * 10).toString() }.joinToString(" ")
        }
        return lines.joinToString("\n")
    }

    @Test
    fun parsesMetadataAndConvertsCdPerKlmToCandela() {
        val p = EulumdatParser.parse(sample(0), "via.ldt")
        assertEquals(2000.0, p.effectiveFluxLumens(), 1e-9)
        assertEquals(2.0, p.candelaMultiplier, 1e-9)
        assertEquals(200.0, p.intensity(0.0, 90.0), 1e-9)
        assertEquals(100.0, p.inputWatts, 1e-9)
        assertEquals("Fabricante de teste", p.info.manufacturer)
        assertEquals("CAT-42", p.info.catalog)
        assertEquals("via.ldt", p.info.sourceFile)
        assertEquals(1.0, p.info.luminaireLengthM!!, 1e-9)
        assertEquals(0.9, p.info.luminousAreaLengthM!!, 1e-9)
        assertEquals(8, p.info.cPlaneCount)
        assertEquals(3, p.info.gammaAngleCount)
    }

    @Test
    fun expandsAllFiveSymmetryModesToFullCPlanes() {
        for (symmetry in 0..4) {
            val p = EulumdatParser.parse(sample(symmetry))
            assertEquals(9, p.horizontalAngles.size)
            assertEquals(9, p.candela.size)
            assertEquals(0.0, p.horizontalAngles.first(), 1e-9)
            assertEquals(360.0, p.horizontalAngles.last(), 1e-9)
        }
    }

    @Test
    fun mirrorsC0C180SymmetryCorrectly() {
        val p = EulumdatParser.parse(sample(2))
        assertEquals(p.intensity(135.0, 90.0), p.intensity(225.0, 90.0), 1e-9)
        assertEquals(p.intensity(45.0, 90.0), p.intensity(315.0, 90.0), 1e-9)
    }

    @Test
    fun mirrorsC90C270SymmetryCorrectly() {
        val p = EulumdatParser.parse(sample(3))
        assertEquals(p.intensity(45.0, 90.0), p.intensity(135.0, 90.0), 1e-9)
        assertEquals(p.intensity(225.0, 90.0), p.intensity(315.0, 90.0), 1e-9)
    }

    @Test
    fun expandsQuadrantSymmetryCorrectly() {
        val p = EulumdatParser.parse(sample(4))
        assertEquals(p.intensity(45.0, 90.0), p.intensity(135.0, 90.0), 1e-9)
        assertEquals(p.intensity(45.0, 90.0), p.intensity(225.0, 90.0), 1e-9)
        assertEquals(p.intensity(45.0, 90.0), p.intensity(315.0, 90.0), 1e-9)
    }

    @Test
    fun normalizesNegativeEmitterCountForAbsolutePhotometry() {
        val p = EulumdatParser.parse(sample(1, absolute = true))
        assertEquals(2000.0, p.effectiveFluxLumens(), 1e-9)
        assertTrue(p.warnings.any { it.contains("Fotometria absoluta") })
    }

    @Test
    fun rejectsUnknownSymmetryAndTruncatedIntensityMatrix() {
        val unknown = sample(0).replace("\n0\n8\n45", "\n9\n8\n45")
        val truncated = sample(0).lines().dropLast(1).joinToString("\n")
        try {
            EulumdatParser.parse(unknown)
            throw AssertionError("Isym desconhecido deveria ser rejeitado.")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("Isym"))
        }
        try {
            EulumdatParser.parse(truncated)
            throw AssertionError("Matriz truncada deveria ser rejeitada.")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("incompletos"))
        }
    }
}
