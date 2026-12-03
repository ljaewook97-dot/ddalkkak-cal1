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
        root.addView(android.widget.Button(this).apply {
            text = "완료"
            setOnClickListener { finish() }
        })
        setContentView(root)
    }
}
