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
        updateGlow(forceInvalidate = true)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateGlow(forceInvalidate = true)
    }

    private fun updateGlow(forceInvalidate: Boolean = false) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isHardwareAccelerated) {
            // v3.9.44 (subtask 2024、案3): サイズ変更のフレーム境界で
            // RenderEffect の張り直しと窓リサイズが競合しにくいよう、
            // HW 経路でも明示的に再描画を促す（従来は非 HW 経路だけ）。
            // v3.9.45: AI Studio レビュー（2026-11-30）の指摘を受け、
            // invalidate は実際に合成が変化した時（と、接続・サイズ
            // 変更の強制時）だけに絞る。脈打ちで strength が変わっても
            // 段階レベルが同じなら合成結果は同一で、再描画は不要。
            // なお effect 自体は Renderer 側で段階ごとにキャッシュ
            // されており、毎フレーム再生成されることは元々ない。
            val changed = renderer?.applyTo(this, tint, radius, strength) ?: false
            if (changed || forceInvalidate) invalidate()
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

        /** 合成を実際に変えたら true（v3.9.45: 呼び出し側の
         *  invalidate 要否の判定に使う）。 */
        fun applyTo(view: View, color: Int, radiusPx: Float, alpha: Int): Boolean {
            val level = ((alpha + 4) / 8).coerceIn(0, levels.lastIndex)
            if (level == 0 || view.width <= 0 || view.height <= 0) {
                val changed = lastLevel != 0
                if (changed) view.setRenderEffect(null)
                lastLevel = 0
                return changed
            }
            var changed = false
            // v3.9.26 (subtask 1222、レビューP3): ぼかしと窓端マスクは
            // 寸法・半径だけに依存するので、その時だけ作り直す。色の
            // 変更は段キャッシュ（levels）の破棄だけに留める（旧実装
            // は色が変わるたびにぼかし・マスクまで再生成しており、
            // フェード中は色が変わるフレームごとに再生成が走って
            // いた。段キャッシュは色を埋め込むため色変更で破棄する）。
            if (width != view.width || height != view.height || radius != radiusPx) {
                width = view.width
                height = view.height
                radius = radiusPx
                blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL)
                // 本体窓の外へ描画を広げるとタッチ範囲も広がるため、
                // 内側だけでハローを徐々に透明にし、窓端の直線的な切れ目を避ける。
                feather = RenderEffect.createShaderEffect(
                    ComposeShader(edgeGradient(width, true), edgeGradient(height, false), BlendMode.DST_IN)
                )
                levels.fill(null)
                lastLevel = 0
                changed = true
            }
            if (tint != color) {
                tint = color
                levels.fill(null)
                lastLevel = 0
                changed = true
            }
            if (lastLevel == level) return changed
            val effect = levels[level] ?: buildEffect((level * 8).coerceAtMost(255)).also {
                levels[level] = it
            }
            view.setRenderEffect(effect)
            lastLevel = level
            return true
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
            // v3.9.23 (subtask 1192): ハローを SRC_OVER で3回重ね、
            // 密度を上げる。ぼかしたシルエットの alpha は輪郭の外側
            // ほど薄く、色フィルターの alpha との積でさらに減るため、
            // 1回だけでは実機で淡く、色すら判別できなかった。重ねると
            // 各画素の実効 alpha は 1-(1-a)^3 になり（a=0.5 で 0.875、
            // a=0.3 でも 0.657）、輪郭際の密度が大きく上がる。本体は
            // 最後に SRC_OVER で上に描くので、キャラの輪郭自体は
            // 潰れずに残る。
            val dense1 = RenderEffect.createBlendModeEffect(halo, halo, BlendMode.SRC_OVER)
            val dense = RenderEffect.createBlendModeEffect(dense1, halo, BlendMode.SRC_OVER)
            // v3.9.44 (subtask 2024、案1B): 窓端フェード（feather）の
            // 適用を外した切り分け版。リリース終了時に glowView が
            // 通常サイズへ急縮小すると、feather の 12dp 減衰帯が
            // ハローへ一気に食い込み、グローの外輪だけが内側へ縮んで
            // 「ビクッ」と見えるのが最有力原因（AI Studio 診断
            // 2026-11-30）。feather なしで実機確認し、主犯かどうかを
            // 断定する。feather の生成（applyTo 側）は残してあり、
            // 戻す場合は次の1行を有効化して masked を使う形に戻す:
            // val masked = RenderEffect.createBlendModeEffect(dense, feather, BlendMode.DST_IN)
            return RenderEffect.createBlendModeEffect(dense, source, BlendMode.SRC_OVER)
        }
    }
}
