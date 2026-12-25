package io.github.youngjae47.familyschedule

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log

/**
 * 인터넷이 안 돼서 새로 받지 못했을 때, 인터넷이 다시 되면 한 번 더 받는다.
 * (휴대폰이 잠자는 밤에는 위젯의 30분 새로 받기가 자주 실패한다)
 */
class RefreshJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Thread {
            var again = false
            try {
                val store = ScheduleStore(app)
                again = !store.refresh() && store.lastErrorWasNetwork
                ScheduleWidget.renderAll(app)
            } finally {
                if (again) schedule(app, retry = true)
                jobFinished(params, false)
            }
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val JOB_ID = 4701

        fun schedule(context: Context, retry: Boolean = false) {
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, RefreshJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                // 연달아 실패하면 10분 쉬고 다시 (배터리를 아끼려고)
                .setMinimumLatency(if (retry) 10 * 60_000L else 0L)
                .build()
            try {
                context.getSystemService(JobScheduler::class.java)?.schedule(job)
            } catch (e: RuntimeException) {
                // 예약하지 못해도 앱이 죽으면 안 된다 (위젯이 멈추고 버튼도 안 눌린다). 30분 뒤 새로 받기를 기다린다.
                Log.w("FamilyWidget", "다시 받기를 예약하지 못했어요", e)
            }
        }
    }
}
