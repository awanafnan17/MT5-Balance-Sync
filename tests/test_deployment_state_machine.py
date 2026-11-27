#!/usr/bin/env python3
"""
Test Suite: Deployment State Machine & Zero-False-Pass Verification
Tests deterministic state evaluation for fresh devices across all 18 simulated states
and verifies that all 7 explicit false-pass conditions are strictly rejected.
"""

import sys
import os
import unittest
from unittest.mock import MagicMock, patch

# Use the source-only public state-machine helper.
REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SETUP_DIR = os.path.join(REPO_ROOT, "tests", "support")
sys.path.insert(0, SETUP_DIR)

from common_state_checks import (
    StateMachineRunner,
    EXIT_DEVICE_READY,
    EXIT_ACTION_REQUIRED,
    EXIT_DEVICE_DISCONNECTED,
    EXIT_SHIZUKU_FAILURE,
    EXIT_APP_INSTALL_FAILURE,
    EXIT_MT5_UNAVAILABLE,
    EXIT_ACCOUNT_CONFIG_INCOMPLETE,
    EXIT_GOOGLE_AUTH_INCOMPLETE,
    EXIT_SHEET_VALIDATION_FAILURE,
    EXIT_SYNC_FAILURE,
    EXIT_READBACK_FAILURE,
    EXIT_RESTORE_FAILURE
)

