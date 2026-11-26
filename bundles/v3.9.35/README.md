# v3.9.35 新規リリース素材バンドル（版固定・リリース再現用）

## 目的

常駐マスコット v3.9.35（versionCode 92／versionName 3.9.35）で新規に追加したリリースモーション素材6本を、版固定で保存するためのバンドルです。ビルド元まわりには役割の異なる2つのコミットがあるので、混同しないよう分けて記します（リポジトリ hid4ro/myuchan-mascot、main）。

- 素材・モーション変更の参照先コミット：`91d9e37397a56f3e0a142fbbb881f9106296410b`（タグ v3.9.35 相当）。v3.9.35 の素材・コード変更（リリースプール7本化＋versionCode 92）はこのコミットに入っている。ただし、この時点の build-manual.sh はまだ 90／3.9.33 を直書き指定しており、ビルド手順の完成形は含まない。
- 納品 APK のビルド元リモートコミット：`0d1eb69f31648214219b89d43705ec9c85f4764b`（91d9e373 の子）。修正済みのビルド手順（build-manual.sh と app/app/build.gradle.kts が version.properties を参照元とし、素材ハッシュ照合・ファイル一覧照合・badging 照合を含む完成形）と本バンドルが入ったコミットで、検証済みローカルビルド（subtask 1555）と入力が一致する。
- blob 照合の結果（subtask 1563 で実施済み）：リモート先頭 0d1eb69f のツリー全体315 blob とローカルの検証済みビルドツリーを、ビルド関連パス（app/**、build-manual.sh、version.properties、assets-manifest.sha256、bundles/**）で照合し、内容差分はゼロだった。素材は `sha256sum -c assets-manifest.sha256` で全68件 OK。この照合が記録として残るため、確定済み APK の再ビルドは不要（ビルド入力の同一性で担保する）。
- 経緯：Codex 完成品レビュー第1回（2026-11-26）の指摘1への対応。リポジトリの drawable-nodpi に追跡されている素材は従来の anim_drag_release.webp 1本だけで、新規6本の実ファイルがコミットから取得できず、実尺・和集合・最終フレーム外接矩形の独立検証ができない状態だった。
- 運用上の位置づけ：素材バイナリは原則としてリポジトリに入れない運用だが、本バンドルは「その版のリリースを再現・検証するために必要な素材一式」を版固定で残す例外として置く。再現・検証目的以外で素材を増やす用途には使わないこと。

## 中身（zip：myuchan_mascot_v3935_new_assets.zip）

キャンバスは全本 780×779。最終フレーム外接矩形は全本とも基本ポーズ (184, 22, 616, 699)（左, 上, 右, 下）と一致する（エンコード済み WebP のデコード実測、subtask 1554／1555）。

| ファイル | フレーム数 | 実尺 | サイズ (bytes) | SHA-256 | 由来 |
|---|---|---|---|---|---|
| anim_drag_release_tuck2_gen.webp | 81 | 3,375ms | 2,855,788 | f5f69b44cca90cf387a222411e1a28e43695a44b2496b8225827ee7b45b2c362 | 生成版（subtask 1551 生成＋1554 アンカー合わせ仕上げ） |
| anim_drag_release_tail7_gen.webp | 64 | 2,667ms | 1,735,924 | c8b6f8dc17cbe48c2134bc3f38b597e648182850627a85fee5a775930ceac947 | 生成版（同上） |
| anim_drag_release_tuck2_edit.webp | 81 | 3,375ms | 4,498,834 | 29be50500770d28dc7b3196121de08219a5499965202c101e4a9ed58550721ed | 編集版（subtask 1552、終盤40%へ幾何補正） |
| anim_drag_release_tail7_edit.webp | 64 | 2,667ms | 2,826,386 | 7bc54aac09c8242dae91cbe4d8fab3b7c1ac550b6dabf7bcc88cfe15b76f2d41 | 編集版（同上） |
| anim_drag_release_flail6_edit.webp | 42 | 1,750ms | 1,725,298 | 9d89a8400259440a94f40a398b3bf340e615a1f447c18687de2082007af4dd76 | 編集版（同上） |
| anim_drag_release_take5.webp | 64 | 2,667ms | 1,880,834 | fdf874f635d329cad7d52edebde0c120d934b37ca7744dd305281d80630ae34a | リリース別バリエーション take5（subtask 1555 で仕上げ） |

- 実尺は WebP コンテナの ANMF ヘッダ集計による実測（2026-11-26、subtask 1563 で再実測し上記のとおり一致）。
- SHA-256 はリポジトリ ルートの assets-manifest.sha256（全68件）の該当行と同一。

### VISUAL_BOUNDS（全フレーム和集合、alpha>10、正規化座標）突き合わせ用

MascotService.kt の VISUAL_BOUNDS に登録されている実測値（subtask 1555 で各 WebP 本体から実測）。

| 素材 | (left, top, right, bottom) |
|---|---|
| tuck2_gen | (0.1654, 0.0077, 0.8346, 0.9923) |
| tail7_gen | (0.1769, 0.0077, 0.8231, 0.9923) |
| tuck2_edit | (0.1897, 0.0077, 0.8090, 0.9923) |
| tail7_edit | (0.1077, 0.0000, 0.8474, 1.0000) |
| flail6_edit | (0.1487, 0.0077, 0.7897, 0.9872) |
| take5 | (0.2359, 0.0077, 0.7910, 0.9923) |

## 配置手順（再現・検証用）

1. zip を展開し、6本の WebP を `app/app/src/main/res/drawable-nodpi/` へ同名で配置する（従来の anim_drag_release.webp 等、既存の素材もマニフェストどおりに揃える）。
2. リポジトリ ルートの `assets-manifest.sha256`（全68件）で照合する：`sha256sum -c assets-manifest.sha256` が全件 OK になること。
3. ビルドは `bash build-manual.sh`。バージョンは version.properties（versionCode=92／versionName=3.9.35）を参照元とし、スクリプト内で素材ハッシュ照合・ファイル一覧照合・badging 照合まで行う。
   - 注意：toolchain（JDK／Android SDK／kotlinc）と署名用の恒久キーストア（debug.keystore）はリポジトリに含まれないため、署名まで含めた完全な再現にはローカル環境側のそれらが別途必要。

## 納品 APK（参考）

- ビルド元リモートコミット：`0d1eb69f31648214219b89d43705ec9c85f4764b`（検証済みローカルビルドと入力が一致するリモートコミット。blob 照合で内容差分ゼロを確認済み、素材は `sha256sum -c` 全68件 OK。この照合により再ビルドは不要）。`91d9e373` は素材・モーション変更の参照先であり、ビルド手順の完成形は含まない。
- ファイル名：myuchan_mascot_v3935.apk（486,832,611 bytes）
- 版：versionCode 92／versionName 3.9.35（aapt2 badging 実測）
- SHA-256：e9b5e8141f9a9f0c1b2b6b1b7f5fee01d2b2b4a1ed2eb587b307ed314595ab2f
- 署名証明書：CN=Android Debug, O=Android, C=US
  - 証明書 SHA-256 フィンガープリント：152ff838d5f3548f74e6ce42e793a012bee715db9fc3a20af198b0547c5eaffc
  - 証明書 SHA-1：6c25aa014f4140d014cd24b1e251c8aa3feaa03f
