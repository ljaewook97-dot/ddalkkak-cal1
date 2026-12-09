package kr.ddalkkak.cal

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.View
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.YearMonth

open class CalendarWidget : AppWidgetProvider() {
    override fun onEnabled(context: Context) {
        SyncJobService.schedule(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        SyncJobService.schedule(context)
        WidgetUpdater.render(context)
        WidgetUpdater.fetchAsync(context, goAsync())
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        for (id in appWidgetIds) Store.clearWidgetOpacity(context, id)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: android.os.Bundle) {
        WidgetUpdater.render(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WidgetUpdater.ACT_PREV -> {
                Store.setWidgetYm(context, Store.widgetYm(context).minusMonths(1))
                WidgetUpdater.render(context)
                WidgetUpdater.fetchAsync(context, goAsync())
            }
            WidgetUpdater.ACT_NEXT -> {
                Store.setWidgetYm(context, Store.widgetYm(context).plusMonths(1))
                WidgetUpdater.render(context)
                WidgetUpdater.fetchAsync(context, goAsync())
            }
            WidgetUpdater.ACT_FILTER -> {
                val id = intent.getIntExtra("wid", 0)
                if (id != 0) {
                    Store.setWidgetFilter(context, id, intent.getStringExtra("type") ?: "", "")
                    WidgetUpdater.render(context)
                }
            }
            WidgetUpdater.ACT_TODAY, WidgetUpdater.ACT_REFRESH -> {
                if (intent.action == WidgetUpdater.ACT_TODAY) Store.setWidgetYm(context, YearMonth.now())
                WidgetUpdater.render(context)
                WidgetUpdater.fetchAsync(context, goAsync())
            }
            else -> super.onReceive(context, intent)
        }
    }
}

/** View 를 만드는 작업은 메인 스레드에서만 가능하므로, 다른 스레드에서 불러도 메인에서 실행하고 결과를 기다린다 */
fun <T> onMainBlocking(f: () -> T): T {
    if (Looper.myLooper() == Looper.getMainLooper()) return f()
    var result: Any? = null
    var err: Throwable? = null
    val latch = CountDownLatch(1)
    Handler(Looper.getMainLooper()).post {
        try { result = f() } catch (t: Throwable) { err = t }
        latch.countDown()
    }
    if (!latch.await(10, TimeUnit.SECONDS)) throw IllegalStateException("화면 처리 시간 초과")
    err?.let { throw it }
    @Suppress("UNCHECKED_CAST")
    return result as T
}

/** "(밈) 참여기관 협의" -> "참여기관 협의" : 앞의 (접두어)를 뗀다 */
fun stripPrefix(title: String): String {
    val t = title.trim()
    val stripped = t.replace(Regex("^[(\\[（][^)\\]）]{1,8}[)\\]）]\\s*"), "")
    return if (stripped.isEmpty()) t else stripped
}

/** 칸 너비(글자 수 budget, 한글 1칸 기준)에 들어가도록 제목을 자른다 */
fun fitTitle(title: String, budget: Float): String {
    val t = stripPrefix(title)
    var used = 0f
    val sb = StringBuilder()
    for (ch in t) {
        val code = ch.code
        val wide = (code in 0x1100..0x11FF) || (code in 0x3130..0x318F) || (code in 0xAC00..0xD7AF) || (code in 0x4E00..0x9FFF)
        val w = if (wide) 1f else 0.55f
        if (used + w > budget && sb.length >= 2) break
        used += w
        sb.append(ch)
    }
    return sb.toString()
}

object WidgetUpdater {
    const val ACT_PREV = "kr.ddalkkak.cal.PREV"
    const val ACT_NEXT = "kr.ddalkkak.cal.NEXT"
    const val ACT_TODAY = "kr.ddalkkak.cal.TODAY"
    const val ACT_REFRESH = "kr.ddalkkak.cal.REFRESH"
    const val ACT_FILTER = "kr.ddalkkak.cal.FILTER"

