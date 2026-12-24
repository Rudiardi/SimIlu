package br.com.similu.photometry.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PolarSnapshotGuardTest {
    @Test fun cachedSamplesAreUsedOnlyForTheExactCurveList() {
        val current = listOf("A • C0", "B • C90")
        assertTrue(polarSnapshotMatches(current, current.toList()))
        assertFalse(polarSnapshotMatches(current, listOf("A • C0")))
        assertFalse(polarSnapshotMatches(current, listOf("A • C0", "B • C270")))
    }
}
