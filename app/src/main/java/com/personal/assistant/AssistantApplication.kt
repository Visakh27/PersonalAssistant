package com.personal.assistant

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.personal.assistant.data.local.AssistantDatabase
import com.personal.assistant.data.local.SecurePrefs
import com.personal.assistant.workers.EmailSyncWorker
import com.personal.assistant.workers.HabitAnalysisWorker
import java.util.concurrent.TimeUnit

class AssistantApplication : Application() {

    lateinit var database: AssistantDatabase
        private set

    lateinit var securePrefs: SecurePrefs
        private set

    override fun onCreate() {
        super.onCreate()
        database = AssistantDatabase.getInstance(this)
        securePrefs = SecurePrefs(this)
        createNotificationChannels()
        scheduleBackgroundWorkers()
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channels = listOf(
            NotificationChannel(
                CHANNEL_EXPENSES,
                "Auto-Logged Expenses",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Confirmations and prompts for detected expenses" },
            NotificationChannel(
                CHANNEL_REMINDERS,
                "Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "Scheduled bill, renewal, and task reminders" },
            NotificationChannel(
                CHANNEL_INSIGHTS,
                "Spending Insights",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Daily/weekly spending habit briefings" }
        )
        channels.forEach { nm.createNotificationChannel(it) }
    }

    fun scheduleBackgroundWorkers() {
        val wm = WorkManager.getInstance(this)

        val emailSyncRequest = PeriodicWorkRequestBuilder<EmailSyncWorker>(
            45, TimeUnit.MINUTES
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()

        wm.enqueueUniquePeriodicWork(
            EmailSyncWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            emailSyncRequest
        )

        val habitRequest = PeriodicWorkRequestBuilder<HabitAnalysisWorker>(
            24, TimeUnit.HOURS
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiresCharging(true)
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()

        wm.enqueueUniquePeriodicWork(
            HabitAnalysisWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            habitRequest
        )
    }

    companion object {
        const val CHANNEL_EXPENSES = "assistant_expenses"
        const val CHANNEL_REMINDERS = "assistant_reminders"
        const val CHANNEL_INSIGHTS = "assistant_insights"
    }
}
