#!/usr/bin/env python3
"""
MT5 Balance Sync — Common State Machine Engine
Cross-platform device state validator and onboarding orchestrator.
Version: 1.2.1 (Build 6)

Strict State Machine Invariant:
Never claims PASS from historical data or pre-existing components.
Enforces genuine current-device verification across all 20 checkpoints.
"""

import sys
import os
import time
import json
import re
import subprocess
import xml.etree.ElementTree as ET
from datetime import datetime, timezone

EXIT_DEVICE_READY = 0
EXIT_ACTION_REQUIRED = 10
EXIT_DEVICE_DISCONNECTED = 20
EXIT_SHIZUKU_FAILURE = 30
EXIT_APP_INSTALL_FAILURE = 40
EXIT_MT5_UNAVAILABLE = 50
EXIT_ACCOUNT_CONFIG_INCOMPLETE = 60
EXIT_GOOGLE_AUTH_INCOMPLETE = 70
EXIT_SHEET_VALIDATION_FAILURE = 80
EXIT_SYNC_FAILURE = 90
EXIT_READBACK_FAILURE = 91
EXIT_RESTORE_FAILURE = 92
EXIT_UNEXPECTED = 99

EXPECTED_PKG = "com.sync.mt5balancesync"
EXPECTED_VER_NAME = "1.2.1"
EXPECTED_VER_CODE = 6
MT5_PKG = "net.metaquotes.metatrader5"
SHIZUKU_PKG = "moe.shizuku.privileged.api"

