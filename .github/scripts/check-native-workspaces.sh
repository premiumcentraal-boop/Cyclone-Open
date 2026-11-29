#!/usr/bin/env bash
set -euo pipefail

adb=${1:?Path to the Android SDK adb is required}
reports=${2:?Report directory is required}
run_id=${3:?CI run ID is required}
app=com.cyclone.open
tests=com.cyclone.open.test
runner="$tests/androidx.test.runner.AndroidJUnitRunner"

[[ ${ANDROID_SERIAL:-} =~ ^emulator-[0-9]+$ ]]
[[ $("$adb" shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
[[ $run_id =~ ^[0-9]+-[0-9]+$ ]]
mkdir -p "$reports"
max_users=$("$adb" shell pm get-max-users | tr -d '\r')
printf '%s\n' "$max_users" > "$reports/emulator-capability.txt"
[[ $max_users =~ ([0-9]+)$ ]]
if (( BASH_REMATCH[1] < 2 )); then
  printf '%s\n' NOT_RUN_EMULATOR_SINGLE_USER > "$reports/native-result.txt"
  exit 0
fi

secondary=
cleanup() {
  if [[ -n $secondary ]]; then
    "$adb" shell am switch-user 0 >/dev/null 2>&1 || true
    "$adb" shell pm remove-user "$secondary" >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

switch_to() {
  local target=$1 deadline=$((SECONDS + 90))
  if [[ $("$adb" shell am get-current-user | tr -d '\r') != "$target" ]]; then
    "$adb" shell am switch-user "$target"
  fi
  while (( SECONDS < deadline )); do
    if [[ $("$adb" shell am get-current-user | tr -d '\r') == "$target" ]] &&
      [[ $("$adb" shell am get-started-user-state "$target" | tr -d '\r') == RUNNING_UNLOCKED ]]; then
      return 0
    fi
    sleep 2
  done
  return 1
}

verify() {
  local user=$1 phase=$2
  "$adb" shell am instrument --user "$user" -w -r \
    -e class "com.cyclone.open.core.NativeWorkspaceIsolationTest#$phase" \
    -e workspaceRun "$run_id" "$runner" | tr -d '\r' | tee "$reports/$phase.log"
  grep -Fxq 'OK (1 test)' "$reports/$phase.log"
}

switch_to 0
verify 0 establishSystemUserState
created=$("$adb" shell pm create-user Cyclone-CI-workspace | tr -d '\r')
[[ $created =~ Success:\ created\ user\ id\ ([1-9][0-9]*)$ ]]
secondary=${BASH_REMATCH[1]}
"$adb" shell pm install-existing --user "$secondary" "$app"
"$adb" shell pm install-existing --user "$secondary" "$tests"
switch_to "$secondary"
verify "$secondary" verifySecondaryUserIsolation
switch_to 0
verify 0 verifySystemUserReturn
"$adb" shell pm remove-user "$secondary"
secondary=
printf '%s\n' CI_EMULATOR_VERIFIED > "$reports/native-result.txt"
