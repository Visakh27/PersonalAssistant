# Personal Finance & Life Assistant (Android)

A **100% mobile-only, personal-use Android assistant** that monitors your emails, SMS, and app notifications, connects directly to your local-only **Budget** and **Wealth** Android apps, automatically logs expenses, schedules reminders, and tracks your spending habits—without needing a backend server.

> Detailed phased roadmap and architecture notes live in [`PLAN.md`](./PLAN.md).

---

## Key Features

- **Unified Local Ingestion:** Reads bank/card SMS, selected messaging/app notifications (WhatsApp, Telegram, UPI/bank apps), and Gmail (via IMAP).
- **Direct Budget & Wealth Integration:** Reads and writes directly to your existing local-only Budget and Wealth apps on the same device using Android `ContentProvider` IPC secured by a `signature` permission.
- **Auto-Expense Logging:** Extracts merchant, amount, and category from alerts/receipts and inserts transactions into your Budget app (with quick Undo/Confirm notifications).
- **Proactive Reminders:** Detects bills, renewal dates, deliveries, and action items from messages/emails and schedules exact local notifications.
- **Spending Habit Tracker:** Runs overnight while charging to spot overspending pace, recurring subscription drift, and category anomalies against your budget and wealth goals.
- **Conversational Q&A:** Chat with your assistant over your local message memory (SQLite FTS5) and live financial state.
- **Battery-Friendly by Design:** Event-driven listeners, keyword pre-filtering before AI calls, 30–60 minute email sync, and charging-only heavy analysis.

---

## Architecture Overview

- **Platform:** Native Android (Kotlin + Jetpack Compose + Material 3)
- **Local Storage:** Room (SQLite) + FTS5 Full-Text Search
- **Cross-App Bridge:** `ContentProvider` + `android:protectionLevel="signature"`
- **Email Sync:** Jakarta Mail (IMAPS + Gmail App Password) via `WorkManager`
- **SMS & Notifications:** `BroadcastReceiver` (`SMS_RECEIVED`) + `NotificationListenerService`
- **Reminders:** `AlarmManager` + `NotificationManager`
- **AI Layer:** Cloud LLM HTTPS API (e.g., Gemini Flash) with `EncryptedSharedPreferences` for key storage

---

## Prerequisites

1. **Android Studio** (JDK 17+, Kotlin, Jetpack Compose).
2. **Shared Signing Keystore:** Your **Budget**, **Wealth**, and **Assistant** apps must be signed with the **same developer keystore** so they can share data via `signature` permissions.
3. **Gmail App Password:** Enable 2-Step Verification on your Google account and generate an App Password for IMAP access.
4. **LLM API Key:** An API key for your chosen LLM provider (e.g., Google AI Studio / Gemini API).

---

## Cross-App Integration Setup (`ContentProvider`)

Because your Budget and Wealth apps are local-only, expose a `ContentProvider` in each app protected by a custom `signature`-level permission.

### 1. In Budget & Wealth Apps (`AndroidManifest.xml`)

```xml
<!-- Only apps signed with your identical keystore are granted this permission -->
<permission
    android:name="com.yourname.FINANCE_ACCESS"
    android:protectionLevel="signature" />

<application ...>
    <provider
        android:name=".data.FinanceContentProvider"
        android:authorities="com.yourname.budget.provider"
        android:exported="true"
        android:permission="com.yourname.FINANCE_ACCESS" />
</application>
```

*(Use a distinct authority for the Wealth app, e.g. `com.yourname.wealth.provider`.)*

### 2. In This Assistant App (`AndroidManifest.xml`)

```xml
<uses-permission android:name="com.yourname.FINANCE_ACCESS" />

<!-- Required on Android 11+ (API 30+) for package visibility -->
<queries>
    <package android:name="com.yourname.budget" />
    <package android:name="com.yourname.wealth" />
</queries>
```

### 3. Suggested URI Contract

| App | URI | Operations | Purpose |
| :--- | :--- | :--- | :--- |
| **Budget** | `content://com.yourname.budget.provider/transactions` | `query`, `insert` | Read spending history & auto-log new expenses |
| **Budget** | `content://com.yourname.budget.provider/budgets` | `query` | Read category limits & current spend |
| **Wealth** | `content://com.yourname.wealth.provider/holdings` | `query` | Read net worth, assets, and cash balances |
| **Wealth** | `content://com.yourname.wealth.provider/goals` | `query` | Read savings/investment targets |

---

## Proposed Package Structure

```text
app/src/main/java/com/yourname/assistant/
├── data/
│   ├── local/          # Room entities, DAOs, FTS5 tables, EncryptedPrefs
│   ├── ipc/            # ContentResolver clients for Budget & Wealth apps
│   ├── imap/           # Jakarta Mail IMAPS client & UID sync tracker
│   └── ai/             # LLM API client, prompt templates, tool schemas
├── ingestion/
│   ├── SmsReceiver.kt
│   ├── AppNotificationListener.kt
│   ├── EmailSyncWorker.kt
│   └── PreFilter.kt    # Regex/keyword filter, deduplication, PII scrubber
├── domain/
│   ├── HabitAnalyzer.kt
│   └── ReminderScheduler.kt
├── workers/
│   └── HabitAnalysisWorker.kt  # Runs on charging constraint
└── ui/
    ├── dashboard/      # Today's reminders, budget pace, recent auto-logs
    ├── chat/           # Natural-language assistant UI
    └── settings/       # IMAP/API config, permission & battery checks
```

---

## First-Run Device Setup (When Sideloading)

After installing the APK on your personal Android phone, enable the following from the app's Settings screen:

1. **SMS & Notification Permissions:** Allow SMS access and Post Notifications.
2. **Notification Access:** Grant `NotificationListenerService` access in Android *Special App Access -> Notification access*.
3. **Alarms & Reminders:** Allow exact alarms so reminders fire on time.
4. **Battery Optimization:** Set to **Unrestricted** (disable battery optimization) for this app so Android does not defer `WorkManager` email syncs or reminders.
   - *Note:* Disabling battery optimization does **not** cause heavy drain as long as email polling stays at 30–60 minute intervals and heavy habit analysis is restricted to charging (`setRequiresCharging(true)`).
5. **Credentials:** Enter your Gmail address + App Password and your LLM API key inside the app's encrypted settings.

---

## Privacy & Security Notes

- **Local-First Memory:** All ingested message logs, reminders, and habit insights stay in your phone's private Room database.
- **Pre-Filtering & Scrubbing:** Only messages matching financial or reminder keywords are sent to the LLM, and OTPs / full account numbers should be stripped before any API call.
- **No Play Store Submission Required:** Built for personal sideloading (`READ_SMS` and `NotificationListenerService` are heavily restricted on public Google Play listings).

---
