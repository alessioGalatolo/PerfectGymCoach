#!/usr/bin/env bash
# Usage: build-signed.sh <version> [--sign-only]
# Builds, signs and checks the AAB (Play Store) and APK (GitHub) of both apps.
# --sign-only uses the files of the last Gradle build.
set -euo pipefail
source "$(dirname "$0")/common.sh"

version=${1:-}
valid_version "$version" || die "usage: build-signed.sh 1.2.3 [--sign-only]"
for m in app wear; do
    [[ $(version_name $m) == "$version" ]] || die "$m is at version $(version_name $m), not $version"
done
load_password || die "signing not set up: run setup-signing.sh"
check_key || die "keystore password is wrong or the key is not the published one"

sdk=${ANDROID_HOME:-$(sed -n 's/^sdk\.dir=//p' local.properties)}
tools=$(ls -d "$sdk"/build-tools/* | sort -V | tail -1)
OUT=${EF_OUT:-$ROOT}

if [[ ${2:-} != --sign-only ]]; then
    [[ -z $(git status --porcelain --untracked-files=no) ]] || die "uncommitted changes"
    # The password is not needed by Gradle (and its daemon would keep it).
    env -u EF_STORE_PASS ./gradlew :app:bundleRelease :app:assembleRelease :wear:bundleRelease :wear:assembleRelease
fi

# The manifest in a bundle is a protobuf: an attribute is its name, 0x1a, the length and the value.
aab_has() {
    unzip -p "$1" base/manifest/AndroidManifest.xml | LC_ALL=C grep -azP "$2\\x1a[\\x00-\\x7f]\\Q$3\\E[^0-9.]" > /dev/null
}

sign_module() {
    local m=$1 dir="$OUT/$1/release" name="ElevateFitness-v$version-$1-release" out badging
    mkdir -p "$dir"
    # Signed under another name, so that a file with the final name always passed all the checks.
    local aab="$dir/$name.aab.tmp" apk="$dir/$name.apk.tmp"
    rm -f "$dir/$name.aab" "$dir/$name.apk"

    "$tools/zipalign" -f -P 16 4 "$m/build/outputs/apk/release/$m-release-unsigned.apk" "$apk"
    "$tools/apksigner" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" --ks-pass env:EF_STORE_PASS \
        --v4-signing-enabled false "$apk"
    out=$("$tools/apksigner" verify --print-certs "$apk") || die "$m: APK signature not valid"
    grep -q "certificate SHA-256 digest: $CERT_SHA256" <<< "$out" || die "$m: APK signed with the wrong key"
    "$tools/zipalign" -c -P 16 4 "$apk" || die "$m: APK not aligned"
    badging=$("$tools/aapt2" dump badging "$apk" | sed -n 1p)
    [[ $badging == *"versionCode='$(version_code "$m")' versionName='$version'"* ]] || die "$m: wrong version in the APK: $badging"

    jarsigner -sigalg SHA256withRSA -digestalg SHA-256 -keystore "$KEYSTORE" -storepass:env EF_STORE_PASS \
        -signedjar "$aab" "$m/build/outputs/bundle/release/$m-release.aab" "$KEY_ALIAS" > /dev/null
    out=$(jarsigner -verify "$aab") || die "$m: AAB signature not valid"
    grep -q "jar verified" <<< "$out" || die "$m: AAB not signed"
    out=$(keytool -printcert -jarfile "$aab" | tr -d ': ' | tr A-F a-f)
    grep -q "$CERT_SHA256" <<< "$out" || die "$m: AAB signed with the wrong key"

    aab_has "$aab" versionName "$version" && aab_has "$aab" versionCode "$(version_code "$m")" \
        || die "$m: wrong version in the AAB, build it again without --sign-only"

    mv "$apk" "$dir/$name.apk"
    mv "$aab" "$dir/$name.aab"
    ls -lh "$dir/$name.apk" "$dir/$name.aab"
}

sign_module app & app_pid=$!
sign_module wear & wear_pid=$!
status=0
wait $app_pid || status=1
wait $wear_pid || status=1
[[ $status == 0 ]] || die "signing failed, see above"
echo "All files signed and checked."
