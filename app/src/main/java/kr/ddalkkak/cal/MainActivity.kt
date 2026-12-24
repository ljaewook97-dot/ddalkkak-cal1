package kr.ddalkkak.cal

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) {
        val fs = Store.fontScale(base)
        if (fs == 1f) { super.attachBaseContext(base); return }
        val cfg = android.content.res.Configuration(base.resources.configuration)
        cfg.fontScale = base.resources.configuration.fontScale * fs
        super.attachBaseContext(base.createConfigurationContext(cfg))
    }

    private lateinit var monthView: MonthView
    private lateinit var tvYear: TextView
    private lateinit var tvMonth: TextView
    private lateinit var tvStatus: TextView
    private lateinit var syncBar: android.widget.ProgressBar
    private lateinit var errBanner: TextView
    private var errAction: () -> Unit = {}
    private var wide = false
    private lateinit var tvDay: TextView
    private lateinit var dayBox: LinearLayout
    private lateinit var banner: TextView
    private lateinit var chipRow: LinearLayout
    private lateinit var typeRow: LinearLayout
    private lateinit var ddayRow: LinearLayout
    private lateinit var filterBox: LinearLayout
    private lateinit var filterBtn: TextView
    private var filterOpen = false
    private var filterAnim: android.animation.ValueAnimator? = null
    private lateinit var ddayScroll: android.widget.HorizontalScrollView
    private var previewMode = false
    private lateinit var panel: LinearLayout
    private var panelOpen = false
    private var panelAnim: android.animation.ValueAnimator? = null
    private var pendingUpdate: Updater.Info? = null

    private var ym: YearMonth = YearMonth.now()
    private var sel: LocalDate = LocalDate.now()
    private var events: List<Ev> = emptyList()
    private var seq = 0

    private val handler = Handler(Looper.getMainLooper())
    private val poll = object : Runnable {
        override fun run() {
            load()
            handler.postDelayed(this, 45_000L)
        }
    }

    /** 링크로 열렸을 때의 날짜. ddcal://day/2026-12-28 또는 https://…/cal.html?d=2026-12-28 (날짜만 읽는다) */
    private fun linkDate(i: Intent): String? {
        if (i.action != Intent.ACTION_VIEW) return null
        val u = i.data ?: return null
        return if (u.scheme == "ddcal") u.pathSegments.firstOrNull() else if (u.isHierarchical) u.getQueryParameter("d") else null
    }

    private fun applyIntent(i: Intent?) {
        if (i == null) return
        val ds = i.getStringExtra("date") ?: linkDate(i) ?: return
        val d = try { LocalDate.parse(ds) } catch (e: Exception) { return }
        sel = d
        ym = YearMonth.from(d)
        setPanel(true, false)
        showCached()
        i.removeExtra("date")
        i.data = null
        if (i.getBooleanExtra("add", false)) {
            i.removeExtra("add")
            handler.post { showEditor(this, null, sel) { load() } }
        }
    }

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
        buildUi()
        showCached()
        applyIntent(intent)
        SyncJobService.schedule(this)
        if (!intent.getBooleanExtra("preview", false) && (Store.token(this).isEmpty() || Store.db(this).isEmpty())) showSettings(this) { load() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntent(intent)
    }

    private var styleSig = ""
    private fun sig() = listOf(Store.theme(this), Store.chipStyle(this), Store.typeStyle(this, "personal"), Store.typeStyle(this, "work"), Store.labelPalette(this), Store.accentPick(this)).joinToString("|")

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (code == 77) {
            Weather.saveLocation(this)
            val app = applicationContext
            Thread { Weather.refreshIfStale(app, true); WidgetUpdater.render(app) }.start()
        }
    }

    override fun onResume() {
        super.onResume()
        Weather.saveLocation(this)
        if (!Store.locAsked(this) && checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Store.setLocAsked(this)
            val d = dialogBuilder(this).setCustomTitle(titleView(this, "🌤 커버 위젯에 날씨 표시"))
                .setMessage("커버 업무 위젯에 기온과 강수확률을 보여 주려고 대략적인 위치(동네 수준)를 한 번 읽어요.\n허용하지 않으면 고양시 기준 날씨가 나와요.")
                .setPositiveButton("허용") { _, _ -> requestPermissions(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION), 77) }
                .setNegativeButton("나중에", null).create()
            d.show(); styleDialog(this, d)
        }
        if (Store.workMode(this)) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (styleSig.isNotEmpty() && styleSig != sig()) { styleSig = sig(); recreate(); return }
        styleSig = sig()
        Repo.refreshKinds(this) { buildChips() }
        handler.removeCallbacks(poll)
        if (intent.getBooleanExtra("preview", false)) return
        poll.run()
        checkUpdate()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(poll)
    }

    private fun iconBtn(res: Int, pad: Int = 10, onClick: () -> Unit): ImageView =
        ImageView(this).apply {
            setImageResource(res)
            setColorFilter(C.TEXT)
            setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
            setOnClickListener { onClick() }
        }

    private fun pill(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(C.TEXT)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(7), dp(14), dp(7))
            background = rounded(this@MainActivity, (C.ACCENT and 0x00ffffff) or 0x2a000000, 16)
            setTextColor(C.ACCENT)
            paint.isFakeBoldText = true
            setOnClickListener { onClick() }
        }

    private fun buildUi() {
        wide = resources.configuration.screenWidthDp >= 600   // 가로 화면·태블릿: 달력 | 일정 두 칸
        val root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(30), dp(10), dp(8))
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, 0, dp(6))
        }
        val titleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tvYear = TextView(this).apply {
            textSize = 13f
            setTextColor(C.SUB)
        }
        tvMonth = TextView(this).apply {
            textSize = 30f
            setTextColor(C.TEXT)
            paint.isFakeBoldText = true
        }
        titleBox.addView(tvYear)
        titleBox.addView(tvMonth)
        titleBox.setOnClickListener {
            showMonthPicker(this, ym) { pick ->
                if (pick != ym) {
                    val dir = if (pick.isAfter(ym)) 1 else -1
                    animateMonth(dir) { ym = pick; sel = if (pick == YearMonth.now()) LocalDate.now() else pick.atDay(1) }
                }
            }
        }
        bar.addView(titleBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(pill("오늘") {
            val dir = if (YearMonth.now().isAfter(ym)) 1 else -1
            if (YearMonth.now() == ym) {
                sel = LocalDate.now()
                if (panelOpen) { render(); fadeDay() }
            } else animateMonth(dir) {
                ym = YearMonth.now()
                sel = LocalDate.now()
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = dp(4)
        })
        bar.addView(iconBtn(R.drawable.ic_search) { startActivity(Intent(this, SearchActivity::class.java)) })
        // 이전/다음 달은 한 덩어리의 알약으로 묶어 위계를 준다
        val navPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(this@MainActivity, C.CARD, 22)
            setPadding(dp(2), 0, dp(2), 0)
        }
        navPill.addView(iconBtn(R.drawable.ic_chevron_left, 7) { moveMonth(-1) })
        navPill.addView(iconBtn(R.drawable.ic_chevron_right, 7) { moveMonth(1) })
        bar.addView(navPill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(4); rightMargin = dp(2) })
        bar.addView(iconBtn(R.drawable.ic_more) { openMenu() })
        col.addView(bar)

        banner = TextView(this).apply {
            textSize = 13f
            setTextColor(C.BG)
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(this@MainActivity, C.ACCENT, 14)
        }
        col.addView(banner, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })

        // 동기화 표시: 불러오는 동안 가는 진행 막대, 실패/미설정이면 눈에 띄는 안내 카드
        syncBar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            indeterminateTintList = android.content.res.ColorStateList.valueOf(C.ACCENT)
            visibility = View.INVISIBLE
        }
        col.addView(syncBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)).apply { bottomMargin = dp(4) })
        errBanner = TextView(this).apply {
            textSize = 13f
            setTextColor(C.TEXT)
            visibility = View.GONE
            setPadding(dp(14), dp(11), dp(14), dp(11))
            background = rounded(this@MainActivity, (C.RED and 0x00ffffff) or 0x2e000000, 14)
            setOnClickListener { errAction() }
        }
        col.addView(errBanner, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })

        // 위쪽은 한 줄로: [필터] + 가장 가까운 D-day 1~2개. 필터를 누르면 업무/개인·그룹 줄이 펼쳐진다
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(6))
        }
        filterBtn = TextView(this).apply {
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(13), dp(6), dp(13), dp(6))
            setOnClickListener { filterOpen = !filterOpen; applyFilterOpen(true); buildChips() }
        }
        topRow.addView(filterBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) })
        ddayRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        ddayScroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(ddayRow)
        }
        topRow.addView(ddayScroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(topRow)

        filterBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        typeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), 0, dp(4), dp(6))
        }
        filterBox.addView(typeRow)
        chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), 0, dp(4), 0)
        }
        filterBox.addView(android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipRow)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })
        col.addView(filterBox)

        monthView = MonthView(this)
        monthView.onVSwipe = { down ->
            if (!wide) {
                if (down && panelOpen) { setPanel(false); render() }
                else if (!down && !panelOpen) { setPanel(true); render() }
            }
        }
        monthView.onSelect = { d ->
            if (!wide && panelOpen && d == sel) {
                setPanel(false)               // 같은 날을 다시 누르면 접기
                render()
            } else {
                val was = panelOpen
                sel = d
                setPanel(true)
                if (YearMonth.from(d) != ym) {
                    ym = YearMonth.from(d)
                    showCached()
                    load()
                } else {
                    render()
                    if (was) fadeDay()
                }
            }
        }
        monthView.onSwipe = { dir -> moveMonth(dir) }
        monthView.onLongDay = { d ->
            sel = d
            if (YearMonth.from(d) != ym) { ym = YearMonth.from(d); showCached(); load() }
            showEditor(this, null, d) { load() }
        }
        monthView.onMove = { ev, from, to ->
            moveOrCopy(this, ev, java.time.temporal.ChronoUnit.DAYS.between(from, to), false) { load() }
        }
        val body: LinearLayout = if (wide) LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL } else col
        val left: LinearLayout = if (wide) LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } else col
        left.addView(monthView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, if (wide) 1f else 3f))

        tvStatus = TextView(this).apply {
            textSize = 12f
            setTextColor(C.SUB)
            setPadding(dp(6), dp(4), dp(6), 0)
        }
        left.addView(tvStatus)

        // 하단 일정 패널: 평소엔 접혀 있고(달력만 크게), 날짜를 누르면 부드럽게 펼쳐진다
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(C.CARD); val r = dp(24).toFloat(); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            setPadding(dp(10), 0, dp(10), 0)
            elevation = dp(6).toFloat()
        }
        tvDay = TextView(this).apply {
            textSize = 15f
            setTextColor(C.TEXT)
            paint.isFakeBoldText = true
            setPadding(dp(8), dp(12), dp(6), dp(6))
        }
        // 손잡이: 아래로 쓸어내리면 일정 패널이 접히고 달력이 커진다
        panel.addView(View(this).apply {
            background = rounded(this@MainActivity, C.LINE, 3)
        }, LinearLayout.LayoutParams(dp(36), dp(4)).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL; topMargin = dp(6) })
        panel.addView(tvDay)
        dayBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(dayBox) }
        var downY = 0f; var fired = false
        val collapser = View.OnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { downY = e.rawY; fired = false }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val atTop = v !is ScrollView || v.scrollY == 0
                    if (!wide && !fired && atTop && e.rawY - downY > dp(56)) { fired = true; setPanel(false); render() }
                }
            }
            false
        }
        scroll.setOnTouchListener(collapser)
        tvDay.setOnTouchListener(collapser)
        panel.setOnTouchListener(collapser)
        panel.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (wide) {
            body.addView(panel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0f).apply { leftMargin = dp(10) })
            body.addView(left, 0, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 3f))
            col.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            panel.background = rounded(this, C.CARD, 24)
            setPanel(true, false)
        } else {
            col.addView(panel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0f))
        }

        root.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val fab = ImageView(this).apply {
            setImageResource(R.drawable.ic_add)
            setColorFilter(C.BG)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(this@MainActivity, C.ACCENT, 28)
            elevation = dp(8).toFloat()
            setOnClickListener { showEditor(this@MainActivity, null, sel) { load() } }
        }
        val flp = FrameLayout.LayoutParams(dp(56), dp(56)).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            rightMargin = dp(20)
            bottomMargin = dp(24)
        }
        root.addView(fab, flp)
        setContentView(root)
    }

    private fun styleChanged() {
        Themes.apply(this)
        WidgetUpdater.render(applicationContext)
        recreate()
    }

    fun openMenu() {
        val items = listOf("🎨  꾸미기 (테마 · 라벨 · 색)", "🔗  노션 연동 설정", if (Store.lunarOn(this)) "🌙  음력 표시 끄기" else "🌙  음력 표시 켜기", if (Store.hideDone(this)) "✅  완료한 일정 보이기" else "✅  완료한 일정 숨기기", "📥  지난 미완료 일정 오늘로 옮기기", "📅  주간 보기", "🔠  글자 크기")
        showSheetMenu(this, "설정", items) { which ->
            when (which) {
                0 -> startActivity(Intent(this, StyleActivity::class.java))
                1 -> showSettings(this) { load() }
                2 -> { Store.setLunarOn(this, !Store.lunarOn(this)); render(); WidgetUpdater.render(applicationContext) }
                3 -> { Store.setHideDone(this, !Store.hideDone(this)); render(); WidgetUpdater.render(applicationContext) }
                4 -> showOverdue(this) { load() }
                5 -> startActivity(Intent(this, WeekActivity::class.java).putExtra("date", sel.toString()))
                else -> {
                    val names = listOf("작게", "보통", "크게", "아주 크게")
                    val vals = floatArrayOf(0.9f, 1f, 1.15f, 1.3f)
                    val cur = vals.indexOfFirst { it == Store.fontScale(this) }.let { if (it < 0) 1 else it }
                    showSheetMenu(this, "글자 크기", names, cur) { i -> Store.setFontScale(this, vals[i]); recreate() }
                }
            }
        }
    }

    fun showUpdateBanner(text: String) {
        banner.text = text
        banner.visibility = View.VISIBLE
    }

    private fun checkUpdate() {
        Updater.check(this) { info ->
            pendingUpdate = info
            showUpdateBanner("새 버전이 있어요 · 눌러서 업데이트")
            banner.setOnClickListener {
                Updater.install(this, info) { msg -> banner.text = msg }
            }
        }
    }

    private fun moveMonth(dir: Int) {
        animateMonth(dir) {
            ym = ym.plusMonths(dir.toLong())
            sel = if (ym == YearMonth.now()) LocalDate.now() else ym.atDay(1)
        }
    }

    /** 달이 바뀔 때: 지금 달력이 살짝 밀리며 사라지고, 새 달력이 반대쪽에서 부드럽게 들어온다 */
    private fun animateMonth(dir: Int, change: () -> Unit) {
        val w = monthView.width * 0.16f
        if (panelOpen) setPanel(false)
        monthView.animate().cancel()
        monthView.animate().translationX(-dir * w).alpha(0f).setDuration(110)
            .setInterpolator(android.view.animation.AccelerateInterpolator(1.2f))
            .withEndAction {
                change()
                showCached()
                load()
                monthView.translationX = dir * w
                monthView.animate().translationX(0f).alpha(1f).setDuration(200)
                    .setInterpolator(android.view.animation.DecelerateInterpolator(1.8f)).start()
            }.start()
    }

    /** 하단 일정 패널을 펼치거나 접는다 (달력과 높이를 나눠 갖는 비율을 애니메이션) */
    private fun setPanel(open: Boolean, animate: Boolean = true) {
        panelOpen = open
        panelAnim?.cancel()
        val to = if (open) 2f else 0f
        var lp = panel.layoutParams as LinearLayout.LayoutParams
        if (open) panel.visibility = View.VISIBLE
        if (!animate) {
            lp.weight = to
            panel.layoutParams = lp
            if (!open) panel.visibility = View.GONE
            return
        }
        panelAnim = android.animation.ValueAnimator.ofFloat(lp.weight, to).apply {
            duration = 280
            interpolator = android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)
            addUpdateListener {
                lp = panel.layoutParams as LinearLayout.LayoutParams
                lp.weight = it.animatedValue as Float
                panel.layoutParams = lp
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    if (!panelOpen) panel.visibility = View.GONE
                }
            })
            start()
        }
    }

    /** 다른 날을 눌렀을 때 일정 목록이 번쩍 바뀌지 않고 스르륵 나타나게 */
    private fun fadeDay() {
        panel.animate().cancel()
        panel.alpha = 0.25f
        panel.animate().alpha(1f).setDuration(180).start()
    }

    override fun onBackPressed() {
        if (panelOpen) { setPanel(false); render() } else super.onBackPressed()
    }

    private fun showCached() {
        events = Store.loadCache(this, ym)
        render()
    }

    private fun shown(): List<Ev> = filterEvents(this, events, Store.appType(this), Store.appFilter(this))

    private fun buildChips() {
        typeRow.removeAllViews()
        chipRow.removeAllViews()
        val t = Store.appType(this)
        var f = Store.appFilter(this)
        val active = f.isNotEmpty() || t.isNotEmpty()
        filterBtn.text = when {
            f.isNotEmpty() -> "필터 · $f"
            t.isNotEmpty() -> "필터 · " + Notion.typeName(t)
            else -> if (filterOpen) "필터 ▴" else "필터 ▾"
        }
        filterBtn.setTextColor(if (active) C.BG else C.TEXT)
        filterBtn.background = rounded(this, if (active) C.ACCENT else C.CARD, 16)
        fun pillView(label: String, on: Boolean, color: Int, onTextColor: Int, click: () -> Unit, long: (() -> Unit)? = null): TextView =
            TextView(this).apply {
                text = label
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(dp(13), dp(6), dp(13), dp(6))
                if (on) {
                    setTextColor(onTextColor)
                    background = rounded(this@MainActivity, color, 16)
                    paint.isFakeBoldText = true
                } else {
                    setTextColor(C.TEXT)
                    background = rounded(this@MainActivity, C.CARD, 16)
                }
                setOnClickListener { click() }
                if (long != null) setOnLongClickListener { long(); true }
            }
        val lp = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) } }
        for ((key, label) in listOf("" to "전체", "work" to "업무", "personal" to "개인")) {
            typeRow.addView(pillView(label, t == key, C.TEXT, C.BG, {
                Store.setAppType(this, key)
                Store.setAppFilter(this, "")
                buildChips(); render()
            }), lp())
        }
        val names = LinkedHashSet<String>()
        Store.kinds(this).forEach { if (it.isNotEmpty()) names.add(it) }
        events.forEach { if (it.kind.isNotEmpty()) names.add(it.kind) }
        if (f.isNotEmpty() && f !in names) names.add(f)
        val vis = names.filter { t.isEmpty() || Store.groupType(this, it) == t }
        for (n in vis) {
            chipRow.addView(pillView(n, f == n, kindColor(n), C.CHIP_TEXT, {
                Store.setAppFilter(this, if (f == n) "" else n)
                buildChips(); render()
            }, {
                showGroupTypeDialog(this, n) { Store.setAppFilter(this, ""); buildChips(); render() }
            }), lp())
        }
        (chipRow.parent as? View)?.visibility = if (vis.isEmpty()) View.GONE else View.VISIBLE
    }

    /** 화면 위쪽 D-day 띠: 가까운 순으로 "D-3 제목" 카드 */
    private fun buildDdays(list: List<Ev> = Store.ddays(this)) {
        ddayRow.removeAllViews()
        val today = LocalDate.now()
        val up = list.filter { !it.done && !it.startDay.isBefore(today) }.sortedBy { it.startDay }.take(2)
        ddayScroll.visibility = if (up.isEmpty()) View.GONE else View.VISIBLE
        for (e in up) {
            val c = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(this@MainActivity, C.CARD, 14)
                setPadding(dp(10), dp(5), dp(12), dp(5))
                setOnClickListener {
                    sel = e.startDay; ym = YearMonth.from(sel); setPanel(true); showCached(); load()
                }
            }
            c.addView(TextView(this).apply {
                text = ddayLabel(e.startDay, today); textSize = 13f; paint.isFakeBoldText = true
                setTextColor(if (e.startDay == today) C.RED else C.ACCENT)
            })
            c.addView(TextView(this).apply {
                text = stripPrefix(e.title); textSize = 12f; setTextColor(C.TEXT); maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(6), 0, 0, 0)
            })
            ddayRow.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        }
    }

    /** 필터 줄(업무/개인 + 그룹)을 부드럽게 펼치거나 접는다 */
    private fun applyFilterOpen(animate: Boolean) {
        filterAnim?.cancel()
        val lp = filterBox.layoutParams
        if (!animate) {
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            filterBox.layoutParams = lp
            filterBox.visibility = if (filterOpen) View.VISIBLE else View.GONE
            return
        }
        val from: Int
        val to: Int
        if (filterOpen) {
            filterBox.visibility = View.VISIBLE
            val wpx = ((filterBox.parent as? View)?.width ?: 0).let { if (it > 0) it else resources.displayMetrics.widthPixels }
            filterBox.measure(View.MeasureSpec.makeMeasureSpec(wpx, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            from = if (filterBox.height > 0) filterBox.height else 0
            to = filterBox.measuredHeight
        } else {
            from = filterBox.height
            to = 0
        }
        filterAnim = android.animation.ValueAnimator.ofInt(from, to).apply {
            duration = 220
            interpolator = android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)
            addUpdateListener { lp.height = it.animatedValue as Int; filterBox.layoutParams = lp }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    if (filterOpen) { lp.height = ViewGroup.LayoutParams.WRAP_CONTENT; filterBox.layoutParams = lp }
                    else filterBox.visibility = View.GONE
                }
            })
            start()
        }
    }

    /** 미리보기 전용 */
    fun previewFilter(open: Boolean) { filterOpen = open; applyFilterOpen(false); buildChips() }

    /** 미리보기 전용 */
    fun previewDdays(l: List<Ev>) = buildDdays(l)

    private fun render() {
        tvYear.text = "${ym.year}"
        tvMonth.text = "${ym.monthValue}월"
        val list = shown()
        monthView.set(ym, if (panelOpen) sel else LocalDate.of(1970, 1, 1), list)
        val hol = Holidays.name(sel)
        tvDay.text = sel.format(DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN)) + (if (hol != null) "  ·  $hol" else "")
        tvDay.setTextColor(if (hol != null) C.RED else C.TEXT)
        if (panelOpen) buildDayRows(this, dayBox, sel, list, { load() })
        buildChips()
        if (!previewMode) buildDdays()
    }

    /** 미리보기 전용: 샘플 일정과 필터를 직접 넣는다 */
    fun previewSet(ym: YearMonth, sel: LocalDate, list: List<Ev>, open: Boolean = true) {
        previewMode = true
        setPanel(open, false)
        filterOpen = Store.appType(this).isNotEmpty() || Store.appFilter(this).isNotEmpty()
        applyFilterOpen(false)
        this.ym = ym
        this.sel = sel
        events = list
        render()
    }

    private fun showErr(msg: String, action: () -> Unit) {
        errAction = action
        errBanner.text = msg
        errBanner.visibility = View.VISIBLE
    }

    fun previewError(msg: String) { showErr(msg) {}; syncBar.visibility = View.VISIBLE }

    private fun load() {
        if (Store.token(this).isEmpty() || Store.db(this).isEmpty()) {
            syncBar.visibility = View.INVISIBLE
            showErr("처음이시네요 👋  노션 토큰과 일정 DB 주소를 입력해야 일정이 보여요.\n눌러서 연결하기") { showSettings(this) { load() } }
            return
        }
        val my = ++seq
        tvStatus.setTextColor(C.SUB)
        tvStatus.text = ""
        syncBar.visibility = View.VISIBLE
        val target = ym
        Repo.loadAsync(this, target, { list ->
            if (my == seq && !isFinishing) {
                events = list
                syncBar.visibility = View.INVISIBLE
                errBanner.visibility = View.GONE
                val de = Store.ddayErr(this)
                tvStatus.text = if (de.isEmpty()) "" else "D-day 불러오기 실패: $de"
                render()
                WidgetUpdater.render(applicationContext)
                if (list.isNotEmpty()) showDragHintOnce(this)
            }
        }, { msg ->
            if (my == seq && !isFinishing) {
                syncBar.visibility = View.INVISIBLE
                showErr("동기화에 실패했어요 · $msg\n눌러서 다시 시도 (저장된 일정을 대신 보여드려요)") { load() }
            }
        })
    }
}
