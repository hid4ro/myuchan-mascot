package jp.hiromu.myuchan.mascot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MascotArtworkGeometryTest {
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
