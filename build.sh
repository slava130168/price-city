#!/usr/bin/env bash
set -euo pipefail

# Builds price-city.apk without Gradle, using Android SDK build-tools directly.
# Requires: JDK 17, ANDROID_HOME with platforms;android-34 and build-tools;34.0.0

BT="$ANDROID_HOME/build-tools/34.0.0"
PLATFORM="$ANDROID_HOME/platforms/android-34/android.jar"

rm -rf build
mkdir -p build/compiled build/classes build/dex

"$BT/aapt2" compile --dir res -o build/compiled/res.zip
"$BT/aapt2" link -o build/app-unsigned.apk -I "$PLATFORM" \
  --manifest AndroidManifest.xml -A assets build/compiled/res.zip

javac -encoding UTF-8 -source 17 -target 17 -cp "$PLATFORM" -d build/classes \
  src/com/slava/pricecity/MainActivity.java

"$BT/d8" --lib "$PLATFORM" --output build/dex build/classes/com/slava/pricecity/*.class
(cd build/dex && zip -q ../app-unsigned.apk classes.dex)

"$BT/zipalign" -f 4 build/app-unsigned.apk build/app-aligned.apk

if [ ! -f release.keystore ]; then
  keytool -genkeypair -keystore release.keystore -alias pricecity \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass pricecity123 -keypass pricecity123 \
    -dname "CN=PriceCity, O=Slava, C=IL"
fi

"$BT/apksigner" sign --ks release.keystore \
  --ks-pass pass:pricecity123 --key-pass pass:pricecity123 \
  --out price-city.apk build/app-aligned.apk

"$BT/apksigner" verify price-city.apk
echo "Built price-city.apk"
