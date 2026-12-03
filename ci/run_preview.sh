#!/bin/bash
set -e
gradle assembleDebug assembleDebugAndroidTest --no-daemon --stacktrace
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class kr.ddalkkak.cal.PreviewTest kr.ddalkkak.cal.test/androidx.test.runner.AndroidJUnitRunner | tee /tmp/instrument.txt
grep -q "^OK (" /tmp/instrument.txt
mkdir -p out
for n in widget_tall widget_small widget_op40_bright widget_op0_bright month screen_main screen_edit screen_settings; do
  adb exec-out run-as kr.ddalkkak.cal cat files/$n.png > out/$n.png
done
ls -l out
