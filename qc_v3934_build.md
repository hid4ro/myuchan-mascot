# v3.9.34 ビルド記録（subtask 1461、ビルド段階のみ。Codexレビュー・納品はこの後の段階）

- versionName 3.9.34 / versionCode 91。ブランチ subtask-1461。
- ビルド手順は従来どおり build-manual.sh（aapt2 / kotlinc / d8 / zipalign / apksigner の手動パイプライン。
  この VM では Gradle デーモン IPC と Java の HTTPS が遮断されるため Gradle assembleDebug は使えない）。
  build.gradle.kts も 3.9.34 / 91 へ上げた（同ファイルは v3.9.12 以降、実質のバージョン管理から外れて
  3.9.11 / 68 のまま放置されていた。実効バージョンは build-manual.sh の aapt2 link  flags）。

## 入れた内容

- リリースプール 4本化：現行 anim_drag_release（67フレーム・2,791ms）に加え、タック滞空 take2
  （81フレーム・3,375ms）、⑤尻尾 take7 本人カット版（64フレーム・2,667ms）、②バタバタ take6 usercut 版
  （42フレーム・1,750ms）を追加。再生のたびに1本をランダムに選ぶ。
- タイピング入替：anim_browser_typing を引き直し take2（240フレーム・10,000ms）へ差し替え。
  旧版（238フレーム・ヘッドホン写り込み）は typing1407_finish_work/backup_pre_take2/ へ退避。
  正規素材 animation_assets/mascot_browser_typing_transparent.webp も take2 へ更新し、旧版は
  同ファイルに .pre_take2 として退避。
- 待機プール 16本化：伸び take1（220フレーム・9,167ms）とちょいちょい take2（230フレーム・9,583ms）を追加。
  伸び take2 は控えのため入れていない。
- 対応待ちモーション takeA（subtask 1394）とグロー脈打ち最小値 100（subtask 1441）は HEAD に既に入っており、
  今回は触っていない。
- sub 1473（ブラウザ「対応が必要」で赤グローにならない件）は未着手のため未対応。
  sub 1437（吹き出しの尾の向き）は本人の確認待ちで触っていない。

## コード変更（MascotService.kt のみ）

- リリース再生経路は従来 anim_drag_release 単独に直結していた（先読み・ケース1/2/3・見張りの尺・
  crossfadeToDrawable の resId 参照先がすべて DRAG_RELEASE_RES）。プール複数本化にあたり、再生ごとに選んだ
  素材を releasePlayRes に固定し、全経路がこの値を参照する形へ変更した。先読みが選んだ素材は
  releasePrefetchRes に記録し、キャッシュへ入れる時に releaseDrawableCacheRes へ引き継ぐ。
  showAsset のキャッシュ利用は「保持素材と同一 resId の要求」に限定し、別素材への流用を防いだ。
  ケース3の対象は「表示中の素材がリリースプールのいずれか」へ拡大した。
- animDurationMs：新規6素材ぶんの実尺を追加（tuck2 3,375L / tail7 2,667L / flail6 1,750L /
  伸び 9,167L / ちょいちょい 9,583L / タイピング take2 10,000L）。タイピングは旧 19,754ms 区分から分離。
- VISUAL_BOUNDS：新規6素材ぶんを追加・更新。値は各仕上げ WebP 本体から alpha>10 の union で実測し、
  計測スクリプトで現行 anim_drag_release / anim_browser_typing（旧版）の既存値と完全一致することを確認済み。
  - anim_drag_release_tuck2 (0.1897, 0.0077, 0.8090, 0.9923)
  - anim_drag_release_tail7 (0.1077, 0.0000, 0.8474, 1.0000)
  - anim_drag_release_flail6 (0.1487, 0.0077, 0.7769, 0.9884)
  - anim_browser_typing (0.1833, 0.0064, 0.8154, 0.9923) ※旧 (0.1385, 0.0257, 0.7987, 0.9063) から更新
  - anim_idle_frontpaw_stretch (0.1654, 0.0167, 0.8026, 0.9166)
  - anim_idle_frontpaw_choichoi (0.2179, 0.0167, 0.7962, 0.8973)
  - ARTWORK_MOTION_BOUNDS は VISUAL_BOUNDS から自動計算のため、top の極値が 0.0013 → 0.0 へ変わる
    （tail7 の union 上端が y=0 のため）。他の極値は不変。
- res へ配置した新規ファイル（git 管理外のためコミット対象外。sha256 は仕上げ deliverable と一致）：
  anim_drag_release_tuck2.webp / anim_drag_release_tail7.webp / anim_drag_release_flail6.webp /
  anim_idle_frontpaw_stretch.webp / anim_idle_frontpaw_choichoi.webp / anim_browser_typing.webp（差し替え）

## ビルド結果

- 2026-11-26 05:36、build-manual.sh が exit 0 で完了（`BUILD OK (v3.9.34)`）。
  Gradle は使っていない（プロジェクトの通常手順＝手動パイプライン。Gradle デーモンの通信障害は
  今回発生しなかった／そもそも経由しない）。
- 成果物：`~/workspace/your_files/myuchan_mascot_v3934.apk`（471,304,075 bytes）。
  aapt2 dump badging で versionCode='91' / versionName='3.9.34' を確認。
  apksigner verify はスクリプト内で通過済み。
- APK 内包確認（unzip -l）：anim_drag_release_tuck2 / _tail7 / _flail6、anim_idle_frontpaw_stretch /
  anim_idle_frontpaw_choichoi、anim_browser_typing（差し替え後・10,343,508 bytes）が
  res/drawable-nodpi-v4/ に入っていることを確認。classes.dex あり。
- コンパイル警告は従来からの deprecation 警告（Notification.Builder.addAction）と未使用引数
  （title）のみで、新規エラーなし。
- ローカルコミット：subtask-1461 ブランチへ（push なし）。Codexレビュー・納品はこの後の段階。
