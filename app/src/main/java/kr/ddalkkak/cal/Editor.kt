package kr.ddalkkak.cal

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.graphics.Canvas
import android.graphics.Color
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun rounded(ctx: Context, color: Int, radiusDp: Int): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusDp * ctx.resources.displayMetrics.density
    }

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

private fun dialogBuilder(act: Activity) = AlertDialog.Builder(act, if (C.LIGHT) android.R.style.Theme_Material_Light_Dialog_Alert else android.R.style.Theme_Material_Dialog_Alert)

private fun titleView(act: Activity, text: String) = TextView(act).apply {
    this.text = text
    textSize = 20f
    setTextColor(C.TEXT)
    paint.isFakeBoldText = true
    setPadding(act.dp(24), act.dp(22), act.dp(24), act.dp(4))
}

/** 화면 아래에 "삭제했어요 · 되돌리기" 막대를 잠깐 띄운다 */
fun showUndo(act: Activity, msg: String, onUndo: () -> Unit) {
    val host = act.findViewById<ViewGroup>(android.R.id.content) as? android.widget.FrameLayout ?: return
    host.findViewWithTag<View>("undo_bar")?.let { host.removeView(it) }
    val bar = LinearLayout(act).apply {
        tag = "undo_bar"
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = rounded(act, C.SEL, 16)
        elevation = act.dp(10).toFloat()
        setPadding(act.dp(18), act.dp(12), act.dp(8), act.dp(12))
        alpha = 0f
    }
    bar.addView(TextView(act).apply { text = msg; textSize = 14f; setTextColor(C.TEXT) }, LinearLayout.LayoutParams(0, WRAP, 1f))
    val undo = TextView(act).apply {
        text = "되돌리기"; textSize = 14f; paint.isFakeBoldText = true; setTextColor(C.ACCENT)
        setPadding(act.dp(14), act.dp(6), act.dp(14), act.dp(6))
    }
    bar.addView(undo)
    host.addView(bar, android.widget.FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply {
        leftMargin = act.dp(14); rightMargin = act.dp(14); bottomMargin = act.dp(88)
    })
    fun hide() { bar.animate().alpha(0f).setDuration(200).withEndAction { host.removeView(bar) }.start() }
    undo.setOnClickListener { undo.isEnabled = false; hide(); onUndo() }
    bar.animate().alpha(1f).setDuration(180).start()
    bar.postDelayed({ if (bar.parent != null) hide() }, 6000)
}

private fun undoDelete(act: Activity, ev: Ev, onChanged: () -> Unit) {
    val app = act.applicationContext
    showUndo(act, "‘${stripPrefix(ev.title)}’ 삭제했어요") {
        Thread {
            try {
                Notion.restore(Store.token(app), ev.id)
                act.runOnUiThread { Toast.makeText(act, "되돌렸어요", Toast.LENGTH_SHORT).show(); onChanged() }
            } catch (x: Exception) {
                act.runOnUiThread { Toast.makeText(act, x.message ?: "되돌리지 못했어요 (노션 휴지통에서 복구하세요)", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }
}

/** 어두운 둥근 카드 + 포인트색 버튼으로 다이얼로그를 꾸민다 */
private fun sheetHeader(act: Activity, text: String) = LinearLayout(act).apply {
    orientation = LinearLayout.VERTICAL
    addView(View(act).apply { background = rounded(act, C.LINE, 3) },
        LinearLayout.LayoutParams(act.dp(40), act.dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = act.dp(10) })
    addView(TextView(act).apply {
        this.text = text; textSize = 13f; setTextColor(C.ACCENT); paint.isFakeBoldText = true
        letterSpacing = 0.04f
        setPadding(act.dp(24), act.dp(14), act.dp(24), 0)
    })
}

/** 아래에서 올라오는 시트 모양 + 꽉 찬 저장 버튼 */
private fun styleSheet(act: Activity, dlg: AlertDialog) {
    val w = dlg.window ?: return
    val r = act.dp(28).toFloat()
    w.setBackgroundDrawable(android.graphics.drawable.GradientDrawable().apply {
        setColor(C.CARD); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    })
    w.setGravity(Gravity.BOTTOM)
    w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    w.setWindowAnimations(android.R.style.Animation_InputMethod)
    dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
        setTextColor(if (C.CHIP_SOLID) C.CHIP_TEXT else Color.parseColor("#06101f"))
        background = rounded(act, C.ACCENT, 20)
        paint.isFakeBoldText = true
        setPadding(act.dp(28), 0, act.dp(28), 0)
    }
}

private fun styleDialog(act: Activity, dlg: AlertDialog) {
    dlg.window?.setBackgroundDrawable(rounded(act, C.CARD, 24))
    for (w in intArrayOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
        val b = dlg.getButton(w) ?: continue
        b.setTextColor(if (w == AlertDialog.BUTTON_NEUTRAL) C.RED else if (w == AlertDialog.BUTTON_POSITIVE) C.ACCENT else C.SUB)
        b.isAllCaps = false
        b.textSize = 15f
    }
}

/** 선택한 날짜의 일정 목록(체크박스 · 눌러서 수정)을 box 안에 채운다 */
fun buildDayRows(act: Activity, box: LinearLayout, date: LocalDate, all: List<Ev>, onChanged: () -> Unit, compact: Boolean = false) {
    box.removeAllViews()
    val list = sortDay(act, date, all.filter { it.covers(date) })
    val od = if (date == LocalDate.now() && !compact) overdueCount(all) else 0
    if (od > 0) {
        box.addView(TextView(act).apply {
            text = "📥  지난 미완료 일정 확인하고 오늘로 옮기기"
            textSize = 13f; setTextColor(C.ACCENT); paint.isFakeBoldText = true
            background = rounded(act, C.SEL, 14)
            setPadding(act.dp(14), act.dp(10), act.dp(14), act.dp(10))
            setOnClickListener { showOverdue(act, onChanged) }
        }, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = act.dp(8) })
    }
    if (list.isEmpty() && compact) {
        box.addView(TextView(act).apply { text = "일정 없음"; textSize = 12.5f; setTextColor(C.SUB); setPadding(act.dp(6), act.dp(2), 0, act.dp(8)) })
        return
    }
    if (list.isEmpty()) {
        val empty = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(act.dp(6), act.dp(22), act.dp(6), act.dp(22))
        }
        empty.addView(TextView(act).apply { text = "🌿"; textSize = 30f; gravity = Gravity.CENTER })
        empty.addView(TextView(act).apply {
            text = "이 날은 비어 있어요"; setTextColor(C.TEXT); textSize = 15f; paint.isFakeBoldText = true
            gravity = Gravity.CENTER; setPadding(0, act.dp(8), 0, 0)
        })
        empty.addView(TextView(act).apply {
            text = "아래 ＋ 버튼이나 날짜 길게 누르기로 추가하세요"; setTextColor(C.SUB); textSize = 12.5f
            gravity = Gravity.CENTER; setPadding(0, act.dp(4), 0, 0)
        })
        box.addView(empty, LinearLayout.LayoutParams(MATCH, WRAP))
        return
    }
    for ((idx, ev) in list.withIndex()) {
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(act.dp(10), act.dp(10), act.dp(6), act.dp(10))
            background = rounded(act, C.SEL, 16)
        }
        row.addView(View(act).apply { background = rounded(act, kindColor(ev.kind), 2) },
            LinearLayout.LayoutParams(act.dp(4), act.dp(30)).apply { rightMargin = act.dp(10) })
        val cb = CheckBox(act).apply {
            setButtonDrawable(R.drawable.cb_round)
            isChecked = ev.done
            minWidth = 0
            minHeight = 0
        }
        cb.setOnCheckedChangeListener { _, checked ->
            val app = act.applicationContext
            Thread {
                try {
                    Notion.setDone(Store.token(app), ev.id, checked)
                    act.runOnUiThread { onChanged() }
                } catch (e: Exception) {
                    act.runOnUiThread {
                        Toast.makeText(act, e.message ?: "오류", Toast.LENGTH_LONG).show()
                        onChanged()
                    }
                }
            }.start()
        }
        row.addView(cb, LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = act.dp(10) })

        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(act).apply {
            text = ev.title
            textSize = 15f
            setTextColor(if (ev.done) C.SUB else C.TEXT)
            if (ev.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        })
        val parts = ArrayList<String>()
        if (ev.time.isNotEmpty()) parts.add(ev.time)
        if (ev.end.length >= 10 && ev.endDay != ev.startDay) parts.add("~ ${ev.endDay.monthValue}/${ev.endDay.dayOfMonth}")
        if (parts.isNotEmpty()) {
            col.addView(TextView(act).apply {
                text = parts.joinToString("  ")
                textSize = 12f
                setTextColor(C.SUB)
            })
        }
        for ((i, it) in ev.items.withIndex()) if (it.isNotBlank()) col.addView(TextView(act).apply {
            text = "${i + 1}. ${it.trim()}"
            textSize = 12f
            setTextColor(C.SUB)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, act.dp(1), 0, 0)
        })
        row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))

        if (ev.kind.isNotEmpty()) {
            val kc = kindColor(ev.kind)
            row.addView(TextView(act).apply {
                text = ev.kind
                textSize = 11f
                setTextColor(kc)
                setPadding(act.dp(8), act.dp(3), act.dp(8), act.dp(3))
                background = rounded(act, (kc and 0x00ffffff) or 0x33000000, 10)
            }, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = act.dp(8) })
        }
        row.tag = ev.id
        row.setOnClickListener { showEditor(act, ev, date, onChanged) }
        // 길게 누르면 달력의 다른 날짜로 끌어서 옮긴다. 끌지 않고 그냥 떼면 복제·복사·삭제 메뉴
        row.setOnLongClickListener {
            val chip = TextView(act).apply {
                text = stripPrefix(ev.title); textSize = 12f; setTextColor(C.TEXT)
                setPadding(act.dp(10), act.dp(5), act.dp(10), act.dp(5))
                background = rounded(act, C.SEL, 6)
            }
            chip.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            chip.layout(0, 0, chip.measuredWidth, chip.measuredHeight)
            row.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            row.alpha = 0.5f
            row.startDragAndDrop(android.content.ClipData.newPlainText("ev", ev.id), View.DragShadowBuilder(chip), EvDrag(ev, date), 0)
            true
        }
        row.setOnDragListener { v, e ->
            val mine = (e.localState as? EvDrag)?.ev?.id == ev.id
            when (e.action) {
                android.view.DragEvent.ACTION_DRAG_STARTED -> mine
                android.view.DragEvent.ACTION_DRAG_ENDED -> {
                    v.alpha = 1f
                    if (mine && !e.result) showEventMenu(act, ev, date, list, onChanged)
                    true
                }
                else -> mine
            }
        }
        if (list.size > 1) {
            val grip = TextView(act).apply {
                text = "≡"
                textSize = 22f
                setTextColor(C.SUB)
                gravity = Gravity.CENTER
                setPadding(act.dp(12), act.dp(2), act.dp(6), act.dp(2))
                setOnTouchListener { _, me ->
                    if (me.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                        row.background = rounded(act, C.LINE, 16)
                        row.alpha = 0.55f
                        val clip = android.content.ClipData.newPlainText("ev", ev.id)
                        row.startDragAndDrop(clip, View.DragShadowBuilder(row), ev.id, 0)
                        true
                    } else false
                }
            }
            row.addView(grip, LinearLayout.LayoutParams(WRAP, WRAP))
        }
        box.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = if (idx == 0) act.dp(4) else act.dp(6) })
    }
    box.setOnDragListener { _, e ->
        val rows = (0 until box.childCount).map { box.getChildAt(it) }.filter { it.tag is String }
        fun slot(y: Float): Int {
            val dragged = e.localState as? String
            var n = 0
            for (r in rows) {
                if (r.tag == dragged) continue
                if (r.top + r.height / 2f < y) n++
            }
            return n
        }
        when (e.action) {
            android.view.DragEvent.ACTION_DRAG_STARTED -> e.localState is String
            android.view.DragEvent.ACTION_DRAG_LOCATION -> {
                val dragged = e.localState as? String
                val target = slot(e.y)
                val others = rows.filter { it.tag != dragged }
                others.forEachIndexed { i, r -> r.background = rounded(act, if (i == target) C.LINE else C.SEL, 16) }
                (box.parent as? android.widget.ScrollView)?.let { sv ->
                    val yOnScreen = e.y - sv.scrollY
                    if (yOnScreen < act.dp(48)) sv.scrollBy(0, -act.dp(10))
                    else if (yOnScreen > sv.height - act.dp(48)) sv.scrollBy(0, act.dp(10))
                }
                true
            }
            android.view.DragEvent.ACTION_DROP -> {
                val dragged = e.localState as? String
                if (dragged != null) {
                    val ids = rows.map { it.tag as String }.filter { it != dragged }.toMutableList()
                    ids.add(slot(e.y).coerceIn(0, ids.size), dragged)
                    Store.setOrder(act, date, ids)
                    WidgetUpdater.render(act.applicationContext)
                    onChanged()
                }
                true
            }
            android.view.DragEvent.ACTION_DRAG_ENDED -> {
                buildDayRows(act, box, date, all, onChanged)
                true
            }
            else -> true
        }
    }
}