class TestDeploymentStateMachine(unittest.TestCase):

    def setUp(self):
        self.runner = StateMachineRunner(serial="test_serial_12345", mode="validate", workdir=SETUP_DIR)
        self.runner.log = MagicMock()

    # ==========================================================================
    # Clean-State Harness: 18 Simulated Device States
    # Assert: DEVICE READY occurs ONLY in State 18.
    # ==========================================================================

    def test_state_01_no_device(self):
        with patch.object(self.runner, "run_adb", return_value="List of devices attached\n\n"):
            ok, code = self.runner.select_device()
            self.assertFalse(ok)
            self.assertEqual(code, EXIT_DEVICE_DISCONNECTED)

    def test_state_02_unauthorized(self):
        with patch.object(self.runner, "run_adb", return_value="List of devices attached\ntest_serial_12345\tunauthorized\n"):
            ok, code = self.runner.select_device()
            self.assertFalse(ok)
            self.assertEqual(code, EXIT_ACTION_REQUIRED)

    def test_state_03_shizuku_missing(self):
        with patch.object(self.runner, "run_adb", return_value=""):
            ok, code = self.runner.verify_shizuku()
            self.assertFalse(ok)
            self.assertEqual(code, EXIT_ACTION_REQUIRED)

    def test_state_04_shizuku_installed_not_running(self):
        def mock_adb(args):
            if "pm" in args: return "package:/data/app/moe.shizuku.privileged.api/base.apk"
            if "ps" in args: return "USER PID PPID CMD\nshell 100 1 /system/bin/sh"
            return ""
        with patch.object(self.runner, "run_adb", side_effect=mock_adb):
            ok, code = self.runner.verify_shizuku()
            self.assertFalse(ok)
            self.assertEqual(code, EXIT_SHIZUKU_FAILURE)

    def test_state_05_shizuku_running_app_permission_missing(self):
        with patch.object(self.runner, "fetch_latest_diagnostic_report", return_value={"safeValidationStatus": {"shizukuPermissionGranted": False}}):
            with patch.object(self.runner, "run_adb", return_value="No operations."):
                ok, code = self.runner.verify_shizuku_permission()
                self.assertFalse(ok)
                self.assertEqual(code, EXIT_ACTION_REQUIRED)

    def test_state_06_mt5_missing(self):
        with patch.object(self.runner, "run_adb", return_value=""):
            ok, code = self.runner.verify_mt5_installed()
            self.assertFalse(ok)
            self.assertEqual(code, EXIT_ACTION_REQUIRED)

    def test_state_07_mt5_installed_no_accounts(self):
        with patch.object(self.runner, "fetch_latest_diagnostic_report", return_value={"safeValidationStatus": {"enabledAccountCount": 0, "primaryAccountId": ""}}):
            with patch.object(self.runner, "run_adb", return_value=""):
                ok, code = self.runner.verify_mt5_accounts()
                self.assertFalse(ok)
                self.assertEqual(code, EXIT_ACCOUNT_CONFIG_INCOMPLETE)

    def test_state_08_one_account_configured(self):
        with patch.object(self.runner, "fetch_latest_diagnostic_report", return_value={"safeValidationStatus": {"enabledAccountCount": 1, "primaryAccountId": "5056054873", "primaryServer": "Demo"}}):
            ok, code = self.runner.verify_mt5_accounts()
            self.assertTrue(ok)
            self.assertEqual(code, 0)

    def test_state_09_multiple_accounts_no_primary(self):
        with patch.object(self.runner, "fetch_latest_diagnostic_report", return_value={"safeValidationStatus": {"enabledAccountCount": 2, "primaryAccountId": ""}}):
            with patch.object(self.runner, "run_adb", return_value=""):
                ok, code = self.runner.verify_mt5_accounts()
                self.assertFalse(ok)
                self.assertEqual(code, EXIT_ACCOUNT_CONFIG_INCOMPLETE)

    def test_state_10_google_unauthenticated(self):
        with patch.object(self.runner, "fetch_latest_diagnostic_report", return_value={"safeValidationStatus": {"isGoogleAuthorized": False}}):
            with patch.object(self.runner, "run_adb", return_value=""):
                ok, code = self.runner.verify_google_auth()
                self.assertFalse(ok)
                self.assertEqual(code, EXIT_GOOGLE_AUTH_INCOMPLETE)

    def test_state_11_sheet_missing(self):
        with patch.object(self.runner, "fetch_latest_diagnostic_report", return_value={"safeValidationStatus": {"configuredSpreadsheetId": ""}}):
            with patch.object(self.runner, "run_adb", return_value=""):
                with patch("os.path.isfile", return_value=False):
                    ok, code = self.runner.import_and_verify_sheet()
                    self.assertFalse(ok)
                    self.assertEqual(code, EXIT_ACTION_REQUIRED)

    def test_state_12_sheet_unauthorized_empty(self):
        with patch.object(self.runner, "fetch_latest_diagnostic_report", return_value={"safeValidationStatus": {"configuredSpreadsheetId": ""}}):
            with patch.object(self.runner, "run_adb", return_value=""):
                with patch("os.path.isfile", return_value=True):
                    with patch("builtins.open", unittest.mock.mock_open(read_data='{"spreadsheetId": "PUBLIC_DEMO_SPREADSHEET_ID_000000000000000000"}')):
                        ok, code = self.runner.import_and_verify_sheet()
                        self.assertFalse(ok)
                        self.assertEqual(code, EXIT_SHEET_VALIDATION_FAILURE)

    def test_state_13_all_prerequisites_ready_dry_run(self):
        self.runner.mode = "dry-run"
        ok, code = self.runner.execute_validation_sync()
        self.assertTrue(ok)
        self.assertEqual(code, 0)
        # Verify log explicitly says NOT DEVICE READY CERTIFIED
        log_calls = [c[0][0] for c in self.runner.log.call_args_list]
        self.assertTrue(any("NOT DEVICE READY CERTIFIED BY THIS RUN" in msg for msg in log_calls))

    def test_state_14_sync_fails(self):
        self.runner.mode = "validate"
        mock_xml = '<hierarchy><node resource-id="com.sync.mt5balancesync:id/btn_sync_now" bounds="[100,200][300,400]"/></hierarchy>'
        def mock_adb(args):
            if "cat" in args and "/sdcard/window_dump.xml" in args:
                return mock_xml
            return ""

        def mock_report(*args, **kwargs):
            if kwargs.get("trigger_export"):
                return {"safeValidationStatus": {"lastMasterSyncId": "baseline-000"}}
            return {
                "safeValidationStatus": {
                    "lastMasterSyncId": "failed-sync-id",
                    "lastSyncCompletedAt": "2099-01-01T00:00:00Z",
                    "lastSyncStatus": "FAILED"
                }
            }

        with patch.object(self.runner, "run_adb", side_effect=mock_adb):
            with patch.object(self.runner, "fetch_latest_diagnostic_report", side_effect=mock_report):
                with patch("time.sleep", return_value=None):
                    ok, code = self.runner.execute_validation_sync()
                    self.assertFalse(ok)
                    self.assertEqual(code, EXIT_SYNC_FAILURE)

    def test_state_15_google_upload_fails(self):
        self.runner.mode = "validate"
        mock_xml = '<hierarchy><node resource-id="com.sync.mt5balancesync:id/btn_sync_now" bounds="[100,200][300,400]"/></hierarchy>'
        def mock_adb(args):
            if "cat" in args and "/sdcard/window_dump.xml" in args: return mock_xml
            return ""

        def mock_report(*args, **kwargs):
            if kwargs.get("trigger_export"):
                return {"safeValidationStatus": {"lastMasterSyncId": "baseline-000"}}
            return {
                "safeValidationStatus": {
                    "lastMasterSyncId": "upload-fail-id",
                    "lastSyncCompletedAt": "2099-01-01T00:00:00Z",
                    "lastSyncStatus": "SUCCESS",
                    "lastGoogleUploadStatus": "FAILED",
                    "lastGoogleReadbackStatus": "FAILED",
                    "lastPrimaryRestoreStatus": "SUCCESS"
                }
            }

        with patch.object(self.runner, "run_adb", side_effect=mock_adb):
            with patch.object(self.runner, "fetch_latest_diagnostic_report", side_effect=mock_report):
                with patch("time.sleep", return_value=None):
                    ok, code = self.runner.execute_validation_sync()
                    self.assertFalse(ok)
                    self.assertEqual(code, EXIT_READBACK_FAILURE)

    def test_state_16_readback_missing_new_sync(self):
        self.runner.mode = "validate"
        mock_xml = '<hierarchy><node resource-id="com.sync.mt5balancesync:id/btn_sync_now" bounds="[100,200][300,400]"/></hierarchy>'
        def mock_adb(args):
            if "cat" in args and "/sdcard/window_dump.xml" in args: return mock_xml
            return ""

        def mock_report(*args, **kwargs):
            if kwargs.get("trigger_export"):
                return {"safeValidationStatus": {"lastMasterSyncId": "baseline-000"}}
            return {
                "safeValidationStatus": {
                    "lastMasterSyncId": "old-sync-id",
                    "lastSyncCompletedAt": "2020-01-01T00:00:00Z",  # Stale timestamp before setup started
                    "lastSyncStatus": "SUCCESS",
                    "lastGoogleUploadStatus": "SUCCESS",
                    "lastGoogleReadbackStatus": "SUCCESS",
                    "lastPrimaryRestoreStatus": "SUCCESS"
                }
            }

        with patch.object(self.runner, "run_adb", side_effect=mock_adb):
            with patch.object(self.runner, "fetch_latest_diagnostic_report", side_effect=mock_report):
                with patch("time.sleep", return_value=None):
                    ok, code = self.runner.execute_validation_sync()
                    self.assertFalse(ok)
                    self.assertEqual(code, EXIT_SYNC_FAILURE)

    def test_state_17_primary_restore_fails(self):
        self.runner.mode = "validate"
        mock_xml = '<hierarchy><node resource-id="com.sync.mt5balancesync:id/btn_sync_now" bounds="[100,200][300,400]"/></hierarchy>'
        def mock_adb(args):
            if "cat" in args and "/sdcard/window_dump.xml" in args: return mock_xml
            return ""

        def mock_report(*args, **kwargs):
            if kwargs.get("trigger_export"):
                return {"safeValidationStatus": {"lastMasterSyncId": "baseline-000"}}
            return {
                "safeValidationStatus": {
                    "lastMasterSyncId": "restore-fail-id",
                    "lastSyncCompletedAt": "2099-01-01T00:00:00Z",
                    "lastSyncStatus": "SUCCESS",
                    "lastGoogleUploadStatus": "SUCCESS",
                    "lastGoogleReadbackStatus": "SUCCESS",
                    "lastPrimaryRestoreStatus": "FAILED"
                }
            }

        with patch.object(self.runner, "run_adb", side_effect=mock_adb):
            with patch.object(self.runner, "fetch_latest_diagnostic_report", side_effect=mock_report):
                with patch("time.sleep", return_value=None):
                    ok, code = self.runner.execute_validation_sync()
                    self.assertFalse(ok)
                    self.assertEqual(code, EXIT_RESTORE_FAILURE)

    def test_state_18_full_success_device_ready(self):
        self.runner.mode = "validate"
        mock_xml = '<hierarchy><node resource-id="com.sync.mt5balancesync:id/btn_sync_now" bounds="[100,200][300,400]"/></hierarchy>'
        def mock_adb(args):
            if "cat" in args and "/sdcard/window_dump.xml" in args: return mock_xml
            return ""

        def mock_report(*args, **kwargs):
            if kwargs.get("trigger_export"):
                return {"safeValidationStatus": {"lastMasterSyncId": "baseline-000"}}
            return {
                "safeValidationStatus": {
                    "lastMasterSyncId": "success-new-sync-id",
                    "lastSyncCompletedAt": "2099-01-01T00:00:00Z",
                    "lastSyncStatus": "SUCCESS",
                    "lastGoogleUploadStatus": "SUCCESS",
                    "lastGoogleReadbackStatus": "SUCCESS",
                    "lastPrimaryRestoreStatus": "SUCCESS",
                    "telemetryRowsWritten": 2,
                    "configuredSpreadsheetId": "PUBLIC_DEMO_SPREADSHEET_ID_000000000000000000",
                    "primaryAccountId": "5056054873",
                    "primaryServer": "MetaQuotes-Demo"
                }
            }

        with patch.object(self.runner, "run_adb", side_effect=mock_adb):
            with patch.object(self.runner, "fetch_latest_diagnostic_report", side_effect=mock_report):
                with patch("time.sleep", return_value=None):
                    ok, code = self.runner.execute_validation_sync()
                    self.assertTrue(ok)
                    self.assertEqual(code, 0)

                    with patch("builtins.open", unittest.mock.mock_open()):
                        ok2, code2 = self.runner.finalize_audit()
                        self.assertTrue(ok2)
                        self.assertEqual(code2, EXIT_DEVICE_READY)

    # ==========================================================================
    # Explicit False-Pass Tests (All 7 required scenarios)
    # ==========================================================================

    def test_false_pass_01_oauth_client_registered_but_user_not_authorized(self):
        """OAUTH client in APK != User authorization in app"""
        # Dumpsys shows oauth client registered
        with patch.object(self.runner, "run_adb", return_value="android.oauth.client.id=valid_client"):
            # App report shows user is NOT authenticated
            with patch.object(self.runner, "fetch_latest_diagnostic_report", return_value={"safeValidationStatus": {"isGoogleAuthorized": False}}):
                ok, code = self.runner.verify_google_auth()
                self.assertFalse(ok, "MUST NOT PASS Google Auth when user is not authorized")
                self.assertEqual(code, EXIT_GOOGLE_AUTH_INCOMPLETE)

    def test_false_pass_02_historical_telemetry_rows_exist_but_no_new_sync(self):
        """Historical rows exist on Google Sheet != Fresh sync executed by THIS run"""
        self.runner.mode = "validate"
        mock_xml = '<hierarchy><node resource-id="com.sync.mt5balancesync:id/btn_sync_now" bounds="[100,200][300,400]"/></hierarchy>'
        # Mock report returning an OLD sync ID from yesterday
        def mock_report(*args, **kwargs):
            return {
                "safeValidationStatus": {
                    "lastMasterSyncId": "historical-tecno-sync-id",
                    "lastSyncCompletedAt": "2026-09-17T00:00:00Z",  # In the past
                    "lastSyncStatus": "SUCCESS",
                    "lastGoogleUploadStatus": "SUCCESS",
                    "lastGoogleReadbackStatus": "SUCCESS",
                    "lastPrimaryRestoreStatus": "SUCCESS"
                }
            }

        with patch.object(self.runner, "run_adb", return_value=mock_xml):
            with patch.object(self.runner, "fetch_latest_diagnostic_report", side_effect=mock_report):
                with patch("time.sleep", return_value=None):
                    ok, code = self.runner.execute_validation_sync()
                    self.assertFalse(ok, "MUST NOT PASS Validation Sync without fresh sync ID generated in current session")
                    self.assertEqual(code, EXIT_SYNC_FAILURE)

    def test_false_pass_03_dashboard_launches_but_shizuku_permission_denied(self):
        """Dashboard launch != Shizuku authorization granted"""
        # Activity starts successfully
        with patch.object(self.runner, "run_adb", return_value="Starting: Intent { cmp=com.sync.mt5balancesync/.ui.MainActivity }"):
            # Diagnostic state confirms permission is DENIED
            with patch.object(self.runner, "fetch_latest_diagnostic_report", return_value={"safeValidationStatus": {"shizukuPermissionGranted": False}}):
                ok, code = self.runner.verify_shizuku_permission()
                self.assertFalse(ok, "MUST NOT PASS Shizuku Authorization merely because dashboard launched")
                self.assertEqual(code, EXIT_ACTION_REQUIRED)

    def test_false_pass_04_sheet_id_in_deployment_profile_but_app_not_configured(self):
        """Sheet ID in JSON file != Sheet configured inside Android app"""
        # JSON has spreadsheetId, but app report shows configuredSpreadsheetId is empty
        with patch.object(self.runner, "run_adb", return_value=""):
            with patch("os.path.isfile", return_value=True):
                with patch("builtins.open", unittest.mock.mock_open(read_data='{"spreadsheetId": "PUBLIC_DEMO_SPREADSHEET_ID_000000000000000000"}')):
                    with patch.object(self.runner, "fetch_latest_diagnostic_report", return_value={"safeValidationStatus": {"configuredSpreadsheetId": ""}}):
                        ok, code = self.runner.import_and_verify_sheet()
                        self.assertFalse(ok, "MUST NOT PASS Sheet Config if app repo does not contain configured sheet")
                        self.assertEqual(code, EXIT_SHEET_VALIDATION_FAILURE)

    def test_false_pass_05_mt5_installed_but_no_accounts(self):
        """MT5 package present != MT5 trading accounts exist"""
        # MT5 package is installed
        with patch.object(self.runner, "run_adb", return_value="package:/data/app/net.metaquotes.metatrader5/base.apk"):
            ok_pkg, _ = self.runner.verify_mt5_installed()
            self.assertTrue(ok_pkg)

            # But zero accounts discovered
            with patch.object(self.runner, "fetch_latest_diagnostic_report", return_value={"safeValidationStatus": {"enabledAccountCount": 0, "primaryAccountId": ""}}):
                ok_acc, code_acc = self.runner.verify_mt5_accounts()
                self.assertFalse(ok_acc, "MUST NOT PASS Accounts if no saved account exists in MT5")
                self.assertEqual(code_acc, EXIT_ACCOUNT_CONFIG_INCOMPLETE)

    def test_false_pass_06_sync_cycle_end_failure(self):
        """SYNC_CYCLE_END status FAILED must block DEVICE READY"""
        self.runner.mode = "validate"
        mock_xml = '<hierarchy><node resource-id="com.sync.mt5balancesync:id/btn_sync_now" bounds="[100,200][300,400]"/></hierarchy>'
        def mock_report(*args, **kwargs):
            if kwargs.get("trigger_export"):
                return {"safeValidationStatus": {"lastMasterSyncId": "baseline-000"}}
            return {
                "safeValidationStatus": {
                    "lastMasterSyncId": "failed-cycle-id",
                    "lastSyncCompletedAt": "2099-01-01T00:00:00Z",
                    "lastSyncStatus": "FAILED"
                }
            }
        with patch.object(self.runner, "run_adb", return_value=mock_xml):
            with patch.object(self.runner, "fetch_latest_diagnostic_report", side_effect=mock_report):
                with patch("time.sleep", return_value=None):
                    ok, code = self.runner.execute_validation_sync()
                    self.assertFalse(ok, "MUST NOT PASS DEVICE READY when SYNC_CYCLE_END status is FAILED")
                    self.assertEqual(code, EXIT_SYNC_FAILURE)

    def test_false_pass_07_primary_not_restored(self):
        """Primary account restore failure must block DEVICE READY"""
        self.runner.mode = "validate"
        mock_xml = '<hierarchy><node resource-id="com.sync.mt5balancesync:id/btn_sync_now" bounds="[100,200][300,400]"/></hierarchy>'
        def mock_report(*args, **kwargs):
            if kwargs.get("trigger_export"):
                return {"safeValidationStatus": {"lastMasterSyncId": "baseline-000"}}
            return {
                "safeValidationStatus": {
                    "lastMasterSyncId": "restore-failed-id",
                    "lastSyncCompletedAt": "2099-01-01T00:00:00Z",
                    "lastSyncStatus": "SUCCESS",
                    "lastGoogleUploadStatus": "SUCCESS",
                    "lastGoogleReadbackStatus": "SUCCESS",
                    "lastPrimaryRestoreStatus": "FAILED"
                }
            }
        with patch.object(self.runner, "run_adb", return_value=mock_xml):
            with patch.object(self.runner, "fetch_latest_diagnostic_report", side_effect=mock_report):
                with patch("time.sleep", return_value=None):
                    ok, code = self.runner.execute_validation_sync()
                    self.assertFalse(ok, "MUST NOT PASS DEVICE READY when primary account restore fails")
                    self.assertEqual(code, EXIT_RESTORE_FAILURE)

if __name__ == "__main__":
    unittest.main()
