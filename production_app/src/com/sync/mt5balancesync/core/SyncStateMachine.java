package com.sync.mt5balancesync.core;

import android.content.Context;

import com.sync.mt5balancesync.bridge.PrivilegedBridge;
import com.sync.mt5balancesync.device.DeviceDiscovery;
import com.sync.mt5balancesync.device.DeviceProfile;
import com.sync.mt5balancesync.diagnostics.AppLogger;
import com.sync.mt5balancesync.google.SheetsRepository;
import com.sync.mt5balancesync.mt5.AccountRepository;
import com.sync.mt5balancesync.mt5.AccountSwitcher;
import com.sync.mt5balancesync.mt5.ConfiguredAccount;
import com.sync.mt5balancesync.mt5.DefaultAccountSwitcher;
import com.sync.mt5balancesync.mt5.MT5BalanceReader;
import com.sync.mt5balancesync.mt5.MT5Controller;
import com.sync.mt5balancesync.mt5.MT5TradeReader;
import com.sync.mt5balancesync.network.ConnectivityMonitor;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Deterministic finite state machine orchestrating the Generalized Multi-Account
 * SYNC NOW transaction with strict precondition and postcondition settlements.
 *
 * Sequence:
 * USER taps SYNC NOW
 * -> generate master syncId
 * -> SYNC_CYCLE_BEGIN
 * -> validate environment / Shizuku / lock state
 * -> foreground MT5
 * -> Account A: verify A, capture balance, capture Trade metrics, parse positions, validate
 * -> Account B: switch semantically, connection gate, verify B, capture balance, capture Trade metrics, parse positions, validate
 * -> restore Account A -> verify Account A restored
 * -> persist complete SyncPayload locally
 * -> Google upload
 * -> SYNC_CYCLE_END
 */
public class SyncStateMachine {

    public interface StateListener {
        void onStateChanged(State state, String message);
        void onTransactionCompleted(SyncPayload payload);
        void onTransactionFailed(SyncPayload payload, ErrorCode code, String message);
    }

    private final Context context;
    private final PrivilegedBridge bridge;
    private final MT5Controller mt5Controller;
    private final AccountRepository accountRepo;
    private final AccountSwitcher accountSwitcher;
    private final SheetsRepository sheetsRepo;
    private final AppLogger logger;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private volatile boolean isRunning = false;

    public SyncStateMachine(Context context, PrivilegedBridge bridge) {
        this.context = context.getApplicationContext();
        this.bridge = bridge;
        this.accountRepo = new AccountRepository(context);
        this.sheetsRepo = new SheetsRepository(context);
        this.logger = AppLogger.getInstance(context);
        DeviceProfile profile = DeviceDiscovery.discoverDevice(context, bridge);
        this.mt5Controller = new MT5Controller(bridge, profile.mt5Package);
        this.accountSwitcher = new DefaultAccountSwitcher(bridge, mt5Controller, accountRepo);
    }

    public synchronized boolean isRunning() {
        return isRunning;
    }

    public void executeSyncNow(StateListener listener) {
        if (isRunning) {
            if (listener != null) {
                listener.onTransactionFailed(null, ErrorCode.UNKNOWN_DEVICE_BEHAVIOR, "A sync transaction is already in progress.");
            }
            return;
        }

        isRunning = true;
        executor.execute(() -> runInternal(listener));
    }

