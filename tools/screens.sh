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

adb install CMHY.apk; adb shell pm grant app.cmhy.lite android.permission.POST_NOTIFICATIONS
net() { echo "[net $1] $(adb shell 'ping -c1 -W3 api.github.com 2>&1 | head -2; echo | nc -w 5 api.github.com 443 >/dev/null 2>&1; echo nc-name=$?; echo | nc -w 5 140.82.112.5 443 >/dev/null 2>&1; echo nc-ip=$?; settings get global airplane_mode_on; dumpsys connectivity | grep -m2 -E "Active default|VALIDATED"' | tr '\r\n' '  ' | cut -c1-600)" >> shots/log.txt; }
echo "host $(curl -s -o /dev/null -w '%{http_code}' https://api.github.com/repos/fmhy/edit)" >> shots/log.txt
for i in $(seq 1 20); do adb shell 'echo | nc -w 5 api.github.com 443' >/dev/null 2>&1 && break; sleep 3; done
net before
adb logcat -c; adb shell am start -n app.cmhy.lite/app.cmhy.MainActivity; shot 30-browse 45; shown browse
net after; tap "Try again"; sleep 20; tap "=Settings"; shot 32-settings 5; shown settings
for i in 1 2 3 4 5 6 7; do adb shell input tap 1006 202; done; sleep 2; shown "after logo taps"
adb shell input keyevent BACK; sleep 1; tap "Movies, TV"; tap "Stream Aggregators"; tap "FlyStream"; shot 33-browser 14; shown browser
tap "Edit the address"; tap "flystream.net"; adb shell input keyevent 67; adb shell input text "weather"; adb shell input keyevent 66; shot 34-safesearch 8; shown ddg
adb logcat -d -s AndroidRuntime:E > shots/crash.txt; adb logcat -d | grep -iE "cmhy|resolv|netd|UnknownHost|ssl" | tail -40 > shots/logcat.txt
true
