package br.com.similu.photometry.ui

import br.com.similu.ies.Photometry
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.math.pow

enum class PreviewPlane { FLOOR, WALL }

data class PreviewLuxGrid(val width: Int, val height: Int, val lux: DoubleArray) {
    val maximumLux: Double get() = lux.maxOrNull() ?: 0.0
}

object PhotometricPreviewRenderer {
    const val DEFAULT_RESOLUTION = 192

    fun sample(
        photometry: Photometry,
        plane: PreviewPlane,
        mountingHeight: Double,
        wallDistance: Double,
        zoom: Double,
        multiplier: Double = 1.0,
        fluxScale: Double = 1.0,
        rotationDeg: Double = 0.0,
        resolution: Int = DEFAULT_RESOLUTION
    ): PreviewLuxGrid {
        require(resolution >= 2)
        val h = mountingHeight.coerceAtLeast(0.1)
        val distance = wallDistance.coerceAtLeast(0.1)
        val z = zoom.coerceIn(0.25, 8.0)
        val factor = multiplier.coerceAtLeast(0.0) * fluxScale.coerceAtLeast(0.0) * photometry.ballastFactor
        val values = DoubleArray(resolution * resolution)
        val floorExtent = 4.0 * h / z
        val wallExtent = 2.0 * maxOf(distance, h) / z

        for (py in 0 until resolution) {
            for (px in 0 until resolution) {
                val u = px.toDouble() / (resolution - 1)
                val v = py.toDouble() / (resolution - 1)
                val gamma: Double
                val c: Double
                val geometry: Double
                if (plane == PreviewPlane.FLOOR) {
                    val x = (u - 0.5) * floorExtent
                    val y = (0.5 - v) * floorExtent
                    val r = sqrt(x * x + y * y + h * h).coerceAtLeast(1e-9)
                    gamma = Math.toDegrees(acos((h / r).coerceIn(-1.0, 1.0)))
                    c = (Math.toDegrees(atan2(x, y)) + rotationDeg + 360.0) % 360.0
                    // Equivalente a I*cos(gamma)^3/h^2.
                    geometry = h / (r * r * r)
                } else {
                    val x = (u - 0.5) * wallExtent
                    val vertical = (0.5 - v) * wallExtent
                    val horizontal = sqrt(distance * distance + x * x)
                    val r = sqrt(horizontal * horizontal + vertical * vertical).coerceAtLeast(1e-9)
                    gamma = Math.toDegrees(acos((-vertical / r).coerceIn(-1.0, 1.0)))
                    c = (Math.toDegrees(atan2(x, distance)) + rotationDeg + 360.0) % 360.0
                    // Parede vertical frontal: cos(incidencia) = distancia/r.
                    geometry = distance / (r * r * r)
                }
                val intensity = photometry.intensity(c, gamma).coerceAtLeast(0.0)
                values[py * resolution + px] = (intensity * factor * geometry).coerceAtLeast(0.0)
            }
        }
        return PreviewLuxGrid(resolution, resolution, values)
    }

    fun colorize(grid: PreviewLuxGrid, referenceLux: Double, brightness: Double): IntArray {
        val reference = referenceLux.coerceAtLeast(1e-12)
        val gain = brightness.coerceAtLeast(0.0)
        return IntArray(grid.lux.size) { index ->
            val normalized = (grid.lux[index] / reference).coerceAtLeast(0.0)
            val tone = (normalized.pow(1.0 / 2.2) * gain).coerceIn(0.0, 1.0)
            val red = (255.0 * tone).toInt().coerceIn(0, 255)
            val green = (244.0 * tone).toInt().coerceIn(0, 244)
            val blue = (220.0 * tone).toInt().coerceIn(0, 220)
            (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
        }
    }
}