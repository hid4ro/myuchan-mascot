#!/bin/bash
# 通知テスト（jp.hiromu.myuchan.notice）手動ビルドスクリプト
# みゅーちゃん常駐の build-manual.sh と同じ等価パイプライン
# （aapt2 / kotlinc / d8 / zipalign / apksigner を直接使用）。
# 署名は常駐アプリと同じ恒久鍵 ~/workspace/mascot-apk/debug.keystore を使う。
# 成果物: ~/workspace/mascot-apk/notice-poster/notice-poster.apk
set -e
export JAVA_HOME=~/workspace/mascot-apk/toolchain/jdk-17.0.21+9
export PATH=$JAVA_HOME/bin:$PATH
TC=~/workspace/mascot-apk/toolchain
SDK=$TC/android-sdk
BT=$SDK/build-tools/34.0.0
ANDROID_JAR=$SDK/platforms/android-34/android.jar
PROJ=~/workspace/mascot-apk/notice-poster
OUT=$PROJ/manual-build
SRC=$PROJ/app/src/main
KEYSTORE=~/workspace/mascot-apk/debug.keystore

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/rclasses"

# 1. リソース compile + link（R.java生成、未署名APK）
$BT/aapt2 compile --dir "$SRC/res" -o "$OUT/res.zip"
$BT/aapt2 link -o "$OUT/app-unsigned.apk" -I "$ANDROID_JAR" \
  --manifest "$SRC/AndroidManifest.xml" "$OUT/res.zip" \
  --java "$OUT/gen" --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0

# 2. Kotlinコンパイル（R.javaはシンボル解決用に渡すだけ）
$TC/kotlinc/bin/kotlinc "$SRC/java/jp/hiromu/myuchan/notice/"*.kt \
  "$OUT/gen/jp/hiromu/myuchan/notice/R.java" \
  -cp "$ANDROID_JAR" -include-runtime -d "$OUT/app-classes.jar"

# 3. R.javaのバイトコードをマージ
javac -encoding UTF-8 -cp "$ANDROID_JAR" -d "$OUT/rclasses" "$OUT/gen/jp/hiromu/myuchan/notice/R.java"
(cd "$OUT/rclasses" && jar uf "$OUT/app-classes.jar" .)

# 4. dex化
$BT/d8 --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" "$OUT/app-classes.jar"

# 5. APKへdexを組み込み、整列、デバッグ署名（恒久鍵を使用）
cp "$OUT/app-unsigned.apk" "$OUT/app-with-dex.apk"
(cd "$OUT/dex" && jar uf "$OUT/app-with-dex.apk" classes.dex)
$BT/zipalign -f 4 "$OUT/app-with-dex.apk" "$OUT/app-aligned.apk"
if [ ! -f "$KEYSTORE" ]; then
  echo "ERROR: 恒久キーストア $KEYSTORE がありません。ビルドを中止します。" >&2
  exit 1
fi
$BT/apksigner sign --ks "$KEYSTORE" --ks-pass pass:android \
  --key-pass pass:android --out "$PROJ/notice-poster.apk" "$OUT/app-aligned.apk"

$BT/apksigner verify "$PROJ/notice-poster.apk"
ls -la "$PROJ/notice-poster.apk"
echo "BUILD OK (notice-poster v1.0)"
