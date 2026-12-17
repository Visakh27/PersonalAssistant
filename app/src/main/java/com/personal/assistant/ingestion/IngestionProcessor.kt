package com.personal.assistant.ingestion

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.personal.assistant.AssistantApplication
import com.personal.assistant.BuildConfig
import com.personal.assistant.data.ai.GeminiClient
import com.personal.assistant.data.ipc.BudgetIpcClient
import com.personal.assistant.data.local.AssistantDatabase
import com.personal.assistant.data.local.ExpenseLogEntity
import com.personal.assistant.data.local.IngestedItem
import com.personal.assistant.data.local.ReminderEntity
import com.personal.assistant.data.local.SecurePrefs
import com.personal.assistant.domain.ExpenseActionReceiver
import com.personal.assistant.domain.ReminderScheduler

object IngestionProcessor {

    private val geminiClient = GeminiClient()

    suspend fun processIncoming(
        context: Context,
        source: String,
        sender: String,
        title: String,
        body: String,
        timestamp: Long
    ) {
        val combined = "$title\n$body"
        if (!PreFilter.isRelevant(combined)) return

        val hash = PreFilter.computeContentHash(sender, combined, timestamp)
        val db = AssistantDatabase.getInstance(context)
        if (db.ingestedItemDao().existsByHash(hash)) return

        val scrubbedBody = PreFilter.scrubPii(body)
        val itemId = db.ingestedItemDao().insert(
            IngestedItem(
                source = source,
                sender = sender,
                title = title,
                body = scrubbedBody,
                timestamp = timestamp,
                contentHash = hash,
                category = "pending",
                isProcessed = false
            )
        )
        if (itemId <= 0L) return

        val prefs = (context.applicationContext as? AssistantApplication)?.securePrefs ?: SecurePrefs(context)
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank()) return

        val budgetClient = BudgetIpcClient(context)
        val categories = budgetClient.getCategories().map { it.name }

        val extraction = geminiClient.extractStructured(
            apiKey = apiKey,
            source = source,
            sender = sender,
            scrubbedText = scrubbedBody,
            categories = categories
        )

        db.ingestedItemDao().markProcessed(itemId, extraction.classification)

        val tx = extraction.transaction
        if (tx != null && (extraction.classification == "transaction" || extraction.classification == "both")) {
            val highConfidence = tx.confidence >= prefs.autoLogThreshold
            val remoteId = if (highConfidence) {
                budgetClient.insertExpense(
                    title = tx.title,
                    amount = tx.amount,
                    categoryName = tx.category,
                    isIncome = tx.isIncome,
                    timestamp = timestamp
                )
            } else null

            val status = if (remoteId != null) "auto_logged" else "pending_confirm"
            val logId = db.expenseLogDao().insert(
                ExpenseLogEntity(
                    remoteExpenseId = remoteId,
                    title = tx.title,
                    amount = tx.amount,
                    category = tx.category,
                    isIncome = tx.isIncome,
                    confidence = tx.confidence,
                    status = status,
                    sourceItemId = itemId,
                    timestamp = timestamp
                )
            )

            postExpenseNotification(
                context = context,
                logId = logId,
                title = tx.title,
                amount = tx.amount,
                category = tx.category,
                isAutoLogged = remoteId != null
            )
        }

        val rem = extraction.reminder
        if (rem != null && (extraction.classification == "reminder" || extraction.classification == "both")) {
            val remId = db.reminderDao().insert(
                ReminderEntity(
                    title = rem.title,
                    notes = rem.notes,
                    dueAt = rem.dueAtMs,
                    priority = rem.priority,
                    sourceItemId = itemId,
                    status = "pending"
                )
            )
            ReminderScheduler.schedule(context, remId, rem.title, rem.notes, rem.dueAtMs)
        }
    }

    private fun postExpenseNotification(
        context: Context,
        logId: Long,
        title: String,
        amount: Double,
        category: String,
        isAutoLogged: Boolean
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val notifId = 20_000 + logId.toInt()
        val actionIntent = Intent(context, ExpenseActionReceiver::class.java).apply {
            action = if (isAutoLogged) ExpenseActionReceiver.ACTION_UNDO else ExpenseActionReceiver.ACTION_CONFIRM
            putExtra(ExpenseActionReceiver.EXTRA_LOG_ID, logId)
            putExtra(ExpenseActionReceiver.EXTRA_NOTIF_ID, notifId)
        }
        val actionPi = PendingIntent.getBroadcast(
            context,
            notifId,
            actionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val header = if (isAutoLogged) "Auto-logged ₹%.2f".format(amount) else "Confirm Expense: ₹%.2f".format(amount)
        val actionLabel = if (isAutoLogged) "Undo" else "Confirm & Log"

        val notif = NotificationCompat.Builder(context, AssistantApplication.CHANNEL_EXPENSES)
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentTitle(header)
            .setContentText("$title ($category)")
            .addAction(0, actionLabel, actionPi)
            .setAutoCancel(true)
            .build()

        nm.notify(notifId, notif)
    }
}
