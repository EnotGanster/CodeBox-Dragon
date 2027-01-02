#!/bin/bash
set -euo pipefail
: "${ANDROID_JAR:?Set ANDROID_JAR and put Android build-tools on PATH}"
root=$(cd "$(dirname "$0")/.." && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
if [[ -n "${APKSIG_JAR:-}" ]]; then cp "$APKSIG_JAR" apksig.jar; else curl -fsSL https://dl.google.com/dl/android/maven2/com/android/tools/build/apksig/8.7.3/apksig-8.7.3.jar -o apksig.jar; fi
echo "c070ed1394629d74641aa0906f60b2ffa1ee77e6366a1f93437f59717b1aeb89  apksig.jar" | sha256sum -c -
if [[ -n "${FIXTURES:-}" ]]; then cp "$FIXTURES/asm.jar" .; else curl -fsSL https://repo.maven.apache.org/maven2/org/ow2/asm/asm/9.7.1/asm-9.7.1.jar -o asm.jar; fi
echo "8cadd43ac5eb6d09de05faecca38b917a040bb9139c7edeb4cc81c740b713281  asm.jar" | sha256sum -c -
if [[ -n "${FIXTURES:-}" ]]; then cp "$FIXTURES/hostecj.jar" .; else curl -fsSL https://repo.maven.apache.org/maven2/org/eclipse/jdt/ecj/3.38.0/ecj-3.38.0.jar -o hostecj.jar; fi
echo "97c566b120009c203a2fc8b291f4a9adbc171cf1ccb70f06f6b4e1828c00ce8e  hostecj.jar" | sha256sum -c -
mkdir -p classes app/src/main/jniLibs/arm64-v8a app/libs dex one two assets Sample
cp "$root/app/src/main/jniLibs/arm64-v8a/libaapt2.so" app/src/main/jniLibs/arm64-v8a/libprobe.so
echo test >assets/probe.txt
printf 'minSdk = 26\ntargetSdk = 34\ncompileSdk = 35\n' >app/build.gradle.kts
echo '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="test.dragon" android:versionCode="1"><uses-sdk android:minSdkVersion="26"/><application/></manifest>' >AndroidManifest.xml
for format in res proto; do
    flags=()
    if [ "$format" = proto ]; then flags+=(--proto-format); fi
    aapt2 link -I "$ANDROID_JAR" --manifest AndroidManifest.xml -A assets --target-sdk-version 34 "${flags[@]}" -o "$format.apk"
done
echo 'class First {}' >First.java
echo 'class Second {}' >Second.java
javac --release 8 First.java Second.java
jar cf app/libs/test.jar Second.class
d8 --min-api 26 --output one First.class
d8 --min-api 26 --output two app/libs/test.jar
cp one/classes.dex dex/classes.dex
cp two/classes.dex dex/classes2.dex
keytool -genkeypair -alias test -storetype PKCS12 -keyalg RSA -keystore test.p12 -storepass android -dname CN=Test -validity 10
javac --release 17 -encoding UTF-8 -cp "$ANDROID_JAR:apksig.jar:asm.jar:hostecj.jar" -d classes $(find "$root/app/src/main/java" "$root/tests" -name '*.java' ! -path '*/tests/rc5/PackageTest.java')
cat "$root"/app/src/main/res/raw/dragon_tool_d8*.bin > d8.jar
if [[ -n "${CARD_AAR:-}" ]]; then cp "$CARD_AAR" card.aar; else curl -fsSL https://dl.google.com/dl/android/maven2/androidx/cardview/cardview/1.0.0/cardview-1.0.0.aar -o card.aar; fi
echo "1193c04c22a3d6b5946dae9f4e8c59d6adde6a71b6bd5d87fb99d82dda1afec7  card.aar" | sha256sum -c -
if [[ -n "${STARTUP_AAR:-}" ]]; then cp "$STARTUP_AAR" startup.aar; else curl -fsSL https://dl.google.com/dl/android/maven2/androidx/startup/startup-runtime/1.1.1/startup-runtime-1.1.1.aar -o startup.aar; fi
echo "e0a6329a371262fe4c450372b70fdaf33b769ef6917094723787cfce896b1dd3  startup.aar" | sha256sum -c -
if [[ -n "${FIXTURES:-}" ]]; then cp "$FIXTURES/startup.pom" .; else curl -fsSL https://dl.google.com/dl/android/maven2/androidx/startup/startup-runtime/1.1.1/startup-runtime-1.1.1.pom -o startup.pom; fi
echo "f4114b5c6859bb1bc3caf281cb6d6f25998fa7f7292c64ceaea74a93210e746b  startup.pom" | sha256sum -c -
if [[ -n "${FIXTURES:-}" ]]; then cp "$FIXTURES/annotation-1.1.0.pom" .; else curl -fsSL https://dl.google.com/dl/android/maven2/androidx/annotation/annotation/1.1.0/annotation-1.1.0.pom -o annotation-1.1.0.pom; fi
echo "2e9372ba7780ef44952adbf86b66e1f08682c1e5277c926185f6564a13799efe  annotation-1.1.0.pom" | sha256sum -c -
if [[ -n "${FIXTURES:-}" ]]; then cp "$FIXTURES/annotation-1.1.0.jar" .; else curl -fsSL https://dl.google.com/dl/android/maven2/androidx/annotation/annotation/1.1.0/annotation-1.1.0.jar -o annotation-1.1.0.jar; fi
echo "d38d63edb30f1467818d50aaf05f8a692dea8b31392a049bfa991b159ad5b692  annotation-1.1.0.jar" | sha256sum -c -
if [[ -n "${FIXTURES:-}" ]]; then cp "$FIXTURES/tracing-1.0.0.pom" .; else curl -fsSL https://dl.google.com/dl/android/maven2/androidx/tracing/tracing/1.0.0/tracing-1.0.0.pom -o tracing-1.0.0.pom; fi
echo "cd0299a90d4720d78f1cfb5ff7505f4dbc1a70d05fe23fd9f4d4b77ea59ca05e  tracing-1.0.0.pom" | sha256sum -c -
if [[ -n "${FIXTURES:-}" ]]; then cp "$FIXTURES/tracing-1.0.0.aar" .; else curl -fsSL https://dl.google.com/dl/android/maven2/androidx/tracing/tracing/1.0.0/tracing-1.0.0.aar -o tracing-1.0.0.aar; fi
echo "07b8b6139665b884a162eccf97891ca50f7f56831233bf25168ae04f7b568612  tracing-1.0.0.aar" | sha256sum -c -
java -Xmx24m -ea -cp classes com.example.codeboxtest.DiagnosticsTest
for test in PortableTest VersionTest HealthTest WorkPolicyTest EngineTest IncrementalTest RecoveryTest GitHubTest RemoteTest DependencyTest MavenTest AarTest PackageTest; do
    java -ea -cp "classes:$ANDROID_JAR:apksig.jar:asm.jar:hostecj.jar:d8.jar" "com.example.codeboxtest.$test" "$ANDROID_JAR" "$(command -v aapt2)"
done
for type in PKCS12 JKS; do
    keytool -list -keystore "$type.key" -storetype "$type" -storepass test-0123456789 -alias dragon >/dev/null
    apksigner sign --ks "$type.key" --ks-type "$type" --ks-pass pass:test-0123456789 --out "$type.apk" unsigned.apk
    apksigner verify "$type.apk"
done
aapt dump badging versions.apk | grep "versionCode='42'"
apksigner verify --min-sdk-version 21 --verbose test.apk
zipalign -c -P 16 4 test.apk
jarsigner -verify test.aab
if [[ -n "${BUNDLETOOL_JAR:-}" ]]; then
    java -jar "$BUNDLETOOL_JAR" validate --bundle=test.aab
    java -jar "$BUNDLETOOL_JAR" build-apks --bundle=test.aab --output=test.apks --mode=universal --ks=test.p12 --ks-key-alias=test --ks-pass=pass:android --key-pass=pass:android
    unzip -p test.apks universal.apk > universal.apk
    apksigner verify --verbose universal.apk
    unzip -Z1 universal.apk | grep -Fx classes2.dex
    unzip -Z1 universal.apk | grep -Fx assets/probe.txt
    unzip -Z1 universal.apk | grep -Fx lib/arm64-v8a/libprobe.so
    echo "PASS bundletool validate and universal APK"
fi
