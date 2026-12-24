package br.com.similu.photometry

import br.com.similu.ies.IesParser
import org.junit.Assert.*
import org.junit.Test

class ComparisonAnalyticsTest {
    private fun ies(values: String = "100 100 100", watts: Double = 100.0): br.com.similu.ies.Photometry =
        IesParser.parse("""
            IESNA:LM-63-2002
            [TEST] comparison
            TILT=NONE
            1 1000 1 3 1 1 1 0 0 0 1 1 $watts
            0 90 180
            0
            $values
        """.trimIndent())

    private fun metrics(values: List<Double> = listOf(10.0, 20.0, 30.0, 40.0)) =
        Metrics(25.0, 10.0, 40.0, 0.4, values, 2, 2,
            xCoordinates = listOf(-1.0, 1.0), yCoordinates = listOf(0.0, 1.0),
            directionLabels = listOf("Via", "Via"),
            visualGrid = values, visualNx = 2, visualNy = 2,
            visualX = listOf(-1.0, 1.0), visualY = listOf(0.0, 1.0))

    @Test fun narrativeUsesEmAminusEmBOverEmBAndSignsResult() {
        val lines = ComparisonNarrative.sentences(40.0, 30.0, 80.0, 100.0, 12.5, 10.0, 0.4, 0.3)
        assertTrue(lines.first().contains("+33%"))
        assertTrue(lines.first().contains("em relação a B"))
        assertTrue(lines[1].contains("20% menos potência"))
    }

    @Test fun efficacyUsesEffectiveFluxTimesFluxFactorOverPower() {
        val ies = ies()
        val result = ComparisonAnalytics.indicators(metrics(), ies, RoadConfig(), 0.8, 80.0)
        assertEquals(10.0, result.efficacyLmW!!, 1e-9)
        val missingPower = ComparisonAnalytics.indicators(metrics(), ies, RoadConfig(), 0.8, 0.0)
        assertNull(missingPower.efficacyLmW)
    }

    @Test fun uniformityAndUtilizationIndicatorsAreDerivedFromGrid() {
        val result = ComparisonAnalytics.indicators(metrics(), ies(), RoadConfig(roadWidth = 2.0, spacing = 2.0), 1.0, 100.0)
        assertEquals(0.4, result.u0, 1e-9)
        assertEquals(0.25, result.ud, 1e-9)
        assertEquals(1.6, result.maxMean, 1e-9)
        assertEquals(25.0 * 4.0 / 1000.0, result.utilizationFactor, 1e-9)
    }

    @Test fun ulorAndDlorSplitFluxAtHorizontalPlane() {
        val downOnly = ies("100 0 0")
        val result = ComparisonAnalytics.indicators(metrics(), downOnly, RoadConfig(), 1.0, 100.0)
        assertEquals(0.0, result.ulorPercent, 1e-6)
        assertEquals(100.0, result.dlorPercent, 1e-6)
    }

    @Test fun metricDeltaAndWinnerUseHigherIsBetterRule() {
        val row = MetricComparisonRow("Eficácia", 120.0, 100.0, true)
        assertEquals(20.0, row.deltaAbsolute!!, 1e-9)
        assertEquals(20.0, row.deltaPercent!!, 1e-9)
        assertEquals("A", row.winner)
    }

    @Test fun narrativeUsesNegativeEmAndPowerChangesRelativeToB() {
        val lines = ComparisonNarrative.sentences(20.0, 30.0, 120.0, 100.0, 8.0, 10.0, 0.2, 0.3)
        assertTrue(lines.first().contains("-33%"))
        assertTrue(lines[1].contains("20% mais potência"))
        assertTrue(lines[2].contains("B apresenta maior eficácia"))
    }

    @Test fun lowerIsBetterAndNeutralRowsAreHandled() {
        val power = MetricComparisonRow("Potência", 80.0, 100.0, false)
        val maximum = MetricComparisonRow("Emax", 80.0, 100.0, null)
        assertEquals("A", power.winner)
        assertNull(maximum.winner)
    }

    @Test fun areaPercentageUsesOnlyRoadGridAndStrictlyGreaterComparison() {
        val a = metrics(listOf(3.0, 2.0, 4.0, 4.0)).copy(
            visualGrid = listOf(100.0, 100.0, 100.0, 100.0))
        val b = metrics(listOf(2.0, 2.0, 5.0, 1.0)).copy(
            visualGrid = listOf(0.0, 0.0, 0.0, 0.0))
        assertEquals(50.0, ComparisonAnalytics.percentAreaWhereAGreaterThanB(a, b)!!, 1e-9)
    }

    @Test fun areaPercentageRejectsIncompatibleGrids() {
        assertNull(ComparisonAnalytics.percentAreaWhereAGreaterThanB(metrics(), metrics(listOf(1.0, 2.0))))
        assertNull(ComparisonAnalytics.percentAreaWhereAGreaterThanB(
            metrics().copy(nx = Int.MAX_VALUE, ny = Int.MAX_VALUE),
            metrics().copy(nx = Int.MAX_VALUE, ny = Int.MAX_VALUE)
        ))
    }

    @Test fun cumulativeDistributionAndHistogramCountArea() {
        val distribution = ComparisonAnalytics.distribution(listOf(0.0, 1.0, 2.0, 3.0), maxLux = 4.0, bins = 4)
        assertEquals(listOf(100.0, 75.0, 50.0, 25.0, 0.0), distribution.areaPercentAtOrAbove)
        assertEquals(listOf(1, 1, 1, 1), distribution.histogram)
    }

    @Test fun roadSummaryUsesAnalysisGridNotVisualizationGrid() {
        val m = Metrics(20.0, 5.0, 40.0, 0.25, listOf(5.0, 15.0, 25.0, 35.0), 2, 2,
            directionLabels = listOf("Via", "Via"),
            visualGrid = listOf(100.0, 200.0, 300.0, 400.0), visualNx = 2, visualNy = 2,
            visualX = listOf(-1.0, 1.0), visualY = listOf(0.0, 1.0))
        val road = ComparisonAnalytics.surfaceStats(m, RoadConfig(), sidewalk = false)!!
        assertEquals(20.0, road.average, 1e-9)
        assertEquals(5.0, road.minimum, 1e-9)
        assertEquals(40.0, road.maximum, 1e-9)
        assertEquals(0.25, road.u0, 1e-9)
    }

    @Test fun longitudinalProfileUsesCentralColumnAndTransverseUsesRows() {
        val m = Metrics(0.0, 0.0, 0.0, 0.0,
            listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 9.0), 3, 3,
            directionLabels = listOf("Via", "Via", "Via"))
        val profile = ComparisonAnalytics.profiles(m)
        assertEquals(listOf(2.0, 5.0, 8.0), profile.longitudinal)
        assertEquals(listOf(1.0, 2.0, 3.0), profile.underPole)
        assertEquals(listOf(4.0, 5.0, 6.0), profile.midSpan)
    }
}