fun offsetOf(date: LocalDate, time: String): String =
    ZoneId.systemDefault().rules.getOffset(LocalDateTime.of(date, LocalTime.parse(time))).toString()

/** 일정 추가(ev == null) / 수정 / 삭제 창 */
fun showEditor(act: Activity, ev: Ev?, date: LocalDate, onSaved: () -> Unit) {
    var start: LocalDate = ev?.startDay ?: date
    var end: LocalDate? = if (ev != null && ev.end.length >= 10 && ev.endDay != ev.startDay) ev.endDay else null
    var time: String = ev?.time ?: ""

    val root = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(act.dp(22), act.dp(4), act.dp(22), act.dp(4))
    }
    val etTitle = EditText(act).apply {
        hint = "제목"
        textSize = 22f
        paint.isFakeBoldText = true
        setTextColor(C.TEXT)
        setHintTextColor(C.SUB)
        background = null
        setSingleLine(true)
        textSize = 21f; paint.isFakeBoldText = true
        setText(ev?.title ?: "")
        setSelection(text.length)
        setPadding(act.dp(2), act.dp(6), act.dp(2), act.dp(6))
    }
    root.addView(etTitle)
    root.addView(View(act).apply { background = rounded(act, C.ACCENT, 2) }, LinearLayout.LayoutParams(act.dp(36), act.dp(3)).apply {
        leftMargin = act.dp(2); bottomMargin = act.dp(12)
    })

    class EdRow(val view: LinearLayout, val value: TextView, val clear: TextView)
    fun edRow(label: String, icon: Int = 0): EdRow {
        val r = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(act.dp(14), act.dp(8), act.dp(6), act.dp(8))
        }
        if (icon != 0) r.addView(android.widget.ImageView(act).apply {
            setImageResource(icon); setColorFilter(C.ACCENT)
            background = rounded(act, (C.ACCENT and 0x00ffffff) or 0x26000000, 8)
            setPadding(act.dp(6), act.dp(6), act.dp(6), act.dp(6))
        }, LinearLayout.LayoutParams(act.dp(28), act.dp(28)).apply { rightMargin = act.dp(10) })
        r.addView(TextView(act).apply { text = label; textSize = 13f; setTextColor(C.SUB) }, LinearLayout.LayoutParams(act.dp(if (icon != 0) 46 else 52), WRAP))
        val v = TextView(act).apply { textSize = 14.5f; setTextColor(C.TEXT) }
        r.addView(v, LinearLayout.LayoutParams(0, WRAP, 1f))
        val x = TextView(act).apply {
            text = "✕"; textSize = 14f; setTextColor(C.SUB)
            setPadding(act.dp(10), act.dp(2), act.dp(8), act.dp(2))
        }
        r.addView(x)
        return EdRow(r, v, x)
    }
    val rStart = edRow("날짜", R.drawable.ic_ed_cal).also { it.clear.visibility = View.GONE }
    val rEnd = edRow("종료일", R.drawable.ic_ed_range)

    fun dayText(d: LocalDate) = "${d.year}. ${d.monthValue}. ${d.dayOfMonth} (${d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.KOREAN)})"

    fun refresh() {
        rStart.value.text = dayText(start)
        val e = end
        rEnd.value.text = if (e == null) "없음" else dayText(e)
        rEnd.value.setTextColor(if (e == null) C.SUB else C.TEXT)
        rEnd.clear.visibility = if (e == null) View.GONE else View.VISIBLE
    }

    rStart.view.setOnClickListener {
        DatePickerDialog(act, { _, y, m, d ->
            start = LocalDate.of(y, m + 1, d)
            val e = end
            if (e != null && e.isBefore(start)) end = null
            refresh()
        }, start.year, start.monthValue - 1, start.dayOfMonth).show()
    }
    rEnd.view.setOnClickListener {
        val init = end ?: start
        DatePickerDialog(act, { _, y, m, d ->
            val picked = LocalDate.of(y, m + 1, d)
            if (picked.isBefore(start)) {
                Toast.makeText(act, "종료일은 시작일 이후여야 합니다", Toast.LENGTH_SHORT).show()
            } else {
                end = if (picked == start) null else picked
                if (end != null) time = ""
            }
            refresh()
        }, init.year, init.monthValue - 1, init.dayOfMonth).show()
    }
    rEnd.clear.setOnClickListener { end = null; refresh() }

    val card = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(act, C.SEL, 16)
    }
    fun divider() = View(act).apply { setBackgroundColor(C.LINE) }
    card.addView(rStart.view)
    card.addView(divider(), LinearLayout.LayoutParams(MATCH, 1).apply { leftMargin = act.dp(52); rightMargin = act.dp(12) })
    card.addView(rEnd.view)
    root.addView(card, LinearLayout.LayoutParams(MATCH, WRAP))
    val quick = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
    val today0 = LocalDate.now()
    for ((lab, dd) in listOf("오늘" to today0, "내일" to today0.plusDays(1), "모레" to today0.plusDays(2), "다음 주" to today0.plusWeeks(1))) {
        quick.addView(TextView(act).apply {
            text = lab; textSize = 12f; setTextColor(C.ACCENT)
            setPadding(act.dp(11), act.dp(4), act.dp(11), act.dp(4))
            background = rounded(act, (C.ACCENT and 0x00ffffff) or 0x22000000, 16)
            setOnClickListener {
                start = dd
                val e = end
                if (e != null && e.isBefore(start)) end = null
                refresh()
            }
        }, LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = act.dp(6) })
    }
    root.addView(quick, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = act.dp(8) })

    // ── 그룹: 업무 / 개인 + 그룹 칩 ──
    var selKind = ev?.kind ?: ""
    var selType = if (selKind.isNotEmpty()) Store.groupType(act, selKind) else "work"
    root.addView(TextView(act).apply {
        text = "그룹"; textSize = 13f; setTextColor(C.SUB)
        setPadding(act.dp(4), act.dp(14), 0, act.dp(6))
    })
    val seg = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        background = rounded(act, C.SEL, 14)
        setPadding(act.dp(3), act.dp(3), act.dp(3), act.dp(3))
    }
    root.addView(seg, LinearLayout.LayoutParams(MATCH, WRAP))
    val chipRow = FlowLayout(act).apply { hGap = act.dp(6); vGap = act.dp(8) }
    root.addView(chipRow, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(12) })

    fun allKinds(): List<String> = (Store.kinds(act) + listOfNotNull(ev?.kind?.takeIf { it.isNotEmpty() })).distinct()
    lateinit var rebuildGroups: () -> Unit

    fun newGroupDialog() {
        val et = EditText(act).apply {
            hint = if (selType == "personal") "개인 그룹 이름 (예: 운동)" else "업무 그룹 이름 (예: 새 프로젝트명)"
            setSingleLine(true)
            setTextColor(C.TEXT); setHintTextColor(C.SUB)
            backgroundTintList = ColorStateList.valueOf(C.ACCENT)
        }
        val box = LinearLayout(act).apply { setPadding(act.dp(24), act.dp(8), act.dp(24), 0); addView(et) }
        val d = dialogBuilder(act)
            .setCustomTitle(titleView(act, if (selType == "personal") "새 개인 그룹" else "새 업무 그룹"))
            .setView(box)
            .setNegativeButton("취소", null)
            .setPositiveButton("추가", null)
            .create()
        d.show()
        styleDialog(act, d)
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { btn ->
            val name = et.text.toString().trim()
            if (name.isEmpty()) { et.error = "이름을 입력하세요"; return@setOnClickListener }
            val app = act.applicationContext
            if (allKinds().contains(name)) {
                Store.setGroupType(app, name, selType)
                selKind = name; rebuildGroups(); d.dismiss(); return@setOnClickListener
            }
            btn.isEnabled = false
            Thread {
                var note = ""
                try {
                    Notion.addKind(Store.token(app), Store.db(app), name)
                } catch (e: Exception) {
                    note = "노션 목록 추가는 실패했어요. 일정을 저장할 때 함께 만들어져요"
                }
                act.runOnUiThread {
                    Store.saveKinds(app, (Store.kinds(app) + name).distinct())
                    Store.setGroupType(app, name, selType)
                    selKind = name
                    rebuildGroups()
                    if (note.isNotEmpty()) Toast.makeText(act, note, Toast.LENGTH_LONG).show()
                    d.dismiss()
                }
            }.start()
        }
    }

    rebuildGroups = {
        seg.removeAllViews()
        for ((key, label) in listOf("work" to "업무", "personal" to "개인")) {
            val on = selType == key
            seg.addView(TextView(act).apply {
                text = label
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(0, act.dp(9), 0, act.dp(9))
                setTextColor(if (on) C.BG else C.SUB)
                paint.isFakeBoldText = on
                background = if (on) rounded(act, C.ACCENT, 11) else null
                setOnClickListener {
                    selType = key
                    if (selKind.isNotEmpty() && Store.groupType(act, selKind) != key) selKind = ""
                    rebuildGroups()
                }
            }, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        chipRow.removeAllViews()
        for (k in allKinds().filter { Store.groupType(act, it) == selType }) {
            val on = selKind == k
            val kc = kindColor(k)
            chipRow.addView(TextView(act).apply {
                text = k
                textSize = 13f
                setPadding(act.dp(13), act.dp(7), act.dp(13), act.dp(7))
                if (on) {
                    setTextColor(if (C.CHIP_SOLID) C.CHIP_TEXT else kc)
                    background = rounded(act, if (C.CHIP_SOLID) kc else ((kc and 0x00ffffff) or 0x44000000), 16)
                    paint.isFakeBoldText = true
                } else {
                    setTextColor(C.TEXT)
                    background = rounded(act, C.SEL, 16)
                }
                setOnClickListener { selKind = if (on) "" else k; rebuildGroups() }
                setOnLongClickListener { showGroupTypeDialog(act, k) { if (Store.groupType(act, k) != selType) { if (selKind == k) selKind = ""; }; rebuildGroups() }; true }
            }, ViewGroup.LayoutParams(WRAP, WRAP))
        }
        chipRow.addView(TextView(act).apply {
            text = "＋ 새 그룹"
            textSize = 13f
            setTextColor(C.ACCENT)
            setPadding(act.dp(13), act.dp(7), act.dp(13), act.dp(7))
            background = rounded(act, C.SEL, 16)
            setOnClickListener { newGroupDialog() }
        }, ViewGroup.LayoutParams(WRAP, WRAP))
    }
    rebuildGroups()

    // ── 항목 1~5 (노션의 "1." ~ "5." 글자 속성) ──
    root.addView(TextView(act).apply {
        text = "항목"; textSize = 13f; setTextColor(C.SUB)
        setPadding(act.dp(4), act.dp(14), 0, act.dp(6))
    })
    val itemsCard = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; background = rounded(act, C.SEL, 16) }
    val itemRows = ArrayList<View>()
    val etItems = (0 until 5).map { i ->
        val wrap = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; setPadding(act.dp(14), 0, act.dp(8), 0) }
        row.addView(TextView(act).apply {
            text = "${i + 1}."; textSize = 13f; setTextColor(C.ACCENT); paint.isFakeBoldText = true
            setPadding(0, act.dp(12), 0, 0)
        }, LinearLayout.LayoutParams(act.dp(24), WRAP))
        val et = EditText(act).apply {
            hint = "내용"
            textSize = 14.5f
            setTextColor(C.TEXT); setHintTextColor(C.SUB)
            background = null
            setPadding(act.dp(4), act.dp(9), act.dp(6), act.dp(9))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 4
            setText(ev?.items?.getOrNull(i) ?: "")
        }
        row.addView(et, LinearLayout.LayoutParams(0, WRAP, 1f))
        if (i > 0) wrap.addView(View(act).apply { setBackgroundColor(C.LINE) }, LinearLayout.LayoutParams(MATCH, 1).apply { leftMargin = act.dp(14); rightMargin = act.dp(12) })
        wrap.addView(row)
        itemsCard.addView(wrap)
        itemRows.add(wrap)
        et
    }
    // 처음엔 내용이 있는 칸까지만(없으면 1칸) 보이고, "항목 추가" 로 한 칸씩 늘린다
    var itemShown = maxOf(1, (ev?.items?.indexOfLast { it.isNotBlank() } ?: -1) + 1)
    val addItem = TextView(act).apply {
        text = "＋ 항목 추가"; textSize = 13.5f; setTextColor(C.ACCENT); paint.isFakeBoldText = true
        setPadding(act.dp(16), act.dp(10), act.dp(16), act.dp(12))
    }
    fun itemsRefresh() {
        for ((i, r) in itemRows.withIndex()) r.visibility = if (i < itemShown) View.VISIBLE else View.GONE
        addItem.visibility = if (itemShown >= 5) View.GONE else View.VISIBLE
    }
    addItem.setOnClickListener { if (itemShown < 5) { itemShown++; itemsRefresh(); etItems[itemShown - 1].requestFocus() } }
    itemsCard.addView(addItem)
    itemsRefresh()
    root.addView(itemsCard, LinearLayout.LayoutParams(MATCH, WRAP))

    // ── 반복 (새 일정만) · D-day ──
    var repKind = 0          // 0 없음, 1 매일, 2 매주, 3 2주마다, 4 매월
    var repCount = 4
    val repNames = arrayOf("반복 안 함", "매일", "매주", "2주마다", "매월", "매년 (양력)", "매년 (음력)")
    var ddayOn = ev?.dday ?: false
    val moreBox = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
    val moreToggle = TextView(act).apply {
        textSize = 13f; setTextColor(C.ACCENT); paint.isFakeBoldText = true
        setPadding(act.dp(4), act.dp(14), act.dp(4), act.dp(6))
    }
    fun moreRefresh() { moreToggle.text = if (moreBox.visibility == View.VISIBLE) "더보기 접기 ▴" else "더보기 (${if (ev == null) "반복 · " else ""}D-day${if (ev != null) " · 완료" else ""}) ▾" }
    moreToggle.setOnClickListener { moreBox.visibility = if (moreBox.visibility == View.VISIBLE) View.GONE else View.VISIBLE; moreRefresh() }
    if (ddayOn || ev?.done == true) moreBox.visibility = View.VISIBLE
    moreRefresh()
    root.addView(moreToggle)
    root.addView(moreBox)
    if (ev == null) {
        val rRep = edRow("반복", R.drawable.ic_ed_repeat).also { it.clear.visibility = View.GONE; it.view.background = rounded(act, C.SEL, 16) }
        fun repRefresh() {
            rRep.value.text = if (repKind == 0) "안 함" else "${repNames[repKind]} · ${repCount}${if (repKind >= 5) "년" else "번"}"
            rRep.value.setTextColor(if (repKind == 0) C.SUB else C.ACCENT)
        }
        rRep.view.setOnClickListener {
            val d = dialogBuilder(act).setCustomTitle(titleView(act, "반복"))
                .setItems(repNames) { _, w ->
                    repKind = w; repRefresh()
                    if (w != 0) {
                        val yearly = w >= 5
                        val counts = if (yearly) intArrayOf(2, 3, 5, 10, 15, 20) else intArrayOf(2, 3, 4, 5, 6, 8, 10, 12, 16, 20, 26, 52)
                        val d2 = dialogBuilder(act).setCustomTitle(titleView(act, "몇 번 만들까요?"))
                            .setItems(counts.map { if (yearly) "${it}년 동안 (올해 포함)" else "${it}번 (처음 일정 포함)" }.toTypedArray()) { _, i -> repCount = counts[i]; repRefresh() }
                            .create()
                        d2.show(); styleDialog(act, d2)
                    }
                }.create()
            d.show(); styleDialog(act, d)
        }
        repRefresh()
        moreBox.addView(rRep.view, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(14) })
        moreBox.addView(TextView(act).apply {
            text = "반복은 노션에 같은 일정을 여러 개 만드는 방식이에요"
            textSize = 11f; setTextColor(C.SUB); setPadding(act.dp(4), act.dp(4), 0, 0)
        })
    }
    val cbDday = CheckBox(act).apply {
        text = "D-day 로 표시 (남은 날을 크게 보여줘요)"
        isChecked = ddayOn
        setTextColor(C.TEXT)
        setButtonDrawable(R.drawable.cb_round)
        setPadding(act.dp(10), act.dp(10), 0, act.dp(10))
    }
    moreBox.addView(cbDday, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = act.dp(10) })

    val cbDone = CheckBox(act).apply {
        text = "완료"
        isChecked = ev?.done ?: false
        setTextColor(C.TEXT)
        setButtonDrawable(R.drawable.cb_round)
        setPadding(act.dp(10), act.dp(10), 0, act.dp(10))
    }
    if (ev != null) moreBox.addView(cbDone, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = act.dp(10) })

    refresh()

    val b = dialogBuilder(act)
        .setCustomTitle(sheetHeader(act, if (ev == null) "새 일정" else "일정 수정"))
        .setView(android.widget.ScrollView(act).apply { addView(root) })
        .setPositiveButton("저장", null)
        .setNegativeButton("취소", null)
    if (ev != null) b.setNeutralButton("삭제", null)
    val dlg = b.create()
    dlg.show()
    styleDialog(act, dlg)
    styleSheet(act, dlg)

    dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val title = etTitle.text.toString().trim()
        if (title.isEmpty()) {
            etTitle.error = "제목을 입력하세요"
            return@setOnClickListener
        }
        val kind = selKind
        val startStr = if (time.isEmpty()) start.toString() else "${start}T$time:00${offsetOf(start, time)}"
        val endStr = if (time.isNotEmpty()) "" else (end?.toString() ?: "")
        val done = cbDone.isChecked
        val app = act.applicationContext
        val typeSel = selType
        val endSnap = end
        val itemVals = etItems.map { it.text.toString().trim() }
        it.isEnabled = false
        Thread {
            try {
                val typeOk = Store.typeOk(app) || try {
                    Notion.ensureTypeProp(Store.token(app), Store.db(app)).also { ok -> if (ok) Store.setTypeOk(app, true) }
                } catch (x: Exception) { false }
                val typeArg = if (typeOk) typeSel else null
                val wantD = cbDday.isChecked
                val ddOk = Store.ddayOk(app) || try {
                    (wantD || ev?.dday == true || Store.ddays(app).isNotEmpty()).let { need ->
                        if (!need) false else Notion.ensureDdayProp(Store.token(app), Store.db(app)).also { ok -> if (ok) Store.setDdayOk(app, true) }
                    }
                } catch (x: Exception) { false }
                val ddArg = if (ddOk) wantD else null
                if (ev == null) {
                    val n = if (repKind == 0) 1 else repCount
                    val created = ArrayList<String>()
                    // 반복 일정은 한 건씩 만든다. 중간에 실패하면 이어서 만들지, 만든 걸 취소할지 고르게 한다
                    fun batch(from: Int) {
                        var i = from
                        try {
                            while (i < n) {
                                val sd = when (repKind) { 1 -> start.plusDays(i.toLong()); 2 -> start.plusWeeks(i.toLong()); 3 -> start.plusWeeks(2L * i); 4 -> start.plusMonths(i.toLong()); 5 -> start.plusYears(i.toLong())
                                    6 -> { val (ly, lm, ld) = Holidays.lunarOf(start); if (i == 0) start else Holidays.solarOfLunar(ly + i, lm, ld) }
                                    else -> start }
                                val sStr = if (time.isEmpty()) sd.toString() else "${sd}T$time:00${offsetOf(sd, time)}"
                                val eStr = if (time.isNotEmpty() || endSnap == null) "" else sd.plusDays(java.time.temporal.ChronoUnit.DAYS.between(start, endSnap)).toString()
                                var tries = 0
                                while (true) {
                                    try { created.add(Notion.create(Store.token(app), Store.db(app), title, sStr, eStr, kind, typeArg, ddArg, itemVals.map { v -> if (v.isEmpty()) null else v })); break }
                                    catch (x: Exception) { if (++tries >= 2) throw x; Thread.sleep(900) }
                                }
                                i++
                                if (i < n) Thread.sleep(340)
                            }
                            act.runOnUiThread { dlg.dismiss(); onSaved() }
                        } catch (x: Exception) {
                            val at = i
                            val made = created.size
                            act.runOnUiThread {
                                onSaved()
                                val d2 = dialogBuilder(act)
                                    .setCustomTitle(titleView(act, "${n}건 중 ${made}건만 만들었어요"))
                                    .setMessage((x.message ?: "오류") + "\n\n나머지를 이어서 만들까요, 아니면 만든 ${made}건을 취소할까요?")
                                    .setCancelable(false)
                                    .setPositiveButton("이어서 만들기") { _, _ -> Thread { batch(at) }.start() }
                                    .setNeutralButton("만든 것 취소") { _, _ ->
                                        Thread {
                                            var fail = 0
                                            for (id in created) { try { Notion.archive(Store.token(app), id); Thread.sleep(200) } catch (y: Exception) { fail++ } }
                                            act.runOnUiThread {
                                                Toast.makeText(act, if (fail == 0) "만든 ${made}건을 취소했어요" else "${fail}건은 취소하지 못했어요 (노션에서 지워 주세요)", Toast.LENGTH_LONG).show()
                                                dlg.dismiss(); onSaved()
                                            }
                                        }.start()
                                    }
                                    .setNegativeButton("그대로 두기") { _, _ -> dlg.dismiss() }
                                    .create()
                                d2.show(); styleDialog(act, d2)
                            }
                        }
                    }
                    batch(0)
                } else {
                    Notion.update(Store.token(app), ev.id, title, startStr, endStr, kind, done, typeArg, ddArg,
                        itemVals.mapIndexed { i, v -> if (v == (ev.items.getOrNull(i) ?: "")) null else v })
                    act.runOnUiThread {
                        dlg.dismiss()
                        onSaved()
                    }
                }
            } catch (e: Exception) {
                act.runOnUiThread {
                    it.isEnabled = true
                    Toast.makeText(act, e.message ?: "저장 실패", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    if (ev != null) {
        dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            dialogBuilder(act)
                .setCustomTitle(titleView(act, "삭제할까요?"))
                .setMessage("‘${ev.title}’ 일정을 노션 휴지통으로 보냅니다. 노션에서 복구할 수 있습니다.")
                .setNegativeButton("취소", null)
                .setPositiveButton("삭제") { _, _ ->
                    val app = act.applicationContext
                    Thread {
                        try {
                            Notion.archive(Store.token(app), ev.id)
                            act.runOnUiThread {
                                dlg.dismiss()
                                onSaved()
                                undoDelete(act, ev, onSaved)
                            }
                        } catch (e: Exception) {
                            act.runOnUiThread {
                                Toast.makeText(act, e.message ?: "삭제 실패", Toast.LENGTH_LONG).show()
                            }
                        }
                    }.start()
                }
                .create().also { d -> d.show(); styleDialog(act, d) }
        }
    }
}

/** 그룹을 꾹 눌렀을 때: 분류(업무/개인) 바꾸기 · 색 바꾸기 */
fun showGroupTypeDialog(act: Activity, kind: String, onDone: () -> Unit) {
    val personal = Store.groupType(act, kind) == "personal"
    val items = arrayOf(if (personal) "업무로 옮기기" else "개인으로 옮기기", "색 바꾸기")
    val dlg = dialogBuilder(act)
        .setCustomTitle(titleView(act, kind))
        .setItems(items) { _, which ->
            if (which == 0) {
                val t = if (personal) "work" else "personal"
                Store.setGroupType(act, kind, t)
                val app = act.applicationContext
                Thread {
                    try {
                        val ok = Store.typeOk(app) || Notion.ensureTypeProp(Store.token(app), Store.db(app)).also { if (it) Store.setTypeOk(app, true) }
                        if (ok) Notion.setTypeForKind(Store.token(app), Store.db(app), kind, t)
                    } catch (x: Exception) {
                        act.runOnUiThread { Toast.makeText(act, "노션에 분류를 적지 못했어요: " + (x.message ?: ""), Toast.LENGTH_LONG).show() }
                    }
                    act.runOnUiThread { onDone() }
                }.start()
                onDone()
            } else {
                showColorPicker(act, kind, onDone)
            }
        }
        .setNegativeButton("닫기", null)
        .create()
    dlg.show()
    styleDialog(act, dlg)
}

/** 그룹 색 고르기: 테마 색 12개 + 자동 */
fun showColorPicker(act: Activity, kind: String, onDone: () -> Unit) {
    val box = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(act.dp(20), act.dp(8), act.dp(20), 0)
    }
    lateinit var dlg: AlertDialog
    val cols = 6
    var row: LinearLayout? = null
    for ((i, c) in C.palette.withIndex()) {
        if (i % cols == 0) {
            row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            box.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        row!!.addView(View(act).apply {
            background = rounded(act, c, 20)
            setOnClickListener { Store.setKindColor(act, kind, c); dlg.dismiss(); onDone() }
        }, LinearLayout.LayoutParams(act.dp(40), act.dp(40)).apply { setMargins(act.dp(5), act.dp(5), act.dp(5), act.dp(5)) })
    }
    dlg = dialogBuilder(act)
        .setCustomTitle(titleView(act, "‘$kind’ 색"))
        .setView(box)
        .setNeutralButton("자동") { _, _ -> Store.setKindColor(act, kind, null); onDone() }
        .setNegativeButton("닫기", null)
        .create()
    dlg.show()
    styleDialog(act, dlg)
    dlg.getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(C.SUB)
}

/** 노션 토큰 · DB 설정 창 */
/** 테마 선택 창: 고르면 바로 적용 */
/** 아래에서 올라오는 시트형 선택 목록. checked 는 현재 선택(표시), themes 가 있으면 색 견본을 함께 보여준다 */
fun showSheetMenu(act: Activity, title: String, items: List<String>, checked: Int = -1, themes: List<ThemeDef?>? = null, dots: List<List<Int>>? = null, onPick: (Int) -> Unit) {
    val root = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(act.dp(16), act.dp(4), act.dp(16), act.dp(12))
    }
    lateinit var dlg: AlertDialog
    for ((i, label) in items.withIndex()) {
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(C.SEL); cornerRadius = act.dp(16).toFloat()
                if (i == checked) setStroke(act.dp(2), C.ACCENT)
            }
            setPadding(act.dp(14), act.dp(14), act.dp(14), act.dp(14))
            setOnClickListener { dlg.dismiss(); onPick(i) }
        }
        val th = themes?.getOrNull(i)
        if (th != null) {
            val sw = object : View(act) {
                override fun onDraw(c: Canvas) {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG)
                    p.color = Color.parseColor(th.bg)
                    c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 12f * resources.displayMetrics.density, 12f * resources.displayMetrics.density, p)
                    p.color = Color.parseColor(th.card)
                    c.drawRoundRect(width * 0.12f, height * 0.58f, width * 0.88f, height * 0.86f, 6f, 6f, p)
                    val cols = intArrayOf(Color.parseColor(th.accent), Color.parseColor(th.red), Color.parseColor(th.palette[0]))
                    for (k in 0..2) { p.color = cols[k]; c.drawCircle(width * (0.26f + 0.24f * k), height * 0.32f, height * 0.12f, p) }
                }
            }
            row.addView(sw, LinearLayout.LayoutParams(act.dp(64), act.dp(40)).apply { rightMargin = act.dp(14) })
        }
        val dl = dots?.getOrNull(i)
        if (dl != null && dl.isNotEmpty()) {
            val dv = object : View(act) {
                override fun onDraw(c: Canvas) {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG)
                    val r = height * 0.28f
                    for ((k, col) in dl.withIndex()) { p.color = col; c.drawCircle(r + k * (r * 2.3f), height / 2f, r, p) }
                }
            }
            row.addView(dv, LinearLayout.LayoutParams(act.dp(92), act.dp(26)).apply { rightMargin = act.dp(12) })
        }
        row.addView(TextView(act).apply {
            text = label; textSize = 15f; setTextColor(C.TEXT)
            if (i == checked) paint.isFakeBoldText = true
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        if (i == checked) row.addView(TextView(act).apply { text = "✓"; textSize = 17f; setTextColor(C.ACCENT); paint.isFakeBoldText = true })
        root.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(8) })
    }
    dlg = dialogBuilder(act)
        .setCustomTitle(sheetHeader(act, title))
        .setView(android.widget.ScrollView(act).apply { addView(root) })
        .create()
    dlg.show()
    styleSheet(act, dlg)
}

