#!/bin/sh
set -eu
cd "$(dirname "$0")"
D=$(mktemp -d)
export ANDROID_HOME=/root/android/sdk
cp -R *.gradle gradle.properties AndroidManifest.xml src res assets "$D/"
(cd "$D" && /root/gradle-8.14/bin/gradle --console plain assembleRelease)
A=/root/armtools35/build-tools
S=$ANDROID_HOME/build-tools/35.0.0/lib/apksigner.jar
K=/root/.android/jijian-debug.p12
java -jar "$S" sign --ks "$K" --ks-pass env:DEBUG_STORE_PASS --out "$D/test.apk" "$D/build/outputs/apk/release/Jijian-release-unsigned.apk"
java -jar "$S" verify --verbose "$D/test.apk"
"$A/aapt2" dump badging "$D/test.apk" | head -10
cp "$D/test.apk" 极简输入法-0.28.apk
sha256sum 极简输入法-0.28.apk
