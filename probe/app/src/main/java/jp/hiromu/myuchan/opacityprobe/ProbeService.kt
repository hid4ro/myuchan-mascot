package jp.hiromu.myuchan.opacityprobe

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.PixelFormat
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * OpacityProbe 本体。マスコット本体アプリ（jp.hiromu.myuchan.mascot）の
 * 表示ウィンドウと同条件のオーバーレイに、比較用セルを4段表示する診断専用サービス。
 *
 * セル:
 *   ①赤ベタ          不透明な赤の ColorDrawable
 *   ②静止画PNG       待機素材フレーム0の静止 PNG
 *   ③アニメ現行      デルタ最適化版 WebP（部分矩形＋dispose混在）を AnimatedImageDrawable 再生
 *   ④アニメ全フレーム 全フレーム版 WebP（フルキャンバス＋上書き＋disposeなし）を同上
 *
 * 本体との意図的な差異: ドラッグ移動が必要なため FLAG_NOT_TOUCHABLE は付けない。
 * それ以外（TYPE_APPLICATION_OVERLAY / PixelFormat.TRANSLUCENT / LayoutParams.alpha=1f /
 * FLAG_NOT_FOCUSABLE / FLAG_LAYOUT_IN_SCREEN）は本体の表示ウィンドウに合わせている。
 */
class ProbeService : Service() {

    companion object {
        const val ACTION_STOP = "jp.hiromu.myuchan.opacityprobe.STOP"
        private const val CHANNEL_ID = "opacity_probe"
        private const val NOTIF_ID = 2001

        @Volatile
        var isRunning = false
            private set
    }

    private var windowManager: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private val animatedDrawables = mutableListOf<AnimatedImageDrawable>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        startForegroundWithNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (rootView == null) {
            showOverlay()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        hideOverlay()
        isRunning = false
        super.onDestroy()
    }

    // ---- 通知 ---------------------------------------------------------------

    private fun startForegroundWithNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "OpacityProbe", NotificationManager.IMPORTANCE_LOW)
        )
        val stopIntent = Intent(this, ProbeService::class.java).apply { action = ACTION_STOP }
        val stopPending = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.mascot_still_probe)
            .setContentTitle("OpacityProbe 表示中")
            .setContentText("タップで停止します")
            .setContentIntent(stopPending)
            .addAction(0, "停止", stopPending)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    // ---- オーバーレイ ---------------------------------------------------------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun showOverlay() {
        val wm = getSystemService(WindowManager::class.java)
        windowManager = wm

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        root.addView(makeCell("①赤ベタ") {
            View(this).apply {
                background = ColorDrawable(Color.RED).apply { alpha = 255 }
            }
        })
        root.addView(makeCell("②静止画PNG") {
            ImageView(this).apply {
                setImageResource(R.drawable.mascot_still_probe)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
        })
        root.addView(makeCell("③アニメ現行") {
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                val d = decodeAnimated(R.drawable.mascot_idle)
                if (d != null) setImageDrawable(d) else setImageResource(R.drawable.mascot_idle)
            }
        })
        root.addView(makeCell("④アニメ全フレーム") {
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                val d = decodeAnimated(R.drawable.mascot_idle_fullframe)
                if (d != null) setImageDrawable(d) else setImageResource(R.drawable.mascot_idle_fullframe)
            }
        })

        val params = WindowManager.LayoutParams(
            dp(300),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        params.alpha = 1f
        params.gravity = Gravity.TOP or Gravity.START
        params.x = dp(12)
        params.y = dp(96)
        overlayParams = params

        attachDrag(root, params)
        wm.addView(root, params)
        rootView = root
    }

    /** ラベル（約20dp）＋内容（約90dp）で高さ約110dpのセルを作る。セル間には小さな隙間。 */
    private fun makeCell(label: String, contentFactory: () -> View): LinearLayout {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val labelView = TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(170, 0, 0, 0))
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }
        cell.addView(
            labelView,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(20))
        )
        val content = contentFactory()
        cell.addView(
            content,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(90))
        )
        cell.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) }
        return cell
    }

    private fun attachDrag(root: View, params: WindowManager.LayoutParams) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        root.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - downRawX).toInt()
                    params.y = startY + (event.rawY - downRawY).toInt()
                    if (rootView != null) {
                        windowManager?.updateViewLayout(v, params)
                    }
                    true
                }
                else -> false
            }
        }
    }

    /** 本体と同じ方式：ImageDecoder で AnimatedImageDrawable として読み込み、無限ループ再生する。 */
    private fun decodeAnimated(resId: Int): Drawable? {
        if (Build.VERSION.SDK_INT < 28) return null
        return try {
            val source = ImageDecoder.createSource(resources, resId)
            val drawable = ImageDecoder.decodeDrawable(source)
            if (drawable is AnimatedImageDrawable) {
                drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                drawable.start()
                animatedDrawables.add(drawable)
            }
            drawable
        } catch (e: Exception) {
            null
        }
    }

    private fun hideOverlay() {
        animatedDrawables.forEach { runCatching { it.stop() } }
        animatedDrawables.clear()
        val root = rootView
        if (root != null) {
            runCatching { windowManager?.removeView(root) }
        }
        rootView = null
        overlayParams = null
    }
}
