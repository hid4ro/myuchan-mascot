# QC: キーボード経由のリリース後にアニメが速く見える問題の追加修正（subtask 939）

## 結論

subtask 931 の二度流し修正に加え、Codex先生の見立て（subtask 937）に基づく
「終了通知の取り違え」対策を実装した。変更は MascotService.kt のみ。
aapt2 compile＋link OK、kotlinc 全ソースコンパイル VERIFY OK（exit 0、
警告は既存の addAction 非推奨のみで新規警告なし）。ローカルコミットまで
（push なし）。progress 90 で停止し、done 化はしていない。

## 先生の候補との対応

### 候補1（最優先）: RELEASE を先に立てる隙間での旧素材の終了の取り違え

- 機構: playReleaseFromStart() は新しい Drawable のデコード・表示より先に
  dragPhase=RELEASE を立てる。その間は旧素材が現行レイヤーに残っており、
  旧素材の終了通知（コールバック／見張りタイマーの両方）が届くと、
  従来の onAnimFinished は RELEASE 分岐でそれを「新しいリリースの終了」
  として受理していた。結果、リリースの途中が飛んで後続へ急に移る。
  IME 側だけ先読みキャッシュが無く、ほぼケース2（非同期デコード）になる
  ため、この隙間に入るのはキーボード経由の到着だけ、という本人の観察
  （通常のドラッグ離しでは起きない）とも一致する。
- 対策（実装済み）: リリースの終了受理に、次の条件を必須にした。
  (a) 終了した Drawable が、現在の再生の素材そのもので、現行レイヤーへ
      反映済みであること（新規フィールド releasePlayDrawable との同一性）
  (b) 反映時の世代（releasePlayDrawableGen）が現在の再生の世代
      （releasePlayGeneration = releasePlayId）と一致すること
  (c) コールバック経由の場合は、通知が捕捉した世代も現在の再生と
      一致すること
  playReleaseFromStart の開始時に releasePlayDrawable を null へ戻すため、
  ケース2のデコード待ちの間に届く旧素材の終了は全て破棄される。反映は
  ケース1（キャッシュのクロスフェード直前）・ケース2（デコード受理時）・
  ケース3（再開時）の各経路で記録する。

### 候補2（次点）: stop() の終了通知が非同期に混ざる（ケース3）

- 機構: 同一 Drawable の stop()→start() で、停止した前回再生の
  onAnimationEnd が非同期に届き、今回の再生の終了と取り違える。
- 対策（実装済み）: 終了コールバックが「離し再生の世代番号」を捕捉する
  形に変えた（setupAnimatedDrawable／新設 registerAnimEndCallback）。
  コールバック参照はインスタンスごとに WeakHashMap で保持し、離し再生の
  開始時に現行世代で登録し直す（ケース1・2・3の各経路）。ケース3では
  登録し直しを stop() の後に置き、同期・スナップショット的に届く古い
  終了は旧世代として弾けるようにした。
- 追加のシールド（判断の明記）: 非同期に「新しいコールバック側へ」届いた
  古い終了は世代だけでは弾けないため、ケース3の再開直後
  RELEASE_STALE_END_WINDOW_MS（500ms）の窓では終了を受理しない。
  根拠: 古い終了通知は stop() の時点で既に発信済みで窓内に届く一方、
  本物の終了は素材の実尺（2,791ms）が経つまで来ない。窓を実尺より
  十分小さく取れば本物を弾くことはない。500ms という値の選定は
  るぅちゃんの判断であり、先生・メインのレビューで覆してよい。
  残存リスク: 古い終了が窓（500ms）を越えて遅れて届く場合は取り違えが
  起き得るが、発信自体が stop() 時点のため実務上は無いと判断した。

### 候補3: 遅延クロスフェードの適用直前の再照合

- 実装済み: DeferredCrossfade に保留時点の状態世代（animGen）を持たせ、
  finishSlideToCorner での適用直前に現行の animGen と照合する。
  進んでいたら適用せず、Drawable を止めて破棄し、ログに残す。
- あわせて、遅延した再生終了（deferredFinishedDrawable）にも捕捉世代
  （deferredFinishedPlayGen）を保持し、到着後の onAnimFinished へ渡す
  ようにした（931 の deferredReleaseEnded の仕組みとは矛盾しない。
  世代が進んだ到着では RELEASE 分岐の受理条件が別途弾く）。
