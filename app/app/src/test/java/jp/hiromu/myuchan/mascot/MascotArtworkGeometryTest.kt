package jp.hiromu.myuchan.mascot

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class MascotArtworkGeometryTest {
    @Test fun edgePeekFitsWholeFaceAtBothEdgesForEveryPresetAndMaximum() {
        val screenWidth = 1080
        for (density in listOf(1f, 2.625f, 3f)) {
            for (sizeDp in listOf(64, 96, 128, 203)) {
                val width = (sizeDp * density).roundToInt()
                val height = (width * ARTWORK_CANVAS_HEIGHT / ARTWORK_CANVAS_WIDTH).toInt()
                val scale = minOf(width / ARTWORK_CANVAS_WIDTH, height / ARTWORK_CANVAS_HEIGHT)
                val fitX = (width - ARTWORK_CANVAS_WIDTH * scale) / 2f
                for (left in listOf(true, false)) {
                    val peek = edgePeekGeometry(width, height, left)
                    assertTrue(peek.visibleWidth in 1 until width)
                    val x = peek.bodyX(screenWidth, width, left) + peek.artworkOffsetX + fitX
                    val faceLeft = x + (if (left) reflectArtworkX(IDLE_FACE_RIGHT) else IDLE_FACE_LEFT) * scale
                    val faceRight = x + (if (left) reflectArtworkX(IDLE_FACE_LEFT) else IDLE_FACE_RIGHT) * scale
                    val stripLeft = if (left) 0 else screenWidth - peek.visibleWidth
                    val stripRight = if (left) peek.visibleWidth else screenWidth
                    val margin = (faceRight - faceLeft) * 0.06f
                    assertTrue(faceLeft - stripLeft >= margin - 0.001f)
                    assertTrue(stripRight - faceRight >= margin - 0.001f)
                }
            }
        }
    }

    @Test fun shortPeekFlickRequiresFastOutwardMotionEndingAtTheEdge() {
        assertTrue(isShortOutwardPeekFlick(8f, 2f, 1f, 17))
        assertFalse(isShortOutwardPeekFlick(8f, 2f, 1f, 40))
        assertTrue(isShortOutwardPeekFlick(30f, 4f, 2f, 90))
        assertFalse(isShortOutwardPeekFlick(30f, 4f, 2f, 200))
        assertFalse(isShortOutwardPeekFlick(8f, 5f, 1f, 17))
        assertFalse(isShortOutwardPeekFlick(-8f, 2f, 1f, 17))
        assertFalse(isShortOutwardPeekFlick(8f, 2f, 9f, 17))
        assertFalse(isShortOutwardPeekFlick(3f, 0f, 1f, 5))
        assertFalse(isShortOutwardPeekFlick(60f, 0f, 1f, 40))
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
