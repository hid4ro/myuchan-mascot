# 透過化バッチ第2弾 QCレポート（v3.5準備・新規採用13本）

作成：2026-11-15。対象は本人が採用確定した新規アニメーション13本。アプリ本体・APK・既存正規素材27本には一切触れていない。

## 変換方式（バッチA〜Dと同一）

元MP4（全て960×960・24fps・240f・10秒）→ ffmpegで1フレームおき抽出（元f1,3,5,…＝120マスター）→ rembg（u2net＋alpha matting fg240/bg10/erode10）→ assemble（union-bbox切り出し＋白ブロブ除去）→ feather（premultiplied Gaussian σ1.0、scipy版）→ unify（780×779キャンバス、frame0を正規基準 (184,22)-(616,699) に配置、ピンポン238f、q80/method4、83ms/frame）。

例外は browser_wait_r2 のみ末尾カット仕様（後述）。フレーム間隔・総尺はファイル実測でも確認済み（ANMFチャンク解析：全フレーム83ms、正規素材 mascot_cheer と完全同一形式）。

## 結果一覧

| # | 出力ファイル | 元素材 | マスター | フレーム数 | 総尺 | サイズ | frame0 bbox | 不透明率 min–max | 白ブロブ除去 | 判定 |
|---|---|---|---|---|---|---|---|---|---|---|
| 1 | mascot_idle_yawn_r4_transparent.webp | yawn_r4.mp4 | 120 | 238 | 19,754ms | 9,001,586 B | (184,22,616,699) | 0.304–0.307 | 1件 | OK |
| 2 | mascot_working_scan_transparent.webp | workvar_scan.mp4（v1） | 120 | 238 | 19,754ms | 8,848,004 B | (184,22,616,700) | 0.294–0.306 | 2件 | OK |
| 3 | mascot_working_tap_transparent.webp | workvar_tap.mp4 | 120 | 238 | 19,754ms | 9,065,098 B | (184,22,616,697) | 0.303–0.320 | 1件 | OK |
| 4 | mascot_working_focus_transparent.webp | workvar_focus.mp4（v1） | 120 | 238 | 19,754ms | 8,491,960 B | (184,41,617,717) | 0.287–0.319 | 0件 | OK（配置補正版。下記注記1） |
| 5 | mascot_working_patapata_transparent.webp | workvar_patapata.mp4 | 120 | 238 | 19,754ms | 8,713,870 B | (184,22,617,697) | 0.282–0.321 | 3件 | OK |
| 6 | mascot_visit_r4_transparent.webp | visit_r4.mp4 | 120 | 238 | 19,754ms | 9,645,076 B | (184,22,617,698) | 0.301–0.336 | 0件 | OK |
| 7 | mascot_visit_r5_transparent.webp | visit_r5.mp4 | 120 | 238 | 19,754ms | 8,967,544 B | (184,22,616,697) | 0.302–0.338 | 0件 | OK |
| 8 | mascot_working_tailgaze_transparent.webp | workvar_tailgaze_r3.mp4 | 120 | 238 | 19,754ms | 8,321,910 B | (184,22,616,698) | 0.283–0.321 | 0件 | OK |
| 9 | mascot_browser_wait_transparent.webp | browser_wait.mp4（v1） | 120 | 238 | 19,754ms | 9,201,414 B | (184,22,616,698) | 0.301–0.331 | 0件 | OK |
| 10 | mascot_browser_tap_transparent.webp | browser_tap.mp4 | 120 | 238 | 19,754ms | 9,409,520 B | (184,22,616,698) | 0.301–0.330 | 3件 | OK |
| 11 | mascot_browser_wait_r2_transparent.webp | browser_wait_r2.mp4（take1、末尾カット） | 118 | 234 | 19,422ms | 9,211,480 B | (184,22,617,698) | 0.300–0.323 | 1件 | OK（下記注記2） |
| 12 | mascot_browser_scroll_transparent.webp | browser_scroll.mp4（take1） | 120 | 238 | 19,754ms | 9,308,166 B | (184,22,617,697) | 0.293–0.326 | 3件 | OK |
| 13 | mascot_working_typing_redraw_transparent.webp | workvar_typing_redraw.mp4 | 120 | 238 | 19,754ms | 8,769,208 B | (184,22,614,693) | 0.298–0.331 | 0件 | OK（下記注記3） |

