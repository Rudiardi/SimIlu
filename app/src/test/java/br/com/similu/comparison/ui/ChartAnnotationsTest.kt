package br.com.similu.comparison.ui

import org.junit.Assert.*
import org.junit.Test

class ChartAnnotationsTest {
    @Test fun readableTicksAndBrazilianNumbers() {
        assertEquals("12,5", ChartAnnotations.formatPtBr(12.5))
        assertTrue(ChartAnnotations.niceTicks(7.4).last() >= 7.4)
        assertTrue(ChartAnnotations.niceTicks(0.8).last() >= 0.8)
    }
    @Test fun incompatibleMapGridsAreRejected() {
        assertTrue(areMapGridsCompatible(100,10,10,100,10,10))
        assertFalse(areMapGridsCompatible(99,10,10,100,10,10))
        assertFalse(areMapGridsCompatible(100,10,10,100,5,20))
    }
}
