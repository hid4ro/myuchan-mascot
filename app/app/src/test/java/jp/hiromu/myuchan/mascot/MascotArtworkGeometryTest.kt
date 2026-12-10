package jp.hiromu.myuchan.mascot

import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class MascotArtworkGeometryTest {
    @Test fun edgePeekShowsOnlyTheInnerSideOfTheFaceAtBothEdges() {
        val screenWidth = 1080
        val faceArt = IDLE_FACE_RIGHT - IDLE_FACE_LEFT
        for (density in listOf(1f, 2.222f, 2.625f, 3f)) {
            for (sizeDp in listOf(64, 96, 128, 180)) {
                val width = (sizeDp * density).roundToInt()
                val height = (width * ARTWORK_CANVAS_HEIGHT / ARTWORK_CANVAS_WIDTH).toInt()
                val scale = minOf(width / ARTWORK_CANVAS_WIDTH, height / ARTWORK_CANVAS_HEIGHT)
                val fitX = (width - ARTWORK_CANVAS_WIDTH * scale) / 2f
                for (left in listOf(true, false)) {
                    val peek = edgePeekGeometry(width, height, left)
                    assertTrue(peek.visibleWidth in 1 until width / 2)
                    val x = peek.bodyX(screenWidth) + peek.artworkOffsetX + fitX
                    fun drawn(artX: Float) = x + (if (left) reflectArtworkX(artX) else artX) * scale
                    val stripLeft = if (left) 0f else (screenWidth - peek.visibleWidth).toFloat()
                    val stripRight = if (left) peek.visibleWidth.toFloat() else screenWidth.toFloat()
                    val innerFaceEdge = drawn(IDLE_FACE_LEFT)
                    val faceMiddle = drawn(IDLE_FACE_LEFT + faceArt / 2f)
                    // 顔の内側の端は帯の中に少し余白を持って入り、顔の外側は画面の外へ出る
                    assertTrue(innerFaceEdge > stripLeft && innerFaceEdge < stripRight)
                    assertTrue(faceMiddle > stripLeft && faceMiddle < stripRight)
                    val outerFaceEdge = drawn(IDLE_FACE_RIGHT)
                    assertTrue(outerFaceEdge < 0f || outerFaceEdge > screenWidth)
                    assertTrue(if (left) innerFaceEdge > faceMiddle else innerFaceEdge < faceMiddle)
                }
            }
        }
    }

    @Test fun edgePeekCoversReachingArtworkAndKeepsTheTouchStrip() {
        val screenWidth = 1080
        // anim_work_main, anim_cat_delivery, anim_cat_trivia, anim_work_tailgaze
        val motionLeftEdges = listOf(0.0013f, 0.0026f, 0.0397f, 0.05f)
        val motionLeft = motionLeftEdges.min()
        for (width in listOf(31, 64, 179, 180, 472, 540)) {
            val height = (width * ARTWORK_CANVAS_HEIGHT / ARTWORK_CANVAS_WIDTH).toInt()
            val glow = kotlin.math.ceil(width * 12.0 / 180.0).toInt()
            val scale = height / ARTWORK_CANVAS_HEIGHT
            val fitX = (width - ARTWORK_CANVAS_WIDTH * scale) / 2f
            val left = edgePeekGeometry(width, height, true)
            val right = edgePeekGeometry(width, height, false)
            val overhang = right.innerOverhang(motionLeft)
            assertTrue(overhang > 0)
            assertEquals(overhang, left.innerOverhang(motionLeft))
            assertEquals(0, right.innerOverhang(0.25f))
            assertEquals(0, left.innerOverhang(0.25f))
            for ((leftEdge, peek) in listOf(true to left, false to right)) {
                val bodyX = peek.bodyX(screenWidth)
                assertEquals(if (leftEdge) 0 else screenWidth, bodyX + peek.screenCutX)
                val hitLeft = bodyX + peek.touchBandLeft(glow)
                val hitWidth = peek.visibleWidth + glow
                assertEquals(if (leftEdge) 0 else screenWidth - hitWidth, hitLeft)
                val drawingInner = bodyX + if (leftEdge) width + overhang + glow else -overhang - glow
                for (normalized in motionLeftEdges) {
                    val artX = normalized * ARTWORK_CANVAS_WIDTH
                    val drawn = bodyX + peek.artworkOffsetX + fitX +
                        (if (leftEdge) reflectArtworkX(artX) else artX) * scale
                    assertTrue(if (leftEdge) drawingInner >= drawn + glow else drawingInner <= drawn - glow)
                    if (normalized == motionLeft) {
                        val covered = if (leftEdge) drawingInner - drawn else drawn - drawingInner
                        assertTrue(covered < glow + 1.001f)
                    }
                }
                assertTrue(if (leftEdge) drawingInner > hitLeft + hitWidth else drawingInner < hitLeft)
            }
        }
    }

    @Test fun fastFlickCanEndThirtyDpFromTheEdge() {
        val downDistanceDp = 37f
        val upDistanceDp = 30f
        assertNull(shortOutwardPeekFlickFailure(
            true, true, downDistanceDp - upDistanceDp, 1f, 520f, 30f, 220L
        ))
    }

    @Test fun shortPeekRejectsTapSlowDragDiagonalAndInwardMotion() {
        assertEquals(EdgePeekFlickFailure.OUTWARD_DISTANCE,
            shortOutwardPeekFlickFailure(true, true, 0f, 0f, 0f, 0f, 40L))
        assertEquals(EdgePeekFlickFailure.OUTWARD_SPEED,
            shortOutwardPeekFlickFailure(true, true, 23f, 3f, 410f, 0f, 140L))
        assertEquals(EdgePeekFlickFailure.DISPLACEMENT_AXIS,
            shortOutwardPeekFlickFailure(true, true, 8f, 9f, 600f, 50f, 40L))
        assertEquals(EdgePeekFlickFailure.OUTWARD_DISTANCE,
            shortOutwardPeekFlickFailure(true, true, -8f, 1f, -600f, 0f, 40L))
        assertEquals(EdgePeekFlickFailure.OUTWARD_SPEED,
            shortOutwardPeekFlickFailure(true, true, 8f, 1f, -600f, 0f, 40L))
        assertEquals(EdgePeekFlickFailure.VELOCITY_AXIS,
            shortOutwardPeekFlickFailure(true, true, 8f, 1f, 600f, -650f, 40L))
    }

    @Test fun longSlowDragToEdgeDoesNotHide() {
        assertEquals(EdgePeekFlickFailure.OUTWARD_SPEED,
            shortOutwardPeekFlickFailure(true, true, 70f, 0f, 110f, 0f, 650L))
        assertEquals(EdgePeekFlickFailure.TOUCH_DURATION,
            shortOutwardPeekFlickFailure(true, true, 70f, 0f, 500f, 0f, 501L))
    }

    @Test fun shortPeekRequiresASettledStartAndTheSameNearestCorner() {
        assertEquals(EdgePeekFlickFailure.START_NOT_SETTLED,
            shortOutwardPeekFlickFailure(false, false, 0f, 0f, 0f, 0f, 0L))
        assertEquals(EdgePeekFlickFailure.CORNER_CHANGED,
            shortOutwardPeekFlickFailure(true, false, 8f, 0f, 500f, 0f, 50L))
        assertNull(shortOutwardPeekFlickFailure(true, true, 4f, -2f, 450f, -225f, 400L))
        // v3.9.72: 斜め45度までの払い（豆粒で親指が弧を描く）も隠す
        assertNull(shortOutwardPeekFlickFailure(true, true, 20f, 18f, 700f, -650f, 480L))
    }

    @Test fun expandedCanvasKeepsNormalArtworkAtBothBottomCorners() {
        val scale = 0.37f
        val fitX = 0.38f
        val fitY = 0.16f
        val bottom = 1813
        for (frameLeft in listOf(12, 780)) {
            for (mirrored in listOf(false, true)) {
                val left = if (mirrored) reflectArtworkX(820.3f) else -2.5f
                val right = if (mirrored) reflectArtworkX(-2.5f) else 820.3f
                val dx = if (frameLeft == 12) -16.3f else 16.3f
                val horizontal = releaseAxis(frameLeft, fitX, dx, scale, left, right, 20, 0, 1080)
                val vertical = releaseAxis(1520, fitY, 28.7f, scale, -397.7f, 785f, 20, 0, bottom)
                assertTrue(horizontal.origin >= 0 && horizontal.origin + horizontal.size <= 1080)
                assertEquals(bottom, vertical.origin + vertical.size)

                // The outgoing normal artwork and its auxiliary bounds map identically.
                for (x in listOf(240f, 400f, 620f)) {
                    val drawnX = if (mirrored) reflectArtworkX(x) else x
                    assertEquals(
                        frameLeft + fitX + dx + drawnX * scale,
                        horizontal.origin + horizontal.canvas + dx + drawnX * scale,
                        0.001f
                    )
                }
                assertEquals(
                    1520 + fitY + 28.7f + 699f * scale,
                    vertical.origin + vertical.canvas + 28.7f + 699f * scale,
                    0.001f
                )
            }
        }
    }
}
