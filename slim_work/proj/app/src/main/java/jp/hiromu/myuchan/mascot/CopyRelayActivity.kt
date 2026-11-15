package jp.hiromu.myuchan.mascot

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/**
 * 定型メッセージ送信のための中継 Activity（v2.2 新設）。
 *
 * 背景: Muse アプリには外部からメッセージを直接送り込む窓口（インテント等）が無い。
 * そのため採用方式は「クリップボードへコピー → 対象アプリを開く → ユーザーが貼って送信」。
 *
 * Android 10 以降、フォーカスを持たないアプリ（オーバーレイのサービス等）からの
 * クリップボード書き込みは無視されることがあるため、この透明 Activity が
 * フォーカスを得たタイミングでコピーを実行し、そのまま対象アプリを開いて終了する。
 * フォーカスが来ない環境向けに、短いフォールバックタイマーでも実行する（二重実行は防止）。
 * 画面は完全な透明テーマで、ユーザーにはトースト案内だけが見える。
 */
class CopyRelayActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var done = false
    private val fallback = Runnable { copyAndOpen() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getStringExtra(EXTRA_TEXT).isNullOrBlank()) {
            finish()
            return
        }
        // 主経路は onWindowFocusChanged。フォーカスが来なければフォールバックで実行する。
        handler.postDelayed(fallback, FOCUS_FALLBACK_MS)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !done) {
            handler.removeCallbacks(fallback)
            copyAndOpen()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(fallback)
        super.onDestroy()
    }

    private fun copyAndOpen() {
        if (done) return
        val text = intent?.getStringExtra(EXTRA_TEXT)?.takeIf { it.isNotBlank() } ?: run {
            finish()
            return
        }
        done = true

        var copied = false
        try {
            val clipboard = getSystemService(ClipboardManager::class.java)
            if (clipboard != null) {
                clipboard.setPrimaryClip(
                    ClipData.newPlainText("みゅーちゃん定型メッセージ", text)
                )
                copied = true
            }
        } catch (_: Exception) {
        }

        // 対象アプリ（Muse）を開く
        var opened = false
        val pkg = Prefs.targetPackage(this)
        if (pkg != null) {
            try {
                val launch = packageManager.getLaunchIntentForPackage(pkg)
                if (launch != null) {
                    launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launch)
                    opened = true
                }
            } catch (_: Exception) {
            }
        }

        val message = when {
            copied && opened -> "「$text」をコピーしたよ。貼って送ってね"
            copied -> "「$text」をコピーしたよ"
            else -> "コピーできませんでした"
        }
        Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        finish()
    }

    companion object {
        const val EXTRA_TEXT = "extra_quick_text"
        private const val FOCUS_FALLBACK_MS = 900L
    }
}
