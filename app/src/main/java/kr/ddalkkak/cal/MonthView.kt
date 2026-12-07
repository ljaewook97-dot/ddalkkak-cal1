package kr.ddalkkak.cal

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.content.ClipData
import android.view.DragEvent
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/** 월간 달력 격자: 얇은 구분선, 가운데 정렬 날짜, 오늘은 원형 강조, 일정은 좌측 색 막대 칩 */
class MonthView(ctx: Context) : View(ctx) {
    var onSelect: ((LocalDate) -> Unit)? = null
    var onSwipe: ((Int) -> Unit)? = null
    var onVSwipe: ((Boolean) -> Unit)? = null   // true = 아래로 쓸어내림
    var onMove: ((Ev, LocalDate, LocalDate) -> Unit)? = null
    var onLongDay: ((LocalDate) -> Unit)? = null

    private var hover: LocalDate? = null
    private var dragEv: Ev? = null
    private var dragFrom: LocalDate? = null

    private var ym: YearMonth = YearMonth.now()
    private var selected: LocalDate = LocalDate.now()
    private var byDay: Map<LocalDate, List<Ev>> = emptyMap()
    /** 날짜별 칩 줄 배치. 여러 날짜 일정은 한 주 안에서 같은 줄에 놓이고, 빈 줄은 null */
    private var lineMap: Map<LocalDate, List<Ev?>> = emptyMap()

    private fun Ev.isMulti() = end.length >= 10 && endDay != startDay

