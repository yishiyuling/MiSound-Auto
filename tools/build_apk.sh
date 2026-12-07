#!/usr/bin/env bash
# 用最小工具链手工构建 APK（无需 Android Studio / Gradle）
# 依赖：JDK 17、android.jar、aapt2、d8、zipalign、apksigner、kotlinc(embeddable)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TC="$ROOT/../.toolchain"
APP="$ROOT/app/src/main"
BUILD="$ROOT/build"
OUT="$ROOT/out"
VERSION_NAME="0.20.0"
VERSION_CODE=31

JAVA_BIN="/c/PROGRAM FILES/MICROSOFT/JDK-17.0.14.7-HOTSPOT/bin"
JAVAC="$JAVA_BIN/javac.exe"
JAVA="$JAVA_BIN/java.exe"

ANDROID_JAR="$TC/sdk/platforms/android-35/android.jar"
BUILD_TOOLS="$TC/sdk/build-tools/34.0.0"
AAPT2="$BUILD_TOOLS/aapt2.exe"
ZIPALIGN="$BUILD_TOOLS/zipalign.exe"
D8_JAR="$BUILD_TOOLS/lib/d8.jar"
APKSIGNER_JAR="$BUILD_TOOLS/lib/apksigner.jar"
API82="$TC/api-82.jar"
STDLIB="$TC/kotlin-stdlib.jar"
KOTLINC_DIR="$TC/lib"
# 通配 classpath 含 *，MSYS 不会自动转换为 Windows 路径，必须手动转
KOTLINC_CP="$(cygpath -w "$KOTLINC_DIR")/*"

for f in "$AAPT2" "$ZIPALIGN" "$D8_JAR" "$APKSIGNER_JAR" "$API82" "$STDLIB" "$ANDROID_JAR"; do
  [ -f "$f" ] || { echo "缺少依赖: $f"; exit 1; }
done

rm -rf "$BUILD" "$OUT"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/kt" "$BUILD/dex" "$OUT"

echo "== 1/8 生成带 package 的 manifest（AGP 路径的源文件里不能有 package 属性）"
mkdir -p "$BUILD/manifest"
python - "$APP/AndroidManifest.xml" "$BUILD/manifest/AndroidManifest.xml" <<'PY'
import sys, re
src, dst = sys.argv[1], sys.argv[2]
s = open(src, encoding='utf-8').read()
s = s.replace('<manifest xmlns:android="http://schemas.android.com/apk/res/android">',
              '<manifest xmlns:android="http://schemas.android.com/apk/res/android"\n    package="com.hyperfix.misoundx">', 1)
open(dst, 'w', encoding='utf-8').write(s)
PY

echo "== 2/8 编译资源"
"$AAPT2" compile --dir "$APP/res" -o "$BUILD/res.zip"

echo "== 3/8 链接资源（生成 base.apk 与 R.java）"
"$AAPT2" link \
  -o "$BUILD/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$BUILD/manifest/AndroidManifest.xml" \
  -R "$BUILD/res.zip" \
  -A "$APP/assets" \
  --java "$BUILD/gen" \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  --auto-add-overlay

echo "== 4/8 编译 R.java（纯常量，不依赖 android.jar）"
mapfile -t RJAVA < <(find "$BUILD/gen" -name '*.java')
"$JAVAC" -encoding UTF-8 -nowarn -source 17 -target 17 \
  -d "$BUILD/classes" "${RJAVA[@]}"

echo "== 5/8 编译 Kotlin"
mapfile -t KTS < <(find "$APP/java" -name '*.kt')
# 分号拼起来的 -classpath 同样不会被 MSYS 自动转换，逐段 cygpath
KT_CP="$(cygpath -w "$ANDROID_JAR");$(cygpath -w "$API82");$(cygpath -w "$STDLIB");$(cygpath -w "$BUILD/classes")"
"$JAVA" -Xmx2g -cp "$KOTLINC_CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib -no-reflect -jvm-target 17 -nowarn \
  -classpath "$KT_CP" \
  -d "$BUILD/kt" "${KTS[@]}"

echo "== 6/8 dex（含 kotlin-stdlib）"
mapfile -t CLS < <(find "$BUILD/classes" "$BUILD/kt" -name '*.class')
"$JAVA" -Xmx2g -cp "$D8_JAR" com.android.tools.r8.D8 \
  --release --min-api 26 --lib "$ANDROID_JAR" \
  --output "$BUILD/dex" \
  "${CLS[@]}" "$STDLIB"

echo "== 7/8 打包 + 对齐"
python "$ROOT/tools/add_dex.py" "$BUILD/base.apk" "$BUILD/dex/classes.dex" "$BUILD/unsigned.apk"
"$ZIPALIGN" -p 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"

echo "== 8/8 签名（debug keystore，v1+v2+v3）"
KS="$HOME/.android/debug.keystore"
[ -f "$KS" ] || { echo "未找到 debug.keystore"; exit 1; }
"$JAVA" -cp "$APKSIGNER_JAR" com.android.apksigner.ApkSignerTool sign \
  --ks "$KS" --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT/MiSound-Auto-$VERSION_NAME.apk" "$BUILD/aligned.apk"

"$JAVA" -cp "$APKSIGNER_JAR" com.android.apksigner.ApkSignerTool verify --verbose "$OUT/MiSound-Auto-$VERSION_NAME.apk" | head -8
echo
"$AAPT2" dump badging "$OUT/MiSound-Auto-$VERSION_NAME.apk" | head -6
echo
ls -lh "$OUT/MiSound-Auto-$VERSION_NAME.apk"
