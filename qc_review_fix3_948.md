# QC: Codex先生 再レビュー（3回目）指摘の修正（subtask 948、v3.9.19）

## 結論

subtask 947 の再レビュー（対象コミット 9fa799c、判定「修正後に再レビュー」）で
残った P2×1件に対応した。前回（945）の P2×3件は先生が解消を確認済みで、
今回の指摘は「IME反転が終了通知より先に来ると、復帰到着で二度流しになる」
という1経路のみ。先生の修正案（preserveRelease = true の場合だけ、復帰判定を
次の到着まで待たせる）に沿って実装した。変更は MascotService.kt のみ
（+57/-3）。928・930・936・939・942・945 の仕組みには触れていない
（942 の引き継ぎと 945 のガードはそのまま使い、判定の「時点」だけを
到着へ移した）。
aapt2 compile＋link OK、kotlinc 全ソースコンパイル VERIFY OK（exit 0、
警告は既存の addAction 非推奨のみで新規警告なし）。検証用出力
（verify_948_out）は削除済み。ローカルコミットまで（push なし）。
progress 90 で停止し、done 化はしていない。

## 指摘との対応

### P2: IME反転が終了通知より先に来ると、復帰到着で二度流しになる

- 機構（先生の指摘どおり）: 避難スライド中にリリース素材が止まり、
  Android の終了通知がアプリに届く前にキーボードを閉じると、
  slideToCorner 経由の cancelCornerSlide(preserveRelease = true) の
  末尾で ensureReleaseNotStuck() が先に復帰していた（dragPhase が
  NONE になり、状態プールへ切替済み）。その後に届く終了通知は
  945 のガード（completedReleaseDrawable）で正しく棄却されるが、
  復帰先の finishSlideToCorner には「反転前にリリースが終わった」
  という情報が届かないため、移動距離が 24dp 以上なら IME 到着の
  リリースを新規に開始して二度流しになっていた。終了通知が反転より
  先に届けば、942 の引き継ぎで遅延終了が到着で効くため起きなかった。
- 修正（先生の案どおり）:
  - 保留の印 releaseRecoveryDeferred を追加。cancelCornerSlide で、
    preserveRelease = true の場合は末尾の ensureReleaseNotStuck を
    実行せず、dragPhase が RELEASE なら印を立ててログ
    （ReleasePlay タグ「recovery deferred to next arrival」）を残す。
    preserveRelease = false の文脈（掴み直し・退避・破棄等）は従来
    どおりその場で判定し、印も下ろす。
  - 判定地点は finishSlideToCorner の末尾。到着処理（遅延クロス
    フェード適用→遅延終了の適用→IME 到着リリースの発火判定）を
    すべて終えた後に、印を下ろして（ログ「deferred recovery judged
    at arrival」）ensureReleaseNotStuck("finishSlideToCorner") を
    呼ぶ。この保険が保留分の復帰判定を兼ねる。順序が効く理由:
    発火判定の時点では dragPhase が RELEASE のままなので、
    発火条件（dragPhase == DragPhase.NONE）に入らず新規再生が
    始まらない。
  - 印の下ろし忘れ防止: completeReleaseToStatePool（復帰の確定点）
    でも印を下ろす。復帰が受理経路で確定した場合、印は到着を
    待たずに役目を終える。

## 3パターンの経路説明（修正後）

1. **通知が先**（終了通知が反転より先に届く）:
   避難スライド中に onAnimFinished が終了を遅延保持する。反転時の
   cancelCornerSlide(preserveRelease = true) は遅延終了を引き継ぎ
   （942 のまま）、印を立てて判定を保留する。復帰到着で遅延終了が
   onAnimFinished に渡って受理され、completeReleaseToStatePool で
   復帰（印もここで下りる）。deferredReleaseEnded = true のため
   到着リリースは開始されない。二度流しなし・RELEASE は受理経路で
   抜ける。
2. **反転が先**（今回の指摘経路）:
   反転時点では終了通知が未達で遅延保持も無い。cancelCornerSlide は
   復帰せず印だけを立てる（dragPhase は RELEASE のまま）。その後
   復帰スライド中に終了通知が届くと、スライド中の遅延として保持
   され（942 の先行判定で受理見込みを確認）、到着で適用・受理され
   deferredReleaseEnded = true となり、到着リリースは開始されない。
   先行判定で棄却される種類の通知（ケース3の古い終了・重複等）が
   届いた場合は遅延保持に入らないが、その場合も到着の発火判定は
   dragPhase == RELEASE のため入らず、末尾の保険が「表示済みだが
   止まっている」ことを検出して最終フレーム保持を記録してから
   復帰する（945 の P2-1 と同じ記録経路）。二度流しなし・RELEASE
   は必ず抜ける。
