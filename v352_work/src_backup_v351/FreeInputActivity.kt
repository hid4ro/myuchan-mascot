package jp.hiromu.myuchan.mascot

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * v3.5.1: 定型文パネルの自由入力専用画面。
 *
 * v3.5 ではパネル窓（オーバーレイ）内に EditText を直接置いていたが、
 * 実機（Pixel 10a / Android 17）では入力欄が見えずキーボードも出なかった。
 * オーバーレイ窓の IME は端末・OS バージョン依存で不安定なため、入力は
 * 通常の Activity 画面（ダイアログテーマ）へ分離した。ここは通常の
 * アクティビティウィンドウなので、キーボードは確実に表示される。
 *
 * 送信された文面は MascotService.sendQuickMessage 経由でサービスへ渡り、
 * 候補選択と同一の経路（onQuickMessageSelected）で処理される
 * （自動送信トグルの設定に従う。パネルもその処理で閉じられる）。
 * キャンセルした場合はパネルがそのまま残る。
 */
class FreeInputActivity : Activity() {

    private lateinit var input: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 開いた時点でキーボードを出す（通常のアクティビティなので確実）
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(16).toFloat()
            }
        }
        root.addView(TextView(this).apply {
            text = "自由入力"
            setTextColor(0xFF222222.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "候補にない文面を入力して送れます。送信の扱いは定型文パネルと同じです" +
                "（自動送信が有効なら、そのまま対象アプリへ送信されます）。"
            setTextColor(0xFF666666.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) })

        input = EditText(this).apply {
            hint = "送りたい文面"
            setTextColor(0xFF222222.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEND
            background = GradientDrawable().apply {
                setColor(0xFFF5F5F7.toInt())
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), 0xFFD9D9DE.toInt())
            }
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    submit()
                    true
                } else {
                    false
                }
            }
        }
        root.addView(
            input,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        )

        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        buttonRow.addView(Button(this).apply {
            text = "キャンセル"
            setOnClickListener { finish() }
        })
        buttonRow.addView(Button(this).apply {
            text = "送る"
            setOnClickListener { submit() }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = dp(8) })
        root.addView(
            buttonRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        )

        setContentView(root)

        // フォーカスを当ててキーボードを明示的に表示する
        input.requestFocus()
        input.postDelayed({
            try {
                getSystemService(InputMethodManager::class.java)
                    ?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            } catch (_: Exception) {
            }
        }, 150L)
    }

    private fun submit() {
        val text = input.text.toString().trim()
        if (text.isBlank()) {
            Toast.makeText(this, "文面が空だよ", Toast.LENGTH_SHORT).show()
            return
        }
        if (!MascotService.isRunning) {
            Toast.makeText(this, "常駐が動いていないよ", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        MascotService.sendQuickMessage(this, text)
        finish()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
