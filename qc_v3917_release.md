# QC記録: v3.9.17 リリースモーション復元＋到着プール廃止（subtask 922）

実施: るぅちゃん（2026-11-22）。対象: MascotService.kt＋res 素材。
APKビルドは本サブタスクの範囲外（別サブタスクで実施）。

## 背景（本人の意図）

- 本人の言う「着地モーション」は到着プールではなく anim_drag_release
  （手を離した瞬間に1回だけ再生される素材、中盤に目を見開いた顔が
  入っている）を指していた（2026-11-22 00:26〜00:32 のやり取りで確定）。
- 本人の希望: ①リリース素材を大事に・復元する ②着地後は元の動作へ
  速やかに戻る ③到着プール5本は破棄せず文脈に合うプールへ振り分ける。
- 追加指示（同日）: リリース素材は「逆再生で作って基本フレームが
  最後に来るように」。往路＋復路の往復にはしない（再訂正で確定）。
- 追加指示（同日）: キーボード避難の到着と、避難から元の隅へ戻った
  到着でもリリースモーションを流す。

## 変更1: anim_drag_release の復元＋逆再生化

### 実測（種素材・旧版）

- 種素材 `animation_assets/mascot_drag_release_transparent.webp`:
  125フレーム、duration は 41ms×83＋42ms×42、ANMF総尺 5,208ms。
- 旧・現行版（v3.5.2）: 冒頭58フレームをカットした67フレーム、
  総尺 2,791ms。フレーム単体の速度は等速のままだった（全体が短く
  終わるため体感で「速い」になっていた可能性が高い）。

### 組み立て（animation_assets/release_v3917/build_release_v3917.py）

- 構成: **種素材の全125フレームを逆順に格納しただけ**（順再生の
  区間なし、往復なし、マージ・カット・間引きなし）。
  格納順 = 種の 124, 123, …, 1, 0。
- 総尺: ANMF総尺 5,208ms（種と同一。duration 内訳 41ms×83＋42ms×43）。
- 先頭フレーム = 種の最終フレーム（座り込んだ脱力ポーズ）、
  中盤に目を見開いた顔、最終フレーム = 種のフレーム0（掴まれ吊り姿勢）。
- 「基本フレーム」の解釈: 種素材のフレーム0。なお種フレーム0は
  anim_idle_main のフレーム0 とは同一ではない（実測 MAD 42.4。
  ドラッグ素材は union-fit で既定ポーズが約62px下に配置されるため）。
  離し素材の基本フレームはドラッグ素材側のフレーム0 が正。
- 配置先: `app/app/src/main/res/drawable-nodpi/anim_drag_release.webp`
  （lossless、既存の組み立て方式どおり）。サイズ 22,247,124 bytes。
- 旧版の控え: `animation_assets/release_v3917/anim_drag_release_v3916_backup.webp`。
- 検証値（build_report.json に記録）: 先頭フレームと種124の MAD 2.80、
  最終フレームと種0の MAD 4.09（lossless 再エンコード往復の既知の
  差異範囲内）。コンタクトシート目視でも順序・最終フレームを確認済み。
- コード側: animDurationMs の anim_drag_release を 2,791L → 5,208L。

## 変更2: 到着プール（ARRIVAL_POOL）の再生廃止と残骸整理

- スライド完了後は到着モーションを挟まず、保留したプール切替を
  流して元の状態プールへ復帰する（finishSlideToCorner）。
- 削除したもの: 到着系フィールド一式（arrivalMotionCounter、
  arrivalPlayingRes、arrivalPlayId、arrivalEndHandledFor、
  arrivalDrawableCache、arrivalCacheRes、arrivalDecodeInFlight）、
  関数4本（arrivalMotionName、playArrivalMotion、
  prefetchNextArrivalDrawable、cancelArrivalPlayback）、
  初期化時と onDragStarted の先行デコード呼び出し、
  refreshAnimState の到着保留分岐、onAnimFinished の到着分岐、
  slideToCorner の preserveArrivalMotion 引数と呼び出し側2か所の指定、
  cancelCornerSlide の同引数、定数2件（ARRIVAL_MOTION_PATTERN_COUNT、
  ARRIVAL_MOTION_MIN_TRAVEL_DP は後述の RELEASE_MOTION_MIN_TRAVEL_DP
  へ転用）、POOL_KEY_ARRIVAL と ARRIVAL_POOL。
- グローの VISUAL_BOUNDS は他プールでも使うため、到着5件分だけを
  新名へ改名して残した（変更3参照）。

## 変更3: 旧・到着素材5本のアイドルプールへの振り分け

