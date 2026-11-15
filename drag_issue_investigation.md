# ドラッグで移動できない問題 調査報告（v3.4 実機 / v3.5 修正案）

- 調査日: 2026-11-15
- 対象: `~/workspace/mascot-apk/app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt`（v3.4 時点、3884行）
- 報告: 本人「なんか移動できなくなるときあるなー」＋画面録画10.25秒
  （`~/workspace/user/media_library/video/33/33e19d5eeb13157747c2e1b8415a145431ebec504ea788dc6ae998a45d7b3da5.mp4`）
- 本調査ではビルド・APK差し替えは行っていない（調査と修正案のみ）。

---

## 1. 結論（要約）

**最有力候補は「当たり判定矩形（判定ビュー）の外側から掴むと、そのジェスチャ全体が無反応になる」設計上の死角（候補A）。**
コード上「そうなる」ことが確定している仕組みであり、「ときどき」という出方・録画の様子（キャラに触れているのに位置も反応も変わらない場面がある）とも一致する。

録画だけでは「この録画の失敗が A である」とまでは断定できない（指の軌跡は2fpsサンプリングでは復元不能）。ただし A は発生条件がコードで証明でき、修正も最小変更で済むため、v3.5 の第一修正として推す。あわせて、同じ症状を起こしうる経路が他に3つ（B: 長押し先行、C: ピンチ誤検知、E: パネル表示中）コード上で確認できた。D（OSのジェスチャーナビゲーションによる横取り）はコード外要因として切り分け手順に含めた。

**半透明に見える点については原因が説明できる（§5）。タッチ可否とは無関係。**

---

## 2. 録画で観察された現象

2fpsで全21フレームを抽出し、マスコット周辺を原寸切り出しで確認した。

- マスコットは画面左下（ドックのアイコン列の上）に表示され、**10秒間ほぼ位置が変わらない**。アニメーション素材自体は切り替わっている（耳が横向きのポーズ→耳立ちポーズ等）。
- 約6秒のフレームでは**顔の上にタッチポインタ（録画のタッチ表示円）が写っている**。約7.5秒のフレームではキャラの右側（壁紙上）にもタッチ円がある。触っているのに動いていない場面が存在する。
- 約4.5〜5秒のフレームでは、**キャラ全体が薄く透け、背後のドックアイコン（Gmail・地図）が体を通して見える**。2つのポーズが重なったゴースト状。約6秒のフレームでも下半身にアイコンの透けが残り、約7.5秒以降は完全に不透明に戻っている。
- 吹き出し・定型文パネルは出ていない。本体が消える（退避する）場面もない。トーストも見えない。

---

## 3. 最有力候補 A: 判定矩形の外側は「吸収して捨てる」ため、掴む場所で成否が決まる

### 仕組み（コード根拠）

1. タッチ判定は表示窓の中の子ビュー `MascotTouchView`（判定ビュー）だけが担う。ドラッグ・タップ・ピンチ・長押しはすべてこのビューの `onTouchEvent`（L3302〜）が起点。
2. 判定ビューの大きさは表示枠いっぱいではなく、**素材の不透明ピクセル外接矩形を中心基準で約0.87倍に縮小した矩形**（`layoutGestureView` L2264〜、`switchAnimPool` のたびにも張り替え）。
   - 待機: `TOUCH_IDLE_LEFT=0.217, TOP=0.087, RIGHT=0.886, BOTTOM=0.911`（L3485〜3488）
   - 作業中: `TOUCH_WORKING_LEFT=0.087, TOP=0.085, RIGHT=0.911, BOTTOM=0.850`（L3489〜3492）
   - 実測の不透明外接矩形（待機）は正規化で約 [0.167, 0.026]〜[0.936, 0.973]。つまり**見えているキャラのうち、左端約5%・上端約6%・右端約5%・下端約6%の帯は「見えているのに触れない」**。耳の先・しっぽの先・足元はこの帯にかかりやすい。さらに外接矩形の外側（フレームの透明な隅）も当然触れない。
3. 判定矩形の外側に落ちたタッチは、背面へ抜けず**コンテナの吸収リスナーが握りつぶす**（`showOverlay` 内 L1275 `setOnTouchListener { _, _ -> true }`。v2.6 単一窓化時の仕様変更、仕様書 §25）。Android のタッチ配信は ACTION_DOWN の着地点で決まるため、**そのジェスチャは最後まで何も起きない**（ドラッグにならないだけでなく、押下の潰れアニメーションすら出ない＝完全な無反応）。
4. 結果として「顔や体の中心を掴めば動く／耳・しっぽ・足元から掴むと無反応」という、**掴む場所依存の成否**になる。本人の「移動できなくなるときある」という表現と一致する。

