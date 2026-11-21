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

## 再検証（るぅちゃん、2026-11-22 02:10頃。並行で走っていた同 subtask の二重起動のため、既存 APK を自分で再実測）

- apksigner verify：OK（JAVA_HOME＝toolchain/jdk-17.0.21+9 を指定して実行）。
- MD5 `4434e6fe5759da55632064e930bdf7ab`、サイズ 440,399,180 bytes、aapt2 dump badging で versionCode 76／versionName 3.9.19 を実測。コミット 5aa0e4c の記録値と一致。
- APK 内 `anim_drag_release.webp` を抽出して ANMF を自前解析：67フレーム・総尺 2,791ms（41ms×23＋42ms×44）、MD5 `d68d80828878f756fa81d0099572ad58` で v3.9.16 控えとバイト一致。
- dex 内に `ArrivalRelease`／`ReleasePlay`／`deferredReleaseEnded` の文字列あり（subtask 931 の修正が DEX に含まれている）。
- APK 内のリリース系エントリは `anim_drag_release.webp` 1件のみ。subtask 935 の2種（耳ピク＋瞬き／右前足を上げて振る）は未混入（`release_ear`／`release_paw`／`variant`／`remake` に当たるエントリなし）。arrival_remake 4種もなし。
- 注意：本版にはタスク文の2件（930・931）に加え、subtask 928（吹き出しの尾）と subtask 936（グロー修正）も含まれている。build-manual.sh の v3.9.19 定義と HEAD の構成がそうなっていたためで、るぅちゃんが追加したものではない。レビュー対象にはこの4件一式を含めること。
- ボード側の扱い：並行ワーカーが subtask 932 を done・100% にしていたが、本 QC の「done 化はレビュー・納品の完了後」という記録と、るぅちゃんへの指示（90%で止める）に合わせて、done を外して progress 90%・end_at なしへ戻した。対応待ち案件の作成はレビュー後の別ステップ。

## 再ビルド（subtask 940、はなちゃん、2026-11-22 02:25 JST）

subtask 939（コミット 9931fc7、リリース再生の世代照合）を合流した状態で v3.9.19 を再ビルドした。バージョンは上げていない（versionCode 76／versionName 3.9.19 のまま）。

- 取り込み確認：`git merge-base --is-ancestor 9931fc7 HEAD` で確認（9931fc7 は HEAD そのもの）。
- ビルド：build-manual.sh で BUILD OK (v3.9.19)。警告は既存の addAction 非推奨のみ。

| 項目 | 値 |
|---|---|
| ファイル名 | myuchan_mascot_v3919.apk |
| 置き場所 | ~/workspace/your_files/myuchan_mascot_v3919.apk |
| サイズ | 440,399,180 bytes（前回ビルドと同サイズ） |
| MD5 | 2d2be1f7f1d6e69bf9c0a91b05069f58（前回 4434e6fe5759da55632064e930bdf7ab から変化＝939 のコード差分を反映） |
| versionCode / versionName | 76 / 3.9.19（aapt2 dump badging で実測） |
| 署名検証 | apksigner verify 通過（恒久鍵、Signer SHA-256 152ff838d5f3548f74e6ce42e793a012bee715db9fc3a20af198b0547c5eaffc、従来版と同一） |

- 素材の一致確認：APK 内 `res/drawable-nodpi-v4/anim_drag_release.webp`（2,786,788 bytes）の MD5 は `d68d80828878f756fa81d0099572ad58` で、復元版の基準値と完全一致。APK 内のリリース系エントリはこの1件のみ。
- 939 の混入確認：DEX 内に 939 の識別文字列（`end discarded`／`end accepted`／`case2 async decode`／`staleStop`／`skip deferred crossfade: stale gen`）をすべて確認。
- 残工程：Codex先生の実装レビュー（928・930・931・936・939 一式）→ 指摘があれば修正 → 納品と専用対応待ちの作成（メイン側）。本再ビルドは progress 90 で止め、done 化・納品・添付はしていない。
