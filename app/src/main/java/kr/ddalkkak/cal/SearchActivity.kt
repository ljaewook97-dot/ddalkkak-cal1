package kr.ddalkkak.cal

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** 일정 검색: 제목 · 그룹 이름 · 날짜(12/3, 2026-12-03)로 찾는다 */
class SearchActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) {
        val fs = Store.fontScale(base)
        if (fs == 1f) { super.attachBaseContext(base); return }
        val cfg = android.content.res.Configuration(base.resources.configuration)
        cfg.fontScale = base.resources.configuration.fontScale * fs
        super.attachBaseContext(base.createConfigurationContext(cfg))
    }

    private lateinit var box: LinearLayout
    private lateinit var status: TextView
    private lateinit var et: EditText
    private var seq = 0
    private lateinit var projBox: FlowLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        setTheme(if (C.LIGHT) android.R.style.Theme_Material_Light_NoActionBar else android.R.style.Theme_Material_NoActionBar)
        super.onCreate(savedInstanceState)
        window.statusBarColor = C.BG
        window.navigationBarColor = C.BG
        if (C.LIGHT) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.BG)
            setPadding(dp(14), dp(34), dp(14), dp(8))
        }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bar.addView(TextView(this).apply {
            text = "‹"; textSize = 26f; setTextColor(C.TEXT); gravity = Gravity.CENTER
            background = rounded(this@SearchActivity, C.CARD, 20)
            setPadding(dp(14), 0, dp(14), dp(3))
            setOnClickListener { finish() }
        })
        et = EditText(this).apply {
            hint = "제목 · 그룹 · 날짜(12/3)로 찾기"
            setSingleLine(true)
            textSize = 16f
            setTextColor(C.TEXT); setHintTextColor(C.SUB)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            background = rounded(this@SearchActivity, C.CARD, 14)
            setPadding(dp(14), dp(11), dp(14), dp(11))
            setOnEditorActionListener { _, _, _ -> go(); true }
        }
        bar.addView(et, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(TextView(this).apply {
            text = "검색"; textSize = 15f; setTextColor(C.ACCENT); paint.isFakeBoldText = true
            setPadding(dp(14), dp(10), dp(6), dp(10))
            setOnClickListener { go() }
        })
        col.addView(bar)
        projBox = FlowLayout(this).apply { hGap = dp(6); vGap = dp(6); setPadding(dp(2), dp(10), dp(2), 0) }
        col.addView(projBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        buildProjects()
        status = TextView(this).apply { textSize = 12f; setTextColor(C.SUB); setPadding(dp(6), dp(10), dp(6), dp(6)) }
        col.addView(status)
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(ScrollView(this).apply { addView(box) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(col)
        val pre = intent.getStringExtra("q")
        if (!pre.isNullOrEmpty()) { et.setText(pre); go() } else {
            et.requestFocus()
        }
    }

    /** 프로젝트 바로가기: 이름(제목·항목에 들어 있는 말)을 등록해 두고 눌러서 모아 본다. 길게 누르면 삭제 */
    private fun buildProjects() {
        projBox.removeAllViews()
        fun chip(label: String, on: Boolean, click: () -> Unit, long: (() -> Unit)? = null) = TextView(this).apply {
            text = label; textSize = 13f; paint.isFakeBoldText = true
            setTextColor(if (on) C.ACCENT else C.TEXT)
            background = rounded(this@SearchActivity, C.CARD, 16)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setOnClickListener { click() }
            if (long != null) setOnLongClickListener { long(); true }
        }
        for (p in Store.projects(this)) projBox.addView(chip(p, et.text.toString().trim() == p, { et.setText(p); go(); buildProjects() }, {
            android.app.AlertDialog.Builder(this).setTitle("‘$p’ 바로가기를 지울까요?")
                .setNegativeButton("취소", null)
                .setPositiveButton("지우기") { _, _ -> Store.setProjects(this, Store.projects(this) - p); buildProjects() }.show()
        }).also { it.layoutParams = ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT) })
        projBox.addView(chip("＋ 프로젝트", false, {
            val input = EditText(this).apply { hint = "예: 내곡, 마곡"; setSingleLine(true) }
            val wrap = LinearLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) }
            android.app.AlertDialog.Builder(this).setTitle("프로젝트 이름 (제목·항목에 들어 있는 말)").setView(wrap)
                .setNegativeButton("취소", null)
                .setPositiveButton("추가") { _, _ ->
                    val n = input.text.toString().trim()
                    if (n.isNotEmpty() && n !in Store.projects(this)) { Store.setProjects(this, Store.projects(this) + n); buildProjects() }
                }.show()
        }).also { it.layoutParams = ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT) })
    }

    private fun go() {
        val q = et.text.toString().trim()
        if (q.isEmpty()) return
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(et.windowToken, 0)
        val my = ++seq
        status.setTextColor(C.SUB)
        status.text = "찾는 중…"
        box.removeAllViews()
        val app = applicationContext
        Thread {
            try {
                val list = Notion.search(Store.token(app), Store.db(app), q, Store.kinds(app))
                runOnUiThread { if (my == seq && !isFinishing) show(list) }
            } catch (e: Exception) {
                runOnUiThread { if (my == seq && !isFinishing) { status.setTextColor(C.RED); status.text = e.message ?: "검색 실패" } }
            }
        }.start()
    }

    fun show(list: List<Ev>) {
        box.removeAllViews()
        status.setTextColor(C.SUB)
        status.text = if (list.isEmpty()) "" else "${list.size}건 · 미완료 ${list.count { !it.done }} · 완료 ${list.count { it.done }} · 눌러서 그 날짜로 이동"
        if (list.isEmpty()) {
            box.addView(TextView(this).apply { text = "🔍"; textSize = 32f; gravity = Gravity.CENTER; setPadding(0, dp(50), 0, 0) })
            box.addView(TextView(this).apply { text = "찾은 일정이 없어요"; textSize = 15f; setTextColor(C.TEXT); paint.isFakeBoldText = true; gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) })
            box.addView(TextView(this).apply { text = "제목, 그룹 이름, 날짜(12/3)로 찾아보세요"; textSize = 12.5f; setTextColor(C.SUB); gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) })
        }
        var lastYm = ""
        for (ev in list) {
            val d = ev.startDay
            val ymk = "${d.year}년 ${d.monthValue}월"
            if (ymk != lastYm) {
                lastYm = ymk
                box.addView(TextView(this).apply {
                    text = "$ymk · ${list.count { it.startDay.year == d.year && it.startDay.monthValue == d.monthValue }}건"; textSize = 13f; setTextColor(C.SUB); paint.isFakeBoldText = true
                    setPadding(dp(6), dp(14), 0, dp(4))
                })
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(this@SearchActivity, C.CARD, 14)
                setPadding(dp(12), dp(11), dp(12), dp(11))
                setOnClickListener {
                    startActivity(Intent(this@SearchActivity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra("date", d.toString()))
                    finish()
                }
            }
            row.addView(TextView(this).apply {
                text = "${d.monthValue}/${d.dayOfMonth}\n" + d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)
                textSize = 12f; gravity = Gravity.CENTER
                setTextColor(if (Holidays.isHoliday(d) || d.dayOfWeek.value == 7) C.RED else C.SUB)
            }, LinearLayout.LayoutParams(dp(42), ViewGroup.LayoutParams.WRAP_CONTENT))
            val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0) }
            mid.addView(TextView(this).apply {
                text = (if (ev.dday) "📌 " else "") + stripPrefix(ev.title)
                textSize = 15f; setTextColor(if (ev.done) C.SUB else C.TEXT)
                if (ev.done) paint.isStrikeThruText = true
            })
            val sub = listOfNotNull(ev.kind.takeIf { it.isNotEmpty() }, ev.time.takeIf { it.isNotEmpty() }).joinToString(" · ")
            if (sub.isNotEmpty()) mid.addView(TextView(this).apply { text = sub; textSize = 12f; setTextColor(if (ev.kind.isNotEmpty()) kindColor(ev.kind) else C.SUB) })
            for ((i, it) in ev.items.withIndex()) if (it.isNotBlank()) mid.addView(TextView(this).apply {
                text = "${i + 1}. ${it.trim()}"; textSize = 12f; setTextColor(C.SUB)
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            })
            row.addView(mid, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
        }
    }
}
