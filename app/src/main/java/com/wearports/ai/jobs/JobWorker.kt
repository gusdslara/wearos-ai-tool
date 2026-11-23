package com.wearports.ai.jobs

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.wearports.ai.AiApp
import com.wearports.ai.MainActivity
import com.wearports.ai.R
import com.wearports.ai.core.Job
import com.wearports.ai.core.JobKind
import com.wearports.ai.core.JobStatus
import com.wearports.ai.core.Provider
import com.wearports.ai.net.MissingKeyException
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Runs image/video generation and deep research off the UI, so the user can lower the wrist
 * and get a notification when it is ready. Research polls and re-schedules itself with backoff,
 * since a report can take 5-30 minutes.
 */
class JobWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    private val app get() = applicationContext as AiApp

    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_ID) ?: return Result.failure()
        var job = app.store.job(id) ?: return Result.failure()
        if (job.status != JobStatus.RUNNING) return Result.success()
        val p = Provider.of(job.provider)
        return try {
            when (job.kind) {
                JobKind.IMAGE, JobKind.VIDEO -> {
                    runCatching { setForeground(foregroundInfo(job)) }
                    val bytes = if (job.kind == JobKind.IMAGE) app.ai.image(p, job.prompt) else app.ai.video(p, job.prompt)
                    val f = File(app.store.mediaDir, "${job.id}.${if (job.kind == JobKind.IMAGE) "jpg" else "mp4"}")
                    f.writeBytes(bytes)
                    finish(job.copy(status = JobStatus.DONE, result = f.absolutePath))
                    Result.success()
                }
                JobKind.RESEARCH -> {
                    if (job.remoteId == null) {
                        job = job.copy(remoteId = app.ai.startResearch(p, job.prompt)).also { app.store.upsert(it) }
                    }
                    val deadline = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(8)
                    while (System.currentTimeMillis() < deadline) {
                        val r = app.ai.pollResearch(p, job.remoteId!!)
                        if (r.done) { finish(job.copy(status = JobStatus.DONE, result = r.text, sources = r.sources)); return Result.success() }
                        if (r.failed) { finish(job.copy(status = JobStatus.FAILED, error = r.error)); return Result.success() }
                        kotlinx.coroutines.delay(20_000)
                    }
                    Result.retry() // still running remotely: come back later
                }
            }
        } catch (e: MissingKeyException) {
            finish(job.copy(status = JobStatus.FAILED, error = e.message)); Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 3 && e is java.io.IOException) return Result.retry()
            finish(job.copy(status = JobStatus.FAILED, error = e.message ?: e.javaClass.simpleName)); Result.success()
        }
    }

    private fun finish(j: Job) {
        app.store.upsert(j)
        notifyDone(applicationContext, j)
    }

    private fun foregroundInfo(j: Job): ForegroundInfo {
        val n = NotificationCompat.Builder(applicationContext, AiApp.CHANNEL_JOBS)
            .setSmallIcon(R.drawable.ic_ai_logo)
            .setContentTitle(if (j.kind == JobKind.IMAGE) "Criando imagem…" else "Criando vídeo…")
            .setContentText(j.prompt)
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()
        return ForegroundInfo(j.id.hashCode(), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        private const val KEY_ID = "job"

        fun enqueue(context: Context, job: Job) {
            val req = OneTimeWorkRequestBuilder<JobWorker>()
                .setInputData(workDataOf(KEY_ID to job.id))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("job-${job.id}", ExistingWorkPolicy.KEEP, req)
        }

        fun cancel(context: Context, id: String) = WorkManager.getInstance(context).cancelUniqueWork("job-$id")

        private fun notifyDone(ctx: Context, j: Job) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            val open = PendingIntent.getActivity(ctx, j.id.hashCode(),
                Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_JOB, j.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val what = when (j.kind) { JobKind.IMAGE -> "Imagem"; JobKind.VIDEO -> "Vídeo"; JobKind.RESEARCH -> "Pesquisa" }
            val n = NotificationCompat.Builder(ctx, AiApp.CHANNEL_JOBS)
                .setSmallIcon(R.drawable.ic_ai_logo)
                .setContentTitle(if (j.status == JobStatus.DONE) "$what pronta" else "$what falhou")
                .setContentText(if (j.status == JobStatus.DONE) j.prompt else j.error)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            runCatching { nm.notify(j.id.hashCode(), n) }
        }
    }
}
