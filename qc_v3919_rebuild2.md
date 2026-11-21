# QC: v3.9.19 再ビルド2（subtask 943）

- 実施: 2026-11-22（はなちゃん）
- 結果: ビルド成功・検証項目すべて通過。納品はしていない（Codex先生の再レビューを通してから納品する手順）

## 取り込み確認（ビルド前）

- HEAD は `3431694`（subtask 942：Codex先生レビュー指摘 P1-1・P1-2・P2・931改善の修正、MascotService.kt のみ）で、作業ツリーに未コミットの tracked 変更なしを確認。
- 942 の識別子（judgeReleaseEnd／recoverReleaseWithoutPlayback／ensureReleaseNotStuck）が MascotService.kt のソース内にあることを grep で確認してからビルドした。

## ビルド

- build-manual.sh で BUILD OK (v3.9.19)。versionCode 76／versionName 3.9.19 のまま据え置き（バージョンは上げていない）。
- kotlinc の警告は既存の addAction 非推奨のみ。新規警告なし。

## 成果物実測

| 項目 | 値 |
|---|---|
| ファイル名 | myuchan_mascot_v3919.apk |
| 置き場所 | ~/workspace/your_files/myuchan_mascot_v3919.apk |
| サイズ | 440,403,276 bytes（前回再ビルド 440,399,180 bytes から +4,096＝942 のコード差分を反映） |
| MD5 | e27af44a72c022a16f79b2266888a3fa（前回 2d2be1f7f1d6e69bf9c0a91b05069f58 から変化） |
| versionCode / versionName | 76 / 3.9.19（aapt2 dump badging で実測） |
| 署名検証 | apksigner verify 通過（恒久鍵、Signer SHA-256 152ff838d5f3548f74e6ce42e793a012bee715db9fc3a20af198b0547c5eaffc、従来版と同一） |

## 素材の一致確認

- APK 内 `res/drawable-nodpi-v4/anim_drag_release.webp`（2,786,788 bytes）を抽出して実測：MD5 `d68d80828878f756fa81d0099572ad58` で復元版（v3.9.16 版）の基準値と完全一致。ANMF 自前解析でも 67フレーム・総尺 2,791ms を確認。

## 942 の混入確認

- DEX（classes.dex）内に 942 の識別文字列をすべて確認：`judgeReleaseEnd`／`recoverReleaseWithoutPlayback`／`ensureReleaseNotStuck`／`static fallback (case2)`／`decode failed (case2)`／`static fallback (cached)`。

## 残工程

- Codex先生へ再レビュー依頼（942 の修正が指摘3ケース：デコード失敗／静止画だけ成功／IME避難中に反転、で RELEASE を抜けて状態プールへ戻るかを含む）→ 合格したら納品と専用対応待ちの作成（メイン側）。
- 本再ビルドは progress 90 で止め、done 化・納品・添付はしていない。