fun showThemePicker(act: Activity) {
    val cur = Store.theme(act)
    val pick = Themes.PICK
    showSheetMenu(act, "테마", pick.map { it.second }, pick.indexOfFirst { it.first == cur }.coerceAtLeast(0), pick.map { p -> Themes.ALL.firstOrNull { it.key == p.first } }) { which ->
        Store.setTheme(act, pick[which].first)
        Themes.apply(act)
        WidgetUpdater.render(act.applicationContext)
        act.recreate()
    }
}

fun showSettings(act: Activity, onSaved: () -> Unit) {
    val root = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(act.dp(24), act.dp(8), act.dp(24), 0)
    }
    root.addView(TextView(act).apply {
        text = "노션 ‘내부 통합’ 토큰을 붙여넣으세요.\n이 폰 안에만 저장되며 다른 곳으로 보내지 않습니다.\n(노션 일정 DB의 ··· > 연결에 그 통합이 추가돼 있어야 합니다)"
        setTextColor(C.SUB)
        textSize = 13f
    })
    val etToken = EditText(act).apply {
        hint = "ntn_ 또는 secret_ 로 시작"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        setSingleLine(true)
        setText(Store.token(act))
        setTextColor(C.TEXT); setHintTextColor(C.SUB)
        backgroundTintList = ColorStateList.valueOf(C.ACCENT)
    }
    root.addView(etToken)
    val etDb = EditText(act).apply {
        hint = "일정 DB 주소 또는 ID"
        setSingleLine(true)
        setText(Store.rawDb(act))
        setTextColor(C.TEXT); setHintTextColor(C.SUB)
        backgroundTintList = ColorStateList.valueOf(C.ACCENT)
    }
    root.addView(etDb)
    dialogBuilder(act)
        .setCustomTitle(titleView(act, "노션 연동 설정"))
        .setView(root)
        .setNegativeButton("취소", null)
        .setPositiveButton("저장") { _, _ ->
            Store.save(act, etToken.text.toString(), etDb.text.toString())
            Repo.refreshKinds(act)
            onSaved()
        }
        .create().also { d -> d.show(); styleDialog(act, d) }
}


