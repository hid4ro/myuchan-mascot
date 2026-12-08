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

internal const val EDGE_PEEK_FLICK_MIN_DP_PER_SEC = 450f

internal enum class EdgePeekFlickFailure(val label: String) {
    START_NOT_SETTLED("開始時に隅に静止していない"),
    CORNER_CHANGED("開始した隅から離れた"),
    OUTWARD_DISTANCE("外向きの移動が4dp未満"),
    DISPLACEMENT_AXIS("縦に動きすぎた"),
    OUTWARD_SPEED("外向きの速さが450dp/s未満"),
    VELOCITY_AXIS("離すときの縦方向の速さが大きい"),
    TOUCH_DURATION("指を置いた時間が400msを超えた")
}

internal fun shortOutwardPeekFlickFailure(
    startedAtSettledCorner: Boolean,
    nearestCornerUnchanged: Boolean,
    outwardDp: Float,
    verticalDp: Float,
    outwardDpPerSec: Float,
    verticalDpPerSec: Float,
    elapsedMs: Long
): EdgePeekFlickFailure? = when {
    !startedAtSettledCorner -> EdgePeekFlickFailure.START_NOT_SETTLED
    !nearestCornerUnchanged -> EdgePeekFlickFailure.CORNER_CHANGED
    outwardDp < 4f -> EdgePeekFlickFailure.OUTWARD_DISTANCE
    outwardDp < 2f * kotlin.math.abs(verticalDp) -> EdgePeekFlickFailure.DISPLACEMENT_AXIS
    outwardDpPerSec < EDGE_PEEK_FLICK_MIN_DP_PER_SEC -> EdgePeekFlickFailure.OUTWARD_SPEED
    outwardDpPerSec < 2f * kotlin.math.abs(verticalDpPerSec) -> EdgePeekFlickFailure.VELOCITY_AXIS
    elapsedMs > 400L -> EdgePeekFlickFailure.TOUCH_DURATION
    else -> null
}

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
