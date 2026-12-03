package kr.ddalkkak.cal

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.YearMonth

/** 꾸미기: 위쪽 미리보기를 보면서 테마 · 라벨 스타일 · 라벨 색 · 포인트 색을 한 화면에서 고른다 */
class StyleActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) {
        val fs = Store.fontScale(base)
        if (fs == 1f) { super.attachBaseContext(base); return }
        val cfg = android.content.res.Configuration(base.resources.configuration)
        cfg.fontScale = base.resources.configuration.fontScale * fs
        super.attachBaseContext(base.createConfigurationContext(cfg))
    }

    private var dirty = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build()
    }

    private fun sample(): List<Ev> {
        val t = LocalDate.now()
        fun e(id: String, title: String, plus: Long, k: String, time: String = "", type: String = "work") =
            Ev(id, title, if (time.isEmpty()) t.plusDays(plus).toString() else "${t.plusDays(plus)}T$time:00+09:00", "", false, k, type, false)
        val kinds = Store.kinds(this).ifEmpty { listOf("프로젝트 A", "프로젝트 B", "업무", "개인") }
        fun k(i: Int) = kinds[i % kinds.size]
        return listOf(
            e("s1", "도면 수정", 0, k(0), "10:00"), e("s2", "결재 요청 및 검토", 0, k(1)),
            e("s3", "참여기관 협의", 1, k(2), "14:00"), e("s4", "저녁 약속", 2, k(3), "", "personal"),
            e("s5", "현장 답사", 4, k(0)), e("s6", "러닝 5km", 4, k(1), "", "personal"), e("s7", "준공 협의", 7, k(2))
        )
    }

    private fun title(text: String) = TextView(this).apply {
        this.text = text; textSize = 15f; setTextColor(C.TEXT); paint.isFakeBoldText = true
        setPadding(dp(4), dp(20), 0, dp(8))
    }

    private fun chip(label: String, colors: List<Int>, on: Boolean, bg: Int? = null, fg: Int? = null, click: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(9), dp(14), dp(9))
            background = GradientDrawable().apply {
                setColor(bg ?: C.SEL); cornerRadius = dp(18).toFloat()
                if (on) setStroke(dp(2), C.ACCENT)
            }
            setOnClickListener { click() }
        }
        for (c in colors) {
            row.addView(View(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c) }
            }, LinearLayout.LayoutParams(dp(11), dp(11)).apply { rightMargin = dp(3) })
        }
        if (colors.isNotEmpty()) row.addView(View(this), LinearLayout.LayoutParams(dp(5), 1))
        row.addView(TextView(this).apply {
            text = label; textSize = 13.5f; setTextColor(fg ?: C.TEXT)
            if (on) paint.isFakeBoldText = true
        })
        return row
    }

    private fun scrollRow(chips: List<View>): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(2), dp(2), dp(2), dp(2)) }
        for (c in chips) box.addView(c, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) })
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(box) }
    }

    private fun pick(change: () -> Unit) {
        change()
        dirty = true
        build()
    }

    private fun build() {
        Themes.apply(this)
        window.statusBarColor = C.BG
        window.navigationBarColor = C.BG
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (C.LIGHT) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.BG)
            setPadding(dp(14), dp(34), dp(14), dp(8))
        }
        // 위쪽 고정: 제목줄 + 미리보기
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bar.addView(TextView(this).apply {
            text = "‹"; textSize = 26f; setTextColor(C.TEXT); gravity = Gravity.CENTER
            background = rounded(this@StyleActivity, C.CARD, 20)
            setPadding(dp(14), 0, dp(14), dp(3))
            setOnClickListener { finish() }
        })
        bar.addView(TextView(this).apply {
            text = "꾸미기"; textSize = 20f; setTextColor(C.TEXT); paint.isFakeBoldText = true
            setPadding(dp(14), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(TextView(this).apply {
            text = "완료"; textSize = 14f; setTextColor(if (C.CHIP_SOLID) C.CHIP_TEXT else C.BG); paint.isFakeBoldText = true
            background = rounded(this@StyleActivity, C.ACCENT, 18)
            setPadding(dp(18), dp(8), dp(18), dp(8))
            setOnClickListener { finish() }
        })
        col.addView(bar)

        val prev = MonthView(this).apply {
            lunarOn = false
            set(YearMonth.now(), LocalDate.now(), sample())
        }
        col.addView(LinearLayout(this).apply {
            background = rounded(this@StyleActivity, C.CARD, 20)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            addView(prev, LinearLayout.LayoutParams(-1, dp(345)))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        // 아래 스크롤: 고르는 곳
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        list.addView(title("테마"))
        val cur = Store.theme(this)
        list.addView(scrollRow(Themes.PICK.map { (key, label) ->
            val th = Themes.ALL.firstOrNull { it.key == key }
            if (th != null) chip(label.substringBefore(" ("), listOf(Color.parseColor(th.accent)), cur == key, Color.parseColor(th.bg), Color.parseColor(th.text)) {
                pick { Store.setTheme(this, key) }
            } else chip("시스템 따라가기", emptyList(), cur == key) { pick { Store.setTheme(this, key) } }
        }))

        list.addView(title("라벨 스타일"))
        list.addView(scrollRow(Themes.CHIP_STYLES.map { (key, label) ->
            chip(label.substringBefore(" ("), emptyList(), Store.chipStyle(this) == key) { pick { Store.setChipStyle(this, key) } }
        }))

        list.addView(title("개인 일정 라벨"))
        list.addView(scrollRow(listOf("theme" to "위와 동일", "soft" to "띠 + 은은한 배경", "solid" to "꽉 찬 색", "minimal" to "띠 + 글자만").map { (key, label) ->
            chip(label, emptyList(), Store.typeStyle(this, "personal") == key) { pick { Store.setTypeStyle(this, "personal", key) } }
        }))
        list.addView(title("업무 일정 라벨"))
        list.addView(scrollRow(listOf("theme" to "위와 동일", "soft" to "띠 + 은은한 배경", "solid" to "꽉 찬 색", "minimal" to "띠 + 글자만").map { (key, label) ->
            chip(label, emptyList(), Store.typeStyle(this, "work") == key) { pick { Store.setTypeStyle(this, "work", key) } }
        }))

        list.addView(title("라벨 색"))
        list.addView(scrollRow(Themes.PALETTES.map { (key, label, pal) ->
            val dots = if (pal.isEmpty()) {
                val th = if (Store.theme(this) == "auto") Themes.ALL[0] else Themes.byKey(Store.theme(this))
                th.palette.take(4).map { Color.parseColor(it) }
            } else pal.take(4).map { Color.parseColor(it) }
            chip(label, dots, Store.labelPalette(this) == key) { pick { Store.setLabelPalette(this, key) } }
        }))

        list.addView(title("포인트 색"))
        list.addView(scrollRow(Themes.ACCENTS.map { (key, label) ->
            val dot = if (key.startsWith("#")) listOf(Color.parseColor(key)) else listOf(Color.parseColor(Themes.byKey(if (Store.theme(this) == "auto") "notion" else Store.theme(this)).accent))
            chip(label, dot, Store.accentPick(this) == key) { pick { Store.setAccentPick(this, key) } }
        }))

        list.addView(TextView(this).apply {
            text = "고른 즉시 위 미리보기에 반영돼요. 홈 화면 위젯은 ‘완료’를 누르면 바뀝니다."
            textSize = 12f; setTextColor(C.SUB); setPadding(dp(4), dp(20), 0, dp(16))
        })
        col.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(col)
    }

    override fun onPause() {
        super.onPause()
        if (dirty) {
            dirty = false
            WidgetUpdater.render(applicationContext)
        }
    }
}
