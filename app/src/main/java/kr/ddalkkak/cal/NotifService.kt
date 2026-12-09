package kr.ddalkkak.cal

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.io.File

/**
 * 업무모드 동안만 쓰는 알림 아이콘 수집기. 내용(글자)은 읽지도 저장하지도 않고, 알림을 띄운 앱의 작은 아이콘만 모은다.
 * 업무모드가 꺼지면 모은 것을 지우고 연결을 끊는다.
 */
class NotifService : NotificationListenerService() {
    private val h = Handler(Looper.getMainLooper())

    override fun onListenerConnected() { inst = this; if (!Store.workMode(this)) { NotifStore.clear(this); requestUnbind() } else refresh() }
    override fun onListenerDisconnected() { if (inst === this) inst = null }
    override fun onNotificationPosted(sbn: StatusBarNotification?) = refreshLater()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refreshLater()

    private fun refreshLater() { h.removeCallbacksAndMessages(null); h.postDelayed({ refresh() }, 500) }

    private fun refresh() {
        if (!Store.workMode(this)) { NotifStore.clear(this); WidgetUpdater.render(this); return }
        try {
            val seen = LinkedHashMap<String, Boolean>()
            val list = (activeNotifications ?: emptyArray()).filter {
                it.packageName != packageName && NotifStore.isAllowed(this, it.packageName) && !it.isOngoing && it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0
            }.sortedByDescending { it.postTime }
            for (s in list) if (!seen.containsKey(s.packageName)) {
                seen[s.packageName] = true
                saveIcon(s)
            }
            NotifStore.setPkgs(this, seen.keys.toList())
        } catch (e: Exception) { }
        WidgetUpdater.render(this)
    }

    private fun saveIcon(s: StatusBarNotification) {
        try {
            val f = NotifStore.file(this, s.packageName)
            if (f.exists()) return
            val ic = s.notification.smallIcon ?: return
            val d = (try { ic.loadDrawable(this) } catch (e: Exception) { null })
                ?: (try { ic.loadDrawable(createPackageContext(s.packageName, 0)) } catch (e: Exception) { null }) ?: return
            val bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 48, 48); d.draw(Canvas(bmp))
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (e: Exception) { }
    }

    companion object {
        var inst: NotifService? = null
        fun rebind(ctx: Context) { try { requestRebind(ComponentName(ctx, NotifService::class.java)) } catch (e: Exception) { } }
        fun unbind(ctx: Context) { NotifStore.clear(ctx); try { inst?.requestUnbind() } catch (e: Exception) { } }
    }
}

/** 알림 아이콘 보관: 앱 목록(최신 순)과 작은 아이콘 그림 파일 */
object NotifStore {
    /** 기본으로 보여 줄 메신저들 (카카오톡, 삼성 메시지, 구글 메시지) — 처음엔 이것만, 이후엔 직접 고른 앱만 */
    val DEFAULT = setOf("com.kakao.talk", "com.samsung.android.messaging", "com.google.android.apps.messaging")
    fun allow(c: Context): Set<String> {
        val v = c.getSharedPreferences("cal", Context.MODE_PRIVATE).getString("ni_allow", null) ?: return DEFAULT
        return v.split(",").filter { it.isNotEmpty() }.toSet()
    }
    fun setAllow(c: Context, s: Set<String>) { c.getSharedPreferences("cal", Context.MODE_PRIVATE).edit().putString("ni_allow", s.joinToString(",")).putString("ni_pkgs", "").apply() }
    fun isAllowed(c: Context, pkg: String) = pkg in allow(c)
    private fun dir(c: Context) = File(c.filesDir, "ni").also { it.mkdirs() }
    fun file(c: Context, pkg: String) = File(dir(c), pkg.replace(Regex("[^A-Za-z0-9._]"), "_") + ".png")
    fun pkgs(c: Context): List<String> = c.getSharedPreferences("cal", Context.MODE_PRIVATE).getString("ni_pkgs", "")!!.split(",").filter { it.isNotEmpty() }
    fun setPkgs(c: Context, l: List<String>) { c.getSharedPreferences("cal", Context.MODE_PRIVATE).edit().putString("ni_pkgs", l.joinToString(",")).apply() }
    fun clear(c: Context) { setPkgs(c, emptyList()); dir(c).listFiles()?.forEach { it.delete() } }
    var testAllowed = false // 미리보기 전용
    fun allowed(c: Context): Boolean = testAllowed || (android.provider.Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners") ?: "").contains(c.packageName)
    fun bitmaps(c: Context, max: Int): Pair<List<Bitmap>, Int> {
        val all = pkgs(c)
        val out = all.take(max).mapNotNull { try { android.graphics.BitmapFactory.decodeFile(file(c, it).path) } catch (e: Exception) { null } }
        return out to (all.size - out.size).coerceAtLeast(0)
    }
}
