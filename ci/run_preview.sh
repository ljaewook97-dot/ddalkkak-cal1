#!/bin/bash
set -e
gradle assembleDebug assembleDebugAndroidTest --no-daemon --stacktrace
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class kr.ddalkkak.cal.PreviewTest kr.ddalkkak.cal.test/androidx.test.runner.AndroidJUnitRunner | tee /tmp/instrument.txt
grep -q "^OK (" /tmp/instrument.txt
mkdir -p out
# 위젯 링크로 날짜 열기 확인
adb shell am force-stop kr.ddalkkak.cal
adb shell am start -W -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d "ddcal://day/2026-12-28" --ez preview true | tee out/link_open.txt
sleep 4
adb exec-out screencap -p > out/link_open.png
for n in widget_tall widget_cover widget_cover_work widget_cover_work_after widget_cover_work_lunch widget_cover_work_ot widget_cover_work_dusk widget_cover_work_soon widget_cover_work_morning sky_icons cover_full widget_cover_week widget_cover_week_next widget_narrow widget_xnarrow widget_leave widget_leave_small widget_leave_after widget_agenda_styled scr_week d_midnight_main d_sakura_main d_ocean_main d_midnight_widget_dday d_sakura_widget_dday d_ocean_widget_dday widget_small widget_op40_bright widget_op0_bright month screen_main screen_edit screen_settings theme_notion_app theme_notion_widget theme_google_app theme_google_widget theme_ios_app theme_ios_widget scr_google_menu scr_google_edit scr_ios_edit scr_notion_menu scr_holiday_all scr_holiday_filter widget_holiday scr_type_personal scr_type_work scr_editor_new scr_editor_personal scr_widget_config scr_group_menu scr_color_picker widget_agenda widget_dday scr_dday_main scr_editor_repeat scr_search scr_calendar_big scr_undo scr_filter_open scr_vivid icon_preview scr_editor_edit d_paper_main d_paper_editor d_paper_widget_dday d_forest_main d_forest_empty d_menu d_themes d_forest_widget_dday s_minimal_pastel_pink s_menu s_solid_google s_widget_light_clear s_style_screen n_main_memo_error n_editor_memo n_editor_body n_editor_new n_landscape; do
  adb exec-out run-as kr.ddalkkak.cal cat files/$n.png > out/$n.png
done
adb exec-out run-as kr.ddalkkak.cal cat files/lunar_table.txt > out/lunar_table.txt
ls -l out
