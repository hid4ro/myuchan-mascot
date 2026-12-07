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
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var settingsScroll: ScrollView
    private lateinit var intercomSettings: IntercomSettings
    private lateinit var statusText: TextView
    private lateinit var targetText: TextView
    private lateinit var sizeText: TextView
    private lateinit var sizeSeek: SeekBar

    // v3.5.2: 動的ラベルの行（タイトル TextView を refreshStatus が書き換える）
    private lateinit var visibilityRow: View
    private lateinit var visibilityTitle: TextView
    private lateinit var resetPosTitle: TextView
    private lateinit var cornerTitle: TextView
    private lateinit var toggleRow: View
    private lateinit var toggleTitle: TextView
    // v3.5.2: 権限行の現在値表示
    private lateinit var notifPermValue: TextView
    private lateinit var overlayPermValue: TextView
    private lateinit var usagePermValue: TextView

    // --- v2.4: 新機能のトグルとユーザー補助の状態表示 ---
    private lateinit var autoDismissSwitch: Switch

    // --- v3.5.9: 隅フリック（v3.6.0: 移動式へ作り直し、マスタースイッチのみ） ---
    private lateinit var cornerFlickSwitch: Switch

    // --- v3.6.1: 上部滞在時の半透明化 ---
    private lateinit var topFadeSwitch: Switch

    // --- v3.7.0: 画面コンテンツ自動回避（仕様書 §53） ---
    private lateinit var avoidanceSwitch: Switch
    private lateinit var avoidancePermValue: TextView

    // --- v3.7.2: 詳細診断ログ（仕様書 §55。既定 OFF） ---
    private lateinit var verboseDiagSwitch: Switch

    /** refreshStatus からのプログラム的な Switch 同期中にリスナーを無効化するガード。 */
    private var syncingSwitches = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // v3.5.2: 設定画面を「構成」から再設計した。セクション見出し付きの
        // カードにグループ化し、各項目は「タイトル＋補足説明＋右側に現在値/
        // スイッチ」という行構成で、行全体がタップ領域。項目・機能・文言の
        // 意味は v3.5.1 から変更していない（長い説明文は末尾の「使い方」
        // カードへ移した）。
        val pad = dp(16)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(20), pad, dp(28))
        }

        root.addView(TextView(this).apply {
            text = "みゅーちゃん常駐 設定"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF1F2430.toInt())
            setPadding(dp(4), 0, dp(4), dp(2))
        })
        root.addView(TextView(this).apply {
            text = "マスコットを画面に常駐（オーバーレイ）させ、選んだアプリの通知を吹き出しで表示します。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(0xFF5A6070.toInt())
            setPadding(dp(4), 0, dp(4), dp(2))
        })

        // --- 権限と状態 ---
        val permissionCard = settingsCard("権限と状態")
        root.addView(permissionCard)
        statusText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(0xFF5A6070.toInt())
            setPadding(0, 0, 0, dp(6))
        }
        permissionCard.addView(statusText)

        val notifRow = actionRow(
        "① 通知アクセス",
        "通知を受け取るために必要です",
        "未許可"
    ) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        notifPermValue = notifRow.value!!
        permissionCard.addView(notifRow.root)
        permissionCard.addView(divider())

        val overlayRow = actionRow(
        "② オーバーレイ許可",
        "マスコットを他のアプリの上に表示するために必要です",
        "未許可"
    ) {
            val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
            startActivity(intent)
        }
        overlayPermValue = overlayRow.value!!
        permissionCard.addView(overlayRow.root)
        permissionCard.addView(divider())

        val usageRow = actionRow(
        "③ 使用状況へのアクセス",
        "対象アプリ表示中は自動で隠れるために使います",
        "未許可"
    ) {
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
        }
        usagePermValue = usageRow.value!!
        permissionCard.addView(usageRow.root)

        // --- 対象アプリ ---
        val targetCard = settingsCard("対象アプリ")
        root.addView(targetCard)
        val targetRow = actionRow(
        "④ 通知元アプリを選択",
        "このアプリの通知を吹き出しで表示します",
        "未選択"
    ) { showAppPicker() }
        targetText = targetRow.value!!
        targetCard.addView(targetRow.root)

        // --- 表示 ---
        val displayCard = settingsCard("表示")
        root.addView(displayCard)
        val sizeRow = actionRow(
        "⑤ マスコット表示サイズ",
        "本体のピンチでも変更可",
        ""
    ) { }
        sizeRow.root.isClickable = false
        sizeRow.chevron.visibility = View.GONE
        sizeText = sizeRow.value!!
        displayCard.addView(sizeRow.root)
        sizeSeek = SeekBar(this).apply {
            max = Prefs.MAX_SIZE_DP - Prefs.MIN_SIZE_DP
            progress = Prefs.mascotSizeDp(this@MainActivity) - Prefs.MIN_SIZE_DP
            setPadding(dp(4), 0, dp(4), dp(6))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    val dpVal = Prefs.MIN_SIZE_DP + progress
                    sizeText.text = "${dpVal}dp"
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
        displayCard.addView(divider())

        val testRow = actionRow(
        "⑥ テスト表示（吹き出しサンプル）",
        "吹き出しが正しく出るか確認します",
        null
    ) {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "先に②でオーバーレイ許可をください", Toast.LENGTH_LONG).show()
                return@actionRow
            }
            // v2.1: 停止中は通知経路では起動しないため、テスト表示は明示的に開始・再表示してから出す
            if (!MascotService.isRunning) {
                MascotService.start(this)
            } else if (Prefs.isHidden(this)) {
                MascotService.show(this)
            }
            MascotService.showSpeech(this, "みゅーちゃん", "テスト表示だよ！ 吹き出しがちゃんと出てるかな？")
        }
        displayCard.addView(testRow.root)
        displayCard.addView(divider())

        val visRow = actionRow("", null, null) { toggleVisibility() }
        visibilityRow = visRow.root
        visibilityTitle = visRow.title
        displayCard.addView(visRow.root)
        displayCard.addView(divider())

        val resetRow = actionRow("", null, null) {
            val cornerLabel = Prefs.homeCornerLabel(Prefs.homeCorner(this))
            MascotService.resetPosition(this)
            Toast.makeText(this, "位置を${cornerLabel}に戻しました", Toast.LENGTH_SHORT).show()
        }
        resetPosTitle = resetRow.title
        displayCard.addView(resetRow.root)
        displayCard.addView(divider())

        // v3.5: 表示コーナー（ホームコーナー）の選択。初回配置と⑧の行き先になる。
        val cornerRow = actionRow("", null, null) { showCornerPicker() }
        cornerTitle = cornerRow.title
        displayCard.addView(cornerRow.root)
        displayCard.addView(divider())

        val togRow = actionRow("", null, null) { toggleService() }
        toggleRow = togRow.root
        toggleTitle = togRow.title
        displayCard.addView(togRow.root)

        // v3.6.0: 隅フリック。ドラッグ中に画面の隅へ素早くフリックすると、
        // その隅へマスコットが移動する。v3.5.9 の「隅ごとに割り当てた動作」
        // 方式は本人の意図と違ったため廃止し、隅ごとの設定行も無くした。
        // ゆっくり置いただけでは発動しない。
        val flickCard = settingsCard("隅フリック")
        root.addView(flickCard)
        cornerFlickSwitch = addSwitchRow(
        flickCard,
        "隅フリックを使う",
        "ドラッグ中に画面の隅へ素早くフリックすると、その隅へ移動します",
        Prefs.isCornerFlickEnabled(this)
    ) { checked ->
            Prefs.setCornerFlickEnabled(this, checked)
        }
        flickCard.addView(TextView(this).apply {
            text = "ゆっくりドラッグして隅に置いただけでは発動しません。速さが足りない場合や、隅へ向かっていない場合は通常のドラッグとして扱います。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFF5A6070.toInt())
            setPadding(0, dp(8), 0, dp(4))
        })

        // v3.6.1: 上部滞在時の半透明化。画面上部（天井）に居座るとホーム
        // 画面のウィジェットや文字に被って読みにくい、という本人の実機
        // 指摘への対策。触っている間・吹き出しやステータス表示中は
        // 不透明に戻る。
        val topFadeCard = settingsCard("上部の半透明化")
        root.addView(topFadeCard)
        topFadeSwitch = addSwitchRow(
        topFadeCard,
        "上部では半透明にする",
        "画面の上部にいるときは本体を半透明にして、下の文字を読めるようにします",
        Prefs.isTopFadeEnabled(this)
    ) { checked ->
            Prefs.setTopFadeEnabled(this, checked)
            MascotService.notifyTopFadeChanged(this)
        }
        topFadeCard.addView(TextView(this).apply {
            text = "ドラッグ・フリック・ピンチ等の操作中と、吹き出しやブラウザ操作のステータスが出ている間は、不透明に戻ります。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFF5A6070.toInt())
            setPadding(0, dp(8), 0, dp(4))
        })

        // v3.7.0: 画面コンテンツ自動回避（仕様書 §53）。ユーザー補助
        // サービスが他アプリのボタン・入力欄の位置だけを読み、吹き出しと
        // ステータス表示がそれらに重ならないよう逃がす（本体は動かない）。
        // アプリ内トグル（初期値 OFF）と、ユーザー補助設定での有効化の
        // 両方が必要。有効化の導線として設定画面を開く行を用意する。
        val avoidanceCard = settingsCard("画面のボタン等を避ける")
        root.addView(avoidanceCard)
        avoidanceSwitch = addSwitchRow(
        avoidanceCard,
        "ボタンや入力欄に重ならないようにする",
        "吹き出しとステータス表示が、他のアプリのボタンや入力欄を避けて表示されます",
        Prefs.isScreenAvoidanceEnabled(this)
    ) { checked ->
            Prefs.setScreenAvoidanceEnabled(this, checked)
            MascotService.notifyAvoidanceChanged(this)
        }
        avoidanceCard.addView(divider())
        val avoidanceRow = actionRow(
        "ユーザー補助で「みゅーちゃん常駐 画面回避」を有効にする",
        "上のトグルとは別に、Android の設定で有効化が必要です",
        "未有効"
    ) {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (e: Exception) {
                Toast.makeText(this, "設定画面を開けませんでした", Toast.LENGTH_SHORT).show()
            }
            Toast.makeText(
            this,
            "「インストール済みアプリ」等の一覧から「みゅーちゃん常駐 画面回避」を選んで ON にしてください",
            Toast.LENGTH_LONG
        ).show()
        }
        avoidancePermValue = avoidanceRow.value!!
        avoidanceCard.addView(avoidanceRow.root)
        avoidanceCard.addView(TextView(this).apply {
            text = "読み取るのはボタンや入力欄の「位置」だけで、文字の内容やパスワードは読み取りませんし、保存もしません。パスワード入力画面では動作しません。マスコット本体は動かず、避けるのは吹き出しとステータス表示だけです。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFF5A6070.toInt())
            setPadding(0, dp(8), 0, dp(4))
        })

        // v3.5.2: 自動送信（ユーザー補助）は機能ごと削除した（ユーザー補助が
        // 有効だと PayPay が利用制限されることが判明したため、本人の決定）。
        // このカードに残るのは通知の自動消去だけ。
        val featureCard = settingsCard("通知の自動消去")
        root.addView(featureCard)

        autoDismissSwitch = addSwitchRow(
        featureCard,
        "顕現中は通知を自動で消す（通常の通知だけ。投稿された時点で通知欄から消去）",
        null,
        Prefs.isAutoDismissEnabled(this)
    ) { checked ->
            Prefs.setAutoDismissEnabled(this, checked)
        }
        featureCard.addView(TextView(this).apply {
            // v3.7.2: 説明を実装に合わせた（仕様書 §55）。状態通知・
            // タスクらしい通知は消去対象外で、通常通知の消去は投稿時点で
            // 要求する（吹き出し表示の成功を待たない）。
            text = "退避中・抑制中は消しません。作業中・ブラウザなどの状態通知と、タスクカードらしい通知は、状態の維持に使うため消去の対象外です。通常の通知は、吹き出し表示の成功を待たず、投稿された時点で消去を要求します。通知そのものの発生を防ぐことはできないため、ヘッズアップ表示が一瞬見える場合があります。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFF5A6070.toInt())
            setPadding(0, 0, 0, dp(4))
        })
        // v3.7.2: 詳細診断ログのトグル（仕様書 §55）。通常時の診断
        // ログは分類結果などのメタデータだけで、ON の時だけ通知文面の
        // 冒頭も記録する（分類の切り分け調査用）。
        featureCard.addView(divider())
        verboseDiagSwitch = addSwitchRow(
        featureCard,
        "詳細診断ログ（通常はOFF）",
        "ONの時だけ、通知の分類診断ログに通知文面の冒頭も残します",
        Prefs.isVerboseDiagLogEnabled(this)
    ) { checked ->
            Prefs.setVerboseDiagLogEnabled(this, checked)
        }

        featureCard.addView(divider())
        addSwitchRow(
            featureCard,
            "操作のたびに知らせる",
            "ピンチでのサイズ変更と、長押しでの最小化・復帰でメッセージを表示します",
            Prefs.isOperationToastEnabled(this)
        ) { checked ->
            Prefs.setOperationToastEnabled(this, checked)
        }

        // v3.9.63 (sub 2206): 吹き出しの操作方式を実機で切り替える。 // 仮置き(sub 2206)
        featureCard.addView(divider())
        featureCard.addView(
            actionRow("吹き出しのタップ", "従来／透過窓／転送", null) {
                showBubbleTouchPicker()
            }.root
        )

        val relayCard = settingsCard("中継")
        root.addView(relayCard)
        relayCard.addView(actionRow("送り先", "グロー中継の宛先と読み取り鍵を設定します", null) {
            showGlowRelaySettings()
        }.root)

        val workingCard = settingsCard("作業中と承認待ち")
        root.addView(workingCard)
        workingCard.addView(
            actionRow(
                "承認待ちの表示を解除",
                "終了通知が届かなかった要求（承認待ち・ブラウザ対応必須・対応待ちタグ）を選んで、マスコットの表示を解除します",
                null
            ) { chooseApprovalToClear() }.root
        )

        intercomSettings = IntercomSettings(this)
        root.addView(intercomSettings.card)

        // v3.5.2: 長い説明文は末尾の「使い方」カードへ移した（文言は不変）。
        val helpCard = settingsCard("使い方")
        root.addView(helpCard)
        helpCard.addView(TextView(this).apply {
            // v3.9.63 (sub 2206): 本体・吹き出しの新しい操作を案内する。
            text = "本体の操作：単タップは押し込み表示のみ。ダブルタップで通知元アプリを開きます。長押しして離すと最小化・復帰します。\n" +
            "ドラッグで移動し、離すと最寄りの隅へ移ります。隅フリックでも移動できます。左上・右上の隅で外向きに素早く払うと端に隠れ、内向きに払うと戻ります。\n" +
            "ダブルタップの2回目を押したまま上下に動かすか、ピンチするとサイズを変更できます。端に隠れている間は、内向きのスワイプとダブルタップが使えます。\n" +
            "上部の半透明化を有効にすると画面上部で透けます。操作中・吹き出し表示中・最小化中・端に隠れている間は不透明になります。\n" +
            "吹き出しを横にスワイプしても移動できます。透過窓では細い帯を使います。従来方式は省略文のタップ、透過窓と転送は▾ボタンで展開できます。\n" +
            "設定で隠した後は、通知欄の「みゅーちゃんは待機中」から呼び戻せます。\n" +
            "③の使用状況アクセスを許可すると、通知元アプリを開いている間だけ自動で隠れ、閉じると戻ってきます。\n" +
            "※v3.0: 本体はアニメーション表示です（Android 9以降。古い場合は静止画＋ゆらぎ表示）。待機・作業中・通常メッセージでは複数のアニメーションがランダムに切り替わり、文頭タグ付きの通知（#乗り換え等）では吹き出しが出ている間だけ専用アニメーションになります。ブラウザ操作中は専用アニメーション＋キャラの下にアクション文が出ます。タップ等の判定はキャラの体の範囲だけに絞ってあり、周りの透明な余白部分はタップしても反応しません。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(0xFF5A6070.toInt())
        })

        helpCard.addView(TextView(this).apply {
            text = "通知元アプリが作業中（「処理中です」等の通知が出ている間）は、本体のアニメーションが作業中の動き（8種類をランダムに切替）に切り替わります。処理中通知の存在を最後に確認してから約30秒が経つと待機に戻ります。拾えるのは通知に出る状態だけです。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(0xFF5A6070.toInt())
            setPadding(0, dp(10), 0, 0)
        })

        root.addView(TextView(this).apply {
            text = "v${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFF5A6070.toInt())
            gravity = Gravity.END
            setPadding(dp(4), dp(12), dp(4), 0)
        })

        // （v2.6: 診断セクションは削除した。幽霊化の原因が確定し、単一窓化で解消済み）

        settingsScroll = ScrollView(this).apply {
            setBackgroundColor(0xFFF2F3F8.toInt())
            addView(root)
        }
        setContentView(settingsScroll)
        openIntercomIfRequested(intent)

        requestNotificationPermissionIfNeeded()
        refreshStatus()
    }

    override fun onStart() {
        super.onStart()
        intercomSettings.start()
    }

    override fun onResume() {
        super.onResume()
        if (::statusText.isInitialized) refreshStatus()
        intercomSettings.resume()
    }

    override fun onStop() {
        intercomSettings.stop()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openIntercomIfRequested(intent)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == IntercomSettings.REQUEST_PERMISSION) {
            intercomSettings.permissionResult(grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
        }
    }

    private fun openIntercomIfRequested(intent: Intent) {
        if (!intent.getBooleanExtra(MascotService.EXTRA_OPEN_INTERCOM, false)) return
        intent.removeExtra(MascotService.EXTRA_OPEN_INTERCOM)
        settingsScroll.post { settingsScroll.smoothScrollTo(0, intercomSettings.card.top) }
    }

    private fun showGlowRelaySettings() {
        val purpose = RelayCredentials.Purpose.GLOW
        val saved = RelayCredentials.read(this, purpose)
        val address = EditText(this).apply {
            hint = "宛先（https://…/state）"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
            setText(saved?.url?.toExternalForm().orEmpty())
        }
        val key = EditText(this).apply {
            hint = if (saved == null) "読み取り鍵" else "読み取り鍵（保存済み）"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            setSingleLine()
        }
        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(address)
            addView(key)
        }
        val builder = AlertDialog.Builder(this)
            .setTitle("グロー中継の送り先")
            .setView(fields)
            .setNegativeButton("キャンセル", null)
            .setPositiveButton("保存", null)
        if (saved != null) {
            builder.setNeutralButton("消す") { _, _ ->
                AlertDialog.Builder(this)
                    .setMessage("グロー中継の宛先と読み取り鍵を消しますか？")
                    .setNegativeButton("やめる", null)
                    .setPositiveButton("消す") { _, _ ->
                        if (RelayCredentials.clear(this, purpose)) {
                            MascotService.notifyGlowRelaySettingsChanged(this)
                        } else {
                            Toast.makeText(this, "中継の設定を消せませんでした", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .show()
            }
        }
        val dialog = builder.show()
        dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val enteredUrl = RelayCredentials.httpsUrl(address.text.toString())
            if (enteredUrl == null) {
                address.error = "HTTPS の宛先を入力してください"
                return@setOnClickListener
            }
            val url = if (enteredUrl.path.isNullOrEmpty() || enteredUrl.path == "/") {
                java.net.URL(enteredUrl, "/state")
            } else {
                enteredUrl
            }
            val enteredKey = key.text.toString().trim()
            val readKey = enteredKey.ifEmpty {
                saved?.takeIf { it.url.toExternalForm() == url.toExternalForm() }?.key.orEmpty()
            }
            if (!RelayCredentials.validKey(readKey)) {
                key.error = "読み取り鍵を入力してください"
                return@setOnClickListener
            }
            if (RelayCredentials.save(this, purpose, RelayCredentials.Config(url, readKey))) {
                MascotService.notifyGlowRelaySettingsChanged(this)
                dialog.dismiss()
            } else {
                key.error = "中継の設定を保存できませんでした"
            }
        }
    }

    private fun chooseApprovalToClear() {
        // v3.9.22: ブラウザ対応必須の要求も同じ一覧で解除できるようにする
        // v3.9.22 レビュー修正（subtask 1076）: 一覧は種別つきで持ち、
        // 解除時にも種別を渡す。承認とブラウザ対応必須で同じ要求IDが
        // あっても、選んだ側だけが解除される。一覧の表示にも種別を
        // 出して取り違えを防ぐ。
        // v3.9.27 レビュー修正（subtask 1264、P2-3）: 対応待ちタグも
        // 同じ一覧に加える。終了タグが届かなかった場合に、未解決IDを
        // 確認して個別に解除できる非常口。通常の解除は終了タグだけ
        // で、ここは本人が手動で消すための経路。
        // 種別: 0=承認、1=ブラウザ対応必須、2=対応待ちタグ
        val entries =
            MascotService.pendingApprovalIds.map { Triple(it, 0, it) } +
                MascotService.pendingBrowserActionIds.map {
                    Triple(it, 1, "$it（ブラウザ対応必須）")
                } +
                MascotService.pendingWaitingTagIds.map {
                    Triple(it, 2, "$it（対応待ちタグ）")
                }
        if (entries.isEmpty()) {
            Toast.makeText(this, "承認待ち・ブラウザ対応必須・対応待ちの表示はありません", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = entries.map { it.third }
        AlertDialog.Builder(this)
            .setTitle("解除する要求を選ぶ")
            .setItems(labels.toTypedArray()) { _, index ->
                val (id, kind, _) = entries[index]
                AlertDialog.Builder(this)
                    .setTitle("承認待ちの表示を解除")
                    .setMessage("要求 $id の表示を解除します。この操作はマスコットの表示だけに反映されます。")
                    .setNegativeButton("キャンセル", null)
                    .setPositiveButton("表示を解除") { _, _ ->
                        when (kind) {
                            2 -> MascotService.clearLocalWaitingTag(this, id)
                            else -> MascotService.clearLocalApproval(
                                this, id, kind == 1
                            )
                        }
                    }
                    .show()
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
            val appOps = getSystemService(AppOpsManager::class.java)?: return false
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

    /** v3.5.2: 通知アクセス（通知リスナー）の許可状態。 */
    private fun hasNotificationAccess(): Boolean {
        return try {
            val flat = Settings.Secure.getString(
            contentResolver, "enabled_notification_listeners"
        )?: return false
            flat.contains(packageName)
        } catch (e: Exception) {
            false
        }
    }

    private fun refreshStatus() {
        val running = MascotService.isRunning
        val overlay = Settings.canDrawOverlays(this)
        val usage = hasUsageAccess()
        statusText.text = "常駐状態: ${currentStateLabel()} / オーバーレイ許可: ${if (overlay) "あり" else "なし"}" +
        " / 使用状況アクセス: ${if (usage) "あり（前面アプリで自動ON/OFF）" else "なし（自動で隠れる機能はOFF）"}"

        // v3.5.2: 権限行の現在値
        if (::notifPermValue.isInitialized) {
            notifPermValue.text = if (hasNotificationAccess()) "許可済み" else "未許可"
            overlayPermValue.text = if (overlay) "許可済み" else "未許可"
            usagePermValue.text = if (usage) "許可済み" else "未許可"
        }

        // v3.5.2: 対象アプリ行の現在値（タイトル側は固定文言）
        val pkg = Prefs.targetPackage(this)
        targetText.text = if (pkg == null) {
            "未選択"
        } else {
            "${Prefs.targetAppLabel(this) ?: appLabel(pkg)}（$pkg）"
        }

        sizeText.text = "${Prefs.mascotSizeDp(this)}dp"
        if (::sizeSeek.isInitialized) {
            sizeSeek.progress = Prefs.mascotSizeDp(this) - Prefs.MIN_SIZE_DP
        }

        // v2.4: ユーザー補助の状態と各トグルの同期
        if (::autoDismissSwitch.isInitialized) {
            syncingSwitches = true
            autoDismissSwitch.isChecked = Prefs.isAutoDismissEnabled(this)
            syncingSwitches = false
        }
        // v3.6.0: 隅フリックの同期（マスタースイッチのみ。隅ごとの割り当ては廃止）
        if (::cornerFlickSwitch.isInitialized) {
            syncingSwitches = true
            cornerFlickSwitch.isChecked = Prefs.isCornerFlickEnabled(this)
            syncingSwitches = false
        }
        // v3.6.1: 上部の半透明化の同期
        if (::topFadeSwitch.isInitialized) {
            syncingSwitches = true
            topFadeSwitch.isChecked = Prefs.isTopFadeEnabled(this)
            syncingSwitches = false
        }
        // v3.7.0: 画面コンテンツ自動回避の同期（トグル＋ユーザー補助の状態）
        if (::avoidanceSwitch.isInitialized) {
            syncingSwitches = true
            avoidanceSwitch.isChecked = Prefs.isScreenAvoidanceEnabled(this)
            syncingSwitches = false
        }
        // v3.7.2: 詳細診断ログの同期
        if (::verboseDiagSwitch.isInitialized) {
            syncingSwitches = true
            verboseDiagSwitch.isChecked = Prefs.isVerboseDiagLogEnabled(this)
            syncingSwitches = false
        }
        if (::avoidancePermValue.isInitialized) {
            avoidancePermValue.text =
            if (MascotService.isAvoidanceServiceEnabled(this)) "有効" else "未有効"
        }
        if (::visibilityTitle.isInitialized) {
            visibilityTitle.text = when {
                !running -> "⑦ マスコットを表示（常駐開始）"
                Prefs.isHidden(this) -> "⑦ マスコットを再表示"
                else -> "⑦ マスコットを隠す（通知に引っ込む）"
            }
            toggleTitle.text = if (running) "⑨ 常駐を完全停止" else "⑨ 常駐を開始"

            // v3.5: ホームコーナー連動のラベル
            val cornerLabel = Prefs.homeCornerLabel(Prefs.homeCorner(this))
            resetPosTitle.text = "⑧ 位置を${cornerLabel}に戻す"
            cornerTitle.text = "表示コーナー: ${cornerLabel}（タップで変更）"
        }
    }

    // v3.9.63 (sub 2206): 操作方式の仮選択。 // 仮置き(sub 2206)
    private fun showBubbleTouchPicker() {
        val modes = Prefs.BubbleTouchMode.values()
        val labels = arrayOf("従来（C）", "下へ通す・透過窓（A）", "下へ通す・転送（B、ユーザー補助が必要）")
        AlertDialog.Builder(this)
            .setTitle("吹き出しのタップ")
            .setSingleChoiceItems(labels, modes.indexOf(Prefs.bubbleTouchMode(this))) { dialog, which ->
                Prefs.setBubbleTouchMode(this, modes[which])
                MascotService.notifyBubbleTouchChanged(this)
                dialog.dismiss()
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    /** v3.5: 表示コーナー（ホームコーナー）の選択ダイアログ。 */
    private fun showCornerPicker() {
        val corners = intArrayOf(
        Prefs.CORNER_BOTTOM_RIGHT,
        Prefs.CORNER_BOTTOM_LEFT,
        Prefs.CORNER_TOP_RIGHT,
        Prefs.CORNER_TOP_LEFT
    )
        val labels = corners.map { Prefs.homeCornerLabel(it)}.toTypedArray()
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
        visibilityRow.postDelayed({ refreshStatus()}, 400)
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
        toggleRow.postDelayed({ refreshStatus()}, 400)
    }

    private fun showAppPicker() {
        val pm = packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.applicationInfo }
            .filter { it.packageName != packageName }
            .distinctBy { it.packageName }
            .map { it.packageName to pm.getApplicationLabel(it).toString() }
            .sortedBy { it.second.lowercase() }

        if (apps.isEmpty()) {
            Toast.makeText(this, "選択できるアプリが見つかりませんでした", Toast.LENGTH_LONG).show()
            return
        }
        val labels = apps.map { "${it.second}（${it.first}）"}.toTypedArray()
        AlertDialog.Builder(this)
        .setTitle("通知元アプリを選択")
        .setItems(labels) { dialog, which ->
            val (pkg, label) = apps[which]
            Prefs.setTargetPackage(this, pkg, label)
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
        "アプリ名不明"
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=
            PackageManager.PERMISSION_GRANTED
        ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }
    }

    /** v3.5.1: 設定画面のカード（白背景・角丸・細い枠線＋見出し）。 */
    internal fun settingsCard(title: String): LinearLayout {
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
        ).apply { topMargin = dp(14)}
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

    /** v3.5.2: カード内の行の区切り線。 */
    internal fun divider(): View =
    View(this).apply {
        setBackgroundColor(0xFFE9EBF2.toInt())
        layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
    )
    }

    /** v3.5.2: 設定行の構成要素（動的ラベルの書き換え用）。 */
    internal class RowViews(
    val root: LinearLayout,
    val title: TextView,
    val value: TextView?,
    val chevron: TextView
)

    /**
    * v3.5.2: 設定行（タイトル＋補足説明を左に積み、右に現在値とシェブロン）。
    * 行全体がタップ領域で、最低 56dp の高さを確保する。value=null の行は
    * 現在値を出さない。タイトルが空文字の行は refreshStatus が後から
    * ラベルを設定する（⑦⑧⑨と表示コーナー）。
    */
    internal fun actionRow(
    title: String,
    desc: String?,
    value: String?,
    onClick: () -> Unit
): RowViews {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            setPadding(dp(2), dp(10), dp(2), dp(10))
            isClickable = true
            setOnClickListener { onClick()}
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val titleView = TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(0xFF1F2430.toInt())
        }
        texts.addView(titleView)
        if (desc!= null) {
            texts.addView(TextView(this).apply {
                text = desc
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(0xFF5A6070.toInt())
                setPadding(0, dp(2), 0, 0)
            })
        }
        row.addView(
        texts,
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    )
        var valueView: TextView? = null
        if (value!= null) {
            valueView = TextView(this).apply {
                text = value
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(0xFF5B4BC4.toInt())
                setPadding(dp(8), 0, 0, 0)
            }
            row.addView(valueView)
        }
        val chevron = TextView(this).apply {
            text = "›"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(0xFFB9BDD0.toInt())
            setPadding(dp(6), 0, dp(2), 0)
        }
        row.addView(chevron)
        return RowViews(row, titleView, valueView, chevron)
    }

    /**
    * v2.4: トグル行。プログラム的な同期中（syncingSwitches）はリスナーを
    * 無効化する。v3.5.2: タイトル＋補足説明（左）とスイッチ（右）の
    * 行レイアウトに統一した。
    */
    internal fun addSwitchRow(
    parent: LinearLayout,
    label: String,
    desc: String?,
    initial: Boolean,
    onChange: (Boolean) -> Unit
): Switch {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            setPadding(dp(2), dp(10), 0, dp(10))
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        texts.addView(TextView(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(0xFF1F2430.toInt())
        })
        if (desc!= null) {
            texts.addView(TextView(this).apply {
                text = desc
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(0xFF5A6070.toInt())
                setPadding(0, dp(2), 0, 0)
            })
        }
        row.addView(
        texts,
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

    internal fun dp(value: Int): Int =
    TypedValue.applyDimension(
    TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
).toInt()
}
