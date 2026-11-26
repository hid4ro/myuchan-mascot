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

## レビュー第1回指摘の修正（subtask 1515、2026-11-26）

Codex 完成品レビュー第1回（ウルトラ、記録 codex_review_v3934_r1_20261126.md）の
判定「要修正」への対応。バージョンは 3.9.34 / 91 のまま据え置き。

- 指摘1 [P2] 対応待ち takeA の古い保留の消費:
  - 文面検知の開始（noteWaitingResponse）と失効（waitingClearRunnable）でも
    refreshAnimState を呼び、モーションの行き先をその場で再評価するようにした
    （従来は失効時にグローだけ更新していた）。
  - 保留の消費時（onAnimFinished）に最新の状態で再解決し、保留の行き先が
    最新の解決と一致する場合だけその行き先へ切り替え、一致しない場合は保留を
    最新の解決へ置き換えてから消費する。失効直前の保留消費と、本文付き
    #対応待ち で MESSAGE 即時切替後に長い吹き出し表示中へ takeA が割り込む
    経路の両方を塞いだ。
  - 非同期デコードの反映時（showAsset）にも最新の解決プールを照合し、
    含まれない素材は反映せず破棄する（表示中素材を再生し直して終了処理を
    再び回し、その時点の保留を消費させる）。
- 指摘2 [P2] すばやい再ドラッグ: 先読み進行中は、今回の抽選
  （releasePrefetchRes）が表示中の素材と一致する場合にだけケース3を使い、
  別素材が選ばれている場合はケース2の先読み待ちで選択済み素材のデコード
  結果を使うようにした。
- 指摘3 [P2] リリース再生中は通常ローテーション用の先読み
  （prefetchNext、フェード完了時）を抑止した。
- 指摘4 [P2] 納品再現性: drawable-nodpi の全素材62件について、配置先パスと
  SHA-256 の一覧を assets-manifest.sha256 としてリポジトリにコミットした。
  build-manual.sh の冒頭にマニフェスト照合を追加し、不一致ならビルドを
  失敗させる。素材一式は版固定の非公開バンドルとして、ブランチ
  subtask-1461 の assets-bundle/v3.9.34/（drawable-nodpi/ 配下62件＋
  マニフェスト自身）へ push-snapshot で配置した。push 結果: 新コミット
  3a3785513d5b65f644086341ccf573202254a121（親 4a3675be）、63ファイル。
  リモートツリーの blob SHA をローカル実ファイルから計算した git blob
  SHA と全件照合し、63/63 一致を確認した。
- 指摘5 [P3] バージョン参照元の一本化: version.properties を新設し、
  build-manual.sh と app/app/build.gradle.kts の両方がそれを読む形にした。
  build-manual.sh はビルド後に aapt2 dump badging の versionCode /
  versionName が設定と一致するか照合する。

### 検証結果

- 切り出しハーネス harness3934（新規）: 構造チェック21件＋シナリオ検証
  （失効直前の保留消費／再ドラッグの判定規則）＋ビルド側チェック11件、
  全件 PASS。回帰の harness3928 も全件 PASS（グロー回転 134/134、
  文面検知 22/22、優先順位の構造チェック含む）。
- 再ビルド: build-manual.sh が exit 0（BUILD OK (v3.9.34)）。素材マニフェスト
  照合 OK（62件）、aapt2 dump badging で versionCode='91' /
  versionName='3.9.34' を確認し、設定との照合も通過。apksigner verify 通過。
  コンパイル警告は従来からの deprecation 警告と未使用引数のみ。
- 新 APK: ~/workspace/your_files/myuchan_mascot_v3934.apk
  （471,304,075 bytes、レビュー修正後の再ビルド品で差し替え）。
  SHA-256: effd435cbd5c8f7ea049cd15ffabe79359fd7cb9767cea619c4df48135ed03ea
- 署名証明書フィンガープリント（SHA-256）:
  152ff838d5f3548f74e6ce42e793a012bee715db9fc3a20af198b0547c5eaffc
  → v3.9.33 の APK と完全一致を確認した（上書きインストール可能）。