/** 일정을 delta 일만큼 옮기거나(copy=false) 그 날짜로 복사(copy=true) 한다 */
fun moveOrCopy(act: Activity, ev: Ev, delta: Long, copy: Boolean, onDone: () -> Unit) {
    val ns = ev.startDay.plusDays(delta)
    val startStr = if (ev.time.isNotEmpty()) "${ns}T${ev.time}:00${offsetOf(ns, ev.time)}" else ns.toString()
    val endStr = if (ev.time.isEmpty() && ev.end.length >= 10 && ev.endDay != ev.startDay) ev.endDay.plusDays(delta).toString() else ""
    val app = act.applicationContext
    Thread {
        try {
            if (copy) Notion.create(Store.token(app), Store.db(app), ev.title, startStr, endStr, ev.kind, null, null,
                ev.items.map { v -> if (v.isEmpty()) null else v })
            else Notion.update(Store.token(app), ev.id, ev.title, startStr, endStr, ev.kind, ev.done)
            act.runOnUiThread {
                Toast.makeText(act, (if (copy) "복사했습니다 → " else "옮겼습니다 → ") + "${ns.monthValue}/${ns.dayOfMonth}", Toast.LENGTH_SHORT).show()
                onDone()
            }
        } catch (e: Exception) {
            act.runOnUiThread {
                Toast.makeText(act, e.message ?: "실패", Toast.LENGTH_LONG).show()
                onDone()
            }
        }
    }.start()
}