### 副次的な悪化要因

- 判定矩形はプールごとに形が違う（待機と作業中で左端・下端が大きく違う）。さらにドラッグ開始時は `onDragStarted`（L2536〜）がプールを DRAG_GRAB へ即時切替し、`isWorkingPool()` が false になるため**判定矩形が待機形へ張り替わる**。進行中ジェスチャの配信先は DOWN 時点で固定されるので継続中のドラッグは切れないが、「さっき掴めた場所が次は掴めない」という体感のばらつきを増やす。
- ドラッグのたびに `dragOverlayBy`（L2354〜）→ `clampOverlayPosition` → `applyWindowGeometry`（L1474〜）が走り、`updateViewLayout` と `layoutGestureView`（判定ビューの LayoutParams 再設定）が MOVE ごとに実行される。タッチ対象は固定済みのため直接の切断要因ではないが、無駄な再レイアウトではある（Codex への確認事項に含めた）。

### 切り分け方（実機）

- 「タッチ操作を表示」ON で、(a) 顔の中心、(b) 耳の先、(c) しっぽ、(d) 足元、の4か所からそれぞれドラッグしてみる。(a) だけ成功し (b)〜(d) が無反応（潰れアニメーションも出ない）なら A で確定。

---

## 4. その他の候補（コード上で経路を確認済み）

### 候補 B: 長押し（550ms）がドラッグに先行して退避してしまう

- `MascotTouchView` は DOWN のたびに `longPressRunnable` を 550ms で予約する（L3323〜3324）。移動してドラッグしきい値（マンハッタン距離 >10dp、L3347）を超えれば取り消されるが、**押さえてから一拍置いて滑らせ始める**操作では、550ms 時点で `onLongPress` が先に発火する。
- サービス側 `onLongPress`（L2234〜2237）は即 `hideOverlayInternal()` → `removeOverlayViewAnimated()`（L887〜）でフェードアウトし、`touchView.isEnabled=false`（L904付近）にする。**指を離す前に本体が消え始め、そのジェスチャは二度とドラッグにならない。**
- 録画では本体が消える場面がないため、この録画の主因ではない。ただし「掴んでから考える」癖があると日常的に踏む経路。切り分け: 1秒押し続けてから滑らせる→トースト「通知に引っ込んだよ」が出て消えれば B。

### 候補 C: ピンチ誤検知でドラッグが打ち切られ、全指が離れるまで復帰しない

- 片手持ちで端末を支える指や手のひらが判定矩形内に入ると、`ScaleGestureDetector.onScaleBegin`（L3244〜）が発火し、**進行中のドラッグをその場で終了**（`dragging=false` + `onDragEnd` 発火＝位置保存＋プール復帰）する。
- ピンチ終了後は `afterPinch=true`（L3276）になり、**全ての指が離れるまで MOVE は読み捨て**られる（L3335〜3339）。利用者からは「ドラッグの途中で急に止まり、指を離して掴み直すまで動かない」に見える。
- 録画からは指の本数が分からず否定も肯定もできない。切り分け: もう1本の指をキャラ上に軽く添えた状態でドラッグすると途中で止まるなら C。

### 候補 D: OS のジェスチャーナビゲーションによる横取り（コード外要因）

- 録画のマスコットは画面下端（ドック上）にいる。下端付近から上へ滑らせる動きは Android のホームジェスチャー領域と重なり、システムがジェスチャーを横取りするとアプリ側には ACTION_CANCEL が届いてドラッグが終わる（ACTION_CANCEL 処理自体は L3402〜にあり、状態は正しく畳まれる）。
- ホーム画面上ではホームジェスチャーが発動しても見た目が変わらないため、録画では痕跡が残らない。切り分け: マスコットを画面中央へ移してから同じ操作をすると再現しない／下端から始めると失敗する、なら D の寄与大。コードでの完全な防止は困難（緩和のみ）。

### 候補 E: 定型文パネル表示中はマスコットにタッチが届かない