## レビュー第2回指摘の修正（2026-11-26）

Codex 完成品レビュー第2回（中パワー、記録 codex_review_v3934_r2_20261126.md）
の判定「要修正」（P2×3、P3×2）への対応。バージョンは 3.9.34 / 91 のまま据え置き。

- 指摘1 [P2] リリース直後に古いデコードを破棄するとモーションが止まる:
  showAsset の破棄経路で、画面に残る素材が終了済みリリース
  （completedReleaseDrawable）または打ち切り素材（abortedReleaseDrawables）
  の場合は、再生し直しをやめて switchAnimPool で最新の状態プールへの
  切替を進めるようにした。終了済みリリースは終了通知・見張りタイマーの
  両方が onAnimFinished の冒頭ガードで棄却されるため、従来の再始動では
  保留が消費されず通常待機へ進まなかった。通常素材が表示中の場合は
  従来どおり再生し直して終了処理を回す。
- 指摘2 [P2] スライド中に保留した takeA が対応待ち終了後に表示される:
  finishSlideToCorner の遅延クロスフェード適用で、専用リリース
  （DRAG_RELEASE_POOL の素材）は従来どおり世代判定のみとし、状態
  モーションは適用時点でも resolveAnimPool で最新プールを照合して、
  含まれない素材は破棄し、最新プールへの切替を進めるようにした
  （RELEASE 再生中は破棄だけに留め、復帰処理の再解決に委ねる）。
- 指摘3 [P2] ケース3で使った抽選結果がキャッシュ経由で持ち越される:
  ケース3が先読みの抽選（表示中と一致）と使った場合、その選択を
  releaseCase3ConsumedRes へ記録し、prefetchReleaseDrawable の完了時に
  一致するデコード結果はキャッシュへ入れず破棄するようにした（記録は
  そのデコードの成否によらず完了時に下ろす。待ち側へ渡す経路は再生に
  使うため対象外）。
- 指摘4 [P3] 掴み直しで不要な先読みが残る: prefetchNext の抑止条件を
  dragPhase == RELEASE から animPoolKey == POOL_KEY_DRAG_RELEASE へ
  変更した。掴み直しで DRAGGING になってもプールがリリースの間は抑止
  される。
- 指摘5 [P3] マニフェスト照合が余分なファイルを検出しない:
  build-manual.sh の照合に、drawable-nodpi の実ファイル一覧が
  assets-manifest.sha256 の一覧と完全一致することの確認を追加した。
  機能確認として、検証用に余分な WebP を1件置いた状態ではビルドが
  一覧不一致で失敗（exit 1）し、除去後に正常終了することを実測した。

### 検証結果

- harness3934: 第2回指摘1〜4の再現シナリオ（C〜F）と構造チェックを
  追加し、修正前は失敗・修正後は全件 PASS（構造チェック＋シナリオ、
  ビルド側チェックは指摘5の一覧照合チェックを含む）。回帰の
  harness3928 も全件 PASS（グロー回転 134/134、文面検知 22/22、
  優先順位の構造チェック含む）。
- 再ビルド: build-manual.sh が exit 0（BUILD OK (v3.9.34)）。素材
  マニフェスト照合 OK（62件）＋ファイル一覧照合 OK、aapt2 dump badging
  で versionCode='91' / versionName='3.9.34' を確認し設定との照合も
  通過。apksigner verify 通過。コンパイル警告は従来からの deprecation
  警告と未使用引数のみ。
- 新 APK: ~/workspace/your_files/myuchan_mascot_v3934.apk
  （471,304,075 bytes、第2回修正後の再ビルド品で差し替え）。
  SHA-256: 4da7ac8b747e3107275702b6c944bb9b3e6277fc979bd93b07d8a0e81dd52df4
- 署名証明書フィンガープリント（SHA-256）:
  152ff838d5f3548f74e6ce42e793a012bee715db9fc3a20af198b0547c5eaffc
  → v3.9.33 の APK 実ファイルとも完全一致を確認した。

