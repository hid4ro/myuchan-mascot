package jp.hiromu.myuchan.mascot

import kotlin.math.ceil
import kotlin.math.roundToInt

internal const val ARTWORK_CANVAS_WIDTH = 780f
internal const val ARTWORK_CANVAS_HEIGHT = 779f

internal fun reflectArtworkX(x: Float): Float = ARTWORK_CANVAS_WIDTH - x

// Horizontal face envelope of anim_idle_main on the 780 x 779 canvas.
internal const val IDLE_FACE_LEFT = 185f
internal const val IDLE_FACE_RIGHT = 575f
private const val EDGE_PEEK_FACE_MARGIN_RATIO = 0.06f

internal data class EdgePeekGeometry(val visibleWidth: Int, val artworkOffsetX: Float) {
    fun bodyX(screenWidth: Int, bodyWidth: Int, leftEdge: Boolean): Int =
        if (leftEdge) visibleWidth - bodyWidth else screenWidth - visibleWidth
}

internal fun edgePeekGeometry(bodyWidth: Int, bodyHeight: Int, leftEdge: Boolean): EdgePeekGeometry {
    val scale = minOf(bodyWidth / ARTWORK_CANVAS_WIDTH, bodyHeight / ARTWORK_CANVAS_HEIGHT)
    val fitX = (bodyWidth - ARTWORK_CANVAS_WIDTH * scale) / 2f
    val faceWidth = (IDLE_FACE_RIGHT - IDLE_FACE_LEFT) * scale
    val visibleWidth = ceil(faceWidth * (1f + 2f * EDGE_PEEK_FACE_MARGIN_RATIO)).toInt()
    val faceCenter = (IDLE_FACE_LEFT + IDLE_FACE_RIGHT) / 2f
    val drawnCenter = fitX + (if (leftEdge) reflectArtworkX(faceCenter) else faceCenter) * scale
    val stripCenter = if (leftEdge) bodyWidth - visibleWidth / 2f else visibleWidth / 2f
    return EdgePeekGeometry(visibleWidth, stripCenter - drawnCenter)
}

internal fun isShortOutwardPeekFlick(
    outwardDp: Float, verticalDp: Float, releaseEdgeDistanceDp: Float, elapsedMs: Long
): Boolean =
    outwardDp in 6f..48f &&
        outwardDp >= 2f * kotlin.math.abs(verticalDp) &&
        releaseEdgeDistanceDp in 0f..8f &&
        elapsedMs in 1L..180L &&
        outwardDp * 1000f >= 300f * elapsedMs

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
