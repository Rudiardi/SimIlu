package br.com.similu.comparison.ui

import org.junit.Assert.*
import org.junit.Test

class ReportMetadataTest {
    @Test fun completenessMarksMissingAndPendingInputs() {
        val metadata = ReportMetadata("", "", "", "0,8", 4200.0, null, mfAValue = null, mfBValue = 0.8)
        assertEquals(ReportCompleteness.MISSING, metadata.maintenanceAStatus)
        assertEquals(ReportCompleteness.PRESENT, metadata.maintenanceBStatus)
        assertEquals(ReportCompleteness.MISSING, metadata.tariffStatus)
        assertEquals(ReportCompleteness.PRESENT, metadata.hoursStatus)
        assertEquals(ReportCompleteness.PENDING, metadata.costStatus)
    }

    @Test fun zeroTariffIsValidButZeroMaintenanceFactorIsNot() {
        val metadata = ReportMetadata("ABNT NBR 5101", "V2", "0", "0,8", 4200.0, 0.0, mfAValue = 0.0, mfBValue = 0.8)
        assertEquals(ReportCompleteness.MISSING, metadata.maintenanceAStatus)
        assertEquals(ReportCompleteness.PRESENT, metadata.tariffStatus)
        assertEquals(ReportCompleteness.PENDING, metadata.costStatus)
    }

    @Test fun deltaConventionAndFiniteGuard() {
        assertEquals(3.0, reportDelta(8.0, 5.0, DeltaConvention.A_MINUS_B)!!, 1e-9)
        assertEquals(-3.0, reportDelta(8.0, 5.0, DeltaConvention.B_MINUS_A)!!, 1e-9)
        assertNull(reportDelta(null, 5.0, DeltaConvention.A_MINUS_B))
        assertNull(reportDelta(Double.POSITIVE_INFINITY, 5.0, DeltaConvention.A_MINUS_B))
    }

    @Test fun nullTariffAndNullMaintenanceFactorsKeepEnergyAndCostPending() {
        val metadata = ReportMetadata(
            standardReference = "", lightingClass = "", mfA = "", mfB = "",
            annualHours = 4200.0, tariffPerKwh = null,
            mfAValue = null, mfBValue = null
        )
        assertEquals(ReportCompleteness.MISSING, metadata.maintenanceAStatus)
        assertEquals(ReportCompleteness.MISSING, metadata.maintenanceBStatus)
        assertEquals(ReportCompleteness.MISSING, metadata.tariffStatus)
        assertEquals(ReportCompleteness.PENDING, metadata.costStatus)
        assertTrue(metadata.missingMaintenance)
        assertTrue(metadata.missingCostInputs)
    }

    @Test fun nullTariffAndNullMaintenanceFactorsDoNotProduceEstimatedCost() {
        val metadata = ReportMetadata("", "", "", "", 4200.0, null, mfAValue = null, mfBValue = null)
        assertTrue(metadata.missingCostInputs)
        assertEquals("PENDENTE", if (metadata.costStatus == ReportCompleteness.PENDING) "PENDENTE" else "ESTIMADO")
    }
}
