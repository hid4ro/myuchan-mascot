package jp.hiromu.myuchan.mascot

import android.content.Context
import android.content.SharedPreferences

/**
 * 設定の永続化（SharedPreferences）。
 * v2: サイズに加えて「表示位置（px, gravity TOP|START 基準）」と
 * 「退避中かどうか（hidden）」も保存し、プロセス再起動後も復元できるようにする。
 * v2.2: 本体タップで出す「定型メッセージ」候補リストも保存する。
 * v2.4: 自動送信（アクセシビリティ）/ 顕現中の通知自動消去 / ステータスチップ表示の
 * 3つのトグルを追加する。
 * v2.4.2: ステータスチップ廃止に伴い、そのトグルを削除した（既存端末に残っている
 * 保存値は未使用になるだけで害はない）。
 * v2.5.4〜v2.5.5: 幽霊化の切り分け用に「診断トグル」を追加していたが、
 * v2.6 で原因が確定し単一窓化で解消したため削除した（既存端末に残っている
 * diag_* の保存値は未使用になるだけで害はない）。
 * v3.5.2: 定型メッセージ候補と自動送信トグルを削除した（機能自体の削除に
 * 伴うもの。保存値 quick_messages_json / auto_send_enabled は未使用になる
 * だけで害はない）。ダブルタップのサイズ最小化状態（size_minimized）を追加。
 * v3.5.9: 隅フリック（有効/無効と隅ごとの割り当て動作）を追加した。
 * v3.6.0: 隅フリックを移動式（フリック方向の隅へ移動）へ作り直し、隅ごとの
 * 割り当て動作を廃止した（保存値 corner_flick_action_* は未使用になる
 * だけで害はない）。
 * v3.6.1: 上部滞在時の半透明化（top_fade_enabled）を追加した。
 * v3.7.0: 画面コンテンツ自動回避（screen_avoidance_enabled）を追加した。
 * v3.7.2: 詳細診断ログ（verbose_diag_log_enabled、既定 OFF）を追加した。
 * ON のときだけ、通知分類の診断ログに通知文面の冒頭を含める（仕様書 §55）。
 */
object Prefs {
    // v3.9.63 (sub 2206): 端に隠れた隅と吹き出しの操作方式を保存する。
    private const val KEY_EDGE_PEEK_CORNER = "edge_peek_corner"
    private const val KEY_BUBBLE_TOUCH_MODE = "bubble_touch_mode"

    internal const val KEY_CORNER_RELEASE_DIAGNOSTIC = "corner_release_diagnostic"
    internal const val KEY_PEEK_LAYOUT_DIAGNOSTIC = "peek_layout_diagnostic"

    internal fun edgePeekDiagnostic(context: Context, key: String): String? =
        prefs(context).getString(key, null)

    internal fun setEdgePeekDiagnostic(context: Context, key: String, value: String) {
        prefs(context).edit().putString(key, value).apply()
    }

    internal fun registerDiagnosticListener(
        context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) = prefs(context).registerOnSharedPreferenceChangeListener(listener)

    internal fun unregisterDiagnosticListener(
        context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) = prefs(context).unregisterOnSharedPreferenceChangeListener(listener)

    enum class BubbleTouchMode { C, A, B }

    fun edgePeekCorner(context: Context): Int =
        prefs(context).getInt(KEY_EDGE_PEEK_CORNER, -1)

    fun setEdgePeekCorner(context: Context, corner: Int) {
        prefs(context).edit().putInt(KEY_EDGE_PEEK_CORNER, corner).apply()
    }

    fun bubbleTouchMode(context: Context): BubbleTouchMode {
        val saved = prefs(context).getString(KEY_BUBBLE_TOUCH_MODE, null)
        return BubbleTouchMode.values().firstOrNull { it.name == saved } ?: BubbleTouchMode.C
    }

    fun setBubbleTouchMode(context: Context, mode: BubbleTouchMode) {
        prefs(context).edit().putString(KEY_BUBBLE_TOUCH_MODE, mode.name).apply()
    }

