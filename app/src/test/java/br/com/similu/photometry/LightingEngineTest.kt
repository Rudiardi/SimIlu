package br.com.similu.photometry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LightingEngineTest {
    private fun config(directions: Int, arrangement: Arrangement) = RoadConfig(
        roadWidth=8.0, spacing=30.0, sidewalkWidth=1.5, curbOffset=0.5,
        armLength=2.0, outreach=1.0, trafficDirections=directions,
        arrangement=arrangement, polePlacement=PolePlacement.LATERAL
    )
    private fun sides(directions: Int, arrangement: Arrangement): Map<Double, Set<Int>> =
        LightingEngine.luminaireLayout(config(directions,arrangement),-2,2)
            .groupBy { it.y }.mapValues { (_, lamps) ->
                lamps.map { if(it.toward>0) -1 else 1 }.toSet()
            }

    @Test fun unilateralAlwaysUsesLeftSide() {
        for(d in 1..2) {
            val result=sides(d,Arrangement.UNILATERAL)
            assertEquals(5,result.size)
            assertTrue(result.values.all { it==setOf(-1) })
        }
    }
    @Test fun oppositeUsesBothSidesAtEveryStation() {
        for(d in 1..2) {
            val result=sides(d,Arrangement.OPPOSITE)
            assertEquals(5,result.size)
            assertTrue(result.values.all { it==setOf(-1,1) })
        }
    }
    @Test fun alternatingSwitchesSideAtEveryStation() {
        for(d in 1..2) {
            val result=sides(d,Arrangement.ALTERNATING)
            assertEquals(5,result.size)
            assertEquals(setOf(-1),result[-60.0])
            assertEquals(setOf(1),result[-30.0])
            assertEquals(setOf(-1),result[0.0])
            assertEquals(setOf(1),result[30.0])
            assertEquals(setOf(-1),result[60.0])
        }
    }
    @Test fun fourVisibleStationsAreCenteredAroundTheMiddleSpan() {
        val cfg = config(2, Arrangement.OPPOSITE)
        val visible = LightingEngine.luminaireLayout(cfg, -2, 1).map { it.copy(y = it.y + cfg.spacing / 2.0) }
        assertEquals(setOf(-45.0, -15.0, 15.0, 45.0), visible.map { it.y }.toSet())
        assertEquals(8, visible.size)
    }

    @Test fun integratedFluxForUniformCandelaDistributionIsFourPiI() {
        val ies = br.com.similu.ies.Photometry(
            label = "test", lamps = 1, lumensPerLamp = -1.0, candelaMultiplier = 1.0,
            verticalAngles = doubleArrayOf(0.0, 90.0, 180.0),
            horizontalAngles = doubleArrayOf(0.0, 90.0),
            candela = arrayOf(doubleArrayOf(100.0, 100.0, 100.0), doubleArrayOf(100.0, 100.0, 100.0)),
            tilt = "NONE"
        )
        assertEquals(4.0 * Math.PI * 100.0, ies.effectiveFluxLumens(), 0.001)
    }

}
