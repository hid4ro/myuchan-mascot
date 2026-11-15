# v3.5 ビルド検証記録（qc_v35）

実施日: 2026-11-15
成果物: `~/workspace/your_files/myuchan_mascot_v35.apk`

## ビルド

- 手順: `bash ~/workspace/mascot-apk/build-manual.sh`（aapt2 → kotlinc → d8 → zipalign → apksigner）
- 結果: **BUILD OK (v3.5)**。エラーなし。警告は既存の非推奨API警告のみ（Notification.addAction、SOFT_INPUT_ADJUST_RESIZE の deprecation）。
- 途中経過: 初回コンパイルで `notifySlideResize` の Float/Double 型不一致が1件出たため、ピンチ側と同型（Double演算）に修正して再ビルドし解消。

## バージョン・署名

- aapt2 badging: package `jp.hiromu.myuchan.mascot`、**versionCode 27 / versionName 3.5**、minSdk 26、targetSdk 34。
- 署名証明書 SHA-256: `152ff838d5f3548f74e6ce42e793a012bee715db9fc3a20af198b0547c5eaffc`（v1以来の恒久鍵と同一。上書きインストール可能）。
- build.gradle.kts も 27 / "3.5" に同期済み。
- APKサイズ: 329,277,462 bytes（v3.4: 235,924,368 bytes。新素材13本の追加分として妥当）。

## 素材の検証

- APK内の drawable-nodpi は anim_* 40本＋mascot_still.png の41ファイル。
- 全40本について、APK抽出ファイルと res 配置ファイルの MD5 が一致することを確認。
- 後継・新規の主要10件＋tailsway について、正規素材（`animation_assets/`、`remake_tailsway/`）との MD5 一致を確認（yawn r4、typing redraw、browser redraw r3、visit r4/r5、focus 補正版、drag grab/move/release、browser wait r2、tailsway remake）。
- 全40本の実測（WebP ANMF 解析）: 全て 780×779。尺は 19,754ms（238f）が標準、idle_main 19,800ms、browser_wait2 19,422ms（234f）、drag_grab 542ms / drag_move 2,708ms / drag_release 5,208ms。コード側の animDurationMs テーブルと一致。

## コード変更の検証（静的確認）

- MascotTagDebug と `import android.util.Log` の残存なし（grep 確認。言及は変更履歴コメントのみ）。
- プール結線: resolveAnimPool が BROWSER_POOL / CATEGORY_POOLS を参照、WORKING_POOL 9本、DRAG_RELEASE_POOL が onDragFinished から参照されることを確認。
- 既存機能の不変条件: 状態優先度（ブラウザ＞タグ種別＞作業中＞通常＞待機）、ピンポンループ、保留方式（refreshAnimState は未変更）、種別プールの即時切替、定型文自動送信経路（自由入力も同一の onQuickMessageSelected を通る）。

## 未実施（実機確認待ち）

- 実機テストは本作業では実施できない。確認項目は仕様書 §34.9 に列挙した。
- 特に注意: (a) パネル窓のフォーカス可能化に伴う IME 表示の可否、(b) ブラウザ検知の新条件が実カードのタイトル形式に合っているか、(c) ドラッグ素材の配置（素材側 union-fit で約85%・約62px下）の見た目。
- #スポット のタグ未除去は未解決（仕様書 §34.8）。到達通知テキストの実物回収が次の手がかり。
