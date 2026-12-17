package com.personal.assistant.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personal.assistant.ui.AssistantViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(viewModel: AssistantViewModel) {
    val ipc by viewModel.ipcStatus.collectAsState()
    val reminders by viewModel.reminders.collectAsState()
    val expenseLogs by viewModel.expenseLogs.collectAsState()
    val insight by viewModel.latestInsight.collectAsState()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Overview",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = { viewModel.refreshIpcData() }) {
                    Text("Refresh")
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Month Spend", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = ipc.monthlySummary?.let { "₹%.0f".format(it.totalExpense) } ?: "Not linked",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = ipc.monthlySummary?.let { "${it.expenseCount} expenses" } ?: "Open Budget Tracker",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Wealth Holdings", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = ipc.wealthSummary?.let { "₹%.0f".format(it.totalCurrentValue) } ?: "Not linked",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = ipc.wealthSummary?.let { "SIP: ₹%.0f/mo".format(it.totalActiveSip) } ?: "Open FutureWealth",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Spending Habit Briefing",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(onClick = { viewModel.triggerHabitAnalysisNow() }) {
                            Text("Analyze Now")
                        }
                    }
                    Text(
                        text = insight?.summary ?: "No briefing yet. Runs overnight while charging, or tap Analyze Now.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        item {
            Text(
                text = "Upcoming Reminders (${reminders.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (reminders.isEmpty()) {
            item {
                Text("No pending reminders.", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            items(reminders, key = { "rem_${it.id}" }) { rem ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(rem.title, fontWeight = FontWeight.Medium)
                            Text(
                                text = formatDateTime(rem.dueAt),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        OutlinedButton(onClick = { viewModel.markReminderDone(rem.id) }) {
                            Text("Done")
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Recent Detected Expenses",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (expenseLogs.isEmpty()) {
            item {
                Text(
                    "No expenses detected yet. Incoming SMS, notifications, and emails will appear here.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            items(expenseLogs, key = { "exp_${it.id}" }) { log ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${log.title} — ₹%.2f".format(log.amount),
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${log.category} • ${log.status}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        when (log.status) {
                            "pending_confirm" -> Button(onClick = { viewModel.confirmPendingExpense(log) }) {
                                Text("Log")
                            }
                            "auto_logged" -> TextButton(onClick = { viewModel.undoLoggedExpense(log) }) {
                                Text("Undo")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatDateTime(ms: Long): String {
    return SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(ms))
}
