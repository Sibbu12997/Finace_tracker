# Shivam Ledger — Build, Physical Device Install & Manual Firebase Setup

This document explains how to build **Shivam Ledger** from the exported source ZIP, install it on a physical Android phone, and optionally configure Firebase Console services that cannot be provisioned automatically or that require a Blaze billing plan.

---

## 1. Exporting Source Code & Installing on a Physical Device

- AI Studio exports the complete **Android Kotlin + Jetpack Compose source project** as a **ZIP archive** (or GitHub push), rather than providing a direct standalone APK/AAB download inside chat.
- To build a debug APK automatically on GitHub or locally for your phone:
  - **GitHub Actions (Automated)**: Pushing to GitHub triggers `.github/workflows/build-debug-apk.yml`, which:
    1. Decodes `debug.keystore.base64` (preserving registered SHA-1 `9B:3A:DC:59:BB:5E:D2:F7:EB:A3:1C:AD:FD:63:C8:B4:12:55:EE:38` for Google Sign-In).
    2. Restores `app/google-services.json` from repository secret `GOOGLE_SERVICES_JSON_BASE64` (or `GOOGLE_SERVICES_JSON`) if `app/google-services.json` is not committed in Git, and validates that `package_name` (`com.aistudio.shivamledger.kxmzpq`) and a Web OAuth client (`client_type == 3`, required for `default_web_client_id`) are present before compiling. Never add Firebase Admin/service-account credentials to GitHub secrets or the repo.
    3. Verifies Google Services resource generation for **both** Debug and Release builds, runs unit tests, builds `app-debug.apk`, and attaches `shivam-ledger-debug-apk`.
  - **Local Gradle Build**:
    1. Unzip the exported project and open it in **Android Studio** (or use terminal with JDK 17+ and Android SDK configured).
    2. Connect your Android phone with **USB Debugging** enabled.
    3. Build and install:
       ```bash
       ./gradlew assembleDebug
       adb install -r app/build/outputs/apk/debug/app-debug.apk
       ```
    4. Verify your Android debug and release keystore **SHA-1 and SHA-256** fingerprints are both registered on Android app `com.aistudio.shivamledger.kxmzpq` in **Firebase Console -> Project Settings -> Your apps**, then download `google-services.json` into `app/google-services.json` (which supplies Google Services config to both `debug` and `release` builds).
    5. Verify **Google** is enabled under **Firebase Console -> Authentication -> Sign-in method** so `google-services.json` includes a Web OAuth client (`client_type: 3`) used to generate `default_web_client_id`.

---

## 2. Firebase Free Tier (Spark) vs. Optional Paid Features (Blaze)

| Capability | Current Status in App | Plan Requirement |
| --- | --- | --- |
| **Google Sign-In (Credential Manager)** | **Active** (`GetSignInWithGoogleOption`) | Free (Spark) |
| **Cloud Firestore Named Database** | **Active** (`MemoryCacheSettings`, online-first `.await()`) | Free (Spark) |
| **WorkManager Local Reminders & In-App Alerts** | **Active** (`ReminderSyncWorker`, respects `22:00–07:00 IST`) | Free (On-device Android) |
| **Statement Parsing (CSV, XLSX, PDF) & Double-Entry** | **Active** (On-device SAF parser, integer paise, audit log) | Free (On-device + Firestore) |
| **Gemini AI Statement Assist** | **Opt-in (OFF by default)** via Firebase AI Logic + App Check | Free-tier quotas / Console setup |
| **Firestore `emailQueue` Preparation** | **Queued only** (`status = "PENDING_BACKEND"`) | Free to queue; **Blaze** needed for Cloud Functions/SMTP |
| **Original PDF/CSV/XLSX Cloud Archival** | **Not active** (raw rows stored in Firestore; files stay local) | Manual Cloud Storage setup |
| **Phone OTP / Email & Password Auth** | **Requires manual Firebase Console enablement** | Phone Auth has free daily SMS quota |

