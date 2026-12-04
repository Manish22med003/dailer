#!/usr/bin/env bash
# Records the two Play declaration videos on an Android Studio emulator (not a real phone).
# Run on the PC with one emulator running (API 34, Pixel, Google Play image) and adb on PATH.
#   bash release/1.0.0-2/videos/record-videos.sh path/to/git-dailer-1.0.0-2.apk
# Each clip is capped at 30 s by screenrecord --time-limit. Tap through the steps when prompted.
set -euo pipefail
APK="${1:?usage: record-videos.sh <apk>}"
PKG=com.gitdailer.phone
OUT="$(cd "$(dirname "$0")" && pwd)"
adb wait-for-device

rec() { # $1 = file name; records until the time limit or Enter
  adb shell rm -f /sdcard/rec.mp4
  adb shell screenrecord --time-limit 30 --bit-rate 6000000 /sdcard/rec.mp4 & local p=$!
  read -r -p "Recording $1 (max 30 s). Do the steps, then press Enter... " _ || true
  adb shell pkill -INT screenrecord || true; wait $p || true; sleep 1
  adb pull /sdcard/rec.mp4 "$OUT/$1" >/dev/null && echo "saved $OUT/$1"
}

# Demo call history only (no real contacts): a few fake calls for Recents.
seed_history() {
  for n in "+919800000001:1:95" "+919800000002:3:0" "+919800000003:2:240"; do
    IFS=: read -r num type dur <<<"$n"
    adb shell content insert --uri content://call_log/calls \
      --bind number:s:"$num" --bind type:i:"$type" --bind duration:i:"$dur" \
      --bind date:l:"$(( $(date +%s) * 1000 - RANDOM * 1000 ))" --bind new:i:0
  done
}

echo "== Video 1: fresh install -> onboarding -> default-dialer dialog -> Recents"
adb uninstall "$PKG" >/dev/null 2>&1 || true
seed_history
adb install -r "$APK" >/dev/null
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
echo "Steps: Get started -> Set as default -> pick Git Dailer in the system dialog -> allow -> Recents"
rec video-1-default-dialer.mp4

echo "== Video 2: keypad call -> in-call timer -> notification + green pill -> end call"
echo "Steps: Keypad, dial 5554 (or any number), call. After 3 s the script answers the outgoing call;"
echo "show the timer, press Home or Back to show the green pill, pull down the notification, end the call."
( sleep 8; adb emu gsm accept 5554 >/dev/null 2>&1 || true ) &
rec video-2-phone-call.mp4
echo "Done. Check both clips are <= 30 s, then commit them to release/1.0.0-2/videos/."
