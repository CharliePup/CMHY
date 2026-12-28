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
adb install CMHY.apk; adb shell pm grant app.cmhy android.permission.POST_NOTIFICATIONS
adb logcat -c; adb shell am start -n app.cmhy/.MainActivity
shot 00-first 3; shot 01-browse 45
tap "Movies, TV"; shot 02-contents
tap "Stream Aggregators"; shot 03-part
tap "Save "; adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 1
tap "Beginners"; shot 04-guide; adb shell input keyevent BACK; sleep 1
tap "Search"; sleep 1; adb shell input text "pdf%seditor"; shot 05-search 3
adb shell input keyevent BACK; sleep 1
tap "Saved"; shot 06-saved
tap "Browse"; tap "Settings"; shot 07-settings
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb exec-out cat /sdcard/u.xml > /tmp/u.xml
tap "CMHY"; xy=$(tail -1 shots/log.txt | sed 's/.*-> //')
for i in 1 2 3 4; do adb shell input tap $xy; done; shot 08-hidden
adb logcat -d -s AndroidRuntime:E > shots/crash.txt
adb logcat -d | grep -E "app.cmhy|FATAL" | tail -60 > shots/logcat.txt
true