---

## 3. Named Firestore Database & Region (`asia-south1` Mumbai)

- The Android app connects explicitly to the named Firestore database ID configured in:
  `app/src/main/res/values/firebase_applet_config.xml` (`firestore_database_id`).
- It never connects to `(default)`.
- Security rules live in `/firestore.rules` (also verified against the local Firestore Emulator via `firestore.test.js`) and enforce:
  - Per-user isolation (`users/{uid}`) and owner-controlled workspace membership (`workspaces/{workspaceId}`).
  - Integer `paise` amounts (`is int`), valid `Asia/Kolkata` / `INR` fields, and `<= request.time` server timestamps.
  - Append-only `journalEntries`, `auditLogs`, `reconciliationRuns`, `rawRows`, and `emailQueue`.
  - Statement `rawRows` / `reviewRows` restricted to `ownerUid` unless explicitly granted `canViewStatements`.
- **Mumbai (`asia-south1`) Check**: If strict India data residency (`asia-south1`) is required, verify the database location in **Firebase Console -> Firestore Database -> Database settings** for project `gen-lang-client-0586982025`.

---

## 4. Optional Manual Firebase Console Configurations

### A. Phone OTP and Email/Password Authentication
1. Open **Firebase Console -> Authentication -> Sign-in method**.
2. Enable **Phone** (add test phone numbers if developing locally, and ensure your Android APK's SHA-1/SHA-256 are registered under Project Settings -> Your apps).
3. Enable **Email/Password** if desired.
4. Keep **Anonymous Authentication** disabled (prohibited by security design).

### B. Original Statement File Archival (Firebase Cloud Storage)
- Currently, `StatementParserEngine` reads PDF, CSV, and XLSX files locally via Android's Storage Access Framework (`OpenDocument`) and saves extracted `rawRows` and `reviewRows` to Cloud Firestore.
- Original files are **not** uploaded to cloud storage.
- To enable archival later:
  1. Provision **Firebase Storage** in Firebase Console (`asia-south1`).
  2. Add owner-only Storage security rules matching `workspaces/{workspaceId}/statements/{fileName}`.
  3. Wire `com.google.firebase:firebase-storage` only after Storage is provisioned.

### C. Operational Email Reminders (`emailQueue` -> Trusted Backend + SMTP)
- When a user enables **Queue Email Reminders** in Settings, `FinanceRepository` and `ReminderSyncWorker` write deduplicated documents to:
  `workspaces/{workspaceId}/emailQueue/{queueId}` with `status: "PENDING_BACKEND"`.
- Client code **cannot** update or mark `emailQueue` items as `SENT` (`allow update, delete: if false` in `firestore.rules`).
- To actually send emails via a trusted server:
  1. Upgrade the Firebase project to **Blaze** (if deploying Cloud Functions / outbound SMTP) or run your own trusted Node.js/Cloud Run worker using the Firebase Admin SDK targeting the **named database ID** (`getFirestore(app, DATABASE_ID)`).
  2. Deploy a Firestore trigger on `workspaces/{workspaceId}/emailQueue/{queueId}` `onCreate` (or use the official **Trigger Email from Firestore** extension configured for the named database and an SMTP provider such as Gmail App Password, Brevo, or Amazon SES).
  3. Update `status` to `"SENT"` or `"FAILED"` exclusively from the trusted Admin SDK backend.

### D. Trusted Server-Side Accounting & Reversals (Optional Future Cloud Functions)
- Client-side auto-approvals (`>= 95%` deterministic rules) run with full audit trails and double-entry reversal support (`Transactions -> Reverse`).
- For server-enforced approvals, recurring billing generation, or family invite tokens across devices, deploy Firebase Cloud Functions v2 (Node.js/TypeScript) initialized with the named Firestore database ID—never bundle server secrets or Admin SDK keys inside this Android project.
