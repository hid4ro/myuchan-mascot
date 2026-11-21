# QC: Codex先生 再レビュー指摘の修正（subtask 945、v3.9.19 再レビューへの対応）

## 結論

subtask 944 の再レビュー（対象コミット b425089、判定「修正後に再レビュー」）で
残った P2×3件に対応した。指定3ケース（デコード失敗／静止画だけ成功／IME反転）は
再レビューで確認済み・合格であり、今回の指摘はいずれも「復帰の前後に終了通知が
遅れて届く」場合の巻き戻し・切り上げ経路である。変更は MascotService.kt のみ
（+126/-6）。928・930・936・939・942 の修正には触れていない（942 の仕組みの
上に、後始末の集約と棄却条件の追加を行った）。
aapt2 compile＋link OK、kotlinc 全ソースコンパイル VERIFY OK（exit 0、
警告は既存の addAction 非推奨のみで新規警告なし）。検証用出力
（verify_945_out）は削除済み。ローカルコミットまで（push なし）。
progress 90 で停止し、done 化はしていない。

## 指摘との対応

### P2-1: 復帰処理が、止まったリリースをフェード中に巻き戻す

- 機構（先生の指摘どおり）: リリース素材が再生を終えたのに終了通知が
  落ちた場合、到着処理（cancelCornerSlide／finishSlideToCorner の末尾）で
  ensureReleaseNotStuck() が先に復帰する。この「end lost」経路では
  finishedDrawable が設定されないため、復帰後のプール切替の途中で
  pinSettledLayer() が「止まっているから再開する」と誤認し、旧リリースを
  start() してフェードの下で先頭へ巻き戻していた。
- 修正: ensureReleaseNotStuck() の「表示済みだが再生は止まっており、
  終了処理も走っていない」分岐で、復帰の前に最終フレーム保持
  （finishedDrawable = current）と終了処理済み（releaseEndHandledFor =
  current）を記録するようにした。受理経路（onAnimFinished が終了を
  受理した場合）と同じ記録が入るため、後続の pinSettledLayer() は
  「1周再生を終えた素材」として扱い、start() も見張りの張り直しもせず、
  最終フレームを保持したままフェードが進む。

### P2-2: 復帰後の遅い終了が、通常プールの終了として処理される

- 機構（先生の指摘どおり）: completeReleaseToStatePool() は dragPhase を
  NONE にするが、次の素材のデコード中はリリースが現行レイヤーに残る。
  この間に遅い終了通知や旧見張りが届くと、judgeReleaseEnd() を経由せず
  通常のローテーションへ入り、1本プール（承認待ち等）では現行レイヤーの
  リリースを再び start() していた。
- 修正（先生の指定どおり2点）:
  - 旧見張りの無効化: 見張りタイマーの対象素材を記録する
    animWatchdogTarget を追加（armAnimWatchdog で張るたびに更新、
    disarmAnimWatchdog で解除）。completeReleaseToStatePool() で、
    その再生に張られた見張りだけを disarmAnimWatchdogFor() で無効化
    する（別の素材へ張られた見張りには触らない）。
  - 通常ローテーション手前での棄却: 復帰済みの離し素材を
    completedReleaseDrawable に記録し（completeReleaseToStatePool で
    記録、新しい離し再生の開始＝playReleaseFromStart で解除）、
    onAnimFinished の先頭（スライド遅延・保留消費・ローテーションの
    すべてより前）で、dragPhase が RELEASE でない間にこの素材から
    届いた通知を棄却するガードを追加した。見張り経由の発火も
    onAnimFinished を通るため、旧見張りが万一残っても同じガードで
    止まる（二重の備え）。ログは ReleasePlay タグの
    「late end discarded after recovery」。
  - あわせて後始末の集約: 反映済み素材の記録（releasePlayDrawable／
    releasePlayDrawableGen）の解除は、942 では
    recoverReleaseWithoutPlayback 側で行っていたが、受理経路でも
    同じ後始末になるよう completeReleaseToStatePool 側へ移した。
    復帰の確定時点で「見張り無効化・終了済み記録・反映記録の解除」が
    常にセットで走る。

### P2-3: 500msシールドはアプリ内の保留には効くが、Android側で配信が遅れた通知は通る

- 機構（先生の指摘どおり）: 942 の受取時刻ベースの窓（500ms）は
  アプリ内で保留された通知には効くが、前回の stop() 由来の通知が
  Android 側の配信遅延で 501ms 以降に新しいコールバックへ届くと、
  世代・同一性・反映世代がすべて一致してしまう（同一インスタンスの
  ため）ため、今回の素材がまだ再生中でも終了を受理して切り上げていた。
