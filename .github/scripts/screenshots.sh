#!/usr/bin/env bash
# Store screenshots of Dialtone, run on an emulator by .github/workflows/screenshots.yml:
#   bash .github/scripts/screenshots.sh path/to/app.apk
# Makes Dialtone the default phone app, adds made-up contacts, calls and voicemails (all with
# 555-01xx numbers, which are reserved for fiction), then walks through the main screens and
# saves each one as a PNG in $RUNNER_TEMP/shots. The emulator's own phone network answers the
# outgoing call for the in-call picture. Steps that don't work are skipped with a warning.
set -u
APK=$1
OUT=${RUNNER_TEMP:-/tmp}/shots
mkdir -p "$OUT"
DUMP=/sdcard/ui.xml
N=0

# Prints the centre of the first on-screen element whose text or description is exactly $1 (or,
# with "containing TEXT", whose text contains TEXT), as "x y".
find_node() {
  adb shell uiautomator dump "$DUMP" > /dev/null 2>&1 || return 1
  adb exec-out cat "$DUMP" > "$OUT/ui.xml" 2> /dev/null || return 1
  python3 - "$OUT/ui.xml" "$@" <<'PY'
import re, sys, xml.etree.ElementTree as ET
path, mode = sys.argv[1], sys.argv[2]
try:
    nodes = list(ET.parse(path).iter("node"))
except ET.ParseError:
    sys.exit(1)
for n in nodes:
    m = re.findall(r"\d+", n.get("bounds", ""))
    if len(m) != 4:
        continue
    x1, y1, x2, y2 = map(int, m)
    hit = (sys.argv[3] in (n.get("text") or "")) if mode == "containing" else mode in (n.get("text"), n.get("content-desc"))
    if hit:
        print((x1 + x2) // 2, (y1 + y2) // 2); sys.exit(0)
sys.exit(1)
PY
}

# Taps what find_node finds; says so either way.
tap() {
  local at
  if at=$(find_node "$@"); then
    adb shell input tap $at
    echo "Tapped: $*"
    return 0
  fi
  echo "::warning title=Screenshots::Couldn't find \"$*\" on screen; skipped that step."
  return 1
}

# Saves the screen as the next numbered picture, named after what it shows.
shot() {
  N=$((N + 1))
  local file
  file=$(printf '%s/%02d-%s.png' "$OUT" "$N" "$1")
  adb exec-out screencap -p > "$file"
  echo "Saved $(basename "$file")"
}

# A tidy status bar, as in store pictures: full battery and signal, no notification icons. The
# clock is left real, so it agrees with any time the app shows.
demo_mode() {
  adb shell settings put global sysui_demo_allowed 1
  adb shell am broadcast -a com.android.systemui.demo -e command enter > /dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false > /dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 > /dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command network -e mobile show -e datatype none -e level 4 > /dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false > /dev/null
}

# Grants every runtime permission the app asks for, so no permission prompts get in the way.
grant_all() {
  for p in $(adb shell dumpsys package "$1" | sed -n '/requested permissions:/,/install permissions:/p' | grep -o 'android\.permission\.[A-Z_]*\|com\.android\.voicemail\.permission\.[A-Z_]*' | sort -u); do
    adb shell pm grant "$1" "$p" > /dev/null 2>&1 || true
  done
}
PKG=app.dialtone.phone

# Root lets the script write the call log and voicemail as the system would.
adb root > /dev/null 2>&1; sleep 3; adb wait-for-device
adb install "$APK" || { echo "::error::Couldn't install the APK."; exit 1; }
grant_all "$PKG"
adb shell cmd role add-role-holder --user 0 android.app.role.DIALER "$PKG" 0 || echo "::warning::Couldn't make Dialtone the default phone app."

NOW=$(adb shell date +%s | tr -d '\r')
MIN=60

# One made-up contact: name, number, starred (1 for a favorite).
add_contact() {
  adb shell "content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n: --bind starred:i:$3"
  local id
  id=$(adb shell "content query --uri content://com.android.contacts/raw_contacts --projection _id --sort '_id DESC'" | head -1 | sed 's/.*_id=//' | tr -d '\r ')
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'$1'"
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:$2 --bind data2:i:2"
}
add_contact "Maya Chen" "+12025550142" 1
add_contact "Sam Rivera" "+12025550117" 1
add_contact "Priya Patel" "+12025550188" 1
add_contact "Mom" "+12025550101" 1
add_contact "Jordan Lee" "+12025550156" 0
add_contact "Alex Morgan" "+12025550123" 0
add_contact "Grace Kim" "+12025550164" 0
add_contact "Theo Brooks" "+12025550179" 0
add_contact "Nina Alvarez" "+12025550135" 0
add_contact "Dr. Owen Hart" "+12025550193" 0

# One call: number, type (1 incoming, 2 outgoing, 3 missed), minutes ago, seconds long.
add_call() {
  adb shell "content insert --uri content://call_log/calls --bind number:s:$1 --bind type:i:$2 --bind date:l:$(( (NOW - $3 * MIN) * 1000 )) --bind duration:i:$4 --bind new:i:0"
}
add_call +12025550142 2 12 340
add_call +12025550117 3 47 0
add_call +12025550186 1 95 62
add_call +12025550101 1 180 1260
add_call +12025550142 1 186 95
add_call +12025550188 2 1500 410
add_call +12025550156 3 1620 0
add_call +12025550123 2 1700 30
add_call +12025550164 1 3100 720
add_call +12025550179 2 4400 85
add_call +12025550135 1 5900 240

# One voicemail: number, minutes ago, seconds long, transcript.
add_voicemail() {
  adb shell "content insert --uri content://com.android.voicemail/voicemail --bind number:s:$1 --bind date:l:$(( (NOW - $2 * MIN) * 1000 )) --bind duration:i:$3 --bind source_package:s:$PKG --bind source_data:s:shot$2 --bind is_read:i:0 --bind has_content:i:0 --bind transcription:s:'$4'" \
    || echo "::warning::Couldn't add a voicemail."
}
add_voicemail +12025550117 46 18 "Hey, it is Sam. Running about ten minutes late, save me a seat. See you soon."
add_voicemail +12025550193 1400 27 "Hi, this is Doctor Hart's office confirming your appointment Thursday at two. Call us back if you need to reschedule."
add_voicemail +12025550101 3000 12 "Hi honey, just calling to say hi. Call me when you get a chance. Love you."

demo_mode
adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
sleep 10
shot home

if tap Keypad; then
  sleep 3
  for d in 2 0 2 5; do tap "$d" > /dev/null; done
  sleep 2
  shot keypad
  adb shell input keyevent KEYCODE_BACK
  sleep 2
fi

tap Home && sleep 2
if tap Contacts; then
  sleep 4
  shot contacts
  adb shell input keyevent KEYCODE_BACK
  sleep 2
fi

if tap Voicemail; then
  sleep 4
  shot voicemail
  if tap containing "running about ten minutes"; then
    sleep 3
    shot voicemail-open
    adb shell input keyevent KEYCODE_BACK
    sleep 2
  fi
fi

if tap Settings; then
  sleep 3
  shot settings
  adb shell input keyevent KEYCODE_BACK
  sleep 2
fi

# An outgoing call to Maya; the emulator's network answers it a few seconds later.
adb shell am start -a android.intent.action.CALL -d tel:+12025550142 > /dev/null
sleep 6
shot calling
adb emu gsm accept 2025550142 > /dev/null 2>&1 || adb emu gsm accept +12025550142 > /dev/null 2>&1
sleep 8
shot in-call
adb emu gsm cancel 2025550142 > /dev/null 2>&1 || adb emu gsm cancel +12025550142 > /dev/null 2>&1
sleep 4

# An incoming call from Priya.
adb emu gsm call 2025550188 > /dev/null 2>&1
sleep 6
shot incoming
adb emu gsm cancel 2025550188 > /dev/null 2>&1
sleep 4

adb shell cmd uimode night yes
sleep 3
adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
sleep 3
tap Home && sleep 3
shot home-dark
adb shell cmd uimode night no

ls -la "$OUT"/*.png
