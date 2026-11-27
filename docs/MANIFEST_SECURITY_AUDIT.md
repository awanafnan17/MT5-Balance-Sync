# Android Manifest & Permissions Security Audit

**Application ID**: `com.sync.mt5balancesync`  
**Target Environment**: Android 8.0 to Android 14+ (API 26–36)  
**Security Standard**: Least Privilege & Zero Unnecessary Attack Surface

---

## 1. Exported Component Inventory

In accordance with strict Android application security best practices, the application interface surface is locked down to the absolute minimum required for legitimate operation.

| Component Name | Component Type | `android:exported` | Security Justification & Access Rules |
|:---|:---:|:---:|:---|
| `com.sync.mt5balancesync.ui.MainActivity` | Activity | **`true`** | **Mandatory Launcher Entry Point**. Contains `MAIN` and `LAUNCHER` intent filters allowing the user and Android system launcher to start the application. Single launcher entry point. |
| `com.sync.mt5balancesync.ui.OnboardingActivity` | Activity | **`false`** | **Internal Setup Wizard**. Dispatched strictly via explicit in-app intent from `MainActivity` when initial onboarding is required or when user taps "SETUP WIZARD". Blocked from external invocation. |
| `com.sync.mt5balancesync.ui.DiagnosticsActivity` | Activity | **`false`** | **Internal Diagnostics Viewer**. Dispatched strictly via explicit in-app intent from `MainActivity` when user taps "DIAGNOSTICS". Blocked from external invocation. |
| `rikka.shizuku.ShizukuProvider` | ContentProvider | **`true`** | **Privileged Binder Provider**. Standard Shizuku client IPC provider. Protected by signature-level permission `android.permission.INTERACT_ACROSS_USERS_FULL` to ensure only the authorized Shizuku service can bind to it. |

**Audit Outcome**: **`MANIFEST SECURITY: PASS`**  
Zero internal business logic or diagnostic screens are exposed to third-party applications.

---

## 2. Permission Least-Privilege Audit

All requested Android permissions were audited against actual operational needs.

| Permission | Category | Purpose in Application | Supported Android | Required? | Audit Action |
|:---|:---|:---|:---|:---:|:---|
| `android.permission.INTERNET` | Normal | Secure HTTPS REST communication with Google Sheets API (`https://sheets.googleapis.com`) | All | **YES** | **RETAINED** |
| `android.permission.ACCESS_NETWORK_STATE` | Normal | Inspect active cellular connection before initiating sync to prevent unnecessary app waking when completely disconnected | All | **YES** | **RETAINED** |
| `android.permission.WAKE_LOCK` | Normal | Retain CPU wakefulness during the ~12-second on-demand balance extraction transaction | All | **YES** | **RETAINED** |
| `moe.shizuku.manager.permission.API_V23` | Runtime / Custom | Inter-process communication with the local Shizuku service to obtain Shell UID 2000 execution capabilities | All | **YES** | **RETAINED** |
| `android.permission.READ_EXTERNAL_STORAGE` | Dangerous | Legacy storage access previously added for development report file dumping | API 26–32 | **NO** | **REMOVED** |
| `android.permission.WRITE_EXTERNAL_STORAGE` | Dangerous | Legacy storage access previously added for development report file dumping | API 26–29 | **NO** | **REMOVED** |
| `android.permission.READ_PHONE_STATE` | Dangerous | Telephony hardware identifier querying | All | **NO** | **NEVER REQUESTED / PROHIBITED** |
| `android.permission.BIND_ACCESSIBILITY_SERVICE` | Privileged | Accessibility event monitoring | All | **NO** | **PROHIBITED BY ARCHITECTURE** |

### Scoped Storage Architecture Note
The diagnostic support export feature in `DiagnosticExporter.java` now writes exclusively to scoped application storage:
```
context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
```
which resolves to `/sdcard/Android/data/com.sync.mt5balancesync/files/Download/`.
This location is fully readable over USB MTP and accessible to standard device file managers without requesting ANY dangerous storage permissions from the user.

**Audit Outcome**: **`PERMISSION AUDIT: PASS`**
Zero dangerous runtime permissions are requested from the user. The application requests zero storage, zero telephony, zero location, and zero microphone/camera permissions.