- 修正（先生の指定どおり2点）:
  - isRunning による棄却: judgeReleaseEnd() に runningStopEnd を
    追加した。コールバック経由（endPlayGen >= 0）で、同一インスタンス
    再利用（ケース3）かつ今回の Drawable がまだ isRunning の場合は、
    受取からの経過時間にかかわらず棄却する（ログに runningStop= を
    追加）。本物の終了は再生が止まってから届くため isRunning は
    false であり、この条件で本物が弾かれることはない。従来の窓
    （受取時刻で 500ms）は、止まった後に届く古い終了への備えとして
    そのまま残した。見張り経由（endPlayGen < 0）は、発火時点で
    再生中でも進行を強制するのが役目なので対象外。
  - 見張りを再生世代へ結び付ける: armAnimWatchdog() が、対象が
    現在の離し再生の素材なら張った時点の releasePlayGeneration を
    捕捉し、発火時に現在の世代と一致しない場合は進ませないように
    した。世代の照合は発火側で閉じ、見張り経由の endPlayGen は
    従来どおり -1 のままにしている（judgeReleaseEnd 側で
    コールバック経由と見張り経由を区別したままにするため。上記の
    isRunning 棄却がコールバック経由だけに適用されるのはこの
    ため）。張り直しのたびのトークン無効化と併せて二重になっている。

## 先生が JVM 検証で再現した2経路が、修正後にどう閉じるか

1. **遅い終了通知による再始動**:
   - 経路A（終了通知が落ちた場合）: 到着処理で ensureReleaseNotStuck が
     復帰する前に finishedDrawable を記録するため、その後のプール切替で
     pinSettledLayer が旧リリースを start() しない。最終フレームを
     保持したままフェードの下で畳まれる。
   - 経路B（終了受理・復帰の後に遅い通知／旧見張りが届く場合）: 復帰の
     確定時点で旧見張りは対象指定で無効化され、離し素材は
     completedReleaseDrawable に記録される。デコード待ちの間に届いた
     通知は onAnimFinished の先頭ガードで棄却され、保留消費にも
     ローテーションにも入らない。1本プールでもリリースが再び
     start() されることはない。
2. **シールド経過後の早期終了**: ケース3で前回の stop() 由来の通知が
   501ms 以降に届いても、今回の再生が再生中（isRunning）である限り
   judgeReleaseEnd が runningStopEnd で棄却する。今回の再生が本当に
   終わった時点では isRunning が false になっており、本物の終了は
   従来どおり受理される。前回の再生に張られた見張りは、トークン
   無効化に加えて発火時の世代照合でも止まる。

## 検証

- aapt2 compile＋link: OK（検証用ディレクトリ verify_945_out を使用し、
  検証後に削除済み。初回は /tmp の tmpfs が満杯で書き込みに失敗したため、
  942 と同じくワークスペース側に置いて再実行した）
- kotlinc 全ソースコンパイル: **VERIFY OK**（exit 0）。警告は既存の
  addAction 非推奨のみで、新規警告なし。見張りの世代結び付けの方式を
  見直した（世代を endPlayGen として渡す案から、発火側で照合する
  方式へ）ため、kotlinc 検証は見直し前・見直し後の2回とも exit 0 を
  確認した
- APK ビルドは範囲外（再ビルドはメイン側）

## 正直な留保（メイン・先生の再レビュー用）

- runningStopEnd は「本物の終了コールバックが届いた時点で
  AnimatedImageDrawable.isRunning が false である」ことに依拠する。
  これは AOSP の動作（再生完了で自ら止まってから onAnimationEnd を
  通知する）どおりで、既存コードも pinSettledLayer／
  ensureReleaseNotStuck で isRunning の意味を同じ前提で使っている。
  万一、実機で再生中に本物の終了が届く実装差があった場合でも、その
  終了は棄却されるが、世代に結び付けた見張りが実尺＋1500ms（再生が
  止まった後）に発火して復帰させるため、RELEASE は必ず抜ける。
- completedReleaseDrawable は次の離し再生が始まるまで1インスタンスを
  強参照で保持する。finishedDrawable と同じ寿命の持ち方であり、
  メモリ上の影響は無視できる範囲と判断した。
- onAnimFinished の先頭ガードはスライド遅延より前に置いた。スライド
  中に届いた遅い終了は遅延スロット（1枠）に入らず即座に棄却される。
  これは意図した挙動で、正規の表示中素材の終了が遅延枠を奪われて
  落ちる事故を防ぐ側に倒している。
- completeReleaseToStatePool での releasePlayDrawable の解除は、
  依存側（judgeReleaseEnd／ensureReleaseNotStuck／cancelCornerSlide の
  引き継ぎ判定）がすべて dragPhase == RELEASE を前提に読むことを
  確認したうえでの変更。復帰後（dragPhase = NONE）にこの記録を
  読む経路はない。

## 実機確認で見てほしい点（メイン側へ）

1. 通常のドラッグ→離す: リリースが1回流れ、最終フレームで止まって
   から次のアイドルへ切り替わること（切替のフェード下でリリースが
   先頭へ巻き戻らないこと）
2. 承認待ち（1本プール）の表示中にドラッグ→離す: 復帰後にリリースが
   再び頭から流れないこと
3. リリース再生中の再掴み→再離し（ケース3）を素早く繰り返す:
   再生途中で切り上がらず、最後の離しで1回分が頭から流れること
4. キーボード避難・復帰の到着リリース（939・942 の本命ケースの
   回帰確認）: 従来どおり1回だけ流れ、その後のアイドルが通常の
   速さで続くこと
5. logcat の ReleasePlay タグ: 「late end discarded after recovery」
   や「runningStop=true」の棄却が出た回は新ガードが働いた回
   （通常運用では出ない想定。出たら前後の経路を確認）
