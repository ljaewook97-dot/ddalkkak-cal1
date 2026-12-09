package kr.ddalkkak.cal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 업무 모드: 켜 두면 퇴근 시각(야근이면 21시)까지 화면이 꺼지지 않게 붙들어 둔다.
 * 시간이 지나면 저절로 꺼진다. 알림의 "끄기" 또는 위젯의 업무모드를 눌러도 꺼진다.
 */
class WorkModeService : Service() {
    private var wl: PowerManager.WakeLock? = null
    private val h = Handler(Looper.getMainLooper())
    private var overlay: android.view.View? = null
    private var lastBatt = ""
    private val battRx = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            // 잔량·충전 상태가 바뀔 때만 위젯 갱신 (실행 중인 동안 즉시 반응)
            val key = "${i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)}/${i.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0)}/${i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, 0)}"
            if (key != lastBatt) { lastBatt = key; CoverWorkWidget.render(c) }
        }
    }
    private var battOn = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ms = endMillis(this) - System.currentTimeMillis()
        if (ms <= 0) { Store.setWorkMode(this, false); WidgetUpdater.render(this); stopSelf(); return START_NOT_STICKY }
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("work_mode", "업무 모드", NotificationManager.IMPORTANCE_LOW))
        val off = PendingIntent.getBroadcast(this, 917, Intent(this, CoverWorkWidget::class.java).setAction(CoverWorkWidget.ACT_MODE_OFF), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 918, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val endAt = java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(endMillis(this)).atZone(ZoneId.systemDefault()))
        val n = Notification.Builder(this, "work_mode")
            .setSmallIcon(R.drawable.ic_fg)
            .setContentTitle("업무 모드 켜짐")
            .setContentText("$endAt 까지 화면이 꺼지지 않아요")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "끄기", off).build())
            .setOngoing(true).build()
        startForeground(NOTI_ID, n)
        try {
            wl?.let { if (it.isHeld) it.release() }
            @Suppress("DEPRECATION")
            wl = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK, "ddalkkak:workmode").also { it.acquire(ms) }
        } catch (e: Exception) { }
        addOverlay()
        if (!battOn) { try { registerReceiver(battRx, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)); battOn = true } catch (e: Exception) { } }
        h.removeCallbacksAndMessages(null)
        h.postDelayed({ stop(this) ; WidgetUpdater.render(this) }, ms)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        removeOverlay()
        if (battOn) { try { unregisterReceiver(battRx) } catch (e: Exception) { }; battOn = false }
        try { wl?.let { if (it.isHeld) it.release() } } catch (e: Exception) { }
        super.onDestroy()
    }

    /** 보이지 않는 1픽셀 창에 '화면 켜 두기'를 붙인다 (이 창이 떠 있는 동안 화면이 꺼지지 않는다) */
    private fun addOverlay() {
        try {
            if (overlay != null || !android.provider.Settings.canDrawOverlays(this)) return
            val v = android.view.View(this)
            val lp = android.view.WindowManager.LayoutParams(1, 1,
                android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                android.graphics.PixelFormat.TRANSLUCENT)
            lp.gravity = android.view.Gravity.TOP or android.view.Gravity.START
            (getSystemService(WINDOW_SERVICE) as android.view.WindowManager).addView(v, lp)
            overlay = v
        } catch (e: Exception) { }
    }

    private fun removeOverlay() {
        try { overlay?.let { (getSystemService(WINDOW_SERVICE) as android.view.WindowManager).removeView(it) } } catch (e: Exception) { }
        overlay = null
    }

    companion object {
        private const val NOTI_ID = 4107

        /** 오늘 끄는 시각: 야근이면 21:00, 아니면 그날의 퇴근 시각 */
        fun endMillis(ctx: Context): Long {
            val today = java.time.LocalDate.now()
            val end = if (Store.overtimeDate(ctx) == today.toString()) java.time.LocalTime.of(21, 0) else LeaveWidget.endOf(today)
            return today.atTime(end).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }

        fun start(ctx: Context) {
            Store.setWorkMode(ctx, true)
            NotifService.rebind(ctx)
            try { ctx.startForegroundService(Intent(ctx, WorkModeService::class.java)) } catch (e: Exception) { Store.setWorkMode(ctx, false) }
            WidgetUpdater.render(ctx)
        }

        fun stop(ctx: Context) {
            Store.setWorkMode(ctx, false)
            NotifService.unbind(ctx)
            ctx.stopService(Intent(ctx, WorkModeService::class.java))
        }

        /** 끌 시각이 지났는데 켜진 채라면 끈다 */
        fun checkExpired(ctx: Context) {
            if (Store.workMode(ctx) && endMillis(ctx) <= System.currentTimeMillis()) stop(ctx)
        }
    }
}
