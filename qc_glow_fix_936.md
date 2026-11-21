# QC記録：グロー不発のコード側弱点2点の修正（subtask 936、2026-11-22）

実施：はなちゃん。対象：`~/workspace/mascot-apk`、ベース HEAD `2f5ed85`
（933 の調査記録コミット）。出典は 933 の再調査
（`qc_glow_recheck_933.md` §3／§6.1-1 と §1.6／§6.1-2）。

修正は指定の2点だけ。グローの色・優先順位・期限（120秒等）・
状態管理の仕様は変更していない。対象は v3.9.19 の Codex先生
レビュー対象としてメイン側へ渡す。

## 修正1：通知リスナーの再接続・健全性チェック

### 変更前

- `SpeechListener`（NotificationListenerService）の接続状態を
  記録する仕組みが無く、`requestRebind` の呼び出しもコードの
  どこにも無かった。`onListenerDisconnected` は45秒存在確認を
  止めるだけ。
- アプリ更新や OS 側の切断でリスナーが外れると、許可が残って
  いても通知が1件も届かないままになり、グロー全種と吹き出しが
  無言で止まる構造だった（933 §3）。

### 変更内容

`SpeechListener.kt`：

- companion に接続状態を追加：`isListenerConnected`（@Volatile、
  private set）と `lastListenerConnectedAtMs`（診断用）。
  MascotService と同一プロセス（マニフェストに process 分離
  なし）のため、サービス側からそのまま参照できる。
- `onListenerConnected` で接続を記録、`onListenerDisconnected`
  で状態を落とし、その場で
  `NotificationListenerService.requestRebind(ComponentName(this, SpeechListener::class.java))`
  を要求する。許可が取り消されている場合は有効リストに自
  コンポーネントが無いため要求は効かず、端末側の許可状態は
  変わらない。
- 健全性チェック `ensureListenerConnection(context)` を新設：
  - 接続済み → 何もしない。
  - 未接続でも通知アクセスが未許可 → 何もしない（再バインドを
    要求しても効かない。許可は端末側の操作でのみ変わる）。
  - 許可済み＋未接続 → `requestRebind` を呼び、Log.d に残す。
  - 許可判定は MainActivity の `hasNotificationAccess` と同じ
    照合（`Settings.Secure.enabled_notification_listeners` に
    自パッケージを含むか）。
  - `requestRebind` は API 24 追加で、本アプリの minSdk は
    26 のためバージョン分岐は不要。

`MascotService.kt`（呼び出しタイミング。過剰なポーリングは
避け、既存の周期処理に相乗り）：

- `onCreate`（サービス起動時）：1回呼ぶ。
- companion の `start(context)`（設定画面からの明示的な開始時）：
  1回呼ぶ。
- `pollForeground`（前面ポーリング約900ms）：先頭に相乗りし、
  実行は `LISTENER_HEALTH_CHECK_INTERVAL_MS`（5分）に間引く。
  使用状況アクセス未許可時の早期 return より前に置いたため、
  抑制機能が OFF の環境でも健全性チェックは効く。間引きの
  前回時刻は単調時計（elapsedRealtime）で管理する。

### 変えていないこと

- 対象パッケージ（`Prefs.targetPackage`）には一切触っていない。
  未設定・相違の場合の扱いは現行仕様どおり（既定値を勝手に
  入れることはしない）。
- リスナーの投稿・削除・存在確認の経路、分類への渡し方は不変。

## 修正2：UNKNOWN_TASK の誤判定で通常返信を捨てない

### 変更前

- `looksLikeTaskCard`（MascotService.kt companion）が、タイトル・
  本文の単語（ブラウザ／処理中／リクエスト／Browser／Running／
  Completed／Failed）の部分一致だけで true を返し、
  `classifyNotification` が KIND_UNKNOWN_TASK に落としていた。
- UNKNOWN_TASK は `handleSpeech` 冒頭で丸ごと破棄されるため、
  それらの語を含む通常のチャット返信では未読（紫）も吹き出しも
  立たず、「対応待ち」の部分一致判定にも届かなかった（933 §1.6）。

### 変更内容

- 語の照合だけを `containsTaskCardWord`（private）へ分離。
- `looksLikeTaskCard` は、語の一致に加えて「カードらしい構造」
  を必須にした：判定対象の文面（本文、空の場合だけタイトル。
  `isStatusNotification` と同じ優先順位）が
  `STATUS_TEXT_MAX_CHARS`（30字）以内の短文であること。
  状態カードは短い状態文の形で届くという、ブラウザ／ステータス
  分類の短文ゲートと同じ前提に揃えた。
- 長文は語を含んでいてもカード扱いせず、KIND_NORMAL として
  未読・吹き出しへ流れる。
