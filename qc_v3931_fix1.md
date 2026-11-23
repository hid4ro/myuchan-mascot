# QCメモ v3.9.31 修正1（subtask 1352）

Codex先生の完成品レビュー（`codex_review_v3931_20261124.md`、コミット `7b5eb6ad` に対する指摘2件）の修正と再ビルドの記録。
バージョンは v3.9.31・versionCode 88 のまま。GitHub への push・再レビュー依頼・納品はこのサブタスクの範囲外。

## 修正1 — `animDurationMs()` のリリース素材の実尺

- 対象：`app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt` の `animDurationMs()`（約6618行目）
- 修正前：`R.drawable.anim_drag_release -> 2_791L`
- 修正後：`R.drawable.anim_drag_release -> 4_026L`
- 併せて直したコメント：同関数の頭の注釈（v3.9.16 版の経緯は残し、v3.9.31 で var8「立ち上がりのみ」97フレーム・4,026ms へ差し替えた旨を追記）。`RELEASE_STALE_END_WINDOW_MS` の注釈の実尺表記も 2,791ms → 4,026ms へ更新。`DRAG_RELEASE_RES` の注釈にも v3.9.31 の差し替えと旧版の控え場所（`release_var8_work/backup_pre_var8/anim_drag_release.webp`）を追記。
- 残したもの：v3.9.29 の打ち切り処理の注釈にある「最大 2,791ms 遅れて出ていた」は当時の調査結果（subtask 1277）の歴史記述のため変更なし。`animDurationMs` の注釈内の v3.9.16／v3.9.17 の経緯も歴史として残した。
- 事前確認：`2_791`／`2,791` の出現は MascotService.kt 内で上記の箇所のみ（コメント4か所＋値1か所）。他の Kotlin ファイルに決め打ちは無し。
- 見張りの算式の確認：`armAnimWatchdog` は `animDurationMs(resId) + ANIM_WATCHDOG_MARGIN_MS`（余裕 1,500ms）で発火。修正前は 2,791 + 1,500 = 4,291ms 発火で新素材 4,026ms に対する余裕は 265ms しかなかった。修正後は 4,026 + 1,500 = 5,526ms 発火で、設計どおり 1,500ms の余裕が復活する。

## 修正2 — `VISUAL_BOUNDS` のリリース素材の外接矩形

- 対象：同じく MascotService.kt の companion `VISUAL_BOUNDS`（約11643行目）
- 修正前：`R.drawable.anim_drag_release to floatArrayOf(0.1244f, 0.0013f, 0.9205f, 1.0000f)`
- 修正後：`R.drawable.anim_drag_release to floatArrayOf(0.0821f, 0.0000f, 0.8577f, 1.0000f)`
- 自分での実測（先生の値との照合）：新素材 `app/app/src/main/res/drawable-nodpi/anim_drag_release.webp`（sha256 `cea18bf3…`、97フレーム・780×779）の全フレームを、従来の実測スクリプトと同じ方法（PIL ImageSequence、alpha > 10 の和集合、キャンバスで正規化）で測った。結果は合致：`[0.0821, 0.0000, 0.8577, 1.0000]`（px では x 64–668、y 0–778）。先生の実測値と完全一致。
- 副次的な影響：`ARTWORK_MOTION_BOUNDS` は `VISUAL_BOUNDS` の値から動的に min／max を取るため、コード変更は不要。最小 top は 0.0013 → 0.0000 へ変わる（1px 分の差で実質無影響）。最小 left（0.0013）・最大 right（0.9872）は不変。

## 回帰チェック（ハーネス）

- `harness3929/run_harness3929.sh` を修正後に実行：構造チェック 89/89 PASS、harness3928 回帰 22/22 PASS、FAIL 0。`animDurationMs`／`VISUAL_BOUNDS`／`2791` を参照するハーネスは無いが、リリース見張り・世代・保留の整合はこのハーネスで確認した。
- 備考：`harness3929.log` に全件の結果が残る。

## 再ビルド

- `build-manual.sh` の手順で再ビルド。バージョンは v3.9.31・versionCode 88 のまま。スクリプト先頭に修正1の注記を追加した（「コードは無変更（素材のみ）」の一文は、今回のコード修正に合わせて削除した）。
- ビルド結果：`BUILD OK (v3.9.31)`。
- APK：`~/workspace/your_files/myuchan_mascot_v3931.apk`
  - 修正前：442,340,682 バイト、sha256 `d8551059264797f2bba59a4616abfed50bfdd6dba18f7c8a1a222f7542ef7f1d`
  - 修正後：442,340,682 バイト、sha256 `c3a6fb1470dc9de04aa4a75518c180e44b232f5450557fe82e368e5452c85c7e`
  - バイト数が同じなのは定数2か所だけの変更で dex のサイズが変わらなかったため。ハッシュが変わっていることで再ビルドされたことが確認できる。
- 旧 APK のバックアップは取っていない（修正前の sha256 は上記と `qc_v3931.md` に記録済み。必要なら GitHub リリース作成前の版として区別できる）。

## 検証（修正後の APK）

- `apksigner verify`：OK（JAVA_HOME を指定して実行。署名者証明書 SHA-256 `152ff838…`、v3.9.30 と同一）。
- `aapt2 dump badging`：versionCode='88'・versionName='3.9.31'・ラベル「みゅーちゃん常駐」。
- APK 内の `res/drawable-nodpi-v4/anim_drag_release.webp` を取り出して照合：sha256 `cea18bf3…` で var8 素材と完全一致。PIL で 97フレーム・780×779 を確認。ANMF 直接読み（`build_release_var8.py` の `anmf_frames` と同じ方法）で durations {41, 42}・合計 4,026ms を確認。
- dex への反映確認（`dexdump`）：`animDurationMs` の定数列に `const-wide/16 v0, #int 4026 // #fba` があり、2,791 は同メソッドの定数に存在しない。`VISUAL_BOUNDS` の float 定数も dex の生バイトで確認：新値 0.0821（2件＝anim_browser_wait と anim_drag_release）・0.8577（1件＝anim_drag_release のみ）が存在し、旧値 0.1244・0.9205 は 0件（消滅を確認）。
- 注意：`/tmp` は tmpfs 512MB で 442MB の APK を置くと満杯になるため、検証用の展開は `/tmp/v3931fix_check` に最小限（対象 webp 1件＋classes.dex）のみ行い、検証後に削除済み。広範囲の `unzip`（res 全体）は途中で遅くなったため中止し、対象ファイルだけの `unzip -p` に切り替えた。

## 残作業（このサブタスクの範囲外）

- GitHub への push（MascotService.kt・build-manual.sh・本メモが対象。`qc_earalt_fringe_1257_20261123.md` の v3.9.30 事後記録分は subtask 1350 で対象外とした経緯あり、push 時に改めて判断すること）。
- Codex先生への再レビュー依頼（週間枠は 2026-11-24 01:17 時点で残り2%。軽めに回すこと）。
- GitHub Releases への納品と専用の実機確認案件の作成（再レビュー通過後）。
