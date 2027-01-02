#!/usr/bin/env bash
# Host regression suite. Optional argument is the signed APK to verify and extract.
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
: "${ANDROID_JAR:?Specify absolute path to SDK android.jar}"
: "${FIXTURES:?Directory containing hostecj.jar for the regression suite}"
apk=""
if [[ $# -gt 0 ]]; then apk="$(realpath "$1")"; fi
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
mkdir -p work
ln -s "$root/app" work/app
cd work
cp="$tmp/classes:$root/app/libs/*:$FIXTURES/hostecj.jar:$ANDROID_JAR"
mkdir -p "$tmp/classes"
javac --release 17 -encoding UTF-8 -cp "$cp" -d "$tmp/classes" $(find "$root/app/src/main/java" "$root/tests" -name '*.java' ! -path '*/tests/rc5/PackageTest.java')
run(){ java -ea -cp "$cp" "com.example.codeboxtest.$1" "${@:2}"; }
for test in ShelfTest PreviewTest ReviewTest Release43Test Release46Test StudioTest StatusTest UnifiedTest Studio25Test Incremental29Test Unified29Test BridgeTest CycleTest DashboardTest QueueTest DexCheckTest RetryTest SelectionTest; do
    run "$test"
done
if [[ -n "$apk" ]]; then
    run SignatureMatrix "$apk"
    run Release46Test "$apk"
fi
cd "$root"
python3 tests/v29/check_routes.py
python3 tests/v15/workflow_test.py
python3 tests/workflow_test.py
(cd bridge && PYTHONDONTWRITEBYTECODE=1 python3 -m unittest test_server)
