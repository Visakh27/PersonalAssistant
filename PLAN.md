# Implementation Plan: Personal Finance & Life Assistant (Android, Mobile-Only)

## 1. Objective & Scope

Build a **personal-use-only Android assistant** (sideloaded APK) that:
- Reads incoming **emails** (Gmail via IMAP), **SMS**, and selected **app notifications** (e.g., WhatsApp, Telegram, banking alerts).
- Connects directly on-device to your existing **local-only Budget and Wealth Android apps** without requiring any backend server.
- Automatically extracts **transactions** (to log into your Budget app) and **action items/due dates** (to schedule reminders).
- Tracks **spending habits** against your budgets and wealth goals, and answers natural-language questions over your personal history.

---

## 2. System Architecture (100% Mobile-Only)

```mermaid
flowchart TD
    subgraph Inputs["External & OS Inputs"]
        GMAIL["Gmail (IMAP + App Password)"]
        SMS["SMS (BroadcastReceiver)"]
        NOTIF["App Notifications (NotificationListenerService)"]
    end

    subgraph Assistant["Personal Assistant App (Kotlin + Jetpack Compose)"]
        FILTER["Local Pre-Filter & Deduplicator (Regex / Package Allowlist)"]
        WM_SYNC["WorkManager: Periodic Email Sync (30-60m)"]
        WM_HABIT["WorkManager: Habit Analysis (Charging Only)"]
        AI["AI Reasoning & Extraction (Cloud LLM API / Optional On-Device)"]
        DB["Room SQLite + FTS5 Search"]
        ALARM["AlarmManager + NotificationManager"]
        UI["Compose UI (Chat, Reminders, Spending Insights)"]
    end

    subgraph Existing["Your Existing Local-Only Apps"]
        BUDGET["Budget App (FinanceContentProvider)"]
        WEALTH["Wealth App (WealthContentProvider)"]
    end

    GMAIL --> WM_SYNC --> FILTER
    SMS --> FILTER
    NOTIF --> FILTER

    FILTER -->|"Relevant & Scrubbed"| AI
    AI -->|"Structured JSON"| DB
    AI -->|"Auto-log Transaction"| BUDGET
    DB -->|"Exact Reminders"| ALARM

    WM_HABIT -->|"Query Spend & Budgets"| BUDGET
    WM_HABIT -->|"Query Holdings & Goals"| WEALTH
    WM_HABIT --> AI
    WM_HABIT -->|"Insights"| DB

    UI <--> DB
    UI <--> AI
    UI -->|"Read / Write"| BUDGET
    UI -->|"Read"| WEALTH
```

---

## 3. Prerequisites

### Development Environment
- **Android Studio** (latest stable) + **JDK 17+**
- **Min SDK:** Android 9+ (API 28) or Android 10+ (API 29) recommended; **Target SDK:** 34/35.
- **Same Signing Keystore:** Debug/release keystore shared across your **Budget**, **Wealth**, and **Assistant** apps so Android `signature`-level permissions work.

### Credentials & Accounts
- **Gmail App Password:** 2FA enabled on Google Account -> generate an App Password for IMAP access (avoids the 7-day OAuth expiry for unverified personal apps).
- **LLM API Key:** Gemini API (e.g., Gemini Flash for fast/low-cost extraction & chat) stored in `EncryptedSharedPreferences`.

### Device Permissions (Personal Sideload)
- `RECEIVE_SMS` & `READ_SMS` (incoming bank/delivery SMS)
- `BIND_NOTIFICATION_LISTENER_SERVICE` (user-granted in Settings for WhatsApp/Telegram/bank notifications)
- `SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM` (exact-time reminders)
- `POST_NOTIFICATIONS` (Android 13+)
- **Battery Optimization Exemption:** Disabled for this app in Android Settings so `WorkManager` and reminders aren't delayed by Doze Mode.

---

## 4. Tech Stack