- パネル窓は全画面（MATCH_PARENT×MATCH_PARENT、L3036〜）で本体窓より上に重なり、全面に透明な backdrop（L2963〜）がある。パネル表示中のタッチは全てパネル窓が受け、backdrop のドラッグはクリックにならないため**パネルも閉じず、マスコットも動かない**。きれいなタップで初めて閉じる。
- 録画にパネルは出ていないため、この録画の原因ではない。ただし「ダブルタップした後に動かせない」と混同しうる経路として記録する。

### 除外できたもの（仮説の検証結果）

- **ダブルタップ判定（300ms）はドラッグを打ち消さない。** 単タップの保留は DOWN で取り消され（L3321〜3322 `cancelPendingTap`）、ドラッグ判定は保留と無関係に MOVE で独立して立つ。
- **バネ演出（ドラッグ傾き）は位置更新と競合しない。** `tickDragTilt`（L2600〜）は `mascotStack.rotation` のみを変更し、ウィンドウ座標・LayoutParams には触らない。
- **保留方式のプール切替はドラッグを妨げない。** ドラッグ中は `refreshAnimState`（L1633〜）が保留記録のみを行い、表示切替はドラッグ側が即時占有する。
- **吹き出し窓は本体窓と重ならない**配置（v2.6.2、L1520〜）で、ブラウザ文小窓は FLAG_NOT_TOUCHABLE（L2111〜2112）。この2窓がマスコットのタッチを奪う経路はない。
- **フェード復帰後のタッチ無効化残りはない。** `removeOverlayViewAnimated` で `touchView.isEnabled=false` になるが、`restoreFadingOverlay`（L937〜）で `isEnabled=true` に戻ることを確認済み。

---

## 5. 半透明に見える点について

- 録画の透けは、**素材切替時の重ねクロスフェード（250ms）の最中**と判断する。`crossfadeToDrawable`（L2019〜）は旧レイヤーを alpha=1 のまま下に残し、新レイヤーを 0→1 で重ねる方式のため、**新素材にだけ存在する輪郭部分（耳の先など）はフェード中だけ半透明**になり、背後の壁紙・アイコンが透ける。録画の「2ポーズが重なったゴースト＋アイコンの透け」はこの見え方と一致し、前後のフレームでは完全に不透明へ戻っている（持続する半透明状態ではない）。
- 切替は素材の1周終了ごと（約19.8秒周期のローテーション）に加え、プール切替・ドラッグ開始（GRAB への即時切替）でも起きるため、触っている最中に目撃しやすい。
- **タッチ可否との連動はない。** v3.x の当たり判定はピクセル alpha を見ておらず（旧方式は v2.5/v2.6 で廃止）、表示 alpha が中間値でも判定ビューのタッチ処理は変わらない。「半透明だから触れない」のではない。

---

## 6. v3.5 向け修正案（最小変更）

### 修正1（候補A・本命）: 判定矩形を不透明外接矩形まで広げる

- 変更箇所: companion の `TOUCH_IDLE_*` / `TOUCH_WORKING_*` 定数（L3485〜3492）のみ。
- 待機: 実測外接矩形どおり `LEFT=0.167, TOP=0.026, RIGHT=0.936, BOTTOM=0.973` に戻す（0.87倍の縮小をやめる）。作業中も同様に実測外接矩形（[20,22]〜[759,707]／780x779 → 約 `0.026, 0.028, 0.973, 0.907`）へ。
- ポイント: 窓自体は現行でも表示枠全体のタッチを吸収している（背面へ抜けない）ため、**矩形を広げても「背後へ抜ける範囲」は変わらない**。変わるのは「ジェスチャーが開始できる範囲」だけ。v2.6.1 で不評だった「当たり判定が大きい」問題は吸収範囲の話であり、本変更はそれを悪化させない。
- さらに割り切るなら判定ビューを表示枠全体（0,0,1,1）にすることも可能だが、タップまで全面に効くと透明な隅へのタッチでアプリが開く誤爆が増えるため、外接矩形までを推奨する。

### 修正2（候補B）: 長押しの退避実行を指が離れるまで遅らせる

- 変更箇所: `MascotTouchView` の `longPressRunnable` と ACTION_UP 処理。
- 550ms 時点では「長押し成立」フラグ（現行 `longPressFired`）を立てるだけにし、`onLongPress` の実行（退避）は ACTION_UP 時点へ移す（ドラッグに化けた場合は実行しない）。押している最中に本体が消えなくなり、「押さえてから滑らせる」操作がドラッグとして成立するようになる。長押し退避の体感（離した瞬間に引っ込む）はほぼ維持できる。