## レビュー第3回指摘の修正（2026-11-26）

Codex 完成品レビュー第3回（中パワー、記録 codex_review_v3934_r3_20261126.md）
の判定「要修正」（第2回指摘③の残存1件＋運用助言）への対応。
バージョンは 3.9.34 / 91 のまま据え置き。

- 残存指摘 [P2] デコード完了前に消費済みの抽選が再利用される:
  先読みが表示中と同じ素材を選びケース3で再生して消費済み
  （releaseCase3ConsumedRes）と記録した後、そのデコードが終わる前に
  もう一度掴んで離すと、従来はケース3の判定が消費の記録を見ないため
  同じ抽選をもう一度使い、到着リリースのケース2もその間は消費済みの
  先読みを待ってその選択を再生に使えた。playReleaseFromStart に
  inflightConsumed（先読みの選択が消費済みか）の判定を新設し、
  ケース3の条件とケース2の先読み待ち条件の両方から消費済みの選択を
  外した。消費済みの場合は下のケース2の直接デコードで新しく抽選
  し直す（先読みのデコード結果は完了時に消費済みとして破棄される
  ため、再生へは回らない）。
- 運用助言 build-manual.sh の起点相対化: ソース・マニフェスト・
  版設定・ツールチェーン・キーストアの起点を固定の
  ~/workspace/mascot-apk から、スクリプト自身のディレクトリ
  （SCRIPT_DIR＝リポジトリルート）へ変更した。別のチェックアウト
  から実行しても、そのチェックアウトの内容でビルド・照合される。
  起点はビルドログ冒頭にも出力する。あわせて、ビルドしたコミット
  SHA を本記録へ明記する形にした（下記）。

### 検証結果

- harness3934: 第3回指摘の検出シナリオ（先生の指定ケース「先読みの
  完了を遅らせたまま2回続けて離す」をシナリオGとして追加）と
  構造チェックを追加し、修正前は失敗・修正後は全件 PASS
  （構造＋シナリオ 53件、ビルド側チェック 18件。ビルド側には起点
  相対化のチェックを含む）。回帰の harness3928 も全件 PASS
  （グロー回転 134/134、文面検知 22/22、優先順位の構造チェック含む）。
- 再ビルド: build-manual.sh が exit 0（BUILD OK (v3.9.34)）。
  ビルド起点はスクリプトのディレクトリとして解決され、素材
  マニフェスト照合 OK（62件）＋ファイル一覧照合 OK、aapt2 dump
  badging で versionCode='91' / versionName='3.9.34' を確認し
  設定との照合も通過。apksigner verify 通過。コンパイル警告は
  従来からの deprecation 警告と未使用引数のみ。
- ビルドしたコミット SHA:
  cb1c78068dfcf92413d4cef14f5cd2320c76e63e
  （第3回修正のコードコミット。このツリーの内容でビルドした）
- 新 APK: ~/workspace/your_files/myuchan_mascot_v3934.apk
  （471,304,075 bytes、第3回修正後の再ビルド品で差し替え）。
  SHA-256: 9930d1873de855bfa79c0d4df0b844a53f949a3e4ef60c4ee74e2d3bf87c2a0b
- 署名証明書フィンガープリント（SHA-256）:
  152ff838d5f3548f74e6ce42e793a012bee715db9fc3a20af198b0547c5eaffc
  → v3.9.33 の APK 実ファイルと完全一致を確認した。

## レビュー第4回指摘の修正（2026-11-26）

Codex 完成品レビュー第4回（中パワー、記録 codex_review_v3934_r4_20261126.md）
の判定「リリース再生の修正は合格、納品物としては要修正」（新規 P2×1・
P3×1）への対応。バージョンは 3.9.34 / 91 のまま据え置き。コード側の
修正は第4回で合格済みのため、今回は納品の裏付け2件のみ。