| Layer | Choice | Why |
| :--- | :--- | :--- |
| **Language & UI** | Kotlin, Jetpack Compose, Material 3 | Native access to Android background APIs and clean modern UI |
| **Local DB & Search** | Room (SQLite) + **FTS5** | Fast structured storage and full-text search across messages/emails without a vector DB |
| **App-to-App IPC** | `ContentProvider` + `signature` permission | Secure, offline, direct read/write to Budget & Wealth apps even when they are closed |
| **Email Client** | Jakarta Mail (`android-mail`) over IMAPS | Direct Gmail polling without a backend server |
| **Background & Scheduling** | `WorkManager` + `AlarmManager` | Battery-friendly periodic sync, charging-only heavy analysis, exact reminders |
| **AI / Extraction** | Cloud LLM HTTPS API (e.g., Gemini Flash) | Low battery impact, high extraction accuracy, easy JSON/tool calling |
| **Security** | AndroidX `EncryptedSharedPreferences` | Protects IMAP password and API key locally |

---

## 5. Phased Build Plan

### Phase 0: Keystore Alignment & IPC Contract (In Budget & Wealth Apps)
1. **Unify Signing Config:** Configure Budget, Wealth, and Assistant apps to sign with the same keystore.
2. **Define Shared Custom Permission:**
   - Declare `com.yourname.FINANCE_ACCESS` with `android:protectionLevel="signature"` in the Budget/Wealth app manifests.
3. **Implement `ContentProvider`s:**
   - **Budget App (`com.yourname.budget.provider`):**
     - `GET /transactions` (query by date range/category)
     - `GET /budgets` (category limits & current period spend)
     - `INSERT /transactions` (auto-log parsed expenses)
   - **Wealth App (`com.yourname.wealth.provider`):**
     - `GET /holdings` (assets, cash, net worth snapshot)
     - `GET /goals` (savings/investment targets)
4. **Verify:** Build a minimal test call in the Assistant app using `ContentResolver` + `<queries>` to confirm read/write works when the other apps are closed.

### Phase 1: Assistant Core, Database & Settings
1. Scaffold Kotlin + Jetpack Compose project with Hilt/Koin (optional) and Navigation.
2. Set up **Room** schema:
   - `ingested_items` (id, source, sender, title, body, timestamp, content_hash, category, is_processed)
   - `ingested_items_fts` (Room `@Fts4` / `@Fts5` virtual table for fast keyword search)
   - `reminders` (id, title, due_at, source_item_id, status, snooze_until)
   - `habit_insights` (id, period_start, period_end, summary, alerts_json, created_at)
   - `sync_state` (last_imap_uid, last_email_sync_at)
3. Build **Setup & Diagnostics Screen**:
   - Inputs for IMAP email + App Password and LLM API key (saved in `EncryptedSharedPreferences`).
   - Live status badges + shortcut buttons for SMS permission, Notification Listener access, Exact Alarm permission, and Battery Optimization exemption.

### Phase 2: Ingestion Pipelines (SMS, Notifications, Email)
1. **SMS Listener:**
   - `BroadcastReceiver` on `SMS_RECEIVED`.
   - Pre-filter out OTPs/spam; pass financial, delivery, bill, and appointment messages to the processor.
2. **Notification Listener:**
   - `NotificationListenerService` with an explicit **package allowlist** (e.g., WhatsApp, Messages, banking/UPI apps, email app if needed).
   - Extract `android.title` and `android.text` (skip ongoing/media/summary notifications).
3. **Email Sync (`WorkManager`):**
   - `PeriodicWorkRequest` every **30–60 minutes** with `NetworkType.CONNECTED`.
   - Connect via IMAPS, fetch only emails newer than `last_imap_uid`, skip promotions/social headers or known newsletter patterns.
4. **Deduplication:**
   - Compute a hash from `(normalized_amount + merchant/sender + 5-minute time bucket)` or `(source + sender + content_hash)` so an alert arriving via both SMS and a banking notification isn't processed twice.

