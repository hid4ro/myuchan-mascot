#!/bin/bash
# みゅーちゃん常駐 手動ビルドスクリプト（v3.4対応）
# 背景: このVMでは生TCP（GradleデーモンIPC）とJavaのHTTPS（依存解決）が
# サンドボックスのネットワークポリシーで遮断されるため、Gradle assembleDebug が使えない。
# そのため aapt2 / kotlinc / d8 / zipalign / apksigner を直接使う等価パイプラインでビルドする。
#
# v3.4での変更点:
# - versionCode 26 / versionName 3.4
# - 成果物は ~/workspace/your_files/myuchan_mascot_v34_slim.apk（旧バージョンのファイルは残す）
# - タグ種別アニメが再生されない問題の修正のみ（素材は v3.3 と完全同一）:
#   照合拡張（文頭タグの「#なし形」「全角＃形」も厳密マッチ対象に追加）、
#   種別プールへの即時切替（保留方式の例外に追加。種別から下位への復帰は
#   保留のままで最低1周を保証）、handleSpeech 入口の暫定デバッグログ
#   （MascotTagDebug）。詳細は仕様書 §33。
#
# v3.3での変更点:
# - versionCode 25 / versionName 3.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v33.apk（旧バージョンのファイルは残す）
# - 状態遷移の保留方式化＋ドラッグ3フェーズの骨組み（コードのみ。素材は v3.2 と同一）:
#   プール切替は表示中素材の再生終了時点まで保留し、ドラッグだけは例外として
#   即時切替（掴む=気づき素材の仮素材／移動中=待機メイン＋速度連動の傾き・
#   バネ揺れ／終わり=バネで傾きを戻しドラッグ前の状態へ即時復帰）。
#   詳細は仕様書 §32。
#
# v3.2での変更点:
# - versionCode 24 / versionName 3.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v32.apk（旧バージョンのファイルは残す）
# - 吹き出しの横方向配置ルールのみ変更（素材・他機能は v3.1 と同一）:
#   右端揃えで左端が画面外へはみ出す場合に左端揃え（右へ伸ばす）も検討し、
#   利用可能幅の広い方を採用する。出現アニメーションの pivotX も方向に追随。
#   詳細は仕様書 §31。
#
# v3.1での変更点:
# - versionCode 23 / versionName 3.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v31.apk（旧バージョンのファイルは残す）
# - フリーズ修正のみ（素材は v3.0 と同一）: ローテーション進行に Handler
#   ベースの見張りタイマー（実尺＋1500ms、世代トークン＋同一性ガード）を
#   併用し、Animatable2 コールバック登録をメインスレッド側へ移設。
#   素材側の作業（シームレスループ統一・白残り除去）は v3.2 へ分離。
#   詳細は仕様書 §30。
#
# v3.0での変更点:
# - versionCode 22 / versionName 3.0
# - 成果物は ~/workspace/your_files/myuchan_mascot_v31.apk（旧バージョンのファイルは残す）
# - 採用アニメーション全27本（待機9・作業中4・通常3・種別11）を drawable
#   リソース anim_* として同梱し、状態機械を5状態＋プール内ランダム
#   ローテーション（repeatCount=0＋onAnimationEnd 駆動）に拡張。文頭タグ
#   検知とブラウザ操作中状態（アニメ＋アクション文の小窓）を追加。
#   詳細は仕様書 §29。
#
# v2.6.3での変更点:
# - versionCode 21 / versionName 2.6.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v263.apk（旧バージョンのファイルは残す）
# - 吹き出しが本体から離れた位置（画面下部）に単独で出る不具合の修正:
#   吹き出し表示時に本体窓の実位置（getLocationOnScreen）で論理座標を
#   再検証・修復し、構成変更時にも同じ修復を行い、positionBubbleWindow の
#   最終座標を現在の画面内へ必ずクランプする。その他は v2.6.2 から無変更。
#   詳細は仕様書 §28。
#
# v2.6.2での変更点:
# - versionCode 20 / versionName 2.6.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v262.apk（旧バージョンのファイルは残す）
# - v2.6.1 の代償（吹き出し用リザーブ帯のタッチ吸収が広すぎる）への対応:
#   本体窓は表示枠のみのサイズに戻し（リザーブ廃止）、吹き出しは本体窓と
#   重ならない別窓へ分離。本体窓のジオメトリは吹き出しで変更しない。
#   詳細は仕様書 §27。
#
# v2.6.1での変更点:
# - versionCode 19 / versionName 2.6.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v261.apk（旧バージョンのファイルは残す）
# - 吹き出し表示時に本体が「ギューン」と動く問題の修正のみ: 窓を生成時に最大
#   サイズ（表示枠＋吹き出し用リザーブ）で常時確保し、吹き出しの表示・消去では
#   窓枠を変更しない方式へ変更。その他は v2.6 から無変更。詳細は仕様書 §26。
#
# v2.6での変更点:
# - versionCode 18 / versionName 2.6
# - 成果物は ~/workspace/your_files/myuchan_mascot_v26.apk（旧バージョンのファイルは残す）
# - 幽霊化の恒常対策として単一窓アーキテクチャへ移行（表示窓をタッチ可能にし、
#   表示スタック・判定ビュー・吹き出しを同居。吹き出し表示時は窓を上方向へ拡張し
#   論理座標を固定して本体が動かないようにする）。診断セクション（トグルA〜D・
#   透明度チェーン読み出し）は削除。詳細は仕様書 §25。
#
# v2.5.5での変更点:
# - versionCode 17 / versionName 2.5.5
# - 成果物は ~/workspace/your_files/myuchan_mascot_v255.apk（旧バージョンのファイルは残す）
# - 幽霊化の切り分け第2弾: 設定⑫に診断トグルD「単一窓モード」を追加（ONで窓を
#   表示窓1つだけ＋待機レイヤー1枚の構成に作り替え、ドラッグのみ可能）。
#   透明度チェーン読み出しに判定窓の LayoutParams・各ビューの layerType /
#   isHardwareAccelerated・表示窓の flags 主要ビットを追加。通常動作は無変更。
#
# v2.5.4での変更点:
# - versionCode 16 / versionName 2.5.4
# - 成果物は ~/workspace/your_files/myuchan_mascot_v254.apk（旧バージョンのファイルは残す）
# - 幽霊化の切り分け専用: 設定⑫に診断トグル3種（フェード/モーション/抑制の個別無効化、
#   初期値OFF）と「現在の透明度チェーン」読み出し表示を追加。通常動作は無変更。
#
# v2.5.3での変更点:
# - versionCode 15 / versionName 2.5.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v253.apk（旧バージョンのファイルは残す）
# - コード変更なし。統一キャンバス＋ピンポン素材を、色が正常な修正版へ差し替え
#   （v2.5.2 同梱素材は加工ミスで RGB が全ゼロだった）
#
# v2.5での変更点:
# - versionCode 14 / versionName 2.5.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v252.apk（旧バージョンのファイルは残す）
#
# - versionCode 13 / versionName 2.5.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v251.apk（旧バージョンのファイルは残す）
#
# - versionCode 12 / versionName 2.5.0
# - 成果物は ~/workspace/your_files/myuchan_mascot_v25.apk（旧バージョンのファイルは残す）
#
# v2.4.5での変更点:
# - versionCode 11 / versionName 2.4.5
# - 成果物は ~/workspace/your_files/myuchan_mascot_v245.apk（旧バージョンのファイルは残す）
#
# v2.4.4での変更点:
# - versionCode 10 / versionName 2.4.4
# - 成果物は ~/workspace/your_files/myuchan_mascot_v244.apk（旧バージョンのファイルは残す）
#
# v2.4.3での変更点:
# - versionCode 9 / versionName 2.4.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v243.apk（旧バージョンのファイルは残す）
#
# v2.4.2での変更点:
# - versionCode 8 / versionName 2.4.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v242.apk（旧バージョンのファイルは残す）
#
# v2.4.1での変更点:
# - versionCode 7 / versionName 2.4.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v241.apk（旧バージョンのファイルは残す）
#
# v2.4での変更点:
# - versionCode 6 / versionName 2.4
# - 成果物は ~/workspace/your_files/myuchan_mascot_v24.apk（旧バージョンのファイルは残す）
#
# v2.3での変更点:
# - versionCode 5 / versionName 2.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v23.apk（v1/v2/v2.1/v2.2 ファイルは残す）
#
# v2.2での変更点:
# - versionCode 4 / versionName 2.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v22.apk（v1/v2/v2.1 ファイルは残す）
#
# v2.1での変更点:
# - versionCode 3 / versionName 2.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v21.apk（v1/v2 ファイルは残す）
#
# v2での変更点:
# - versionCode 2 / versionName 2.0
# - 署名鍵は manual-build の外（~/workspace/mascot-apk/debug.keystore）に恒久保管し、
#   ビルドのたびに作り直さない。これにより v1 と同一署名になり、上書きインストールできる。
#   ※ manual-build/debug.keystore は v1 ビルド時の生成物。恒久鍵はそこからコピーしたもの。
#   ※ 鍵を失うと上書きインストールできなくなるので、debug.keystore は絶対に消さないこと。
# - （v2当時）成果物は ~/workspace/your_files/myuchan_mascot_v2.apk（v1 ファイルは残す）
set -e
export JAVA_HOME=~/workspace/mascot-apk/toolchain/jdk-17.0.21+9
export PATH=$JAVA_HOME/bin:$PATH
TC=~/workspace/mascot-apk/toolchain
SDK=$TC/android-sdk
BT=$SDK/build-tools/34.0.0
ANDROID_JAR=$SDK/platforms/android-34/android.jar
PROJ=~/workspace/mascot-apk/slim_work/proj
OUT=$PROJ/manual-build
SRC=$PROJ/app/src/main
KEYSTORE=~/workspace/mascot-apk/debug.keystore

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/rclasses"