### 修正3（候補E）: パネルの backdrop を ACTION_DOWN で閉じる

- 変更箇所: `showQuickPanel` の backdrop（L2963〜）を OnClickListener から OnTouchListener（ACTION_DOWN で `removePanelWindow()` し、イベントは消費）に変える。ドラッグの1ジェスチャー目は閉じる動作に使われるが、「閉じもせず動もしない」行き詰まりは解消される。

### 修正4（候補C・任意）: ピンチ開始でドラッグを即死させない

- 侵襲が大きいため v3.5 では見送りも可。やるなら `onScaleBegin` でドラッグ中は `onDragEnd` を呼ばず「ドラッグ中断（スパン変化が確定したら初めてピンチ扱い）」とする段階化が必要。まずは実機切り分けで C の実在を確認してから判断する。

### 候補D への対応

- コードでの根本対策はない。デフォルト配置・保存位置が画面下端のジェスチャー領域に常駐する場合は失敗率が上がることだけ利用者向けに留意点として伝える。

---

## 7. 実機での切り分け手順（まとめ）

開発者向けオプション等は不要。「タッチ操作を表示」を ON にして次を試す。

1. 顔の中心／耳の先／しっぽ／足元から各1回ドラッグ → 中心だけ成功し、端は無反応（潰れも出ない）なら **A 確定**。
2. 1秒押し続けてから滑らせる → トーストが出て本体が引っ込むなら **B**。
3. もう1本の指をキャラ上に添えてドラッグ → 途中で止まり、離すまで再開しないなら **C**。
4. 本体を画面中央へ移して同じドラッグ → 中央では成功し、下端配置でのみ失敗するなら **D** の寄与。
5. 定型文パネルを開いた状態でドラッグ → 全く反応しないなら **E**（仕様として確定済み）。

---

## 8. Codex エスカレーション用パッケージ（必要時にそのまま渡せる自己完結版）

### 8.1 質問

Android オーバーレイ（TYPE_APPLICATION_OVERLAY、単一窓）上のマスコットが「ドラッグで移動できないことがある」。下記のコード抜粋と観察事実から、(1) 見落としているタッチ切断経路がないか、(2) 特に「ドラッグの MOVE ごとに判定ビューの LayoutParams を再設定し、WindowManager.updateViewLayout を呼ぶ」ことが進行中ジェスチャーの配信・インターセプトに影響しうるか、(3) 候補A〜Eの優先順位への異論、をレビューしてほしい。

### 8.2 観察事実

- ホーム画面左下（ドック上）に表示。10秒の録画中、素材は切り替わるが位置はほぼ不変。顔へのタッチ表示あり。それでも動かない場面がある。
- パネル・吹き出しは非表示。本体が消える場面なし。
- 素材切替の瞬間に約250ms、キャラが半透明に透ける（仕様どおりのクロスフェードと判断）。

### 8.3 関連コード抜粋（MascotService.kt、v3.4）

判定矩形の定数（L3485〜3492）:

```kotlin
private const val TOUCH_IDLE_LEFT = 0.217f
private const val TOUCH_IDLE_TOP = 0.087f
private const val TOUCH_IDLE_RIGHT = 0.886f
private const val TOUCH_IDLE_BOTTOM = 0.911f
private const val TOUCH_WORKING_LEFT = 0.087f
private const val TOUCH_WORKING_TOP = 0.085f
private const val TOUCH_WORKING_RIGHT = 0.911f
private const val TOUCH_WORKING_BOTTOM = 0.850f
// 実測の不透明外接矩形（待機）: [130,20]-[730,758] / 780x779
// = 正規化 [0.167,0.026]-[0.936,0.973] を中心基準 0.87 倍に縮小したもの
```

コンテナの吸収リスナー（L1275、showOverlay 内）:

```kotlin
// 判定ビューが消費しなかったタッチは、この窓の中で吸収して捨てる（背面へは抜けない）
setOnTouchListener { _, _ -> true }
```

判定ビューの配置（L2264〜 layoutGestureView、プール切替と applyWindowGeometry のたびに再実行）:

```kotlin
val rect = if (isWorkingPool()) TOUCH_WORKING_* else TOUCH_IDLE_*
lp.width = ((rect[2] - rect[0]) * w).toInt()
lp.height = ((rect[3] - rect[1]) * h).toInt()
lp.leftMargin = extraLeftPx() + (rect[0] * w).toInt()
lp.topMargin = extraTopPx() + (rect[1] * h).toInt()
view.layoutParams = lp
```

