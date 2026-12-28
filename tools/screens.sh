mkdir -p shots
shot() { sleep "${2:-2}"; adb exec-out screencap -p > "shots/$1.png"; }
# Taps the first element whose text or description contains $1.
tap() {
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > /tmp/u.xml
  xy=$(python3 -c "
import re,sys
for n in re.findall(r'<node[^>]*>',open('/tmp/u.xml').read()):
    t=re.search(r' text=\"([^\"]*)\"',n).group(1)+'|'+re.search(r'content-desc=\"([^\"]*)\"',n).group(1)
    w=sys.argv[1].lower()
    if (w[1:] in t.lower().split('|')) if w[0]=='=' else w in t.lower():
        a=list(map(int,re.findall(r'\d+',re.search(r'bounds=\"([^\"]*)\"',n).group(1)))); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
" "$1"); echo "tap $1 -> $xy" | tee -a shots/log.txt; [ -n "$xy" ] && adb shell input tap $xy; sleep 1.5; }

shown() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml | grep -oE '(text|content-desc)="[^"]+"' | tr '\n' ' ' | cut -c1-900 | sed "s/^/[$1] /" >> shots/log.txt; echo >> shots/log.txt; }
B="am start -n app.cmhy/.BrowserActivity --es url"
adb root; sleep 3; adb wait-for-device
adb install CMHY.apk; adb shell pm grant app.cmhy android.permission.POST_NOTIFICATIONS
adb logcat -c; adb shell am start -n app.cmhy/.MainActivity; sleep 40
adb shell $B http://10.0.2.2:8099/; shot 10-page 12; shown page
tap filelink; sleep 2; tap "=Download"; shot 16-downloaded 6; adb shell ls -l /sdcard/Download >> shots/log.txt 2>&1
tap reallink; sleep 6; shot 17-reallink; shown reallink
adb shell input keyevent BACK; sleep 4; tap More; tap Reload; sleep 4
tap "Ad blocking"; shot 18-shield; shown shield
tap "Block ads here"; sleep 5; adb shell input keyevent BACK; shot 19-adsoff 3; shown adsoff
tap "Ad blocking"; tap "Block ads here"; tap "Stop redirects"; sleep 3; adb shell input keyevent BACK; sleep 2
tap scriptjump; sleep 5; shown jumpsallowed; shot 20-jumped
tap "Edit the address"; tap "example.org"; sleep 1; shot 21-edit
adb shell input keyevent 67; adb shell input text "how%sto%scook%srice"; adb shell input keyevent 66; shot 22-typed 8; shown typed
adb shell am force-stop app.cmhy; adb shell $B http://10.0.2.2:8099/file.zip; shot 23-direct 8; tap "=Download"; sleep 3; adb shell dumpsys activity activities | grep -m1 -i topResumed >> shots/log.txt
adb logcat -d -s AndroidRuntime:E > shots/crash.txt
adb logcat -d | grep -E "ad rules|FATAL" > shots/logcat.txt; adb shell ls -l /data/data/app.cmhy/files/adblock >> shots/logcat.txt
true
