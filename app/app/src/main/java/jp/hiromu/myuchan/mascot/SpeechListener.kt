package jp.hiromu.myuchan.mascot

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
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
 *
 * v3.7.2: Codex完成品レビューの指摘への対応（仕様書 §55）。
 * - 通知分類を4状態（BROWSER／WORKING／NORMAL／UNKNOWN_TASK）にし、
 *   分類結果を Intent の extra で MascotService へ伝える。従来は
 *   showSpeech が無条件に送られ、サービス側にガード相当の分岐が
 *   無かったため、分類不能のタスク通知が通常メッセージとして処理
 *   され、作業中・ブラウザ状態を両方解除して吹き出しにも出ていた。
 *   UNKNOWN_TASK は、消去しない・吹き出しに出さない・既存の状態を
 *   変更しない。45秒の存在確認の対象にも含め、カードが残っている
 *   間は確認ループを維持する（存在シグナル自体は送らない＝状態を
 *   強制的に ON にはしない）。
 * - 診断ログは通常時メタデータ（分類・消去有無・ガード理由・
 *   タイトル／本文の文字数）のみとし、文面の冒頭記録は設定
 *   「詳細診断ログ（通常はOFF）」を明示的に ON にした時だけにする。
 * - 存在確認は「存在／不在／取得失敗」の3状態を区別する。取得失敗
 *   の時は不在扱いせず、定期確認は次回を再予約してループを続け、
 *   削除イベント経路でも状態を解除しない。
 *
 * v3.7.3: 分類一元化の残りを仕上げた（仕様書 §56）。v3.7.2 の一元化は
 * 投稿経路だけで、存在確認（接続時・45秒定期確認）と削除経路には
 * isBrowserNotification／isStatusNotification の独立判定が残っており、
 * 両方に一致するカード（例: タイトル「Browser」・本文「Processing」）
 * がブラウザと作業中に二重計上される穴が Codex の再レビューで指摘
 * された。本バージョンではアクティブ通知の走査を scanActiveStateCards
 * に一本化し、1枚のカードを classifyNotification の結果で1つの分類
 * だけに数える。削除経路も削除された通知の分類で分岐し、対応する
 * 状態だけを解除する。
 *
 * v3.8: 存在確認の世代管理と監視の後片付け（仕様書 §57）。
 * - 削除イベントと定期確認に世代番号（stateScanGen）を持たせ、走査
 *   結果をシグナルとして適用する直前に照合する。取得と適用の間に
 *   別の削除・確認が割り込んでいたら、その結果は古いものとして
 *   捨てる（現在のコールバックはメインスレッドで直列化されている
 *   ため、世代がずれること自体は無い。照合は構造として置く）。
 * - 削除経路で「状態カードが1枚も残っていない」ことが確定したら、
 *   定期存在確認（45秒ループ）もその場で止める。従来はループ自身の
 *   次回走査まで止まらなかった。
 *
 * v3.8.1: 特殊タグ分類の入口一元化（仕様書 §58、P1-2）。
 * - 分類（MascotService.classifyNotification）が有効な文頭の特殊
 *   タグ（承認待ち／承認終了／ダウンロード完了）を文面分類より先に
 *   判定するようになり、KIND_SPECIAL が追加された。本文にタスク
 *   カードらしい語を含んでいても特殊タグ処理へ届く。
 * - KIND_SPECIAL は制御系として扱う: 自動消去しない、状態カード
 *   としての存在確認の対象にしない、削除でも状態を解除しない
 *   （削除経路の else 節で従来どおり読み捨てる）。
 *
 * v3.9.19: リスナーの再接続・健全性チェック（subtask 936、933 の
 * 再調査 §3／§6.1 の是正）。従来は接続状態の記録も requestRebind
 * の呼び出しも無く、アプリ更新や OS 側の切断でリスナーが外れると
 * 通知が無言で届かなくなり、グロー全種と吹き出しが止まっていた。
 * - 接続／切断を companion の状態（isListenerConnected）へ記録する。
 * - 切断時はその場で requestRebind を要求する。
 * - MascotService の起動時・開始時と前面ポーリング（5分に間引き）
 *   から ensureListenerConnection が呼ばれ、許可済みなのに未接続
 *   なら requestRebind を要求する。未許可の場合は試みても効かない
 *   ため何もしない（許可は端末側の操作でのみ変わる）。
 */
class SpeechListener : NotificationListenerService() {

    /**
     * v2.4.2: リスナー接続時にアクティブ通知を走査し、対象アプリの処理中系通知が
     * 既に出ている場合はサービスへ存在を伝える（プロセス再起動後など、投稿イベントを
     * 取りこぼした状況でも作業中ドットが追随できるようにする）。
     */
    override fun onListenerConnected() {
        super.onListenerConnected()
        // v3.9.19: 接続状態を記録する（subtask 936）。健全性チェック
        // （ensureListenerConnection）が未接続の検知に使う。
        isListenerConnected = true
        lastListenerConnectedAtMs = System.currentTimeMillis()
        // v3.9.22 再々レビュー修正（subtask 1084、P2・988）: 接続中の
        // インスタンスを保持する。MascotService が後から起動した時に
        // 再走査を促す入口（rescanBrowserActionRequests）が使う。
        connectedInstance = this
        // v3.7.2: 取得失敗は「カード無し」と区別する（§55）。失敗時は
        // 状態に触らず、定期存在確認だけ予約して後の確認に委ねる。
        val actives = fetchActiveNotifications()
        if (actives == null) {
            // v3.9.22 レビュー4回目修正（subtask 1092、P2・988）:
            // 対応必須の復元も未完了として保持する。従来は取得失敗で
            // 復元自体が抜け落ち、取得が回復しても（定期存在確認は
            // 対応必須を復元しないため）要求が戻らなかった。
            browserActionRestorePending = true
            scheduleAliveRecheck()
            return
        }
        // v3.0: ブラウザカードが既に出ている場合はブラウザ状態も復元する
        // v3.7.3: 走査は分類ベースに一本化（§56）。1枚のカードは1つの
        // 分類だけに数え、ブラウザカードを作業中の存在確認に重複計上
        // しない。
        val cards = scanActiveStateCards(actives)
        val browserText = cards.browserActionText
        if (browserText != null) {
            MascotService.notifyBrowserAlive(this, browserText)
        }
        if (cards.workingAlive) {
            MascotService.notifyWorkingAlive(this)
        }
        // v3.9.22 レビュー修正（subtask 1076）: ブラウザ対応必須の状態も
        // 復元する。残っている対応必須通知は再生演出なしで登録し直し、
        // 明示的な終了タグが残っていれば照合して解除する。通知が
        // 残っていないことだけでは解決扱いにしない（状態カードの
        // 復元とは別に、要求の集合そのものを組み直す）。
        restoreBrowserActionRequests(actives)
        // v3.9.22 レビュー4回目修正（subtask 1092、P2・988）: 取得
        // できた時点の復元が済んだため、未完了の保持を下ろす
        browserActionRestorePending = false
        // v3.7.1: 状態カードが残っている間は定期存在確認も回す（§54）
        // v3.7.2: UNKNOWN_TASK カードもループ維持の対象に含める（§55）
        if (cards.hasAnyStateCard) {
            scheduleAliveRecheck()
        }
    }