    private val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun bcast(ctx: Context, action: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(ctx, code, Intent(ctx, CalendarWidget::class.java).setAction(action), FLAGS)

    private fun dayIntent(ctx: Context, date: LocalDate, add: Boolean, code: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .setData(Uri.parse("ddcal://day/$date/" + (if (add) "add" else "view")))
            .putExtra("date", date.toString())
            .putExtra("add", add)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(ctx, code, i, FLAGS)
    }

    private fun appIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(ctx, 7, i, FLAGS)
    }

    fun fetchAsync(ctx: Context, pr: BroadcastReceiver.PendingResult?) {
        val app = ctx.applicationContext
        Thread {
            try {
                Repo.fetchSync(app, Store.widgetYm(app))
                if (Store.widgetYm(app) != YearMonth.now()) Repo.fetchSync(app, YearMonth.now())
                Store.setWidgetErr(app, false)
            } catch (e: Exception) {
                Store.setWidgetErr(app, Store.token(app).isNotEmpty())
            }
            render(app)
            pr?.finish()
        }.start()
    }

    fun render(ctx: Context) {
        renderMonth(ctx)
        try { renderAgenda(ctx); renderDday(ctx); LeaveWidget.render(ctx); CoverWeekWidget.render(ctx); CoverWorkWidget.render(ctx) } catch (e: Exception) { /* 보조 위젯 실패가 월 위젯을 막지 않게 */ }
    }

