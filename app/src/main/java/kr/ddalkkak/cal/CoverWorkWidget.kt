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
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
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
                Weather.refreshIfStale(app)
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
            Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED -> {
                // 꽂는 순간엔 폰의 충전 상태가 아직 안 바뀐 경우가 있어, 몇 초 동안 여러 번 다시 읽는다
                val pr = goAsync()
                val app = ctx.applicationContext
                Thread {
                    try {
                        render(app)
                        for (ms in longArrayOf(1500, 2500, 4000)) { Thread.sleep(ms); render(app) }
                    } catch (e: Exception) { } finally { pr.finish() }
                }.start()
            }
            ACT_TICK -> {
                WorkModeService.checkExpired(ctx); render(ctx)
                val pr = goAsync(); val app = ctx.applicationContext
                Thread { try { Weather.refreshIfStale(app); render(app) } catch (e: Exception) { } finally { pr.finish() } }.start()
            }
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
        /** 점심 11:30–12:30, 저녁 17:00–18:00 */
        val BREAKS = listOf(LocalTime.of(11, 30) to LocalTime.of(12, 30), LocalTime.of(17, 0) to LocalTime.of(18, 0))

        private fun overlapMin(a1: LocalDateTime, a2: LocalDateTime, b1: LocalDateTime, b2: LocalDateTime): Int {
            val s = maxOf(a1, b1); val e = minOf(a2, b2)
            return if (e.isAfter(s)) java.time.Duration.between(s, e).toMinutes().toInt() else 0
        }

        /** 지금부터 퇴근까지 식사 시간을 뺀 실제 근무 분 */
        fun workMinutesLeft(today: LocalDate, now: LocalDateTime, end: LocalTime): Int {
            val e = today.atTime(end)
            if (!e.isAfter(now)) return 0
            var m = java.time.Duration.between(now, e).toMinutes().toInt()
            for ((b1, b2) in BREAKS) m -= overlapMin(now, e, today.atTime(b1), today.atTime(b2))
            return m.coerceAtLeast(0)
        }

        /** 출근~퇴근 막대: 지난 부분은 강조색, 식사 시간은 따로 칠해 구분 */
        val SOON = 0xFFFF8A3D.toInt()

        fun barBitmap(today: LocalDate, now: LocalDateTime, end: LocalTime, sunset: LocalTime? = null, soon: Boolean = false): android.graphics.Bitmap {
            val w = 720; val h = 24
            val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(bmp)
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            val t0 = today.atTime(START); val t1 = today.atTime(end)
            val total = java.time.Duration.between(t0, t1).toMinutes().coerceAtLeast(1).toFloat()
            fun x(t: LocalDateTime) = (java.time.Duration.between(t0, t).toMinutes().coerceIn(0, total.toLong()) / total) * w
            p.color = C.LINE; c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 12f, 12f, p)
            p.color = C.ACCENT; c.save(); c.clipRect(0f, 0f, x(now), h.toFloat()); c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 12f, 12f, p); c.restore()
            for ((b1, b2) in BREAKS) {
                val s = today.atTime(b1); val e = today.atTime(b2)
                if (!e.isAfter(t0) || !s.isBefore(t1)) continue
                p.color = 0xCCFFB020.toInt()
                c.drawRect(x(maxOf(s, t0)), 3f, x(minOf(e, t1)), h - 3f, p)
            }
            // 일몰 뒤 구간: 노을 → 밤 색으로 물들이고, 일몰 지점에 작은 눈금
            if (sunset != null) {
                val ts = today.atTime(sunset)
                if (ts.isAfter(t0) && ts.isBefore(t1)) {
                    val xs = x(ts)
                    val g = android.graphics.LinearGradient(xs, 0f, w.toFloat(), 0f, 0xFFF08A4B.toInt(), 0xFF3B3F9E.toInt(), android.graphics.Shader.TileMode.CLAMP)
                    val q = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); q.shader = g
                    c.save(); c.clipRect(xs, 0f, w.toFloat(), h.toFloat())
                    q.alpha = 80; c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 12f, 12f, q)
                    c.clipRect(xs, 0f, maxOf(xs, x(now)), h.toFloat())
                    q.alpha = 255; c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 12f, 12f, q)
                    c.restore()
                    p.color = 0xFFFFFFFF.toInt(); p.strokeWidth = 4f
                    c.drawLine(xs, 0f, xs, h.toFloat(), p)
                }
            }
            // 퇴근 임박: 남은 구간을 주황빛으로, 끝 부분을 밝게
            if (soon) {
                val x0 = w * 0.8f
                val q = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                q.shader = android.graphics.LinearGradient(x0, 0f, w.toFloat(), 0f, SOON and 0xFFFFFF, SOON, android.graphics.Shader.TileMode.CLAMP)
                c.save(); c.clipRect(x0, 0f, w.toFloat(), h.toFloat()); c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 12f, 12f, q); c.restore()
            }
            return bmp
        }

        /** D-day가 찍힌 미완료 업무 (오늘 이후, 가까운 순) */
        fun ddItems(ctx: Context, today: LocalDate = LocalDate.now()): List<Pair<LocalDate, Ev>> =
            filterEvents(ctx, Store.ddays(ctx), "work", "").filter { !it.done && !it.startDay.isBefore(today) }
                .sortedBy { it.startDay }.map { it.startDay to it }

        /** 다가오는 미완료 업무(오늘부터 다음 달 말까지). D-day 업무는 왼쪽에 있으니 뺀다 */
        fun workItems(ctx: Context, today: LocalDate = LocalDate.now()): Pair<String, List<Pair<LocalDate, Ev>>> {
            val ids = Store.ddays(ctx).map { it.id }.toSet()
            val out = agendaEvents(ctx, "work", "", AGENDA_DAYS).filter { !it.second.dday && it.second.id !in ids }
            return "다가오는 ${out.size}" to out
        }

        /** 반쪽 칸용 한 줄: ○ + (위: D-n 또는 날짜, 아래: 제목) */
        fun halfRow(ctx: Context, items: List<Pair<LocalDate, Ev>>, i: Int, dd: Boolean): RemoteViews {
            val (day, e) = items[i]
            val today = LocalDate.now()
            val row = RemoteViews(ctx.packageName, R.layout.widget_cover_half_row)
            val sb = SpannableStringBuilder()
            if (dd) {
                // D-day: 제목이 맨 앞, D-n 은 오른쪽 배지
                val near = !day.isAfter(today.plusDays(1))
                row.setImageViewBitmap(R.id.ch_badge, Icons.badge(ddayLabel(day, today), if (near) C.RED else C.ACCENT))
                row.setViewVisibility(R.id.ch_badge, View.VISIBLE)
            } else {
                // 앞 항목과 같은 날이면 날짜는 한 번만 쓴다
                val same = i > 0 && items[i - 1].first == day
                val lab = if (same) "" else agendaDayLabel(day)
                sb.append(lab)
                if (lab.isNotEmpty()) {
                    sb.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, lab.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(ForegroundColorSpan(if (day == today) C.ACCENT else C.SUB), 0, lab.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(android.text.style.RelativeSizeSpan(0.85f), 0, lab.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                row.setViewVisibility(R.id.ch_badge, View.GONE)
            }
            if (e.time.isNotEmpty()) { val t = (if (sb.isEmpty()) "" else "  ") + e.time; val st = sb.length; sb.append(t); sb.setSpan(ForegroundColorSpan(C.SUB), st, sb.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE); sb.setSpan(android.text.style.RelativeSizeSpan(0.85f), st, sb.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE) }
            if (sb.isNotEmpty()) sb.append("\n")
            val s1 = sb.length
            sb.append(stripPrefix(e.title))
            sb.setSpan(ForegroundColorSpan(C.TEXT), s1, sb.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            row.setTextViewText(R.id.ch_txt, sb)
            row.setImageViewBitmap(R.id.ch_strip, Icons.strip(kindColor(e.kind)))
            row.setTextColor(R.id.ch_chk, C.SUB)
            row.setOnClickFillInIntent(R.id.ch_chk, Intent().putExtra("toggle", e.id).putExtra("to", true))
            row.setOnClickFillInIntent(R.id.ch_txt, Intent().setData(Uri.parse("ddcal://day/$day/view")).putExtra("date", day.toString()))
            return row
        }

        /** 배터리: (아이콘용 잔량·충전 여부, 글자, 색) */
        fun batteryState(ctx: Context): Triple<Pair<Int, Boolean>, String, Int>? {
            val b = ctx.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
            val lv = b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            val sc = b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
            if (lv < 0 || sc <= 0) return null
            val pct = lv * 100 / sc
            val st = b.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
            val src = b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0)
            val plugged = src != 0
            val wl = if (src and android.os.BatteryManager.BATTERY_PLUGGED_WIRELESS != 0) "무선 " else ""
            return when {
                st == android.os.BatteryManager.BATTERY_STATUS_FULL && plugged -> Triple(pct to true, "${wl}충전 완료 $pct%", C.ACCENT)
                st == android.os.BatteryManager.BATTERY_STATUS_CHARGING || plugged -> Triple(pct to true, "${wl}충전중 $pct%", C.ACCENT)
                pct <= 15 -> Triple(pct to false, "$pct%", C.RED)
                else -> Triple(pct to false, "$pct%", C.SUB)
            }
        }

        /** 배터리 글자와 색: (예) "⚡ 충전중 82%" / "🔋 82%" — 15% 이하이고 충전 중이 아니면 빨간색 */
        fun batteryInfo(ctx: Context): Pair<String, Int> {
            val b = ctx.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return "" to C.SUB
            val lv = b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            val sc = b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
            if (lv < 0 || sc <= 0) return "" to C.SUB
            val pct = lv * 100 / sc
            val st = b.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
            val src = b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0)
            val plugged = src != 0 // 유선·USB·무선 모두
            val wl = if (src and android.os.BatteryManager.BATTERY_PLUGGED_WIRELESS != 0) "무선 " else ""
            return when {
                st == android.os.BatteryManager.BATTERY_STATUS_FULL && plugged -> "⚡ ${wl}충전 완료 $pct%" to C.ACCENT
                st == android.os.BatteryManager.BATTERY_STATUS_CHARGING || plugged -> "⚡ ${wl}충전중 $pct%" to C.ACCENT
                pct <= 15 -> "🪫 $pct%" to C.RED
                else -> "🔋 $pct%" to C.SUB
            }
        }

        fun render(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, CoverWorkWidget::class.java))
            if (ids.isEmpty()) return
            Themes.apply(ctx)
            for (id in ids) {
                mgr.updateAppWidget(id, build(ctx, LocalDateTime.now(), Store.widgetOpacity(ctx, id), true, id))
                mgr.notifyAppWidgetViewDataChanged(id, R.id.ck_list); mgr.notifyAppWidgetViewDataChanged(id, R.id.ck_dlist)
            }
        }

        /** 커버 화면(보조 디스플레이) 번호. 없으면 null */
        fun coverDisplayId(ctx: Context): Int? = try {
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager
            dm.displays.firstOrNull { it.displayId != android.view.Display.DEFAULT_DISPLAY }?.displayId
        } catch (e: Exception) { null }

        /** 전체화면 열기: 커버 화면이 있으면 커버에 띄우도록 요청한다 */
        fun fullPi(ctx: Context): PendingIntent {
            val i = Intent(ctx, CoverFullActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val did = coverDisplayId(ctx)
            val opt = if (did != null) android.app.ActivityOptions.makeBasic().setLaunchDisplayId(did).toBundle() else null
            return PendingIntent.getActivity(ctx, 918, i, FLAGS, opt)
        }

        /** 위젯의 실제 가로/세로 비율 (런처가 알려 준 크기). 모르면 기본 비율 */
        fun aspectOf(ctx: Context, id: Int): Float {
            try {
                val o = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id) ?: return 340f / 352f
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    @Suppress("DEPRECATION")
                    val s = o.getParcelableArrayList<android.util.SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                    val f = s?.firstOrNull { it.width > 0 && it.height > 0 }
                    if (f != null) return f.width / f.height
                }
                val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH); val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                if (w > 0 && h > 0) return w.toFloat() / h
            } catch (e: Exception) { }
            return 340f / 352f
        }

        fun build(ctx: Context, now: LocalDateTime, opacity: Int, schedule: Boolean, widgetId: Int = 1, aspect: Float? = null): RemoteViews {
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
                    next = if (nowT.isBefore(end.minusMinutes(10))) today.atTime(end.minusMinutes(10)) else today.atTime(end)
                }
                else -> { big = "퇴근! 🎉"; label = "오늘 일 끝"; sub = if (!ot && nowT.isBefore(OT_END)) "야근이면 눌러서 21:00까지로" else ""; next = today.plusDays(1).atStartOfDay().plusMinutes(1) }
            }
            rv.setTextViewText(R.id.ck_date, today.format(java.time.format.DateTimeFormatter.ofPattern("MM.dd(E)", java.util.Locale.KOREAN)))
            rv.setTextColor(R.id.ck_date, C.TEXT)
            rv.setTextColor(R.id.ck_clock, C.TEXT)
            rv.setTextViewText(R.id.ck_end, if (off) "" else (if (ot) "야근 " else "퇴근 ") + end.format(fmt))
            rv.setTextColor(R.id.ck_end, C.ACCENT)
            val bs = batteryState(ctx)
            if (bs != null) {
                rv.setImageViewBitmap(R.id.ck_batti, Icons.battery(bs.first.first, bs.first.second)); rv.setInt(R.id.ck_batti, "setColorFilter", bs.third)
                rv.setViewVisibility(R.id.ck_batti, View.VISIBLE)
                rv.setTextViewText(R.id.ck_batt, bs.second); rv.setTextColor(R.id.ck_batt, bs.third)
            } else { rv.setViewVisibility(R.id.ck_batti, View.GONE); rv.setTextViewText(R.id.ck_batt, "") }
            val modeOn = Store.workMode(ctx)
            // 켜져 있으면 켠 지 얼마나 됐는지 (예: 업무모드 2:15)
            val since = Store.workSince(ctx)
            val onFor = if (modeOn && since > 0) java.time.Duration.ofMillis((System.currentTimeMillis() - since).coerceAtLeast(0)).toMinutes() else -1L
            rv.setTextViewText(R.id.ck_mode, if (onFor >= 0) "업무모드 %d:%02d".format(onFor / 60, onFor % 60) else "업무모드")
            rv.setTextColor(R.id.ck_mode, if (modeOn) C.ACCENT else C.SUB)
            rv.setImageViewBitmap(R.id.ck_modesw, Icons.toggle(modeOn, C.ACCENT, C.LINE))
            rv.setOnClickPendingIntent(R.id.ck_modebox, if (modeOn)
                PendingIntent.getBroadcast(ctx, 915, Intent(ctx, CoverWorkWidget::class.java).setAction(ACT_MODE_OFF), FLAGS)
                else PendingIntent.getActivity(ctx, 916, Intent(ctx, ActionActivity::class.java).putExtra("workmode", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS))
            rv.setTextViewText(R.id.ck_label, label); rv.setTextColor(R.id.ck_label, C.SUB)
            // 업무모드 동안만: 알림이 와 있는 앱들의 작은 아이콘 (내용은 안 보임)
            val ids = intArrayOf(R.id.ck_n1, R.id.ck_n2, R.id.ck_n3, R.id.ck_n4)
            val (icons, more) = if (modeOn && NotifStore.allowed(ctx)) NotifStore.bitmaps(ctx, ids.size) else (emptyList<android.graphics.Bitmap>() to 0)
            for ((k, id) in ids.withIndex()) {
                if (k < icons.size) { rv.setImageViewBitmap(id, icons[k]); rv.setInt(id, "setColorFilter", C.TEXT); rv.setViewVisibility(id, View.VISIBLE) }
                else rv.setViewVisibility(id, View.GONE)
            }
            rv.setOnClickPendingIntent(R.id.ck_nbox, PendingIntent.getActivity(ctx, 917, Intent(ctx, NotifPickActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS))
            rv.setTextViewText(R.id.ck_nmore, "+$more"); rv.setTextColor(R.id.ck_nmore, C.SUB)
            rv.setViewVisibility(R.id.ck_nmore, if (more > 0) View.VISIBLE else View.GONE)
            if (timerMs >= 0) {
                rv.setViewVisibility(R.id.ck_timer, View.VISIBLE); rv.setViewVisibility(R.id.ck_big, View.GONE)
                rv.setChronometerCountDown(R.id.ck_timer, true)
                rv.setChronometer(R.id.ck_timer, SystemClock.elapsedRealtime() + timerMs, null, true)
                // 퇴근 10분 전부터 주황색으로
                rv.setTextColor(R.id.ck_timer, if (timerMs <= 10 * 60 * 1000) SOON else C.TEXT)
            } else {
                rv.setViewVisibility(R.id.ck_timer, View.GONE); rv.setViewVisibility(R.id.ck_big, View.VISIBLE)
                rv.setTextViewText(R.id.ck_big, big); rv.setTextColor(R.id.ck_big, C.TEXT)
            }
            val ssT = if (off) null else try { Sky.sunsetFor(ctx, today) } catch (e: Exception) { null }
            rv.setImageViewBitmap(R.id.ck_bar, barBitmap(today, now, end, ssT, timerMs in 0..(10 * 60 * 1000)))
            rv.setViewVisibility(R.id.ck_bar, if (timerMs >= 0) View.VISIBLE else View.GONE)
            if (timerMs >= 0) {
                val inBreak = BREAKS.firstOrNull { nowT >= it.first && nowT < it.second }
                                sub = if (inBreak != null) "식사 시간 · ${inBreak.second.format(fmt)}까지" else (if (ssT != null) "일몰 ${ssT.format(fmt)}" else "")
            }
            rv.setTextViewText(R.id.ck_sub, sub); rv.setTextColor(R.id.ck_sub, C.SUB)
            val sky = if (off) null else try { Sky.info(ctx, today, end) } catch (e: Exception) { null }
            if (sky != null) {
                rv.setImageViewBitmap(R.id.ck_sky, sky.icon); rv.setViewVisibility(R.id.ck_sky, View.VISIBLE)
            } else rv.setViewVisibility(R.id.ck_sky, View.GONE)
            // 위쪽 하늘 배경 (시간에 따라 낮·노을·밤)
            val ssBg = ssT ?: try { Sky.sunsetFor(ctx, today) } catch (e: Exception) { null }
            if (ssBg != null) {
                val light = android.graphics.Color.luminance(C.BG) > 0.5f
                rv.setImageViewBitmap(R.id.ck_skybg, Sky.skyBg(now, ssBg, light, opacity, try { Sky.sunriseFor(ctx, today) } catch (e: Exception) { null }, if (ot) Sky.moonPhase(today) else null, aspect ?: aspectOf(ctx, widgetId))); rv.setViewVisibility(R.id.ck_skybg, View.VISIBLE)
            } else rv.setViewVisibility(R.id.ck_skybg, View.GONE)
            val wp = Weather.parts(ctx)
            if (wp != null) {
                rv.setImageViewBitmap(R.id.ck_wxi, Icons.weather(wp.first)); rv.setInt(R.id.ck_wxi, "setColorFilter", C.TEXT); rv.setViewVisibility(R.id.ck_wxi, View.VISIBLE)
                rv.setImageViewBitmap(R.id.ck_popi, Icons.drop()); rv.setInt(R.id.ck_popi, "setColorFilter", C.ACCENT); rv.setViewVisibility(R.id.ck_popi, View.VISIBLE)
                rv.setTextViewText(R.id.ck_wx, wp.second); rv.setTextViewText(R.id.ck_pop, wp.third)
            } else {
                rv.setViewVisibility(R.id.ck_wxi, View.GONE); rv.setViewVisibility(R.id.ck_popi, View.GONE)
                rv.setTextViewText(R.id.ck_wx, ""); rv.setTextViewText(R.id.ck_pop, "")
            }
            rv.setTextColor(R.id.ck_wx, C.TEXT); rv.setTextColor(R.id.ck_pop, C.TEXT)

            val (head, items) = workItems(ctx, today)
            val dds = ddItems(ctx, today)
            rv.setTextViewText(R.id.ck_head, head); rv.setTextColor(R.id.ck_head, C.ACCENT)
            rv.setTextViewText(R.id.ck_dhead, "D-day ${dds.size}"); rv.setTextColor(R.id.ck_dhead, C.RED)
            rv.setViewVisibility(R.id.ck_empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
            rv.setViewVisibility(R.id.ck_list, if (items.isEmpty()) View.GONE else View.VISIBLE)
            rv.setViewVisibility(R.id.ck_dempty, if (dds.isEmpty()) View.VISIBLE else View.GONE)
            rv.setViewVisibility(R.id.ck_dlist, if (dds.isEmpty()) View.GONE else View.VISIBLE)
            rv.setTextViewText(R.id.ck_empty, "없어요 🎉"); rv.setTextColor(R.id.ck_empty, C.SUB)
            rv.setTextViewText(R.id.ck_dempty, "D-day 업무가 없어요"); rv.setTextColor(R.id.ck_dempty, C.SUB)
            for ((listId, cls, code) in listOf(Triple(R.id.ck_list, CoverWorkService::class.java, 960), Triple(R.id.ck_dlist, CoverDdayService::class.java, 970))) {
                val svc = Intent(ctx, cls).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                svc.data = Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME))
                rv.setRemoteAdapter(listId, svc)
                rv.setPendingIntentTemplate(listId, PendingIntent.getActivity(ctx, code + widgetId,
                    Intent(ctx, ActionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE))
            }
            // 시간(시계·퇴근 시각·카운트다운)을 누르면 야근 전환, 나머지 빈 곳을 누르면 커버 전체화면
            val otPi = PendingIntent.getBroadcast(ctx, 913, Intent(ctx, CoverWorkWidget::class.java).setAction(ACT_OT), FLAGS)
            for (vid in intArrayOf(R.id.ck_clock, R.id.ck_end, R.id.ck_timer, R.id.ck_big, R.id.ck_label)) rv.setOnClickPendingIntent(vid, otPi)
            rv.setOnClickPendingIntent(R.id.ck_root, fullPi(ctx))

            if (schedule && next != null) {
                try {
                    val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                    val at = minOf(next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + 1000, System.currentTimeMillis() + 5 * 60 * 1000)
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
                if (position in items.indices) CoverWorkWidget.halfRow(ctx, items, position, false) else RemoteViews(ctx.packageName, R.layout.widget_cover_half_row)
            override fun getLoadingView(): RemoteViews? = null
            override fun getViewTypeCount() = 1
            override fun getItemId(position: Int) = position.toLong()
            override fun hasStableIds() = false
        }
    }
}

/** 커버 업무 위젯 왼쪽: D-day 업무 목록 */
class CoverDdayService : android.widget.RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val ctx = applicationContext
        return object : RemoteViewsFactory {
            var items: List<Pair<LocalDate, Ev>> = emptyList()
            fun load() { Themes.apply(ctx); items = CoverWorkWidget.ddItems(ctx) }
            override fun onCreate() = load()
            override fun onDataSetChanged() = load()
            override fun onDestroy() {}
            override fun getCount() = items.size
            override fun getViewAt(position: Int): RemoteViews =
                if (position in items.indices) CoverWorkWidget.halfRow(ctx, items, position, true) else RemoteViews(ctx.packageName, R.layout.widget_cover_half_row)
            override fun getLoadingView(): RemoteViews? = null
            override fun getViewTypeCount() = 1
            override fun getItemId(position: Int) = position.toLong()
            override fun hasStableIds() = false
        }
    }
}
