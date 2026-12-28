#!/bin/bash
# Host integration test. Provide asm.jar, apksig.jar and hostecj.jar in FIXTURES as for tests/run.sh.
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
jars=$(cd "${FIXTURES:?Set FIXTURES to the test dependency directory}" && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
for item in asm apksig hostecj; do cp "$jars/$item.jar" .; done
echo '97c566b120009c203a2fc8b291f4a9adbc171cf1ccb70f06f6b4e1828c00ce8e  hostecj.jar'|sha256sum -c -
python3 "$root/tests/self_zip.py" . offline.zip
raw="$root/app/src/main/res/raw"
cat "$raw"/dragon_tool_android*.bin > android.jar
cat "$raw"/dragon_tool_d8*.bin > d8.jar
mkdir runner
cp="$tmp/runner:$tmp/apksig.jar:$tmp/asm.jar:$tmp/hostecj.jar:$tmp/d8.jar:$tmp/android.jar"
javac --release 8 -encoding UTF-8 -cp "$cp" -d runner $(find "$root/app/src/main/java" -name '*.java') "$root/tests/SelfBuildTest.java"
java -Xmx256m -ea -cp "$cp" com.example.codeboxtest.SelfBuildTest offline.zip "$tmp/android.jar" "$(command -v aapt2)"
zipalign -c -P 16 4 self.apk
apksigner verify --min-sdk-version 21 --verbose self.apk
aapt dump badging self.apk > manifest.txt
grep "name='com.example.codeboxtest.selfbuild'" manifest.txt
mkdir strict
java -jar hostecj.jar -source 8 -target 8 -proc:none -encoding UTF-8 -bootclasspath android.jar -classpath ecj-symbols:asm.jar:apksig.jar -d strict $(find DragonSelf/app/src/main/java gen -name '*.java')
