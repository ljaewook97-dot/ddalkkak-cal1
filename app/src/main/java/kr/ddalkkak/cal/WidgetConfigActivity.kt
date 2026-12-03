package kr.ddalkkak.cal

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/** 위젯 설정: 배경 투명도 조절 (위젯 추가 시, 그리고 위젯의 ⋯ 버튼에서 열린다) */
class WidgetConfigActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        setTheme(if (C.LIGHT) android.R.style.Theme_Material_Light_Dialog else android.R.style.Theme_Material_Dialog)
        super.onCreate(savedInstanceState)
        val id = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // 추가 직후 취소(뒤로가기)해도 위젯이 남도록 항상 OK 로 돌려준다
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(12))
        }
        root.addView(TextView(this).apply {
            text = "위젯 배경 투명도"
            textSize = 18f
            paint.isFakeBoldText = true
        })
        val value = TextView(this).apply {
            textSize = 32f
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(4))
        }
        root.addView(value)
        val bar = SeekBar(this).apply { max = 100 }
        root.addView(bar)
        root.addView(TextView(this).apply {
            text = "0% = 완전 투명 · 100% = 불투명"
            textSize = 12f
            setTextColor(C.SUB)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(10))
        })

        val cur = Store.widgetOpacity(this, id)
        bar.progress = cur
        value.text = "$cur%"
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                value.text = "$p%"
                Store.setWidgetOpacity(applicationContext, id, p)
                WidgetUpdater.render(applicationContext)
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        // ── 표시할 일정: 전체 / 업무 / 개인 + 그룹 ──
        root.addView(TextView(this).apply {
            text = "표시할 일정"
            textSize = 18f
            paint.isFakeBoldText = true
            setPadding(0, dp(8), 0, dp(8))
        })
        val typeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val kindRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(typeRow)
        root.addView(android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(kindRow)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        var wt = Store.widgetType(this, id)
        var wk = Store.widgetKind(this, id)
        lateinit var rebuild: () -> Unit
        fun chip(label: String, on: Boolean, click: () -> Unit) = TextView(this).apply {
            text = label
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(13), dp(6), dp(13), dp(6))
            setTextColor(if (on) C.BG else C.TEXT)
            background = rounded(this@WidgetConfigActivity, if (on) C.ACCENT else C.SEL, 16)
            setOnClickListener {
                click()
                Store.setWidgetFilter(applicationContext, id, wt, wk)
                WidgetUpdater.render(applicationContext)
                rebuild()
            }
        }
        rebuild = {
            typeRow.removeAllViews()
            kindRow.removeAllViews()
            for ((k, l) in listOf("" to "전체", "work" to "업무", "personal" to "개인")) {
                typeRow.addView(chip(l, wt == k && wk.isEmpty()) { wt = k; wk = "" },
                    LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) })
            }
            for (n in Store.kinds(this).filter { wt.isEmpty() || Store.groupType(this, it) == wt }) {
                kindRow.addView(chip(n, wk == n) { wk = if (wk == n) "" else n },
                    LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) })
            }
        }
        rebuild()
        // ── 글자색: 배경이 투명할 때 배경화면에 맞게 ──
        root.addView(TextView(this).apply {
            text = "글자색"; textSize = 18f; paint.isFakeBoldText = true
            setPadding(0, dp(16), 0, dp(4))
        })
        root.addView(TextView(this).apply {
            text = "투명한 위젯이 안 보이면 바꿔 보세요 (밝은 배경화면은 ‘어둡게’)"
            textSize = 12f; setTextColor(C.SUB); setPadding(0, 0, 0, dp(8))
        })
        val txRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun txChips() {
            txRow.removeAllViews()
            val cur2 = Store.widgetText(this, id)
            for ((v, l) in listOf("auto" to "자동", "light" to "밝은 글자", "dark" to "어두운 글자")) {
                txRow.addView(TextView(this).apply {
                    text = l; textSize = 13f; gravity = Gravity.CENTER
                    setPadding(dp(14), dp(6), dp(14), dp(6))
                    setTextColor(if (cur2 == v) C.BG else C.TEXT)
                    background = rounded(this@WidgetConfigActivity, if (cur2 == v) C.ACCENT else C.SEL, 16)
                    setOnClickListener {
                        Store.setWidgetText(applicationContext, id, v)
                        WidgetUpdater.render(applicationContext)
                        txChips()
                    }
                }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) })
            }
        }
        txChips()
        root.addView(txRow)
        // ── 달력 칸의 음력 표시 (작은 위젯에서는 끄는 편이 깔끔하다) ──
        root.addView(TextView(this).apply {
            text = "음력 표시"; textSize = 18f; paint.isFakeBoldText = true
            setPadding(0, dp(16), 0, dp(8))
        })
        val lunarRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun lunarChips() {
            lunarRow.removeAllViews()
            val on = Store.widgetLunar(this, id)
            for ((v, l) in listOf(true to "켜기", false to "끄기")) {
                lunarRow.addView(TextView(this).apply {
                    text = l; textSize = 13f; gravity = Gravity.CENTER
                    setPadding(dp(16), dp(6), dp(16), dp(6))
                    setTextColor(if (on == v) C.BG else C.TEXT)
                    background = rounded(this@WidgetConfigActivity, if (on == v) C.ACCENT else C.SEL, 16)
                    setOnClickListener {
                        Store.setWidgetLunar(applicationContext, id, v)
                        WidgetUpdater.render(applicationContext)
                        lunarChips()
                    }
                }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) })
            }
        }
        lunarChips()
        root.addView(lunarRow)
        root.addView(android.widget.Button(this).apply {
            text = "완료"
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        setContentView(android.widget.ScrollView(this).apply { addView(root) })
    }
}
