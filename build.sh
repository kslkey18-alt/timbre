#!/usr/bin/env bash
# Two ways to build, both on Linux with JDK 17 or 21 and zip.
#
#  1. Google's SDK: install platforms;android-37.0 and build-tools;37.0.0 with
#     sdkmanager and set ANDROID_HOME.
#  2. Free tools only: apt install aapt dalvik-exchange zipalign apksigner, and
#     take two jars of org.robolectric:android-all from Maven Central:
#       ANDROID_JAR  17-robolectric-16653203   classes of Android 17
#       RES_JAR      14-robolectric-10818077   resource table that this aapt2 can read
#     dx knows no lambdas, so the sources use none.
set -euo pipefail
cd "$(dirname "$0")"
umask 077
export LC_ALL=C.UTF-8 TZ=UTC
tools="${TIMBRE_TOOLS:-$PWD/../aurora-tools}"
if [[ -n "${ANDROID_JAR:-}" ]]; then
  platform="$ANDROID_JAR"
  res="${RES_JAR:-$ANDROID_JAR}"
  aapt2=aapt2 zipalign=zipalign apksigner=apksigner
else
  sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
  if [[ -x "$tools/sdk37/build-tools/37.0.0/aapt2" ]]; then sdk="$tools/sdk37"; fi
  platform="$sdk/platforms/android-37.0/android.jar"
  if [[ ! -f "$platform" ]]; then platform="$sdk/platforms/android-37/android.jar"; fi
  bt="$sdk/build-tools/37.0.0"
  if [[ ! -f "$platform" || ! -x "$bt/aapt2" ]]; then
    echo 'No Android 37 SDK found. See the two ways at the top of build.sh.' >&2
    exit 1
  fi
  res="$platform"
  aapt2="$bt/aapt2" zipalign="$bt/zipalign" apksigner="$bt/apksigner"
fi
mkdir -p build "$tools"
work=$(mktemp -d "$PWD/build/.apk-XXXXXXXX")
trap 'rm -r -- "$work"' EXIT
mkdir -p "$work"/{gen,classes,dex}
"$aapt2" compile --dir res -o "$work/res.zip"
"$aapt2" link -I "$res" --manifest AndroidManifest.xml \
  --min-sdk-version 28 --target-sdk-version 37 --java "$work/gen" \
  -o "$work/app.apk" "$work/res.zip"
mapfile -d '' files < <(find src "$work/gen" -type f -name '*.java' -print0 | sort -z)
# The Maven jar leaves out a few java.lang annotations, so there the JDK fills in.
scope=(-bootclasspath "$platform")
if [[ -n "${ANDROID_JAR:-}" ]]; then scope=(-classpath "$platform"); fi
javac -encoding UTF-8 -source 8 -target 8 -nowarn -Xlint:-options -g:none "${scope[@]}" -d "$work/classes" "${files[@]}"
jar cf "$work/classes.jar" -C "$work/classes" .
if [[ -n "${ANDROID_JAR:-}" ]]; then
  dalvik-exchange --dex --min-sdk-version=28 --output="$work/dex/classes.dex" "$work/classes.jar"
else
  "$bt/d8" --release --min-api 28 --lib "$platform" --output "$work/dex" "$work/classes.jar"
fi
(cd "$work/dex" && touch -t 200801010000 classes*.dex && zip -Xq ../app.apk classes*.dex)
"$zipalign" -f 4 "$work/app.apk" "$work/aligned.apk"

# The key decides whether a build can replace the installed app. Keep it, and
# keep it private. It is never part of the source package.
ks="$tools/timbre.p12"
pw="$tools/timbre.pass"
if [[ ! -e "$ks" && ! -e "$pw" ]]; then
  head -c 32 /dev/urandom | base64 > "$pw"
  keytool -genkeypair -keystore "$ks" -storetype PKCS12 -storepass:file "$pw" \
    -alias timbre -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=Timbre local build'
fi
"$apksigner" sign --ks "$ks" --ks-key-alias timbre --ks-pass "file:$pw" \
  --v4-signing-enabled false --out "$work/Timbre.apk" "$work/aligned.apk"
"$apksigner" verify --verbose --print-certs "$work/Timbre.apk"
"$zipalign" -c 4 "$work/Timbre.apk"
mv -f "$work/Timbre.apk" build/Timbre.apk
sha256sum build/Timbre.apk