    private const val FILE = "settings"
    private const val KEY_TARGET_PACKAGE = "target_package"
    private const val KEY_TARGET_APP_LABEL = "target_app_label"
    private const val KEY_MASCOT_SIZE_DP = "mascot_size_dp"
    private const val KEY_POS_X = "pos_x_px"
    private const val KEY_POS_Y = "pos_y_px"
    private const val KEY_HIDDEN = "mascot_hidden"
    private const val KEY_RESIDENT_ENABLED = "resident_enabled"
    private const val KEY_AUTO_DISMISS_ENABLED = "auto_dismiss_enabled"
    private const val KEY_SIZE_MINIMIZED = "size_minimized"
    private const val KEY_HOME_CORNER = "home_corner"
    private const val KEY_CORNER_ID = "corner_id"
    private const val KEY_CORNER_FLICK_ENABLED = "corner_flick_enabled"
    private const val KEY_TOP_FADE_ENABLED = "top_fade_enabled"
    private const val KEY_SCREEN_AVOIDANCE_ENABLED = "screen_avoidance_enabled"
    private const val KEY_OPERATION_TOAST_ENABLED = "operation_toast_enabled"
    private const val KEY_VERBOSE_DIAG_LOG_ENABLED = "verbose_diag_log_enabled"
    /** v3.9.6: 既読化したブラウザ完了タスクのキー（subtask 666）。 */
    private const val KEY_READ_BROWSER_TASKS = "read_browser_task_ids"
    private const val MAX_READ_BROWSER_TASKS = 256
    /** v3.9.15: 未読メッセージの件数（subtask 843）。 */
    private const val KEY_UNREAD_MESSAGE_COUNT = "unread_message_count"

    /** v3.5: 表示コーナー（ホームコーナー）の値。初回配置と「位置を戻す」の行き先。 */
    const val CORNER_BOTTOM_RIGHT = 0
    const val CORNER_BOTTOM_LEFT = 1
    const val CORNER_TOP_RIGHT = 2
    const val CORNER_TOP_LEFT = 3

    const val DEFAULT_SIZE_DP = 180

    /**
     * v2.3: 下限を 100dp → 64dp に引き下げ（本人の希望で「もっと小さく」）。
     * この値はマスコット表示幅（透過余白込み）。キャラ不透明部の実表示幅は約88%で、
     * 下限64dp のとき実表示は幅約57dp（概ね60dp級）になる。対応表は仕様書 12.3 参照。
     */
    const val MIN_SIZE_DP = 64
    const val MAX_SIZE_DP = 180

    private fun prefs(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun targetPackage(context: Context): String? =
        prefs(context).getString(KEY_TARGET_PACKAGE, null)?.takeIf { it.isNotBlank() }

    fun targetAppLabel(context: Context): String? =
        prefs(context).getString(KEY_TARGET_APP_LABEL, null)?.takeIf { it.isNotBlank() }

    fun setTargetPackage(context: Context, pkg: String, label: String) {
        prefs(context).edit()
            .putString(KEY_TARGET_PACKAGE, pkg)
            .putString(KEY_TARGET_APP_LABEL, label)
            .apply()
    }

    fun isOperationToastEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_OPERATION_TOAST_ENABLED, true)