- 指摘 [P3] 空白を含むチェックアウトパスではビルドが止まる:
  build-manual.sh のツール実行パス（aapt2 compile／link／dump badging、
  kotlinc、d8、zipalign、apksigner sign／verify）を全て引用符で囲み、
  JAVA_HOME・PATH の代入も引用した。harness3934 のビルド側チェックに
  「未引用の $BT／kotlinc 実行が残っていないこと」の確認3件を追加。
  実証は下記 [P2] の再ビルドそのもので行った（空白を含むパス
  「~/workspace/mascot build r4」でビルドが最後まで通った）。
- 指摘 [P2] 納品記録のビルド元を照合できない:
  従来の記録 cb1c7806 はローカルにだけ存在するコミットで、push-snapshot
  がそのツリー内容を新しいコミット（15196e8c）として作り直す方式の
  ため、cb1c7806 という SHA 自体は GitHub 上に存在せず、先生の環境
  から取得・照合できなかった。今回は先生の処方どおり、取得可能な
  リモートコミットから再ビルドして、そのコミットと APK の SHA-256 を
  ここに記録する。
  - 手順: [P3] 修正をローカルコミット e8ec58c とし、push-snapshot で
    リモート先頭 3779973485bf1b2dfbc1817f0b96827653feaa7a（親 15196e8c）
    を作成。変更2ファイル（build-manual.sh・harness3934）の blob SHA
    がローカルコミットと一致することを確認した。
  - このコミットのツリー全体を GitHub API で取得した（git/trees の
    再帰一覧は truncated=false で 417 blob・477,395,679 bytes、tarball
    も同じコミットからダウンロード）。展開先は空白を含むパス
    「~/workspace/mascot build r4」とし、展開した全417ファイルの
    git blob SHA がツリー一覧と完全一致（417/417、不一致・欠落・
    余分なファイルなし）することを確認してからビルドした。
  - 素材はツリー内の版固定バンドル assets-bundle/v3.9.34/
    drawable-nodpi/（62件、mascot_still.png を含む）から
    app/app/src/main/res/drawable-nodpi/ へ配置し、ビルドスクリプトの
    マニフェスト照合（ハッシュ62件＋ファイル一覧）が通過した。
  - toolchain と debug.keystore はリポジトリのツリーに含まれない
    ビルド環境側のもので、ローカル環境のものをリンク／コピーして
    使った（キーストアの SHA-256 はローカル正本と一致：
    30ebdcbf2fea1c94e44704587a75bf1d90b941712298207389ecb0afb7bbce66）。

### 検証結果

- harness3934: 全件 PASS（構造＋シナリオ、ビルド側チェックは新規の
  [P3] 引用チェック3件を含む）。回帰の harness3928 も全件 PASS
  （グロー回転 134/134、文面検知 22/22）。
- 再ビルド: 空白を含むパスのチェックアウトで build-manual.sh が
  exit 0（BUILD OK (v3.9.34)）。ビルド起点はそのチェックアウト自身の
  ディレクトリとして解決され、素材マニフェスト照合 OK（62件）＋
  ファイル一覧照合 OK、aapt2 dump badging で versionCode='91' /
  versionName='3.9.34' を確認し設定との照合も通過。apksigner verify
  通過。コンパイル警告は従来からの deprecation 警告と未使用引数のみ。
- ビルド元コミット（GitHub のブランチ subtask-1461 から取得可能）:
  3779973485bf1b2dfbc1817f0b96827653feaa7a
  （このコミットのツリー内容でビルドした。ツリーの blob 照合は上記）
- 新 APK: ~/workspace/your_files/myuchan_mascot_v3934.apk
  （471,304,075 bytes、第4回指摘対応後の再ビルド品で差し替え）。
  SHA-256: f80875e39dbf8065d21a90e61e809ecd1b95e2bd77ede94177b3279f1b53399e
- 署名証明書フィンガープリント（SHA-256）:
  152ff838d5f3548f74e6ce42e793a012bee715db9fc3a20af198b0547c5eaffc
  → v3.9.33 の APK 実ファイルと完全一致を確認した。