/** 일정을 꾹 눌렀을 때: 복사 · 날짜 이동 · 삭제 */
fun showEventMenu(act: Activity, ev: Ev, date: LocalDate, siblings: List<Ev>, onChanged: () -> Unit) {
    val items = arrayOf("복제 (같은 날에 하나 더)", "복사 (다른 날짜로)", "날짜 이동", "위로 올리기", "아래로 내리기", if (ev.dday) "D-day 해제" else "D-day 로 표시", "같은 제목 일정 한꺼번에 관리", "삭제")
    val dlg = dialogBuilder(act)
        .setCustomTitle(titleView(act, stripPrefix(ev.title)))
        .setItems(items) { _, which ->
            when (which) {
                0 -> moveOrCopy(act, ev, 0L, true, onChanged)
                1, 2 -> {
                    val d = ev.startDay
                    DatePickerDialog(act, { _, y, m, day ->
                        val picked = LocalDate.of(y, m + 1, day)
                        moveOrCopy(act, ev, java.time.temporal.ChronoUnit.DAYS.between(d, picked), which == 1, onChanged)
                    }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                }
                3, 4 -> {
                    // 같은 완료 상태끼리만 자리를 바꾼다
                    val idx = siblings.indexOfFirst { it.id == ev.id }
                    val j = if (which == 3) idx - 1 else idx + 1
                    if (idx < 0 || j < 0 || j >= siblings.size || siblings[j].done != ev.done) {
                        Toast.makeText(act, if (which == 3) "맨 위예요" else "맨 아래예요", Toast.LENGTH_SHORT).show()
                    } else {
                        val ids = siblings.map { it.id }.toMutableList()
                        java.util.Collections.swap(ids, idx, j)
                        Store.setOrder(act, date, ids)
                        WidgetUpdater.render(act.applicationContext)
                        onChanged()
                    }
                }
                5 -> {
                    val app = act.applicationContext
                    val want = !ev.dday
                    Thread {
                        try {
                            if (!Store.ddayOk(app)) { if (Notion.ensureDdayProp(Store.token(app), Store.db(app))) Store.setDdayOk(app, true) }
                            Notion.update(Store.token(app), ev.id, ev.title, ev.start, ev.end, ev.kind, ev.done, null, want)
                            act.runOnUiThread {
                                Toast.makeText(act, if (want) "D-day 로 표시했어요" else "D-day 를 해제했어요", Toast.LENGTH_SHORT).show()
                                onChanged()
                            }
                        } catch (x: Exception) {
                            act.runOnUiThread { Toast.makeText(act, x.message ?: "실패", Toast.LENGTH_LONG).show() }
                        }
                    }.start()
                }
                6 -> showSeriesMenu(act, ev, onChanged)
                else -> {
                    val c = dialogBuilder(act)
                        .setCustomTitle(titleView(act, "삭제할까요?"))
                        .setMessage("‘${ev.title}’ 일정을 노션 휴지통으로 보냅니다. 노션에서 복구할 수 있습니다.")
                        .setNegativeButton("취소", null)
                        .setPositiveButton("삭제") { _, _ ->
                            val app = act.applicationContext
                            Thread {
                                try {
                                    Notion.archive(Store.token(app), ev.id)
                                    act.runOnUiThread { onChanged(); undoDelete(act, ev, onChanged) }
                                } catch (e: Exception) {
                                    act.runOnUiThread { Toast.makeText(act, e.message ?: "삭제 실패", Toast.LENGTH_LONG).show() }
                                }
                            }.start()
                        }.create()
                    c.show(); styleDialog(act, c)
                }
            }
        }.create()
    dlg.show()
    styleDialog(act, dlg)
}


/** 칸이 모자라면 다음 줄로 넘어가는 칩 배치 */
class FlowLayout(c: Context) : ViewGroup(c) {
    var hGap = 0
    var vGap = 0
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val maxW = MeasureSpec.getSize(wSpec) - paddingLeft - paddingRight
        var x = 0; var y = 0; var rowH = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (v.visibility == View.GONE) continue
            v.measure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            val w = v.measuredWidth
            if (x > 0 && x + w > maxW) { x = 0; y += rowH + vGap; rowH = 0 }
            x += w + hGap; rowH = maxOf(rowH, v.measuredHeight)
        }
        setMeasuredDimension(MeasureSpec.getSize(wSpec), y + rowH + paddingTop + paddingBottom)
    }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = r - l - paddingLeft - paddingRight
        var x = 0; var y = 0; var rowH = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (v.visibility == View.GONE) continue
            val w = v.measuredWidth; val h = v.measuredHeight
            if (x > 0 && x + w > maxW) { x = 0; y += rowH + vGap; rowH = 0 }
            v.layout(paddingLeft + x, paddingTop + y, paddingLeft + x + w, paddingTop + y + h)
            x += w + hGap; rowH = maxOf(rowH, h)
        }
    }
}


