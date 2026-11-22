# v3.9.23 ビルド記録（subtask 1192、2026-11-23）

## 目的
v3.9.22 のグロー視認性強化（alpha 110〜160・半径 6dp）でも、実機スクショ（暗めの茶色背景・未読の紫）で本人が「まだまだグローが弱く見える」「そもそもなんのグローかもわからん」と判定。全種別を、色がはっきり判別できる水準まで思い切って強くする。

## 変更内容（グロー描画とバージョンのみ。他仕様は無変更）
対象ファイル: `MascotService.kt`（renderGlow）、`MascotGlowLayout.kt`（buildEffect）、`build-manual.sh`（バージョン）。

### 色（全種別を鮮やかな原色寄りへ）
| 種別 | v3.9.22 | v3.9.23 |
|---|---|---|
| ブラウザ作業中（青） | 6FA8E8 | 2979FF |
| 作業中（赤） | E57373 | F44336 |
| 承認待ち（オレンジ） | F0A35E | FF6D00 |
| 対応待ち（黄） | F2C94C | FFC400 |
| ブラウザ完了（水色） | 93DCEC | 00BCD4 |
| 未読（紫） | AB47BC | AA00FF |

### alpha
- 通常種別（明滅 wave）: 110〜160 → **205〜255**（下限でも色判別できる濃さ、ピークは不透明）
- ブラウザ完了: ピーク 160 → **255**（`255 * phase`、両端0の補間は維持）

### ぼかし半径
- 6dp → **12dp**（キャラ周囲に出る色の面積を拡大）

### 描画密度（MascotGlowLayout）
- ハローを SRC_OVER で **3回重ね**（従来1回）。実効 alpha は 1-(1-a)^3（a=0.5 で 0.875、a=0.3 でも 0.657）。
- 本体は最後に SRC_OVER で上に描くため、キャラの輪郭自体は潰れない。

## バージョン
- versionCode 79 → **80**、versionName 3.9.22 → **3.9.23**（build-manual.sh の aapt2 link 引数と出力ファイル名）

## ビルド証跡
- `bash build-manual.sh` → **BUILD OK (v3.9.23)**（警告は従来からの Notification.Builder 非推奨警告のみ）
- aapt2 dump badging: `versionCode='80' versionName='3.9.23'` を確認
- apksigner verify: 合格（恒久キーストア debug.keystore で署名）

## 成果物
- [myuchan_mascot_v3923.apk](sandbox://workspace/your_files/myuchan_mascot_v3923.apk)
- サイズ: 440,427,851 bytes
- MD5: `27d8b10344f3e6f65cdb0b9a0d88503a`

## コミット
- ローカル `81573f9`（親 538e4f5、3ファイル、+47/-18）。push は親の指示待ち（Codex先生レビュー用）。
- 本記録ファイルは別コミットで追加。

## 未実施
- 実機確認（本人の目での色判別）は納品後の item 16 系対応待ちで実施予定。本ビルド時点では未納品。
