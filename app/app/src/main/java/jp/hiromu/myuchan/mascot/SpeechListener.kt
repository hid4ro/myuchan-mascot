package jp.hiromu.myuchan.mascot

import android.app.Notification
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * 設定で選ばれたアプリの通知を受け取り、吹き出し表示のために MascotService へ渡す。
 *
 * v2 での絞り込み（codex_checklist.md の指摘反映）:
 * - 自分自身の通知（FGS通知・呼び戻し通知）は対象外
 * - グループ要約通知は除外（子通知を優先し、二重表示を防ぐ）
 * - 本文抽出は MessagingStyle の最新メッセージ → EXTRA_BIG_TEXT → EXTRA_TEXT → EXTRA_TEXT_LINES の順
 * - 同一キー・同一本文の短時間連投は抑制する
 *
 * v2.4 機能2: 顕現中（表示中・退避でも抑制でもない）に限り、吹き出しへ内容を渡した直後に
 * 元の通知を通知欄から消去する（設定トグル、初期ON）。退避中・抑制中は消去しない
 * （退避中は呼び戻し通知のプレビューで気づける導線を残すため）。
 * 自分で消した通知の onNotificationRemoved は「作業終了」と誤認しないよう、
 * 自己消去キーを記録してサービスへの転送から除外する（機能3の解除条件の再設計）。
 *
 * v2.4.2: 作業中状態の「存在ベース」維持に対応。リスナー接続時と通知削除時に、
 * アクティブ通知の中に対象アプリの処理中系通知が残っているかを確認する。
 * 残っていればサービスへ notifyWorkingAlive を送り、作業中表示（ドット）を維持させる。
 * 通知の削除イベントでも、処理中系が残っている間は解除シグナルを転送しない。
 * なお機能2の自動消去で処理中通知自体が消去されている場合は存在確認では拾えないため、
 * その場合は従来どおりイベント＋サービス側タイマー（120秒）が維持を担う。
 *
 * v3.0: ブラウザカードの存在ベース維持にも対応。リスナー接続時と通知削除時に、
 * アクティブ通知の中にブラウザカードが残っているかを確認し、残っていれば
 * アクション文とともに notifyBrowserAlive を送ってブラウザ状態を維持させる。
 * 削除イベントでは、ブラウザカードが残っている間は解除シグナルを転送しない
 * （ブラウザは最優先状態のため）。
 *
 * v3.6.4: 自動消去と状態解除の見直し（仕様書 §48）。
 * - 自動消去（機能2）は通常メッセージだけを対象にする。ブラウザカードと
 *   ステータス通知は、存在ベース維持の材料になるため消去しない。
 * - 通知の削除は、削除された通知自体の種別ごとに独立して扱う。ブラウザ
 *   カードの削除はブラウザ状態だけ、ステータス通知の削除は作業中状態
 *   だけを解除し、通常メッセージの削除ではどちらの状態も解除しない。
 *   従来の「両状態の一括解除」は、文面が取れず分類できない削除の
 *   フォールバックとしてだけ残る。
 *
 * v3.7.1: 状態カードの定期存在確認（仕様書 §54）。
 * - 従来の存在確認はリスナー接続時と通知削除時だけで、サービス側の
 *   解除タイマー（最後の更新から120秒）は通知イベントが来ないと
 *   延長されなかった。そのため、長い作業でカードが更新されないと
 *   途中でステータス表示が落ちる穴があった。
 * - ブラウザ／ステータス状態がアクティブな間は、45秒間隔で
 *   アクティブ通知を再確認し、カードが残っていれば存在シグナル
 *   （notifyBrowserAlive / notifyWorkingAlive）を再送してタイマーを
 *   延長する。カードが無くなったら再予約せずに止まる。
 * - 自動消去の安全化も入れた。対象アプリのブラウザカードの文面・
 *   形式が変わって現行の分類に一致しなくなると、実行中カードが
 *   通常メッセージ扱いで即時消去され、通知欄に残らない疑いが
 *   実機で出たため、タスクカードらしい語（Browser / ブラウザ /
 *   Running / Completed / Failed / 処理中 / リクエスト）をタイトル
 *   か本文に含む通知は、分類に一致しなくても消去しない。あわせて
 *   分類結果と消去有無をタイトル・本文の冒頭付きで Log.d に残し、
 *   実機で実行中カードの実文面と分類結果を切り分けられるように
 *   した（チャット返信だけを積極的に識別して消す方式は、通知側に
 *   識別材料が無く採らなかった）。
 */
class SpeechListener : NotificationListenerService() {