/** 반복 규칙 */
private val RULE_NAMES = arrayOf("매일", "매주", "2주마다", "매월", "매년 (양력)")
private fun ruleStep(rule: Int, base: LocalDate, i: Int): LocalDate = when (rule) {
    0 -> base.plusDays(i.toLong()); 1 -> base.plusWeeks(i.toLong()); 2 -> base.plusWeeks(2L * i)
    3 -> base.plusMonths(i.toLong()); else -> base.plusYears(i.toLong())
}
/** 일정을 newDay 로 옮긴 시작·끝 문자열 (시간과 걸치는 기간은 그대로) */
private fun shiftedTimes(x: Ev, newDay: LocalDate): Pair<String, String> {
    val s = newDay.toString() + x.start.substring(10)
    val en = if (x.end.length >= 10) newDay.plusDays(java.time.temporal.ChronoUnit.DAYS.between(x.startDay, x.endDay)).toString() else x.end
    return s to en
}

/** 같은 제목의 일정(반복으로 만든 일정 등)을 한꺼번에 지우거나 고치고, 반복을 더 만들거나 간격을 바꾼다 */
fun showSeriesMenu(act: Activity, ev: Ev, onChanged: () -> Unit) {
    val app = act.applicationContext
    val wait = dialogBuilder(act).setCustomTitle(titleView(act, "같은 제목 일정 찾는 중…")).setCancelable(true).create()
    wait.show(); styleDialog(act, wait)
    Thread {
        val all = try { Notion.queryByTitle(Store.token(app), Store.db(app), ev.title).sortedBy { it.start } } catch (x: Exception) {
            act.runOnUiThread { wait.dismiss(); Toast.makeText(act, x.message ?: "불러오기 실패", Toast.LENGTH_LONG).show() }; return@Thread
        }
        val later = all.filter { it.id == ev.id || it.start >= ev.start }
        act.runOnUiThread {
            wait.dismiss()
            fun confirm(msg: String, run: () -> Unit) {
                val c = dialogBuilder(act).setCustomTitle(titleView(act, "진행할까요?")).setMessage(msg)
                    .setNegativeButton("취소", null).setPositiveButton("진행") { _, _ -> run() }.create()
                c.show(); styleDialog(act, c)
            }
            val acts = ArrayList<Pair<String, () -> Unit>>()
            if (all.size > 1) {
                acts.add("이 일정 이후 ${later.size}건 삭제" to {
                    confirm("${later.size}건을 노션 휴지통으로 보냅니다. 노션에서 복구할 수 있어요.") { bulkRun(act, later, "삭제", onChanged) { x -> Notion.archive(Store.token(app), x.id) } }
                })
                acts.add("같은 제목 ${all.size}건 모두 삭제" to {
                    confirm("${all.size}건을 노션 휴지통으로 보냅니다. 노션에서 복구할 수 있어요.") { bulkRun(act, all, "삭제", onChanged) { x -> Notion.archive(Store.token(app), x.id) } }
                })
                acts.add("이 일정 이후 ${later.size}건 제목 바꾸기" to {
                    val et = EditText(act).apply { setText(ev.title); setSingleLine(true); setTextColor(C.TEXT); backgroundTintList = ColorStateList.valueOf(C.ACCENT) }
                    val box = LinearLayout(act).apply { setPadding(act.dp(24), act.dp(8), act.dp(24), 0); addView(et) }
                    val c = dialogBuilder(act).setCustomTitle(titleView(act, "새 제목 (${later.size}건)")).setView(box)
                        .setNegativeButton("취소", null)
                        .setPositiveButton("바꾸기") { _, _ ->
                            val nt = et.text.toString().trim()
                            if (nt.isNotEmpty()) bulkRun(act, later, "제목 변경", onChanged) { x -> Notion.update(Store.token(app), x.id, nt, x.start, x.end, x.kind, x.done) }
                        }.create()
                    c.show(); styleDialog(act, c)
                })
                acts.add("이 일정 이후 ${later.size}건 그룹 바꾸기" to {
                    val ks = Store.kinds(act).toTypedArray()
                    val c = dialogBuilder(act).setCustomTitle(titleView(act, "그룹 선택 (${later.size}건)"))
                        .setItems(ks) { _, i ->
                            bulkRun(act, later, "그룹 변경", onChanged) { x -> Notion.update(Store.token(app), x.id, x.title, x.start, x.end, ks[i], x.done) }
                        }.create()
                    c.show(); styleDialog(act, c)
                })
            }
            if (later.size > 1) acts.add("이 일정 이후 ${later.size - 1}건 반복 간격 바꾸기" to {
                val c = dialogBuilder(act).setCustomTitle(titleView(act, "새 반복 간격"))
                    .setItems(RULE_NAMES) { _, r ->
                        val first = later.first()
                        confirm("‘${stripPrefix(ev.title)}’ ${later.first().startDay.monthValue}/${later.first().startDay.dayOfMonth} 일정은 그대로 두고, 이후 ${later.size - 1}건의 날짜를 ${RULE_NAMES[r]}로 다시 맞춥니다.") {
                            bulkRun(act, later.drop(1), "날짜 변경", onChanged) { x ->
                                val idx = later.indexOfFirst { it.id == x.id }
                                val (s, en) = shiftedTimes(x, ruleStep(r, first.startDay, idx))
                                Notion.update(Store.token(app), x.id, x.title, s, en, x.kind, x.done)
                            }
                        }
                    }.create()
                c.show(); styleDialog(act, c)
            })
            acts.add("반복 일정 ${if (all.size > 1) "더 만들기 (마지막 ${all.last().startDay.monthValue}/${all.last().startDay.dayOfMonth} 뒤에 이어서)" else "만들기"}" to {
                val last = all.last()
                val c = dialogBuilder(act).setCustomTitle(titleView(act, "반복 간격"))
                    .setItems(RULE_NAMES) { _, r ->
                        val counts = intArrayOf(2, 3, 4, 5, 6, 8, 10, 12, 26, 52)
                        val c2 = dialogBuilder(act).setCustomTitle(titleView(act, "몇 건 더 만들까요?"))
                            .setItems(counts.map { "${it}건" }.toTypedArray()) { _, k ->
                                val n = counts[k]
                                val newOnes = (1..n).map { i ->
                                    val (s, en) = shiftedTimes(last, ruleStep(r, last.startDay, i))
                                    last.copy(id = "new$i", start = s, end = en, done = false)
                                }
                                confirm("‘${stripPrefix(ev.title)}’ 을(를) ${RULE_NAMES[r]} 간격으로 ${n}건 더 만듭니다. (${newOnes.first().startDay.monthValue}/${newOnes.first().startDay.dayOfMonth} ~ ${newOnes.last().startDay.monthValue}/${newOnes.last().startDay.dayOfMonth})") {
                                    bulkRun(act, newOnes, "일정 만들기", onChanged) { x ->
                                        Notion.create(Store.token(app), Store.db(app), x.title, x.start, x.end, x.kind, x.type.ifEmpty { null }, if (x.dday) true else null,
                                            x.items.map { v -> if (v.isEmpty()) null else v })
                                    }
                                }
                            }.create()
                        c2.show(); styleDialog(act, c2)
                    }.create()
                c.show(); styleDialog(act, c)
            })
            val d = dialogBuilder(act).setCustomTitle(titleView(act, "‘${stripPrefix(ev.title)}’ 같은 제목 ${all.size}건" + if (all.size > 1) " (${all.first().startDay.monthValue}/${all.first().startDay.dayOfMonth} ~ ${all.last().startDay.monthValue}/${all.last().startDay.dayOfMonth})" else ""))
                .setItems(acts.map { it.first }.toTypedArray()) { _, w -> acts[w].second() }.create()
            d.show(); styleDialog(act, d)
        }
    }.start()
}

