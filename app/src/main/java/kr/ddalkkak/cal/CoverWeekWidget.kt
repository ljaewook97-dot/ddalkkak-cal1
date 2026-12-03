package kr.ddalkkak.cal

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** 플립 커버 화면용 주간 위젯: 이번 주 한 줄 + 오늘·내일 일정(○ 눌러 완료) */
class CoverWeekWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        render(ctx)
        fetchAsync(ctx, goAsync())
    }
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, o: android.os.Bundle) { render(ctx) }
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            ACT_PREV -> { Store.setCoverWeekOffset(ctx, Store.coverWeekOffset(ctx) - 1); render(ctx); fetchAsync(ctx, goAsync()) }
            ACT_NEXT -> { Store.setCoverWeekOffset(ctx, Store.coverWeekOffset(ctx) + 1); render(ctx); fetchAsync(ctx, goAsync()) }
            ACT_TODAY -> { Store.setCoverWeekOffset(ctx, 0); render(ctx); fetchAsync(ctx, goAsync()) }
            else -> super.onReceive(ctx, intent)
        }
    }

    companion object {
        const val ACT_PREV = "kr.ddalkkak.cal.CW_PREV"
        const val ACT_NEXT = "kr.ddalkkak.cal.CW_NEXT"
        const val ACT_TODAY = "kr.ddalkkak.cal.CW_TODAY"
        private val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        fun weekStart(offset: Int): LocalDate {
            val t = LocalDate.now()
            return t.minusDays((t.dayOfWeek.value % 7).toLong()).plusWeeks(offset.toLong())
        }

        private fun fetchAsync(ctx: Context, pr: android.content.BroadcastReceiver.PendingResult?) {
            val app = ctx.applicationContext
            Thread {
                try {
                    val s = weekStart(Store.coverWeekOffset(app))
                    for (ym in listOf(YearMonth.from(s), YearMonth.from(s.plusDays(7)), YearMonth.now()).distinct()) Repo.fetchSync(app, ym)
                    render(app)
                } catch (e: Exception) { } finally { pr?.finish() }
            }.start()
        }

        fun render(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, CoverWeekWidget::class.java))
            if (ids.isEmpty()) return
            Themes.apply(ctx)
            for (id in ids) {
                val o = mgr.getAppWidgetOptions(id)
                val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).let { if (it <= 0) 339 else it }
                val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).let { if (it <= 0) 352 else it }
                mgr.updateAppWidget(id, build(ctx, Store.coverWeekOffset(ctx), Store.widgetOpacity(ctx, id), w, h, id))
                mgr.notifyAppWidgetViewDataChanged(id, R.id.cw_list)
            }
        }

        private fun eventsOn(ctx: Context, d: LocalDate, wt: String, wk: String): List<Ev> =
            sortDay(ctx, d, filterEvents(ctx, Store.loadCache(ctx, YearMonth.from(d)), wt, wk).filter { it.covers(d) })

        /** 그 주(일~토)의 일정을 날짜별로 이어서: 여러 날 일정은 주 안의 첫 날에 한 번만 */
        fun weekItems(ctx: Context, offset: Int, wt: String, wk: String): List<Pair<LocalDate, Ev>> {
            val start = weekStart(offset)
            val seen = HashSet<String>()
            val out = ArrayList<Pair<LocalDate, Ev>>()
            for (i in 0..6) {
                val day = start.plusDays(i.toLong())
                for (e in eventsOn(ctx, day, wt, wk)) if (seen.add(e.id)) out.add(day to e)
            }
            return out
        }

        /** 목록 한 줄 (○ 눌러 완료/되돌리기, 글자 눌러 그 날짜 열기) */
        fun listRow(ctx: Context, items: List<Pair<LocalDate, Ev>>, i: Int): RemoteViews {
            val (day, e) = items[i]
            val today = LocalDate.now()
            val row = RemoteViews(ctx.packageName, R.layout.widget_cover_row)
            val first = i == 0 || items[i - 1].first != day
            row.setTextViewText(R.id.cr_lbl, if (first) agendaDayLabel(day) else "")
            row.setTextColor(R.id.cr_lbl, if (day == today) C.ACCENT else if (day.dayOfWeek.value == 7 || Holidays.name(day) != null) C.RED else C.SUB)
            val sb = SpannableStringBuilder()
            val (solid, _) = Themes.styleFor(ctx, evType(ctx, e))
            if (!solid) { sb.append("▌"); sb.setSpan(ForegroundColorSpan(kindColor(e.kind)), 0, 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE) }
            val s1 = sb.length
            sb.append(" " + (if (e.time.isNotEmpty()) e.time + " " else "") + stripPrefix(e.title) +
                (if (e.endDay.isAfter(e.startDay) && e.endDay.isAfter(day)) "  ~${e.endDay.monthValue}/${e.endDay.dayOfMonth}" else "") + " ")
            styleLabel(ctx, sb, s1, sb.length, e)
            if (e.done) {
                sb.setSpan(android.text.style.StrikethroughSpan(), s1, sb.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(ForegroundColorSpan(C.SUB), s1, sb.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            row.setTextViewText(R.id.cr_txt, sb)
            row.setTextViewText(R.id.cr_chk, if (e.done) "✓" else "○")
            row.setTextColor(R.id.cr_chk, if (e.done) C.ACCENT else C.SUB)
            row.setOnClickFillInIntent(R.id.cr_chk, Intent().putExtra("toggle", e.id).putExtra("to", !e.done))
            row.setOnClickFillInIntent(R.id.cr_txt, Intent().setData(Uri.parse("ddcal://day/$day/view")).putExtra("date", day.toString()))
            return row
        }

        fun build(ctx: Context, offset: Int, opacity: Int, wDp: Int, hDp: Int, widgetId: Int = 1): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_cover_week)
            val d = ctx.resources.displayMetrics.density
            rv.setInt(R.id.cw_bg, "setColorFilter", C.BG)
            rv.setInt(R.id.cw_bg, "setImageAlpha", opacity.coerceIn(0, 100) * 255 / 100)
            val wt = Store.widgetType(ctx, widgetId); val wk = Store.widgetKind(ctx, widgetId)
            // 전체 · 업무 · 개인 탭 (선택한 탭은 알약 배경)
            for ((i, tab) in listOf(Triple(R.id.cw_f_all, "", 0), Triple(R.id.cw_f_work, "work", 1), Triple(R.id.cw_f_personal, "personal", 2)).withIndex()) {
                val (vid, type, _) = tab
                val on = wk.isEmpty() && wt == type
                rv.setTextColor(vid, if (on) C.TEXT else C.SUB)
                rv.setInt(vid, "setBackgroundResource", if (on) (if (C.LIGHT) R.drawable.pill_bg_light else R.drawable.pill_bg) else 0)
                rv.setOnClickPendingIntent(vid, PendingIntent.getBroadcast(ctx, 940 + widgetId * 3 + i, Intent(ctx, CalendarWidget::class.java)
                    .setAction(WidgetUpdater.ACT_FILTER).putExtra("wid", widgetId).putExtra("type", type), FLAGS))
            }
            val start = weekStart(offset)
            val today = LocalDate.now()
            val end = start.plusDays(6)
            rv.setTextViewText(R.id.cw_title, if (offset == 0) "이번 주" else "${start.monthValue}/${start.dayOfMonth} ~ ${end.monthValue}/${end.dayOfMonth}")
            rv.setTextColor(R.id.cw_title, C.TEXT)
            for (vid in intArrayOf(R.id.cw_today, R.id.cw_prev, R.id.cw_next)) rv.setTextColor(vid, C.TEXT)
            rv.setInt(R.id.cw_today, "setBackgroundResource", if (C.LIGHT) R.drawable.pill_bg_light else R.drawable.pill_bg)
            rv.setOnClickPendingIntent(R.id.cw_prev, PendingIntent.getBroadcast(ctx, 931, Intent(ctx, CoverWeekWidget::class.java).setAction(ACT_PREV), FLAGS))
            rv.setOnClickPendingIntent(R.id.cw_next, PendingIntent.getBroadcast(ctx, 932, Intent(ctx, CoverWeekWidget::class.java).setAction(ACT_NEXT), FLAGS))
            rv.setOnClickPendingIntent(R.id.cw_today, PendingIntent.getBroadcast(ctx, 933, Intent(ctx, CoverWeekWidget::class.java).setAction(ACT_TODAY), FLAGS))

            // 한 주 띠 (비트맵)
            val wPx = ((wDp - 24) * d).toInt().coerceAtLeast(200)
            val hPx = (88 * d).toInt()
            val bmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val colW = wPx / 7f
            val wkNames = arrayOf("일", "월", "화", "수", "목", "금", "토")
            for (i in 0..6) {
                val day = start.plusDays(i.toLong())
                val cx = colW * i + colW / 2f
                val hol = Holidays.name(day) != null
                val base = if (i == 0 || hol) C.RED else if (i == 6) C.BLUE else C.TEXT
                p.textAlign = Paint.Align.CENTER
                p.typeface = Typeface.DEFAULT
                p.textSize = 13f * d
                p.color = if (i == 0 || hol) C.RED else if (i == 6) C.BLUE else C.SUB
                c.drawText(wkNames[i], cx, 16f * d, p)
                val cy = 44f * d
                if (day == today) {
                    p.style = Paint.Style.FILL; p.color = C.TODAY
                    c.drawCircle(cx, cy, 19f * d, p)
                    p.color = C.ON_TODAY; p.typeface = Typeface.DEFAULT_BOLD
                } else { p.color = base; p.typeface = Typeface.DEFAULT }
                p.textSize = 22f * d
                val fm = p.fontMetrics
                c.drawText(day.dayOfMonth.toString(), cx, cy - (fm.ascent + fm.descent) / 2f, p)
                // 그 날 일정 점 (최대 4개)
                val evs = eventsOn(ctx, day, wt, wk)
                val n = evs.size.coerceAtMost(4)
                p.style = Paint.Style.FILL
                for (k in 0 until n) {
                    p.color = kindColor(evs[k].kind)
                    c.drawCircle(cx + (k - (n - 1) / 2f) * 9f * d, 76f * d, 3.2f * d, p)
                }
            }
            rv.setImageViewBitmap(R.id.cw_strip, bmp)

            // 그 주 일정 전부: 스크롤 가능한 목록(어댑터)
            val items = weekItems(ctx, offset, wt, wk)
            rv.setViewVisibility(R.id.cw_empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
            rv.setViewVisibility(R.id.cw_list, if (items.isEmpty()) View.GONE else View.VISIBLE)
            rv.setTextColor(R.id.cw_empty, C.SUB)
            rv.setTextViewText(R.id.cw_empty, if (offset == 0) "이번 주 일정이 없어요 🎉" else "이 주는 일정이 없어요")
            val svc = Intent(ctx, CoverWeekService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            svc.data = Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME))
            rv.setRemoteAdapter(R.id.cw_list, svc)
            rv.setPendingIntentTemplate(R.id.cw_list, PendingIntent.getActivity(ctx, 950 + widgetId,
                Intent(ctx, ActionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE))
            return rv
        }
    }
}

/** 커버 주간 위젯의 스크롤 목록 */
class CoverWeekService : android.widget.RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val ctx = applicationContext
        val wid = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        return object : RemoteViewsFactory {
            var items: List<Pair<LocalDate, Ev>> = emptyList()
            fun load() { Themes.apply(ctx); items = CoverWeekWidget.weekItems(ctx, Store.coverWeekOffset(ctx), Store.widgetType(ctx, wid), Store.widgetKind(ctx, wid)) }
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