    fun setOperationToastEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_OPERATION_TOAST_ENABLED, enabled).apply()
    }

    fun mascotSizeDp(context: Context): Int =
        prefs(context).getInt(KEY_MASCOT_SIZE_DP, DEFAULT_SIZE_DP)
            .coerceIn(MIN_SIZE_DP, MAX_SIZE_DP)

    fun setMascotSizeDp(context: Context, dp: Int) {
        // v3.5.2: 通常サイズを明示的に設定したら最小化は解除する
        // （ピンチ確定と設定スライダーの両方がここを通る）。
        prefs(context).edit()
            .putInt(KEY_MASCOT_SIZE_DP, dp.coerceIn(MIN_SIZE_DP, MAX_SIZE_DP))
            .putBoolean(KEY_SIZE_MINIMIZED, false)
            .apply()
    }

    /**
     * v3.5.2: ダブルタップによるサイズ最小化の状態。最小化中は表示サイズが
     * MIN_SIZE_DP になり、通常サイズ（mascot_size_dp）は保持されたままに
     * なる。もう一度ダブルタップすると通常サイズへ戻る。
     */
    fun isSizeMinimized(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SIZE_MINIMIZED, false)

    fun setSizeMinimized(context: Context, minimized: Boolean) {
        prefs(context).edit().putBoolean(KEY_SIZE_MINIMIZED, minimized).apply()
    }

    /** v3.5.2: 実際に表示するサイズ（最小化中は MIN_SIZE_DP）。 */
    fun effectiveSizeDp(context: Context): Int =
        if (isSizeMinimized(context)) MIN_SIZE_DP else mascotSizeDp(context)

    /** 保存済み位置X(px)。未保存なら -1。 */
    fun posX(context: Context): Int = prefs(context).getInt(KEY_POS_X, -1)

    /** 保存済み位置Y(px)。未保存なら -1。 */
    fun posY(context: Context): Int = prefs(context).getInt(KEY_POS_Y, -1)

    /** 退避中（オーバーレイ非表示・呼び戻し通知表示中）かどうか。 */
    fun isHidden(context: Context): Boolean = prefs(context).getBoolean(KEY_HIDDEN, false)

    fun setHidden(context: Context, hidden: Boolean) {
        prefs(context).edit().putBoolean(KEY_HIDDEN, hidden).apply()
    }

    /**
     * ユーザーが常駐を有効にしたかどうか。
     * START_STICKY でプロセスが再作成されたときに「勝手に復活してよいか」の判定に使う。
     * ユーザーが明示停止した場合は false になり、自動復活しない。
     */
    fun isResidentEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_RESIDENT_ENABLED, false)

    fun setResidentEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_RESIDENT_ENABLED, enabled).apply()
    }

    /**
     * v2.4 機能2: 顕現中に届いた対象アプリ通知を、吹き出し表示後に通知欄から消す。
     * 初期値は ON（本人の選択）。退避中・抑制中はこの設定に関わらず消さない。
     */
    fun isAutoDismissEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_DISMISS_ENABLED, true)

    fun setAutoDismissEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_DISMISS_ENABLED, enabled).apply()
    }

    /**
     * v3.5: 表示コーナー（ホームコーナー）。マスコットの既定位置の隅で、
     * 初回配置と設定画面の「位置を戻す」が従う。既定は右下（従来どおり）。
     * ドラッグで動かした位置は従来どおり別途保存され、この値では上書きしない。
     */
    fun homeCorner(context: Context): Int =
        prefs(context).getInt(KEY_HOME_CORNER, CORNER_BOTTOM_RIGHT)
            .takeIf { it in CORNER_BOTTOM_RIGHT..CORNER_TOP_LEFT } ?: CORNER_BOTTOM_RIGHT

    fun setHomeCorner(context: Context, corner: Int) {
        prefs(context).edit()
            .putInt(KEY_HOME_CORNER, corner.coerceIn(CORNER_BOTTOM_RIGHT, CORNER_TOP_LEFT))
            .apply()
    }

    /**
     * v3.9.0: 四隅配置（仕様書 §64）での現在の隅ID。値域はホームコーナーと
     * 同じ CORNER_* 定数（0=右下 / 1=左下 / 2=右上 / 3=左上）。
     * 保存するのは隅IDだけで、実座標は画面サイズ・本体サイズ・キーボード
     * 状態から毎回計算する（Codex先生の設計回答どおり）。未保存は -1 で、
     * 初回は旧保存座標（pos_x_px / pos_y_px）から最寄りの隅へ変換する。
     */
    fun cornerId(context: Context): Int =
        prefs(context).getInt(KEY_CORNER_ID, -1)
            .takeIf { it in CORNER_BOTTOM_RIGHT..CORNER_TOP_LEFT } ?: -1

    fun setCornerId(context: Context, corner: Int) {
        prefs(context).edit()
            .putInt(KEY_CORNER_ID, corner.coerceIn(CORNER_BOTTOM_RIGHT, CORNER_TOP_LEFT))
            .remove(KEY_POS_X)
            .remove(KEY_POS_Y)
            .apply()
    }

    /** ホームコーナーの表示名（設定画面用）。 */
    fun homeCornerLabel(corner: Int): String = when (corner) {
        CORNER_BOTTOM_LEFT -> "左下"
        CORNER_TOP_RIGHT -> "右上"
        CORNER_TOP_LEFT -> "左上"
        else -> "右下"
    }

    /**
     * v3.5.9: 隅フリックの有効/無効。初期値は有効。無効の間はドラッグ終了時の
     * 隅フリック判定そのものを行わない。
     */
    fun isCornerFlickEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CORNER_FLICK_ENABLED, true)

    fun setCornerFlickEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_CORNER_FLICK_ENABLED, enabled).apply()
    }

    /**
     * v3.6.1: 上部滞在時の半透明化の有効/無効。有効な間、マスコットが
     * 画面上部にアイドル状態で滞在していると本体が半透明になり、下の
     * ウィジェットや文字が読めるようになる（仕様書 §45）。
     * v3.6.2: 初期値を無効（OFF）へ変更した（本人の決定。半透明化は
     * 「マスコットが文字に被る」という誤読ベースの対策だったため）。
     * 既存インストールの保存済み設定値は移行しない（デフォルト変更のみ
     * で、保存値がある端末では従来どおり保存値が使われる）。
     */
    fun isTopFadeEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TOP_FADE_ENABLED, false)

    fun setTopFadeEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_TOP_FADE_ENABLED, enabled).apply()
    }

    /**
     * v3.7.0: 画面コンテンツ自動回避の有効/無効（仕様書 §53）。
     * 初期値は無効（OFF）。ON のときだけ ScreenAvoidanceService が
     * 他アプリの操作要素の矩形を検出し、小窓（吹き出し・ステータス）が
     * それらを避けて配置される。本体は動かさない。実際に効くには、
     * これとは別にユーザーが Android のユーザー補助設定でサービスを
     * 有効化する必要がある。OFF の間は v3.6.8 の挙動と完全に同じ。
     */
    fun isScreenAvoidanceEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SCREEN_AVOIDANCE_ENABLED, false)

    fun setScreenAvoidanceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SCREEN_AVOIDANCE_ENABLED, enabled).apply()
    }

    /**
     * v3.7.2: 詳細診断ログの有効/無効（仕様書 §55）。既定は OFF。
     * OFF の間、通知分類の診断ログ（SpeechListener）には分類結果・
     * ガード理由・タイトル／本文の文字数などのメタデータだけを残し、
     * 通知文面そのものは記録しない。実機での分類切り分け調査のために
     * 本人が明示的に ON にした場合だけ、文面の冒頭もログに含める。
     */
    fun isVerboseDiagLogEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VERBOSE_DIAG_LOG_ENABLED, false)

    fun setVerboseDiagLogEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_VERBOSE_DIAG_LOG_ENABLED, enabled).apply()
    }

    // v3.6.0: 隅ごとの割り当て動作（cornerFlickAction 等）は移動式への
    // 作り直しに伴い削除した（上記ヘッダー参照）。

    // v2.6: 診断トグルのアクセサは削除した（上記ヘッダー参照）。

    // ---------- v3.9.6: ブラウザ完了の既読化（subtask 666） ----------
    // 既読にしたタスクキーを順序付きで永続化する（上限256件、古い順に破棄）。
    // 区切りは制御文字 U+001F（キー自体には現れない）。

    private fun readBrowserTaskIdList(context: Context): MutableList<String> {
        val raw = prefs(context).getString(KEY_READ_BROWSER_TASKS, null)
            ?: return mutableListOf()
        return raw.split('\u001F').filter { it.isNotEmpty() }.toMutableList()
    }

    fun readBrowserTaskIds(context: Context): Set<String> =
        readBrowserTaskIdList(context).toSet()

    fun addReadBrowserTaskIds(context: Context, ids: Collection<String>) {
        if (ids.isEmpty()) return
        val list = readBrowserTaskIdList(context)
        for (id in ids) {
            list.remove(id)
            list.add(id)
        }
        while (list.size > MAX_READ_BROWSER_TASKS) list.removeAt(0)
        prefs(context).edit()
            .putString(KEY_READ_BROWSER_TASKS, list.joinToString("\u001F"))
            .apply()
    }

    /** タスクが再び実行中になったら既読を取り消す（次の完了を再表示するため）。 */
    fun forgetReadBrowserTaskId(context: Context, id: String) {
        val list = readBrowserTaskIdList(context)
        if (list.remove(id)) {
            prefs(context).edit()
                .putString(KEY_READ_BROWSER_TASKS, list.joinToString("\u001F"))
                .apply()
        }
    }

    // ---------- v3.9.15: 未読メッセージの件数（subtask 843） ----------
    /** チャットを開くまで残る未読件数。プロセス再作成後も復元する。 */
    fun unreadMessageCount(context: Context): Int =
        prefs(context).getInt(KEY_UNREAD_MESSAGE_COUNT, 0).coerceAtLeast(0)

    fun setUnreadMessageCount(context: Context, count: Int) {
        prefs(context).edit()
            .putInt(KEY_UNREAD_MESSAGE_COUNT, count.coerceAtLeast(0))
            .apply()
    }
}
