# QC: v3.9.21 ビルド（subtask 980）

- 実施: 2026-11-22（はなちゃん）
- 結果: ビルド成功・検証項目すべて通過。納品はしていない（Codex先生の再レビューを通してから納品する手順）

## 取り込み確認（ビルド前）

- ビルド対象は HEAD d8cc439（subtask 977：v3.9.20レビュー指摘の修正＝954のP2×2）。作業ツリーに追跡対象ファイルの変更はなし（未追跡の作業ファイルのみ）。
- 合流内容は 977 のみ。953（紫グローの濃さ引き上げ）・954（吹き出しの寄せ＋尾の中心合わせ）は v3.9.20 で合流済み。
- 977 の識別子 `tailTipXPx` がソース内（MascotService.kt・BubbleOutlineDrawable.kt）にあることを grep で確認してからビルドした。

## ビルド

- build-manual.sh で BUILD OK (v3.9.21)。versionCode 78／versionName 3.9.21 へ更新（v3.9.20 の 77／3.9.20 から）。
- kotlinc の警告は既存の addAction 非推奨のみ。新規警告なし。

## 成果物実測

| 項目 | 値 |
|---|---|
| ファイル名 | myuchan_mascot_v3921.apk |
| 置き場所 | ~/workspace/your_files/myuchan_mascot_v3921.apk |
| サイズ | 440,403,277 bytes（v3.9.20 と同サイズ） |
| MD5 | 882dab91fc8aa086254c2b3f5787c676 |
| versionCode / versionName | 78 / 3.9.21（aapt2 dump badging で実測） |
| 署名検証 | apksigner verify 通過（恒久鍵、Signer SHA-256 152ff838d5f3548f74e6ce42e793a012bee715db9fc3a20af198b0547c5eaffc、従来版と同一） |

## 素材の一致確認

- APK 内 `res/drawable-nodpi-v4/anim_drag_release.webp`（2,786,788 bytes）を抽出して実測：MD5 `d68d80828878f756fa81d0099572ad58` で復元版（v3.9.16 版）と完全一致。ANMF 自前解析でも 67フレーム・総尺 2,791ms を確認。

## 977 の混入確認

- DEX（classes.dex）内に 977 の識別子 `tailTipXPx` を確認。

## 残工程

- Codex先生へ再レビュー依頼（977 の修正を含む）→ 合格したら納品と item 194 の確認項目の v3.9.21 用更新（メイン側）。
- 本ビルドは progress 90 で止め、done 化・納品・添付はしていない。GitHub への push はしていない（メインが push-snapshot で行う）。
