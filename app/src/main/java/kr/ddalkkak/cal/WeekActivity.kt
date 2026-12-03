package kr.ddalkkak.cal

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** 주간 보기: 한 주(일~토)의 일정을 날짜별로 이어서 보여 준다 */
class WeekActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) {
        val fs = Store.fontScale(base)
        if (fs == 1f) { super.attachBaseContext(base); return }
        val cfg = android.content.res.Configuration(base.resources.configuration)
        cfg.fontScale = base.resources.configuration.fontScale * fs
        super.attachBaseContext(base.createConfigurationContext(cfg))
    }

    private lateinit var box: LinearLayout
    private lateinit var tvTitle: TextView
    private lateinit var tvStatus: TextView
    private var weekStart: LocalDate = startOfWeek(LocalDate.now())
    private var events: List<Ev> = emptyList()
    private var seq = 0
    private var previewMode = false

    private fun startOfWeek(d: LocalDate): LocalDate = d.minusDays((d.dayOfWeek.value % 7).toLong())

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
        previewMode = intent.getBooleanExtra("preview", false)
        intent.getStringExtra("date")?.let { try { weekStart = startOfWeek(LocalDate.parse(it)) } catch (e: Exception) { } }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.BG)
            setPadding(dp(14), dp(34), dp(14), dp(8))
        }
        fun btn(label: String, onClick: () -> Unit) = TextView(this).apply {
            text = label; textSize = 20f; setTextColor(C.TEXT); gravity = Gravity.CENTER
            background = rounded(this@WeekActivity, C.CARD, 20)
            setPadding(dp(14), dp(4), dp(14), dp(6))
            setOnClickListener { onClick() }
        }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bar.addView(btn("‹") { finish() })
        tvTitle = TextView(this).apply { textSize = 18f; setTextColor(C.TEXT); paint.isFakeBoldText = true; setPadding(dp(12), 0, 0, 0) }
        bar.addView(tvTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(btn("오늘") { weekStart = startOfWeek(LocalDate.now()); load() }.apply { textSize = 14f })
        bar.addView(btn("◂") { weekStart = weekStart.minusWeeks(1); load() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6) })
        bar.addView(btn("▸") { weekStart = weekStart.plusWeeks(1); load() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6) })
        col.addView(bar)
        tvStatus = TextView(this).apply { textSize = 12f; setTextColor(C.SUB); setPadding(dp(4), dp(8), dp(4), dp(4)) }
        col.addView(tvStatus)
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(ScrollView(this).apply { addView(box) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(col)
    }

    override fun onResume() {
        super.onResume()
        if (!previewMode) load()
    }

    private fun weekMonths(): List<YearMonth> = listOf(YearMonth.from(weekStart), YearMonth.from(weekStart.plusDays(6))).distinct()

    private fun shown(): List<Ev> = filterEvents(this, events, Store.appType(this), Store.appFilter(this))

    private fun load() {
        // 먼저 저장된 일정으로 바로 그리고, 노션에서 이번 주만 새로 받아 덮는다
        events = weekMonths().flatMap { Store.loadCache(this, it) }.distinctBy { it.id }
        render()
        if (previewMode) return
        val my = ++seq
        val app = applicationContext
        val from = weekStart.toString(); val to = weekStart.plusDays(6).toString()
        tvStatus.setTextColor(C.SUB); tvStatus.text = "불러오는 중…"
        Thread {
            try {
                val list = Notion.query(Store.token(app), Store.db(app), weekStart.minusDays(35).toString(), to)
                runOnUiThread { if (my == seq && !isFinishing) { events = list; tvStatus.text = ""; render() } }
            } catch (e: Exception) {
                runOnUiThread { if (my == seq && !isFinishing) { tvStatus.setTextColor(C.RED); tvStatus.text = "동기화 실패 · 저장된 일정을 보여드려요" } }
            }
        }.start()
    }

    fun previewLoad(week: LocalDate, list: List<Ev>) {
        previewMode = true
        weekStart = startOfWeek(week); events = list; render()
    }

    private fun render() {
        val end = weekStart.plusDays(6)
        tvTitle.text = "${weekStart.monthValue}월 ${weekStart.dayOfMonth}일 ~ " + (if (end.monthValue != weekStart.monthValue) "${end.monthValue}월 " else "") + "${end.dayOfMonth}일"
        box.removeAllViews()
        val list = shown()
        val today = LocalDate.now()
        for (i in 0..6) {
            val d = weekStart.plusDays(i.toLong())
            val hol = Holidays.name(d)
            val red = d.dayOfWeek.value == 7 || hol != null
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(14), dp(4), dp(4)) }
            head.addView(TextView(this).apply {
                text = "${d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)} ${d.dayOfMonth}" + (if (d == today) "  오늘" else "")
                textSize = 14f; paint.isFakeBoldText = true
                setTextColor(if (d == today) C.ACCENT else if (red) C.RED else if (d.dayOfWeek.value == 6) C.BLUE else C.TEXT)
            })
            if (hol != null) head.addView(TextView(this).apply { text = "  $hol"; textSize = 12f; setTextColor(C.RED) })
            head.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            head.addView(TextView(this).apply {
                text = "＋"; textSize = 18f; setTextColor(C.SUB); setPadding(dp(12), 0, dp(6), 0)
                setOnClickListener { showEditor(this@WeekActivity, null, d) { load() } }
            })
            box.addView(head)
            val dayBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            box.addView(dayBox)
            buildDayRows(this, dayBox, d, list, { load() }, true)
        }
        box.addView(View(this), LinearLayout.LayoutParams(1, dp(40)))
    }
}