/** 지난 날짜에 끝내지 못한 일정을 골라 오늘로 옮긴다 */
fun showOverdue(act: Activity, onChanged: () -> Unit) {
    val app = act.applicationContext
    val wait = dialogBuilder(act).setCustomTitle(titleView(act, "지난 미완료 일정 찾는 중…")).setCancelable(true).create()
    wait.show(); styleDialog(act, wait)
    Thread {
        val today = LocalDate.now()
        val list = try {
            Notion.query(Store.token(app), Store.db(app), today.minusDays(90).toString(), today.minusDays(1).toString())
                .filter { !it.done && it.endDay.isBefore(today) }.sortedBy { it.start }
        } catch (x: Exception) {
            act.runOnUiThread { wait.dismiss(); Toast.makeText(act, x.message ?: "불러오기 실패", Toast.LENGTH_LONG).show() }; return@Thread
        }
        act.runOnUiThread {
            wait.dismiss()
            if (list.isEmpty()) { Toast.makeText(act, "지난 90일 안에 끝내지 못한 일정이 없어요 👍", Toast.LENGTH_LONG).show(); return@runOnUiThread }
            val checked = BooleanArray(list.size) { true }
            val labels = list.map { "${it.startDay.monthValue}/${it.startDay.dayOfMonth}  ${stripPrefix(it.title)}" }.toTypedArray()
            val d = dialogBuilder(act).setCustomTitle(titleView(act, "지난 미완료 ${list.size}건 → 오늘로"))
                .setMultiChoiceItems(labels, checked) { _, i, v -> checked[i] = v }
                .setNegativeButton("취소", null)
                .setPositiveButton("오늘로 옮기기", null).create()
            d.show(); styleDialog(act, d)
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pick = list.filterIndexed { i, _ -> checked[i] }
                if (pick.isEmpty()) { Toast.makeText(act, "옮길 일정을 고르세요", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                d.dismiss()
                bulkRun(act, pick, "오늘로 이월", onChanged) { x ->
                    val (s, en) = shiftedTimes(x, today)
                    Notion.update(Store.token(app), x.id, x.title, s, en, x.kind, x.done)
                }
            }
        }
    }.start()
}

/** 지금 불러온 일정 중 지난 날짜에 끝나지 않은 것 */
fun overdueCount(all: List<Ev>): Int { val t = LocalDate.now(); return all.count { !it.done && it.endDay.isBefore(t) } }

/** 달력 제목을 눌러 년·월을 골라 이동 */
fun showMonthPicker(act: Activity, cur: java.time.YearMonth, onPick: (java.time.YearMonth) -> Unit) {
    val ys = android.widget.NumberPicker(act).apply { minValue = 2000; maxValue = 2060; value = cur.year; wrapSelectorWheel = false }
    val ms = android.widget.NumberPicker(act).apply {
        minValue = 1; maxValue = 12; value = cur.monthValue
        displayedValues = Array(12) { "${it + 1}월" }
    }
    val row = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        setPadding(act.dp(16), act.dp(8), act.dp(16), act.dp(8))
        addView(ys, LinearLayout.LayoutParams(act.dp(110), WRAP))
        addView(ms, LinearLayout.LayoutParams(act.dp(90), WRAP).apply { leftMargin = act.dp(16) })
    }
    val d = dialogBuilder(act).setCustomTitle(titleView(act, "이동할 달")).setView(row)
        .setNegativeButton("취소", null)
        .setPositiveButton("이동") { _, _ -> onPick(java.time.YearMonth.of(ys.value, ms.value)) }.create()
    d.show(); styleDialog(act, d)
}

