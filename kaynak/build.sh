#!/bin/bash
# Kullanım: ANDROID_HOME, KEY (jks) ve PASS tanımlı olmalı
set -e
cd "$(dirname "$0")"
B=$ANDROID_HOME/build-tools/35.0.0; J=$ANDROID_HOME/platforms/android-34/android.jar
V=$(grep -o 'versionName="[^"]*' AndroidManifest.xml | cut -d'"' -f2)
rm -rf out; mkdir -p out/gen out/cls out/dex
$B/aapt2 compile --dir res -o out/res.zip
$B/aapt2 link -o out/a.apk -I $J --manifest AndroidManifest.xml --java out/gen out/res.zip --auto-add-overlay
javac -encoding UTF-8 -source 11 -target 11 -Xlint:-options -nowarn -cp $J -d out/cls $(find src out/gen -name '*.java')
$B/d8 --release --min-api 26 --lib $J --output out/dex $(find out/cls -name '*.class')
(cd out/dex && zip -q ../a.apk classes.dex)
$B/zipalign -f 4 out/a.apk out/b.apk
$B/apksigner sign --ks "$KEY" --ks-pass pass:"$PASS" --out "Yazicim-$V.apk" out/b.apk
$B/apksigner verify "Yazicim-$V.apk" && ls -la "Yazicim-$V.apk"