    override fun onListenerDisconnected() {
        // v3.7.1: 切断時は定期存在確認を止める（§54）
        stopAliveRecheck()
        // v3.9.22 再々レビュー修正（subtask 1084、P2・988）: 接続中
        // インスタンスの保持を外す（自分が保持対象の場合だけ）。
        if (connectedInstance === this) connectedInstance = null
        // v3.9.19: 接続状態を落とし、その場で再バインドを要求する
        // （subtask 936）。OS が自動で再バインドしない切断（アプリ
        // 更新直後など）では、要求しない限り通知が届かないままに
        // なる。許可が取り消されている場合は有効リストに自コンポー
        // ネントが無いため requestRebind は効かず、端末側の許可
        // 状態は変わらない。
        isListenerConnected = false
        try {
            NotificationListenerService.requestRebind(
                ComponentName(this, SpeechListener::class.java)
            )
        } catch (_: Exception) {
        }
        super.onListenerDisconnected()
    }

    // --- v3.7.1: 状態カードの定期存在確認（仕様書 §54） ---

    private val aliveHandler = Handler(Looper.getMainLooper())
    private var aliveRecheckScheduled = false

    /**
     * v3.8: 存在確認の世代番号（仕様書 §57）。削除イベントと定期確認の
     * たびに進める。取得した走査結果をシグナルとして適用する直前に
     * 世代を照合し、その間に別の削除・確認が割り込んでいたら、その
     * 結果は古いものとして捨てる。現在の実装ではリスナーのコール
     * バックはメインスレッドで直列化されているため世代がずれることは
     * 無いが、適用直前の照合を構造として置くことで、将来取得が非同期
     * 化されても「遅れて返った確認結果で新しい状態を壊す」経路が
     * 成立しないようにする。
     */
    private var stateScanGen = 0
    private val aliveRecheckRunnable = object : Runnable {
        override fun run() {
            aliveRecheckScheduled = false
            // v3.8: 世代を採ってから取得し、適用直前に照合する（§57）
            val gen = ++stateScanGen
            // v3.7.2: 取得失敗は不在と区別し、不在扱いせず次回を再予約
            // してループを続ける（§55）。シグナルは送らない。
            val actives = fetchActiveNotifications()
            if (actives == null) {
                scheduleAliveRecheck()
                return
            }
            // v3.7.3: 走査は分類ベースに一本化（§56）。1枚のカードは
            // 1つの分類だけに数えるため、ブラウザカードの存在で作業中
            // シグナルまで送ることはない。
            val cards = scanActiveStateCards(actives)
            // v3.8: 取得と適用の間に別の削除・確認が割り込んでいたら、
            // この結果は古いのでシグナルには使わない（§57）。ループの
            // 継続判断は最新の走査が担うため、ここでは再予約だけする。
            if (gen != stateScanGen) {
                scheduleAliveRecheck()
                return
            }
            val browserText = cards.browserActionText
            if (browserText != null) {
                MascotService.notifyBrowserAlive(this@SpeechListener, browserText)
            }
            if (cards.workingAlive) {
                MascotService.notifyWorkingAlive(this@SpeechListener)
            }
            // v3.9.22 レビュー4回目修正（subtask 1092、P2・988）:
            // 対応必須の復元が未完了のままなら、取得できたこの回で
            // 一度照合する。復元は投稿時刻の時系列で組み直すため、
            // 繰り返し走っても状態は壊れない。
            if (browserActionRestorePending) {
                restoreBrowserActionRequests(actives)
                browserActionRestorePending = false
            }
            // カードが残っている間だけ次回を予約する（無くなれば止まる）。
            // v3.7.2: UNKNOWN_TASK カードも維持対象に含める。ただし存在
            // シグナルは送らない（状態を強制的に ON にはしない）。
            // v3.9.22 レビュー4回目修正（subtask 1092、P2・988）:
            // 復元が未完了の間もループを止めない（次に取得できた回で
            // 照合するため）。
            if (cards.hasAnyStateCard || browserActionRestorePending) {
                scheduleAliveRecheck()
            }
        }
    }

    private fun scheduleAliveRecheck() {
        if (aliveRecheckScheduled) return
        aliveRecheckScheduled = true
        aliveHandler.postDelayed(aliveRecheckRunnable, ALIVE_RECHECK_INTERVAL_MS)
    }

    /**
     * 状態カード（UNKNOWN_TASK を含む）が存在する間だけ、定期存在確認を
     * 開始する。v3.7.2: 取得に失敗した場合は「不在」と断定できないため、
     * 確認を開始して後の回に委ねる（§55）。
     */
    private fun ensureAliveRecheck() {
        val actives = fetchActiveNotifications()
        if (actives == null) {
            scheduleAliveRecheck()
            return
        }
        if (scanActiveStateCards(actives).hasAnyStateCard) {
            scheduleAliveRecheck()
        }
    }

