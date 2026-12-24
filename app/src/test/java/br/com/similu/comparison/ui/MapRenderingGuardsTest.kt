package br.com.similu.comparison.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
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

    @Test fun renderSignatureChangesWhenSidewalkWidthChanges() {
        val base = mapRenderSignature(20, 30, 600, 0, roadWidth = 7.0, spacing = 30.0, mountingHeight = 9.0, mapMode = "LADO_A_LADO", logarithmic = false, selectedIndex = null, sidewalkWidth = 1.5)
        val changed = mapRenderSignature(20, 30, 600, 0, roadWidth = 7.0, spacing = 30.0, mountingHeight = 9.0, mapMode = "LADO_A_LADO", logarithmic = false, selectedIndex = null, sidewalkWidth = 2.0)
        assertNotEquals(base, changed)
    }

    @Test fun renderSignatureChangesWhenGeometryOrPresentationChanges() {
        val base = mapRenderSignature(20, 30, 600, 0, roadWidth = 7.0, spacing = 30.0, mountingHeight = 9.0, sidewalkWidth = 1.5, mapMode = "LADO_A_LADO", logarithmic = false, selectedIndex = null)
        assertEquals(base, mapRenderSignature(20, 30, 600, 0, roadWidth = 7.0, spacing = 30.0, mountingHeight = 9.0, sidewalkWidth = 1.5, mapMode = "LADO_A_LADO", logarithmic = false, selectedIndex = null))
        listOf(
            mapRenderSignature(20, 30, 600, 0, roadWidth = 8.0, spacing = 30.0, mountingHeight = 9.0, sidewalkWidth = 1.5, mapMode = "LADO_A_LADO", logarithmic = false, selectedIndex = null),
            mapRenderSignature(20, 30, 600, 0, roadWidth = 7.0, spacing = 31.0, mountingHeight = 9.0, sidewalkWidth = 1.5, mapMode = "LADO_A_LADO", logarithmic = false, selectedIndex = null),
            mapRenderSignature(20, 30, 600, 0, roadWidth = 7.0, spacing = 30.0, mountingHeight = 9.0, sidewalkWidth = 1.5, mapMode = "CORTINA", logarithmic = false, selectedIndex = null),
            mapRenderSignature(20, 30, 600, 0, roadWidth = 7.0, spacing = 30.0, mountingHeight = 9.0, sidewalkWidth = 1.5, mapMode = "LADO_A_LADO", logarithmic = true, selectedIndex = null),
            mapRenderSignature(20, 30, 600, 0, roadWidth = 7.0, spacing = 30.0, mountingHeight = 9.0, sidewalkWidth = 1.5, mapMode = "LADO_A_LADO", logarithmic = false, selectedIndex = 12)
        ).forEach { assertNotEquals(base, it) }
    }
}
