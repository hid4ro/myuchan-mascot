package jp.hiromu.myuchan.mascot

import android.content.Context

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
 */
object Prefs {
    private const val FILE = "settings"
    private const val KEY_TARGET_PACKAGE = "target_package"
    private const val KEY_MASCOT_SIZE_DP = "mascot_size_dp"
    private const val KEY_POS_X = "pos_x_px"
    private const val KEY_POS_Y = "pos_y_px"
    private const val KEY_HIDDEN = "mascot_hidden"
    private const val KEY_RESIDENT_ENABLED = "resident_enabled"
    private const val KEY_AUTO_DISMISS_ENABLED = "auto_dismiss_enabled"
    private const val KEY_SIZE_MINIMIZED = "size_minimized"
    private const val KEY_HOME_CORNER = "home_corner"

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
