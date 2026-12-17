package io.github.amandhakar.keystorerunner.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.amandhakar.keystorerunner.R
import io.github.amandhakar.keystorerunner.ui.MainActivity
import io.github.amandhakar.keystorerunner.widget.KeystoreWidget
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay

/**
 * Follows the last run until GitHub says it's finished, keeping the app and the widget up to date,
 * and posts a notification at the end. Runs in WorkManager so it carries on with the app closed.
 */
class RunWatcher(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        private const val WORK = "watch-run"
        private const val CHANNEL = "runs"
        private const val POLL_MS = 8_000L
        private const val GIVE_UP_MS = 45 * 60 * 1000L

        /** Starts following the last run, or checks it once more if it already finished. */
        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<RunWatcher>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
        }
    }

    override suspend fun doWork(): Result {
        val context = applicationContext
        var record = RunStore.load(context) ?: return Result.success()
        val token = TokenStore.load(context) ?: return Result.success()
        val github = GitHub(token)
        val sliceEnds = System.currentTimeMillis() + 8 * 60 * 1000L // WorkManager stops a worker at 10 minutes.

        while (true) {
            val wasFinished = record.finished
            try {
                record = if (record.runId == 0L) {
                    val run = github.runAfter(record.repo, record.workflow, record.previousRunId)
                    if (run == null) record else record.copy(runId = run.id, status = run.status, conclusion = run.conclusion, url = run.url)
                } else {
                    val run = github.run(record.repo, record.runId)
                    record.copy(status = run.status, conclusion = run.conclusion, url = run.url, error = null)
                }
            } catch (e: GitHubException) {
                if (e.code == 401 || e.code == 403 || e.code == 404) {
                    save(record.copy(error = e.message))
                    return Result.failure()
                }
                if (System.currentTimeMillis() > sliceEnds) return Result.retry()
                delay(POLL_MS)
                continue
            } catch (e: IOException) {
                return Result.retry()
            }

            if (record.runId == 0L && System.currentTimeMillis() - record.startedAt > 3 * 60 * 1000L) {
                record = record.copy(error = "GitHub accepted the request but no run showed up. Check the Actions tab.")
            }
            save(record)
            if (record.finished) {
                if (!wasFinished) notifyFinished(record)
                return Result.success()
            }
            if (System.currentTimeMillis() - record.startedAt > GIVE_UP_MS) {
                save(record.copy(error = "Still not finished after 45 minutes. Open the run to check it."))
                return Result.success()
            }
            if (System.currentTimeMillis() > sliceEnds) return Result.retry()
            delay(POLL_MS)
        }
    }

    private suspend fun save(record: RunRecord) {
        RunStore.save(applicationContext, record)
        KeystoreWidget().updateAll(applicationContext)
    }

    private fun notifyFinished(record: RunRecord) {
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Key runs", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = when {
            record.succeeded -> "Signing key ${record.alias} is ready"
            record.error != null -> "Signing key ${record.alias}: problem"
            else -> "Signing key ${record.alias} failed"
        }
        val text = if (record.succeeded) {
            if (record.targetRepo.isNotEmpty()) "Secrets are in ${record.targetRepo}. Save the backup within a day."
            else "Save the backup within a day."
        } else record.statusText()
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_key)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(1, notification) }
    }
}
