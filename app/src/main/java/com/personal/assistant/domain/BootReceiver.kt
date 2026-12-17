package com.personal.assistant.domain

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personal.assistant.data.local.AssistantDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val reminders = AssistantDatabase.getInstance(context).reminderDao().getPendingSync()
                val now = System.currentTimeMillis()
                for (r in reminders) {
                    if (r.dueAt > now) {
                        ReminderScheduler.schedule(context, r.id, r.title, r.notes, r.dueAt)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
