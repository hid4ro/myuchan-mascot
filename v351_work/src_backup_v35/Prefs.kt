package jp.hiromu.myuchan.mascot

import android.content.Context
import org.json.JSONArray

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
 */
object Prefs {
    private const val FILE = "settings"
    private const val KEY_TARGET_PACKAGE = "target_package"
    private const val KEY_MASCOT_SIZE_DP = "mascot_size_dp"
    private const val KEY_POS_X = "pos_x_px"
    private const val KEY_POS_Y = "pos_y_px"
    private const val KEY_HIDDEN = "mascot_hidden"
    private const val KEY_RESIDENT_ENABLED = "resident_enabled"
    private const val KEY_QUICK_MESSAGES = "quick_messages_json"
    private const val KEY_AUTO_SEND_ENABLED = "auto_send_enabled"
    private const val KEY_AUTO_DISMISS_ENABLED = "auto_dismiss_enabled"
    private const val KEY_HOME_CORNER = "home_corner"

    /** v3.5: 表示コーナー（ホームコーナー）の値。初回配置と「位置を戻す」の行き先。 */
    const val CORNER_BOTTOM_RIGHT = 0
    const val CORNER_BOTTOM_LEFT = 1
    const val CORNER_TOP_RIGHT = 2
    const val CORNER_TOP_LEFT = 3

    /**
     * 定型メッセージの初期候補。設定画面で編集できる。
     * v2.2 では5件だったが、v2.4 で本人の指定により31件へ大幅拡充した
     * （挨拶系6 / 実用系12 / 甘え・かまって系7 / えっち系6、順序も指定どおり）。
     */
    val DEFAULT_QUICK_MESSAGES = listOf(
        // 挨拶系
        "おはよう",
        "おやすみ",
        "ただいま",
        "行ってきます",
        "おつかれさま",
        "ありがとう",
        // 実用系
        "ちょっと来て",
        "今の続きをお願い",
        "調べてほしいことがある",
        "明日の予定を教えて",
        "これ覚えておいて",
        "要約して",
        "写真見て",
        "おすすめちょうだい",
        "近くの店を探して",
        "天気を教えて",
        "ニュースを教えて",
        "リマインドして",
        // 甘え・かまって系
        "かまって",
        "暇なんだけど",
        "褒めて",
        "元気が出ない",
        "眠れない",
        "お腹すいた",
        "寂しい",
        // えっち系
        "今日はえっちな気分",
        "もっと煽って",
        "ドキドキさせて",
        "耳元で囁いて",
        "意地悪して",
        "ご褒美ちょうだい"
    )

    /**
     * v2.2〜v2.3 の初期候補5件（移行判定用）。
     * 保存済みリストがこれと完全一致する場合だけ「未編集」とみなし、
     * v2.4 の新リストへ自動置換する。本人が編集したリストは一切変更しない。
     */
    private val LEGACY_DEFAULT_QUICK_MESSAGES = listOf(
        "ちょっと来て",
        "今の続きをお願い",
        "おはよう",
        "おつかれさま",
        "ありがとう"
    )

    const val DEFAULT_SIZE_DP = 180

    /**
     * v2.3: 下限を 100dp → 64dp に引き下げ（本人の希望で「もっと小さく」）。
     * この値はマスコット表示幅（透過余白込み）。キャラ不透明部の実表示幅は約88%で、
     * 下限64dp のとき実表示は幅約57dp（概ね60dp級）になる。対応表は仕様書 12.3 参照。
     */
    const val MIN_SIZE_DP = 64
    const val MAX_SIZE_DP = 320

    private fun prefs(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun targetPackage(context: Context): String? =
        prefs(context).getString(KEY_TARGET_PACKAGE, null)?.takeIf { it.isNotBlank() }

    fun setTargetPackage(context: Context, pkg: String?) {
        prefs(context).edit().putString(KEY_TARGET_PACKAGE, pkg).apply()
    }

    fun mascotSizeDp(context: Context): Int =
        prefs(context).getInt(KEY_MASCOT_SIZE_DP, DEFAULT_SIZE_DP)
            .coerceIn(MIN_SIZE_DP, MAX_SIZE_DP)

    fun setMascotSizeDp(context: Context, dp: Int) {
        prefs(context).edit()
            .putInt(KEY_MASCOT_SIZE_DP, dp.coerceIn(MIN_SIZE_DP, MAX_SIZE_DP))
            .apply()
    }

    /** 保存済み位置X(px)。未保存なら -1。 */
    fun posX(context: Context): Int = prefs(context).getInt(KEY_POS_X, -1)

    /** 保存済み位置Y(px)。未保存なら -1。 */
    fun posY(context: Context): Int = prefs(context).getInt(KEY_POS_Y, -1)

    fun setPosition(context: Context, xPx: Int, yPx: Int) {
        prefs(context).edit().putInt(KEY_POS_X, xPx).putInt(KEY_POS_Y, yPx).apply()
    }

    fun clearPosition(context: Context) {
        prefs(context).edit().remove(KEY_POS_X).remove(KEY_POS_Y).apply()
    }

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
     * 定型メッセージ候補（v2.2）。
     * 文面に任意の文字（改行・引用符など）を含められるよう、JSON配列文字列で保存する。
     * 未保存・破損時は初期候補を返す。空リストも有効な状態として扱う（全削除を許す）。
     * ★v2.4 移行: 保存済みリストが旧初期候補5件と完全一致する場合は「未編集」とみなし、
     * 新初期候補（31件）へ自動で置き換えて保存し直す。本人が1件でも追加・削除・編集・
     * 並べ替えしたリストは一致しないため、そのまま保持される。
     */
    fun quickMessages(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_QUICK_MESSAGES, null)
            ?: return DEFAULT_QUICK_MESSAGES
        return try {
            val array = JSONArray(raw)
            val result = ArrayList<String>(array.length())
            for (i in 0 until array.length()) {
                val item = array.optString(i, "")
                if (item.isNotBlank()) result.add(item)
            }
            if (result == LEGACY_DEFAULT_QUICK_MESSAGES) {
                setQuickMessages(context, DEFAULT_QUICK_MESSAGES)
                DEFAULT_QUICK_MESSAGES
            } else {
                result
            }
        } catch (_: Exception) {
            DEFAULT_QUICK_MESSAGES
        }
    }

    fun setQuickMessages(context: Context, messages: List<String>) {
        val array = JSONArray()
        messages.map { it.trim() }.filter { it.isNotBlank() }.forEach { array.put(it) }
        prefs(context).edit().putString(KEY_QUICK_MESSAGES, array.toString()).apply()
    }

    /**
     * v2.4 機能1: 定型メッセージの自動送信（アクセシビリティ方式）。
     * 強い権限を使うため初期値は OFF。ON でもユーザー補助サービスが無効なら
     * 従来のクリップボード方式にフォールバックする。
     */
    fun isAutoSendEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_SEND_ENABLED, false)

    fun setAutoSendEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_SEND_ENABLED, enabled).apply()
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

    /** ホームコーナーの表示名（設定画面用）。 */
    fun homeCornerLabel(corner: Int): String = when (corner) {
        CORNER_BOTTOM_LEFT -> "左下"
        CORNER_TOP_RIGHT -> "右上"
        CORNER_TOP_LEFT -> "左上"
        else -> "右下"
    }

    // v2.6: 診断トグルのアクセサは削除した（上記ヘッダー参照）。
}