### Phase 3: AI Extraction & Auto-Logging
1. **Local Pre-Filter + PII Scrubbing:**
   - Only invoke the LLM if regex/keywords match financial/action patterns (e.g., currency symbols, `debited`, `credited`, `paid`, `due`, `invoice`, `renew`, `appointment`, `remind`).
   - Strip OTPs, full account numbers, and card digits before sending text to the LLM.
2. **Structured Extraction Prompt:**
   - Pass snippet + your Budget app's existing category list to the LLM and request strict JSON:
     - `classification`: `"transaction" | "reminder" | "both" | "ignore"`
     - `transaction`: `{ amount, currency, merchant, category, type, timestamp, confidence }`
     - `reminder`: `{ title, due_at_iso, priority, notes }`
3. **Execution:**
   - If `transaction` confidence is high, insert into Budget app via `ContentResolver` and show a quiet confirmation notification with an **"Undo / Edit"** action. If low confidence, post a **"Confirm Expense?"** notification.
   - If `reminder` is present, save to Room `reminders` and schedule via `AlarmManager`.

### Phase 4: Spending Habit Tracker & Wealth Integration
1. **Nightly / Weekly Analysis Worker (`WorkManager`):**
   - Constraint: `.setRequiresCharging(true)` (runs overnight while plugged in; zero daytime battery impact).
2. **Data Aggregation:**
   - Read recent 7–30 days of transactions + category budgets from Budget `ContentProvider`.
   - Read net worth / savings targets from Wealth `ContentProvider`.
3. **Habit & Anomaly Detection (Local Rules + LLM Summary):**
   - Local math checks: category pace vs. budget (`spent / days_elapsed` vs. monthly limit), week-over-week category delta, recurring charge detection, impulse/late-night/weekend spike checks.
   - Send aggregated stats (not raw sensitive messages) to LLM to generate a crisp 3-bullet daily/weekly briefing and actionable nudges.
4. **Deliver Briefing:**
   - Store in `habit_insights` and trigger a morning summary notification at your chosen time.

### Phase 5: Conversational Assistant UI & Backup
1. **Chat Screen (Tool-Calling Agent):**
   - Give the LLM local tool definitions implemented in Kotlin:
     - `search_messages(query, date_range)` -> queries Room FTS5
     - `get_budget_summary(month)` -> queries Budget `ContentProvider`
     - `get_transactions(category, days)` -> queries Budget `ContentProvider`
     - `get_wealth_snapshot()` -> queries Wealth `ContentProvider`
     - `create_reminder(title, due_at)` -> writes Room + `AlarmManager`
     - `log_expense(amount, merchant, category)` -> inserts into Budget `ContentProvider`
2. **Home Dashboard:**
   - Today's upcoming reminders, quick spending pace bars, latest auto-logged transactions, and latest habit insight card.
3. **Backup & Restore:**
   - Export/import encrypted Room DB snapshot (e.g., to Android Downloads / Google Drive) so your assistant memory persists across device changes.

---

## 6. Battery & Privacy Checklist

- **No 24/7 Foreground Service / Wakelocks:** Rely strictly on event-driven receivers (`SMS_RECEIVED`, `NotificationListenerService`), `AlarmManager`, and periodic `WorkManager`.
- **Filter Before AI:** Never send bulk newsletters, group chat noise, or OTPs to the LLM.
- **Heavy Analysis While Charging:** Gate multi-day habit analysis on `setRequiresCharging(true)`.
- **On-Device AI Option:** If experimenting with local models (Gemini Nano / MediaPipe), restrict them to charging-only or foreground chat sessions to avoid daytime battery drain and thermal throttling.

---

## 7. Future Scaling Path (If Turning Into a Public App Later)

If you ever decide to distribute this beyond yourself:
1. Introduce a lightweight backend (e.g., FastAPI + PostgreSQL + `pgvector`).
2. Replace `READ_SMS` and IMAP App Passwords with Open Banking APIs (Plaid / Account Aggregator) and verified OAuth2 (including Google's CASA security assessment for Gmail).
3. Move habit cron jobs server-side and deliver alerts via Firebase Cloud Messaging (FCM).
