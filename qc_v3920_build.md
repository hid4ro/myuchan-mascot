# QC: v3.9.20 ビルド（subtask 961）

- 実施: 2026-11-22（はなちゃん）
- 結果: ビルド成功・検証項目すべて通過。納品はしていない（Codex先生の実装レビューを通してから納品する手順）

## 取り込み確認（ビルド前）

- ビルド対象は 0273955（subtask 954：吹き出しの寄せ＋尾の中心合わせ）＋ f0d589b（subtask 953：紫グローの濃さ引き上げ）を含むツリー。HEAD は a377bbd（952 の QC 記録のみでコード差分なし）。
- 953／954 の識別子がソース内にあることを grep で確認してからビルドした。
  - 953: MascotService.kt の renderGlow で未読（EFFECT_UNREAD）の alpha が `(95 + 55 * wave)` ＝ 95〜150 の帯（承認と同じ帯）になっていること。
  - 954: `tailAnchorCenterX`（キャンバス中心アンカー）と、それに基づく吹き出しの中心合わせ配置が入っていること。

## ビルド

- build-manual.sh で BUILD OK (v3.9.20)。versionCode 77／versionName 3.9.20 へ更新（v3.9.19 の 76／3.9.19 から）。
- kotlinc の警告は既存の addAction 非推奨のみ。新規警告なし。

## 成果物実測

| 項目 | 値 |
|---|---|
| ファイル名 | myuchan_mascot_v3920.apk |
| 置き場所 | ~/workspace/your_files/myuchan_mascot_v3920.apk |
| サイズ | 440,403,277 bytes（v3.9.19 の 440,403,276 bytes から +1 byte） |
| MD5 | db9e34149b31e28c0781d899edf4935e |
| versionCode / versionName | 77 / 3.9.20（aapt2 dump badging で実測） |
| 署名検証 | apksigner verify 通過（恒久鍵、Signer SHA-256 152ff838d5f3548f74e6ce42e793a012bee715db9fc3a20af198b0547c5eaffc、従来版と同一） |

## 素材の一致確認

- APK 内 `res/drawable-nodpi-v4/anim_drag_release.webp`（2,786,788 bytes）を抽出して実測：MD5 `d68d80828878f756fa81d0099572ad58` で復元版（v3.9.16 版）の基準値および控え `animation_assets/release_v3917/anim_drag_release_v3916_backup.webp` と完全一致。ANMF 自前解析でも 67フレーム・総尺 2,791ms を確認。

## 953／954 の混入確認

- DEX（classes.dex）内に 954 の識別子 `tailAnchorCenterX` を確認。953 は数値定数（alpha 帯と半径）の変更のため DEX の文字列では確認できないが、上記のソース確認と、953 の QC（qc_glow_unread_953.md）の検証記録で担保する。

## 残工程

- Codex先生へ実装レビュー依頼（953 のグロー濃さ引き上げと 954 の吹き出し再配置を含む）→ 合格したら納品と item 194 の確認項目の v3.9.20 用更新（メイン側）。
- 本ビルドは progress 90 で止め、done 化・納品・添付はしていない。GitHub への push はしていない（メインが push-snapshot で行う）。
