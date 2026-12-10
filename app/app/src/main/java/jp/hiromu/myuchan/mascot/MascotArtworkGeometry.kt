package jp.hiromu.myuchan.mascot

import kotlin.math.ceil
import kotlin.math.roundToInt

internal const val ARTWORK_CANVAS_WIDTH = 780f
internal const val ARTWORK_CANVAS_HEIGHT = 779f

internal fun reflectArtworkX(x: Float): Float = ARTWORK_CANVAS_WIDTH - x

// Horizontal face envelope of anim_idle_main on the 780 x 779 canvas.
internal const val IDLE_FACE_LEFT = 185f
internal const val IDLE_FACE_RIGHT = 575f
// v3.9.71: 端に隠れたときは顔の内側（画面の中央寄り）だけを見せる。
// 顔の幅に対する割合で、顔の内側の端より少し外から、顔の 55% までを見せる。
// 残り（顔の外側半分と胴体の大半）は画面の外へ出す。
internal const val EDGE_PEEK_SHOW_BEFORE_FACE = 0.08f
internal const val EDGE_PEEK_SHOW_FACE_RATIO = 0.55f

internal data class EdgePeekGeometry(
    val visibleWidth: Int,
    val artworkOffsetX: Float,
    private val artworkScale: Float,
    private val shownCenter: Float,
    private val bodyWidth: Int,
    private val leftEdge: Boolean
) {
    val screenCutX: Int get() = if (leftEdge) bodyWidth - visibleWidth else visibleWidth

    fun bodyX(screenWidth: Int): Int =
        if (leftEdge) visibleWidth - bodyWidth else screenWidth - visibleWidth

    fun touchBandLeft(glowMargin: Int): Int = if (leftEdge) screenCutX else -glowMargin

    // Each edge shows the same side of the unmirrored artwork.
    fun innerOverhang(motionLeft: Float): Int =
        ceil((shownCenter - motionLeft * ARTWORK_CANVAS_WIDTH) * artworkScale - visibleWidth / 2f)
            .toInt().coerceAtLeast(0)
}

internal fun edgePeekGeometry(bodyWidth: Int, bodyHeight: Int, leftEdge: Boolean): EdgePeekGeometry {
    val scale = minOf(bodyWidth / ARTWORK_CANVAS_WIDTH, bodyHeight / ARTWORK_CANVAS_HEIGHT)
    val fitX = (bodyWidth - ARTWORK_CANVAS_WIDTH * scale) / 2f
    val faceArtWidth = IDLE_FACE_RIGHT - IDLE_FACE_LEFT
    // 元の向きの素材での見せる範囲（左端では反転して描くので、同じ範囲が内側に来る）
    val shownLeft = IDLE_FACE_LEFT - faceArtWidth * EDGE_PEEK_SHOW_BEFORE_FACE
    val shownRight = IDLE_FACE_LEFT + faceArtWidth * EDGE_PEEK_SHOW_FACE_RATIO
    val visibleWidth = ceil((shownRight - shownLeft) * scale).toInt().coerceAtLeast(1)
    val shownCenter = (shownLeft + shownRight) / 2f
    val drawnCenter = fitX + (if (leftEdge) reflectArtworkX(shownCenter) else shownCenter) * scale
    val stripCenter = if (leftEdge) bodyWidth - visibleWidth / 2f else visibleWidth / 2f
    return EdgePeekGeometry(visibleWidth, stripCenter - drawnCenter, scale, shownCenter, bodyWidth, leftEdge)
}

internal const val EDGE_PEEK_FLICK_MIN_DP_PER_SEC = 450f

internal enum class EdgePeekFlickFailure(val label: String) {
    START_NOT_SETTLED("開始時に隅に静止していない"),
    CORNER_CHANGED("開始した隅から離れた"),
    OUTWARD_DISTANCE("外向きの移動が4dp未満"),
    DISPLACEMENT_AXIS("縦に動きすぎた"),
    OUTWARD_SPEED("外向きの速さが450dp/s未満"),
    VELOCITY_AXIS("離すときの縦方向の速さが大きい"),
    TOUCH_DURATION("指を置いた時間が500msを超えた")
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
    outwardDp < kotlin.math.abs(verticalDp) -> EdgePeekFlickFailure.DISPLACEMENT_AXIS
    outwardDpPerSec < EDGE_PEEK_FLICK_MIN_DP_PER_SEC -> EdgePeekFlickFailure.OUTWARD_SPEED
    outwardDpPerSec < kotlin.math.abs(verticalDpPerSec) -> EdgePeekFlickFailure.VELOCITY_AXIS
    elapsedMs > 500L -> EdgePeekFlickFailure.TOUCH_DURATION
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
