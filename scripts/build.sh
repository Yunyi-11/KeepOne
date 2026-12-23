#!/bin/bash
set -euo pipefail
PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
: "${PHOTO_JAVA_HOME:?Set PHOTO_JAVA_HOME to a JDK 17 directory}"
: "${PHOTO_ANDROID_JAR:?Set PHOTO_ANDROID_JAR to Android 35 android.jar}"
: "${PHOTO_BUILD_TOOLS:?Set PHOTO_BUILD_TOOLS to Android build tools 35.0.0}"
: "${PHOTO_KEYSTORE_PASS:?Set PHOTO_KEYSTORE_PASS to your signing keystore password}"
export JAVA_HOME="$PHOTO_JAVA_HOME"
export PATH="$JAVA_HOME/bin:$PATH"
cd "$PROJECT_DIR"
if [ ! -f signing/personal.jks ]; then
    echo '缺少 signing/personal.jks。需要原签名文件才能生成可覆盖升级的 APK。' >&2
    exit 1
fi
rm -rf build/classes build/generated build/dex
mkdir -p build/classes build/generated build/dex releases signing
"$PHOTO_BUILD_TOOLS/aapt2" compile --dir app/src/main/res -o build/resources.zip
"$PHOTO_BUILD_TOOLS/aapt2" link -o build/resources.apk -I "$PHOTO_ANDROID_JAR" --manifest app/src/main/AndroidManifest.xml --java build/generated --version-code 36 --version-name 1.0.0 --auto-add-overlay build/resources.zip
find app/src/main/java build/generated -name '*.java' > build/sources.txt
javac -encoding UTF-8 --release 8 -Xlint:unchecked -classpath "$PHOTO_ANDROID_JAR" -d build/classes @build/sources.txt
jar cf build/classes.jar -C build/classes .
"$PHOTO_BUILD_TOOLS/d8" --lib "$PHOTO_ANDROID_JAR" --min-api 30 --output build/dex build/classes.jar
cp build/resources.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes*.dex)
"$PHOTO_BUILD_TOOLS/zipalign" -f 4 build/unsigned.apk build/aligned.apk
"$PHOTO_BUILD_TOOLS/apksigner" sign --ks signing/personal.jks --ks-pass env:PHOTO_KEYSTORE_PASS --out releases/KeepOne-1.0.0.apk build/aligned.apk
"$PHOTO_BUILD_TOOLS/apksigner" verify --verbose releases/KeepOne-1.0.0.apk
"$PHOTO_BUILD_TOOLS/aapt2" dump badging releases/KeepOne-1.0.0.apk | head -12
