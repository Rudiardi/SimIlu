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
}
