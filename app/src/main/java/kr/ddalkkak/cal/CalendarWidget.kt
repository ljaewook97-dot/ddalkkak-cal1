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

class CalendarWidget : AppWidgetProvider() {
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
                Store.setWidgetErr(app, false)
            } catch (e: Exception) {
                Store.setWidgetErr(app, Store.token(app).isNotEmpty())
            }
            render(app)
            pr?.finish()
        }.start()
    }

    fun render(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val ids = mgr.getAppWidgetIds(ComponentName(ctx, CalendarWidget::class.java))
        if (ids.isEmpty()) return
        Themes.apply(ctx)
        val ym = Store.widgetYm(ctx)
        val evs = Store.loadCache(ctx, ym)
        val err = Store.widgetErr(ctx)
        for (id in ids) {
            val o = mgr.getAppWidgetOptions(id)
            val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).let { if (it <= 0) 340 else it }
            val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).let { if (it <= 0) 480 else it }
            mgr.updateAppWidget(id, buildViews(ctx, ym, filterEvents(ctx, evs, Store.widgetType(ctx, id), Store.widgetKind(ctx, id)), err, w, h, id, Store.widgetOpacity(ctx, id)))
        }
    }

    /** 위젯 화면(RemoteViews)을 만든다. 미리보기 테스트에서도 이 함수를 그대로 쓴다. */
    fun buildViews(ctx: Context, ym: YearMonth, evs: List<Ev>, err: Boolean, wDp: Int, hDp: Int, widgetId: Int, opacity: Int): RemoteViews {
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
        val suffix = if (wk.isNotEmpty()) " · $wk" else if (wt.isNotEmpty()) " · " + Notion.typeName(wt) else ""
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

        val rows = gridRows(ym)
        rv.setViewVisibility(R.id.row_4, if (rows >= 5) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.row_5, if (rows >= 6) View.VISIBLE else View.GONE)

        // 달력 격자는 앱 화면과 똑같은 MonthView 를 그림(비트맵)으로 넣고, 칸 클릭은 투명 칸이 받는다
        val bmp = onMainBlocking {
            val mv = MonthView(ctx)
            mv.glow = opacity < 70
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