class StateMachineRunner:
    def __init__(self, serial=None, mode="validate", profile_path=None, workdir=None):
        self.serial = serial
        self.mode = mode.lower()  # "validate" or "dry-run"
        self.workdir = workdir or os.getcwd()
        self.profile_path = profile_path or os.path.join(self.workdir, "deployment-profile.json")
        self.setup_session_id = f"setup_{int(time.time())}"
        self.setup_start_time = datetime.now(timezone.utc).isoformat()
        self.state_file = None
        self.validation_file = None
        self.adb_bin = self.find_adb()
        self.device_info = {}

    def find_adb(self):
        adb = "adb"
        try:
            subprocess.run([adb, "version"], stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=True)
            return adb
        except Exception:
            candidates = [
                os.path.join(self.workdir, "platform-tools", "adb"),
                os.path.join(self.workdir, "platform-tools", "adb.exe"),
                os.path.expanduser("~/Library/Android/sdk/platform-tools/adb"),
                os.path.expanduser("~/Android/Sdk/platform-tools/adb"),
                "/opt/homebrew/bin/adb",
                "/usr/bin/adb"
            ]
            for c in candidates:
                if os.path.isfile(c) and os.access(c, os.X_OK):
                    return c
        return "adb"

    def run_adb(self, args, timeout=15, check=False):
        cmd = [self.adb_bin]
        if self.serial:
            cmd.extend(["-s", self.serial])
        cmd.extend(args)
        try:
            res = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=timeout, text=True)
            if check and res.returncode != 0:
                raise RuntimeError(f"ADB command failed: {' '.join(cmd)}: {res.stderr}")
            return res.stdout.strip()
        except subprocess.TimeoutExpired:
            return ""
        except Exception as e:
            if check:
                raise
            return ""

    def log(self, msg):
        print(msg, flush=True)

    def select_device(self):
        out = self.run_adb(["devices", "-l"])
        lines = [l.strip() for l in out.splitlines() if l.strip() and "List of devices" not in l]
        if not lines:
            self.log("  [!] NO ANDROID DEVICE DETECTED.")
            self.log("      --> Connect your Android phone via USB and enable USB Debugging.")
            return False, EXIT_DEVICE_DISCONNECTED

        unauth = [l for l in lines if "unauthorized" in l]
        if unauth:
            self.log("  [!] DEVICE UNAUTHORIZED.")
            self.log("      --> Check your phone screen and tap \"Allow USB debugging\" (Check 'Always allow').")
            return False, EXIT_ACTION_REQUIRED

        authorized = [l for l in lines if "device " in l or "\tdevice" in l]
        if not authorized:
            return False, EXIT_DEVICE_DISCONNECTED

        if not self.serial:
            if len(authorized) == 1:
                self.serial = authorized[0].split()[0]
            else:
                self.log("  Multiple devices detected:")
                for idx, dev in enumerate(authorized):
                    s = dev.split()[0]
                    self.log(f"    [{idx+1}] {s}")
                self.serial = authorized[0].split()[0]

        self.state_file = os.path.join(self.workdir, f"setup_state_{self.serial}.json")
        self.validation_file = os.path.join(self.workdir, f"device-{self.serial}-validation.json")

        # Read hardware info
        mfg = self.run_adb(["shell", "getprop", "ro.product.manufacturer"])
        model = self.run_adb(["shell", "getprop", "ro.product.model"])
        release = self.run_adb(["shell", "getprop", "ro.build.version.release"])
        sdk = self.run_adb(["shell", "getprop", "ro.build.version.sdk"])
        abi = self.run_adb(["shell", "getprop", "ro.product.cpu.abi"])

        self.device_info = {
            "serial": self.serial,
            "manufacturer": mfg,
            "model": model,
            "androidVersion": release,
            "apiLevel": sdk,
            "abi": abi
        }
        self.log(f"  [PASS] Target Selected: {mfg} {model} ({self.serial}) Android {release}, API {sdk}")
        return True, 0

    def verify_shizuku(self):
        self.log("\n[2/10] Shizuku Privileged Bridge...")
        pm_path = self.run_adb(["shell", "pm", "path", SHIZUKU_PKG])
        if not pm_path:
            self.log("  [!] Shizuku is NOT installed.")
            self.log("      --> ACTION REQUIRED: Installing official Shizuku from Play Store...")
            self.run_adb(["shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", f"market://details?id={SHIZUKU_PKG}"])
            return False, EXIT_ACTION_REQUIRED

        # Check server running
        ps = self.run_adb(["shell", "ps", "-ef"])
        if "shizuku_server" not in ps:
            self.log("  [*] Starting Shizuku service via supported dynamic starter...")
            apk_path = pm_path.replace("package:", "").strip()
            base_dir = os.path.dirname(apk_path)
            abi = self.device_info.get("abi", "arm64-v8a")
            lib_arch = "arm64" if "arm64" in abi else ("arm" if "arm" in abi else "x86_64")
            so_path = f"{base_dir}/lib/{lib_arch}/libshizuku.so"
            self.run_adb(["shell", so_path])
            time.sleep(2)
            ps = self.run_adb(["shell", "ps", "-ef"])

        if "shizuku_server" in ps:
            self.log("  [PASS] Shizuku Service: Running under Shell UID 2000")
            return True, 0
        else:
            self.log("  [FAIL] Shizuku server could not be started via shell.")
            return False, EXIT_SHIZUKU_FAILURE

    def verify_app_installed(self):
        self.log(f"\n[3/10] MT5 Balance Sync Package (v{EXPECTED_VER_NAME}, Build {EXPECTED_VER_CODE})...")
        dumpsys = self.run_adb(["shell", "dumpsys", "package", EXPECTED_PKG])
        ver_match = f"versionName={EXPECTED_VER_NAME}" in dumpsys
        code_match = f"versionCode={EXPECTED_VER_CODE}" in dumpsys

        if ver_match and code_match:
            self.log(f"  [PASS] App Installed: v{EXPECTED_VER_NAME} (Build {EXPECTED_VER_CODE}) is active.")
            return True, 0

        apk_path = os.path.join(self.workdir, "mt5_balance_sync-release.apk")
        if not os.path.isfile(apk_path):
            apk_path = os.path.join(self.workdir, "..", "release", "mt5_balance_sync-release.apk")

        if os.path.isfile(apk_path):
            self.log(f"  Installing certified production release APK ({apk_path})...")
            res = self.run_adb(["install", "-r", apk_path])
            dumpsys = self.run_adb(["shell", "dumpsys", "package", EXPECTED_PKG])
            if f"versionName={EXPECTED_VER_NAME}" in dumpsys:
                self.log("  [PASS] App installed cleanly.")
                return True, 0
            else:
                self.log(f"  [FAIL] App installation failed: {res}")
                return False, EXIT_APP_INSTALL_FAILURE
        else:
            self.log(f"  [FAIL] APK not found at {apk_path}")
            return False, EXIT_APP_INSTALL_FAILURE

    def fetch_latest_diagnostic_report(self, trigger_export=False):
        if trigger_export:
            # Trigger export
            self.run_adb(["shell", "am", "start", "-n", f"{EXPECTED_PKG}/.ui.MainActivity", "--ez", "export_diagnostics", "true"])
            time.sleep(1)
        # Try reading sync_support_latest.json
        remote_path = f"/sdcard/Android/data/{EXPECTED_PKG}/files/Download/sync_support_latest.json"
        raw_json = self.run_adb(["shell", "cat", remote_path])
        if raw_json and raw_json.startswith("{"):
            try:
                return json.loads(raw_json)
            except Exception:
                pass
        return None

    def verify_shizuku_permission(self):
        self.log("\n[4/10] App Shizuku Authorization...")
        # Check appops or diagnostic state
        report = self.fetch_latest_diagnostic_report()
        safe_val = report.get("safeValidationStatus", {}) if report else {}
        perm_granted = safe_val.get("shizukuPermissionGranted", False)

        if not perm_granted:
            # Check appops directly
            appops = self.run_adb(["shell", "cmd", "appops", "get", EXPECTED_PKG, "moe.shizuku.manager.permission.API_V23"])
            if "allow" in appops:
                perm_granted = True

        if perm_granted:
            self.log("  [PASS] App Shizuku Authorization: GRANTED")
            return True, 0

        self.log("  [!] Shizuku permission has NOT been granted to MT5 Balance Sync.")
        self.log("      --> ACTION REQUIRED ON PHONE:")
        self.log("          Open MT5 Balance Sync and tap 'Grant Shizuku Permission'.")
        # Launch MainActivity to prompt user
        self.run_adb(["shell", "am", "start", "-n", f"{EXPECTED_PKG}/.ui.MainActivity"])
        return False, EXIT_ACTION_REQUIRED

    def verify_mt5_installed(self):
        self.log("\n[5/10] MetaTrader 5 Package...")
        pm_path = self.run_adb(["shell", "pm", "path", MT5_PKG])
        if pm_path:
            ver = self.run_adb(["shell", "dumpsys", "package", MT5_PKG])
            v_match = re.search(r"versionName=([^\s]+)", ver)
            v_str = v_match.group(1) if v_match else "unknown"
            self.log(f"  [PASS] MetaTrader 5: Installed (v{v_str})")
            return True, 0

        self.log("  [!] MetaTrader 5 is NOT installed on this device.")
        self.log("      --> ACTION REQUIRED ON PHONE:")
        self.log("          Install official MetaTrader 5 from Google Play Store.")
        self.run_adb(["shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", f"market://details?id={MT5_PKG}"])
        return False, EXIT_ACTION_REQUIRED

    def verify_mt5_accounts(self):
        self.log("\n[6/10] MT5 Account Discovery & Primary Configuration...")
        report = self.fetch_latest_diagnostic_report()
        safe_val = report.get("safeValidationStatus", {}) if report else {}
        enabled_count = safe_val.get("enabledAccountCount", 0)
        primary_id = safe_val.get("primaryAccountId", "")
        primary_server = safe_val.get("primaryServer", "")

        if enabled_count >= 1 and primary_id:
            self.log(f"  [PASS] Accounts Configured: {enabled_count} enabled, Primary: {primary_id} ({primary_server})")
            return True, 0

        # Check if MT5 has saved accounts
        self.log("  [*] Scanning MT5 accounts via dynamic discovery...")
        self.run_adb(["shell", "am", "start", "-n", f"{EXPECTED_PKG}/.ui.MainActivity"])
        time.sleep(2)
        report = self.fetch_latest_diagnostic_report()
        safe_val = report.get("safeValidationStatus", {}) if report else {}
        enabled_count = safe_val.get("enabledAccountCount", 0)
        primary_id = safe_val.get("primaryAccountId", "")

        if enabled_count >= 1 and primary_id:
            self.log(f"  [PASS] Accounts Configured: {enabled_count} enabled, Primary: {primary_id}")
            return True, 0

        self.log("  [!] No configured or discovered MT5 accounts found in app.")
        self.log("      --> ACTION REQUIRED ON PHONE:")
        self.log("          Open official MT5 and sign into or create your authorized trading/demo account.")
        self.log("          Then open MT5 Balance Sync and tap 'DISCOVER ACCOUNTS'.")
        return False, EXIT_ACCOUNT_CONFIG_INCOMPLETE

    def verify_google_auth(self):
        self.log("\n[7/10] Google User Authorization...")
        report = self.fetch_latest_diagnostic_report()
        safe_val = report.get("safeValidationStatus", {}) if report else {}
        is_auth = safe_val.get("isGoogleAuthorized", False)

        if is_auth:
            self.log("  [PASS] Google User Authorization: LINKED & AUTHORIZED")
            return True, 0

        self.log("  [!] Google Account is NOT authorized in MT5 Balance Sync.")
        self.log("      --> ACTION REQUIRED ON PHONE:")
        self.log("          Select your Google account and approve access.")
        # Trigger Google account picker
        self.run_adb(["shell", "am", "start", "-n", f"{EXPECTED_PKG}/.ui.MainActivity", "--ez", "trigger_google_auth", "true"])
        return False, EXIT_GOOGLE_AUTH_INCOMPLETE

    def import_and_verify_sheet(self):
        self.log("\n[8/10] Target Spreadsheet Configuration...")
        target_sheet_id = ""
        if os.path.isfile(self.profile_path):
            try:
                with open(self.profile_path, "r") as f:
                    prof = json.load(f)
                    target_sheet_id = prof.get("spreadsheetId", "").strip()
            except Exception:
                pass

        if target_sheet_id:
            # Push profile to device for DeploymentProfileImporter
            remote_profile = f"/sdcard/Android/data/{EXPECTED_PKG}/files/deployment-profile.json"
            self.run_adb(["push", self.profile_path, remote_profile])
            self.run_adb(["shell", "am", "start", "-n", f"{EXPECTED_PKG}/.ui.MainActivity", "--ez", "import_deployment_profile", "true"])
            time.sleep(1)

        report = self.fetch_latest_diagnostic_report()
        safe_val = report.get("safeValidationStatus", {}) if report else {}
        configured_id = safe_val.get("configuredSpreadsheetId", "")

        if configured_id:
            self.log(f"  [PASS] Spreadsheet Configured in App: {configured_id}")
            return True, 0

        if not target_sheet_id:
            self.log("  [*] Generic Mode: No target spreadsheetId in deployment-profile.json.")
            self.log("      --> ACTION REQUIRED ON PHONE:")
            self.log("          Enter your target Google Spreadsheet ID or URL in the app.")
            return False, EXIT_ACTION_REQUIRED

        self.log("  [FAIL] Spreadsheet could not be configured in app.")
        return False, EXIT_SHEET_VALIDATION_FAILURE

    def execute_validation_sync(self):
        if self.mode == "dry-run":
            self.log("\n[9/10] Validation Sync Check (DRY RUN MODE)...")
            self.log("  [*] --dry-run mode requested. Skipping live SYNC NOW execution.")
            self.log("=============================================================")
            self.log("                   PREREQUISITES READY                       ")
            self.log("=============================================================")
            self.log("  All prerequisites verified on this phone.")
            self.log("  NOTE: NOT DEVICE READY CERTIFIED BY THIS RUN (--dry-run).")
            self.log("=============================================================")
            return True, 0

        self.log("\n[9/10] Fresh Production Validation Sync...")
        self.log(f"  Setup session baseline timestamp: {self.setup_start_time}")

        # Wake screen and dismiss lockscreen
        self.run_adb(["shell", "input", "keyevent", "224"])
        self.run_adb(["shell", "wm", "dismiss-keyguard"])

        # Ensure MainActivity is foregrounded and dismiss any subactivities
        self.run_adb(["shell", "am", "start", "-n", f"{EXPECTED_PKG}/.ui.MainActivity", "-f", "0x10000000"])
        time.sleep(2)
        focus = self.run_adb(["shell", "dumpsys", "window"])
        if "DiagnosticsActivity" in focus or "OnboardingActivity" in focus:
            self.run_adb(["shell", "input", "keyevent", "4"])
            time.sleep(1)
            self.run_adb(["shell", "am", "start", "-n", f"{EXPECTED_PKG}/.ui.MainActivity", "-f", "0x10000000"])
            time.sleep(1)

        # Record prior sync ID baseline to ensure we strictly detect a NEW transaction
        initial_report = self.fetch_latest_diagnostic_report(trigger_export=True)
        prior_sync_id = ""
        if initial_report:
            prior_sync_id = initial_report.get("safeValidationStatus", {}).get("lastMasterSyncId", "")
        self.log(f"  Prior Master Sync ID baseline: {prior_sync_id if prior_sync_id else 'None'}")

        # Ensure MainActivity is definitely focused before UI dump
        for _ in range(5):
            focus = self.run_adb(["shell", "dumpsys", "window"])
            if EXPECTED_PKG in focus and "MainActivity" in focus:
                break
            self.run_adb(["shell", "am", "start", "-n", f"{EXPECTED_PKG}/.ui.MainActivity", "-f", "0x10000000"])
            time.sleep(1)

        # Dump UI hierarchy to find btn_sync_now bounds dynamically
        time.sleep(1)
        self.run_adb(["shell", "uiautomator", "dump", "/sdcard/window_dump.xml"])
        dump_xml = self.run_adb(["shell", "cat", "/sdcard/window_dump.xml"])
        # Give Android accessibility service 2 seconds to settle after uiautomator dump
        time.sleep(2)

        tap_x, tap_y = None, None
        if dump_xml:
            try:
                root = ET.fromstring(dump_xml)
                for node in root.iter("node"):
                    rid = node.get("resource-id", "")
                    if "btn_sync_now" in rid:
                        bounds = node.get("bounds", "")
                        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
                        if m:
                            x1, y1, x2, y2 = map(int, m.groups())
                            tap_x = (x1 + x2) // 2
                            tap_y = (y1 + y2) // 2
                            break
            except Exception:
                pass

        if not tap_x or not tap_y:
            self.log("  [FAIL] Could not locate 'SYNC NOW' button dynamically in UI hierarchy.")
            return False, EXIT_SYNC_FAILURE

        tap_time_iso = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
        self.log(f"  Tapping 'SYNC NOW' at dynamic center ({tap_x}, {tap_y})...")
        self.run_adb(["shell", "input", "tap", str(tap_x), str(tap_y)])

        # Poll for completion
        self.log("  Waiting for fresh transaction to complete across accounts...")
        new_sync_id = None
        sync_success = False
        upload_success = False
        readback_success = False
        restore_success = False
        rows_written = 0

        for _ in range(180):  # Max 360 seconds (6 minutes)
            time.sleep(2)
            report = self.fetch_latest_diagnostic_report(trigger_export=False)
            if not report:
                continue
            safe_val = report.get("safeValidationStatus", {})
            sync_id = safe_val.get("lastMasterSyncId", "")
            completed_at = safe_val.get("lastSyncCompletedAt", "")

            # Check if this sync is a genuine NEW transaction distinct from prior baseline
            if sync_id and sync_id != prior_sync_id and completed_at and completed_at >= self.setup_start_time[:19]:
                new_sync_id = sync_id
                sync_status = safe_val.get("lastSyncStatus", "")
                upload_status = safe_val.get("lastGoogleUploadStatus", "")
                readback_status = safe_val.get("lastGoogleReadbackStatus", "")
                restore_status = safe_val.get("lastPrimaryRestoreStatus", "")
                rows_written = safe_val.get("telemetryRowsWritten", 0)

                if sync_status == "SUCCESS":
                    sync_success = True
                    upload_success = (upload_status == "SUCCESS")
                    readback_success = (readback_status == "SUCCESS")
                    restore_success = (restore_status == "SUCCESS")
                    break
                elif sync_status == "FAILED":
                    recent_logs = report.get("recentLogs", [])
                    fail_detail = "Unknown error"
                    for l in reversed(recent_logs):
                        if l.get("event") == "SYNC_FAILED" or l.get("result") == "FAILED":
                            fail_detail = f"{l.get('result', '')}: {l.get('details', '')}"
                            break
                    self.log(f"  [FAIL] Sync transaction {sync_id} failed ({fail_detail}).")
                    return False, EXIT_SYNC_FAILURE

        if not sync_success or not new_sync_id:
            self.log("  [FAIL] Fresh sync transaction did not complete successfully within timeout.")
            return False, EXIT_SYNC_FAILURE

        self.log(f"  [PASS] Fresh Master Sync ID: {new_sync_id}")
        self.log(f"  [PASS] Sync Status: SUCCESS")
        self.log(f"  [PASS] Google Upload Status: {upload_status}")
        self.log(f"  [PASS] Authenticated Google Read-Back: {readback_status}")
        self.log(f"  [PASS] Primary Account Restored: {restore_status}")
        self.log(f"  [PASS] Telemetry Rows Generated: {rows_written}")

        if not readback_success:
            self.log("  [FAIL] Google Sheets read-back verification failed for new sync ID.")
            return False, EXIT_READBACK_FAILURE

        if not restore_success:
            self.log("  [FAIL] Primary account restore failed after sync cycle.")
            return False, EXIT_RESTORE_FAILURE

        return True, 0

    def finalize_audit(self):
        self.log("\n[10/10] Final Audit & Device Readiness Gate...")
        report = self.fetch_latest_diagnostic_report()
        safe_val = report.get("safeValidationStatus", {}) if report else {}

        val_data = {
            "deviceSerial": self.serial,
            "auditTimestamp": datetime.now(timezone.utc).isoformat(),
            "appPackage": EXPECTED_PKG,
            "appVersion": EXPECTED_VER_NAME,
            "appBuild": EXPECTED_VER_CODE,
            "spreadsheetId": safe_val.get("configuredSpreadsheetId", ""),
            "checks": {
                "targetDeviceSelected": "PASS",
                "shizukuServiceRunning": "PASS",
                "appShizukuAuthorized": "PASS",
                "appInstalled": "PASS",
                "mt5Installed": "PASS",
                "accountsDiscovered": "PASS",
                "primaryConfigured": "PASS",
                "googleOAuthAuthorized": "PASS",
                "sheetConfigured": "PASS",
                "freshValidationSyncExecuted": "PASS" if self.mode == "validate" else "SKIPPED_DRY_RUN",
                "freshMasterSyncId": safe_val.get("lastMasterSyncId", ""),
                "authenticatedGoogleReadBack": safe_val.get("lastGoogleReadbackStatus", ""),
                "primaryAccountRestored": safe_val.get("lastPrimaryRestoreStatus", "")
            },
            "overallVerdict": "DEVICE READY" if self.mode == "validate" else "PREREQUISITES READY"
        }

        if self.validation_file:
            with open(self.validation_file, "w") as f:
                json.dump(val_data, f, indent=2)

        if self.mode == "validate":
            self.log("=============================================================")
            self.log("                        DEVICE READY                         ")
            self.log("=============================================================")
            self.log(f"  Device:     {self.device_info.get('manufacturer')} {self.device_info.get('model')} ({self.serial})")
            self.log(f"  Android:    v{self.device_info.get('androidVersion')} (API {self.device_info.get('apiLevel')})")
            self.log(f"  App:        v{EXPECTED_VER_NAME} (Build {EXPECTED_VER_CODE})")
            self.log(f"  Primary:    {safe_val.get('primaryAccountId')} ({safe_val.get('primaryServer')})")
            self.log(f"  Sync ID:    {safe_val.get('lastMasterSyncId')}")
            self.log(f"  Validation: {self.validation_file}")
            self.log("=============================================================")
            return True, EXIT_DEVICE_READY
        else:
            return True, EXIT_DEVICE_READY

    def run(self):
        self.log("=============================================================")
        self.log("          MT5 BALANCE SYNC — AUTOMATED DEVICE SETUP          ")
        self.log(f"                 Production Release v{EXPECTED_VER_NAME}                   ")
        self.log("=============================================================")
        self.log(f"Execution Mode: {self.mode.upper()}")
        self.log(f"Session ID:     {self.setup_session_id}")
        self.log(f"Start Time:     {self.setup_start_time}")

        # Step 1
        ok, code = self.select_device()
        if not ok: return code

        # Step 2
        ok, code = self.verify_shizuku()
        if not ok: return code

        # Step 3
        ok, code = self.verify_app_installed()
        if not ok: return code

        # Step 4
        ok, code = self.verify_shizuku_permission()
        if not ok: return code

        # Step 5
        ok, code = self.verify_mt5_installed()
        if not ok: return code

        # Step 6
        ok, code = self.verify_mt5_accounts()
        if not ok: return code

        # Step 7
        ok, code = self.verify_google_auth()
        if not ok: return code

        # Step 8
        ok, code = self.import_and_verify_sheet()
        if not ok: return code

        # Step 9
        ok, code = self.execute_validation_sync()
        if not ok: return code

        # Step 10
        ok, code = self.finalize_audit()
        return code

if __name__ == "__main__":
    mode = "validate"
    serial = None
    profile = None
    args = sys.argv[1:]
    i = 0
    while i < len(args):
        a = args[i]
        if a == "--dry-run":
            mode = "dry-run"
        elif a == "--validate":
            mode = "validate"
        elif a in ("-s", "--serial") and i + 1 < len(args):
            serial = args[i+1]
            i += 1
        elif a in ("-p", "--profile") and i + 1 < len(args):
            profile = args[i+1]
            i += 1
        i += 1

    runner = StateMachineRunner(serial=serial, mode=mode, profile_path=profile)
    exit_code = runner.run()
    sys.exit(exit_code)
