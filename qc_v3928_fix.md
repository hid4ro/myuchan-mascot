# QCメモ v3.9.28 レビュー修正（subtask 1305）

Codex先生の完成品レビュー1回目（要修正 P2×5、記録は
`codex_review_v3928_20261123.md`）への修正。versionCode 85／
versionName 3.9.28 は据え置き（レビュー中の修正版のため版は上げない）。

## 各指摘への対応

### P2-1｜到着した色が2秒表示されない → 修正した（MascotService.kt）

実在を確認。前の色の回転タイマー予約が残り、新色が枠の残り時間で
切り替わっていた。処方どおり、表示色が変わった時だけその色の2秒枠を
始め直すようにした。

- 直近に表示した下段の色 `lastLowerGlowKind` を新設し、
  `resolveEffectKind()` で再開色と照合する。
- `syncGlowRotationTimer(kind, restartSlot)` に restartSlot を追加。
  true の時は既存の予約を取り消して GLOW_ROTATION_MS（2000ms）を
  張り直し、false（同じ色の再評価）の時は既存の予約を維持して
  期限を延ばさない。回転位置（GlowSchedule 側）は無変更。

### P2-2｜水色が下段を割り込み、黄色の明滅にも干渉する → 修正した（MascotService.kt）

実在を確認。`resolveEffectKind()` が完了ホップ中に水色を上段として
選び、下段タイマーを止めていた。また `playHop` の完了ホップが毎
フレーム無条件に `renderGlow(pulse)` を呼び、黄色等の明滅に完了
パルスを渡していた。処方どおりに2点を直した。

- 水色を最下位へ降格：上段（承認・対応待ち）も下段（回転）も何も
  表示していない時だけ `EFFECT_BROWSER_COMPLETED` を返す。下段
  表示中は巡回を続け、水色でタイマーを止めない。
- 完了パルスは `effectKind == EFFECT_BROWSER_COMPLETED` の時だけ
  `renderGlow(pulse)` へ渡す。他の色の明滅は各自のアニメーターが
  担うため干渉しない。本体のホップ変形（dip）は従来どおり。

### P2-3｜一度前の停止状態が残り、次の再開位置がずれる → 修正した（GlowSchedule.kt）

実在を確認。`resume()` の保留到着分岐で `currentReplacedWhileSuspended`
（停止中に繰り上がった印）を消費しておらず、次の停止・再開で前回の
繰り上がり扱いになって同じ色を繰り返していた。再開時はどの分岐でも
印を読み取り時に消費する形へ変更した（分岐の選択自体は従来どおり）。

### P2-4｜終了タグが届かなかった黄色を設定から解除できない → コード無変更（前提が実在しない）

実コードを確認したところ、指摘の前提（設定の一覧に承認待ちと
ブラウザ対応必須だけが出る）は実在しなかった。対応待ちタグの設定
解除は v3.9.27 レビュー修正（subtask 1264、P2-3）で実装済みで、
全経路が繋がっている。

- 設定画面の一覧：`MainActivity.chooseApprovalToClear()` が
  `MascotService.pendingWaitingTagIds` を種別2（対応待ちタグ）と
  して承認・ブラウザ対応必須と同じ一覧に表示する。
- 解除の受け渡し：種別2を選ぶと `MascotService.clearLocalWaitingTag()`
  を呼び、`ACTION_CLEAR_LOCAL_WAITING` 経由でサービス側の
  `waitingTagIds` から個別に削除し、同期と再描画を行う。
- 同期：タグ追加（開始タグ受理時）・終了タグでの削除・手動解除の
  3経路すべてで `syncPendingWaitingTagIds()` が呼ばれている。

ハーネスの構造チェック（grep）でこの経路の存在を回帰確認に加えた。

### P2-5｜「対応待ちはありません」でも黄色が立つ → 修正した（MascotService.kt）

実在を確認。文面ベースの補助検知は120字以内で「対応待ち」を含めば
成立していた。否定・解消の定型句を除外する判定
`isWaitingNegationText()`（companion、空白を除いた形で「対応待ち」
直後の否定・解消句と照合）を新設し、`handleSpeech` の文面ベース
検知の条件へ `!waitingNegated` を追加した。タグ方式（文頭の
「#対応待ち <ID>」）が本命経路であることは変えていない。

## 検証（切り出しハーネス harness3928）

全件 PASS（ログ：harness3928/harness3928.log）。

- GlowSchedule（実物をそのままコンパイル）：78件 PASS／FAIL 0
  （従来69件＋P2-3 回帰9件。先生の再現シナリオ＝青表示中に停止→
  停止中に青が消えて緑へ繰り上げ→紫が到着→再開で紫→再度の停止・
  再開で緑へ進む、を含む）。
- P2-5 判定関数（実物から機械的に切り出してコンパイル）：16件
  PASS／FAIL 0（否定・解消の文10件を除外、対応を求める短文6件は
  検知対象のまま）。
- 構造チェック（grep）：P2-1（lastLowerGlowKind／slotRestart の
  配線）・P2-2（水色の上段除外／完了パルスのガード）・P2-4（設定
  解除経路の存在）・P2-5（否定ガードの適用）と定数照合5件が全て OK。

## ビルド

- build-manual.sh で BUILD OK（v3.9.28）。
- versionCode 85／versionName 3.9.28（aapt2 dump badging で実測、
  据え置き）。
- APK：~/workspace/your_files/myuchan_mascot_v3928.apk
  サイズ 440,440,140 bytes／MD5 dc095c2f770cecfc5f74e0a7f2b26041
  （修正前の 34d79465234e65201a48cc50c6d69700 から変化。サイズは
  同一だが、dex 内に isWaitingNegationText／lastLowerGlowKind の
  混入を実測して新コード入りを確認した）。
- apksigner verify 通過。素材は無変更（コードのみ）。

## 未実施

- Codex先生の再レビュー（親の担当）。
- 実機確認（先生の所見どおり、安定した3色の一巡に加えて短い状態
  通知が連続する場面も確認が必要）。
