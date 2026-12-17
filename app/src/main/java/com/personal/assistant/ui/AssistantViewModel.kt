package com.personal.assistant.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.personal.assistant.AssistantApplication
import com.personal.assistant.BuildConfig
import com.personal.assistant.data.ai.GeminiClient
import com.personal.assistant.data.ai.ToolExecutorImpl
import com.personal.assistant.data.ipc.BudgetIpcClient
import com.personal.assistant.data.ipc.MonthlyExpenseSummary
import com.personal.assistant.data.ipc.WealthIpcClient
import com.personal.assistant.data.ipc.WealthSummary
import com.personal.assistant.data.local.AssistantDatabase
import com.personal.assistant.data.local.ExpenseLogEntity
import com.personal.assistant.data.local.HabitInsightEntity
import com.personal.assistant.data.local.ReminderEntity
import com.personal.assistant.domain.ReminderScheduler
import com.personal.assistant.workers.EmailSyncWorker
import com.personal.assistant.workers.HabitAnalysisWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

data class ChatMessage(
    val isUser: Boolean,
    val text: String
)

data class IpcStatus(
    val budgetConnected: Boolean = false,
    val wealthConnected: Boolean = false,
    val monthlySummary: MonthlyExpenseSummary? = null,
    val wealthSummary: WealthSummary? = null
)

class AssistantViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AssistantApplication
    private val db = AssistantDatabase.getInstance(application)
    private val budgetClient = BudgetIpcClient(application)
    private val wealthClient = WealthIpcClient(application)
    private val geminiClient = GeminiClient()
    private val toolExecutor = ToolExecutorImpl(application)

    val reminders: StateFlow<List<ReminderEntity>> = db.reminderDao()
        .observePending()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenseLogs: StateFlow<List<ExpenseLogEntity>> = db.expenseLogDao()
        .observeRecent(20)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val latestInsight: StateFlow<HabitInsightEntity?> = db.habitInsightDao()
        .observeLatest()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _ipcStatus = MutableStateFlow(IpcStatus())
    val ipcStatus: StateFlow<IpcStatus> = _ipcStatus.asStateFlow()

    private val _chatMessages = MutableStateFlow(
        listOf(
            ChatMessage(
                isUser = false,
                text = "Hi! Ask me about your monthly spending, wealth snapshot, past bills/SMS, or tell me to set a reminder."
            )
        )
    )
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isChatLoading = MutableStateFlow(false)
    val isChatLoading: StateFlow<Boolean> = _isChatLoading.asStateFlow()

    init {
        refreshIpcData()
    }

    fun refreshIpcData() {
        viewModelScope.launch(Dispatchers.IO) {
            val cal = Calendar.getInstance()
            val monthly = budgetClient.getMonthlySummary(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
            val wealth = wealthClient.getSummary()
            _ipcStatus.value = IpcStatus(
                budgetConnected = monthly != null,
                wealthConnected = wealth != null,
                monthlySummary = monthly,
                wealthSummary = wealth
            )
        }
    }

    fun markReminderDone(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            db.reminderDao().updateStatus(id, "done")
            ReminderScheduler.cancel(app, id)
        }
    }

    fun confirmPendingExpense(log: ExpenseLogEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val remoteId = budgetClient.insertExpense(
                title = log.title,
                amount = log.amount,
                categoryName = log.category,
                isIncome = log.isIncome,
                timestamp = log.timestamp
            )
            if (remoteId != null) {
                db.expenseLogDao().updateStatus(log.id, "auto_logged", remoteId)
                refreshIpcData()
            }
        }
    }

    fun undoLoggedExpense(log: ExpenseLogEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            log.remoteExpenseId?.let { budgetClient.deleteExpense(it) }
            db.expenseLogDao().updateStatus(log.id, "undone", null)
            refreshIpcData()
        }
    }

    fun sendChatMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank() || _isChatLoading.value) return

        _chatMessages.value = _chatMessages.value + ChatMessage(isUser = true, text = trimmed)
        _isChatLoading.value = true

        viewModelScope.launch {
            val reply = geminiClient.chatWithTools(
                apiKey = BuildConfig.GEMINI_API_KEY,
                userMessage = trimmed,
                toolExecutor = toolExecutor
            )
            _chatMessages.value = _chatMessages.value + ChatMessage(isUser = false, text = reply)
            _isChatLoading.value = false
            refreshIpcData()
        }
    }

    fun triggerEmailSyncNow() {
        WorkManager.getInstance(app).enqueue(OneTimeWorkRequestBuilder<EmailSyncWorker>().build())
    }

    fun triggerHabitAnalysisNow() {
        WorkManager.getInstance(app).enqueue(OneTimeWorkRequestBuilder<HabitAnalysisWorker>().build())
    }

    fun exportDatabaseToUri(uri: Uri, onComplete: (Boolean) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching {
                val dbFile: File = app.getDatabasePath(AssistantDatabase.DB_NAME)
                if (!dbFile.exists()) return@runCatching false
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    dbFile.inputStream().use { input -> input.copyTo(out) }
                } ?: return@runCatching false
                true
            }.getOrDefault(false)
            withContext(Dispatchers.Main) { onComplete(ok) }
        }
    }
}