3. **通知が来ない**（終了通知が完全に落ちる）:
   到着まで dragPhase は RELEASE のまま。到着の発火判定には入らず
   （dragPhase == NONE でないため）、refreshAnimState は保留記録
   のみ行う。最後に末尾の保険が「表示済みだが再生は止まっており、
   終了処理も走っていない」ことを検出し、最終フレーム保持と終了
   処理済みを記録してから復帰する。二度流しなし・RELEASE は必ず
   抜ける（先生の言う「到着時の保険で RELEASE を抜ける」経路）。

### 派生パターンの確認

- 到着時点でリリースがまだ再生中（止まっていない）: 保険は
  「表示中で再生中」として何もせず、印だけ下りる。その後の終了
  通知は通常の受理経路（スライド中でない onAnimFinished）で
  処理され復帰する。到着リリースの発火判定にも入っていない
  （dragPhase == RELEASE）ため二度流しにならない。
- 反転が連続する（閉じてすぐ開く等）: 2回目の cancelCornerSlide
  (preserveRelease = true) でも印は立ったまま（重複ログは出さない）
  で、最終的な到着で一度だけ判定される。
- 無移動の slideToCorner（既に目標の隅にいる）: cancel の直後に
  finishSlideToCorner が同期的に呼ばれるため、判定は実質その場で
  行われ、保留が残ることはない。
- IME 以外のスライド（フリック・吸着）: preserveRelease = true は
  slideToCorner の全呼び出しに共通するため、復帰判定はその
  スライドの到着まで（最大でも数百ms）遅れる。スライド中に
  dragPhase が RELEASE のままでも、refreshAnimState は保留記録
  のみに倒れ、表示は継続中の素材がそのまま流れるため実害はない。
  むしろ吸着スライド中にリリースが終わっていた場合の同種の
  二度流しも、到着で遅延終了が効くため合わせて閉じる。

## 検証

- aapt2 compile＋link: OK（検証用ディレクトリ verify_948_out を使用し、
  検証後に削除済み）
- kotlinc 全ソースコンパイル: **VERIFY OK**（exit 0）。警告は既存の
  addAction 非推奨のみで、新規警告なし。初回実行はサービス再起動で
  中断され jar が生成されなかったため、aapt2 の成果物が残っている
  ことを確認したうえで kotlinc のみ再実行し、exit 0 を確認した
- APK ビルドは範囲外（再ビルドはメイン側）

## 正直な留保（メイン・先生の再レビュー用）

- 復帰判定の保留は「次の到着」が必ず来ることに依拠する。スライドの
  終了経路は finishSlideToCorner（区間消化・無移動の同期呼び出し）と
  cancelCornerSlide のみであり、後者は preserveRelease = false なら
  その場で判定し直すため、保留が行き場を失う経路はコード上に無い
  ことを確認した。万一到着が来ない異常事態では、リリース素材に
  張られた見張りタイマーが実尺＋猶予で発火し、スライド中でなければ
  通常の受理経路で復帰する（スライド中の発火は遅延保持に入り、
  到着で消費される）。
- ensureReleaseNotStuck のガード（rootView なし・オーバーレイ
  非表示では何もしない）は従来どおり。到着時点でオーバーレイが
  畳まれている場合は復帰判定自体が不要な文脈であり、印は次回の
  cancel（preserveRelease = false）か復帰確定で下りる。
- playReleaseFromStart の呼び出し元は onDragFinished（ドラッグ
  開始時に preserveRelease = false のキャンセルが先行し、印は
  下りている）と finishSlideToCorner の IME 分岐（dragPhase ==
  NONE が条件で、印が立つ RELEASE 中は入らない）のみであり、
  印が立ったまま新規再生が始まる経路が無いことを確認した。その
  ため playReleaseFromStart 側での印の下ろしは入れていない。

## 実機確認で見てほしい点（メイン側へ）

1. キーボード避難中にリリースを終わらせ、終了直後にキーボードを
   閉じて復帰（今回の指摘経路）: 復帰到着でリリースがもう一度
   頭から流れないこと。到着後は状態プールのアニメーションが
   通常の速さで続くこと
2. キーボード避難・復帰の通常ケース（939・942 の本命ケースの
   回帰確認）: 避難到着・復帰到着でリリースが1回ずつ流れ、
   二度流しにならないこと
3. 避難中にキーボードを開閉素早く繰り返す: リリースが重なって
   再生されず、最終的に RELEASE から抜けて通常表示に戻ること
4. 通常のドラッグ→離す（吸着スライドあり）: リリースが1回流れ、
   到着後も頭から流れ直さないこと
5. logcat の ReleasePlay タグ: 「recovery deferred to next
   arrival」→「deferred recovery judged at arrival」の組が出た
   回が保留経路を通った回（反転が先に来た回）。この組の後に
   「play release on ime arrival」のログが続いていなければ
   二度流しは起きていない