/** 처음 일정이 보일 때 한 번만: 끌어서 옮기기 안내 */
/** 일정 상세 칸에서 달력으로 끌 때 실려 가는 정보 */
class EvDrag(val ev: Ev, val from: LocalDate)

fun showDragHintOnce(act: Activity) {
    if (Store.dragHintShown(act)) return
    Store.setDragHintShown(act)
    val d = dialogBuilder(act).setCustomTitle(titleView(act, "💡 이렇게도 쓸 수 있어요"))
        .setMessage("• 달력의 일정을 길게 누른 채 다른 날짜로 끌면 날짜가 옮겨져요\n• 아래 일정 목록에서도 일정을 길게 눌러 달력의 날짜로 끌 수 있어요. 끌지 않고 손을 떼면 복제·복사·삭제 메뉴가 나와요\n• 날짜 칸을 길게 누르면 그 날 새 일정을 바로 만들어요\n• 달력 위 년·월을 누르면 원하는 달로 바로 이동해요")
        .setPositiveButton("알겠어요", null).create()
    d.show(); styleDialog(act, d)
}

/** 일정 여러 건에 같은 작업을 차례로 한다(노션 속도 제한 때문에 천천히). 끝나면 결과를 알린다 */
fun bulkRun(act: Activity, list: List<Ev>, what: String, onChanged: () -> Unit, op: (Ev) -> Unit) {
    val pd = dialogBuilder(act).setCustomTitle(titleView(act, "$what 중… 0/${list.size}")).setCancelable(false).create()
    pd.show(); styleDialog(act, pd)
    Thread {
        var ok = 0; var fail = 0; var last = ""
        for ((i, x) in list.withIndex()) {
            try {
                try { op(x) } catch (y: Exception) { Thread.sleep(900); op(x) }
                ok++
            } catch (y: Exception) { fail++; last = y.message ?: "" }
            act.runOnUiThread { pd.setCustomTitle(titleView(act, "$what 중… ${i + 1}/${list.size}")) }
            Thread.sleep(330)
        }
        act.runOnUiThread {
            pd.dismiss()
            Toast.makeText(act, if (fail == 0) "$what ${ok}건 완료" else "$what ${ok}건 완료, ${fail}건 실패 ($last)", Toast.LENGTH_LONG).show()
            onChanged()
        }
    }.start()
}