    private fun renderMonth(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val coverIds = mgr.getAppWidgetIds(ComponentName(ctx, CoverCalendarWidget::class.java)).toSet()
        val ids = mgr.getAppWidgetIds(ComponentName(ctx, CalendarWidget::class.java)) + coverIds
        if (ids.isEmpty()) return
        Themes.apply(ctx)
        val ym = Store.widgetYm(ctx)
        val evs = Store.loadCache(ctx, ym)
        val err = Store.widgetErr(ctx)
        for (id in ids) {
            val o = mgr.getAppWidgetOptions(id)
            val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).let { if (it <= 0) 340 else it }
            val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).let { if (it <= 0) 480 else it }
            applyWidgetColors(ctx, id)
            mgr.updateAppWidget(id, buildViews(ctx, ym, filterEvents(ctx, evs, Store.widgetType(ctx, id), Store.widgetKind(ctx, id)), err, w, h, id, Store.widgetOpacity(ctx, id), id in coverIds))
        }
        Themes.apply(ctx)
    }

    /** 위젯 화면(RemoteViews)을 만든다. 미리보기 테스트에서도 이 함수를 그대로 쓴다. */
    fun buildViews(ctx: Context, ym: YearMonth, evs: List<Ev>, err: Boolean, wDp: Int, hDp: Int, widgetId: Int, opacity: Int, cover: Boolean = false): RemoteViews {
        val rv = RemoteViews(ctx.packageName, R.layout.widget_month)

        // 배경: 색은 고정, 투명도만 조절 (칸/글자는 그대로 보인다)
        rv.setInt(R.id.w_bg, "setColorFilter", C.BG)
        rv.setInt(R.id.w_bg, "setImageAlpha", (opacity.coerceIn(0, 100) * 255 / 100))
        val light = C.TEXT
        rv.setTextColor(R.id.w_title, light)
        rv.setTextColor(R.id.w_today, light)
        rv.setInt(R.id.w_today, "setBackgroundResource", if (C.LIGHT) R.drawable.pill_bg_light else R.drawable.pill_bg)
        for (iid in intArrayOf(R.id.w_prev, R.id.w_next, R.id.w_add, R.id.w_cfg)) rv.setInt(iid, "setColorFilter", light)

        val wk = Store.widgetKind(ctx, widgetId)
        val wt = Store.widgetType(ctx, widgetId)
        // 제목 옆 "전체 · 업무 · 개인" 탭. 폭이 좁으면 한 글자(전·업·개)로 줄이고, 아주 좁으면 감추고 제목 뒤에 필터를 적는다
        val tabMode = if (wDp >= 320) 2 else if (wDp >= 250) 1 else 0
        val tabsOn = tabMode > 0
        val suffix = if (tabsOn && wk.isEmpty()) "" else if (wk.isNotEmpty()) " · $wk" else if (wt.isNotEmpty()) " · " + Notion.typeName(wt) else ""
        val tabs = listOf(Triple(R.id.w_f_all, "", 0), Triple(R.id.w_f_work, "work", 1), Triple(R.id.w_f_personal, "personal", 2))
        val labels = if (tabMode == 2) listOf("전체", "업무", "개인") else listOf("전", "업", "개")
        val dn = ctx.resources.displayMetrics.density
        for ((vid, type, i) in tabs) {
            rv.setViewVisibility(vid, if (tabsOn) View.VISIBLE else View.GONE)
            rv.setTextViewText(vid, labels[i])
            val padPx = ((if (cover) 9 else if (tabMode == 2) 6 else 5) * dn).toInt()
            rv.setViewPadding(vid, padPx, 0, padPx, 0)
            val on = wk.isEmpty() && wt == type
            rv.setTextColor(vid, if (on) C.TEXT else C.SUB)
            rv.setInt(vid, "setBackgroundResource", if (on) (if (C.LIGHT) R.drawable.pill_bg_light else R.drawable.pill_bg) else 0)
            rv.setOnClickPendingIntent(vid, PendingIntent.getBroadcast(ctx, 400 + widgetId * 3 + i,
                Intent(ctx, CalendarWidget::class.java).setAction(ACT_FILTER).putExtra("wid", widgetId).putExtra("type", type), FLAGS))
        }
        rv.setTextViewText(R.id.w_title, (if (ym.year == LocalDate.now().year) "${ym.monthValue}월" else "${ym.year}년 ${ym.monthValue}월") + suffix)
        rv.setTextViewText(R.id.w_status, if (err) "!" else "")
        rv.setOnClickPendingIntent(R.id.w_prev, bcast(ctx, ACT_PREV, 1))
        rv.setOnClickPendingIntent(R.id.w_next, bcast(ctx, ACT_NEXT, 2))
        rv.setOnClickPendingIntent(R.id.w_today, bcast(ctx, ACT_TODAY, 3))
        rv.setOnClickPendingIntent(R.id.w_cfg, PendingIntent.getActivity(ctx, 200 + widgetId,
            Intent(ctx, WidgetConfigActivity::class.java)
                .setData(Uri.parse("ddcal://cfg/$widgetId"))
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS))
        rv.setOnClickPendingIntent(R.id.w_add, dayIntent(ctx, LocalDate.now(), true, 5))
        rv.setOnClickPendingIntent(R.id.w_title, appIntent(ctx))
        if (cover) { rv.setViewVisibility(R.id.w_add, View.GONE); rv.setViewVisibility(R.id.w_cfg, View.GONE) }

        val rows = gridRows(ym)
        rv.setViewVisibility(R.id.row_4, if (rows >= 5) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.row_5, if (rows >= 6) View.VISIBLE else View.GONE)

        // 달력 격자는 앱 화면과 똑같은 MonthView 를 그림(비트맵)으로 넣고, 칸 클릭은 투명 칸이 받는다
        val bmp = onMainBlocking {
            val mv = MonthView(ctx)
            mv.glow = opacity < 70
            mv.lunarOn = if (cover) false else Store.widgetLunar(ctx, widgetId)
            mv.bigNums = cover
            mv.set(ym, LocalDate.of(1970, 1, 1), evs)
            mv.renderBitmap((wDp - 16).coerceAtLeast(100), (hDp - 16 - 36).coerceAtLeast(100))
        }
        rv.setImageViewBitmap(R.id.w_grid, bmp)

        val start = gridStart(ym)
        for (i in 0 until 42) {
            if (i / 7 >= rows) break
            val cellId = ctx.resources.getIdentifier("cell_$i", "id", ctx.packageName)
            if (cellId == 0) continue
            rv.setOnClickPendingIntent(cellId, dayIntent(ctx, start.plusDays(i.toLong()), false, 100 + i))
        }
        return rv
    }
}


