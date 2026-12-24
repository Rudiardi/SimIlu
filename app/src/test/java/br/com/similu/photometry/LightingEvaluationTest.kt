package br.com.similu.photometry

import br.com.similu.ies.Photometry
import org.junit.Assert.*
import org.junit.Test

class LightingEvaluationTest {
    private fun photometry() = Photometry(
        label = "Teste", lamps = 1, lumensPerLamp = 1000.0,
        candelaMultiplier = 1.0,
        verticalAngles = doubleArrayOf(0.0, 45.0, 90.0, 135.0, 180.0),
        horizontalAngles = doubleArrayOf(0.0, 90.0, 180.0, 270.0),
        candela = Array(4) { doubleArrayOf(120.0, 100.0, 70.0, 25.0, 5.0) },
        tilt = "NONE"
    )

    @Test fun lightweightEvaluationMatchesFullCalculationMetrics() {
        val ies = photometry()
        val config = RoadConfig(roadWidth = 7.0, spacing = 24.0, mountingHeight = 8.0)
        val light = LightingEngine.evaluate(ies, config, 0.8, 1.1, 0.0, 15.0)
        val full = LightingEngine.calculate(ies, config, 0.8, 1.1, 0.0, 15.0, false)
        assertEquals(full.average, light.average, 1e-9)
        assertEquals(full.minimum, light.minimum, 1e-9)
        assertEquals(full.maximum, light.maximum, 1e-9)
        assertEquals(full.uniformity, light.uniformity, 1e-12)
    }

    @Test fun lightweightEvaluationScalesLinearlyWithFlux() {
        val ies = photometry()
        val config = RoadConfig(spacing = 20.0)
        val base = LightingEngine.evaluate(ies, config, 0.8, 1.0, 0.0, 0.0)
        val doubled = LightingEngine.evaluate(ies, config, 0.8, 2.0, 0.0, 0.0)
        assertEquals(base.average * 2.0, doubled.average, 1e-9)
        assertEquals(base.minimum * 2.0, doubled.minimum, 1e-9)
        assertEquals(base.maximum * 2.0, doubled.maximum, 1e-9)
        assertEquals(base.uniformity, doubled.uniformity, 1e-12)
    }

    @Test fun poleCountPerKmReflectsArrangementAndSpacing() {
        val unilateral = RoadConfig(spacing = 20.0, arrangement = Arrangement.UNILATERAL)
        val opposite = unilateral.copy(arrangement = Arrangement.OPPOSITE)
        assertEquals(50.0, ComparisonAnalytics.poleCountPerKm(unilateral), 1e-9)
        assertEquals(100.0, ComparisonAnalytics.poleCountPerKm(opposite), 1e-9)
        assertEquals(25.0, ComparisonAnalytics.poleCountPerKm(unilateral, 40.0), 1e-9)
    }

    @Test fun luminairesPerSpanReflectsCentralAndDoubleSideArrangements() {
        val unilateral = RoadConfig(arrangement = Arrangement.UNILATERAL)
        val opposite = unilateral.copy(arrangement = Arrangement.OPPOSITE)
        val central = unilateral.copy(polePlacement = PolePlacement.CENTRAL, medianWidth = 2.0)
        assertEquals(1.0, ComparisonAnalytics.luminairesPerSpan(unilateral), 1e-9)
        assertEquals(2.0, ComparisonAnalytics.luminairesPerSpan(opposite), 1e-9)
        assertEquals(1.0, ComparisonAnalytics.luminairesPerSpan(central), 1e-9)
    }
}