    private fun stopAliveRecheck() {
        aliveHandler.removeCallbacks(aliveRecheckRunnable)
        aliveRecheckScheduled = false
    }

    /**
     * v3.9.22 レビュー5回目修正（subtask 1097、P2-1・988）: 状態カードが
     * 1枚も残っていないことが確定しても、ブラウザ対応必須の復元が
     * 未完了の間は定期存在確認を止めない。完了・削除処理が「通常の
     * 状態カードなし」と判定して予約を取り消すと、取得が回復しても
     * 復元を照合する機会が無くなる。定期存在確認の次回実行が、取得
     * できた時点で復元を走らせてフラグを下ろす。
     */
    private fun stopAliveRecheckUnlessRestorePending() {
        if (!browserActionRestorePending) stopAliveRecheck()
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
        // v3.9.22 レビュー8回目修正（subtask 1118、P2）: その通知が
        // 一度削除された場合は、onNotificationRemoved 側でスロット
        // を空けるため、削除後の再投稿はここを通る（削除→再投稿を
        // 繰り返しとみなさない）。
        val fingerprint = sbn.key + "|" + title + "|" + body
        val now = System.currentTimeMillis()
        if (fingerprint == lastFingerprint && now - lastPostedAtMs < DEDUPE_WINDOW_MS) return
        lastFingerprint = fingerprint
        lastPostedAtMs = now
        // v3.9.22 レビュー9回目修正（subtask 1124、P2-1）: スロットを
        // 占めた通知のキーも記録する（削除時の解除はキーで照合する）
        lastPostedKey = sbn.key

        // v3.7.2: 分類をここで一元的に確定し、結果を Intent の extra で
        // MascotService へ伝える（仕様書 §55）。従来は showSpeech が
        // 無条件に送られ、分類不能のタスク通知がサービス側で通常
        // メッセージとして処理されていた（状態の両解除＋吹き出し表示）。
        val kind = MascotService.classifyNotification(title, body)
        // v3.9.22 レビュー9回目修正（subtask 1124、P2-1・988）:
        // 開始通知と分類できたキーを投稿時点で記録する。削除時は
        // 文面の再分類が失敗し得るため、削除された通知が開始通知
        // だったかはこの記録で照合する（onNotificationRemoved）。
        if (kind == MascotService.KIND_BROWSER_ACTION ||
            (kind == MascotService.KIND_SPECIAL &&
                MascotService.parseBrowserActionStart(title, body) != null)
        ) {
            recordPostedBrowserActionKey(sbn.key)
        }
        if (kind == MascotService.KIND_BROWSER_COMPLETED) {
            deliverBrowserCompletion(sbn)
        } else if (kind == MascotService.KIND_BROWSER_FAILED) {
            // v3.9.22 (subtask 989): 失敗・キャンセル・タイムアウトは、
            // 表示や状態には出さず、同じタスクのブラウザ対応必須の
            // 解除信号としてだけサービスへ渡す
            deliverBrowserFailure(sbn)
        } else {
            if (kind == MascotService.KIND_BROWSER && MascotService.isBrowserProgress(body)) {
                // 実行中通知で通知枠の再利用を判定し、通知キーによる履歴だけを解く。
                completedBrowserTasks.remove(browserNotificationKey(sbn))
                // v3.9.6: 再実行が始まったタスクは既読も取り消す（subtask 666）
                Prefs.forgetReadBrowserTaskId(this, browserNotificationKey(sbn))
            }
            // v3.9.22 レビュー修正（subtask 1076）: 対応必須の解除信号
            // としての再開判定は、明示的な再開信号（「再開」/ resumed）
            // の場合だけに限る。"Browser" や "Waiting for user input"
            // のような状態文（isBrowserProgress）だけでは解除しない。
            if (kind == MascotService.KIND_BROWSER &&
                MascotService.isBrowserResumeSignal(title, body)
            ) {
                browserTaskId(sbn)?.let {
                    // v3.9.22 レビュー4回目修正（subtask 1092、P1）:
                    // ライブ経路でも解決通知の投稿時刻を渡す
                    MascotService.notifyBrowserActionResolved(
                        this, "task:${sbn.packageName}:$it", sbn.postTime
                    )
                }
            }
            // v3.9.22 (subtask 988): 対応必須の要求をタスクへひもづける
            // ため、通知から読めたタスクIDも一緒に渡す
            val speechTaskId = if (kind == MascotService.KIND_BROWSER_ACTION) {
                browserTaskId(sbn)
            } else {
                null
            }
            // v3.9.22 レビュー4回目修正（subtask 1092、P1・988）:
            // 開始通知の投稿時刻も渡す（ライブ登録の開始時刻を投稿
            // 時刻にそろえ、再接続の走査と同じ時系列で照合するため）
            // v3.9.22 レビュー6回目修正（subtask 1103、P1・988/989）:
            // 通知のキーも渡す。AOSP では同じ通知の更新でも新しい
            // postTime が付くため、回の同一性はキーで判定する
            MascotService.showSpeech(
                this, title, body, kind, speechTaskId, sbn.postTime, sbn.key
            )
        }
        // v2.4 機能2: 内容を取り込んだ後でのみ消去する（順序が重要。
        // ステータスの維持はサービス側の状態として保持されるため、
        // ここで通知を消しても作業中表示は終わらない）
        // v3.6.4: 自動消去は通常メッセージだけに限定する。ブラウザ
        // カードとステータス通知は、存在ベースの状態維持（アクティブ
        // 通知の残存確認）の材料になるため消去しない（仕様書 §48）。
        // v3.7.2: UNKNOWN_TASK も消去しない（分類不能のタスクカードを
        // 守る。v3.7.1 の looksLikeTaskCard ガードを分類へ統合した）。
        var dismissed = false
        var guarded = false
        when (kind) {
            MascotService.KIND_NORMAL -> {
                dismissed = maybeAutoDismiss(sbn)
            }
            MascotService.KIND_UNKNOWN_TASK -> {
                guarded = true
                // カードが残る間は定期存在確認の対象にする（§55）
                ensureAliveRecheck()
            }
            MascotService.KIND_BROWSER_COMPLETED, MascotService.KIND_SPECIAL,
            MascotService.KIND_BROWSER_ACTION, MascotService.KIND_BROWSER_FAILED -> {
                // 成功・制御・対応必須・失敗通知は通知欄に残す。
                // 実行中カードにも数えない（対応必須は専用カテゴリとして
                // サービス側の状態だけで保持する。v3.9.22、subtask 988）
            }
            else -> {
                // ブラウザ／ステータス: 状態カードが出ている間は定期
                // 存在確認を回し、サービス側の解除タイマー（120秒）を
                // 延長し続ける（§54）
                ensureAliveRecheck()
            }
        }
        // v3.7.2: 診断ログ（§55）。通常時は分類結果・消去有無・ガード
        // 理由・タイトル／本文の文字数だけのメタデータに留める。
        // 文面そのものの記録は、設定「詳細診断ログ（通常はOFF）」を
        // 明示的に ON にした時だけ（実機での分類切り分け調査用）。
        if (Prefs.isVerboseDiagLogEnabled(this)) {
            Log.d(
                "SpeechListener",
                "notify kind=${MascotService.kindName(kind)}" +
                    " dismissed=$dismissed guarded=$guarded" +
                    " title=${title.take(30)} body=${body.take(30)}"
            )
        } else {
            Log.d(
                "SpeechListener",
                "notify kind=${MascotService.kindName(kind)}" +
                    " dismissed=$dismissed guarded=$guarded" +
                    " titleLen=${title.length} bodyLen=${body.length}"
            )
        }
    }

