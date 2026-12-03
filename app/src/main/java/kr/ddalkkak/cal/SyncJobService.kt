package kr.ddalkkak.cal

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

/** 15분마다(안드로이드 최소 주기) 노션에서 일정을 받아 위젯을 갱신한다 */
class SyncJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Thread {
            try {
                if (Store.token(app).isNotEmpty()) {
                    Repo.fetchSync(app, Store.widgetYm(app))
                    Store.setWidgetErr(app, false)
                }
            } catch (e: Exception) {
                Store.setWidgetErr(app, Store.token(app).isNotEmpty())
            }
            WidgetUpdater.render(app)
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val ID = 4201

        fun schedule(ctx: Context) {
            try {
                doSchedule(ctx)
            } catch (e: Exception) {
                // 주기 갱신을 못 걸어도 앱은 정상 동작해야 한다
            }
        }

        private fun doSchedule(ctx: Context) {
            val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (js.getPendingJob(ID) != null) return
            val info = JobInfo.Builder(ID, ComponentName(ctx, SyncJobService::class.java))
                .setPeriodic(15 * 60 * 1000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build()
            js.schedule(info)
        }
    }
}
