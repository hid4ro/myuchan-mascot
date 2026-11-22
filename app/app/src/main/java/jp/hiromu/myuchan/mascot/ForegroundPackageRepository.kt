package jp.hiromu.myuchan.mascot

/**
 * v3.9.22: 前面アプリのパッケージ名の受け渡し口（subtask 1051、
 * Codex先生の前面抑制の設計回答）。
 *
 * 前面判定の基本経路は MascotService の UsageStatsManager ポーリング
 * だが、約900ms周期のため切り替え直後に遅れが出る。ユーザーが有効に
 * した既存のユーザー補助サービス（ScreenAvoidanceService）が窓の
 * 切り替えイベントで得たフォーカス窓のパッケージ名を、即時経路として
 * ここへ渡す。本文や画面内容は一切読まない／保存しない（パッケージ
 * 名だけ）。データは端末内のメモリ上だけにあり、永続化も外部送信も
 * しない。
 *
 * スレッド: 書き込みはユーザー補助サービスのスレッド、読み取りは
 * MascotService のメインスレッドから行われるため、内部状態は
 * synchronized で保護する。リスナー通知はロックの外で行う
 * （ImeWindowRepository と同じ作り）。
 */
object ForegroundPackageRepository {

    private val lock = Any()
    private var foregroundPackage: String? = null

    /** 前面パッケージが変わったときの通知先（MascotService が登録する）。 */
    @Volatile
    private var listener: (() -> Unit)? = null

    fun setListener(newListener: (() -> Unit)?) {
        listener = newListener
    }

    /** 前面パッケージを差し替える。前回と同じなら通知しない。 */
    fun update(newPackage: String?) {
        val changed = synchronized(lock) {
            if (foregroundPackage == newPackage) {
                false
            } else {
                foregroundPackage = newPackage
                true
            }
        }
        if (changed) listener?.invoke()
    }

    /** 前面パッケージを空にする（ユーザー補助サービスの停止時）。 */
    fun clear() = update(null)

    /** 現在の前面パッケージのスナップショット。 */
    fun snapshot(): String? = synchronized(lock) { foregroundPackage }
}