判断理由: 5本は元々アイドル系素材（earalt／look／sniff／tailsway／paw）
由来の等速版で、フレーム0＝最終フレーム＝デフォポーズの逆再生方式
のため、ループ前提のアイドルプールへ入れても段差が出ない。尺は
約2.1秒と短いため、長尺9本の合間に短いジェスチャが挟まる
ローテーションになる。各素材は由来の長尺版の直後に配置した。

| 旧ファイル名 | 新ファイル名 | 由来 | IDLE_POOL 内の位置 | 尺 |
|---|---|---|---|---|
| anim_arrival_ear | anim_idle_earalt2.webp | earalt（耳ピク） | anim_idle_earalt の直後 | 2,075ms |
| anim_arrival_look | anim_idle_look2.webp | look（見回し） | anim_idle_look の直後 | 2,075ms |
| anim_arrival_sniff | anim_idle_sniff2.webp | sniff（くんくん） | anim_idle_sniff の直後 | 2,075ms |
| anim_arrival_paw | anim_idle_paw2.webp | paw（前足） | anim_idle_paw の直後 | 2,083ms |
| anim_arrival_tail | anim_idle_tailsway2.webp | tailsway（しっぽ揺れ） | anim_idle_tailsway の直後 | 2,083ms |

- res ファイルは内容バイト同一のまま改名（git mv 相当）。
- animDurationMs と VISUAL_BOUNDS の参照も新名へ追随（実測値は不変）。
- IDLE_POOL は 9本 → 14本。

## 変更4: IME避難・復帰の到着でリリースモーションを1回再生（追加仕様）

finishSlideToCorner の到着処理に発火条件を追加した。再生は離し
ワンショットの経路（playReleaseFromStart）をそのまま使うため、
終了後は onAnimFinished の RELEASE 分岐が終了時点の状態プールへ
復帰させる。距離の下限は旧・到着モーションの 24dp を踏襲し、
定数名を RELEASE_MOTION_MIN_TRAVEL_DP へ改めた。判定用の
slideStartX／slideStartY は存続（用途コメントを更新）。

### 発火条件の整理（どの移動の到着でリリースが流れるか）

| 移動の種類 | 到着時の動作 |
|---|---|
| ドラッグ→離す（フリック到着含む） | 離した瞬間にリリース再生済み。到着時は重ねず、保留プール切替を流して状態プールへ復帰 |
| キーボード避難スライドの到着 | リリースを1回再生（IME変種スライドで実移動24dp以上の場合） |
| 避難から元の隅への復帰スライドの到着 | リリースを1回再生（同上） |
| 避難中の追随補正スライドの到着 | IME変種のため、24dp以上動いた場合のみリリース再生（微小な補正では発火しない） |
| ダブルタップ起因のスライドの到着 | **本人未指定**（現実装では再生せず状態プールへ復帰。指示が出たら合わせる） |
| 無移動の内部呼び出し（既に目標の隅） | 発火しない（slideMoved=false） |

- 発火ガード: dragPhase == NONE、ブラウザ完了ワンショット再生中でない、
  オーバーレイ表示中であること。既にリリース再生中の到着では二重発火しない。

## 検証

- kotlinc コンパイル検証（aapt2 compile＋link と kotlinc を検証用
  出力先で実行、従来の検証スクリプト方式）: **VERIFY OK**。
  警告は既存の addAction 非推奨7件のみで、新規警告なし。
  検証用の一時出力はワークスペース内に置き、終了後に削除済み。
- 参照残存チェック: コード・xml から arrival 系の識別子と
  anim_arrival_* 参照が消えていることを grep で確認済み
  （残るのは経緯コメントのみ）。
- ローカルコミットまで実施（push はしない）。

## 残課題

1. **ダブルタップ起因のスライド到着時の扱いが本人未指定**。
   現実装は「再生せず状態プールへ復帰」。本人の指示待ち。
2. SPEC文書（SPEC_v2_and_HANDOVER.md）の到着モーション関連の記述
   （§51・§57・§64・§67・§69 等）は未更新。本サブタスクでは
   コード側コメントで経緯を残すに留めた。文書側の追随は別途。
3. 実機確認で見てほしい点（ビルド後の別サブタスク＋実機確認で）:
   - リリースの見え方: 逆再生構成のため、再生は「座り込んだ脱力
     ポーズ→目を見開く顔→掴まれ吊り姿勢（基本フレーム）」の順で
     流れて基本フレームで終わる。離した直後の見え方が本人の
     イメージと合うか。
   - 尺が 2,791ms → 5,208ms に戻った体感（長すぎないか）。
   - キーボード避難・復帰の到着でリリースが1回だけ流れること、
     微小な追随補正では流れないこと。
   - 到着プール廃止後、フリック到着ですぐ元の動作へ戻ること。
   - アイドルに短尺5本（*2）が混ざるローテーションの体感。
