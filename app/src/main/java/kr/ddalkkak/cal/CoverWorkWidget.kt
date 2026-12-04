package kr.ddalkkak.cal

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

/**
 * 플립 커버 화면용 업무 위젯: 퇴근까지 남은 시간 + 오늘의 업무.
 * 오늘 업무가 없으면 이번 주 업무를 보여 준다. 목록은 스크롤.
 */
class CoverWorkWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        render(ctx)
        val pr = goAsync()
        val app = ctx.applicationContext
        Thread {
            try {
                val s = CoverWeekWidget.weekStart(0)
                for (ym in listOf(YearMonth.from(s), YearMonth.from(s.plusDays(6)), YearMonth.now()).distinct()) Repo.fetchSync(app, ym)
                render(app)
            } catch (e: Exception) { } finally { pr.finish() }
        }.start()
    }
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, o: android.os.Bundle) { render(ctx) }
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            ACT_OT -> {
                val today = LocalDate.now().toString()
                Store.setOvertimeDate(ctx, if (Store.overtimeDate(ctx) == today) "" else today)
                WidgetUpdater.render(ctx)
            }
            ACT_TICK -> { WorkModeService.checkExpired(ctx); render(ctx) }
            ACT_MODE_OFF -> { WorkModeService.stop(ctx); WidgetUpdater.render(ctx) }
            else -> super.onReceive(ctx, intent)
        }
    }

    companion object {
        const val ACT_OT = "kr.ddalkkak.cal.CK_OT"
        const val ACT_TICK = "kr.ddalkkak.cal.CK_TICK"
        const val ACT_MODE_OFF = "kr.ddalkkak.cal.CK_MODE_OFF"
        private val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        private val START = LocalTime.of(8, 0)
        private val OT_END = LocalTime.of(21, 0)

        /** (머리말, 목록): 오늘부터 다가오는 미완료 업무(다음 달 말까지), 날짜순 */
        fun workItems(ctx: Context, today: LocalDate = LocalDate.now()): Pair<String, List<Pair<LocalDate, Ev>>> {
            val out = agendaEvents(ctx, "work", "", AGENDA_DAYS)
            return "다가오는 업무 ${out.size}건" to out
        }

        fun render(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, CoverWorkWidget::class.java))
            if (ids.isEmpty()) return
            Themes.apply(ctx)
            for (id in ids) {
                mgr.updateAppWidget(id, build(ctx, LocalDateTime.now(), Store.widgetOpacity(ctx, id), true, id))
                mgr.notifyAppWidgetViewDataChanged(id, R.id.ck_list)
            }
        }

        fun build(ctx: Context, now: LocalDateTime, opacity: Int, schedule: Boolean, widgetId: Int = 1): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_cover_work)
            rv.setInt(R.id.ck_bg, "setColorFilter", C.BG)
            rv.setInt(R.id.ck_bg, "setImageAlpha", opacity.coerceIn(0, 100) * 255 / 100)
            val today = now.toLocalDate()
            val ot = Store.overtimeDate(ctx) == today.toString()
            val end = if (ot) OT_END else LeaveWidget.endOf(today)
            val off = today.dayOfWeek.value >= 6 || Holidays.isHoliday(today)
            val nowT = now.toLocalTime()
            val fmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
            var big = ""; var label = "퇴근까지"; var sub = ""; var timerMs = -1L; var next: LocalDateTime? = null
            when {
                off -> { big = "쉬는 날 🌿"; label = "오늘은"; next = today.plusDays(1).atStartOfDay().plusMinutes(1) }
                nowT.isBefore(START) -> { big = "출근 전"; label = "오늘"; sub = "08:00 출근"; next = today.atTime(START) }
                nowT.isBefore(end) -> {
                    timerMs = java.time.Duration.between(now, today.atTime(end)).toMillis()
                    sub = "시간을 누르면 야근(21:00) 전환"
                    next = today.atTime(end)
                }
                else -> { big = "퇴근! 🎉"; label = "오늘 일 끝"; sub = if (!ot && nowT.isBefore(OT_END)) "야근이면 눌러서 21:00까지로" else ""; next = today.plusDays(1).atStartOfDay().plusMinutes(1) }
            }
            rv.setTextViewText(R.id.ck_date, today.format(java.time.format.DateTimeFormatter.ofPattern("MM.dd(E)", java.util.Locale.KOREAN)))
            rv.setTextColor(R.id.ck_date, C.TEXT)
            rv.setTextColor(R.id.ck_clock, C.TEXT)
            rv.setTextViewText(R.id.ck_end, if (off) "" else (if (ot) "야근 " else "퇴근 ") + end.format(fmt))
            rv.setTextColor(R.id.ck_end, C.ACCENT)
            val modeOn = Store.workMode(ctx)
            rv.setTextViewText(R.id.ck_mode, if (modeOn) "● 업무모드 ON" else "○ 업무모드 OFF")
            rv.setTextColor(R.id.ck_mode, if (modeOn) C.ACCENT else C.SUB)
            rv.setOnClickPendingIntent(R.id.ck_mode, if (modeOn)
                PendingIntent.getBroadcast(ctx, 915, Intent(ctx, CoverWorkWidget::class.java).setAction(ACT_MODE_OFF), FLAGS)
                else PendingIntent.getActivity(ctx, 916, Intent(ctx, ActionActivity::class.java).putExtra("workmode", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS))
            rv.setTextViewText(R.id.ck_label, label); rv.setTextColor(R.id.ck_label, C.SUB)
            if (timerMs >= 0) {
                rv.setViewVisibility(R.id.ck_timer, View.VISIBLE); rv.setViewVisibility(R.id.ck_big, View.GONE)
                rv.setChronometerCountDown(R.id.ck_timer, true)
                rv.setChronometer(R.id.ck_timer, SystemClock.elapsedRealtime() + timerMs, null, true)
                rv.setTextColor(R.id.ck_timer, C.TEXT)
            } else {
                rv.setViewVisibility(R.id.ck_timer, View.GONE); rv.setViewVisibility(R.id.ck_big, View.VISIBLE)
                rv.setTextViewText(R.id.ck_big, big); rv.setTextColor(R.id.ck_big, C.TEXT)
            }
            rv.setTextViewText(R.id.ck_sub, sub); rv.setTextColor(R.id.ck_sub, C.SUB)
            rv.setViewVisibility(R.id.ck_sub, if (sub.isEmpty()) View.GONE else View.VISIBLE)
            val total = java.time.Duration.between(today.atTime(START), today.atTime(end)).toMinutes().toInt().coerceAtLeast(1)
            val passed = java.time.Duration.between(today.atTime(START), now).toMinutes().toInt().coerceIn(0, total)
            rv.setProgressBar(R.id.ck_bar, 1000, passed * 1000 / total, false)
            rv.setViewVisibility(R.id.ck_bar, if (timerMs >= 0) View.VISIBLE else View.GONE)

            val (head, items) = workItems(ctx, today)
            rv.setTextViewText(R.id.ck_head, head); rv.setTextColor(R.id.ck_head, C.ACCENT)
            rv.setViewVisibility(R.id.ck_empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
            rv.setViewVisibility(R.id.ck_list, if (items.isEmpty()) View.GONE else View.VISIBLE)
            rv.setTextViewText(R.id.ck_empty, "다가오는 업무가 없어요 🎉"); rv.setTextColor(R.id.ck_empty, C.SUB)
            val svc = Intent(ctx, CoverWorkService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            svc.data = Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME))
            rv.setRemoteAdapter(R.id.ck_list, svc)
            rv.setPendingIntentTemplate(R.id.ck_list, PendingIntent.getActivity(ctx, 960 + widgetId,
                Intent(ctx, ActionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE))
            rv.setOnClickPendingIntent(R.id.ck_top, PendingIntent.getBroadcast(ctx, 913, Intent(ctx, CoverWorkWidget::class.java).setAction(ACT_OT), FLAGS))

            if (schedule && next != null) {
                try {
                    val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                    val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + 1000
                    am.set(AlarmManager.RTC, at, PendingIntent.getBroadcast(ctx, 914, Intent(ctx, CoverWorkWidget::class.java).setAction(ACT_TICK), FLAGS))
                } catch (e: Exception) { }
            }
            return rv
        }
    }
}

/** 커버 업무 위젯의 스크롤 목록 */
class CoverWorkService : android.widget.RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val ctx = applicationContext
        return object : RemoteViewsFactory {
            var items: List<Pair<LocalDate, Ev>> = emptyList()
            fun load() { Themes.apply(ctx); items = CoverWorkWidget.workItems(ctx).second }
            override fun onCreate() = load()
            override fun onDataSetChanged() = load()
            override fun onDestroy() {}
            override fun getCount() = items.size
            override fun getViewAt(position: Int): RemoteViews =
                if (position in items.indices) CoverWeekWidget.listRow(ctx, items, position) else RemoteViews(ctx.packageName, R.layout.widget_cover_row)
            override fun getLoadingView(): RemoteViews? = null
            override fun getViewTypeCount() = 1
            override fun getItemId(position: Int) = position.toLong()
            override fun hasStableIds() = false
        }
    }
}
