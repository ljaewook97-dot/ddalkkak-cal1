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

/** 어두운 둥근 카드 + 포인트색 버튼으로 다이얼로그를 꾸민다 */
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
fun buildDayRows(act: Activity, box: LinearLayout, date: LocalDate, all: List<Ev>, onChanged: () -> Unit) {
    box.removeAllViews()
    val list = sortDay(act, date, all.filter { it.covers(date) })
    if (list.isEmpty()) {
        val tv = TextView(act).apply {
            text = "일정이 없습니다"
            setTextColor(C.SUB)
            textSize = 14f
            setPadding(act.dp(6), act.dp(10), 0, act.dp(10))
        }
        box.addView(tv)
        return
    }
    for ((idx, ev) in list.withIndex()) {
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(act.dp(6), act.dp(10), act.dp(6), act.dp(10))
        }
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
        row.setOnLongClickListener { showEventMenu(act, ev, date, list, onChanged); true }
        if (list.size > 1) {
            val grip = TextView(act).apply {
                text = "≡"
                textSize = 22f
                setTextColor(C.SUB)
                gravity = Gravity.CENTER
                setPadding(act.dp(12), act.dp(2), act.dp(6), act.dp(2))
                setOnTouchListener { _, me ->
                    if (me.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                        row.background = rounded(act, C.CARD, 12)
                        row.alpha = 0.55f
                        val clip = android.content.ClipData.newPlainText("ev", ev.id)
                        row.startDragAndDrop(clip, View.DragShadowBuilder(row), ev.id, 0)
                        true
                    } else false
                }
            }
            row.addView(grip, LinearLayout.LayoutParams(WRAP, WRAP))
        }
        box.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        if (idx < list.size - 1) {
            box.addView(View(act).apply { setBackgroundColor(C.LINE) }, LinearLayout.LayoutParams(MATCH, 1))
        }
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
                others.forEachIndexed { i, r -> r.setBackgroundColor(if (i == target) 0x22888888 else 0) }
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
        setPadding(act.dp(24), act.dp(8), act.dp(24), act.dp(4))
    }
    val etTitle = EditText(act).apply {
        hint = "제목"
        textSize = 18f
        setTextColor(C.TEXT)
        setHintTextColor(C.SUB)
        backgroundTintList = ColorStateList.valueOf(C.ACCENT)
        setSingleLine(true)
        setText(ev?.title ?: "")
        setSelection(text.length)
    }
    root.addView(etTitle)

    fun flat(label: String): Button = Button(act).apply {
        isAllCaps = false
        text = label
        setTextColor(C.TEXT)
        background = rounded(act, C.SEL, 14)
        stateListAnimator = null
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setPadding(act.dp(16), 0, act.dp(16), 0)
        minHeight = 0
        minimumHeight = act.dp(46)
        textSize = 14f
    }

    val btnStart = flat("")
    val btnEnd = flat("")
    val btnTime = flat("")
    val btnEndClear = flat("✕")
    val btnTimeClear = flat("✕")

    fun refresh() {
        btnStart.text = "날짜  ${start.year}.${start.monthValue}.${start.dayOfMonth}"
        val e = end
        btnEnd.text = if (e == null) "종료일(선택)" else "종료  ${e.year}.${e.monthValue}.${e.dayOfMonth}"
        btnTime.text = if (time.isEmpty()) "시간(선택)" else "시간  $time"
        btnEndClear.visibility = if (e == null) View.GONE else View.VISIBLE
        btnTimeClear.visibility = if (time.isEmpty()) View.GONE else View.VISIBLE
    }

    fun pairRow(main: Button, clear: Button): LinearLayout {
        val r = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        r.addView(main, LinearLayout.LayoutParams(0, WRAP, 1f))
        r.addView(clear, LinearLayout.LayoutParams(act.dp(52), act.dp(46)).apply { leftMargin = act.dp(6) })
        return r
    }

    btnStart.setOnClickListener {
        DatePickerDialog(act, { _, y, m, d ->
            start = LocalDate.of(y, m + 1, d)
            val e = end
            if (e != null && e.isBefore(start)) end = null
            refresh()
        }, start.year, start.monthValue - 1, start.dayOfMonth).show()
    }
    btnEnd.setOnClickListener {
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
    btnTime.setOnClickListener {
        val t = if (time.isEmpty()) LocalTime.of(9, 0) else LocalTime.parse(time)
        TimePickerDialog(act, { _, h, mi ->
            time = String.format("%02d:%02d", h, mi)
            end = null
            refresh()
        }, t.hour, t.minute, true).show()
    }
    btnEndClear.setOnClickListener { end = null; refresh() }
    btnTimeClear.setOnClickListener { time = ""; refresh() }

    root.addView(btnStart, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(8) })
    root.addView(pairRow(btnEnd, btnEndClear), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(4) })
    root.addView(pairRow(btnTime, btnTimeClear), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(4) })

    val ADD = "＋ 새 그룹 추가…"
    val kinds = ArrayList<String>()
    kinds.add("(구분 없음)")
    kinds.addAll(Store.kinds(act))
    if (ev != null && ev.kind.isNotEmpty() && !kinds.contains(ev.kind)) kinds.add(ev.kind)
    kinds.add(ADD)
    val spinner = Spinner(act)
    spinner.background = rounded(act, C.SEL, 14)
    spinner.setPadding(act.dp(10), act.dp(10), act.dp(10), act.dp(10))
    spinner.adapter = object : ArrayAdapter<String>(act, android.R.layout.simple_spinner_dropdown_item, kinds) {
        override fun getView(pos: Int, v: View?, parent: ViewGroup): View =
            (super.getView(pos, v, parent) as TextView).also {
                it.setTextColor(if (pos == 0 || kinds[pos] == ADD) C.SUB else kindColor(kinds[pos]))
                it.textSize = 14f
            }
    }
    val idx = if (ev == null || ev.kind.isEmpty()) 0 else kinds.indexOf(ev.kind).coerceAtLeast(0)
    spinner.setSelection(idx)
    var lastSel = idx
    spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
        override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
            if (kinds[pos] != ADD) { lastSel = pos; return }
            spinner.setSelection(lastSel)
            val et = EditText(act).apply {
                hint = "그룹 이름 (예: 새 프로젝트명)"
                setSingleLine(true)
                setTextColor(C.TEXT); setHintTextColor(C.SUB)
                backgroundTintList = ColorStateList.valueOf(C.ACCENT)
            }
            val box = LinearLayout(act).apply { setPadding(act.dp(24), act.dp(8), act.dp(24), 0); addView(et) }
            val d = dialogBuilder(act)
                .setCustomTitle(titleView(act, "새 그룹 추가"))
                .setView(box)
                .setNegativeButton("취소", null)
                .setPositiveButton("추가", null)
                .create()
            d.show()
            styleDialog(act, d)
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { btn ->
                val name = et.text.toString().trim()
                if (name.isEmpty() || name == ADD || name == "(구분 없음)") { et.error = "이름을 입력하세요"; return@setOnClickListener }
                val existing = kinds.indexOf(name)
                if (existing > 0) { spinner.setSelection(existing); lastSel = existing; d.dismiss(); return@setOnClickListener }
                btn.isEnabled = false
                val app = act.applicationContext
                Thread {
                    var note = ""
                    try {
                        Notion.addKind(Store.token(app), Store.db(app), name)
                    } catch (e: Exception) {
                        note = "노션 목록 추가는 실패했어요. 일정을 저장할 때 함께 만들어져요"
                    }
                    act.runOnUiThread {
                        kinds.add(kinds.size - 1, name)
                        (spinner.adapter as ArrayAdapter<*>).notifyDataSetChanged()
                        val ni = kinds.indexOf(name)
                        spinner.setSelection(ni)
                        lastSel = ni
                        Store.saveKinds(app, kinds.filter { it != ADD && it != "(구분 없음)" })
                        if (note.isNotEmpty()) Toast.makeText(act, note, Toast.LENGTH_LONG).show()
                        d.dismiss()
                    }
                }.start()
            }
        }
        override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
    }
    root.addView(spinner, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(8) })

    val cbDone = CheckBox(act).apply {
        text = "완료"
        isChecked = ev?.done ?: false
        setTextColor(C.TEXT)
        setButtonDrawable(R.drawable.cb_round)
        setPadding(act.dp(10), act.dp(10), 0, act.dp(10))
    }
    if (ev != null) root.addView(cbDone, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = act.dp(6) })

    refresh()

    val b = dialogBuilder(act)
        .setCustomTitle(titleView(act, if (ev == null) "일정 추가" else "일정 수정"))
        .setView(root)
        .setPositiveButton("저장", null)
        .setNegativeButton("취소", null)
    if (ev != null) b.setNeutralButton("삭제", null)
    val dlg = b.create()
    dlg.show()
    styleDialog(act, dlg)

    dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val title = etTitle.text.toString().trim()
        if (title.isEmpty()) {
            etTitle.error = "제목을 입력하세요"
            return@setOnClickListener
        }
        val kind = if (spinner.selectedItemPosition <= 0 || kinds[spinner.selectedItemPosition] == ADD) "" else kinds[spinner.selectedItemPosition]
        val startStr = if (time.isEmpty()) start.toString() else "${start}T$time:00${offsetOf(start, time)}"
        val endStr = if (time.isNotEmpty()) "" else (end?.toString() ?: "")
        val done = cbDone.isChecked
        val app = act.applicationContext
        it.isEnabled = false
        Thread {
            try {
                if (ev == null) Notion.create(Store.token(app), Store.db(app), title, startStr, endStr, kind)
                else Notion.update(Store.token(app), ev.id, title, startStr, endStr, kind, done)
                act.runOnUiThread {
                    dlg.dismiss()
                    onSaved()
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

/** 노션 토큰 · DB 설정 창 */
/** 테마 선택 창: 고르면 바로 적용 */
fun showThemePicker(act: Activity) {
    val cur = Store.theme(act)
    val labels = Themes.ALL.map { it.label }.toTypedArray()
    val dlg = dialogBuilder(act)
        .setCustomTitle(titleView(act, "테마 선택"))
        .setSingleChoiceItems(labels, Themes.ALL.indexOfFirst { it.key == cur }.coerceAtLeast(0)) { d, which ->
            Store.setTheme(act, Themes.ALL[which].key)
            Themes.apply(Themes.ALL[which])
            WidgetUpdater.render(act.applicationContext)
            d.dismiss()
            act.recreate()
        }
        .setNegativeButton("닫기", null)
        .create()
    dlg.show()
    styleDialog(act, dlg)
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
            if (copy) Notion.create(Store.token(app), Store.db(app), ev.title, startStr, endStr, ev.kind)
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
    val items = arrayOf("복사 (다른 날짜로)", "날짜 이동", "위로 올리기", "아래로 내리기", "삭제")
    val dlg = dialogBuilder(act)
        .setCustomTitle(titleView(act, stripPrefix(ev.title)))
        .setItems(items) { _, which ->
            when (which) {
                0, 1 -> {
                    val d = ev.startDay
                    DatePickerDialog(act, { _, y, m, day ->
                        val picked = LocalDate.of(y, m + 1, day)
                        moveOrCopy(act, ev, java.time.temporal.ChronoUnit.DAYS.between(d, picked), which == 0, onChanged)
                    }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                }
                2, 3 -> {
                    // 같은 완료 상태끼리만 자리를 바꾼다
                    val idx = siblings.indexOfFirst { it.id == ev.id }
                    val j = if (which == 2) idx - 1 else idx + 1
                    if (idx < 0 || j < 0 || j >= siblings.size || siblings[j].done != ev.done) {
                        Toast.makeText(act, if (which == 2) "맨 위예요" else "맨 아래예요", Toast.LENGTH_SHORT).show()
                    } else {
                        val ids = siblings.map { it.id }.toMutableList()
                        java.util.Collections.swap(ids, idx, j)
                        Store.setOrder(act, date, ids)
                        WidgetUpdater.render(act.applicationContext)
                        onChanged()
                    }
                }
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
                                    act.runOnUiThread { onChanged() }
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
