#!/usr/bin/env bash
# Reads screenshots with ML Kit on the phone, then checks the result against the export on the PC.
# Usage: tools/shot_check.sh <folder with screenshots> <export zip> [yyyy-mm-dd the screenshots were taken]
# Screenshots go to the app's own folder on the phone and the .ocr.json files come back next to them.
set -euo pipefail
SHOTS="$(realpath "$1")"; ZIP="$(realpath "$2")"; DAY="${3:-$(date +%F)}"
ADB="${ADB:-$HOME/Android/Sdk/platform-tools/adb}"
cd "$(dirname "$0")/../android"
./gradlew -q assembleDebug
"$ADB" install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null
DEV=/sdcard/Android/data/com.malmostosa/files/shots
"$ADB" shell "mkdir -p $DEV && rm -f $DEV/*"
for f in "$SHOTS"/*.{png,jpg,jpeg}; do [ -e "$f" ] && "$ADB" push "$f" "$DEV/" >/dev/null; done
"$ADB" logcat -c
"$ADB" shell am start -S -n com.malmostosa/.OcrDumpActivity >/dev/null   # debug builds only
for _ in $(seq 120); do "$ADB" logcat -d -s OcrDump:I | grep -q done && break; sleep 1; done
"$ADB" logcat -d -s OcrDump:E | tail -5
for j in $("$ADB" shell "ls $DEV/*.ocr.json"); do "$ADB" pull "$j" "$SHOTS/" >/dev/null; done
"$ADB" shell "rm -f $DEV/*"   # the screenshots do not stay in the app folder
SHOTS="$SHOTS" REAL_EXPORT="$ZIP" SHOT_DATE="$DAY" ./gradlew -q testDebugUnitTest --tests com.malmostosa.ShotCheck -i 2>&1 \
  | sed -n '/^=== /,/^tempo OCR/p'