/** 오늘부터 일주일 일정을 목록으로 보여 주는 위젯 */
class AgendaWidget : AppWidgetProvider() {
    override fun onEnabled(context: Context) { SyncJobService.schedule(context) }
    override fun onUpdate(context: Context, m: AppWidgetManager, ids: IntArray) {
        SyncJobService.schedule(context)
        WidgetUpdater.render(context)
        WidgetUpdater.fetchAsync(context, goAsync())
    }
    override fun onDeleted(context: Context, ids: IntArray) { for (id in ids) Store.clearWidgetOpacity(context, id) }
    override fun onAppWidgetOptionsChanged(context: Context, m: AppWidgetManager, id: Int, o: android.os.Bundle) { WidgetUpdater.render(context) }
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == WidgetUpdater.ACT_REFRESH) { WidgetUpdater.fetchAsync(context, goAsync()) } else super.onReceive(context, intent)
    }
}

/** D-day 로 표시한 일정의 남은 날을 크게 보여 주는 위젯 */
class DdayWidget : AppWidgetProvider() {
    override fun onEnabled(context: Context) { SyncJobService.schedule(context) }
    override fun onUpdate(context: Context, m: AppWidgetManager, ids: IntArray) {
        SyncJobService.schedule(context)
        WidgetUpdater.render(context)
        WidgetUpdater.fetchAsync(context, goAsync())
    }
    override fun onDeleted(context: Context, ids: IntArray) { for (id in ids) Store.clearWidgetOpacity(context, id) }
}

/** 오늘부터 7일간(오늘 이전의 안 끝난 일정은 제외) 일정, 날짜 → 시간 순 */
/** 위젯이 불러 두는 범위(지난달~다음달)에 맞춰 다음 달 말까지 */
const val AGENDA_DAYS = 62

fun agendaEvents(ctx: Context, type: String, kind: String, days: Int = 7): List<Pair<LocalDate, Ev>> {
    val today = LocalDate.now()
    val ymL = (listOf(YearMonth.from(today.minusDays(1))) + generateSequence(YearMonth.from(today)) { it.plusMonths(1) }.takeWhile { !it.isAfter(YearMonth.from(today.plusDays(days.toLong()))) }.toList()).distinct()
    val all = ymL.flatMap { Store.loadCache(ctx, it) }.distinctBy { it.id }
    val list = filterEvents(ctx, all, type, kind).filter { !it.done }
    val out = ArrayList<Pair<LocalDate, Ev>>()
    for (i in 0 until days) {
        val d = today.plusDays(i.toLong())
        // 여러 날 일정은 첫날과 오늘에만 보인다
        for (e in sortDay(ctx, d, list.filter { it.covers(d) && (it.startDay == d || i == 0) })) out.add(d to e)
    }
    return out
}

fun agendaDayLabel(d: LocalDate): String {
    val t = LocalDate.now()
    return when (d) {
        t -> "오늘"
        t.plusDays(1) -> "내일"
        else -> "${d.monthValue}/${d.dayOfMonth} " + d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.KOREAN)
    }
}

