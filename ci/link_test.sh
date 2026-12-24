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
# 휴대폰 설정의 "지원되는 링크 열기 / 링크 추가"를 켠 상태
adb shell pm set-app-links-allowed --user 0 --package kr.ddalkkak.cal true | tee -a out/log.txt
adb shell pm set-app-links-user-selection --user 0 --package kr.ddalkkak.cal true ljaewook97-dot.github.io | tee -a out/log.txt
adb shell pm get-app-links --user 0 kr.ddalkkak.cal | tee -a out/log.txt
adb shell am start -W -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d "'$U'" | tee -a out/log.txt
sleep 6; shot 1_direct
adb shell am force-stop kr.ddalkkak.cal
adb shell am start -a android.settings.APP_OPEN_BY_DEFAULT_SETTINGS -d package:kr.ddalkkak.cal | tee -a out/log.txt
sleep 4; shot 2_setting
adb shell dumpsys activity activities | grep -c "com.android.chrome/" | tee -a out/log.txt
exit 0