- 語の一覧（TASK_CARD_GUARD_WORDS／同 EN）自体は変更していない。

### 変更前後で効く分岐の表

| 通知の例 | 変更前 | 変更後 |
|---|---|---|
| 長文の通常返信（判定文面31字以上）に「リクエスト」を含む | UNKNOWN_TASK → 破棄（未読・吹き出し・対応待ち判定すべて無し） | **NORMAL** → 未読（紫）・吹き出し・対応待ち判定が効く |
| 長文の通常返信に "Completed"／"Failed" を含む | UNKNOWN_TASK → 破棄 | **NORMAL**（同上） |
| 長文の通常返信に「処理中」を含む（状態文型には不一致） | UNKNOWN_TASK → 破棄 | **NORMAL**（同上） |
| 短文（30字以内）＋語（例：本文 "Running"、本文「Completed」） | UNKNOWN_TASK | UNKNOWN_TASK（不変） |
| 語がタイトル側のみ＋本文が短文（例：タイトル "Completed"、本文「タスクが終了しました」） | UNKNOWN_TASK | UNKNOWN_TASK（不変） |
| タイトルに「ブラウザ／Browser」を含む（本文の長さ不問） | BROWSER（本判定より先に振り分け） | BROWSER（不変） |
| ブラウザ完了ヘッダー（isBrowserSuccess） | BROWSER_COMPLETED（先行判定） | BROWSER_COMPLETED（不変） |
| 状態文型に一致（「〜を処理中です」等） | WORKING（先行判定） | WORKING（不変） |
| 文頭の特殊タグ（承認待ち／承認終了／ダウンロード完了） | SPECIAL（先行判定） | SPECIAL（不変） |
| 語を含まない通常返信（長短とも） | NORMAL | NORMAL（不変） |

### NORMAL 化に伴う下流の帰結（設計どおり）

- `handleSpeech`：通常メッセージとして処理される。未読カウント
  （special == null のため数える）、吹き出し表示、作業中・
  ブラウザ状態の解除、「対応待ち」を含めば対応待ち状態も立つ。
- `SpeechListener.onNotificationPosted`：KIND_NORMAL になるため
  自動消去（機能2）の対象になる（顕現中＋設定 ON の時のみ。
  従来は guarded で消去対象外だった）。通常メッセージ化に伴う
  帰結として記録する。
- 存在確認（`scanActiveStateCards`）：長文は UNKNOWN_TASK
  カードとして数えなくなり、45秒存在確認ループの維持対象から
  外れる。短文カードは従来どおり対象。
- 削除経路（`onNotificationRemoved`）：長文の削除は NORMAL と
  同じ else 節（どちらの状態も解除しない）。UNKNOWN_TASK の
  削除も従来から else 節で同扱いのため、削除経路の挙動は不変。

### 残る既知の限界

- 短文（30字以内）の通常返信が語を含む場合（例：「Failedって
  表示されたよ」）と、語を含む短いタイトル（会話名等）＋短文の
  組み合わせは、引き続き UNKNOWN_TASK になる。短い状態カード
  の保護との兼ね合いで残した範囲であり、今回の報告症状
  （長文返信の取りこぼし）は解消する。

## 検証

- aapt2 compile＋link：OK（R.java 生成まで）。出力先はディスク
  側（`verify_936_out`）を使い、検証後に削除済み。
- kotlinc 全ソースコンパイル：**VERIFY OK**（exit 0）。
  警告は既存の addAction 非推奨7件のみで、新規警告なし。
- 変更ファイルは `MascotService.kt` と `SpeechListener.kt` の
  2本だけ（＋本記録）。作業ツリーにあった他の進行中変更
  （subtask 931／935 由来）には触っていない。
- ローカルコミットまで実施（push はしない。push と Codex先生
  レビューはメイン側が次工程で行う）。

## 残る実機依存の点（端末側でしか判定できない）

- 対象パッケージ設定（`Prefs.targetPackage`）が Muse アプリに
  設定されているか、通知アクセスが許可されているかは、端末側
  の SharedPreferences と OS 設定の状態であり、コードからは
  直せないし判定も端末でしかできない（933 §6.2）。未設定・
  未許可の場合は今回の修正でもグローは立たない（設定画面の
  表示で確認する事項）。
- `requestRebind` を呼んだ後に実際に再バインドされるかは OS
  側の判断であり、実機で「アプリ更新後も通知が届き続けるか」
  の確認が必要。
- 933 §7 の実機切り分けテスト（ホーム画面で通常返信を受けて
  吹き出し・紫が出るか等）は引き続き実機確認事項。今回の修正で
  「長文返信に語が含まれて捨てられる」経路と「リスナー切断の
  無言放置」は塞いだので、テスト1が沈黙する場合は対象
  パッケージ／通知アクセス側の可能性がより濃くなる。
