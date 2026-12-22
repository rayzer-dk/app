#!/usr/bin/env bash
set -euo pipefail
APK=dk.savora.library.full
B="$ANDROID_HOME/build-tools/35.0.0"
mkdir -p fixture-build/assets/web
cp android/test/fixture/* fixture-build/assets/web/
cp shell/Savora-unsigned.apk fixture-build/unsigned.apk
(cd fixture-build && zip -qr unsigned.apk assets)
"$B/zipalign" -f -p 4 fixture-build/unsigned.apk fixture-build/aligned.apk
keytool -genkeypair -noprompt -keystore fixture-build/test.jks -storepass testonly -keypass testonly -alias fixture -keyalg RSA -keysize 2048 -validity 365 -dname "CN=CI synthetic fixture" >/dev/null 2>&1
"$B/apksigner" sign --ks fixture-build/test.jks --ks-pass pass:testonly --key-pass pass:testonly --out fixture-build/smoke.apk fixture-build/aligned.apk
"$B/apksigner" verify --verbose fixture-build/smoke.apk
adb install fixture-build/smoke.apk
adb shell pm grant "$APK" android.permission.POST_NOTIFICATIONS
adb shell cmd appops set "$APK" SCHEDULE_EXACT_ALARM allow
adb shell svc wifi disable
adb shell svc data disable
adb shell am start -n "$APK/.MainActivity"
dump() {
  adb shell uiautomator dump /sdcard/savora-ci.xml >/dev/null
  adb shell cat /sdcard/savora-ci.xml > fixture-build/tree.xml
}
has() {
  for i in {1..8}; do
    dump
    if grep -Fq "$1" fixture-build/tree.xml; then return 0; fi
    sleep 1
  done
  echo "Missing fixture UI: $1"; exit 1
}
click() {
  dump
  python - "$1" <<'PY2'
from xml.etree import ElementTree as ET
import re,sys,subprocess
val=sys.argv[1]
for n in ET.parse('fixture-build/tree.xml').iter('node'):
    if val==n.attrib.get('text') or val==n.attrib.get('content-desc'):
        m=list(map(int,re.findall(r'\d+',n.attrib['bounds'])))
        if len(m)==4 and m[2]>m[0] and m[3]>m[1]:
            subprocess.check_call(['adb','shell','input','tap',str((m[0]+m[2])//2),str((m[1]+m[3])//2)])
            break
else: raise SystemExit('Missing clickable fixture item: '+val)
PY2
}
has 'Offline shell ready'
click 'Synthetic Save Local'
has 'Local record saved'
click 'Synthetic Open Recipe'
has 'Synthetic recipe detail'
adb shell input keyevent KEYCODE_BACK
has 'Catalog'
adb shell am force-stop "$APK"
adb shell am start -n "$APK/.MainActivity"
has 'Offline shell ready'
has 'Local record saved'
click 'Synthetic Share'
sleep 1
adb shell dumpsys activity activities | grep -q 'ChooserActivity'
adb shell input keyevent KEYCODE_BACK
has 'Offline shell ready'
click 'Synthetic Timer'
adb shell input keyevent KEYCODE_HOME
for i in {1..12}; do
  if adb shell dumpsys notification --noredact | grep -q 'Synthetic kitchen timer'; then echo 'PASS native kitchen timer notification'; exit 0; fi
  sleep 1
done
echo 'Native timer notification not observed'; exit 1