全数値：出力WebPを新規デコードして実測（`~/workspace/mascot-apk/qc_transparency_batch2.json`、検証スクリプト `qc_transparency_batch2.py`）。全13本で「全フレームデコード可能・四隅完全透過・背景漏れフレームなし（不透明率が全フレーム0.28–0.34に収まる）・空フレームなし」を確認。ピンポン対称ペア（同一マスター由来の往路/復路フレーム）の平均絶対差は0.0–6.2で、コーデック由来の量子化ノイズ範囲内（構造の一致を確認）。frame0の不透明部RGB平均は全本とも約(177,158,190)で正規素材と一致。

## 命名について（衝突回避）

以下の3本は自然な名前が既存正規素材と衝突するため、上書きせず別名で出力した（v3.5組み込み時に差し替え判断が必要）。

- あくびr4 → `mascot_idle_yawn_r4_transparent.webp`（既存 `mascot_idle_yawn_transparent.webp` は無変更）
- 訪問r4/r5 → `mascot_visit_r4_transparent.webp` / `mascot_visit_r5_transparent.webp`（既存 `mascot_visit_transparent.webp` は無変更。2本ローテーション用）
- タイピング引き直し → `mascot_working_typing_redraw_transparent.webp`（既存タイピング `mascot_working_transparent.webp` は無変更。後継候補）

## 注記1：focus v1 の配置補正（重要）

focus v1 は動きが大きく、全フレームunionが frame0 より「上41px（耳が跳ね上がる）・左122px（しっぽ〜体が左へ振れる）」まで広がる（いずれもキャラ本体のピクセルであることを実測確認。frame27上端ストリップ2,174px／frame57左ストリップ14,152px、色味も毛色と一致）。従来方式の「frame0アンカー＋はみ出し時は全体縮小」だと scale 0.537 になり、他素材の約半分の大きさで表示されてしまう。

そのため focus のみ unify のフィット方針を変更し、**scale は正規どおり1.000のまま、union全体がキャンバスに収まるよう配置を下19pxへずらした版**を本命として出力した（frame0 bbox (184,41,617,717)、最小マージン 上0／左62／右124／下54。最上フレームの耳先がキャンバス上端に接するが欠けはない）。
従来方式どおりの縮小版も比較用に残してある：`mascot_working_focus_faithful_small_transparent.webp`（scale 0.537）。どちらを採るかは組み込み時に判断されたい。

## 注記2：browser_wait_r2 の末尾カット

指示どおり、フェードアウトして暗転する末尾4フレーム（元f237–240）を除外し、元f1–236の内容だけで構成した。抽出は `select='not(mod(n,2))*lt(n,236)'` で118マスター→ピンポン234フレーム（総尺19,422ms、正規より332ms短い）。末尾フレームの不透明部RGB平均 (176.8,158.8,189.5) が frame0 (176.8,158.7,189.4) と一致し、暗転が混入していないことを実測確認。118フレーム版の assemble/feather/unify は `batch_i_work/*_118.py`（アサート値のみ変更、他は同一）。対象外の take2（browser_wait_r2_take2.mp4）は未処理。

## 注記3：typing_redraw の左端マージン0

typing_redraw は最小マージンが左0（中盤のいずれかのフレームでキャラの一部がキャンバス左端に接する）。scale 0.9946 の標準フィット結果であり、端に接する程度で大きな欠けではない見込みだが、実機で左端の見切れが気になる場合は focus と同様の union-fit 配置補正が適用できる。

## 作業経過上の出来事

- 変換中にサービス再起動が2回発生し、バッチプロセスが中断した。いずれも段階ごとの再開（抽出・rembgは既存フレームをスキップ）で回復し、欠損・重複なく全13本が完走した。最終的な完走ログは batch_f.log / batch_f2.log / batch_g.log / batch_h.log / batch_rest.log。
- ダーク背景プレビュー（従来慣行どおり）は `~/workspace/your_files/<出力名>_darkbg.webp` に各本分を生成済み（focus縮小版のプレビューは `mascot_working_focus_faithful_small_darkbg.webp`）。
- 作業フォルダは従来慣行どおり `animation_assets/frames_<名前>/`（raw/rgba/final/final_feathered と qc_*.json を保持）。
