#!/usr/bin/env bash
# Slingshot Organizer
# Copyright (C) 2021-2026 Slingshot Collective
# SPDX-License-Identifier: GPL-3.0-or-later
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export PATH="${PATH}:${ANDROID_HOME}/platform-tools"

echo "=================================================================="
echo " 🌿 Slingshot Organizer (com.slingshot.planner.slingshotplanner)"
echo "    Building Debug APK & Deploying via ADB"
echo "=================================================================="

cd "${ROOT_DIR}"
./gradlew :androidApp:assembleDebug

APK_PATH="${ROOT_DIR}/androidApp/build/outputs/apk/debug/androidApp-debug.apk"
echo "[+] Built Debug APK: ${APK_PATH}"

SERIAL="${1:-$(adb devices | awk 'NR>1 && $2=="device" {print $1}' | head -n1 || true)}"
if [[ -z "${SERIAL}" ]]; then
    echo "[!] No connected Android device detected over adb. Connect your Android device and re-run."
    exit 0
fi

MODEL="$(adb -s "${SERIAL}" shell getprop ro.product.model | tr -d '\r')"
echo "[*] Installing onto ${MODEL} (${SERIAL})..."
adb -s "${SERIAL}" install -r -t "${APK_PATH}"
adb -s "${SERIAL}" shell am start -n com.slingshot.planner.slingshotplanner/.Slingshot
echo "[+] Launched Slingshot Organizer on ${MODEL}!"
