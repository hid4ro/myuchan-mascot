# ぴーたん（ChatGPT／Codex先生）への原因調査相談 — 2026-11-15

相談：21:11送信、回答21:12。チャットURL：https://chatgpt.com/local/6af9a188-6b50-8191-98eb-b0178dbbc087
対象：マスコットアプリ v3.5/v3.5.1 で2版連続未解決の2件（ダブルタップスライドのリサイズ不発、自由入力でキーボードが出ない）。
※この相談はnote第4弾（ぴーたん自己紹介回）等のネタにもなる。本人の許可で実施。

## 最も強い仮説（ぴーたんの結論）

1. リサイズ：ダブルタップ確定が遅い（2回目のUPで判定している）／ドラッグ状態への上書き。
2. キーボード：Activity起動が実際に前面へ出たか未確認／Windowフォーカス取得前のIME表示要求が早すぎる。

## リサイズの推奨状態遷移

- 通常のDOWN → 通常操作候補 → 閾値以上のMOVEで移動。
- ダブルタップ条件を満たす2回目のDOWN → リサイズ候補 → 閾値以上のMOVEでリサイズ確定 → 動かずUPならパネル表示。
- 状態は isDragging/isResizing のフラグ併用ではなく enum で排他的に。
- 2回目のDOWNで長押し予約コールバックを解除。移動・リサイズ確定時はタップ／パネル予約を取り消す。
- DOWNを消費し、ACTION_CANCELでも後始末。座標は rawX/rawY で統一。リサイズ開始時のサイズと座標を保存して基準にする。
- 代替案：GestureDetector の onDoubleTapEvent() 中心に状態を統一（自前ドラッグとの二重処理に注意）。
- 切り分け用ログ：action / eventTime / pointerId、stateBefore→stateAfter、doubleTapEligible / dx / dy、実行分岐（move/resize）。

## キーボードの確認順

1. 起動経路の実在確認：インストール済み versionCode、自由入力行のクリックログ、startActivity 前後と例外、FreeInputActivity の onCreate/onResume ログ、起動直後の finish/クラッシュ有無。「startActivity が例外なく戻った」だけでは前面に出た証拠にならない。
2. IME表示の順序：setContentView → 入力欄が表示・編集可能 → EditText.requestFocus() → Windowのフォーカス取得 → IME表示要求。候補は WindowInsetsControllerCompat.show(WindowInsetsCompat.Type.ime())。
3. 設定の総点検：Manifestへの正しいクラス名登録、windowSoftInputMode に stateHidden/stateAlwaysHidden が残っていないか（初期切り分けは stateVisible|adjustResize 候補）、Windowへの FLAG_NOT_FOCUSABLE / FLAG_ALT_FOCUSABLE_IM の有無、NoDisplay等の不適切なTheme、EditTextの enabled/focusable/focusableInTouchMode、showSoftInputOnFocus=false / inputType=TYPE_NULL / keyListener=null の有無、親や透明Viewがフォーカスを奪っていないか。
4. Serviceからの起動制限：FLAG_ACTIVITY_NEW_TASK はタスク指定であり、バックグラウンド起動制限の解除ではない。SYSTEM_ALERT_WINDOW許可は公式の例外条件だが自動表示まで保証しない。
5. オーバーレイ干渉：入力中だけマスコットとパネルを隠して比較。古い入力用窓が残っている可能性。

## 実機切り分けテスト（4つ）

1. リサイズの状態遷移ログを取り、2回目のDOWN直後の状態を見る。
2. パネル表示だけ一時停止してリサイズを試す（競合の分離）。
3. 表示中の通常Activityに検証ボタンを置き、同じFreeInputActivityを開く（開ければService起動経路を疑う）。
4. オーバーレイを全て隠し、入力欄を直接タップする（自動表示と画面自体の問題を分離）。

## 設計変更案

- リサイズ：パネル内の「サイズ変更」から入る明示モード＋スライダー／専用ハンドルが最も切り分けやすい。ダブルタップ操作を維持するなら上記の状態遷移で実装。
- 自由入力：Activity方式を継続。まず通常の不透明な画面＋EditTextで動作を成立させてから見た目を整える。送信は定型文と自由入力で同じ送信関数・同じ経路に統一。
