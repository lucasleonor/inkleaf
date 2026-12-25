#!/usr/bin/env bash
set -euo pipefail
ADB=/usr/bin/adb
APK=app/build/outputs/apk/debug/app-debug.apk
PKG=com.komgareader.app

echo "[1/5] Waiting for emulator..."
"$ADB" wait-for-device
until [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do sleep 2; done
echo "[2/5] Boot complete."

echo "[3/5] Installing APK..."
"$ADB" install -r -t "$APK"

echo "[4/5] Starting app + clearing logcat..."
"$ADB" logcat -c
"$ADB" shell am start -W -n "$PKG/.MainActivity"
sleep 4

echo "[5/5] Checking for crash..."
if "$ADB" logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime.*$PKG" | grep -q .; then
  echo "FAIL: crash in logcat"; "$ADB" logcat -d | grep -A20 "FATAL EXCEPTION" | head -30; exit 1
fi
PID="$("$ADB" shell pidof "$PKG" | tr -d '\r' || true)"
if [ -z "$PID" ]; then echo "FAIL: process not running"; exit 1; fi
"$ADB" exec-out screencap -p > /tmp/app_smoke.png || true
echo "PASS: app running (PID $PID), screenshot /tmp/app_smoke.png"