- 通常フローでの影響: スライド中の状態変更は保留方式で消費され、
  クロスフェード要求自体が差し替わるため、到着時点で世代が食い違うのは
  ライフサイクル系（初期化・破棄）の経路に限られる。誤爆はしない想定。

## 変更点（MascotService.kt のみ、+225/-14 程度）

- 新規フィールド: releasePlayGeneration、releasePlayDrawable、
  releasePlayDrawableGen、releasePlayStartedAtMs、
  releasePlaySameInstanceRestart、animEndCallbacks（WeakHashMap）、
  deferredFinishedPlayGen
- 新規定数: RELEASE_STALE_END_WINDOW_MS = 500L
- setupAnimatedDrawable: コールバック登録を registerAnimEndCallback へ
  集約し、世代を捕捉させる
- registerAnimEndCallback（新設）: 旧コールバックを解除して現行世代で
  登録し直す
- onAnimFinished: 引数 endPlayGen（既定 -1＝見張りタイマー経由）を追加。
  RELEASE 分岐の先頭に受理条件（上記 (a)(b)(c)＋ケース3シールド）を
  追加。受理・破棄（二重発火含む）は ReleasePlay タグで、世代番号と
  単調時計時刻つきでログに残す
- playReleaseFromStart: 開始時に世代と反映記録を初期化。ケース1・2・3
  の各経路で releasePlayDrawable／世代の記録とコールバックの登録し直し
  を行う。既存のケース別ログに世代と時刻を追加
- crossfadeToDrawable／DeferredCrossfade: 保留時に animGen を記録
- finishSlideToCorner: 遅延クロスフェードの適用直前に世代を再照合
  （不一致は ArrivalRelease タグでログ）。遅延終了には捕捉世代を渡す
- cancelCornerSlide: deferredFinishedPlayGen もリセット
- 931（9ba4cf5）・936（619f556）・928（3974bf1）・930（5591285）の
  変更には触れていない。到着プール廃止・IME 到着でのリリース再生・
  素材そのものも変更なし

## 正直な留保（メイン・先生のレビュー用）

- デコード失敗で離し素材が一度も反映されない場合、従来は旧素材の終了が
  偶然 RELEASE を解除していたが、本修正ではその偶然の解除が無くなる。
  同梱リソースのデコード失敗（Animated／静止画の両方）は現実には
  起きない想定で、静止画フォールバック（API 26〜27）では終了通知自体が
  存在しないため従来も同じ問題を持つ。対象端末（Pixel 10a）では
  AnimatedImageDrawable 経路のみが該当する。気になる場合は、ケース2の
  デコード失敗時に dragPhase を解除する逃がしを追加してほしい。
- ケース3シールドの窓 500ms は上記のとおり判断で入れた値。

## 検証

- aapt2 compile＋link: OK（出力先はディスク側 verify_939_out を使い、
  検証後に削除済み）
- kotlinc 全ソースコンパイル: **VERIFY OK**（exit 0）。警告は既存の
  addAction 非推奨のみで、新規警告なし
- APK ビルドは範囲外（次版ビルドはメイン側）

## 実機確認で見てほしい点（メイン側へ）

1. キーボードを開いて避難→しばらく開いたまま→閉じて復帰: 到着で
   リリースが1回だけ流れ、その後のアイドルが通常の速さで続くこと
   （今回の本命。修正前はリリースが飛ぶ／後続が急に始まることがあった）
2. キーボードを開いてすぐ閉じる（931 の二度流し条件）: 引き続き二度
   流れないこと
3. 通常のドラッグ→離す: リリースが1回だけ流れること（従来どおり）
4. logcat の ReleasePlay タグ: ケース2の再生開始直後に
   「end discarded ... own=false」が出ていれば、取り違えが実際に
   起きていて本修正で破棄できた証拠。逆に「end accepted」が再生開始
   から実尺（約2.8秒）より明らかに早く出る回があれば、まだ別の
   取り違えが残っている
5. ArrivalRelease タグに「skip deferred crossfade: stale gen」が
   出る回は、遅延適用の再照合で古い要求を弾いた回（通常は出ない想定）
