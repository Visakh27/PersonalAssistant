package com.personal.assistant.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.personal.assistant.AssistantApplication
import com.personal.assistant.data.imap.ImapEmailClient
import com.personal.assistant.data.local.AssistantDatabase
import com.personal.assistant.data.local.SecurePrefs
import com.personal.assistant.data.local.SyncStateEntity
import com.personal.assistant.ingestion.IngestionProcessor

class EmailSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = (applicationContext as? AssistantApplication)?.securePrefs ?: SecurePrefs(applicationContext)
        val email = prefs.gmailAddress
        val password = prefs.gmailAppPassword
        if (email.isBlank() || password.isBlank()) {
            return Result.success()
        }

        val db = AssistantDatabase.getInstance(applicationContext)
        val syncState = db.syncStateDao().get("gmail") ?: SyncStateEntity()

        return try {
            val client = ImapEmailClient()
            val (emails, newLastUid) = client.fetchNewEmails(email, password, syncState.lastImapUid)

            for (msg in emails) {
                IngestionProcessor.processIncoming(
                    context = applicationContext,
                    source = "EMAIL",
                    sender = msg.sender,
                    title = msg.subject,
                    body = msg.bodySnippet,
                    timestamp = msg.timestamp
                )
            }

            db.syncStateDao().upsert(
                SyncStateEntity(
                    key = "gmail",
                    lastImapUid = newLastUid,
                    lastEmailSyncAt = System.currentTimeMillis()
                )
            )
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "email_sync_work"
    }
}
