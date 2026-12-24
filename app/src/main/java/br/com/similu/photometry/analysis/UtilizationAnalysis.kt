package br.com.similu.photometry.analysis

import br.com.similu.ies.Photometry
import kotlin.math.*

data class UtilizationPoint(
    val widthOverHeight: Double,
    val streetA: Double = 0.0,
    val sidewalkA: Double = 0.0,
    val streetB: Double = 0.0,
    val sidewalkB: Double = 0.0
)

data class LuminaireUtilization(
    val points: List<Double>,
    val streetValues: List<Double>,
    val sidewalkValues: List<Double>,
    val configuredStreetWidth: Double,
    val configuredSidewalkWidth: Double,
    val configuredStreetFactor: Double,
    val configuredSidewalkFactor: Double
)

object UtilizationAnalysis {
    private const val LONGITUDINAL_EXTENT_MH = 20.0
    private const val NX = 60
    private const val NY = 160

    fun calculate(
        photometry: Photometry,
        mountingHeight: Double,
        rotationDeg: Double,
        streetWidthFromLuminaire: Double,
        sidewalkWidthFromLuminaire: Double
    ): LuminaireUtilization {
        val h = mountingHeight.coerceAtLeast(0.1)
        val flux = photometry.integratedFluxLumens().coerceAtLeast(0.0) * photometry.ballastFactor.coerceAtLeast(0.0)
        val widths = (1..10).map { it * h }
        val street = widths.map { width -> factor(photometry, h, width, +1.0, rotationDeg, flux) }
        val sidewalk = widths.map { width -> factor(photometry, h, width, -1.0, rotationDeg, flux) }
        val roadWidth = streetWidthFromLuminaire.coerceAtLeast(0.0)
        val walkWidth = sidewalkWidthFromLuminaire.coerceAtLeast(0.0)
        return LuminaireUtilization(
            points = (1..10).map { it.toDouble() },
            streetValues = street,
            sidewalkValues = sidewalk,
            configuredStreetWidth = roadWidth,
            configuredSidewalkWidth = walkWidth,
            configuredStreetFactor = factor(photometry, h, roadWidth, +1.0, rotationDeg, flux),
            configuredSidewalkFactor = factor(photometry, h, walkWidth, -1.0, rotationDeg, flux)
        )
    }

    private fun factor(
        photometry: Photometry, h: Double, width: Double, side: Double,
        rotationDeg: Double, fluxLumens: Double
    ): Double {
        if (width <= 0.0 || fluxLumens <= 1e-12) return 0.0
        val nx = NX
        val ny = NY
        val dx = width / nx
        val yExtent = LONGITUDINAL_EXTENT_MH * h
        val dy = 2.0 * yExtent / ny
        var illuminanceIntegral = 0.0
        for (ix in 0 until nx) {
            val x = (ix + 0.5) * dx
            for (iy in 0 until ny) {
                val y = -yExtent + (iy + 0.5) * dy
                val r2 = x * x + y * y + h * h
                val r = sqrt(r2)
                val gamma = Math.toDegrees(acos((h / r).coerceIn(-1.0, 1.0)))
                val c = (Math.toDegrees(atan2(side * x, y)) + rotationDeg + 360.0) % 360.0
                val illuminance = photometry.intensity(c, gamma).coerceAtLeast(0.0) *
                    photometry.ballastFactor.coerceAtLeast(0.0) * h / (r2 * r)
                illuminanceIntegral += illuminance * dx * dy
            }
        }
        return (illuminanceIntegral / fluxLumens).coerceAtLeast(0.0)
    }
}
