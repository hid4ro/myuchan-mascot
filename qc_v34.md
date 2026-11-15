# v3.4 納品前 QC 記録（2026-11-15）

成果物: `~/workspace/your_files/myuchan_mascot_v34.apk`
（versionCode 26 / versionName 3.4、235,924,368 bytes）

今回の範囲は「タグ種別アニメが再生されない問題」の修正のみ
（コード変更4件: 照合拡張／種別即時切替／最低1周の確認／暫定デバッグログ）。
素材には一切触っていない。経緯と仕様は仕様書 §33。

## ① 内蔵素材が v3.3 と同一であること

- v3.4 APK と v3.3 APK を展開し、同梱アニメ素材全27本の MD5 を比較
  → **全27本がバイト一致（不一致0、欠落0）**。
  ハッシュ一覧: `~/workspace/mascot-apk/v34_work/v33_anim_md5.txt` /
  `v34_anim_md5.txt`。
- あわせて APK の全エントリ（両版とも35件）を比較 → 変更があったのは
  `AndroidManifest.xml`（バージョン）、`classes.dex`（本修正）、
  `META-INF/*`（再署名）のみ。追加・削除エントリなし。

## ② バージョンと署名

- aapt2 dump badging: `versionCode='26' versionName='3.4'` を確認。
- apksigner verify --print-certs: 署名証明書 SHA-256 は
  `152ff838d5f3548f74e6ce42e793a012bee715db9fc3a20af198b0547c5eaffc`
  で、v3.3 の証明書と完全一致（上書きインストール可）。

## ③ 変更ロジックの検証（MascotService.kt のみ。SpeechListener.kt は無変更）

### 変更A: 照合拡張（parseLeadingTag / TAG_CANDIDATES）

- 実コードと同一の TAG_TABLE / TAG_CANDIDATES / parseLeadingTag を
  複製した単体テスト（`~/workspace/mascot-apk/v34_work/TagParseTest.kt`、
  R.drawable はダミーIDに置換）を kotlinc で実行 → **21件全て合格**。
  内訳: #付き形（従来動作の維持）、記号なし形（転職夜／転職朝が
  「朝」に優先すること、バッテリー、スポット＝種別なし、タグ単体）、
  全角＃形、全角スペース／改行の区切り、誤認防止（「朝のニュース」
  「#乗り換え案内」「乗り換え案内」「訪問しました」「次発は10時です」
  がいずれもマッチしないこと）。
- 納品 dex の Companion 初期化コードを dexdump で確認:
  `removePrefix("#")` の呼び出しと、"＃" の構築が
  `const v13, #0000ff03` → `StringBuilder.append(C)` になっていること
  （単一文字テンプレートのコンパイラ最適化のため文字列プールには
  現れない。正体は文字定数 0xFF03 ＝ 全角＃で正しい）。

### 変更B: 種別プールの即時切替（refreshAnimState）

- コード再読で分岐順を確認: (1) ドラッグ中は保留記録のみ、
  (2) 現在と同一キーなら保留クリア、(3) キーが "CAT:" 始まりなら
  switchAnimPool で即時切替、(4) 静止画フォールバックは即時、
  (5) それ以外は保留。即時切替の前例（onDragStarted）と同型。
- ドラッグ中に種別メッセージが来ても、(1) により表示はドラッグ側が
  握り続け、種別は保留記録のみになる（ドラッグを妨げない）。

### 変更C: 最低1周の保証（コード確認のみ。追加ガードなし）

- 吹き出しが消える経路（removeBubbleView）は bubbleAnimActive /
  bubbleCategoryRes を解除して refreshAnimState を呼ぶ。この時点で
  解決されるのは下位プールであり、変更B の即時分岐は "CAT:" 始まり
  の場合だけなので、下位への復帰は従来どおり保留に記録される。
- 表示中の種別素材は repeatCount=0 の1周再生で、保留の消費点は
  onAnimFinished の1箇所だけ。終了コールバックが届かない場合も
  v3.1 の見張りタイマー（実尺＋1500ms）が onAnimFinished を呼ぶ。
  よって吹き出しが消えた後も種別アニメは必ず1周再生されてから
  下位プールへ切り替わる。**追加のガードは不要と判断した。**

### 変更D: 暫定デバッグログ（handleSpeech）

- 納品 dex 内に `const-string "MascotTagDebug"`（Log.d 呼び出し）が
  含まれることを dexdump で確認。v3.3 の dex には存在しない。
- ログ内容はタイトルと本文の先頭30文字。**実機で入力形を確認したら
  次回ビルドでこの Log.d と import android.util.Log を削除すること。**

## ④ コード差分の範囲

- MascotService.kt: import 追加（android.util.Log）1件、handleSpeech
  入口の Log.d、refreshAnimState の分岐追加とドキュメントコメント、
  TAG_TABLE 周辺のコメント、TAG_CANDIDATES の新設、parseLeadingTag
  の照合ループ差し替え。以上が修正A〜Dの範囲に収まる。
- build-manual.sh: バージョン（26 / 3.4）と成果物名（v34）の更新のみ。
- それ以外のソース（SpeechListener.kt、Prefs.kt、MainActivity.kt、
  AutoSendService.kt、CopyRelayActivity.kt、リソース、マニフェスト）
  は無変更。

## 実機確認ポイント

仕様書 §33.4 に記載（タグ付きメッセージでの即時切替とタグ除去、
吹き出し消去後も1周再生されること、通常文での誤認なし、
MascotTagDebug ログでの入力形確認、ドラッグとの両立、上書き
インストール可否）。
