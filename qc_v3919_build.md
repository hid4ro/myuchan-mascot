# QC: v3.9.19 ビルド（subtask 932）

- 実施: 2026-11-22（はなちゃん）
- 結果: ビルド成功。納品はしていない（納品前に Codex先生の実装レビューを通す手順。レビュー対象に本版の変更一式を含めること）

## 取り込み確認（ビルド前）

git log で以下6コミットがすべて main の HEAD（960da8c 時点）の祖先であることを `git merge-base --is-ancestor` で確認した。

| コミット | 内容 |
|---|---|
| cea8f91 / b5fe548 | v3.9.18 本体（ホップ頂点で耳が切れる問題の修正） |
| 3974bf1 | subtask 928 吹き出しの尾の一筆輪郭化（BubbleOutlineDrawable） |
| 5591285 | subtask 930 リリースモーションを v3.9.16 版へ復元 |
| 9ba4cf5 | subtask 931 キーボード避難・復帰の到着でリリースを二度流す問題の修正 |
| 619f556 | subtask 936 グロー不発の弱点2点の修正（リスナー再接続・UNKNOWN_TASK 誤判定是正） |

- バリエーション素材（subtask 935）は入れていない：res 内のリリース素材は `anim_drag_release.webp` のみで、`DRAG_RELEASE_POOL` は `listOf(DRAG_RELEASE_RES)` の1本のまま（MascotService.kt:8407 で確認）。

## ビルド

- build-manual.sh で versionCode 76 / versionName 3.9.19 に更新してビルド（aapt2 compile/link・kotlinc・d8・zipalign・apksigner の手動パイプライン）。
- kotlinc の警告は既存の addAction 非推奨のみ。新規警告なし。
- スクリプト内の BUILD OK (v3.9.19) を確認。

## 成果物実測

| 項目 | 値 |
|---|---|
| ファイル名 | myuchan_mascot_v3919.apk |
| 置き場所 | ~/workspace/your_files/myuchan_mascot_v3919.apk |
| サイズ | 440,399,180 bytes |
| MD5 | 4434e6fe5759da55632064e930bdf7ab |
| versionCode / versionName | 76 / 3.9.19（aapt2 dump badging で実測） |
| 署名検証 | apksigner verify 通過（恒久鍵 debug.keystore、従来版と同一署名） |

## 素材の一致確認

- APK 内 `res/drawable-nodpi-v4/anim_drag_release.webp`（2,786,788 bytes）を抽出して MD5 を実測：`d68d80828878f756fa81d0099572ad58`。復元版（v3.9.16 版・67フレーム・2,791ms）の基準 MD5 と完全一致。
- res ソース側の同ファイルも同 MD5 で一致。
- APK 内のリリース系エントリはこの1件のみ（バリエーション素材の混入なし）。

## 残工程

- Codex先生の実装レビュー（本版の取り込み分一式）→ 指摘があれば修正 → その後に納品と専用対応待ちの作成（メイン側）。
- 本 QC は progress 90 の記録であり、subtask 932 の done 化はレビュー・納品の完了後に行う。
