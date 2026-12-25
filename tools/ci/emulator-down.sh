#!/bin/bash
# Shuts down the emulator started in CI (leaves an externally/locally running one alone
# when no PID file exists).
set -euo pipefail
readonly SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${HOME}/Android/Sdk}}"
readonly ADB="${SDK}/platform-tools/adb"
err() { echo "[emulator-down] $*" >&2; }

if [[ -f /tmp/ci-emulator.pid ]]; then
  serial="$("${ADB}" devices | awk '/^emulator-/{print $1; exit}')"
  if [[ -n "${serial}" ]]; then
    "${ADB}" -s "${serial}" emu kill 2>/dev/null || true
  fi
  kill "$(cat /tmp/ci-emulator.pid)" 2>/dev/null || true
  rm -f /tmp/ci-emulator.pid
  err "Emulator stopped"
else
  err "no CI PID — nothing to stop"
fi