    /**
     * v2.4.2: リスナー接続時にアクティブ通知を走査し、対象アプリの処理中系通知が
     * 既に出ている場合はサービスへ存在を伝える（プロセス再起動後など、投稿イベントを
     * 取りこぼした状況でも作業中ドットが追随できるようにする）。
     */
    override fun onListenerConnected() {
        super.onListenerConnected()
        // v3.0: ブラウザカードが既に出ている場合はブラウザ状態も復元する
        findActiveBrowserActionText()?.let {
            MascotService.notifyBrowserAlive(this, it)
        }
        if (hasActiveStatusNotification()) {
            MascotService.notifyWorkingAlive(this)
        }
        // v3.7.1: 状態カードが残っている間は定期存在確認も回す（§54）
        ensureAliveRecheck()
    }

    override fun onListenerDisconnected() {
        // v3.7.1: 切断時は定期存在確認を止める（§54）
        stopAliveRecheck()
        super.onListenerDisconnected()
    }

    // --- v3.7.1: 状態カードの定期存在確認（仕様書 §54） ---

    private val aliveHandler = Handler(Looper.getMainLooper())
    private var aliveRecheckScheduled = false
    private val aliveRecheckRunnable = object : Runnable {
        override fun run() {
            aliveRecheckScheduled = false
            val browserText = findActiveBrowserActionText()
            if (browserText != null) {
                MascotService.notifyBrowserAlive(this@SpeechListener, browserText)
            }
            val statusAlive = hasActiveStatusNotification()
            if (statusAlive) {
                MascotService.notifyWorkingAlive(this@SpeechListener)
            }
            // カードが残っている間だけ次回を予約する（無くなれば止まる）
            if (browserText != null || statusAlive) {
                scheduleAliveRecheck()
            }
        }
    }

    private fun scheduleAliveRecheck() {
        if (aliveRecheckScheduled) return
        aliveRecheckScheduled = true
        aliveHandler.postDelayed(aliveRecheckRunnable, ALIVE_RECHECK_INTERVAL_MS)
    }

    /** 状態カードが存在する間だけ、定期存在確認を開始する。 */
    private fun ensureAliveRecheck() {
        if (findActiveBrowserActionText() != null ||
            hasActiveStatusNotification()
        ) {
            scheduleAliveRecheck()
        }
    }

    private fun stopAliveRecheck() {
        aliveHandler.removeCallbacks(aliveRecheckRunnable)
        aliveRecheckScheduled = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName == packageName) return
        val target = Prefs.targetPackage(this) ?: return
        if (sbn.packageName != target) return
        if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val body = extractBody(extras)
        if (title.isEmpty() && body.isEmpty()) return

        // 同一通知の同一本文が短時間に繰り返し来たら抑制する
        val fingerprint = sbn.key + "|" + title + "|" + body
        val now = System.currentTimeMillis()
        if (fingerprint == lastFingerprint && now - lastPostedAtMs < DEDUPE_WINDOW_MS) return
        lastFingerprint = fingerprint
        lastPostedAtMs = now

