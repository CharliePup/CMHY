mkdir -p shots
shot() { sleep "${2:-2}"; adb exec-out screencap -p > "shots/$1.png"; }
# Taps the first element whose text or description contains $1.
tap() {
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > /tmp/u.xml
  xy=$(python3 -c "
import re,sys
for n in re.findall(r'<node[^>]*>',open('/tmp/u.xml').read()):
    t=re.search(r' text=\"([^\"]*)\"',n).group(1)+'|'+re.search(r'content-desc=\"([^\"]*)\"',n).group(1)
    if sys.argv[1].lower() in t.lower():
        a=list(map(int,re.findall(r'\d+',re.search(r'bounds=\"([^\"]*)\"',n).group(1)))); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
" "$1"); echo "tap $1 -> $xy" | tee -a shots/log.txt; [ -n "$xy" ] && adb shell input tap $xy; sleep 1.5; }

shown() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml | grep -oE '(text|content-desc)="[^"]+"' | tr '\n' ' ' | cut -c1-900 | sed "s/^/[$1] /" >> shots/log.txt; echo >> shots/log.txt; }
B="am start -n app.cmhy/.BrowserActivity --es url"
adb root; sleep 3; adb wait-for-device
adb install CMHY.apk; adb shell pm grant app.cmhy android.permission.POST_NOTIFICATIONS
adb logcat -c; adb shell am start -n app.cmhy/.MainActivity; sleep 40
adb shell $B http://10.0.2.2:8099/; shot 10-page 12; shown page
tap scriptjump; shot 11-scriptjump 3; shown scriptjump
tap Dismiss; tap popup; shot 12-popup 3; shown popup
tap Dismiss; tap latejump; sleep 3; shot 13-late; shown latejump
tap "Open once"; sleep 5; shot 14-allowed; shown allowed
adb shell input keyevent BACK; sleep 3
tap magnetlink; shot 15-magnet; shown magnet; tap Dismiss
tap filelink; shot 16-download 3; shown download; tap Download; sleep 5; adb shell ls -l /sdcard/Download >> shots/log.txt 2>&1
tap reallink; sleep 6; shot 17-reallink; shown reallink
tap "Ad blocking"; shot 18-shield; adb shell input keyevent BACK; sleep 1
tap "Close and"; sleep 1
tap "Movies, TV"; tap "Stream Aggregators"; tap "FlyStream"; sleep 14; shot 19-real; shown real
tap "More"; shot 20-menu; adb shell input keyevent BACK; sleep 1; tap "Close and"; shot 21-back
adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 1; tap Settings; shot 22-settings
adb logcat -d -s AndroidRuntime:E > shots/crash.txt
adb logcat -d | grep -E "ad rules|FATAL" > shots/logcat.txt; adb shell ls -l /data/data/app.cmhy/files/adblock >> shots/logcat.txt
true