    private val d = resources.displayMetrics.density
    private val sd = resources.displayMetrics.scaledDensity
    private val rect = RectF()
    private val pStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pLine = Paint().apply { color = C.LINE; strokeWidth = 1f }
    private val pNum = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13f * sd
        textAlign = Paint.Align.CENTER
    }
    private val pHead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 11f * sd
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val pChip = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.5f * sd }

    private var showLunar = true
    /** null 이면 앱 설정을 따르고, 값이 있으면(위젯) 그 값을 쓴다 */
    var lunarOn: Boolean? = null
    /** 커버 화면처럼 작은 화면에서 날짜 숫자를 키운다 */
    var bigNums = false
    private var numBig = false

    fun set(ym: YearMonth, selected: LocalDate, events: List<Ev>) {
        showLunar = lunarOn ?: Store.lunarOn(context)
        if (bigNums && !numBig) { pNum.textSize *= 1.25f; numBig = true }
        this.ym = ym
        this.selected = selected
        val start = gridStart(ym)
        val map = HashMap<LocalDate, List<Ev>>()
        for (i in 0 until 42) {
            val day = start.plusDays(i.toLong())
            val l = sortDay(context, day, events.filter { it.covers(day) })
            if (l.isNotEmpty()) map[day] = l
        }
        byDay = map
        // 여러 날짜 일정은 한 주 안에서 같은 줄(슬롯)을 쓰게 해서 칩이 끊김 없이 이어지게 한다
        val lm = HashMap<LocalDate, List<Ev?>>()
        for (wk in 0 until 6) {
            val d0 = start.plusDays((wk * 7).toLong()); val d6 = d0.plusDays(6)
            val multis = events.filter { it.isMulti() && !it.startDay.isAfter(d6) && !it.endDay.isBefore(d0) }
                .sortedWith(compareBy<Ev>({ it.startDay }, { -java.time.temporal.ChronoUnit.DAYS.between(it.startDay, it.endDay) }, { it.title }))
            val occ = Array(7) { HashSet<Int>() }
            val slotOf = HashMap<String, Int>()
            for (ev in multis) {
                val cols = (0..6).filter { ev.covers(d0.plusDays(it.toLong())) }
                var sl = 0
                while (cols.any { sl in occ[it] }) sl++
                cols.forEach { occ[it].add(sl) }
                slotOf[ev.id] = sl
            }
            for (col in 0..6) {
                val day = d0.plusDays(col.toLong())
                val at = multis.filter { it.covers(day) }.associateBy { slotOf[it.id]!! }
                val singles = ArrayDeque(sortDay(context, day, events.filter { it.covers(day) && !it.isMulti() }))
                val out = ArrayList<Ev?>()
                var p = 0
                val maxSlot = at.keys.maxOrNull() ?: -1
                while (p <= maxSlot || singles.isNotEmpty()) {
                    out.add(at[p] ?: singles.removeFirstOrNull())
                    p++
                }
                if (out.isNotEmpty()) lm[day] = out
            }
        }
        lineMap = lm
        invalidate()
    }

    /** 위젯용: 글자 그림자(배경이 투명할 때 가독성) */
    var glow = false

    fun headerHeightDp() = 28

    /** 위젯용: 화면 밖에서 월간 달력을 비트맵으로 그린다 (앱 화면과 동일한 그림) */
    fun renderBitmap(wDp: Int, hDp: Int): android.graphics.Bitmap {
        var wpx = (wDp * d).toInt().coerceAtLeast(10)
        var hpx = (hDp * d).toInt().coerceAtLeast(10)
        var scale = 1f
        val maxPx = 2_200_000f
        if (wpx.toFloat() * hpx > maxPx) scale = kotlin.math.sqrt(maxPx / (wpx.toFloat() * hpx))
        measure(MeasureSpec.makeMeasureSpec(wpx, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(hpx, MeasureSpec.EXACTLY))
        layout(0, 0, wpx, hpx)
        val bmp = android.graphics.Bitmap.createBitmap((wpx * scale).toInt().coerceAtLeast(1), (hpx * scale).toInt().coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.scale(scale, scale)
        draw(cv)
        return bmp
    }

    private fun headH() = 28f * d

    private fun withAlpha(color: Int, a: Int) = Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val rows = gridRows(ym)
        val cw = w / 7f
        val hh = headH()
        val ch = (h - hh) / rows

        val sh = if (glow) 3f * d else 0f
        pNum.setShadowLayer(sh, 0f, 1f * d, 0xB0000000.toInt())
        pHead.setShadowLayer(sh, 0f, 1f * d, 0xB0000000.toInt())
        pChip.setShadowLayer(sh, 0f, 1f * d, 0xB0000000.toInt())
        val names = arrayOf("일", "월", "화", "수", "목", "금", "토")
        for (i in 0..6) {
            pHead.color = when (i) {
                0 -> withAlpha(C.RED, 200)
                6 -> withAlpha(C.BLUE, 200)
                else -> C.SUB
            }
            c.drawText(names[i], cw * i + cw / 2f, hh * 0.68f, pHead)
        }


        if (glow) {
            // 위젯: 칸 사이는 가는 가로줄만
            pLine.strokeWidth = 1f
            for (r in 0..rows) { val y = hh + ch * r; c.drawLine(0f, y, w, y, pLine) }
        }

        val start = gridStart(ym)
        val today = LocalDate.now()
        val lineH = 16f * d
        for (r in 0 until rows) {
            for (col in 0..6) {
                val date = start.plusDays((r * 7 + col).toLong())
                val x = cw * col
                val y = hh + ch * r
                val inMonth = YearMonth.from(date) == ym
                val dim = if (inMonth) 255 else 90

                // 칸 바탕: 이번 달 날짜는 은은한 타일(주말은 살짝 붉은/푸른 기)
                rect.set(x + 1.5f * d, y + 2f * d, x + cw - 1.5f * d, y + ch - 1.5f * d)
                pFill.style = Paint.Style.FILL
                // 위젯(glow)은 배경화면이 비쳐 보이므로 타일을 깔지 않는다
                if (!glow) {
                    pFill.color = if (!inMonth) withAlpha(C.SEL, 12)
                        else if (col == 0) withAlpha(C.RED, 16) else if (col == 6) withAlpha(C.BLUE, 16) else withAlpha(C.SEL, 40)
                    c.drawRoundRect(rect, 10f * d, 10f * d, pFill)
                }

                if (date == today) {
                    // 오늘 칸: 포인트색 바탕 + 테두리
                    pFill.color = withAlpha(C.TODAY, if (glow) 22 else 40)
                    c.drawRoundRect(rect, 10f * d, 10f * d, pFill)
                    pStroke.strokeWidth = 1.4f * d
                    pStroke.color = withAlpha(C.TODAY, 210)
                    c.drawRoundRect(rect, 10f * d, 10f * d, pStroke)
                }

                if (date == selected) {
                    pFill.color = withAlpha(C.ACCENT, 34)
                    c.drawRoundRect(rect, 10f * d, 10f * d, pFill)
                    if (date != today) {
                        pStroke.strokeWidth = 1.4f * d
                        pStroke.color = withAlpha(C.ACCENT, 200)
                        c.drawRoundRect(rect, 10f * d, 10f * d, pStroke)
                    }
                }

                if (date == hover) {
                    rect.set(x + 2f * d, y + 3f * d, x + cw - 2f * d, y + ch - 2f * d)
                    pFill.style = Paint.Style.FILL
                    pFill.color = withAlpha(C.ACCENT, 70)
                    c.drawRoundRect(rect, 10f * d, 10f * d, pFill)
                }

                val hol = Holidays.name(date)
                val off = if (hol != null) 11f * d else 0f
                // 날짜 숫자
                val num = date.dayOfMonth.toString()
                val cx = x + cw / 2f
                val cyNum = y + (if (bigNums) 16f else 15f) * d
                pFill.style = Paint.Style.FILL
                if (date == today) {
                    pFill.color = C.TODAY
                    c.drawCircle(cx, cyNum, (if (bigNums) 12f else 10f) * d, pFill)
                    pNum.color = C.ON_TODAY
                    pNum.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                } else {
                    val base = if (hol != null) C.RED else when (col) {
                        0 -> C.RED
                        6 -> C.BLUE
                        else -> C.TEXT
                    }
                    pNum.color = withAlpha(base, dim)
                    pNum.typeface = Typeface.DEFAULT
                }
                val fm = pNum.fontMetrics
                c.drawText(num, cx, cyNum - (fm.ascent + fm.descent) / 2f, pNum)

                if (showLunar && cw > 36f * d) {
                    val lt = Holidays.lunarLabel(date)
                    val tsz0 = pChip.textSize
                    pChip.textSize = 6.5f * sd
                    pChip.textAlign = Paint.Align.RIGHT
                    pChip.color = withAlpha(if (lt.endsWith("/1")) C.ACCENT else C.SUB, if (inMonth) 210 else 90)
                    c.drawText(lt, x + cw - 6f * d, y + 9f * d, pChip)
                    pChip.textAlign = Paint.Align.LEFT
                    pChip.textSize = tsz0
                }

                if (hol != null) {
                    pChip.color = withAlpha(C.RED, if (inMonth) 230 else 110)
                    val tsz = pChip.textSize
                    pChip.textSize = 8.5f * sd
                    pChip.textAlign = Paint.Align.CENTER
                    val shown = if (pChip.measureText(hol) > cw - 4f * d) hol.take(4) else hol
                    c.drawText(shown, x + cw / 2f, y + 33f * d, pChip)
                    pChip.textAlign = Paint.Align.LEFT
                    pChip.textSize = tsz
                }

            }
        }

        val stP = Themes.styleFor(context, "personal")
        val stW = Themes.styleFor(context, "work")
        // 일정 칩은 칸 바탕을 모두 그린 뒤에 그린다(이어진 칩이 옆 칸 바탕에 덮이지 않게)
        for (r in 0 until rows) {
            for (col in 0..6) {
                val date = start.plusDays((r * 7 + col).toLong())
                val x = cw * col
                val y = hh + ch * r
                val inMonth = YearMonth.from(date) == ym
                val dim = if (inMonth) 255 else 90
                val off = rowOff(start.plusDays((r * 7).toLong()))
                val list = lineMap[date] ?: continue
                val avail = ch - 31f * d - off
                val maxLines = (avail / lineH).toInt()
                if (maxLines <= 0) {
                    // 칸이 너무 낮으면 칩 대신 그 날의 그룹 색 점만
                    drawDots(c, list.filterNotNull(), x + 6f * d, y + ch - 7f * d, dim)
                    continue
                }
                val showN = if (list.size > maxLines) maxLines - 1 else list.size
                val tall = tallSet(list, showN, maxLines, cw)
                var ty = y + 29f * d + off
                for (k in 0 until showN) {
                    val ev = list[k]
                    if (ev == null) { ty += lineH; continue }
                    val kc = kindColor(ev.kind)
                    val (solid, minimal) = if (evType(context, ev) == "personal") stP else stW
                    val isTall = k in tall
                    val chipH = (if (isTall) lineH * 2 else lineH) - 2f * d
                    // 여러 날짜 일정: 앞·뒤 날짜가 같은 주에 이어지면 그쪽 모서리를 직각으로 하고 칸 틈을 메운다
                    val prev = ev.isMulti() && col > 0 && ev.covers(date.minusDays(1))
                    val next = ev.isMulti() && col < 6 && ev.covers(date.plusDays(1))
                    val l = if (prev) x else x + 3f * d
                    val rr = if (next) x + cw else x + cw - 3f * d
                    fun chipPath(left: Float, top: Float, right: Float, bottom: Float, rad: Float): android.graphics.Path {
                        val rl = if (prev) 0f else rad; val rrr = if (next) 0f else rad
                        rect.set(left, top, right, bottom)
                        return android.graphics.Path().apply { addRoundRect(rect, floatArrayOf(rl, rl, rrr, rrr, rrr, rrr, rl, rl), android.graphics.Path.Direction.CW) }
                    }
                    if (solid) {
                        pFill.color = withAlpha(kc, if (ev.done) 70 else 255)
                        if (!inMonth) pFill.alpha = (pFill.alpha * 0.5f).toInt()
                        c.drawPath(chipPath(l, ty, rr, ty + chipH, 5f * d), pFill)
                        pChip.color = if (ev.done) withAlpha(C.SUB, dim) else withAlpha(if (Themes.luminance(kc) > 0.62f) Color.parseColor("#10151f") else Color.WHITE, dim)
                    } else {
                        pFill.color = withAlpha(kc, if (ev.done) 26 else 66)
                        if (!inMonth) pFill.alpha = (pFill.alpha * 0.55f).toInt()
                        if (!minimal) c.drawPath(chipPath(l, ty, rr, ty + chipH, 4f * d), pFill)
                        if (!prev) {
                            rect.set(x + 3f * d, ty + 2f * d, x + 5.5f * d, ty + chipH - 2f * d)
                            pFill.color = withAlpha(kc, if (ev.done) 90 else dim)
                            c.drawRoundRect(rect, 1.2f * d, 1.2f * d, pFill)
                        }
                        pChip.color = if (ev.done) withAlpha(C.SUB, dim) else withAlpha(C.TEXT, dim)
                    }
                    // 오늘·내일 마감(끝나는 날)인 미완료 일정은 칩 오른쪽 위에 작은 점: 오늘 빨강, 내일 주황
                    var dueMark = 0
                    if (!ev.done && date == (if (ev.isMulti()) ev.endDay else ev.startDay)) {
                        val dd = java.time.temporal.ChronoUnit.DAYS.between(today, date)
                        if (dd == 0L) dueMark = 1 else if (dd == 1L) dueMark = 2
                    }
                    if (dueMark != 0) {
                        pFill.color = if (dueMark == 1) C.RED else Color.parseColor("#ffb020")
                        pFill.alpha = if (inMonth) 255 else 140
                        c.drawCircle(rr - 5f * d, ty + 5f * d, 2.6f * d, pFill)
                    }
                    if (prev) { ty += lineH; continue }
                    pChip.isStrikeThruText = ev.done
                    val tt0 = stripPrefix(ev.title)
                    // 이어진 칩은 제목을 첫 칸에서 한 번만, 이어진 칸들에 걸쳐 쓴다
                    var spanCols = 1
                    if (ev.isMulti()) { var cc = col; while (cc < 6 && ev.covers(date.plusDays((cc - col + 1).toLong()))) { cc++; spanCols++ } }
                    val avW = cw * spanCols - 14f * d - (if (dueMark != 0) 5f * d else 0f)
                    if (isTall) {
                        // 두 줄: 첫 줄은 칸 폭만큼, 나머지는 둘째 줄(넘치면 …)
                        val fmT = pChip.fontMetrics
                        val txT = x + (if (solid) 6.5f else 8.5f) * d
                        val n1 = pChip.breakText(tt0, true, avW, null).coerceAtLeast(1)
                        val rest = tt0.substring(n1).trimStart()
                        val base1 = ty + lineH * 0.5f - 1f * d - (fmT.ascent + fmT.descent) / 2f
                        c.drawText(tt0, 0, n1, txT, base1, pChip)
                        if (rest.isNotEmpty()) {
                            val n2 = pChip.breakText(rest, true, avW, null)
                            val l2 = if (n2 < rest.length) rest.substring(0, pChip.breakText(rest, true, avW - pChip.measureText("…"), null).coerceAtLeast(1)) + "…" else rest
                            c.drawText(l2, txT, base1 + lineH, pChip)
                        }
                        ty += lineH * 2
                        continue
                    }
                    // 제목이 칸보다 길면 글자를 조금(최대 18%) 줄여서 더 많이 보이게 한다
                    val szBase = pChip.textSize
                    var szNow = szBase
                    while (pChip.measureText(tt0) > avW && szNow > szBase * 0.75f) { szNow -= 0.4f * sd; pChip.textSize = szNow }
                    val n = pChip.breakText(tt0, true, avW, null)
                    val fm2 = pChip.fontMetrics
                    val tx = x + (if (solid) 6.5f else 8.5f) * d
                    val ty2 = ty + chipH / 2f - (fm2.ascent + fm2.descent) / 2f
                    if (n < tt0.length && n > 1) {
                        // 잘릴 때는 끝에 … 을 붙여 더 있다는 걸 알려준다
                        val m = pChip.breakText(tt0, true, avW - pChip.measureText("…"), null).coerceAtLeast(1)
                        c.drawText(tt0.substring(0, m) + "…", tx, ty2, pChip)
                    } else c.drawText(tt0, 0, n, tx, ty2, pChip)
                    pChip.textSize = szBase
                    ty += lineH
                }
                pChip.isStrikeThruText = false
                if (list.size > showN) {
                    // 넘치는 일정은 "+N" 대신 그룹 색 점으로 (5개 넘으면 숫자를 덧붙임)
                    val rest = list.subList(showN, list.size).filterNotNull()
                    if (rest.isEmpty()) continue
                    val dotsEnd = drawDots(c, rest, x + 6f * d, ty + lineH * 0.5f, dim)
                    if (rest.size > 5) {
                        pChip.color = withAlpha(C.SUB, dim)
                        c.drawText("+${rest.size}", dotsEnd + 2f * d, ty + lineH * 0.72f, pChip)
                    }
                }
            }
        }
    }

    /** 칸에 자리가 남을 때, 제목이 한 줄에 안 들어가는 하루짜리 일정은 두 줄 칩으로 (앞에서부터 남는 줄만큼).
     *  뒤에 이어지는 여러 날 일정이 있으면 띠가 어긋나므로 그 앞은 두 줄로 만들지 않는다 */
    private fun tallSet(list: List<Ev?>, showN: Int, maxLines: Int, cw: Float): Set<Int> {
        if (true) return emptySet() // 두 줄 칩은 쓰지 않는다(한 줄 + …)
        if (showN < list.size) return emptySet()
        var extra = maxLines - list.size
        if (extra <= 0) return emptySet()
        val lastMulti = list.indexOfLast { it != null && it.isMulti() }
        val out = HashSet<Int>()
        for (k in list.indices) {
            val e = list[k] ?: continue
            if (e.isMulti() || k < lastMulti) continue
            if (pChip.measureText(stripPrefix(e.title)) > cw - 14f * d - 5f * d) { out.add(k); if (--extra <= 0) break }
        }
        return out
    }

    /** 그 주(줄)에 공휴일이 하나라도 있으면 모든 칸의 칩을 같이 아래로 민다(칸마다 높이가 달라 띠가 끊기는 것 방지) */
    private fun rowOff(rowStart: LocalDate): Float =
        if ((0..6).any { Holidays.name(rowStart.plusDays(it.toLong())) != null }) 11f * d else 0f

    /** 그룹 색 점을 최대 5개 그린다. 그린 끝의 x 를 돌려준다 */
    private fun drawDots(c: Canvas, list: List<Ev>, x0: Float, cy: Float, dim: Int): Float {
        var x = x0
        pFill.style = Paint.Style.FILL
        for (e in list.take(5)) {
            pFill.color = withAlpha(kindColor(e.kind), if (e.done) 90 else dim)
            c.drawCircle(x + 2.4f * d, cy, 2.4f * d, pFill)
            x += 7f * d
        }
        return x
    }

    private fun cellAt(x: Float, y: Float): LocalDate? {
        val rows = gridRows(ym)
        val cw = width / 7f
        val hh = headH()
        val ch = (height - hh) / rows
        if (y < hh || x < 0f || x >= width) return null
        val row = ((y - hh) / ch).toInt()
        if (row < 0 || row >= rows) return null
        val col = (x / cw).toInt().coerceIn(0, 6)
        return gridStart(ym).plusDays((row * 7 + col).toLong())
    }

    /** 누른 위치의 일정 칩 (없으면 null) */
    private fun chipAt(x: Float, y: Float, date: LocalDate): Ev? {
        val rows = gridRows(ym)
        val hh = headH()
        val ch = (height - hh) / rows
        val rowTop = hh + ch * ((y - hh) / ch).toInt()
        val list = lineMap[date] ?: return null
        val lineH = 16f * d
        val off = rowOff(gridStart(ym).plusDays((((y - hh) / ch).toInt() * 7).toLong()))
        val maxLines = ((ch - 31f * d - off) / lineH).toInt()
        if (maxLines <= 0) return null
        val showN = if (list.size > maxLines) maxLines - 1 else list.size
        val top = rowTop + 29f * d + off
        if (y < top) return null
        val tall = tallSet(list, showN, maxLines, width / 7f)
        var acc = top
        for (k in 0 until showN) {
            val h = if (k in tall) lineH * 2 else lineH
            if (y < acc + h) return list[k]
            acc += h
        }
        return null
    }

    private fun startDrag(ev: Ev, from: LocalDate) {
        val tv = android.widget.TextView(context).apply {
            text = stripPrefix(ev.title)
            textSize = 12f
            setTextColor(C.TEXT)
            setPadding((10 * d).toInt(), (5 * d).toInt(), (10 * d).toInt(), (5 * d).toInt())
            background = rounded(context, C.SEL, 6)
        }
        tv.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        tv.layout(0, 0, tv.measuredWidth, tv.measuredHeight)
        dragEv = ev
        dragFrom = from
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        startDragAndDrop(ClipData.newPlainText("ev", ev.id), DragShadowBuilder(tv), null, 0)
    }

    override fun onDragEvent(e: DragEvent): Boolean {
        when (e.action) {
            DragEvent.ACTION_DRAG_STARTED -> {
                // 아래 일정 목록에서 끌어 온 경우도 받는다
                (e.localState as? EvDrag)?.let { dragEv = it.ev; dragFrom = it.from }
                return dragEv != null
            }
            DragEvent.ACTION_DRAG_ENTERED, DragEvent.ACTION_DRAG_LOCATION -> {
                hover = cellAt(e.x, e.y)
                invalidate()
            }
            DragEvent.ACTION_DRAG_EXITED -> { hover = null; invalidate() }
            DragEvent.ACTION_DROP -> {
                val t = cellAt(e.x, e.y)
                val ev = dragEv
                val from = dragFrom
                hover = null
                invalidate()
                if (t != null && ev != null && from != null && t != from) onMove?.invoke(ev, from, t)
                return true
            }
            DragEvent.ACTION_DRAG_ENDED -> { hover = null; dragEv = null; dragFrom = null; invalidate() }
        }
        return true
    }

    private val detector = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onLongPress(e: MotionEvent) {
            val date = cellAt(e.x, e.y) ?: return
            val ev = chipAt(e.x, e.y, date)
            if (ev == null) {
                // 일정이 없는 자리를 길게 누르면 그 날짜로 새 일정
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                onLongDay?.invoke(date)
                return
            }
            startDrag(ev, date)
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val rows = gridRows(ym)
            val cw = width / 7f
            val hh = headH()
            val ch = (height - hh) / rows
            if (e.y < hh) return true
            val col = (e.x / cw).toInt().coerceIn(0, 6)
            val row = ((e.y - hh) / ch).toInt()
            if (row < 0 || row >= rows) return true
            onSelect?.invoke(gridStart(ym).plusDays((row * 7 + col).toLong()))
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (abs(vx) > 900f && abs(vx) > abs(vy) * 1.5f) {
                onSwipe?.invoke(if (vx < 0) 1 else -1)
                return true
            }
            if (abs(vy) > 900f && abs(vy) > abs(vx) * 1.5f) {
                onVSwipe?.invoke(vy > 0)
                return true
            }
            return false
        }
    })

    override fun onTouchEvent(e: MotionEvent): Boolean {
        return detector.onTouchEvent(e) || super.onTouchEvent(e)
    }
}
