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
