package com.personal.assistant.domain

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personal.assistant.data.ipc.BudgetIpcClient
import com.personal.assistant.data.local.AssistantDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ExpenseActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val logId = intent.getLongExtra(EXTRA_LOG_ID, -1L)
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, -1)
        if (logId <= 0L) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = AssistantDatabase.getInstance(context)
                val log = db.expenseLogDao().getById(logId) ?: return@launch
                val budgetClient = BudgetIpcClient(context)

                when (intent.action) {
                    ACTION_UNDO -> {
                        log.remoteExpenseId?.let { budgetClient.deleteExpense(it) }
                        db.expenseLogDao().updateStatus(logId, "undone", null)
                    }
                    ACTION_CONFIRM -> {
                        val remoteId = budgetClient.insertExpense(
                            title = log.title,
                            amount = log.amount,
                            categoryName = log.category,
                            isIncome = log.isIncome,
                            timestamp = log.timestamp
                        )
                        if (remoteId != null) {
                            db.expenseLogDao().updateStatus(logId, "auto_logged", remoteId)
                        }
                    }
                }

                if (notifId > 0) {
                    context.getSystemService(NotificationManager::class.java)?.cancel(notifId)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_UNDO = "com.personal.assistant.ACTION_UNDO_EXPENSE"
        const val ACTION_CONFIRM = "com.personal.assistant.ACTION_CONFIRM_EXPENSE"
        const val EXTRA_LOG_ID = "log_id"
        const val EXTRA_NOTIF_ID = "notif_id"
    }
}
