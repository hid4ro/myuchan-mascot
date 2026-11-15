# 白残り除去 QC記録（v3.4素材編・正規素材のみ）

実施日：2026-11-15
対象：正規素材 `~/workspace/mascot-apk/animation_assets/mascot_*_transparent.webp` のうち11本。
アプリ側コピー（`app/src/main/res/drawable-nodpi/anim_*.webp`）には一切触れていない（作業後にMD5照合し、全11組が作業前の正規素材＝現行アプリ側コピーと一致＝アプリ側無変更を確認）。APKビルドは行っていない。
バックアップ：`~/workspace/mascot-apk/v34_work/backup/`（対象11本の作業前ファイル）。

## 検出器の最終基準（重要）

当初基準（純白コア＋囲まれ率のみ）では、キャラ本体の白い頭部毛（cy≈180〜330に常在する数百pxの白成分）まで全素材で誤検出されたため、目視確認と原検査結果との突き合わせで次の基準に確定した：

- 純白コア：R・G・B 各成分 ≥246 かつ alpha > 128 の連結成分
- 成分サイズ ≥ 10px
- 囲まれ率（成分の周囲リングピクセルのうち不透明な割合）> 0.55
- 成分のバウンディングボックス下端 y1 > 460（下半身・尻尾ゾーン。頭部の毛は cy≤330 で十分な安全マージンがある）

この基準で原検査の数値（11本のヒットフレーム数・最大面積）をほぼ完全に再現した（work_think 6F/674px、work_check 4F/434px、work_main 3F/52px、trivia 8F/975px、browser 4F/481px、battery 2F/20px、eartilt 4F、yawn 4F、normal3 16F が完全一致。tailtap は 50F（原検査49F、+1は出現端のフレーム）、departure は 2F（原検査1F、同一箇所が2成分に割れたフレームを正しく捕捉）、normal3 の最大面積は 993px（原検査648px と差異。該当成分は首元ポケットの白残りで、下記の通り目視で白残りと確定）。

目視で確定した白残りの形態は2種：
1. 尻尾の輪の内側の涙型（tailtap フレーム91等、全対象に共通）
2. normal3 の「首元〜尻尾の付け根のポケット」を埋める平らな白い楔（フレーム66/84/103/135/154/172）。中立ポーズ（フレーム0）では同箇所が透明であること、質感が無く平坦であることから白残りと確定した。

なお、ピクセル統計（平均RGB・標準偏差・完全白率）や測地深度では白残りとキャラの白毛を分離できなかったため、判定は上記の位置＋囲まれ率＋目視に依拠した。

## 除去方法

- 検出成分の alpha を 0 にし、縁は近傍の「ほぼ純白で不透明な fringe」（min(R,G,B)≥240・alpha≥200）へ最大2ステップだけ拡張してから、外側1pxの白っぽいピクセル（min(R,G,B)≥235）のみ alpha×0.4 のフェザーをかけた。RGB は一切変更していない（再エンコードに伴う圧縮ノイズを除く）。
- 再エンコード条件：780×779、フレーム数・順序・各フレーム表示時間を完全維持、WebP q80。表示時間は ANMF チャンクから直接パースして指定した（PIL の info は最終フレームの duration を 0 と誤報するため使用禁止）。
- tailtap の3フレーム（21/79/217）は、再エンコード後の量子化でのみ検出可能になる fringe 残り（15〜37px）が発生したため、バックアップから再実行し、該当箇所の bbox（3px拡張）内の白っぽいピクセル（min(R,G,B)≥225）を追加でクリアした（`v34_work/extra_regions.json`）。

## 結果（素材ごと）

