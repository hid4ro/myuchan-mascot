#!/bin/bash
# subtask 1753 検証用ビルド: build-manual.sh と同一の手順
# (aapt2 compile/link → kotlinc → javac R.java → d8 → zipalign →
# apksigner sign/verify → badging 照合）で、出力先だけ分離する。
# 目的はコンパイル・型チェックと APK 化の検証のみのため、納品物
# (~/workspace/your_files/ や app/manual-build/) へは書き込まない。
# OUT は manual-build-1753、APK 名は myuchan_mascot_v3936-subtask1753-dev.apk。
set -e
ROOT=$(cd "$(dirname "$0")" && pwd)
# toolchain と debug.keystore は共有の置き場 (~/workspace/mascot-apk) に
# あるため、この worktree に無い場合はそちらへフォールバックする
# (build-1748-test.sh 等のこの worktree の流儀に合わせた)。
TC=$ROOT/toolchain
[ -d "$TC" ] || TC=$HOME/workspace/mascot-apk/toolchain
export JAVA_HOME="$TC/jdk-17.0.21+9"
export PATH="$JAVA_HOME/bin:$PATH"
SDK=$TC/android-sdk
BT=$SDK/build-tools/34.0.0
ANDROID_JAR=$SDK/platforms/android-34/android.jar
PROJ=$ROOT/app
OUT=$PROJ/manual-build-1753
SRC=$PROJ/app/src/main
KEYSTORE=$ROOT/debug.keystore
[ -f "$KEYSTORE" ] || KEYSTORE=$HOME/workspace/mascot-apk/debug.keystore
VERSION_PROPS=$ROOT/version.properties
VERSION_CODE=$(grep -E '^versionCode=' "$VERSION_PROPS" | cut -d= -f2)
VERSION_NAME=$(grep -E '^versionName=' "$VERSION_PROPS" | cut -d= -f2)
OUT_APK_NAME=myuchan_mascot_v3936-subtask1753-dev.apk
echo "ビルド対象バージョン: versionCode=$VERSION_CODE versionName=$VERSION_NAME ($OUT_APK_NAME)"

MANIFEST=$ROOT/assets-manifest.sha256
(cd "$ROOT" && sha256sum -c --quiet "$MANIFEST")
echo "素材マニフェスト照合 OK（$(grep -c . "$MANIFEST") 件）"
MANIFEST_FILES=$(awk '{print $2}' "$MANIFEST" | LC_ALL=C sort)
ACTUAL_FILES=$(cd "$ROOT" && find app/app/src/main/res/drawable-nodpi -type f | LC_ALL=C sort)
if [ "$MANIFEST_FILES" != "$ACTUAL_FILES" ]; then
  echo "ERROR: drawable-nodpi のファイル一覧がマニフェストと一致しません。" >&2
  diff <(printf '%s\n' "$MANIFEST_FILES") <(printf '%s\n' "$ACTUAL_FILES") >&2 || true
  exit 1
fi
echo "素材ファイル一覧照合 OK（マニフェストと完全一致）"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/rclasses"

"$BT/aapt2" compile --dir "$SRC/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/app-unsigned.apk" -I "$ANDROID_JAR" \
  --manifest "$SRC/AndroidManifest.xml" "$OUT/res.zip" \
  --java "$OUT/gen" --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME"

# 注: kotlinc ラッパーの既定ヒープは -Xmx256M で、15,000行級の
# MascotService.kt の解析で Java heap space になる。kotlinc 呼び出し
# の直前にだけ 1024M へ上げる（他ツールには影響しない）。
JAVA_OPTS="-Xmx1024m -Xms256m" "$TC/kotlinc/bin/kotlinc" "$SRC/java/jp/hiromu/myuchan/mascot/"*.kt \
  "$OUT/gen/jp/hiromu/myuchan/mascot/R.java" \
  -cp "$ANDROID_JAR" -include-runtime -d "$OUT/app-classes.jar"

javac -encoding UTF-8 -cp "$ANDROID_JAR" -d "$OUT/rclasses" "$OUT/gen/jp/hiromu/myuchan/mascot/R.java"
(cd "$OUT/rclasses" && jar uf "$OUT/app-classes.jar" .)

"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" "$OUT/app-classes.jar"

cp "$OUT/app-unsigned.apk" "$OUT/app-with-dex.apk"
(cd "$OUT/dex" && jar uf "$OUT/app-with-dex.apk" classes.dex)
"$BT/zipalign" -f 4 "$OUT/app-with-dex.apk" "$OUT/app-aligned.apk"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android \
  --key-pass pass:android --out "$OUT/$OUT_APK_NAME" "$OUT/app-aligned.apk"
"$BT/apksigner" verify "$OUT/$OUT_APK_NAME"

BADGING=$("$BT/aapt2" dump badging "$OUT/$OUT_APK_NAME" | head -1)
echo "badging: $BADGING"
echo "$BADGING" | grep -q "versionCode='$VERSION_CODE'" || { echo "ERROR: versionCode 不一致" >&2; exit 1; }
echo "$BADGING" | grep -q "versionName='$VERSION_NAME'" || { echo "ERROR: versionName 不一致" >&2; exit 1; }
echo "バージョン照合 OK（versionCode=$VERSION_CODE / versionName=$VERSION_NAME）"
ls -la "$OUT/$OUT_APK_NAME"
sha256sum "$OUT/$OUT_APK_NAME"
echo "BUILD OK (subtask 1753, v$VERSION_NAME)"