    private fun deliverBrowserCompletion(sbn: StatusBarNotification) {
        val taskId = browserTaskId(sbn)
        val key = if (taskId == null) browserNotificationKey(sbn) else "task:${sbn.packageName}:$taskId"
        // v3.9.22 レビュー5回目修正（subtask 1097、P2-2・989/1050）:
        // 初回完了は、時刻付きの完了Intentの中で解除と完了演出を一緒に
        // 処理する。サービス側 ACTION_BROWSER_COMPLETED は、完了通知の
        // 投稿時刻で対応必須を解除してから演出（完了ホップ）を判定する
        // ため、ここでは解除専用Intentを先行させない。従来は初回でも
        // 解除だけを別Intentで先に送っており、最後の対応必須が解けた
        // ときに、その解除が予約した到着リリースの再評価
        // （reevaluatePendingArrivalReleaseOnUrgentCleared の post）が
        // 完了Intentのホップより先に走って保留を消費し、後からホップ
        // が重なる経路があった。1つのIntent内なら、再評価の post が
        // 走る時点でホップ側の browserCompletionPlaying が立っており、
        // 保留はホップ終了時の再試行へ回る。
        // 演出を省く重複完了の時だけ、解除専用Intentを送る（レビュー
        // 4回目修正（subtask 1092、P2・989）の「要求の解除は完了演出
        // の重複防止・既読化とは独立に処理する」は重複側で維持される:
        // 完了履歴にタスクIDが残っていても、新しい要求の解除は届く。
        // 解除は通知の投稿時刻で照合するため、投稿時刻より後に始まった
        // 要求はサービス側で解除されない）。
        if (!completedBrowserTasks.add(key)) {
            if (taskId != null) {
                MascotService.notifyBrowserActionResolved(this, key, sbn.postTime)
            }
            return
        }
        if (completedBrowserTasks.size > MAX_COMPLETED_BROWSER_TASKS) {
            completedBrowserTasks.remove(completedBrowserTasks.first())
        }
        val cards = fetchActiveNotifications()?.let { actives ->
            scanActiveStateCards(actives, completed = sbn, completedTaskId = taskId)
        }
        // v3.9.22 レビュー5回目修正（subtask 1097、P2-1・988）: 対応必須
        // の復元が未完了の間は、状態カードなしと判定しても定期存在
        // 確認の予約を取り消さない
        if (cards != null && !cards.hasAnyStateCard) stopAliveRecheckUnlessRestorePending()
        MascotService.notifyBrowserCompleted(
            this, cards?.let { it.browserActionText.orEmpty() }, key, sbn.postTime
        )
    }

    /**
     * v3.9.22 (subtask 989): 失敗・キャンセル・タイムアウトのカードを、
     * 同じタスクのブラウザ対応必須の解除信号としてサービスへ渡す。
     * タスクIDが読めないカードは、どの要求の話か特定できないため送らない。
     */
    private fun deliverBrowserFailure(sbn: StatusBarNotification) {
        val taskId = browserTaskId(sbn) ?: return
        // v3.9.22 レビュー4回目修正（subtask 1092、P1）: ライブ経路でも
        // 解決通知の投稿時刻を渡す（投稿後に始まった要求を巻き込まない）
        MascotService.notifyBrowserActionResolved(
            this, "task:${sbn.packageName}:$taskId", sbn.postTime
        )
    }

    private fun browserNotificationKey(sbn: StatusBarNotification): String = "notification:${sbn.key}"