        MascotService.showSpeech(this, title, body)
        // v2.4 機能2: 内容を取り込んだ後でのみ消去する（順序が重要。
        // ステータスの維持はサービス側の状態として保持されるため、
        // ここで通知を消しても作業中表示は終わらない）
        // v3.6.4: 自動消去は通常メッセージだけに限定する。ブラウザ
        // カードとステータス通知は、存在ベースの状態維持（アクティブ
        // 通知の残存確認）の材料になるため消去しない（仕様書 §48）。
        // 分類はサービス側 handleSpeech と同じ順（ブラウザ→ステータス
        // →通常）・同じ関数を使う。
        val isBrowser = MascotService.isBrowserNotification(title, body)
        val isStatus = MascotService.isStatusNotification(title, body)
        val kind = when {
            isBrowser -> "browser"
            isStatus -> "status"
            else -> "normal"
        }
        var dismissed = false
        var guarded = false
        if (!isBrowser && !isStatus) {
            // v3.7.1: 自動消去の安全化（§54）。タスクカードらしい語を
            // 含む通知は、分類に一致しなくても消去しない（実行中
            // カードの文面・形式が変わって通常扱いで消える事故の防止）
            if (looksLikeTaskCard(title, body)) {
                guarded = true
            } else {
                dismissed = maybeAutoDismiss(sbn)
            }
        } else {
            // v3.7.1: 状態カードが出ている間は定期存在確認を回し、
            // サービス側の解除タイマー（120秒）を延長し続ける（§54）
            ensureAliveRecheck()
        }
        // v3.7.1: 診断ログ（§54）。分類結果と消去有無を、タイトルと
        // 本文の冒頭付きで残す（実機で実行中カードの実文面と分類
        // 結果を切り分けるため）
        Log.d(
            "SpeechListener",
            "notify kind=$kind dismissed=$dismissed guarded=$guarded" +
                " title=${title.take(30)} body=${body.take(30)}"
        )
    }

    /**
     * v3.7.1: タスクカードらしい語をタイトルか本文に含むか（自動消去の
     * 安全ガード、仕様書 §54）。ブラウザ／ステータスの分類に一致しない
     * 実行中・完了カードを取りこぼして消さないための除外判定で、
     * 英語の語は大文字小文字を区別しない。
     */
    private fun looksLikeTaskCard(title: String, body: String): Boolean {
        if (TASK_CARD_GUARD_WORDS.any { title.contains(it) || body.contains(it) }) {
            return true
        }
        return TASK_CARD_GUARD_WORDS_EN.any {
            title.contains(it, ignoreCase = true) ||
                body.contains(it, ignoreCase = true)
        }
    }

    /**
     * v2.4 機能2: 顕現中のみ、対象アプリの通知を通知欄から消去する。
     * 消去したキーは自己消去として記録し、直後に届く onNotificationRemoved を
     * 「作業終了シグナル」としてサービスへ転送しないようにする。
     * v3.6.4: 呼び出し側（onNotificationPosted）で通常メッセージだけに
     * 絞ってから呼ばれる。ブラウザカード・ステータス通知はここへ来ない。
     * v3.7.1: 実際に消去したら true を返す（診断ログ用。§54）。
     */
    private fun maybeAutoDismiss(sbn: StatusBarNotification): Boolean {
        if (!Prefs.isAutoDismissEnabled(this)) return false
        if (!MascotService.shouldAutoDismiss(this)) return false
        val key = sbn.key ?: return false
        synchronized(selfDismissedKeys) {
            selfDismissedKeys[key] = System.currentTimeMillis()
        }
        return try {
            cancelNotification(key)
            true
        } catch (_: Exception) {
            // 消せなかった場合は記録を取り消す（通常の削除として扱わせる）
            synchronized(selfDismissedKeys) {
                selfDismissedKeys.remove(key)
            }
            false
        }
    }

    /** 自己消去キーなら消費して true を返す。古い記録はこのタイミングで掃除する。 */
    private fun consumeSelfDismissed(key: String?): Boolean {
        if (key == null) return false
        val now = System.currentTimeMillis()
        synchronized(selfDismissedKeys) {
            val iterator = selfDismissedKeys.entries.iterator()
            while (iterator.hasNext()) {
                if (now - iterator.next().value > SELF_DISMISS_TTL_MS) iterator.remove()
            }
            return selfDismissedKeys.remove(key) != null
        }
    }

    /**
     * 対象アプリの通知が削除されたらサービスへ伝える。
     * 「処理中です」系の通知が消える = 処理完了の目安として、作業中表示の解除に使う。
     * （ユーザーが手動で消した場合も解除されるが、表示上のヒューリスティクスとして許容する）
     * ★v2.4: 機能2で自分が消した通知はここで消費し、終了シグナルとして転送しない。
     * ステータスは通常通知の到着かタイムアウト（サービス側 120秒）で解除される。
     * ★v2.4.2: 削除後もアクティブ通知に処理中系が残っている場合は解除せず、
     * 代わりに存在シグナル（notifyWorkingAlive）を送って作業中表示を維持する。
     * 無関係な通知の削除で作業中表示が落ちる事故を防ぐための存在ベース化。
     * ★v3.6.4: 削除された通知自体を分類し、種別ごとに独立して解除する
     * （仕様書 §48）。従来は「ブラウザもステータスも残っていない」削除
     * すべてが両状態の一括解除になり、通常メッセージの削除でもブラウザ・
     * 作業中の表示が落ちていた。ブラウザカードの削除はブラウザだけ、
     * ステータス通知の削除は作業中だけを対象にし、他方の状態には触らない。
     * 通常メッセージの削除ではどちらの状態も解除しない。文面が取れず
     * 分類できない削除だけは、従来どおり残存ベース＋一括解除に落とす。
     */
    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName == packageName) return
        val target = Prefs.targetPackage(this) ?: return
        if (sbn.packageName != target) return
        if (consumeSelfDismissed(sbn.key)) return
        // v3.6.4: 削除された通知の文面を取り、投稿時と同じ分類関数で分ける
        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)
            ?.toString()?.trim().orEmpty()
        val body = if (extras != null) extractBody(extras) else ""
        when {
            MascotService.isBrowserNotification(title, body) -> {
                // ブラウザカードの削除: ブラウザ状態だけを対象にする。
                // 別のブラウザカードが残っていれば維持し、無ければ
                // ブラウザだけを解除する（作業中が生きていれば表示は
                // 作業中へ戻る。作業中状態には触らない）。
                val rest = findActiveBrowserActionText()
                if (rest != null) {
                    MascotService.notifyBrowserAlive(this, rest)
                } else {
                    MascotService.notifyBrowserRemoved(this)
                }
            }
            MascotService.isStatusNotification(title, body) -> {
                // ステータス通知の削除: 作業中状態だけを対象にする。
                if (hasActiveStatusNotification()) {
                    MascotService.notifyWorkingAlive(this)
                } else {
                    MascotService.notifyWorkingRemoved(this)
                }
            }
            title.isEmpty() && body.isEmpty() -> {
                // 文面が取れず分類できない削除は、従来どおり残存ベースで
                // 判定する（残っていれば維持、無ければ一括解除）
                val browserText = findActiveBrowserActionText()
                if (browserText != null) {
                    MascotService.notifyBrowserAlive(this, browserText)
                    return
                }
                if (hasActiveStatusNotification()) {
                    MascotService.notifyWorkingAlive(this)
                    return
                }
                MascotService.notifyNotificationRemoved(this)
            }
            else -> {
                // 通常メッセージの削除では、どちらの状態も解除しない
            }
        }
    }

    /**
     * v3.0: アクティブ通知の中に対象アプリのブラウザカードが残っていれば、
     * そのアクション文を返す。判定は MascotService.isBrowserNotification を
     * 共用し、投稿イベントの判定と食い違わないようにする。
     * 取得に失敗した場合は null（ブラウザ状態はイベント＋サービス側タイマーで維持する）。
     */
    private fun findActiveBrowserActionText(): String? {
        val target = Prefs.targetPackage(this) ?: return null
        val actives = try {
            activeNotifications
        } catch (_: Exception) {
            null
        } ?: return null
        for (sbn in actives) {
            if (sbn.packageName != target) continue
            if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
            val extras = sbn.notification?.extras ?: continue
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val body = extractBody(extras)
            if (title.isEmpty() && body.isEmpty()) continue
            if (MascotService.isBrowserNotification(title, body)) {
                return MascotService.browserActionText(title, body)
            }
        }
        return null
    }

    /**
     * v2.4.2: アクティブ通知の中に、対象アプリの「状態」通知（処理中系）が
     * 残っているかどうか。判定は MascotService の厳格化版（短文＋状態フレーズ文型）を
     * 共用し、投稿イベントの判定と食い違わないようにする。
     * 取得に失敗した場合は false（＝従来のイベントベースの解除にフォールバック）。
     */
    private fun hasActiveStatusNotification(): Boolean {
        val target = Prefs.targetPackage(this) ?: return false
        val actives = try {
            activeNotifications
        } catch (_: Exception) {
            null
        } ?: return false
        for (sbn in actives) {
            if (sbn.packageName != target) continue
            if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
            val extras = sbn.notification?.extras ?: continue
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val body = extractBody(extras)
            if (title.isEmpty() && body.isEmpty()) continue
            if (MascotService.isStatusNotification(title, body)) return true
        }
        return false
    }

    private fun extractBody(extras: Bundle): String {
        // MessagingStyle: 履歴ではなく最新メッセージだけを採る
        try {
            @Suppress("DEPRECATION")
            val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            if (!messages.isNullOrEmpty()) {
                val last = messages.lastOrNull() as? Bundle
                val text = last?.getCharSequence("text")?.toString()?.trim().orEmpty()
                if (text.isNotEmpty()) return text
            }
        } catch (_: Exception) {
        }
        var body = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        if (body.isEmpty()) {
            body = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        }
        if (body.isEmpty()) {
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            if (!lines.isNullOrEmpty()) {
                body = lines.joinToString("\n") { it.toString() }.trim()
            }
        }
        return body
    }

    companion object {
        private const val DEDUPE_WINDOW_MS = 10_000L

        /** v3.7.1: 状態カードの定期存在確認の間隔（§54）。サービス側の
         *  解除タイマー（120秒）より十分短く取る。 */
        private const val ALIVE_RECHECK_INTERVAL_MS = 45_000L

        /** v3.7.1: 自動消去の安全ガードに使うタスクカードらしい語（§54）。 */
        private val TASK_CARD_GUARD_WORDS =
            listOf("ブラウザ", "処理中", "リクエスト")

        /** v3.7.1: 同上（英語の語。大文字小文字を区別せずに照合する）。 */
        private val TASK_CARD_GUARD_WORDS_EN =
            listOf("Browser", "Running", "Completed", "Failed")

        /** 自己消去キーの保持期間。これを過ぎた記録は削除イベントと対応付けない。 */
        private const val SELF_DISMISS_TTL_MS = 120_000L

        @Volatile
        private var lastFingerprint: String? = null

        @Volatile
        private var lastPostedAtMs: Long = 0L

        /** v2.4: 機能2で自分が消去した通知キーと消去時刻。再投稿と区別するため時刻付き。 */
        private val selfDismissedKeys = HashMap<String, Long>()
    }
}
