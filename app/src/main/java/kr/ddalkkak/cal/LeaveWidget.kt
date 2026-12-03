package kr.ddalkkak.cal

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

/** 퇴근 카운트다운 위젯: 근무시간 기준 퇴근까지 남은 시간 + 오늘 남은 일정 */
class LeaveWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) { LeaveWidget.render(ctx) }
    override fun onEnabled(ctx: Context) { LeaveWidget.render(ctx) }
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == ACT_OT) {
            val today = LocalDate.now().toString()
            Store.setOvertimeDate(ctx, if (Store.overtimeDate(ctx) == today) "" else today)
            render(ctx)
            return
        }
        if (intent.action == ACT_TICK) { render(ctx); return }
        super.onReceive(ctx, intent)
    }

    companion object {
        const val ACT_OT = "kr.ddalkkak.cal.LEAVE_OT"
        const val ACT_TICK = "kr.ddalkkak.cal.LEAVE_TICK"
        private val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        private val START = LocalTime.of(8, 0)
        private val OT_END = LocalTime.of(21, 0)

        /** 그 날의 정규 퇴근 시각: 평일 17:00, 금요일 16:30(매월 첫째 금요일은 15:00) */
        fun endOf(d: LocalDate): LocalTime = when {
            d.dayOfWeek == DayOfWeek.FRIDAY && d.dayOfMonth <= 7 -> LocalTime.of(15, 0)
            d.dayOfWeek == DayOfWeek.FRIDAY -> LocalTime.of(16, 30)
            else -> LocalTime.of(17, 0)
        }

        fun render(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, LeaveWidget::class.java))
            if (ids.isEmpty()) return
            Themes.apply(ctx)
            for (id in ids) {
                val h = mgr.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).let { if (it <= 0) 110 else it }
                mgr.updateAppWidget(id, build(ctx, LocalDateTime.now(), Store.widgetOpacity(ctx, id), true, h))
            }
        }

        /** now 를 받아서 화면을 만든다 (미리보기 테스트에서도 그대로 사용) */
        fun build(ctx: Context, now: LocalDateTime, opacity: Int, schedule: Boolean, hDp: Int = 150): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_leave)
            rv.setInt(R.id.lv_bg, "setColorFilter", C.BG)
            rv.setInt(R.id.lv_bg, "setImageAlpha", opacity.coerceIn(0, 100) * 255 / 100)
            val today = now.toLocalDate()
            val ot = Store.overtimeDate(ctx) == today.toString()
            val end = if (ot) OT_END else endOf(today)
            val off = today.dayOfWeek.value >= 6 || Holidays.isHoliday(today)
            val nowT = now.toLocalTime()

            var big = ""            // 숫자 대신 쓰는 큰 글자
            var label = "퇴근까지"
            var sub = ""
            var timerMs = -1L
            var next: LocalDateTime? = null
            when {
                off -> { big = "쉬는 날 🌿"; label = "오늘은"; next = today.plusDays(1).atStartOfDay().plusMinutes(1) }
                nowT.isBefore(START) -> { big = "출근 전"; label = "오늘"; sub = "08:00 출근 · ${endOf(today).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))} 퇴근"; next = today.atTime(START) }
                nowT.isBefore(end) -> {
                    timerMs = java.time.Duration.between(now, today.atTime(end)).toMillis()
                    sub = (if (ot) "야근 · 21:00 퇴근" else "${end.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))} 퇴근") + " · 탭: 야근"
                    next = today.atTime(end)
                }
                else -> { big = "퇴근! 🎉"; label = "오늘 일 끝"; sub = if (!ot && nowT.isBefore(OT_END)) "야근이면 눌러서 21:00까지로" else ""; next = today.plusDays(1).atStartOfDay().plusMinutes(1) }
            }
            rv.setTextViewText(R.id.lv_label, label)
            rv.setTextColor(R.id.lv_label, C.SUB)
            if (timerMs >= 0) {
                rv.setViewVisibility(R.id.lv_timer, View.VISIBLE)
                rv.setViewVisibility(R.id.lv_big, View.GONE)
                rv.setChronometerCountDown(R.id.lv_timer, true)
                rv.setChronometer(R.id.lv_timer, SystemClock.elapsedRealtime() + timerMs, null, true)
                rv.setTextColor(R.id.lv_timer, C.TEXT)
            } else {
                rv.setViewVisibility(R.id.lv_timer, View.GONE)
                rv.setViewVisibility(R.id.lv_big, View.VISIBLE)
                rv.setTextViewText(R.id.lv_big, big)
                rv.setTextColor(R.id.lv_big, C.TEXT)
            }
            val compact = hDp < 135
            if (compact) sub = ""
            rv.setTextViewText(R.id.lv_sub, sub)
            rv.setTextColor(R.id.lv_sub, C.SUB)
            rv.setViewVisibility(R.id.lv_sub, if (sub.isEmpty()) View.GONE else View.VISIBLE)
            // 진행 막대: 출근~퇴근 사이에서 얼마나 지났나
            val total = java.time.Duration.between(today.atTime(START), today.atTime(end)).toMinutes().toInt().coerceAtLeast(1)
            val passed = java.time.Duration.between(today.atTime(START), now).toMinutes().toInt().coerceIn(0, total)
            rv.setProgressBar(R.id.lv_bar, 1000, passed * 1000 / total, false)
            rv.setViewVisibility(R.id.lv_bar, if (timerMs >= 0) View.VISIBLE else View.GONE)

            // 오늘 일정 (끝나지 않은 것 위로)
            val evs = try { sortDay(ctx, today, Store.loadCache(ctx, YearMonth.from(today)).filter { it.covers(today) }) } catch (e: Exception) { emptyList() }
            val rows = intArrayOf(R.id.lv_e1, R.id.lv_e2, R.id.lv_e3, R.id.lv_e4)
            // 위젯 높이에서 시간 영역을 뺀 만큼만 줄을 보인다
            val avail = hDp - 20 - 38 - (if (sub.isEmpty()) 0 else 14) - (if (timerMs >= 0) 8 else 0) - 6
            val fit = (avail / 17).coerceIn(1, 4)
            val pending = evs.filter { !it.done }
            val needMore = pending.size > fit
            val shownN = if (needMore) (fit - 1).coerceAtLeast(1) else pending.size
            for ((i, rid) in rows.withIndex()) {
                val e = pending.getOrNull(i)
                if (e == null || i >= shownN) rv.setViewVisibility(rid, View.GONE) else {
                    rv.setViewVisibility(rid, View.VISIBLE)
                    rv.setTextViewText(rid, "• " + stripPrefix(e.title))
                    rv.setTextColor(rid, C.TEXT)
                }
            }
            val moreTxt = if (evs.isEmpty()) "오늘 일정 없음" else if (pending.isEmpty()) "오늘 일정 모두 완료 ✅" else if (needMore) "외 ${pending.size - shownN}건" else ""
            rv.setTextViewText(R.id.lv_more, moreTxt)
            rv.setTextColor(R.id.lv_more, C.SUB)
            rv.setViewVisibility(R.id.lv_more, if (moreTxt.isEmpty()) View.GONE else View.VISIBLE)

            // 위쪽(시간)을 누르면 야근 전환, 아래(일정)를 누르면 앱 열기
            rv.setOnClickPendingIntent(R.id.lv_top, PendingIntent.getBroadcast(ctx, 910, Intent(ctx, LeaveWidget::class.java).setAction(ACT_OT), FLAGS))
            rv.setOnClickPendingIntent(R.id.lv_events, PendingIntent.getActivity(ctx, 911,
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), FLAGS))

            if (schedule && next != null) {
                // 퇴근·출근 시각이 되면 화면을 한 번 다시 그린다 (정확한 알람 권한 없이 가까운 때에 맞춘다)
                try {
                    val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                    val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + 1000
                    am.set(AlarmManager.RTC, at, PendingIntent.getBroadcast(ctx, 912, Intent(ctx, LeaveWidget::class.java).setAction(ACT_TICK), FLAGS))
                } catch (e: Exception) { }
            }
            return rv
        }
    }
}
