package jp.hiromu.myuchan.mascot

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * 吹き出しの輪郭（角丸四角＋尾）を一筆のパスで描く Drawable
 * （v3.9.19、subtask 928）。
 *
 * 旧実装は、45°回した四角（ダイヤ）をカードの背後に半分だけ出す
 * 方式で、(1) カードの枠線が尾の付け根を横切る線と、ダイヤ自身の
 * 枠線が両方見えて「三角を貼っただけ」の継ぎ目になっていた、
 * (2) ダイヤの対角（14dp×√2≒19.8dp）が窓の拡張量（7dp）を超え、
 * 先端が約2.9dp 窓端で切れて幅約5.8dp の平らな先端になっていた。
 * 本 Drawable は吹き出し窓（frame）の背景として、カード領域の
 * 角丸四角と尾の三角を1本の閉パスで描き、塗りと枠線をそのパス
 * に対して1回ずつ掛けるため、継ぎ目の線は構造的に出ない。尾は
 * 先端まで尖った三角になる（斜辺の角度は突出量と付け根半幅の比で
 * 決まる。MascotService の定数では、当初は突出＝付け根半幅で45°、
 * v3.9.20（subtask 954）からは突出5dp・付け根半幅7dpで約35.5°）。
 *
 * 座標は窓ローカル（Drawable の bounds がそのまま窓全体）。
 * 尾の向きと中心Xは配置計算（MascotService.positionBubbleTail）
 * が表示のたびに設定する。カード領域は、尾のある側に帯
 * （tailBandPx＝尾の突出量）を見込んで bounds から差し引いた
 * 矩形で、実コンテンツ（カード）の配置と一致させる。
 *
 * v3.9.20 レビュー修正（subtask 977、P2-1）：尾の先端X
 * （tailTipXPx）を付け根中心（tailCenterXPx）から分離した。
 * 付け根は角丸の直線部分に収まる範囲へクランプされるため、
 * 最小サイズ＋画面端の組合せでは付け根中心がアンカーへ届かず、
 * 従来は先端も一緒にずれていた（先生の再計算例では 9.5dp）。
 * 先端は窓の範囲内で独立に置けるようにし、付け根が届かない
 * 場合は尾が斜めになって先端だけがアンカーに合う形にした。
 */
class BubbleOutlineDrawable(
    private val fillColor: Int,
    private val strokeColor: Int,
    private val strokeWidthPx: Float,
    private val cornerRadiusPx: Float,
    private val tailBandPx: Float,
    private val tailBaseHalfPx: Float
) : Drawable() {

    /** 尾の出る辺。BOTTOM＝吹き出しが本体の上（尾は▼）、
     *  TOP＝吹き出しが本体の下（尾は▲）、NONE＝尾なし（角丸四角のみ）。 */
    enum class TailSide { NONE, BOTTOM, TOP }

    var tailSide: TailSide = TailSide.NONE
        set(value) {
            if (field != value) {
                field = value
                invalidateSelf()
            }
        }

    /** 尾の付け根中心X（窓ローカル座標px）。描画時に角丸の
     *  直線部分へ収まる範囲へクランプされる。 */
    var tailCenterXPx: Float = 0f
        set(value) {
            if (field != value) {
                field = value
                invalidateSelf()
            }
        }

    /** 尾の先端X（窓ローカル座標px、subtask 977）。null のときは
     *  付け根中心と同じ位置（左右対称の尾）。付け根中心と違い
     *  角丸の制約を受けず、窓の描画範囲内でのみクランプされる
     *  ため、付け根がアンカーへ届かない配置でも先端だけを
     *  アンカーへ合わせられる。 */
    var tailTipXPx: Float? = null
        set(value) {
            if (field != value) {
                field = value
                invalidateSelf()
            }
        }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = strokeColor
        strokeWidth = strokeWidthPx
        // 尾の先端を尖らせる（90°の頂点のマイター比は約1.41で
        // 既定の上限4に収まる）
        strokeJoin = Paint.Join.MITER
    }
    private val path = Path()
    private val arcRect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        buildPath(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)
    }

    private fun buildPath(l: Float, t: Float, r: Float, b: Float) {
        // 枠線はパスの中央に乗るため、半分だけ内側へ寄せて枠線の
        // 全幅が窓内に収まるようにする（先端のマイターの突き出しは
        // 最大で約0.2dp、サブピクセル級のため許容する）
        val inset = strokeWidthPx / 2f
        val left = l + inset
        val right = r - inset
        val topEdge = t + inset
        val bottomEdge = b - inset
        val band = if (tailSide == TailSide.NONE) 0f else tailBandPx
        val cardTop = if (tailSide == TailSide.TOP) topEdge + band else topEdge
        val cardBottom = if (tailSide == TailSide.BOTTOM) bottomEdge - band else bottomEdge
        val rad = cornerRadiusPx
            .coerceAtMost(minOf(right - left, cardBottom - cardTop) / 2f)
            .coerceAtLeast(0f)
        // 尾の付け根が角丸の直線部分に収まる範囲へ寄せる（窓が
        // 極端に狭く範囲が作れない場合は中央に置く）
        val lo = left + rad + tailBaseHalfPx
        val hi = right - rad - tailBaseHalfPx
        val cx = if (lo <= hi) tailCenterXPx.coerceIn(lo, hi) else (left + right) / 2f
        // 先端は付け根中心から独立（subtask 977）。窓の描画範囲
        // 内でのみ寄せるため、付け根がアンカーへ届かない場合も
        // 先端はアンカーに合う（尾は斜めになる）
        val tipX = (tailTipXPx ?: cx).coerceIn(left, right)

        path.reset()
        // 上辺（左→右）。TOP の尾はここで上へ折れる
        path.moveTo(left + rad, cardTop)
        if (tailSide == TailSide.TOP) {
            path.lineTo(cx - tailBaseHalfPx, cardTop)
            path.lineTo(tipX, topEdge)
            path.lineTo(cx + tailBaseHalfPx, cardTop)
        }
        path.lineTo(right - rad, cardTop)
        arcRect.set(right - 2 * rad, cardTop, right, cardTop + 2 * rad)
        path.arcTo(arcRect, -90f, 90f)
        // 右辺
        path.lineTo(right, cardBottom - rad)
        arcRect.set(right - 2 * rad, cardBottom - 2 * rad, right, cardBottom)
        path.arcTo(arcRect, 0f, 90f)
        // 下辺（右→左）。BOTTOM の尾はここで下へ折れる
        if (tailSide == TailSide.BOTTOM) {
            path.lineTo(cx + tailBaseHalfPx, cardBottom)
            path.lineTo(tipX, bottomEdge)
            path.lineTo(cx - tailBaseHalfPx, cardBottom)
        }
        path.lineTo(left + rad, cardBottom)
        arcRect.set(left, cardBottom - 2 * rad, left + 2 * rad, cardBottom)
        path.arcTo(arcRect, 90f, 90f)
        // 左辺
        path.lineTo(left, cardTop + rad)
        arcRect.set(left, cardTop, left + 2 * rad, cardTop + 2 * rad)
        path.arcTo(arcRect, 180f, 90f)
        path.close()
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
