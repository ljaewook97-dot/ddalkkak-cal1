package kr.ddalkkak.cal

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** GitHub 릴리스(latest)에서 새 버전을 확인하고 내려받아 설치 창을 띄운다 */
object Updater {
    private const val API = "https://api.github.com/repos/ljaewook97-dot/ddalkkak-cal1/releases/tags/latest"
    private val main = Handler(Looper.getMainLooper())
    private val client = OkHttpClient.Builder().callTimeout(120, TimeUnit.SECONDS).build()
    private var lastCheck = 0L

    class Info(val code: Int, val url: String)

    fun currentCode(ctx: Context): Int = try {
        @Suppress("DEPRECATION")
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionCode
    } catch (e: Exception) {
        Int.MAX_VALUE
    }

    /** 10분에 한 번만 확인. 새 버전이 있으면 onNew 호출(메인 스레드) */
    fun check(ctx: Context, force: Boolean = false, onNew: (Info) -> Unit) {
        val now = System.currentTimeMillis()
        if (!force && now - lastCheck < 10 * 60 * 1000L) return
        lastCheck = now
        val cur = currentCode(ctx)
        Thread {
            try {
                val req = Request.Builder().url(API)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "ddalkkak-cal").build()
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@Thread
                    val o = JSONObject(r.body?.string() ?: return@Thread)
                    val code = Regex("code=(\\d+)").find(o.optString("body", ""))?.groupValues?.get(1)?.toIntOrNull() ?: return@Thread
                    val assets = o.optJSONArray("assets") ?: return@Thread
                    if (assets.length() == 0) return@Thread
                    val url = assets.getJSONObject(0).optString("browser_download_url", "")
                    if (url.isNotEmpty() && code > cur) main.post { onNew(Info(code, url)) }
                }
            } catch (e: Exception) {
                // 네트워크 문제는 조용히 무시
            }
        }.start()
    }

    /** 내려받아 설치 세션을 연다. 처음 한 번은 "이 앱의 설치 허용"이 필요하다 */
    fun install(ctx: Context, info: Info, onStatus: (String) -> Unit) {
        val app = ctx.applicationContext
        if (!app.packageManager.canRequestPackageInstalls()) {
            onStatus("설치 허용 화면에서 '이 출처 허용'을 켠 뒤 다시 눌러주세요")
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        onStatus("내려받는 중…")
        Thread {
            try {
                val file = File(app.cacheDir, "update.apk")
                val req = Request.Builder().url(info.url).header("User-Agent", "ddalkkak-cal").build()
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw RuntimeException("다운로드 실패 (${r.code})")
                    r.body!!.byteStream().use { inp -> file.outputStream().use { inp.copyTo(it) } }
                }
                val pi = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(app.packageName)
                if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                val id = pi.createSession(params)
                pi.openSession(id).use { s ->
                    file.inputStream().use { inp -> s.openWrite("update", 0, file.length()).use { out -> inp.copyTo(out); s.fsync(out) } }
                    val intent = Intent(app, InstallReceiver::class.java).setPackage(app.packageName)
                    val pend = PendingIntent.getBroadcast(app, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                    s.commit(pend.intentSender)
                }
                main.post { onStatus("설치 확인 창을 기다리는 중…") }
            } catch (e: Exception) {
                main.post { onStatus("업데이트 실패: ${e.message}") }
            }
        }.start()
    }
}

/** 설치 진행 결과를 받는다: 사용자 확인이 필요하면 설치 확인 창을 띄운다 */
class InstallReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> android.widget.Toast.makeText(
                ctx, "업데이트 실패: " + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""), android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }
}
