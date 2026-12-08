package jp.hiromu.myuchan.mascot

import kotlin.math.ceil
import kotlin.math.roundToInt

internal const val ARTWORK_CANVAS_WIDTH = 780f
internal const val ARTWORK_CANVAS_HEIGHT = 779f

internal fun reflectArtworkX(x: Float): Float = ARTWORK_CANVAS_WIDTH - x

internal data class ReleaseAxis(val origin: Int, val size: Int, val canvas: Float)

internal fun releaseAxis(
    frameOrigin: Int,
    fitOffset: Float,
    artworkOffset: Float,
    scale: Float,
    virtualStart: Float,
    virtualEnd: Float,
    margin: Int,
    displayStart: Int,
    displayEnd: Int
): ReleaseAxis {
    val size = ceil((virtualEnd - virtualStart) * scale + 2 * margin).toInt()
        .coerceIn(1, (displayEnd - displayStart).coerceAtLeast(1))
    val origin = (frameOrigin + fitOffset + artworkOffset + virtualStart * scale - margin)
        .roundToInt().coerceIn(displayStart, maxOf(displayStart, displayEnd - size))
    return ReleaseAxis(origin, size, (frameOrigin - origin) + fitOffset)
}
