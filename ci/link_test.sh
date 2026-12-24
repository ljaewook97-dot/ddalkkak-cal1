#!/bin/bash
mkdir -p out
U="https://ljaewook97-dot.github.io/gisul/cal.html?d=2026-12-28"
top() { adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity"; }
shot() { adb exec-out screencap -p > out/$1.png; echo "$1: $(top)" | tee -a out/log.txt; }
adb install -r ddalkkak-cal.apk | tee -a out/log.txt
adb shell dumpsys package kr.ddalkkak.cal | grep -E "versionCode|Scheme|ddcal|github" | tee -a out/log.txt
adb shell pm get-app-links kr.ddalkkak.cal | tee -a out/log.txt
adb shell pm list packages | grep -E "chrome|sbrowser" | tee -a out/log.txt
adb shell "echo '_ --disable-fre --no-default-browser-check --no-first-run' > /data/local/tmp/chrome-command-line"
adb shell am set-debug-app --persistent com.android.chrome
adb logcat -c
for i in $(seq 1 20); do curl -s "$U" | grep -q "fail=1" && break; sleep 10; done; curl -s "$U" | grep -c "fail=1" | tee -a out/log.txt
# 1) 웹 주소를 누른 것과 같은 방식
adb shell am start -W -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d "'$U'" | tee -a out/log.txt
sleep 15; shot 1_after_open
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml out/1.xml >/dev/null
tap() { # 글자로 찾아 누르기
  python3 - "$1" "$2" <<'P'
import re,sys,subprocess
s=open(sys.argv[1],encoding='utf-8').read()
for m in re.finditer(r'<node[^>]*>',s):
    n=m.group(0)
    if re.search(r'(text|content-desc)="[^"]*'+sys.argv[2],n):
        x1,y1,x2,y2=map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())
        subprocess.run(['adb','shell','input','tap',str((x1+x2)//2),str((y1+y2)//2)]);print('tapped',n[:200]);break
else: print('not found',sys.argv[2])
P
}
tap out/1.xml "딸깍 달력에서 열기" | tee -a out/log.txt
sleep 6; shot 2_after_button
adb logcat -d | grep -iE "intent|ExternalNav|ActivityTaskManager: START" | grep -iE "ddcal|ddalkkak|blocked|cal.html" | tail -30 | tee -a out/log.txt
# 2) 링크를 모르는 앱(여기서는 앱이 없는 상태)이면 안내가 나오는지
adb uninstall kr.ddalkkak.cal | tee -a out/log.txt
adb shell am force-stop com.android.chrome
adb shell am start -W -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d "'${U/28/29}'" >/dev/null
sleep 12; shot 3_old_app
exit 0
