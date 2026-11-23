# QCメモ v3.9.28 再レビュー修正（subtask 1308）

Codex先生の再レビュー（要修正 P2×3、記録は
`codex_review_v3928_20261123.md` の「レビュー2回目」）への修正。
versionCode 85／versionName 3.9.28 は据え置き。

## 各指摘への対応

### 継続 P2-4｜設定から対応待ちタグを解除できない（push漏れ）→ 切り分け完了・push対象へ明示

先生の指摘は push 済みコードについては正しく、前回修正（subtask
1305）で「実装済み」とした判断はローカルコードについては正しかった。
原因は push-snapshot の対象ファイル漏れだった。

- MainActivity.kt の差分確認: GitHub 350a009 の同ファイル
  （sha256 cb24309e…）を github_api.py get-file で取得し、ローカル
  （sha256 219b7c17…）と diff を取った。差分は subtask 1264 の変更
  （設定の手動解除一覧へ種別2＝対応待ちタグを追加し、
  clearLocalWaitingTag() へ渡す変更、および文言2か所）**だけ**で、
  1264 以外の未push変更は混ざっていなかった。
- MainActivity.kt はローカルでは既にコミット 6f385b1 で履歴に入って
  おり、今回の作業ツリーに差分は無い（HEAD の同ファイル sha256 =
  219b7c17… で作業ツリーと一致）。そのため今回の新規コミットには
  差分として現れない。**次回 push では push-snapshot の対象に
  `app/app/src/main/java/jp/hiromu/myuchan/mascot/MainActivity.kt`
  を必ず含めること**（GitHub 側はまだ旧版 cb24309e… のまま）。
- push漏れの横展開照合: アプリ本体の主要ソース（app/app/src/main
  配下の .kt／.xml 全14ファイル＋build-manual.sh）について、ローカル
  と GitHub 350a009 の sha256 を全数照合した。**不一致は
  MainActivity.kt の1件だけ**で、他のファイル（MascotService.kt、
  GlowSchedule.kt、SpeechListener.kt、AndroidManifest.xml 等）は
  すべて一致した。

### 継続 P2-5｜否定文から黄色が立つ経路が残っている → 修正した（MascotService.kt）

2経路とも実在を確認。

- (a) 判定の切り出し一本化: `isWaitingNegationText()` を書き換えた。
  初版は「対応待ち」直後の定型句の列挙だったため、「現在、対応待ち
  の案件はありません。」（前置き＋「の案件は」の挿入）を取りこぼして
  いた。新方式は、空白を除いた文面から最後の「対応待ち」の後ろ
  （句点まで）を切り出し、その間に入る助詞・読点・名詞（案件・件・
  状態・表示・通知など）と副詞（現在・今）を読み飛ばしながら、各段で
  否定・解消の語幹（ありませ／ない／なし／解消／終了／終わり／
  ではなく／じゃない／0件／ゼロ）を先頭照合する構造判定にした。
  読み飛ばしより先に語幹を照合するのは、「ではなく」の「では」を
  助詞として読み飛ばすと語幹が壊れるため。定型句の列挙は廃止した。
- (b) ブラウザ対応必須の開始分岐へのガード追加: handleSpeech の
  SPECIAL_BROWSER_ACTION_START 分岐で、受理後に
  noteWaitingResponse() を呼ぶ条件へ `!waitingNegated` を追加し、
  文面ベース検知と条件を揃えた。

### 新規 P2｜黄色表示中に窓が戻ると新色の初回表示を飛ばす → 修正した（MascotService.kt）

実在を確認。`resolveEffectKind()` が下段の集合を updateSet で
取り込んでから上段判定をして suspend していたため、窓が隠れている
間に増えた作業中（緑）が「表示済み」の現在色へ進み、上段（黄）が
解けた再開時に advance で青へ飛んでいた。先生の処方どおり、上段を
表示する時は **suspend() してから updateSet()** する順序へ入れ替えた
（上段の有無を先に判定し、上段があれば suspend → 取り込み、下段
だけなら取り込み → resume）。停止中の取り込みでは新色は保留され、
再開時にまず1回表示される。

## 検証（切り出しハーネス harness3928）

全件 PASS（ログ：harness3928/harness3928.log）。

- GlowSchedule（実物をそのままコンパイル）: **89件 PASS／FAIL 0**
  （従来78件＋新規P2の回帰11件。先生の再現シナリオ＝青表示中に窓が
  隠れ、対応待ちと作業中が加わるケースで、suspend → updateSet の
  順なら緑が保留され再開で緑から始まること、停止中に青が消えた
  ケース、上段表示中の再評価で保留が壊れないケースを含む）。
- P2-5 判定関数（実物から機械的に切り出してコンパイル）: **26件
  PASS／FAIL 0**（従来16件＋継続P2-5の回帰10件。先生の再現文
  「現在、対応待ちの案件はありません。」を含む否定・解消7件を除外、
  「対応待ちの件数は3件です」「対応待ちの案件が1件あります」
  「対応待ちの今後の対応をお願いします」など存在・依頼の3件は
  検知対象のまま）。
- 構造チェック（grep／順序確認）: 従来分（定数照合5件、P2-1／P2-2／
  P2-4／P2-5）に加え、継続P2-5（開始分岐の否定ガード）と新規P2
  （resolveEffectKind の上段分岐で suspend が updateSet より前に
  あることの順序チェック）が全て OK。

## ビルド

- build-manual.sh で BUILD OK（v3.9.28）。
- versionCode 85／versionName 3.9.28（aapt2 dump badging で実測、
  据え置き）。
- APK：~/workspace/your_files/myuchan_mascot_v3928.apk
  サイズ 440,440,140 bytes／MD5 0f0c054d4e6335e68c771b770678b158
  （前回修正版の dc095c2f770cecfc5f74e0a7f2b26041 から変化。
  dex 内に新判定の文字列（0件／ゼロ／案件）の混入を実測して
  新コード入りを確認した）。
- apksigner verify 通過。素材は無変更（コードのみ）。

## コミット

- ローカルコミットに含めるファイル:
  - app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt
    （継続P2-5 の判定書き換え＋開始分岐ガード、新規P2 の順序入れ替え）
  - qc_v3928_fix2.md（本メモ）
- MainActivity.kt は上記のとおりローカル履歴（6f385b1）に既に
  含まれ差分が無いため、本コミットには現れない。**push 時に
  push-snapshot の対象へ MainActivity.kt を必ず含めること。**
- ハーネス（harness3928/ 配下の .kt／.py／.sh）は従来どおり
  コミット対象外（1303／1305 と同じ扱い）。
- push は親の担当（本修正では未実施）。

## 未実施

- Codex先生の再々レビュー（親の担当）。
- 実機確認（安定した3色の一巡、短い状態通知が連続する場面、
  窓を隠して戻す場面での再開色の確認）。
