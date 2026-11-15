# v3.2 納品前 QC 記録（2026-11-15）

成果物: `~/workspace/your_files/myuchan_mascot_v32.apk`
（versionCode 24 / versionName 3.2、235,924,366 bytes。v3.1 は 235,924,369 bytes）

今回の範囲は吹き出しの横方向配置ルールの修正（コード変更）のみ。
素材には一切触っていない。経緯と仕様は仕様書 §31。

## ① 内蔵素材が v3.1 と同一であること

- v3.2 APK と v3.1 APK の ZIP エントリを読み、同梱アニメ素材全27本の
  MD5 とサイズを比較 → **全27本がバイト一致（不一致0、欠落0）**。

## ② 変更した配置ロジックのコード再読（MascotService.kt）

対象は吹き出しの横方向配置のみ。変更点は以下の5か所で、それ以外
（アニメーションエンジン・見張りタイマー・状態優先順位・タップ割当・
上下配置 ABOVE/BELOW の判定など）は無変更。

1. **方向フィールドの新設**: `BubbleHAlign { RIGHT, LEFT }` と
   `bubbleHAlign`（初期値 RIGHT）を追加。showOverlay の初期化と
   removeBubbleView のリセットでも RIGHT に戻す。
2. **layoutBubbleForShow（方向と実寸の決定）**:
   - 最大幅 `dp(BUBBLE_MAX_WIDTH_DP)`（332dp）で measure し、右端揃えの
     利用可能幅 `availRightAlign = mascotScreenX() + overlayWidthPx()`
     （＝マスコット右端の x 座標）に実寸が収まれば RIGHT のまま確定
     （従来挙動と同一）。
   - 収まらない場合は左端揃えを検討: 左端 `leftEdge` はマスコット左端を
     画面左端でクランプした値、その利用可能幅
     `availLeftAlign = screenWidthPx() - leftEdge` が `availRightAlign`
     より大きければ LEFT を採用し、`min(最大幅, availLeftAlign)` で
     再 measure する。
   - そうでなければ（右端揃え側が広いか同等）従来の最終フォールバック:
     RIGHT のまま `availRightAlign` へ縮小して再 measure する
     （旧コードの `frameW + logicalX` と等価。通常経路では表示前に
     論理座標の再検証が走るため logicalX = mascotScreenX()）。
   - 代表ケースの追跡: 右下の定位置では従来どおり RIGHT で無縮小。
     画面左端付近では LEFT が採用され最大幅まで広がる（今回の修正対象）。
     画面中央では両方向の利用可能幅が等しくなり、タイブレークとして
     RIGHT（広い方と同幅）になる。
3. **positionBubbleWindow（x 計算）**: `bubbleHAlign` に従い、RIGHT は
   `mascotScreenX() + frameW - bubbleWidthPx`、LEFT は `mascotScreenX()`。
   最後に従来どおり画面内へクランプ（v2.6.3 の安全網）。本体の移動追随で
   本関数が呼ばれ直しても方向は保持される。y 計算（ABOVE/BELOW）は無変更。
4. **出現アニメーションの pivotX（showSpeechBubble）**: LEFT は 0f、
   RIGHT は従来どおり bubbleWidthPx。pivotY は従来どおり bubbleHeightPx。
5. **納品 APK の dex 確認**: classes.dex 内に `BubbleHAlign` の文字列が
   存在することを確認（新コードが同梱されている）。

## ③ 署名の同一性

- `apksigner verify --print-certs`: Signer #1 certificate SHA-256 digest =
  `152ff838d5f3548f74e6ce42e793a012bee715db9fc3a20af198b0547c5eaffc`
  → v1〜v3.1 と同一（`152ff838…affc`）。v3.1 の上から上書きインストール可能。

## ④ バージョン確認

- `aapt2 dump badging`: package `jp.hiromu.myuchan.mascot`、
  versionCode 24 / versionName 3.2、minSdk 26 / targetSdk 34（従来どおり）。
- MainActivity の見出しも (v3.2) に更新済み。
- ビルド時のコンパイル警告は従来どおりの非推奨 API 警告のみ、エラーなし。

## 実機確認ポイント（未実施）

1. v3.1 の上から上書きインストールできること。APK 約236MB の所要時間。
2. **吹き出し配置の確認（今回の本命）**:
   - マスコットを画面左端付近へドラッグした状態で吹き出しを出し、
     従来のように極端に細くならず、左端揃えで右へ広く表示されること。
   - マスコットが右下の定位置にあるときは従来どおり右端揃えで、
     見た目が変わらないこと。
   - 画面中央付近では不自然な狭さ・はみ出しがないこと。
   - 左端揃え時の出現アニメーションが左端基点で自然に広がること。
   - 吹き出し表示中にマスコットをドラッグしても、吹き出しが方向を
     維持したまま追随し、本体と離れた位置へ単独で出ないこと。
3. §29.10 / §30.5 の残項目（幽霊化の再発チェック、状態優先順位、
   タグ検知、ブラウザ小窓、操作系の回帰、負荷、フリーズ修正の継続確認）。
