package br.com.similu.comparison.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapRenderingGuardsTest {
    @Test fun emptyGridNeverCoercesIntoInvalidRange() {
        assertNull(safeSelectedMapIndex(0, 0))
        assertNull(safeSelectedMapIndex(-1, 0))
        assertNull(safeSelectedMapIndex(null, 0))
    }

    @Test fun selectedIndexIsClampedOnlyForNonEmptyGrid() {
        assertEquals(0, safeSelectedMapIndex(-3, 4))
        assertEquals(3, safeSelectedMapIndex(9, 4))
        assertEquals(2, safeSelectedMapIndex(2, 4))
    }

    @Test fun renderSignatureChangesWhenGeometryOrPresentationChanges() {
        val base = mapRenderSignature(20, 30, 600, 7.0, 30.0, 9.0, "LADO_A_LADO", false, null)
        assertEquals(base, mapRenderSignature(20, 30, 600, 7.0, 30.0, 9.0, "LADO_A_LADO", false, null))
        listOf(
            mapRenderSignature(20, 30, 600, 8.0, 30.0, 9.0, "LADO_A_LADO", false, null),
            mapRenderSignature(20, 30, 600, 7.0, 31.0, 9.0, "LADO_A_LADO", false, null),
            mapRenderSignature(20, 30, 600, 7.0, 30.0, 9.0, "CORTINA", false, null),
            mapRenderSignature(20, 30, 600, 7.0, 30.0, 9.0, "LADO_A_LADO", true, null),
            mapRenderSignature(20, 30, 600, 7.0, 30.0, 9.0, "LADO_A_LADO", false, 12)
        ).forEach { assert(it != base) }
    }
}