    private void runInternal(StateListener listener) {
        String masterSyncId = UUID.randomUUID().toString();
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
        String timestampIso = sdf.format(new Date());

        DeviceProfile profile = DeviceDiscovery.discoverDevice(context, bridge);
        SyncPayload payload = new SyncPayload(masterSyncId, profile.deviceId, timestampIso);
        State currentState = State.IDLE;

        try {
            logger.logCycleBegin(masterSyncId);

            // STATE 1: ENVIRONMENT_CHECK
            currentState = State.ENVIRONMENT_CHECK;
            notifyState(listener, masterSyncId, currentState, "Validating environment prerequisites...");
            if (!profile.mt5Installed) {
                fail(listener, payload, currentState, ErrorCode.MT5_NOT_INSTALLED, "MetaTrader 5 is not installed on this device.");
                return;
            }

            // STATE 2: SHIZUKU_CHECK
            currentState = State.SHIZUKU_CHECK;
            notifyState(listener, masterSyncId, currentState, "Checking Shizuku privilege bridge...");
            if (!bridge.isInstalled()) {
                fail(listener, payload, currentState, ErrorCode.SHIZUKU_NOT_INSTALLED, "Shizuku application is not installed.");
                return;
            }
            if (!bridge.isRunning()) {
                fail(listener, payload, currentState, ErrorCode.SHIZUKU_NOT_RUNNING, "Shizuku service is not running.");
                return;
            }
            if (!bridge.hasPermission()) {
                fail(listener, payload, currentState, ErrorCode.SHIZUKU_PERMISSION_DENIED, "Shizuku permission has not been granted.");
                return;
            }

            // STATE 3: DEVICE_LOCK_CHECK
            currentState = State.DEVICE_LOCK_CHECK;
            notifyState(listener, masterSyncId, currentState, "Checking screen lock status...");
            android.app.KeyguardManager km = (android.app.KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null && km.isKeyguardLocked()) {
                fail(listener, payload, currentState, ErrorCode.DEVICE_LOCKED, "Device is locked with secure lockscreen. Please unlock first.");
                return;
            }

            // STATE 4: WAKE_DEVICE
            currentState = State.WAKE_DEVICE;
            notifyState(listener, masterSyncId, currentState, "Ensuring display is awake...");
            if (bridge.getScreenState() != PrivilegedBridge.PowerState.AWAKE) {
                bridge.wakeScreen();
                Thread.sleep(800);
            }
            if (km != null && km.isKeyguardLocked()) {
                fail(listener, payload, currentState, ErrorCode.DEVICE_LOCKED, "Device is locked with secure lockscreen. Please unlock first.");
                return;
            }

            // STATE 5: OPEN_MT5
            currentState = State.OPEN_MT5;
            notifyState(listener, masterSyncId, currentState, "Foregrounding MetaTrader 5...");
            if (!mt5Controller.ensureForeground()) {
                fail(listener, payload, currentState, ErrorCode.MT5_LAUNCH_FAILED, "Failed to launch MetaTrader 5.");
                return;
            }

            // STATE 6: WAIT_MT5
            currentState = State.WAIT_MT5;
            notifyState(listener, masterSyncId, currentState, "Waiting for MT5 interface to settle...");
            long startWait = System.currentTimeMillis();
            boolean mt5Ready = false;
            while (System.currentTimeMillis() - startWait < 15000) {
                String dump = bridge.dumpUiHierarchy();
                if (dump != null && dump.contains("net.metaquotes.metatrader5")) {
                    mt5Ready = true;
                    break;
                }
                Thread.sleep(1000);
            }
            if (!mt5Ready) {
                fail(listener, payload, currentState, ErrorCode.UI_STATE_TIMEOUT, "Timed out waiting for MetaTrader 5 UI to render.");
                return;
            }

            // STATE 7: DISCOVER_ACCOUNTS
            currentState = State.VERIFY_MT5_STATE;
            notifyState(listener, masterSyncId, currentState, "Discovering accounts configured for sync...");
            List<ConfiguredAccount> accountsToSync = accountRepo.getEnabledAccounts();
            if (accountsToSync.isEmpty()) {
                // Discover dynamically from MT5
                accountsToSync = mt5Controller.discoverAllSavedAccounts();
                if (!accountsToSync.isEmpty()) {
                    // Mark first discovered as primary
                    accountsToSync.get(0).primary = true;
                    accountRepo.setAccounts(accountsToSync);
                }
            }

            if (accountsToSync.isEmpty()) {
                fail(listener, payload, currentState, ErrorCode.CONFIGURED_ACCOUNT_NOT_FOUND, "No saved trading accounts found in MetaTrader 5.");
                return;
            }

            ConfiguredAccount primaryAccount = accountRepo.getPrimaryAccount();

            // Loop through each configured account
            for (ConfiguredAccount targetAccount : accountsToSync) {
                notifyState(listener, masterSyncId, State.VERIFY_ACCOUNT, "Processing account: " + targetAccount.loginNumber + " (" + targetAccount.server + ")");

                // Switch to target account if not already active
                AccountSwitcher.SwitchResult switchResult = accountSwitcher.switchAccount(targetAccount);
                if (!switchResult.success) {
                    AccountSnapshot failedSnapshot = new AccountSnapshot(
                            masterSyncId, profile.deviceId, timestampIso,
                            targetAccount.loginNumber, targetAccount.server, targetAccount.displayName,
                            0.0, 0.0, null, 0.0, null, 0, null, "USD", "FAILED"
                    );
                    failedSnapshot.failureReason = switchResult.message;
                    payload.addAccountSnapshot(failedSnapshot);
                    logger.log(masterSyncId, State.ERROR, "ACCOUNT_SWITCH_FAILED", switchResult.errorCode.name(),
                            "Failed to switch to " + targetAccount.loginNumber + ": " + switchResult.message);
                    continue; // Continue to next account
                }

                // Read balance from Accounts screen
                MT5BalanceReader.AccountExtractionResult balResult = mt5Controller.readActiveBalance(targetAccount);
                double balance = balResult.success ? balResult.balance.amount : 0.0;
                String currency = (balResult.success && !balResult.balance.currency.isEmpty()) ? balResult.balance.currency : "USD";

                // Navigate to Trade Screen and read metrics & positions
                notifyState(listener, masterSyncId, State.READ_BALANCE, "Reading Trade metrics for " + targetAccount.loginNumber);
                MT5TradeReader.TradeExtractionResult tradeResult = mt5Controller.readTradeMetrics(targetAccount, masterSyncId, profile.deviceId, timestampIso);

                if (tradeResult.success && tradeResult.snapshot != null) {
                    AccountSnapshot snap = tradeResult.snapshot;
                    if (balResult.success && balResult.balance.isValid) {
                        snap.balance = balResult.balance.amount;
                        snap.currency = currency;
                    }
                    payload.addAccountSnapshot(snap);
                    logger.log(masterSyncId, State.READ_BALANCE, "ACCOUNT_SNAPSHOT_CAPTURED", "PASS",
                            targetAccount.loginNumber + " Balance=" + snap.balance + " Equity=" + snap.equity + " Trades=" + snap.openTradeCount);
                } else {
                    if (tradeResult.errorCode == ErrorCode.POSITION_METRIC_INCOMPLETE) {
                        logger.log(masterSyncId, State.ERROR, "POSITION_METRIC_INCOMPLETE", "FAIL",
                                "Incomplete position metric for " + targetAccount.loginNumber + ": " + tradeResult.message);
                        AccountSnapshot failedSnap = new AccountSnapshot(
                                masterSyncId, profile.deviceId, timestampIso,
                                targetAccount.loginNumber, targetAccount.server, targetAccount.displayName,
                                balance, balance, null, balance, null, 0, null, currency, "FAILED"
                        );
                        failedSnap.failureReason = "POSITION_METRIC_INCOMPLETE: " + tradeResult.message;
                        payload.addAccountSnapshot(failedSnap);
                    } else {
                        // Fall back to basic balance snapshot if Trade screen couldn't be read
                        AccountSnapshot snap = new AccountSnapshot(
                                masterSyncId, profile.deviceId, timestampIso,
                                targetAccount.loginNumber, targetAccount.server, targetAccount.displayName,
                                balance, balance, null, balance, null, 0, 0.0, currency,
                                balResult.success ? "SUCCESS" : "FAILED"
                        );
                        if (!balResult.success) snap.failureReason = balResult.message;
                        payload.addAccountSnapshot(snap);
                    }
                }
            }

            // RESTORE PRIMARY ACCOUNT
            boolean restoreSuccess = true;
            if (primaryAccount != null) {
                notifyState(listener, masterSyncId, State.NAVIGATE_TO_BALANCE_STATE, "Restoring primary account " + primaryAccount.loginNumber);
                AccountSwitcher.SwitchResult restoreRes = accountSwitcher.restorePreferredAccount();
                if (!restoreRes.success) {
                    restoreSuccess = false;
                    logger.log(masterSyncId, State.ERROR, "PRIMARY_RESTORE_FAILED", restoreRes.errorCode.name(), restoreRes.message);
                }
            }

            // DETERMINE OVERALL STATUS
            if (!restoreSuccess) {
                payload.overallStatus = "FAILED";
                payload.errorCode = ErrorCode.ACCOUNT_SWITCH_FAILED;
                payload.errorMessage = "Failed to restore primary account at end of transaction";
            } else {
                int successCount = 0;
                for (AccountSnapshot s : payload.accountSnapshots) {
                    if ("SUCCESS".equals(s.status) || "NO_OPEN_POSITIONS".equals(s.status)) {
                        successCount++;
                    }
                }

                if (successCount == payload.accountSnapshots.size() && !payload.accountSnapshots.isEmpty()) {
                    payload.overallStatus = "SUCCESS";
                    payload.errorCode = ErrorCode.NONE;
                } else if (successCount > 0) {
                    payload.overallStatus = "PARTIAL";
                    payload.errorCode = ErrorCode.NONE;
                } else {
                    payload.overallStatus = "FAILED";
                    payload.errorCode = ErrorCode.ACCOUNT_SWITCH_FAILED;
                }
            }

            // ATOMIC LOCAL PERSISTENCE BEFORE GOOGLE UPLOAD
            notifyState(listener, masterSyncId, State.CREATE_TRANSACTION, "Persisting sync payload locally...");
            payload.persistLocally(context);

            // GOOGLE SHEETS UPLOAD
            notifyState(listener, masterSyncId, State.SYNC_GOOGLE, "Uploading records to Google Sheets...");
            SheetsRepository.UploadResult uploadRes = sheetsRepo.syncPayload(payload);

            int telemetryCount = 0;
            for (AccountSnapshot s : payload.accountSnapshots) {
                telemetryCount += s.toOpenPositionTelemetryRows().size();
            }

            boolean readbackSuccess = false;
            if (uploadRes.success) {
                com.sync.mt5balancesync.google.GoogleAuthManager authManager = new com.sync.mt5balancesync.google.GoogleAuthManager(context);
                String token = authManager.getOrRefreshToken();
                readbackSuccess = sheetsRepo.hasSyncId(authManager.getSpreadsheetId(), SheetsRepository.TAB_OPEN_POSITION_TELEMETRY, masterSyncId, token);
            }

            // Record safe validation status
            android.content.SharedPreferences statusPrefs = context.getSharedPreferences("mt5_sync_status_prefs", Context.MODE_PRIVATE);
            statusPrefs.edit()
                    .putString("lastMasterSyncId", masterSyncId)
                    .putString("lastSyncStatus", payload.overallStatus)
                    .putString("lastGoogleUploadStatus", uploadRes.status)
                    .putString("lastGoogleReadbackStatus", readbackSuccess ? "SUCCESS" : (uploadRes.success ? "FAILED" : "SKIPPED"))
                    .putString("lastPrimaryRestoreStatus", restoreSuccess ? "SUCCESS" : "FAILED")
                    .putInt("telemetryRowsWritten", telemetryCount)
                    .putInt("enabledAccountCount", payload.accountSnapshots.size())
                    .putString("lastSyncCompletedAt", timestampIso)
                    .apply();

            // Also auto-export updated sanitized diagnostic report so latest status is immediately available
            com.sync.mt5balancesync.diagnostics.DiagnosticExporter.exportSanitizedReport(context, bridge);

            // COMPLETE
            currentState = State.COMPLETE;
            logger.logCycleEnd(masterSyncId, payload.overallStatus);

            // Bring MainActivity back to foreground after sync
            bringAppToFront();

            if (listener != null) {
                listener.onTransactionCompleted(payload);
            }

        } catch (Throwable t) {
            fail(listener, payload, currentState, ErrorCode.UNKNOWN_DEVICE_BEHAVIOR, "Exception during sync: " + t.getMessage());
        } finally {
            isRunning = false;
        }
    }

