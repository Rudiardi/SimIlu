package br.com.similu.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class CalculationDelayPolicyTest {
    @Test fun persistedNormalDelayIsUsedBySimulationAndComparison() {
        assertEquals(5_000L, normalCalculationDelayMs(PersistedSettings(normalDelayMs = 5_000)))
    }

    @Test fun persistedNormalDelayCanBeChangedAndIsUsedByBothScreens() {
        val settings = PersistedSettings(normalDelayMs = 5_000)
        assertEquals(5_000L, normalCalculationDelayMs(settings))
        assertEquals(2_000L, normalCalculationDelayMs(PersistedSettings(normalDelayMs = 2_000)))
    }

    @Test fun persistedRotationDelayIsUsedForNinetyDegreeChanges() {
        assertEquals(1_000L, rotationCalculationDelayMs(PersistedSettings(rotationDelayMs = 1_000)))
    }

    @Test fun delaysAreBoundedToSupportedRanges() {
        assertEquals(200L, normalCalculationDelayMs(PersistedSettings(normalDelayMs = 10)))
        assertEquals(10_000L, normalCalculationDelayMs(PersistedSettings(normalDelayMs = 20_000)))
        assertEquals(100L, rotationCalculationDelayMs(PersistedSettings(rotationDelayMs = 10)))
        assertEquals(2_000L, rotationCalculationDelayMs(PersistedSettings(rotationDelayMs = 5_000)))
    }
}
