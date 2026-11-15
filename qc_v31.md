# v3.1 納品前 QC 記録（2026-11-15）

成果物: `~/workspace/your_files/myuchan_mascot_v31.apk`
（versionCode 23 / versionName 3.1、235,924,369 bytes。v3.0 は 235,924,366 bytes）

今回の範囲は課題1（フリーズ修正）のみ。素材作業（シームレスループ統一・
尻尾の白残り除去）は本人の希望で v3.2 へ分離した（経緯は仕様書 §30）。

## ① 内蔵素材が v3.0 と同一であること

- v3.1 APK と v3.0 APK の ZIP エントリをストリーム読みし、同梱アニメ素材
  全27本の MD5 とサイズを比較 → **全27本がバイト一致（不一致0）**。
- あわせてビルド前のソース側でも、正規素材（animation_assets/）とアプリ内
  コピー（res/drawable-nodpi/）の全54ファイルが v3.0 時点のバックアップと
  バイト一致することを確認済み（変換スクリプトが先頭1本の正規ファイル保存
  途中で中断したため、当該ファイルはバックアップから復元し、再検証で
  全数一致を確認した。変換成果物は 0 バイトの破損ファイルのみで、利用可能な
  成果物は存在しない。変換スクリプトは v32_work/ に作業ファイルとして保管）。
- フレーム数・尺（ソース実測、ANMF チャンク解析）: 26本が 238フレーム×
  83ms = 19,754ms、anim_idle_main のみ 198フレーム×100ms = 19,800ms。
  見張りタイマーの尺対応表（下記②）はこの実測値で作成した。

## ② 見張りタイマーのコード実装の再読確認（MascotService.kt）

- `armAnimWatchdog(drawable, resId)`: 表示開始のたびに呼ばれる。世代トークン
  （`animWatchdogToken`、単調増加）を進め、旧タイマーを removeCallbacks で
  無効化してから `実尺＋1500ms`（`ANIM_WATCHDOG_MARGIN_MS = 1_500L`）で
  postDelayed する。発火時は「トークンが現行と一致」かつ「現在表示中
  レイヤー（layerViews[currentLayerIdx]）の drawable が対象と同一」の
  両方を満たす場合のみ `onAnimFinished(対象)` を呼ぶ。対象が
  AnimatedImageDrawable でない（静止画フォールバック）場合は張らない。
- 張る場所（全経路を確認）:
  1. `crossfadeToDrawable`: drawable の `start()` 直後（引数の resId で張る）。
  2. `pinSettledLayer`: settled drawable を start したとき（表示中レイヤー
     なら currentAssetRes、それ以外は 0＝デフォルト尺で張る）。
  3. `showAsset` の「表示中なら再生し直す」経路: start() 直後に張る。
  4. `onAnimFinished` の「同じ素材を再生し直す」経路: start() 直後に張る
     （進行経由でも張り直される）。
  5. 初回表示（showOverlay の同期デコード経路）は crossfadeToDrawable の
     即時固定（animate=false）→ pinSettledLayer 経由で張られる。
- `disarmAnimWatchdog()`: `stopMascotDrawables`（ウィンドウ除去時）で
  トークンを進め、タイマーを取り消す。
- 尺対応表 `animDurationMs(resId)`: anim_idle_main → 19,800L、その他26本
  → 19,754L、未知の素材 → 19,800L（デフォルト）。実測値（①）と一致。
- Animatable2 コールバック登録のメインスレッド化: `decodeAnimatedDrawable`
  はデコード専用にし、repeatCount=0 の設定と registerAnimationCallback は
  共通ヘルパー `setupAnimatedDrawable` でメインスレッド側から行う
  （`requestDecode` の handler.post 内で onReady の直前、および showOverlay
  の初回同期経路）。デコード自体は従来どおりバックグラウンドスレッド。
- 触っていないもの: プール構成・状態優先順位・クロスフェードの見た目・
  吹き出し・タグ検知・ブラウザ小窓・その他全機能（差分は上記のみ）。

## ③ 署名の同一性

- `apksigner verify --print-certs`: Signer #1 certificate SHA-256 digest =
  `152ff838d5f3548f74e6ce42e793a012bee715db9fc3a20af198b0547c5eaffc`
  → v1〜v3.0 と同一（`152ff838…affc`）。v3.0 の上から上書きインストール可能。
- `aapt2 dump badging`: package `jp.hiromu.myuchan.mascot`、
  versionCode 23 / versionName 3.1、minSdk 26 / targetSdk 34（従来どおり）。
- ビルド時のコンパイル警告は従来どおりの非推奨 API 警告のみ、エラーなし。

## 実機確認ポイント（未実施・従来分を含む）

1. v3.0 の上から上書きインストールできること。APK 約236MB の所要時間。
2. **フリーズ修正の確認（今回の本命）**: 待機・作業中・通常・種別・ブラウザ
   の各状態で、アニメが1周（約20秒）ごとに次の素材へ進む／ループすること。
   特に画面オフ・ロックを挟んだ前後でも止まらないこと。
3. 幽霊化の再発チェック: 定常表示が完全に不透明で、切替を繰り返しても
   薄くならないこと（§29.10 の継続項目）。
4. 状態優先順位・タグ検知・ブラウザ小窓・吹き出し位置など §29.10 の残項目。
