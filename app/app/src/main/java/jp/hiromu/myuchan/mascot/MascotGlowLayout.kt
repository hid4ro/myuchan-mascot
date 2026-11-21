package jp.hiromu.myuchan.mascot

import android.annotation.TargetApi
import android.content.Context
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.widget.FrameLayout

/** 本体の合成結果からグローを生成する。位置・入力判定は親の本体窓が管理する。 */
internal class MascotGlowLayout(context: Context) : FrameLayout(context) {
    private val marker = Paint(Paint.ANTI_ALIAS_FLAG)
    private val renderer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Renderer() else null
    private var tint = 0
    private var radius = 0f
    private var strength = 0

    init {
        clipChildren = false
    }

    fun setGlow(tint: Int, radius: Float, strength: Int) {
        if (this.tint == tint && this.radius == radius && this.strength == strength) return
        this.tint = tint
        this.radius = radius
        this.strength = strength
        updateGlow()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateGlow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateGlow()
    }

    private fun updateGlow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isHardwareAccelerated) {
            renderer?.applyTo(this, tint, radius, strength)
        } else {
            invalidate()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (strength <= 0 || (renderer != null && canvas.isHardwareAccelerated)) return
        // RenderEffect が使えない環境でも、同じ色と明滅で状態を伝える。
        val size = minOf(width, height) * 0.036f
        marker.color = tint
        marker.alpha = strength
        canvas.drawCircle(width - size * 2f, size * 2f, size, marker)
    }

    @TargetApi(Build.VERSION_CODES.S)
    private class Renderer {
        private var width = 0
        private var height = 0
        private var tint = 0
        private var radius = 0f
        private var lastLevel = 0
        private val source = RenderEffect.createOffsetEffect(0f, 0f)
        private lateinit var blur: RenderEffect
        private lateinit var feather: RenderEffect
        // 保持するのは現在の色・サイズ用のフィルター。素材や画像は保持しない。
        private val levels = arrayOfNulls<RenderEffect>(33)

        fun applyTo(view: View, color: Int, radiusPx: Float, alpha: Int) {
            val level = ((alpha + 4) / 8).coerceIn(0, levels.lastIndex)
            if (level == 0 || view.width <= 0 || view.height <= 0) {
                if (lastLevel != 0) view.setRenderEffect(null)
                lastLevel = 0
                return
            }
            if (width != view.width || height != view.height || tint != color || radius != radiusPx) {
                width = view.width
                height = view.height
                tint = color
                radius = radiusPx
                blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL)
                // 本体窓の外へ描画を広げるとタッチ範囲も広がるため、
                // 内側だけでハローを徐々に透明にし、窓端の直線的な切れ目を避ける。
                feather = RenderEffect.createShaderEffect(
                    ComposeShader(edgeGradient(width, true), edgeGradient(height, false), BlendMode.DST_IN)
                )
                levels.fill(null)
                lastLevel = 0
            }
            if (lastLevel == level) return
            val effect = levels[level] ?: buildEffect((level * 8).coerceAtMost(255)).also {
                levels[level] = it
            }
            view.setRenderEffect(effect)
            lastLevel = level
        }

        private fun edgeGradient(length: Int, horizontal: Boolean): LinearGradient {
            val edge = (radius / length).coerceAtMost(0.25f)
            return LinearGradient(
                0f, 0f, if (horizontal) length.toFloat() else 0f,
                if (horizontal) 0f else length.toFloat(),
                intArrayOf(Color.TRANSPARENT, Color.WHITE, Color.WHITE, Color.TRANSPARENT),
                floatArrayOf(0f, edge, 1f - edge, 1f), Shader.TileMode.CLAMP
            )
        }

        private fun buildEffect(alpha: Int): RenderEffect {
            val color = (tint and 0x00FFFFFF) or (alpha shl 24)
            val halo = RenderEffect.createColorFilterEffect(BlendModeColorFilter(color, BlendMode.SRC_IN), blur)
            val masked = RenderEffect.createBlendModeEffect(halo, feather, BlendMode.DST_IN)
            return RenderEffect.createBlendModeEffect(masked, source, BlendMode.SRC_OVER)
        }
    }
}