| 正規素材 | 対応するアプリ側名 | ヒットF（前） | 最大白残り（前） | 変更F | 最大クリアpx/フレーム | 総クリアpx | ヒットF（後） |
|---|---|---:|---:|---:|---:|---:|---:|
| mascot_idle_tailtap_transparent.webp | anim_idle_tailtap | 50 | 447 | 53（+3は追加クリア分） | 541 | 13,395 | 0 |
| mascot_idle_eartilt_transparent.webp | anim_idle_eartilt | 4 | 161 | 4 | 264 | 592 | 0 |
| mascot_idle_yawn_transparent.webp | anim_idle_yawn | 4 | 91 | 4 | 141 | 382 | 0 |
| mascot_working_think_transparent.webp | anim_work_think | 6 | 674 | 6 | 751 | 3,457 | 0 |
| mascot_working_check_transparent.webp | anim_work_check | 4 | 434 | 4 | 506 | 1,414 | 0 |
| mascot_working_transparent.webp | anim_work_main | 3 | 52 | 3 | 91 | 241 | 0 |
| mascot_normal3_transparent.webp | anim_msg_normal3 | 16 | 993 | 16 | 1,890（楔＋涙型の合計） | 11,939 | 0 |
| mascot_trivia_transparent.webp | anim_cat_trivia | 8 | 975 | 8 | 1,072 | 4,646 | 0 |
| mascot_browser_transparent.webp | anim_cat_browser | 4 | 481 | 4 | 543 | 1,396 | 0 |
| mascot_battery_transparent.webp | anim_cat_battery | 2 | 20 | 2 | 45 | 85 | 0 |
| mascot_departure_transparent.webp | anim_cat_departure | 2 | 28 | 2 | 47 | 93 | 0 |

## 検証結果

1. **検出器の再実行（全27本）**：対象11本は全てヒット0件。対象外16本も全て0件（下記の sniff の例外を除く）。
2. **フレーム数・総尺**：全27本でフレーム数一致、ANMF の各フレーム duration が変更前と完全一致（238F×83ms=19,754ms、idle_main のみ 198F×100ms=19,800ms）。ピンポン構造は不変（フレーム順序・内容に手を入れていない）。
3. **無変更の保証**：対象外16本は MD5 が変更前と一致。対象11本についても、白残り近傍（bbox＋6px）以外の領域では alpha がビット完全一致で無変更（tailtap f65 / normal3 f103 / trivia f19 / tailtap f0 で実測、alpha 変化ピクセル数0）。alpha が増加したピクセルも無し。RGB の遠方領域の差は再エンコード（q80）に伴う圧縮ノイズのみ（平均絶対差 約1.0〜1.5階調）。
4. **目視QC**：最大面積フレームの前後コンタクトシートを作成し確認した。
   - tailtap フレーム65（447px）：涙型が消え、尻尾の毛は無傷。`v34_work/sheet_tailtap.png`
   - trivia フレーム19（975px）：白い塊が消え、周囲の毛は無傷。`v34_work/sheet_trivia.png`
   - work_think フレーム18（674px）：同上。`v34_work/sheet_work_think.png`
   - normal3 フレーム103（楔917px＋涙型526px）：両方消え、中立ポーズと同じ見え方になった。尻尾の白い毛先も無傷。`v34_work/sheet_normal3.png`
   - normal3 の輪の内側の縁に、検出基準未満の薄い白い縁取りが残る箇所があるが、毛の内側のハイライトと一体で自然に見える範囲（検出器でもヒット0）。

## 残課題・申し送り

- **sniff（対象外）の境界ケース**：`mascot_idle_sniff_transparent.webp` のフレーム69/169に、検出器が2件だけ反応する（24px/14px、bbox=[212,450,217,461]）。拡大目視では、くんくんポーズで下がった頭部の髪の隙間に見える顔のハイライトであり、白残りではないと判断した。対象11本の範囲外のため未変更。基準の y1>460 を1px だけ超えたための境界ヒットであり、実害はないと考えるが、最終判断は親エージェント・本人に委ねる。
- 本作業は正規素材のみ。アプリ側への反映（コピー差し替え＋ビルド）は v3.3 ビルド完了後に、親エージェント側の手順で行うこと。

## 作業ファイル

- 検出器：`v34_work/detect.py`／除去：`v34_work/fix.py`／追加クリア領域：`v34_work/extra_regions.json`
- 検出結果：`v34_work/detect_before.json`／`v34_work/detect_after.json`（探索段階の基準なし実行結果は `v34_work/detect_exploratory.json`）
- 除去統計：`v34_work/fix_stats.json`／変更前MD5：`v34_work/md5_before.txt`
