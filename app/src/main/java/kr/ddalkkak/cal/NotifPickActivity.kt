package kr.ddalkkak.cal

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle

/** 위젯에 아이콘을 띄울 앱을 고르는 창 (평소엔 없다가 알림이 올 때만 생기는 앱만 고르면 된다) */
class NotifPickActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val pm = packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != packageName }.distinctBy { it.first }
        val cur = NotifStore.allow(this).toMutableSet()
        val list = apps.sortedWith(compareBy({ it.first !in cur }, { it.first !in NotifStore.DEFAULT }, { it.second }))
        val checked = BooleanArray(list.size) { list[it].first in cur }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("위젯에 아이콘을 띄울 앱")
            .setMultiChoiceItems(list.map { it.second }.toTypedArray(), checked) { _, i, on -> if (on) cur.add(list[i].first) else cur.remove(list[i].first) }
            .setPositiveButton("저장") { _, _ ->
                NotifStore.setAllow(this, cur)
                NotifService.rebind(applicationContext)
                WidgetUpdater.render(applicationContext)
            }
            .setNegativeButton("취소", null)
            .setOnDismissListener { finish() }
            .show()
    }
}
