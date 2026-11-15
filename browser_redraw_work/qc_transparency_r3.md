# QCレポート: ブラウザ操作メイン引き直し r3 透過化

- 実施日: 2026-11-15
- 入力: `animation_assets/muse_gen/browser_main_redraw_r3.mp4`（960×960・24fps・240f・10秒）
- 出力: [mascot_browser_redraw_transparent.webp](sandbox://workspace/mascot-apk/animation_assets/mascot_browser_redraw_transparent.webp)
  - 9,225,376 bytes / MD5 `30f19ea7b103ca0b2381f592f09b8435`
  - 780×779・RGBA・238フレーム・全フレーム 83ms（ANMFチャンク実測）・ピンポンループ
  - frame0 不透明bbox [184, 22, 616, 698]（正規基準 [184, 22, 616, 699] と高さ1px差のみ）
  - 副産物: ダーク背景プレビュー `~/workspace/your_files/mascot_browser_redraw_transparent_darkbg.webp`（パイプライン標準出力）
  - 中間生成物: `animation_assets/frames_browser_redraw_r3/`（raw/rgba/final/final_feathered 各120）
  - 実行スクリプト: `animation_assets/run_browser_redraw_r3.sh`、ログ `browser_redraw_r3_transparency.log`
  - unify内蔵QC: `frames_browser_redraw_r3/qc_mascot_browser_redraw_transparent.json`
  - 本QCのスクリプト: `browser_redraw_work/qc_transparency_r3.py` / `qc_transparency_r3_followup.py`

## パイプライン（既存バッチGと同一仕様）

1. 抽出: ffmpeg `select='not(mod(n,2))'` で 240f → 120f（12fps相当）
2. 背景除去: `rembg_generic.py`（u2net + alpha matting fg=240 / bg=10 / erode=10）。全120フレーム成功、opaque_ratio 0.197〜0.214で安定
3. 整形: `assemble_variants.py`（union bbox + margin 8 でクロップ、白ブロブ除去は発動0件）→ `feather_stage2b.py`（premultiplied Gaussian sigma=1.0 のエッジフェザー）
   - ※ assemble内蔵featherの PIL mode エラーは既存バッチでも発生する既知のもので、feather_stage2b が代替処理するため影響なし
4. 統一化: `unify_variants.py`（780×779共有キャンバスへ frame0 bbox 原点を正規基準に一致、scale=0.998108、ピンポン 120+118=238フレーム、q80/method=4、83ms）

正規素材27本には一切触れていない（同時刻に更新された `mascot_visit_r5_transparent.webp` は並行実行中のバッチGの出力であり、本作業の書き込みではない）。アプリ本体・APKにも未接触。

## QC結果

### 色調（最重要項目）: 合格
| 指標 | 本素材（透過後 f0） | r3原動画のキャラ平均 | 備考 |
|---|---|---|---|
| 不透明部 RGB平均 | (177.5, 158.8, 189.8) | (176.9, 158.7, 191.8) | 距離 約2.1（透過化での色ズレほぼなし） |
| 平均彩度 | 0.194（f60: 0.208 / f119: 0.194 / f180: 0.204） | 0.200 | 原画 0.186 と同水準の低彩度を維持 |
| 中間フレーム RGB平均 | (176.4, 158.9, 190.2) | — | 全編で色調ドリフトなし |

- 没になった旧take2（平均彩度0.395・原画距離41.0）のような紫寄り・高彩度化はなし。淡い銀ラベンダーの色調が透過後も保たれている。
- 目視（ダーク背景シート `qc_transparency_r3_sheet.png`）: 全サンプルフレームで色味は原画寄りの淡い銀ラベンダー。白ハロ・色かぶりなし。

### 縁・背景残り: 合格
- エッジバンド（10<alpha<250）の近白ピクセル率: 全フレーム最大 2.54%（キャラ自身の白い毛色・ハイライト由来の範囲。背景は純白 (254.5, 254.6, 254.6) のため、残りがあれば全面に出るはずだが検出はこの水準に留まる）
- 分離したアルファ成分: 最大でも 18〜25px の成分が数フレームにあるのみ。全て同一位置（x≈543–552, y≈224–227、右頬横）で、平均RGB (195, 180, 203) のキャラ色・最大alpha 21（約8%不透明）の淡い毛束の先端。背景残りではない。目視では視認不能な水準
- 目視（頭部ズーム `qc_transparency_r3_headzoom.png` / エッジバンド重畳 `qc_transparency_r3_edgeband_f0.png`）: 耳・髪・尾・足先まで輪郭に沿った均一なフェザーのみ。白フリンジ帯・背景の斑点・内側の抜けはなし

### ピンポン構造・開始/終了一致: 合格
- 構成は正規素材と同一スクリプトの `unified + unified[-2:0:-1]`（238フレーム、ANMF実測で全フレーム83ms）
- デコード後 MAD: f237 vs f1 = 3.14、f237 vs f0 = 6.02（ループ継ぎ目は通常の1ステップ分と同程度）、折り返し f119 vs f120 = 0.60
- マスター（エンコード前）段階の f0 vs f119 MAD = 2.146 で、原動画自体の開始/終了一致（r3 QC: 差1.07）を引き継いでいる
- frame0 と frame237 の不透明部RGB平均・不透明ピクセル数（161,676 vs 161,660）がほぼ一致

### フレーム欠落: なし
- 全238フレームをデコードし、連続ステップMADを全数計測: 中央値 7.57 / 最大 15.45（最大でも中央値の約2.0倍。エンコード前マスターでも最大/中央値 ≒ 2.0 で同傾向＝原動画のジェスチャの山であり、欠落による段差ではない）
- 完全重複ステップ（MAD < 0.01）は 0 件。コマ落ち・重複・順序異常なし

### 配置・マージン
- 全フレーム通しての最小マージン LTRB = [157, 10, 60, 19]。上マージン10pxが最小だが、クリッピング（0到達）はなし

## 判定
**合格。** 色調ロックは透過後も維持され（原動画比 距離約2.1・彩度0.194）、白フリンジ・背景残り・フレーム欠落・ピンポン不整合はいずれも検出されなかった。正規素材と同一仕様（780×779 / 238f / 83ms / q80）で、v3.5 のブラウザプールへそのまま組み込める状態。

注記点（いずれも軽微）:
1. 右頬横に alpha≤21 の淡い毛束成分（最大25px）が数フレームに存在。キャラ色であり背景残りではないため除去していない（削ると毛束の先端を欠く可能性がある）。
2. 上マージン最小10px（耳先が最も高いフレーム）。正規素材の多くは18〜22pxで、本素材はやや上寄り。クリッピングはしていない。