# 1. リソース compile + link（R.java生成、未署名APK）
# v2.4: res.zip を -R（オーバーレイ）ではなく通常入力として渡す。
# オーバーレイ扱いだと values の文字列リソースが「既存リソースの上書きでない」と
# 弾かれるため（v2.4 で strings.xml を追加したことで顕在化）。ベースのリソースは
# この res だけなので、通常入力で等価にリンクできる。
$BT/aapt2 compile --dir "$SRC/res" -o "$OUT/res.zip"
$BT/aapt2 link -o "$OUT/app-unsigned.apk" -I "$ANDROID_JAR" \
  --manifest "$SRC/AndroidManifest.xml" "$OUT/res.zip" \
  --java "$OUT/gen" --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 26 --version-name 3.4

# 2. Kotlinコンパイル（R.javaはシンボル解決用に渡すだけ）
$TC/kotlinc/bin/kotlinc "$SRC/java/jp/hiromu/myuchan/mascot/"*.kt \
  "$OUT/gen/jp/hiromu/myuchan/mascot/R.java" \
  -cp "$ANDROID_JAR" -include-runtime -d "$OUT/app-classes.jar"

# 3. R.javaのバイトコードをマージ
# v2.4: -encoding UTF-8 を明示する。文字列リソース（日本語の説明文）を追加したことで
# R.java に日本語コメントが含まれるようになり、環境のデフォルト文字コード
# （US-ASCII 等）では javac が unmappable character で失敗するため。
javac -encoding UTF-8 -cp "$ANDROID_JAR" -d "$OUT/rclasses" "$OUT/gen/jp/hiromu/myuchan/mascot/R.java"
(cd "$OUT/rclasses" && jar uf "$OUT/app-classes.jar" .)

