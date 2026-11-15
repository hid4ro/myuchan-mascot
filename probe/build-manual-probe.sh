#!/bin/bash
# OpacityProbe（不透明度診断専用アプリ）手動ビルドスクリプト
# 本体（みゅーちゃん常駐）の build-manual.sh と同じ手動パイプライン
# （aapt2 / kotlinc / d8 / zipalign / apksigner）を流用する。
# 署名鍵は本体と同一の恒久鍵 ~/workspace/mascot-apk/debug.keystore を使う。
set -e
export JAVA_HOME=~/workspace/mascot-apk/toolchain/jdk-17.0.21+9
export PATH=$JAVA_HOME/bin:$PATH
TC=~/workspace/mascot-apk/toolchain
SDK=$TC/android-sdk
BT=$SDK/build-tools/34.0.0
ANDROID_JAR=$SDK/platforms/android-34/android.jar
PROJ=~/workspace/mascot-apk/probe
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

# 2. Kotlinコンパイル
$TC/kotlinc/bin/kotlinc "$SRC/java/jp/hiromu/myuchan/opacityprobe/"*.kt \
  "$OUT/gen/jp/hiromu/myuchan/opacityprobe/R.java" \
  -cp "$ANDROID_JAR" -include-runtime -d "$OUT/app-classes.jar"

# 3. R.javaのバイトコードをマージ
javac -encoding UTF-8 -cp "$ANDROID_JAR" -d "$OUT/rclasses" "$OUT/gen/jp/hiromu/myuchan/opacityprobe/R.java"
(cd "$OUT/rclasses" && jar uf "$OUT/app-classes.jar" .)

# 4. dex化
$BT/d8 --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" "$OUT/app-classes.jar"

# 5. APKへdexを組み込み、整列、デバッグ署名（本体と同一の恒久鍵）
cp "$OUT/app-unsigned.apk" "$OUT/app-with-dex.apk"
(cd "$OUT/dex" && jar uf "$OUT/app-with-dex.apk" classes.dex)
$BT/zipalign -f 4 "$OUT/app-with-dex.apk" "$OUT/app-aligned.apk"
if [ ! -f "$KEYSTORE" ]; then
  echo "ERROR: 恒久キーストア $KEYSTORE がありません。ビルドを中止します。" >&2
  exit 1
fi
$BT/apksigner sign --ks "$KEYSTORE" --ks-pass pass:android \
  --key-pass pass:android --out "$OUT/opacity_probe.apk" "$OUT/app-aligned.apk"

$BT/apksigner verify "$OUT/opacity_probe.apk"
cp "$OUT/opacity_probe.apk" ~/workspace/your_files/opacity_probe.apk
ls -la ~/workspace/your_files/opacity_probe.apk
echo "BUILD OK (OpacityProbe v1.0)"
