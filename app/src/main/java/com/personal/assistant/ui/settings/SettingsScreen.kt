package com.personal.assistant.ui.settings

import android.Manifest
import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.personal.assistant.AssistantApplication
import com.personal.assistant.ingestion.AppNotificationListener
import com.personal.assistant.ui.AssistantViewModel

@Composable
fun SettingsScreen(viewModel: AssistantViewModel) {
    val context = LocalContext.current
    val prefs = (context.applicationContext as AssistantApplication).securePrefs
    val ipcStatus by viewModel.ipcStatus.collectAsState()

    var gmail by remember { mutableStateOf(prefs.gmailAddress) }
    var appPassword by remember { mutableStateOf(prefs.gmailAppPassword) }

    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.exportDatabaseToUri(uri) { ok ->
                Toast.makeText(
                    context,
                    if (ok) "Database backup exported" else "Backup export failed",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val hasSms = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
    val hasPostNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else true
    val hasNotifListener = isNotificationListenerEnabled(context)
    val hasExactAlarm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
    } else true
    val isBatteryUnrestricted = context.getSystemService(PowerManager::class.java)
        ?.isIgnoringBatteryOptimizations(context.packageName) == true

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Settings & Diagnostics",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Gmail IMAP (Encrypted)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = gmail,
                    onValueChange = { gmail = it },
                    label = { Text("Gmail Address") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = appPassword,
                    onValueChange = { appPassword = it },
                    label = { Text("Gmail App Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        prefs.gmailAddress = gmail
                        prefs.gmailAppPassword = appPassword
                        Toast.makeText(context, "Saved securely", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("Save")
                    }
                    OutlinedButton(onClick = {
                        viewModel.triggerEmailSyncNow()
                        Toast.makeText(context, "Email sync queued", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("Sync Email Now")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Permissions & Battery", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

                DiagnosticRow("SMS & Notifications", hasSms && hasPostNotif) {
                    val perms = buildList {
                        add(Manifest.permission.RECEIVE_SMS)
                        add(Manifest.permission.READ_SMS)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }.toTypedArray()
                    smsLauncher.launch(perms)
                }

                DiagnosticRow("Notification Listener", hasNotifListener) {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }

                DiagnosticRow("Exact Alarms", hasExactAlarm) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                    }
                }

                DiagnosticRow("Unrestricted Battery", isBatteryUnrestricted) {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                    )
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cross-App IPC & Backup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                DiagnosticRow("Budget Tracker Provider", ipcStatus.budgetConnected) {
                    viewModel.refreshIpcData()
                }
                DiagnosticRow("FutureWealth Provider", ipcStatus.wealthConnected) {
                    viewModel.refreshIpcData()
                }
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = { exportLauncher.launch("assistant-backup.db") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Export Local Database Backup")
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(label: String, ok: Boolean, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Medium)
            Text(
                text = if (ok) "Ready" else "Action needed",
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        }
        OutlinedButton(onClick = onAction) {
            Text(if (ok) "Check" else "Enable")
        }
    }
}

private fun isNotificationListenerEnabled(context: Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
    val cn = ComponentName(context, AppNotificationListener::class.java).flattenToString()
    return flat.split(":").any { it.equals(cn, ignoreCase = true) }
}
