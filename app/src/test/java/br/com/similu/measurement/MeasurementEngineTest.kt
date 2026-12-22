package br.com.similu.measurement

import org.junit.Assert.*
import org.junit.Test

class MeasurementEngineTest {
    @Test fun parsesExcelClipboardWithTabsAndDecimalComma() {
        val result = MeasurementEngine.parseClipboard("1,5\t2,25\t\n3,0\t4,75\t5,0")
        assertEquals(2, result.size)
        assertEquals(1.5, result[0][0]!!, 1e-9)
        assertEquals(2.25, result[0][1]!!, 1e-9)
        assertNull(result[0][2])
        assertEquals(5.0, result[1][2]!!, 1e-9)
    }

    @Test fun calculatesMeasurementMetricsAndReportsEmptyCells() {
        val metrics = MeasurementEngine.calculate(2, 2, listOf(10.0, 20.0, null, 30.0))
        assertEquals(20.0, metrics.average, 1e-9)
        assertEquals(10.0, metrics.minimum, 1e-9)
        assertEquals(30.0, metrics.maximum, 1e-9)
        assertEquals(0.5, metrics.uniformity, 1e-9)
        assertEquals(1, metrics.emptyCount)
    }

    @Test fun comparesMeasuredAndSimulatedMetrics() {
        val measured = MeasurementEngine.calculate(2, 2, listOf(10.0, 20.0, 30.0, 40.0))
        val comparison = MeasurementEngine.compare(measured, listOf(20.0, 30.0, 40.0, 50.0))
        assertEquals(10.0, comparison.average.absolute, 1e-9)
        assertEquals(40.0, comparison.average.percent, 1e-9)
        assertEquals(10.0, comparison.minimum.absolute, 1e-9)
    }
}
