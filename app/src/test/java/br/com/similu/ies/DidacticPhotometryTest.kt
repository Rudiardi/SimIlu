package br.com.similu.ies

import org.junit.Assert.*
import org.junit.Test

class DidacticPhotometryTest {
    @Test fun allExamplesAreMarkedDidacticAndHaveValidGrid() {
        listOf(DidacticPhotometry.roadAsymmetric(), DidacticPhotometry.circularSymmetric(), DidacticPhotometry.downlight()).forEach {
            assertEquals(37, it.horizontalAngles.size)
            assertEquals(19, it.verticalAngles.size)
            assertEquals(37, it.candela.size)
            assertTrue(it.warnings.any { warning -> warning.contains("DIDÁTICA") })
            assertTrue(it.info.other.orEmpty().contains("sintética"))
            assertTrue(it.candela.all { row -> row.size == 19 && row.all { v -> v.isFinite() && v >= 0.0 } })
        }
    }
    @Test fun circularAndDownlightExamplesAreHorizontallySymmetric() {
        listOf(DidacticPhotometry.circularSymmetric(), DidacticPhotometry.downlight()).forEach { p ->
            for (c in 0 until 36) for (g in p.verticalAngles.indices) assertEquals(p.candela[0][g], p.candela[c][g], 1e-8)
        }
    }
    @Test fun downlightHasNoUpwardIntensity() {
        val p = DidacticPhotometry.downlight()
        assertTrue(p.candela[0].drop(9).all { it == 0.0 })
        assertTrue(p.candela[0][0] > p.candela[0][4])
    }
}
