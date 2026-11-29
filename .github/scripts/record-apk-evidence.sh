#!/usr/bin/env bash
set -euo pipefail

apk=${1:?APK file is required}
output=${2:?Evidence directory is required}
expected_head=${3:?Exact source SHA is required}
sdk=${ANDROID_HOME:?Android SDK is required}/build-tools/35.0.0

head=$(git rev-parse HEAD)
test "$head" = "$expected_head"
mkdir -p "$output"
"$sdk/aapt" dump badging "$apk" > "$output/APK_BADGING.txt"
"$sdk/aapt" dump permissions "$apk" > "$output/APK_PERMISSIONS.txt"
"$sdk/apksigner" verify --print-certs "$apk" |
  awk '/^Signer #[0-9]+ certificate SHA-256 digest: / { print $NF }' > "$output/APK_SIGNER_SHA256"
test -s "$output/APK_SIGNER_SHA256"

grep -Fq "package: name='com.cyclone.open'" "$output/APK_BADGING.txt"
grep -Fxq "sdkVersion:'33'" "$output/APK_BADGING.txt"
unzip -p "$apk" assets/Cyclone-Cloak-MIT.txt | cmp - docs/licenses/Cyclone-Cloak-MIT.txt
printf '%s\n' "$head" > "$output/SOURCE_SHA"
sha256sum -- "$apk" | awk '{print $1}' > "$output/APK_SHA256"
if [[ -n ${CYCLONE_OPEN_CI_KEYSTORE:-} ]]; then
  printf '%s\n' OWNER_CI_KEY > "$output/SIGNING_SCOPE"
else
  printf '%s\n' TEST_BUILD_KEY > "$output/SIGNING_SCOPE"
fi
printf '%s\n' NOT_RUN > "$output/GUEST_EXECUTION"