    private fun browserTaskId(sbn: StatusBarNotification): String? {
        val extras = sbn.notification?.extras ?: return null
        for (field in listOf("task_id", "taskId")) {
            @Suppress("DEPRECATION")
            val value = extras.get(field)
            val id = when (value) {
                is String -> value.trim().takeIf { it.isNotEmpty() }
                is Int, is Long -> value.toString()
                else -> null
            }
            if (id != null) return id
        }
        return null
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
     * ★v3.7.2: 残存確認の取得に失敗した場合は「残っていない」と扱わず、
     * どの状態も解除しない（仕様書 §55）。従来は取得失敗が null／false
     * に潰れて不在と解釈され、状態が早期に解除される穴があった。
     * UNKNOWN_TASK の削除も、従来どおりどちらの状態も解除しない
     * （else 節。投稿時の分類と対称）。
     * ★v3.7.3: 分岐と残存確認を classifyNotification ベースに統一した
     * （仕様書 §56）。v3.7.2 までは isBrowserNotification／
     * isStatusNotification の独立判定で分岐しており、両方に一致する
     * カード（タイトル「Browser」・本文「Processing」）の削除では
     * ブラウザ分岐だけが実行され、作業中状態がサービス側タイマー
     * （最大120秒）まで残る穴があった。残存確認も分類ベースの走査
     * （scanActiveStateCards）に一本化し、残っているカードも1枚を
     * 1つの分類だけに数える。
     */
    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName == packageName) return
        val target = Prefs.targetPackage(this) ?: return
        if (sbn.packageName != target) return
        if (consumeSelfDismissed(sbn.key)) return
        // v3.8: 存在確認の世代を進める（この削除より前に始まっていた
        // 定期確認の結果は、この後の照合で古いものとして捨てられる。§57）
        val gen = ++stateScanGen
        // v3.6.4: 削除された通知の文面を取り、投稿時と同じ分類関数で分ける
        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)
            ?.toString()?.trim().orEmpty()
        val body = if (extras != null) extractBody(extras) else ""
        // v3.7.3: 分岐は classifyNotification の結果ベースに統一（§56）。
        // 従来は isBrowserNotification／isStatusNotification の独立判定で
        // 分岐しており、両方に一致するカード（タイトル「Browser」・本文
        // 「Processing」）ではブラウザ分岐だけが実行され、作業中状態が
        // タイマー（最大120秒）まで残る穴があった。
        val kind = MascotService.classifyNotification(title, body)
        // v3.9.22 レビュー8回目修正（subtask 1118、P2・988）:
        // 削除された通知が直近の重複判定スロット（キー・タイトル・
        // 本文）と一致したら、その分の重複判定を解除する。従来は、
        // 直前に投稿された開始通知を削除し、同じキー・タイトル・
        // 本文で10秒以内に再投稿すると、onNotificationPosted の
        // 重複判定が先に戻って再投稿がサービスへ届かず、NEW_ROUND
        // や開始文の再表示まで進まなかった。削除された通知の再
        // 投稿は「同一通知の繰り返し」ではないため、スロットを
        // 空けて次の投稿を通す。対象は削除された通知そのものの
        // フィンガープリントが一致した場合だけ（他の通知の重複
        // 判定には触れない）。
        // v3.9.22 レビュー9回目修正（subtask 1124、P2-1・988）:
        // 解除の照合はフィンガープリントではなく通知キーで行う。
        // 削除時は AOSP が削除通知を軽量化して EXTRA_MESSAGES の
        // 配列を落とすため、本文は投稿時（配列の末尾）と削除時
        // （EXTRA_TEXT）で取り方が変わり、両者が異なる通知では
        // フィンガープリントが一致せず重複判定が残っていた。
        // スロットは直近に投稿された1件分だけなので、その通知の
        // キーと一致したら空ける（他の通知の重複判定には触れない）。
        if (sbn.key != null && sbn.key == lastPostedKey) {
            lastFingerprint = null
            lastPostedAtMs = 0L
            lastPostedKey = null
        }
        // v3.9.22 レビュー7回目修正（subtask 1111、P1-2・988/989）:
        // 対応必須の開始通知（文型検知のカード／明示タグの開始）が
        // 削除されたことをサービスへ伝える。同じ通知枠（キー）が
        // 別の回に再利用された場合、キーと投稿時刻だけでは「同じ
        // 通知の更新」と区別できないため、削除→再投稿という事実を
        // サービス側で回の区切りとして記録する。状態の解除自体は
        // 従来どおり下の分岐（存在ベース）に任せ、ここでは印だけを
        // 送る。
        // v3.9.22 レビュー9回目修正（subtask 1124、P2-1・988）:
        // 開始通知だったかは、削除時の文面の再分類だけでなく、
        // 投稿時に記録したキー（postedBrowserActionKeys）でも
        // 照合する。再分類は本文の取り方の変化で失敗し得る。
        // あわせて、削除された版の投稿時刻（sbn.postTime）も
        // サービスへ渡す（サービス側で古い版の復元と本物の
        // 再投稿を時刻で見分けるため。1124 の P1）。
        val removedNotificationKey = sbn.key
        val wasPostedBrowserActionStart =
            removedNotificationKey != null &&
                postedBrowserActionKeys.remove(removedNotificationKey)
        if (wasPostedBrowserActionStart ||
            kind == MascotService.KIND_BROWSER_ACTION ||
            (kind == MascotService.KIND_SPECIAL &&
                MascotService.parseBrowserActionStart(title, body) != null)
        ) {
            sbn.key?.let {
                MascotService.notifyBrowserActionNotificationRemoved(
                    this, it, sbn.postTime
                )
            }
        }
        when {
            title.isEmpty() && body.isEmpty() -> {
                // 文面が取れず分類できない削除は、従来どおり残存ベースで
                // 判定する（残っていれば維持、無ければ一括解除）
                // v3.7.2: 取得に失敗したら一括解除もしない（§55）。
                // v3.7.3: 残存確認も分類ベースの走査で数える（§56）。
                val actives = fetchActiveNotifications() ?: return
                val cards = scanActiveStateCards(actives)
                // v3.8: 適用直前の世代照合（§57）
                if (gen != stateScanGen) return
                val browserText = cards.browserActionText
                if (browserText != null) {
                    MascotService.notifyBrowserAlive(this, browserText)
                    return
                }
                if (cards.workingAlive) {
                    MascotService.notifyWorkingAlive(this)
                    return
                }
                MascotService.notifyNotificationRemoved(this)
                // v3.8: 状態カードが1枚も残っていないことが確定した
                // ため、定期存在確認もここで止める（監視の所有物を
                // 削除と一緒に解除する。仕様書 §57）
                // v3.9.22 レビュー5回目修正（subtask 1097、P2-1・988）:
                // 対応必須の復元が未完了の間は止めない
                if (!cards.hasAnyStateCard) stopAliveRecheckUnlessRestorePending()
            }
            kind == MascotService.KIND_BROWSER -> {
                // ブラウザカードの削除: ブラウザ状態だけを対象にする。
                // 別のブラウザカードが残っていれば維持し、無ければ
                // ブラウザだけを解除する（作業中が生きていれば表示は
                // 作業中へ戻る。作業中状態には触らない）。
                // v3.7.2: 残存確認の取得に失敗したら解除しない（§55）。
                val actives = fetchActiveNotifications()
                if (actives != null) {
                    val cards = scanActiveStateCards(actives)
                    // v3.8: 適用直前の世代照合（§57）
                    if (gen != stateScanGen) return
                    val rest = cards.browserActionText
                    if (rest != null) {
                        MascotService.notifyBrowserAlive(this, rest)
                    } else {
                        MascotService.notifyBrowserRemoved(this)
                        // v3.8: 他の状態カードも残っていなければ
                        // 定期存在確認を止める（§57）
                        // v3.9.22 レビュー5回目修正（subtask 1097、
                        // P2-1・988）: 復元が未完了の間は止めない
                        if (!cards.hasAnyStateCard) stopAliveRecheckUnlessRestorePending()
                    }
                }
            }
            kind == MascotService.KIND_WORKING -> {
                // ステータス通知の削除: 作業中状態だけを対象にする。
                // v3.7.2: 残存確認の取得に失敗したら解除しない（§55）。
                val actives = fetchActiveNotifications()
                if (actives != null) {
                    val cards = scanActiveStateCards(actives)
                    // v3.8: 適用直前の世代照合（§57）
                    if (gen != stateScanGen) return
                    if (cards.workingAlive) {
                        MascotService.notifyWorkingAlive(this)
                    } else {
                        MascotService.notifyWorkingRemoved(this)
                        // v3.8: 他の状態カードも残っていなければ
                        // 定期存在確認を止める（§57）
                        // v3.9.22 レビュー5回目修正（subtask 1097、
                        // P2-1・988）: 復元が未完了の間は止めない
                        if (!cards.hasAnyStateCard) stopAliveRecheckUnlessRestorePending()
                    }
                }
            }
            else -> {
                // 通常メッセージ／UNKNOWN_TASK の削除では、どちらの
                // 状態も解除しない（投稿時の分類と対称）
            }
        }
    }

    /**
     * v3.7.2: アクティブ通知の一覧を取得する（仕様書 §55）。
     * 取得に失敗した場合は null を返し、「カードが無い（空配列）」と
     * 区別できるようにする。呼び出し側は null の間は不在扱いせず、
     * 状態を解除しない／定期確認を再予約する判断に使う。
     * 対象パッケージ未設定の場合は対象が存在しないので空配列を返す。
     */
    private fun fetchActiveNotifications(): Array<StatusBarNotification>? {
        if (Prefs.targetPackage(this) == null) {
            return emptyArray()
        }
        return try {
            activeNotifications
        } catch (_: Exception) {
            null
        }
    }

    /**
     * v3.7.3: アクティブ通知の分類ベース走査の結果（仕様書 §56）。
     * 1枚のカードは classifyNotification の結果で1つの分類だけに数える。
     */
    private data class ActiveStateCards(
        /** 最初の BROWSER カードのアクション文。無ければ null。 */
        val browserActionText: String?,
        /** WORKING カードが1枚でもあれば true。 */
        val workingAlive: Boolean,
        /** UNKNOWN_TASK カードが1枚でもあれば true（ループ維持専用）。 */
        val unknownTaskAlive: Boolean
    ) {
        /** 状態カード（UNKNOWN_TASK を含む）が1枚でも残っているか。 */
        val hasAnyStateCard: Boolean
            get() = browserActionText != null || workingAlive || unknownTaskAlive
    }

    /**
     * v3.7.3: アクティブ通知を1回走査し、対象アプリの状態カードを
     * MascotService.classifyNotification の結果で分類して集計する
     * （仕様書 §56）。v3.7.2 までは findActiveBrowserActionText（v3.0）／
     * hasActiveStatusNotification（v2.4.2）／hasActiveUnknownTaskNotification
     * （v3.7.2）が isBrowserNotification／isStatusNotification を独立に
     * 評価しており、両方に一致するカード（タイトル「Browser」・本文
     * 「Processing」等）がブラウザと作業中の両方に二重計上されていた。
     * 本走査では when で1枚を1つの分類だけに振り分ける。
     * 一覧は呼び出し側が fetchActiveNotifications で取得して渡す
     * （取得失敗と不在を区別するため。§55）。
     */
    private fun scanActiveStateCards(
        actives: Array<StatusBarNotification>,
        completed: StatusBarNotification? = null,
        completedTaskId: String? = null
    ): ActiveStateCards {
        val target = Prefs.targetPackage(this)
            ?: return ActiveStateCards(null, false, false)
        var browserText: String? = null
        var working = false
        var unknown = false
        for (sbn in actives) {
            if (sbn.packageName != target) continue
            if (completed != null && (sbn.key == completed.key ||
                (completedTaskId != null && browserTaskId(sbn) == completedTaskId))) continue
            if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
            val extras = sbn.notification?.extras ?: continue
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val body = extractBody(extras)
            if (title.isEmpty() && body.isEmpty()) continue
            when (MascotService.classifyNotification(title, body)) {
                MascotService.KIND_BROWSER -> {
                    if (browserText == null) {
                        browserText = MascotService.browserActionText(title, body)
                    }
                }
                MascotService.KIND_WORKING -> working = true
                MascotService.KIND_UNKNOWN_TASK -> unknown = true
                // 通常・制御・成功通知は実行中カードとして数えない。
            }
        }
        return ActiveStateCards(browserText, working, unknown)
    }

    /**
     * v3.9.22 レビュー修正（subtask 1076）: 再接続時にアクティブ通知を
     * 走査し、ブラウザ対応必須の要求を復元する。対応必須通知は
     * MascotService.handleBrowserActionNotice と同じ要求IDの導出で
     * 登録し直し（演出なし）、終了タグの通知が残っていれば解除として
     * 照合する。どちらも残っていない場合は何もしない（不在だけでは
     * 解決扱いにしない）。
     * v3.9.22 再レビュー修正（subtask 1079、P2・988）:
     * - 明示タグの開始（#ブラウザ対応必須）も復元対象にする（従来は
     *   文型検知分と終了タグしか読んでいなかった）。
     * - 通知は投稿時刻の昇順に処理し、開始と解決を同じ時系列で照合
     *   する（走査順に再登録すると、対応する終了が先に処理された後で
     *   古い開始が要求を復活させていた）。
     * - 完了・失敗・再開の通知が残っていれば、投稿時と同じ解除信号を
     *   送る。あわせてサービス側は解決済みの墓標と開始通知の投稿
     *   時刻を照合するため、手動解除で解決済みの要求も復活しない。
     */
    private fun restoreBrowserActionRequests(actives: Array<StatusBarNotification>) {
        val target = Prefs.targetPackage(this) ?: return
        val ordered = actives.sortedBy { it.postTime }
        for (sbn in ordered) {
            if (sbn.packageName != target) continue
            if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
            val extras = sbn.notification?.extras ?: continue
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val body = extractBody(extras)
            if (title.isEmpty() && body.isEmpty()) continue
            when (MascotService.classifyNotification(title, body)) {
                MascotService.KIND_BROWSER_ACTION -> {
                    val taskId = browserTaskId(sbn)
                    val text = if (body.isNotBlank()) body else title
                    val requestId = if (taskId != null) {
                        "task:$taskId"
                    } else {
                        "text:${text.hashCode()}"
                    }
                    // v3.9.22 レビュー10回目修正（subtask 1128、
                    // P2-1・988）: 復元で開始と分類したキーも投稿時
                    // と同じく記録する。従来はライブ投稿でしか記録
                    // されず、復元で初めて知った開始通知は、削除時
                    // に本文が軽量化されて再分類できないと削除
                    // イベントがサービスへ届かなかった。
                    recordPostedBrowserActionKey(sbn.key)
                    // v3.9.22 レビュー6回目修正（subtask 1103、P1・
                    // 988/989）: 通知のキーも渡す（回の同一性判定用）
                    MascotService.notifyBrowserActionRestored(
                        this, requestId, taskId, sbn.postTime, sbn.key
                    )
                }
                MascotService.KIND_SPECIAL -> {
                    val start = MascotService.parseBrowserActionStart(title, body)
                    if (start != null) {
                        // v3.9.22 レビュー10回目修正（subtask 1128、
                        // P2-1・988）: 明示タグの開始も、復元時に
                        // 分類したキーを記録する（文型側と同じ扱い）
                        recordPostedBrowserActionKey(sbn.key)
                        // v3.9.22 レビュー6回目修正（subtask 1103、
                        // P1・988/989）: 通知のキーも渡す
                        MascotService.notifyBrowserActionRestored(
                            this, start.payload, start.taskId, sbn.postTime,
                            sbn.key
                        )
                    } else {
                        val end = MascotService.parseBrowserActionEnd(title, body)
                        if (end != null) {
                            // v3.9.22 再々レビュー修正（subtask 1084、
                            // P1・988/989）: 終了タグ通知の投稿時刻も
                            // 渡す。その時刻より後に始まった要求は
                            // サービス側で解除しない。
                            MascotService.notifyBrowserActionEndTag(
                                this, end.payload, end.taskId, sbn.postTime
                            )
                        }
                    }
                }
                MascotService.KIND_BROWSER_COMPLETED,
                MascotService.KIND_BROWSER_FAILED -> {
                    // 完了・失敗が残っていれば同じタスクの要求を解除する
                    // （投稿時の deliverBrowserCompletion／Failure と同じ
                    // 解除信号。時系列順のため、開始より後の解決だけが
                    // 開始の後で適用される）
                    // v3.9.22 再々レビュー修正（subtask 1084、
                    // P1・988/989）: 解決通知の投稿時刻も渡す。同じ
                    // タスクで「古い完了通知 → 新しい対応必須の開始」の
                    // 順に残っている場合、サービス側は開始時刻より前の
                    // 解除を適用しないため、新しい要求が消えない。
                    browserTaskId(sbn)?.let {
                        MascotService.notifyBrowserActionResolved(
                            this, "task:${sbn.packageName}:$it", sbn.postTime
                        )
                    }
                }
                MascotService.KIND_BROWSER -> {
                    // 再開済みの通知が残っていれば解除信号にする
                    // （投稿時と同じ明示的な再開信号だけを対象にする）
                    // v3.9.22 再々レビュー修正（subtask 1084）: こちらも
                    // 解決通知の投稿時刻を渡す（完了・失敗と同じ扱い）。
                    if (MascotService.isBrowserResumeSignal(title, body)) {
                        browserTaskId(sbn)?.let {
                            MascotService.notifyBrowserActionResolved(
                                this, "task:${sbn.packageName}:$it", sbn.postTime
                            )
                        }
                    }
                }
            }
        }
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
        private const val MAX_COMPLETED_BROWSER_TASKS = 256
        private val completedBrowserTasks = LinkedHashSet<String>()

        /** v3.7.1: 状態カードの定期存在確認の間隔（§54）。サービス側の
         *  解除タイマー（120秒）より十分短く取る。 */
        private const val ALIVE_RECHECK_INTERVAL_MS = 45_000L

        // v3.7.2: タスクカードらしい語の一覧と looksLikeTaskCard は、
        // 分類の一元化に伴い MascotService 側へ移した（仕様書 §55）。

        /** 自己消去キーの保持期間。これを過ぎた記録は削除イベントと対応付けない。 */
        private const val SELF_DISMISS_TTL_MS = 120_000L

        @Volatile
        private var lastFingerprint: String? = null

        @Volatile
        private var lastPostedAtMs: Long = 0L

        /**
         * v3.9.22 レビュー9回目修正（subtask 1124、P2-1）: 重複判定
         * スロットを占めている通知のキー。削除時の解除はキーで
         * 照合する（削除時は AOSP が EXTRA_MESSAGES を落とすため
         * 本文の取り方が投稿時と変わり、フィンガープリントでは
         * 一致しないことがある）。
         */
        @Volatile
        private var lastPostedKey: String? = null

        private const val MAX_POSTED_BROWSER_ACTION_KEYS = 64

        /**
         * v3.9.22 レビュー9回目修正（subtask 1124、P2-1・988）:
         * 投稿時点で「対応必須の開始通知」と分類できた通知のキー。
         * 削除時は文面の再分類が失敗し得る（本文の取り方の変化）
         * ため、削除された通知が開始通知だったかはこちらで照合
         * する。削除を観測したらその場で除く。
         * v3.9.22 レビュー10回目修正（subtask 1128、P2-1・988）:
         * 復元（restoreBrowserActionRequests）で開始と分類した
         * キーも記録する。ライブ投稿を経ていない開始通知の削除を
         * 取りこぼさないため。
         */
        private val postedBrowserActionKeys = LinkedHashSet<String>()

        private fun recordPostedBrowserActionKey(key: String?) {
            if (key.isNullOrBlank()) return
            postedBrowserActionKeys.add(key)
            while (postedBrowserActionKeys.size >
                MAX_POSTED_BROWSER_ACTION_KEYS
            ) {
                postedBrowserActionKeys.remove(
                    postedBrowserActionKeys.first()
                )
            }
        }

        /** v2.4: 機能2で自分が消去した通知キーと消去時刻。再投稿と区別するため時刻付き。 */
        private val selfDismissedKeys = HashMap<String, Long>()

        /**
         * v3.9.19: リスナーが OS に接続されているか（subtask 936）。
         * onListenerConnected／onListenerDisconnected で更新する。
         * MascotService と同一プロセスのため、健全性チェックから
         * そのまま参照できる。
         */
        @Volatile
        var isListenerConnected: Boolean = false
            private set

        /** v3.9.19: 最後に接続が確認できた時刻（診断用。subtask 936）。 */
        @Volatile
        var lastListenerConnectedAtMs: Long = 0L
            private set

        /**
         * v3.9.22 再々レビュー修正（subtask 1084、P2・988）: 接続中の
         * リスナー本体。MascotService の起動時に再走査を促すために
         * 保持する（同一プロセスのため直接参照できる）。
         */
        @Volatile
        private var connectedInstance: SpeechListener? = null

        /**
         * v3.9.22 レビュー4回目修正（subtask 1092、P2・988）:
         * ブラウザ対応必須の復元が未完了かどうか。復元用の通知取得が
         * 一度失敗すると、取得が回復しても復元しないままになっていた
         * （接続時の失敗は定期存在確認へ回るが、その確認は対応必須を
         * 復元しなかった。サービス起動側の再走査も取得失敗時はそのまま
         * 戻っていた）。失敗した復元は未完了として保持し、次に取得
         * できた時点で一度照合する（接続・再走査・定期存在確認の
         * いずれの成功でもよい）。
         */
        @Volatile
        private var browserActionRestorePending: Boolean = false

        /**
         * v3.9.22 再々レビュー修正（subtask 1084、P2・988）:
         * MascotService の起動時に呼ばれる再走査の入口。リスナーが
         * 先に接続していた場合、接続時の復元走査はサービス未起動で
         * すべて落ちていた（notify 系は isRunning で早期リターン
         * する）。サービス側が後から起動したら、こちらから有効な
         * 通知の復元照合を一度走らせることで、リスナー接続と
         * サービス起動のどちらが後でも照合が一度は走るようにする。
         * 未接続なら何もしない（接続時に通常の復元走査が走る）。
         * v3.9.22 レビュー4回目修正（subtask 1092、P2・988）: 取得に
         * 失敗した場合は復元を未完了として保持し、次に取得できた
         * 時点（定期存在確認の成功時）で照合する。
         */
        fun rescanBrowserActionRequests() {
            val instance = connectedInstance ?: return
            try {
                val actives = instance.fetchActiveNotifications()
                if (actives == null) {
                    browserActionRestorePending = true
                    // v3.9.22 レビュー5回目修正（subtask 1097、P2-1・
                    // 988）: 取得失敗時は再試行を必ず予約する。従来は
                    // フラグを立てて戻るだけで、リスナーが接続済みで
                    // 定期存在確認が止まっている状態では、取得が回復
                    // しても復元が走らなかった。定期存在確認の次回
                    // 実行が、取得できた時点で復元を照合してフラグを
                    // 下ろす（aliveRecheckRunnable 側の既存処理）。
                    instance.scheduleAliveRecheck()
                    return
                }
                instance.restoreBrowserActionRequests(actives)
                browserActionRestorePending = false
            } catch (_: Exception) {
            }
        }

        /**
         * v3.9.19: リスナーの健全性チェック（subtask 936、933 の
         * 再調査 §3／§6.1 の是正）。接続済みなら何もしない。
         * 未接続でも通知アクセスが未許可なら、再バインドを要求
         * しても効かないため何もしない（許可は端末側の操作でのみ
         * 変わる。対象パッケージの未設定・相違の扱いも従来どおりで、
         * ここでは一切触らない）。許可済みなのに未接続の場合だけ
         * requestRebind を呼ぶ。MascotService の起動時・開始時と、
         * 前面ポーリングへの相乗り（5分に間引き）から呼ばれる。
         */
        fun ensureListenerConnection(context: Context) {
            if (isListenerConnected) return
            if (!isNotificationAccessGranted(context)) return
            try {
                NotificationListenerService.requestRebind(
                    ComponentName(context, SpeechListener::class.java)
                )
                Log.d("SpeechListener", "ensureListenerConnection: requestRebind")
            } catch (_: Exception) {
            }
        }

        /**
         * 通知アクセス（通知リスナー）の許可状態。MainActivity の
         * hasNotificationAccess と同じ照合（有効リストに自パッケージ
         * を含むか）。
         */
        private fun isNotificationAccessGranted(context: Context): Boolean {
            return try {
                val flat = Settings.Secure.getString(
                    context.contentResolver, "enabled_notification_listeners"
                ) ?: return false
                flat.contains(context.packageName)
            } catch (_: Exception) {
                false
            }
        }
    }
}
