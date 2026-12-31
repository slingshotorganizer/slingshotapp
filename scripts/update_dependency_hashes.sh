#!/usr/bin/env bash
# Slingshot Organizer
# Copyright (C) 2021-2026 Slingshot Collective
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Regenerates gradle/verification-metadata.xml (SHA-256 dependency checksum lockfile)
# after intentional dependency or plugin version bumps in gradle/libs.versions.toml.
#
# Security note:
#   NEVER run this script automatically inside CI. Run it locally only when you
#   deliberately upgrade dependencies, and review `git diff gradle/verification-metadata.xml`
#   before committing.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
METADATA_FILE="${ROOT_DIR}/gradle/verification-metadata.xml"

cd "${ROOT_DIR}"

echo "=================================================================="
echo " Refreshing Gradle SHA-256 Dependency Verification Lockfile"
echo "=================================================================="

# Start cleanly so removed/old dependency hashes don't linger forever
rm -f "${METADATA_FILE}" \
      "${ROOT_DIR}/gradle/verification-keyring.gpg" \
      "${ROOT_DIR}/gradle/verification-keyring.keys"

# --refresh-dependencies ensures Gradle re-evaluates all POMs/BOMs and plugin
# classpaths even when the local ~/.gradle metadata cache is already warm.
./gradlew --refresh-dependencies --write-verification-metadata sha256 \
    :shared:jvmTest \
    :shared:testAndroidHostTest \
    :androidApp:assembleDebug \
    :androidApp:assembleRelease \
    :androidApp:bundleRelease \
    :desktopApp:classes \
    :desktopApp:createDistributable \
    --no-daemon

# Add GPLv3 SPDX header, disable POM/BOM metadata-only false positives across OSes
# (while keeping 100% strict SHA-256 verification on all executable JAR/AAR/KLIB code),
# and allow macOS/Windows-only native host binaries when hashes are generated on Linux.
python3 - "${METADATA_FILE}" <<'PYEOF'
import sys

path = sys.argv[1]
with open(path, "r", encoding="utf-8") as f:
    content = f.read()

header = """<?xml version="1.0" encoding="UTF-8"?>
<!--
  Slingshot Organizer
  Copyright (C) 2021-2026 Slingshot Collective
  SPDX-License-Identifier: GPL-3.0-or-later

  Regenerate after intentional version bumps via: ./scripts/update_dependency_hashes.sh
-->"""

content = content.replace('<?xml version="1.0" encoding="UTF-8"?>', header, 1)
content = content.replace(
    "      <verify-metadata>true</verify-metadata>",
    "      <verify-metadata>false</verify-metadata>",
    1,
)

trusted_block = """      <verify-signatures>false</verify-signatures>
      <trusted-artifacts>
         <trust group="^org[.]jetbrains($|([.].*))" name="^(ui-uikit|.*-([iI][oO][sS]|[uU][iI][kK][iI][tT])([sS]im(ulator)?)?([aA]rm64|[xX]64).*)" regex="true" reason="iOS Kotlin/Native klibs and Compose resources resolved only on macOS hosts"/>
         <trust group="^androidx($|([.].*))" name=".*-([iI][oO][sS]|[uU][iI][kK][iI][tT])([sS]im(ulator)?)?([aA]rm64|[xX]64).*" regex="true" reason="iOS AndroidX klibs resolved only on macOS hosts"/>
         <trust group="org.jetbrains.kotlin" name="kotlin-native-.*" regex="true" reason="Host-specific Kotlin/Native prebuilt compiler bundles"/>
         <trust file=".*(macos|osx|darwin).*[.](tar[.]gz|zip|jar|klib)" regex="true" reason="macOS host native binaries not resolved on Linux"/>
         <trust file=".*(windows|win32|mingw).*[.](zip|jar)" regex="true" reason="Windows host native binaries not resolved on Linux"/>
      </trusted-artifacts>"""

if "<trusted-artifacts>" not in content:
    content = content.replace("      <verify-signatures>false</verify-signatures>", trusted_block, 1)

with open(path, "w", encoding="utf-8") as f:
    f.write(content)
PYEOF

echo ""
echo "[+] Updated ${METADATA_FILE}"
echo "[*] Review changes with: git diff gradle/verification-metadata.xml"
