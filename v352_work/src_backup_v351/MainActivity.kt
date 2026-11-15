package jp.hiromu.myuchan.mascot

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.AppOpsManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var targetText: TextView
    private lateinit var sizeText: TextView
    private lateinit var toggleButton: Button
    private lateinit var visibilityButton: Button
    private lateinit var resetPosButton: Button
    private lateinit var cornerButton: Button
    private lateinit var sizeSeek: SeekBar
    private lateinit var quickListContainer: LinearLayout

    // --- v2.4: 新機能のトグルとユーザー補助の状態表示 ---
    // v2.4.2: ステータスチップ廃止に伴い chipSwitch は削除した。
    private lateinit var autoSendSwitch: Switch
    private lateinit var autoDismissSwitch: Switch
    private lateinit var a11yStatusText: TextView

    /** refreshStatus からのプログラム的な Switch 同期中にリスナーを無効化するガード。 */
    private var syncingSwitches = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // v3.5.1: 設定画面の見た目をモダン化した（カード型セクション、
        // 余白と角丸、見出しの階層、スイッチ行の整列）。項目・機能・
        // 文言の意味は v3.5 から変更していない。
        val pad = dp(16)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(20), pad, dp(28))
        }

        root.addView(TextView(this).apply {
            text = "みゅーちゃん常駐 設定 (v3.5.1)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF1F2430.toInt())
            setPadding(dp(4), 0, dp(4), dp(8))
        })
        root.addView(TextView(this).apply {
            text = "マスコットを画面に常駐（オーバーレイ）させ、選んだアプリの通知を吹き出しで表示します。\n" +
                "本体の操作: タップ=通知元アプリを開く / ダブルタップ=定型メッセージを選ぶ / ドラッグ=移動 / ピンチ=サイズ変更（指の中心を基準に拡縮） / 長押し=通知に引っ込む。\n" +
                "※タップでアプリが開くのは少し（約0.3秒）遅れます。ダブルタップと区別するための待ち時間です。ダブルタップすればアプリは開かず、定型メッセージのパネルが出ます。\n" +
                "サイズ変更は本体のピンチ、下のスライダー、またはダブルタップした指をそのまま上下にスライドでもできます（上にスライドで拡大、下で縮小）。\n" +
                "吹き出しをタップすると通知元アプリを開きます。定型メッセージを選ぶと、通常は文面をコピーしてから通知元アプリを開くので、貼り付けて送信してください（アプリ側に直接送る窓口がないための方式です）。\n" +
                "⑪の「自動送信」を有効にすると、定型メッセージを選ぶだけで入力・送信まで自動で行います（ユーザー補助の有効化が必要です）。\n" +
                "引っ込んだ後は、通知欄の「みゅーちゃんは待機中」からいつでも呼び戻せます（通知が来ても勝手には出てきません）。\n" +
                "③の使用状況アクセスを許可すると、通知元アプリを開いている間だけ自動で隠れ、閉じると戻ってきます。\n" +
                "※v3.0: 本体はアニメーション表示です（Android 9以降。古い場合は静止画＋ゆらぎ表示）。待機・作業中・通常メッセージでは複数のアニメーションがランダムに切り替わり、文頭タグ付きの通知（#乗り換え等）では吹き出しが出ている間だけ専用アニメーションになります。ブラウザ操作中は専用アニメーション＋キャラの下にアクション文が出ます。タップ等の判定はキャラの体の範囲だけに絞ってあり、周りの透明な余白部分はタップしても反応しません。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(0xFF5A6070.toInt())
            setPadding(dp(4), 0, dp(4), dp(2))
        })

        val permissionCard = settingsCard("権限と状態")
        root.addView(permissionCard)
        statusText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(0xFF333A48.toInt())
            setPadding(0, 0, 0, dp(4))
        }
        permissionCard.addView(statusText)

        permissionCard.addView(button("① 通知アクセス設定を開く") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        permissionCard.addView(button("② オーバーレイ許可設定を開く") {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        })
        permissionCard.addView(button("③ 使用状況へのアクセス設定を開く（対象アプリ表示中は自動で隠れる）") {
            try {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } catch (e: Exception) {
                Toast.makeText(this, "設定画面を開けませんでした", Toast.LENGTH_SHORT).show()
            }
            Toast.makeText(
                this,
                "一覧から「みゅーちゃん常駐」を選んで許可してください",
                Toast.LENGTH_LONG
            ).show()
        })

        val targetCard = settingsCard("対象アプリ")
        root.addView(targetCard)
        targetText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(0xFF333A48.toInt())
            setPadding(0, 0, 0, dp(4))
        }
        targetCard.addView(targetText)
        targetCard.addView(button("④ 通知元アプリを選択") { showAppPicker() })

        val displayCard = settingsCard("表示")
        root.addView(displayCard)
        sizeText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(0xFF333A48.toInt())
            setPadding(0, 0, 0, dp(4))
        }
        displayCard.addView(sizeText)
        sizeSeek = SeekBar(this).apply {
            max = Prefs.MAX_SIZE_DP - Prefs.MIN_SIZE_DP
            progress = Prefs.mascotSizeDp(this@MainActivity) - Prefs.MIN_SIZE_DP
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    val dpVal = Prefs.MIN_SIZE_DP + progress
                    sizeText.text = "⑤ マスコット表示サイズ: ${dpVal}dp（本体のピンチでも変更可）"
                    if (fromUser) {
                        Prefs.setMascotSizeDp(this@MainActivity, dpVal)
                        MascotService.notifySizeChanged(this@MainActivity)
                    }
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        displayCard.addView(sizeSeek)

        displayCard.addView(button("⑥ テスト表示（吹き出しサンプル）") {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "先に②でオーバーレイ許可をください", Toast.LENGTH_LONG).show()
                return@button
            }
            // v2.1: 停止中は通知経路では起動しないため、テスト表示は明示的に開始・再表示してから出す
            if (!MascotService.isRunning) {
                MascotService.start(this)
            } else if (Prefs.isHidden(this)) {
                MascotService.show(this)
            }
            MascotService.showSpeech(this, "みゅーちゃん", "テスト表示だよ！ 吹き出しがちゃんと出てるかな？")
        })

        visibilityButton = button("") { toggleVisibility() }
        displayCard.addView(visibilityButton)

        resetPosButton = button("") {
            val cornerLabel = Prefs.homeCornerLabel(Prefs.homeCorner(this))
            MascotService.resetPosition(this)
            Toast.makeText(this, "位置を${cornerLabel}に戻しました", Toast.LENGTH_SHORT).show()
        }
        displayCard.addView(resetPosButton)

        // v3.5: 表示コーナー（ホームコーナー）の選択。初回配置と⑧の行き先になる。
        cornerButton = button("") { showCornerPicker() }
        displayCard.addView(cornerButton)

        toggleButton = button("") { toggleService() }
        displayCard.addView(toggleButton)

        // --- v2.2: 定型メッセージの編集セクション ---
        val phraseCard = settingsCard("⑩ 定型メッセージ（本体のダブルタップで表示される候補）")
        root.addView(phraseCard)
        phraseCard.addView(TextView(this).apply {
            text = "各候補をタップすると編集、右の「削除」で消去できます。パネル下部の自由入力からは、候補にない文面も入力して同じ仕組みで送れます。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFF5A6070.toInt())
            setPadding(0, 0, 0, dp(8))
        })
        quickListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        phraseCard.addView(quickListContainer)
        phraseCard.addView(button("＋ 定型メッセージを追加") { showQuickMessageDialog(null) })
        refreshQuickMessages()

        // --- v2.4: 新機能セクション ---
        val featureCard = settingsCard("⑪ v2.4 新機能")
        root.addView(featureCard)

        autoSendSwitch = addSwitchRow(
            featureCard,
            "定型メッセージを自動送信する（ユーザー補助）",
            Prefs.isAutoSendEnabled(this)
        ) { checked ->
            Prefs.setAutoSendEnabled(this, checked)
            if (checked && !AutoSendService.isEnabledInSettings(this)) {
                Toast.makeText(
                    this,
                    "下のボタンからユーザー補助設定を開き、「みゅーちゃん常駐 自動送信」を有効にしてください",
                    Toast.LENGTH_LONG
                ).show()
            }
            refreshStatus()
        }

        a11yStatusText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFF5A6070.toInt())
            setPadding(0, 0, 0, dp(4))
        }
        featureCard.addView(a11yStatusText)
        featureCard.addView(button("ユーザー補助設定を開く") {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (e: Exception) {
                Toast.makeText(this, "設定画面を開けませんでした", Toast.LENGTH_SHORT).show()
            }
            Toast.makeText(
                this,
                "一覧から「みゅーちゃん常駐 自動送信」を選んで有効にしてください",
                Toast.LENGTH_LONG
            ).show()
        })
        featureCard.addView(button("アプリ情報を開く（制限付き設定の許可はこちら）") {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (e: Exception) {
                Toast.makeText(this, "設定画面を開けませんでした", Toast.LENGTH_SHORT).show()
            }
        })
        featureCard.addView(TextView(this).apply {
            text = "【自動送信を有効にする手順】\n" +
                "このアプリはストア外からインストールされているため、最初はユーザー補助を有効にできないことがあります。その場合は先に「アプリ情報」→ 右上の︙メニュー →「制限付き設定を許可」をONにしてから、ユーザー補助設定で「みゅーちゃん常駐 自動送信」を有効にしてください。\n" +
                "有効にすると、定型メッセージを選ぶだけで通知元アプリを開いて入力・送信まで行います。動作するのは通知元アプリの画面だけで、入力欄や送信ボタンが見つからなければ何も押さずに中止します。使えない場合は自動でコピー方式に切り替わります。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFF5A6070.toInt())
            setPadding(0, dp(4), 0, dp(8))
        })

        autoDismissSwitch = addSwitchRow(
            featureCard,
            "顕現中は通知を自動で消す（吹き出し表示の直後に通知欄から消去）",
            Prefs.isAutoDismissEnabled(this)
        ) { checked ->
            Prefs.setAutoDismissEnabled(this, checked)
        }
        featureCard.addView(TextView(this).apply {
            text = "退避中・抑制中は消しません。通知そのものの発生を防ぐことはできないため、ヘッズアップ表示が一瞬見える場合があります。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFF5A6070.toInt())
            setPadding(0, 0, 0, dp(4))
        })

        // v2.5: 作業中の表現は本体アニメーションの切り替えだけになった
        // （v2.4.2〜v2.4.5 のドット/ハートは本人の決定で廃止）。説明文もそれに合わせる。
        val workingCard = settingsCard("作業中の表示（v3.0で変更）")
        root.addView(workingCard)
        workingCard.addView(TextView(this).apply {
            text = "通知元アプリが作業中（「処理中です」等の通知が出ている間）は、本体のアニメーションが作業中の動き（9種類をランダムに切替）に切り替わります。通常の返信が届くか、処理中通知が消えるか、最後の更新から120秒で待機に戻ります。拾えるのは通知に出る状態だけです。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFF5A6070.toInt())
        })

        // （v2.6: 診断セクションは削除した。幽霊化の原因が確定し、単一窓化で解消済み）

        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFFF2F3F8.toInt())
            addView(root)
        })

        requestNotificationPermissionIfNeeded()
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        if (::statusText.isInitialized) refreshStatus()
        if (::quickListContainer.isInitialized) refreshQuickMessages()
    }

    /** 定型メッセージ一覧を Prefs から再構築する（v2.2）。 */
    private fun refreshQuickMessages() {
        if (!::quickListContainer.isInitialized) return
        quickListContainer.removeAllViews()
        val messages = Prefs.quickMessages(this)
        if (messages.isEmpty()) {
            quickListContainer.addView(TextView(this).apply {
                text = "（候補がありません）"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(0, 0, 0, dp(8))
            })
            return
        }
        messages.forEachIndexed { index, message ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
            }
            row.addView(Button(this).apply {
                text = message
                styleSecondaryButton(this)
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
                setOnClickListener { showQuickMessageDialog(index) }
            })
            row.addView(Button(this).apply {
                text = "削除"
                styleSecondaryButton(this)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dp(6) }
                setOnClickListener {
                    val updated = Prefs.quickMessages(this@MainActivity).toMutableList()
                    if (index in updated.indices) {
                        updated.removeAt(index)
                        Prefs.setQuickMessages(this@MainActivity, updated)
                    }
                    refreshQuickMessages()
                }
            })
            quickListContainer.addView(row)
        }
    }

    /** 定型メッセージの追加（index=null）／編集ダイアログ（v2.2）。 */
    private fun showQuickMessageDialog(index: Int?) {
        val current = if (index != null) {
            Prefs.quickMessages(this).getOrNull(index).orEmpty()
        } else {
            ""
        }
        val edit = EditText(this).apply {
            setText(current)
            setSelection(current.length)
            hint = "定型メッセージを入力"
        }
        AlertDialog.Builder(this)
            .setTitle(if (index == null) "定型メッセージを追加" else "定型メッセージを編集")
            .setView(edit)
            .setPositiveButton("保存") { dialog, _ ->
                val text = edit.text.toString().trim()
                if (text.isBlank()) {
                    Toast.makeText(this, "空のメッセージは保存できません", Toast.LENGTH_SHORT).show()
                } else {
                    val updated = Prefs.quickMessages(this).toMutableList()
                    if (index == null) {
                        updated.add(text)
                    } else if (index in updated.indices) {
                        updated[index] = text
                    }
                    Prefs.setQuickMessages(this, updated)
                    refreshQuickMessages()
                }
                dialog.dismiss()
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    private fun currentStateLabel(): String {
        if (!MascotService.isRunning) return "停止中"
        if (Prefs.isHidden(this)) return "退避中（通知に引っ込み中）"
        if (MascotService.isSuppressed) return "抑制中（対象アプリ表示中のため一時的に非表示）"
        return "表示中"
    }

    private fun hasUsageAccess(): Boolean {
        return try {
            val appOps = getSystemService(AppOpsManager::class.java) ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) {
            false
        }
    }

    private fun refreshStatus() {
        val running = MascotService.isRunning
        val overlay = Settings.canDrawOverlays(this)
        statusText.text = "常駐状態: ${currentStateLabel()} / オーバーレイ許可: ${if (overlay) "あり" else "なし"}" +
            " / 使用状況アクセス: ${if (hasUsageAccess()) "あり（前面アプリで自動ON/OFF）" else "なし（自動で隠れる機能はOFF）"}"

        val pkg = Prefs.targetPackage(this)
        targetText.text = if (pkg == null) {
            "④ 通知元アプリ: 未選択"
        } else {
            "④ 通知元アプリ: ${appLabel(pkg)}（$pkg）"
        }

        sizeText.text = "⑤ マスコット表示サイズ: ${Prefs.mascotSizeDp(this)}dp（本体のピンチでも変更可）"
        if (::sizeSeek.isInitialized) {
            sizeSeek.progress = Prefs.mascotSizeDp(this) - Prefs.MIN_SIZE_DP
        }

        // v2.4: ユーザー補助の状態と各トグルの同期
        if (::a11yStatusText.isInitialized) {
            val enabled = AutoSendService.isEnabledInSettings(this)
            val connected = AutoSendService.isConnected()
            a11yStatusText.text = "ユーザー補助（自動送信）: " + when {
                enabled && connected -> "有効（接続中）"
                enabled -> "有効（接続待ち。常駐サービス再起動後に接続されます）"
                else -> "未有効（自動送信はコピー方式にフォールバックします）"
            }
        }
        if (::autoSendSwitch.isInitialized) {
            syncingSwitches = true
            autoSendSwitch.isChecked = Prefs.isAutoSendEnabled(this)
            autoDismissSwitch.isChecked = Prefs.isAutoDismissEnabled(this)
            syncingSwitches = false
        }
        visibilityButton.text = when {
            !running -> "⑦ マスコットを表示（常駐開始）"
            Prefs.isHidden(this) -> "⑦ マスコットを再表示"
            else -> "⑦ マスコットを隠す（通知に引っ込む）"
        }
        toggleButton.text = if (running) "⑨ 常駐を完全停止" else "⑨ 常駐を開始"

        // v3.5: ホームコーナー連動のラベル
        if (::resetPosButton.isInitialized) {
            val cornerLabel = Prefs.homeCornerLabel(Prefs.homeCorner(this))
            resetPosButton.text = "⑧ 位置を${cornerLabel}に戻す"
            cornerButton.text = "表示コーナー: ${cornerLabel}（タップで変更）"
        }
    }

    /** v3.5: 表示コーナー（ホームコーナー）の選択ダイアログ。 */
    private fun showCornerPicker() {
        val corners = intArrayOf(
            Prefs.CORNER_BOTTOM_RIGHT,
            Prefs.CORNER_BOTTOM_LEFT,
            Prefs.CORNER_TOP_RIGHT,
            Prefs.CORNER_TOP_LEFT
        )
        val labels = corners.map { Prefs.homeCornerLabel(it) }.toTypedArray()
        val current = Prefs.homeCorner(this)
        AlertDialog.Builder(this)
            .setTitle("表示コーナー（ホームコーナー）")
            .setSingleChoiceItems(labels, corners.indexOf(current)) { dialog, which ->
                val corner = corners[which]
                Prefs.setHomeCorner(this, corner)
                // 選んだらその場でホームコーナーへ移動して結果を見せる
                MascotService.resetPosition(this)
                Toast.makeText(
                    this,
                    "表示コーナーを${Prefs.homeCornerLabel(corner)}にしました",
                    Toast.LENGTH_SHORT
                ).show()
                refreshStatus()
                dialog.dismiss()
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    private fun toggleVisibility() {
        if (!MascotService.isRunning) {
            toggleService()
            return
        }
        if (Prefs.isHidden(this)) {
            MascotService.show(this)
            Toast.makeText(this, "呼び戻しました", Toast.LENGTH_SHORT).show()
        } else {
            MascotService.hide(this)
            Toast.makeText(this, "通知に引っ込みました", Toast.LENGTH_SHORT).show()
        }
        visibilityButton.postDelayed({ refreshStatus() }, 400)
    }

    private fun toggleService() {
        if (MascotService.isRunning) {
            MascotService.stop(this)
            Toast.makeText(this, "常駐を止めました", Toast.LENGTH_SHORT).show()
        } else {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "先に②でオーバーレイ許可をください", Toast.LENGTH_LONG).show()
                return
            }
            MascotService.start(this)
            Toast.makeText(this, "常駐を開始しました", Toast.LENGTH_SHORT).show()
        }
        // 状態反映は少し待ってから
        toggleButton.postDelayed({ refreshStatus() }, 400)
    }

    private fun showAppPicker() {
        val pm = packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { it.packageName != packageName }
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { it.packageName to pm.getApplicationLabel(it).toString() }
            .sortedBy { it.second.lowercase() }

        if (apps.isEmpty()) {
            Toast.makeText(this, "選択できるアプリが見つかりませんでした", Toast.LENGTH_LONG).show()
            return
        }
        val labels = apps.map { "${it.second}（${it.first}）" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("通知元アプリを選択")
            .setItems(labels) { dialog, which ->
                val pkg = apps[which].first
                Prefs.setTargetPackage(this, pkg)
                refreshStatus()
                dialog.dismiss()
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    private fun appLabel(pkg: String): String =
        try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (e: Exception) {
            pkg
        }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }
    }

    /** v3.5.1: 設定画面のカード（白背景・角丸・細い枠線＋見出し）。 */
    private fun settingsCard(title: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), 0xFFE1E4F0.toInt())
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }
        card.addView(TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF5B4BC4.toInt())
            setPadding(0, 0, 0, dp(6))
        })
        return card
    }

    /** v3.5.1: モダンなボタン（角丸・ラベンダー地・白文字）。 */
    private fun button(text: String, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Color.WHITE)
            isAllCaps = false
            stateListAnimator = null
            background = GradientDrawable().apply {
                setColor(0xFF7C6BD9.toInt())
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }

    /** v3.5.1: 補助ボタン風の見た目を既存ボタンへ適用する（一覧行用）。 */
    private fun styleSecondaryButton(btn: Button) {
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        btn.setTextColor(0xFF333A48.toInt())
        btn.isAllCaps = false
        btn.stateListAnimator = null
        btn.background = GradientDrawable().apply {
            setColor(0xFFEEF0F7.toInt())
            cornerRadius = dp(10).toFloat()
        }
    }

    /**
     * v2.4: トグル行。プログラム的な同期中（syncingSwitches）はリスナーを
     * 無効化する。v3.5.1: ラベル（左・折返し可）とスイッチ（右）の整った
     * 行レイアウトにし、行ごと親へ追加する形に変更した。
     */
    private fun addSwitchRow(
        parent: LinearLayout,
        label: String,
        initial: Boolean,
        onChange: (Boolean) -> Unit
    ): Switch {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        row.addView(
            TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(0xFF333A48.toInt())
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val switch = Switch(this).apply {
            isChecked = initial
            setOnCheckedChangeListener { _, checked ->
                if (!syncingSwitches) onChange(checked)
            }
        }
        row.addView(switch)
        parent.addView(row)
        return switch
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
        ).toInt()
}
