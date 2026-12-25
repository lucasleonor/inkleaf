#!/bin/bash
# Boots the AVD headless with KVM and waits for a complete boot. Idempotent: if an
# emulator is already running, it is reused. Talks to the emulator explicitly via serial (-s)
# so it also works with other connected devices (e.g. physical Boox).
# ANDROID_HOME/CI_AVD_NAME overridable.
set -euo pipefail

readonly AVD="${CI_AVD_NAME:-eink_test}"
readonly SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${HOME}/Android/Sdk}}"
readonly EMU="${SDK}/emulator/emulator"
readonly ADB="${SDK}/platform-tools/adb"
err() { echo "[emulator-up] $*" >&2; }

emulator_serial() { "${ADB}" devices | awk '/^emulator-/{print $1; exit}'; }

"${ADB}" start-server

if [[ -n "$(emulator_serial)" ]]; then
  err "Emulator already running — reusing"
else
  err "starting headless emulator '${AVD}'"
  nohup "${EMU}" -avd "${AVD}" -no-window -no-audio -no-boot-anim \
    -gpu swiftshader_indirect -no-snapshot -read-only \
    >/tmp/ci-emulator.log 2>&1 &
  echo $! > /tmp/ci-emulator.pid
fi

# Wait for the emulator serial to appear (a freshly started emulator takes a moment).
serial=""
for _i in $(seq 1 60); do
  serial="$(emulator_serial)"
  if [[ -n "${serial}" ]]; then break; fi
  sleep 2
done
if [[ -z "${serial}" ]]; then err "no emulator found"; exit 1; fi
err "Emulator serial: ${serial}"

"${ADB}" -s "${serial}" wait-for-device
booted=""
for _i in $(seq 1 150); do
  booted="$("${ADB}" -s "${serial}" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"
  if [[ "${booted}" == "1" ]]; then break; fi
  sleep 2
done
if [[ "${booted}" != "1" ]]; then err "Boot timeout"; exit 1; fi
"${ADB}" -s "${serial}" shell input keyevent 82 >/dev/null 2>&1 || true   # dismiss lockscreen
err "Emulator ready (${serial})"