private fun WidgetUpdater.bgAndHeader(ctx: Context, rv: RemoteViews, id: Int, opacity: Int, title: String, err: Boolean) {
    rv.setInt(R.id.w_bg, "setColorFilter", C.BG)
    rv.setInt(R.id.w_bg, "setImageAlpha", (opacity.coerceIn(0, 100) * 255 / 100))
    rv.setTextColor(R.id.w_title, C.TEXT)
    rv.setInt(R.id.w_accent, "setColorFilter", C.ACCENT)
    for (iid in intArrayOf(R.id.w_add, R.id.w_cfg)) rv.setInt(iid, "setColorFilter", C.TEXT)
    rv.setTextViewText(R.id.w_title, title)
    rv.setTextViewText(R.id.w_status, if (err) "!" else "")
    val fl = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    rv.setOnClickPendingIntent(R.id.w_cfg, PendingIntent.getActivity(ctx, 200 + id,
        Intent(ctx, WidgetConfigActivity::class.java).setData(Uri.parse("ddcal://cfg/$id"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fl))
    rv.setOnClickPendingIntent(R.id.w_add, PendingIntent.getActivity(ctx, 300 + id,
        Intent(ctx, MainActivity::class.java).setData(Uri.parse("ddcal://day/${LocalDate.now()}/add"))
            .putExtra("date", LocalDate.now().toString()).putExtra("add", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), fl))
}

private fun dayPending(ctx: Context, d: LocalDate, code: Int): PendingIntent =
    PendingIntent.getActivity(ctx, code,
        Intent(ctx, MainActivity::class.java).setData(Uri.parse("ddcal://day/$d/view"))
            .putExtra("date", d.toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

/** 위젯별 글자색: 배경이 투명하면 배경화면 위에서 읽혀야 하므로 밝은/어두운 글자를 따로 고른다 */
fun applyWidgetColors(ctx: Context, id: Int) {
    Themes.apply(ctx)
    val op = Store.widgetOpacity(ctx, id)
    val mode = Store.widgetText(ctx, id)
    if (mode == "auto" && op >= 55) return
    val light = when (mode) { "light" -> true; "dark" -> false; else -> true }
    if (light) {
        C.TEXT = Color.parseColor("#f4f6fa"); C.SUB = Color.parseColor("#c9d0dc"); C.BG = Color.parseColor("#14161b")
        C.SEL = Color.parseColor("#2a2e38"); C.LINE = Color.parseColor("#66ffffff"); C.CARD = Color.parseColor("#1e2128")
        C.RED = Color.parseColor("#ff7b7b"); C.BLUE = Color.parseColor("#7fb2ff")
    } else {
        C.TEXT = Color.parseColor("#1b2230"); C.SUB = Color.parseColor("#465064"); C.BG = Color.parseColor("#ffffff")
        C.SEL = Color.parseColor("#e6e9ef"); C.LINE = Color.parseColor("#55000000"); C.CARD = Color.parseColor("#f1f3f6")
        C.RED = Color.parseColor("#d93025"); C.BLUE = Color.parseColor("#1a5fd0")
    }
}

fun WidgetUpdater.renderAgenda(ctx: Context) {
    val mgr = AppWidgetManager.getInstance(ctx)
    val ids = mgr.getAppWidgetIds(ComponentName(ctx, AgendaWidget::class.java))
    if (ids.isEmpty()) return
    Themes.apply(ctx)
    for (id in ids) {
        applyWidgetColors(ctx, id)
        val rv = buildAgenda(ctx, id, Store.widgetType(ctx, id), Store.widgetKind(ctx, id), Store.widgetOpacity(ctx, id), Store.widgetErr(ctx))
        mgr.updateAppWidget(id, rv)
        mgr.notifyAppWidgetViewDataChanged(id, R.id.ag_list)
    }
    Themes.apply(ctx)
}

/** 갤럭시 Z 플립 커버 화면(플렉스 윈도우)에 올리는 달력 위젯. 그리는 방식은 일반 달력 위젯과 같다 */
class CoverCalendarWidget : CalendarWidget()

/** 개인/업무 라벨 스타일(은은한 배경·꽉 찬 색·띠+글자)을 위젯 목록의 글자에도 적용한다 */
fun styleLabel(ctx: Context, sb: SpannableStringBuilder, from: Int, to: Int, e: Ev, done: Boolean = false) {
    val kc = kindColor(e.kind)
    val (solid, minimal) = Themes.styleFor(ctx, evType(ctx, e))
    val fg = if (solid) (if (Themes.luminance(kc) > 0.62f) Color.parseColor("#10151f") else Color.WHITE) else C.TEXT
    sb.setSpan(ForegroundColorSpan(fg), from, to, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    if (solid) sb.setSpan(android.text.style.BackgroundColorSpan(kc), from, to, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    else if (!minimal) sb.setSpan(android.text.style.BackgroundColorSpan((kc and 0xffffff) or 0x40000000), from, to, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
}

/** 주 단위 구분: 각 주 맨 앞에 제목 줄(Ev=null)을 끼워 넣는다 (일요일 시작) */
fun agendaWeekRows(items: List<Pair<LocalDate, Ev>>): List<Pair<LocalDate, Ev?>> {
    fun ws(d: LocalDate) = d.minusDays((d.dayOfWeek.value % 7).toLong())
    val out = ArrayList<Pair<LocalDate, Ev?>>()
    var cur: LocalDate? = null
    for ((d, e) in items) {
        val w = ws(d)
        if (w != cur) { out.add(w to null); cur = w }
        out.add(d to e)
    }
    return out
}

fun agendaWeekLabel(w: LocalDate): String {
    val t = LocalDate.now()
    val base = t.minusDays((t.dayOfWeek.value % 7).toLong())
    val e = w.plusDays(6)
    val rng = "${w.monthValue}/${w.dayOfMonth} ~ ${e.monthValue}/${e.dayOfMonth}"
    return when (w) { base -> "이번 주  $rng"; base.plusDays(7) -> "다음 주  $rng"; else -> rng }
}

fun agendaRow(ctx: Context, items: List<Pair<LocalDate, Ev?>>, i: Int): RemoteViews {
    val (d, e0) = items[i]
    if (e0 == null) {
        val h = RemoteViews(ctx.packageName, R.layout.widget_agenda_week)
        h.setTextViewText(R.id.ag_week, agendaWeekLabel(d))
        h.setTextColor(R.id.ag_week, C.ACCENT)
        return h
    }
    val e = e0
    val rv = RemoteViews(ctx.packageName, R.layout.widget_agenda_row)
    // 날짜 칸은 고정 폭으로 따로 두어 라벨이 항상 같은 세로줄에 맞는다
    if (i == 0 || items[i - 1].second == null || items[i - 1].first != d) {
        val hol = d.dayOfWeek.value == 7 || Holidays.isHoliday(d)
        rv.setTextViewText(R.id.ag_date, agendaDayLabel(d))
        rv.setTextColor(R.id.ag_date, if (d == LocalDate.now()) C.ACCENT else if (hol) C.RED else C.SUB)
    } else rv.setTextViewText(R.id.ag_date, "")
    val sb = SpannableStringBuilder()
    val (solid, _) = Themes.styleFor(ctx, evType(ctx, e))
    if (!solid) {
        sb.append("▌")
        sb.setSpan(ForegroundColorSpan(kindColor(e.kind)), 0, 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    val s1 = sb.length
    sb.append(" " + (if (e.time.isNotEmpty()) e.time + " " else "") + stripPrefix(e.title) + " ")
    styleLabel(ctx, sb, s1, sb.length, e)
    rv.setTextViewText(R.id.ag_txt, sb)
    rv.setTextColor(R.id.ag_chk, C.SUB)
    rv.setOnClickFillInIntent(R.id.ag_chk, Intent().putExtra("toggle", e.id).putExtra("to", true))
    rv.setOnClickFillInIntent(R.id.ag_row, Intent().setData(Uri.parse("ddcal://day/$d/view")).putExtra("date", d.toString()))
    return rv
}

/** 위젯의 체크를 누르면: 바로 화면에서 지우고(캐시 갱신), 노션에 완료를 저장한다. 실패하면 되돌린다 */
fun toggleDone(ctx: Context, id: String, done: Boolean) {
    val app = ctx.applicationContext
    fun local(v: Boolean) {
        val t = YearMonth.now()
        for (ym in listOf(t.minusMonths(1), t, t.plusMonths(1))) {
            val l = Store.loadCache(app, ym)
            if (l.any { it.id == id }) Store.saveCache(app, ym, l.map { if (it.id == id) it.copy(done = v) else it })
        }
        val dd = Store.ddays(app)
        if (dd.any { it.id == id }) Store.saveDdays(app, dd.map { if (it.id == id) it.copy(done = v) else it })
    }
    local(done)
    WidgetUpdater.render(app)
    val ui = android.os.Handler(android.os.Looper.getMainLooper())
    Thread {
        try {
            Notion.setDone(Store.token(app), id, done)
            ui.post { android.widget.Toast.makeText(app, "완료했어요 ✅  (앱에서 체크를 풀면 되돌려요)", android.widget.Toast.LENGTH_SHORT).show() }
        } catch (x: Exception) {
            local(!done)
            WidgetUpdater.render(app)
            ui.post { android.widget.Toast.makeText(app, "완료 저장 실패: " + (x.message ?: "오류"), android.widget.Toast.LENGTH_LONG).show() }
        }
    }.start()
}

/** 위젯 목록 눌림 처리: 체크면 완료 저장(화면 없음), 아니면 앱을 그 날짜로 연다 */
class ActionActivity : android.app.Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val i = intent
        val id = i.getStringExtra("toggle")
        if (i.getBooleanExtra("workmode", false) && !android.provider.Settings.canDrawOverlays(this)) {
            // 화면을 켜 두려면 '다른 앱 위에 표시' 권한이 한 번 필요하다
            android.widget.Toast.makeText(this, "‘다른 앱 위에 표시’를 허용한 뒤 업무모드를 다시 눌러 주세요", android.widget.Toast.LENGTH_LONG).show()
            startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else if (i.getBooleanExtra("workmode", false)) {
            WorkModeService.start(applicationContext)
            if (!NotifStore.allowed(this) && !Store.notifAsked(this)) {
                // 알림 아이콘을 보려면 '알림 접근'을 한 번 켜 줘야 한다 (한 번만 안내)
                Store.setNotifAsked(this)
                android.widget.Toast.makeText(this, "업무모드 중 알림 아이콘을 보려면 ‘딸깍 달력 알림 아이콘’을 켜 주세요", android.widget.Toast.LENGTH_LONG).show()
                startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            if (!Store.workMode(applicationContext)) android.widget.Toast.makeText(this, "업무모드를 켜지 못했어요. 다시 눌러 주세요", android.widget.Toast.LENGTH_SHORT).show()
        }
        else if (id != null) toggleDone(applicationContext, id, i.getBooleanExtra("to", true))
        else startActivity(Intent(this, MainActivity::class.java).setData(i.data).putExtras(i)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}

class AgendaService : android.widget.RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val ctx = applicationContext
        val wid = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        return object : RemoteViewsFactory {
            var items: List<Pair<LocalDate, Ev?>> = emptyList()
            fun load() { Themes.apply(ctx); items = agendaWeekRows(agendaEvents(ctx, Store.widgetType(ctx, wid), Store.widgetKind(ctx, wid), AGENDA_DAYS)) }
            override fun onCreate() = load()
            override fun onDataSetChanged() = load()
            override fun onDestroy() {}
            override fun getCount() = items.size
            override fun getViewAt(position: Int): RemoteViews =
                if (position in items.indices) { applyWidgetColors(ctx, wid); try { agendaRow(ctx, items, position) } finally { Themes.apply(ctx) } } else RemoteViews(ctx.packageName, R.layout.widget_agenda_row)
            override fun getLoadingView(): RemoteViews? = null
            override fun getViewTypeCount() = 2
            override fun getItemId(position: Int) = position.toLong()
            override fun hasStableIds() = false
        }
    }
}

fun buildAgenda(ctx: Context, id: Int, type: String, kind: String, opacity: Int, err: Boolean, maxRows: Int = 0): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_agenda)
    val suffix = if (kind.isNotEmpty()) " · $kind" else if (type.isNotEmpty()) " · " + Notion.typeName(type) else ""
    WidgetUpdater.bgAndHeader(ctx, rv, id, opacity, "다가오는 일정$suffix", err)
    val empty = agendaEvents(ctx, type, kind, AGENDA_DAYS).isEmpty()
    rv.setViewVisibility(R.id.ag_empty, if (empty) View.VISIBLE else View.GONE)
    rv.setViewVisibility(R.id.ag_list, if (empty) View.GONE else View.VISIBLE)
    rv.setTextViewText(R.id.ag_empty, "다가오는 일정이 없어요")
    rv.setTextColor(R.id.ag_empty, C.SUB)
    val svc = Intent(ctx, AgendaService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
    svc.data = Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME))
    rv.setRemoteAdapter(R.id.ag_list, svc)
    rv.setPendingIntentTemplate(R.id.ag_list, PendingIntent.getActivity(ctx, 800 + id,
        Intent(ctx, ActionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE))
    return rv
}

fun WidgetUpdater.renderDday(ctx: Context) {
    val mgr = AppWidgetManager.getInstance(ctx)
    val ids = mgr.getAppWidgetIds(ComponentName(ctx, DdayWidget::class.java))
    if (ids.isEmpty()) return
    Themes.apply(ctx)
    for (id in ids) {
        val h = mgr.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).let { if (it <= 0) 120 else it }
        applyWidgetColors(ctx, id)
        mgr.updateAppWidget(id, buildDday(ctx, id, Store.widgetType(ctx, id), Store.widgetKind(ctx, id), Store.widgetOpacity(ctx, id), Store.widgetErr(ctx)))
        mgr.notifyAppWidgetViewDataChanged(id, R.id.dd_list)
    }
    Themes.apply(ctx)
}

fun ddayItems(ctx: Context, id: Int): List<Ev> {
    val today = LocalDate.now()
    return filterEvents(ctx, Store.ddays(ctx), Store.widgetType(ctx, id), Store.widgetKind(ctx, id))
        .filter { !it.done && !it.startDay.isBefore(today) }.sortedBy { it.startDay }
}

fun ddayRow(ctx: Context, e: Ev, today: LocalDate): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_dday_row)
    rv.setInt(R.id.dd_card, "setColorFilter", C.SEL)
    rv.setInt(R.id.dd_card, "setImageAlpha", 150)
    rv.setTextViewText(R.id.dd_l, ddayLabel(e.startDay, today))
    rv.setTextColor(R.id.dd_l, if (e.startDay == today) C.RED else C.ACCENT)
    val tt = stripPrefix(e.title)
    val sbk = SpannableStringBuilder(tt)
    sbk.insert(0, " "); sbk.append(" ")
    styleLabel(ctx, sbk, 0, sbk.length, e)
    if (e.kind.isNotEmpty()) {
        val st0 = sbk.length
        sbk.append("\n").append(e.kind)
        sbk.setSpan(ForegroundColorSpan(kindColor(e.kind)), st0 + 1, sbk.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        sbk.setSpan(android.text.style.RelativeSizeSpan(0.8f), st0 + 1, sbk.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    rv.setTextViewText(R.id.dd_t, sbk)
    rv.setOnClickFillInIntent(R.id.dd_row, Intent().setData(Uri.parse("ddcal://day/${e.startDay}/view")).putExtra("date", e.startDay.toString()))
    return rv
}

class DdayService : android.widget.RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val ctx = applicationContext
        val wid = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        return object : RemoteViewsFactory {
            var items: List<Ev> = emptyList()
            override fun onCreate() { items = ddayItems(ctx, wid) }
            override fun onDataSetChanged() { items = ddayItems(ctx, wid) }
            override fun onDestroy() {}
            override fun getCount() = items.size
            override fun getViewAt(position: Int): RemoteViews =
                if (position in items.indices) { applyWidgetColors(ctx, wid); try { ddayRow(ctx, items[position], LocalDate.now()) } finally { Themes.apply(ctx) } } else RemoteViews(ctx.packageName, R.layout.widget_dday_row)
            override fun getLoadingView(): RemoteViews? = null
            override fun getViewTypeCount() = 1
            override fun getItemId(position: Int) = position.toLong()
            override fun hasStableIds() = false
        }
    }
}

fun buildDday(ctx: Context, id: Int, type: String, kind: String, opacity: Int, err: Boolean, maxRows: Int = 0): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_dday)
    val suffix = if (kind.isNotEmpty()) " · $kind" else if (type.isNotEmpty()) " · " + Notion.typeName(type) else ""
    WidgetUpdater.bgAndHeader(ctx, rv, id, opacity, "D-day$suffix", err)
    val empty = ddayItems(ctx, id).isEmpty()
    rv.setViewVisibility(R.id.dd_empty, if (empty) View.VISIBLE else View.GONE)
    rv.setViewVisibility(R.id.dd_list, if (empty) View.GONE else View.VISIBLE)
    rv.setTextViewText(R.id.dd_empty, "일정을 길게 눌러 ‘D-day 로 표시’를 고르세요")
    rv.setTextColor(R.id.dd_empty, C.SUB)
    val svc = Intent(ctx, DdayService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
    svc.data = Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME))
    rv.setRemoteAdapter(R.id.dd_list, svc)
    rv.setPendingIntentTemplate(R.id.dd_list, PendingIntent.getActivity(ctx, 700 + id,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE))
    return rv
}
