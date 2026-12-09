package kr.ddalkkak.cal

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import java.time.LocalDateTime

/** 커버 위젯 내용을 커버 화면 전체에 꽉 채워 보여 준다. 빈 곳을 누르면 닫힌다 */
class CoverFullActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var box: FrameLayout
    private val tick = object : Runnable { override fun run() { refresh(); h.postDelayed(this, 30_000) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (android.os.Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        box = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        setContentView(box)
        box.addOnLayoutChangeListener { _, l, t, r, bt, ol, ot, or2, ob -> if (r - l != or2 - ol || bt - t != ob - ot) h.post { refresh() } }
    }

    // 아래로 쓸어내리면 닫기 (목록 스크롤과 겹치지 않게 화면 위쪽에서 시작한 경우만)
    private var downX = 0f; private var downY = 0f; private var swipeOk = false
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { downX = ev.rawX; downY = ev.rawY; swipeOk = ev.y < box.height * 0.45f }
            android.view.MotionEvent.ACTION_UP -> {
                val dy = ev.rawY - downY; val dx = ev.rawX - downX
                if (swipeOk && dy > box.height * 0.18f && kotlin.math.abs(dx) < dy * 0.6f) { finish(); overridePendingTransition(0, android.R.anim.fade_out); return true }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    /** 빠른 추가: 제목과 날짜(오늘/내일/모레)만 골라 업무로 노션에 바로 넣는다 */
    private fun quickAdd() {
        val d = resources.displayMetrics.density
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding((18 * d).toInt(), (8 * d).toInt(), (18 * d).toInt(), 0) }
        val et = android.widget.EditText(this).apply { hint = "업무 제목"; setSingleLine(true); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE }
        col.addView(et)
        val days = listOf("오늘" to 0L, "내일" to 1L, "모레" to 2L)
        var pick = 0L
        val rg = android.widget.RadioGroup(this).apply { orientation = android.widget.RadioGroup.HORIZONTAL }
        for ((k, pr) in days.withIndex()) rg.addView(android.widget.RadioButton(this).apply { id = 700 + k; text = pr.first; isChecked = k == 0 })
        rg.setOnCheckedChangeListener { _, id -> pick = days[id - 700].second }
        col.addView(rg)
        val dlg = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("업무 빠른 추가").setView(col)
            .setPositiveButton("추가") { _, _ ->
                val t = et.text.toString().trim()
                if (t.isEmpty()) return@setPositiveButton
                val day = java.time.LocalDate.now().plusDays(pick)
                val app = applicationContext
                Thread {
                    val ok = try { Notion.create(Store.token(app), Store.db(app), t, day.toString(), "", "", "work"); true } catch (e: Exception) { false }
                    if (ok) try { Repo.fetchSync(app, java.time.YearMonth.from(day)) } catch (e: Exception) { }
                    h.post {
                        android.widget.Toast.makeText(app, if (ok) "추가했어요" else "추가 실패 (인터넷 확인)", android.widget.Toast.LENGTH_SHORT).show()
                        WidgetUpdater.render(app); refresh()
                    }
                }.start()
            }
            .setNegativeButton("취소", null).create()
        dlg.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dlg.show()
        et.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        if (Store.workMode(this)) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        h.removeCallbacks(tick); tick.run()
    }
    override fun onPause() { super.onPause(); h.removeCallbacks(tick) }

    private fun refresh() {
        if (box.width <= 0 || box.height <= 0) return
        box.removeAllViews()
        val v = CoverFull.view(this, box, box.width.toFloat() / box.height, onClose = { finish() }, onChange = { h.postDelayed({ refresh() }, 400) })
        box.addView(v, FrameLayout.LayoutParams(-1, -1))
        // 오른쪽 아래 + 버튼
        val d = resources.displayMetrics.density
        val fab = android.widget.TextView(this).apply {
            text = "+"; textSize = 26f; gravity = android.view.Gravity.CENTER; setTextColor(0xFFFFFFFF.toInt())
            background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(C.ACCENT) }
            elevation = 6 * d
            setOnClickListener { quickAdd() }
        }
        box.addView(fab, FrameLayout.LayoutParams((48 * d).toInt(), (48 * d).toInt(), android.view.Gravity.BOTTOM or android.view.Gravity.END).apply { setMargins(0, 0, (16 * d).toInt(), (16 * d).toInt()) })
    }
}

object CoverFull {
    /** 위젯과 같은 내용을 일반 화면으로 만든다 (목록은 스크롤되는 줄로 바꿔 넣는다) */
    fun view(ctx: Context, parent: ViewGroup, aspect: Float, onClose: (() -> Unit)? = null, onChange: (() -> Unit)? = null, now: LocalDateTime = LocalDateTime.now()): View {
        Themes.apply(ctx)
        val rv = CoverWorkWidget.build(ctx, now, 100, false, 0, aspect)
        val v = rv.apply(ctx, parent)
        for ((lid, isDd) in listOf(R.id.ck_list to false, R.id.ck_dlist to true)) {
            val lst = v.findViewById<ListView>(lid) ?: continue
            val hold = lst.parent as ViewGroup
            val idx = hold.indexOfChild(lst); val vis = lst.visibility; hold.removeView(lst)
            val ll = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val items = if (isDd) CoverWorkWidget.ddItems(ctx) else CoverWorkWidget.workItems(ctx).second
            for (k in items.indices) {
                val (day, e) = items[k]
                val row = CoverWorkWidget.halfRow(ctx, items, k, isDd).apply(ctx, ll)
                row.findViewById<View>(R.id.ch_chk)?.setOnClickListener { toggleDone(ctx.applicationContext, e.id, true); onChange?.invoke() }
                row.findViewById<View>(R.id.ch_txt)?.setOnClickListener {
                    ctx.startActivity(Intent(ctx, MainActivity::class.java).setData(Uri.parse("ddcal://day/$day/view")).putExtra("date", day.toString())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                }
                ll.addView(row)
            }
            val sv = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(ll); visibility = vis }
            hold.addView(sv, idx, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        // 전체화면은 자리가 넉넉하니 시계·카운트다운을 크게
        v.findViewById<android.widget.TextView>(R.id.ck_clock)?.textSize = 60f
        v.findViewById<android.widget.TextView>(R.id.ck_timer)?.textSize = 26f
        v.findViewById<android.widget.TextView>(R.id.ck_end)?.textSize = 18f
        // 빈 곳을 누르면 닫기 (위젯에선 전체화면 열기였던 자리)
        v.findViewById<View>(R.id.ck_root)?.setOnClickListener { onClose?.invoke() }
        // 야근 전환·업무모드는 위젯과 같은 동작 후 화면을 다시 그린다
        for (id in intArrayOf(R.id.ck_clock, R.id.ck_end, R.id.ck_timer, R.id.ck_big, R.id.ck_label)) v.findViewById<View>(id)?.setOnClickListener {
            val today = java.time.LocalDate.now().toString()
            Store.setOvertimeDate(ctx, if (Store.overtimeDate(ctx) == today) "" else today)
            WidgetUpdater.render(ctx); onChange?.invoke()
        }
        return v
    }
}
