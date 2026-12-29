#!/bin/bash
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
: "${ANDROID_JAR:?absolute path}" "${FIXTURES:?absolute path with asm.jar and apksig.jar}"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
mkdir runner gen classes dex
cp="runner:$ANDROID_JAR:$FIXTURES/*"
javac --release 8 -encoding UTF-8 -cp "$cp" -d runner $(find "$root/app/src/main/java" -name '*.java') "$root/tests/rc11/ProbeTest.java"
java -ea -cp "$cp" com.example.codeboxtest.ProbeTest
main=.dragon-check-0123456789abcdef0123456789abcdef/app/src/main
aapt2 compile --dir "$main/res" -o res.zip
aapt2 link --proto-format -I "$ANDROID_JAR" --manifest "$main/AndroidManifest.xml" --java gen -o proto.apk res.zip
javac -source 8 -target 8 -bootclasspath "$ANDROID_JAR:$(dirname "$(command -v d8)")/core-lambda-stubs.jar" -d classes $(find "$main/java" gen -name '*.java')
jar cf probe.jar -C classes .
d8 --min-api 26 --lib "$ANDROID_JAR" --output dex probe.jar
java -ea -cp "$cp" com.example.codeboxtest.ProbeTest pack