ジェスチャー判定（MascotTouchView.onTouchEvent L3302〜、要点）:

```kotlin
ACTION_DOWN -> {
    gestureActive = true
    cancelPendingTap()               // 単タップ保留は DOWN で取消し
    postDelayed(longPressRunnable, 550)  // 長押し予約
    onPressDown?.invoke()
}
ACTION_MOVE -> {
    if (!gestureActive) return false
    if (afterPinch) { /* 読み捨て */ return true }
    if (pinching || scaleDetector.isInProgress) { /* 読み捨て */ return true }
    val totalMove = abs(rawX - downRawX) + abs(rawY - downRawY)  // マンハッタン
    if (!dragging && totalMove > dpTouchSlop() /* 10dp */) {
        dragging = true
        removeCallbacks(longPressRunnable)
        onDragStart?.invoke()
    }
    if (dragging) onDrag?.invoke(dx, dy)  // raw 差分
}
ACTION_UP -> { /* ドラッグ終了 or 長押し無効化 or タップ保留（300ms遅延）/ダブルタップ判定 */ }
ACTION_CANCEL -> { if (dragging) onDragEnd?.invoke(); 状態リセット }
```

長押し（L3282〜、L2234〜）:

```kotlin
private val longPressRunnable = Runnable {
    if (gestureActive && !dragging && !pinching) {
        longPressFired = true
        onLongPress?.invoke()   // サービス側: Toast + hideOverlayInternal()（即フェード退避、判定ビュー isEnabled=false）
    }
}
```

ピンチ（L3244〜）:

```kotlin
override fun onScaleBegin(detector): Boolean {
    if (!gestureActive) return false
    pinching = true
    removeCallbacks(longPressRunnable)
    if (dragging) { dragging = false; onDragEnd?.invoke() }  // ドラッグを打ち切る
    return true
}
override fun onScaleEnd(detector) { pinching = false; afterPinch = true /* 全指が離れるまで無効化 */ }
```

ドラッグの位置反映（L2354〜 dragOverlayBy → L1474〜 applyWindowGeometry）:

```kotlin
private fun dragOverlayBy(dx: Int, dy: Int) {
    logicalX += dx; logicalY += dy
    clampOverlayPosition()  // → applyWindowGeometry()
}
private fun applyWindowGeometry() {
    // params.x/y/width/height を再計算
    positionBubbleWindow(); positionBrowserTextWindow(); layoutGestureView()
    windowManager?.updateViewLayout(view, params)   // MOVE ごとに実行される
}
```

パネル（L2963〜、L3036〜）: 全画面窓（MATCH_PARENT）＋全面 backdrop（OnClickListener で閉じる）。表示中は本体窓より上位で全タッチを受ける。

### 8.4 仮説一覧

| # | 仮説 | コード上の根拠 | 録画との整合 |
|---|------|---------------|--------------|
| A | 判定矩形外（耳・しっぽ・足元・透明部）から掴むと吸収リスナーが握り、ジェスチャー全体が無反応 | 定数・吸収リスナー・単一窓仕様 | 一致（無反応の場面あり）。ただし録画だけでは着地点を証明できない |
| B | 550ms 長押しが先行発火し退避開始、ドラッグ不能化 | longPressRunnable と onLongPress の即時退避 | 録画では消えていないため本件では否定的 |
| C | 2本目の接触でピンチ誤検知→ドラッグ打切り＋afterPinch で全指離すまで固定 | onScaleBegin / afterPinch | 指が見えず不明 |
| D | 下端ジェスチャー領域で OS に横取りされ ACTION_CANCEL | 配置（画面下端）と Android の仕様 | 痕跡が残らないため否定も肯定もできない |
| E | パネル表示中は全画面窓がタッチを占有 | パネル窓の構成 | 録画にパネルなし。本件では否定 |

### 8.5 切り分けに必要な追加情報

- 実機で「タッチ操作を表示」を有効化した再録画（着地点と軌跡）。
- 失敗時の状況メモ: 掴んだ部位／押さえていた時間／指の本数／パネルの開閉／本体の画面上の位置（下端か中央か）。
- 可能なら MascotTouchView に一時デバッグログ（DOWN 座標・gestureActive 成否・CANCEL 受信）を入れた切り分けビルドでの再現ログ。