# 4. dex化
$BT/d8 --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" "$OUT/app-classes.jar"

# 5. APKへdexを組み込み、整列、デバッグ署名（恒久鍵を使用）
cp "$OUT/app-unsigned.apk" "$OUT/app-with-dex.apk"
(cd "$OUT/dex" && jar uf "$OUT/app-with-dex.apk" classes.dex)
$BT/zipalign -f 4 "$OUT/app-with-dex.apk" "$OUT/app-aligned.apk"
if [ ! -f "$KEYSTORE" ]; then
  echo "ERROR: 恒久キーストア $KEYSTORE がありません。" >&2
  echo "v1と署名が変わり上書きインストールできなくなるため、ビルドを中止します。" >&2
  echo "manual-build/debug.keystore が残っていれば、それを上記パスへコピーしてください。" >&2
  exit 1
fi
$BT/apksigner sign --ks "$KEYSTORE" --ks-pass pass:android \
  --key-pass pass:android --out "$OUT/myuchan_mascot_v34_slim.apk" "$OUT/app-aligned.apk"

$BT/apksigner verify "$OUT/myuchan_mascot_v34_slim.apk"
cp "$OUT/myuchan_mascot_v34_slim.apk" ~/workspace/your_files/myuchan_mascot_v34_slim.apk
ls -la ~/workspace/your_files/myuchan_mascot_v34_slim.apk
echo "BUILD OK (v3.4)"