    private void bringAppToFront() {
        try {
            android.content.Intent returnIntent = new android.content.Intent(context, com.sync.mt5balancesync.ui.MainActivity.class);
            returnIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
            context.startActivity(returnIntent);
        } catch (Throwable ignored) {}
    }

    private void notifyState(StateListener listener, String syncId, State state, String msg) {
        logger.log(syncId, state, "STATE_CHANGE", "PASS", msg);
        if (listener != null) {
            listener.onStateChanged(state, msg);
        }
    }

    private void fail(StateListener listener, SyncPayload payload, State state, ErrorCode code, String msg) {
        payload.overallStatus = "FAILED";
        payload.errorCode = code;
        payload.errorMessage = msg != null ? msg : "";
        payload.persistLocally(context);

        android.content.SharedPreferences statusPrefs = context.getSharedPreferences("mt5_sync_status_prefs", Context.MODE_PRIVATE);
        statusPrefs.edit()
                .putString("lastMasterSyncId", payload.syncId)
                .putString("lastSyncStatus", "FAILED")
                .putString("lastGoogleUploadStatus", "SKIPPED")
                .putString("lastGoogleReadbackStatus", "SKIPPED")
                .putString("lastPrimaryRestoreStatus", "UNKNOWN")
                .putInt("telemetryRowsWritten", 0)
                .putString("lastSyncCompletedAt", payload.timestampIso)
                .apply();

        com.sync.mt5balancesync.diagnostics.DiagnosticExporter.exportSanitizedReport(context, bridge);

        logger.log(payload.syncId, State.ERROR, "SYNC_FAILED", code.name(), msg);
        logger.logCycleEnd(payload.syncId, "FAILED");

        bringAppToFront();

        if (listener != null) {
            listener.onTransactionFailed(payload, code, msg);
        }
    }
}
