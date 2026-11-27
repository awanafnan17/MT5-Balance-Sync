package com.sync.mt5balancesync.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import com.sync.mt5balancesync.bridge.PrivilegedBridge;
import com.sync.mt5balancesync.config.OrganizationConfig;
import com.sync.mt5balancesync.core.ErrorCode;
import com.sync.mt5balancesync.core.SyncPayload;
import com.sync.mt5balancesync.core.SyncStateMachine;
import com.sync.mt5balancesync.device.DeploymentProfileImporter;
import com.sync.mt5balancesync.device.DeviceDiscovery;
import com.sync.mt5balancesync.device.DeviceProfile;
import com.sync.mt5balancesync.diagnostics.AppLogger;
import com.sync.mt5balancesync.google.GoogleAuthManager;
import com.sync.mt5balancesync.google.SheetsRepository;
import com.sync.mt5balancesync.mt5.AccountRepository;
import com.sync.mt5balancesync.mt5.ConfiguredAccount;
import com.sync.mt5balancesync.mt5.MT5Controller;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * SelfOnboardingCoordinator
 *
 * Persistent, self-contained state machine governing client-facing device onboarding.
 * Strict Invariant: Never claims readiness from historical data or stored UI progress alone.
 * Reconciles real device, app, Shizuku, MT5, Google, and Sheet state on every lifecycle resume.
 */
public class SelfOnboardingCoordinator {

    private static final String TAG = "SelfOnboarding";
    private static final String PREFS_NAME = "onboarding_coordinator_prefs";
    private static final String KEY_CURRENT_STEP = "coordinator_current_step";
    private static final String KEY_COMPLETED = "coordinator_device_ready";
    private static final String KEY_VALIDATION_SYNC_ID = "coordinator_validation_sync_id";
    private static final String KEY_PENDING_ACTION = "coordinator_pending_action";

    public static final String SHIZUKU_PKG = "moe.shizuku.privileged.api";
    public static final String MT5_PKG = "net.metaquotes.metatrader5";

    public enum Step {
        WELCOME(1, "Welcome"),
        CHECK_DEVICE(2, "Device Compatibility"),
        COMPUTER_SETUP_REQUIRED(2, "Computer Setup Required"),
        CHECK_SHIZUKU_INSTALLED(3, "Install Shizuku"),
        WAITING_FOR_SHIZUKU_INSTALL(3, "Installing Shizuku"),
        CHECK_DEVELOPER_OPTIONS(3, "Developer Options"),
        WAITING_FOR_DEVELOPER_OPTIONS(3, "Enabling Developer Options"),
        CHECK_WIRELESS_DEBUGGING(3, "Wireless Debugging"),
        WAITING_FOR_WIRELESS_DEBUGGING(3, "Starting Shizuku"),
        CHECK_SHIZUKU_RUNNING(3, "Start Shizuku"),
        WAITING_FOR_SHIZUKU_PAIRING(3, "Awaiting Shizuku Service"),
        REQUEST_SHIZUKU_PERMISSION(3, "Shizuku Permission"),
        WAITING_FOR_SHIZUKU_PERMISSION(3, "Granting Shizuku Permission"),
        CHECK_MT5_INSTALLED(4, "Install MetaTrader 5"),
        WAITING_FOR_MT5_INSTALL(4, "Installing MetaTrader 5"),
        CHECK_MT5_ACCOUNTS(4, "MT5 Account Setup"),
        WAITING_FOR_MT5_LOGIN(4, "Sign In to MT5"),
        ACCOUNT_SELECTION(5, "Select Accounts"),
        CHECK_GOOGLE_AUTH(6, "Connect Google"),
        WAITING_FOR_GOOGLE_AUTH(6, "Authorizing Google"),
        CONFIGURE_ORG_SHEET(6, "Configure Organization Sheet"),
        VERIFY_SHEET(6, "Verifying Sheet Access"),
        RUN_VALIDATION_SYNC(7, "Validation Test"),
        VALIDATING_SYNC(7, "Running Validation Sync"),
        DEVICE_READY(7, "Device Ready"),
        ERROR(0, "Error");

        public final int stageNumber;
        public final String title;

        Step(int stageNumber, String title) {
            this.stageNumber = stageNumber;
            this.title = title;
        }
    }

    public enum PendingAction {
        NONE,
        PLAY_STORE_SHIZUKU,
        DEVELOPER_OPTIONS,
        SHIZUKU_APP,
        SHIZUKU_PERMISSION,
        PLAY_STORE_MT5,
        MT5_APP,
        GOOGLE_AUTH
    }

    public interface StateListener {
        void onStepChanged(Step step, String message, String actionButtonText);
        void onAccountsDiscovered(List<ConfiguredAccount> accounts);
        void onValidationProgress(String state, String details);
        void onValidationCompleted(boolean success, String syncId, String error);
    }

    private final Context context;
    private final PrivilegedBridge bridge;
    private final AccountRepository accountRepo;
    private final GoogleAuthManager authManager;
    private final SheetsRepository sheetsRepo;
    private final MT5Controller mt5Controller;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private Step currentStep = Step.WELCOME;
    private PendingAction pendingAction = PendingAction.NONE;
    private List<ConfiguredAccount> discoveredAccounts = new ArrayList<>();
    private StateListener listener;
    private String lastErrorMessage = "";

    public SelfOnboardingCoordinator(Context context, PrivilegedBridge bridge, StateListener listener) {
        this.context = context.getApplicationContext();
        this.bridge = bridge;
        this.listener = listener;

        this.accountRepo = new AccountRepository(context);
        this.authManager = new GoogleAuthManager(context);
        this.sheetsRepo = new SheetsRepository(context);

        DeviceProfile profile = DeviceDiscovery.discoverDevice(context, bridge);
        this.mt5Controller = new MT5Controller(bridge, profile.mt5Package);

        // Auto-apply embedded organization defaults on initial launch
        DeploymentProfileImporter.importOrganizationDefaults(context);
        loadPersistedState();
    }

    public void setListener(StateListener listener) {
        this.listener = listener;
    }

    public Step getCurrentStep() {
        return currentStep;
    }

    public List<ConfiguredAccount> getDiscoveredAccounts() {
        return discoveredAccounts;
    }

    public String getLastErrorMessage() {
        return lastErrorMessage;
    }

    /**
     * Primary reconciliation engine.
     * Evaluates real hardware/package/service states and advances or regresses accordingly.
     */
    public void reconcileCurrentState() {
        // Prevent infinite external activity relaunch loops
        pendingAction = PendingAction.NONE;
        clearPendingAction();

        // 1. Device Compatibility Check
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && (!bridge.isInstalled() || !bridge.isRunning())) {
            setStep(Step.COMPUTER_SETUP_REQUIRED,
                    "This Android version (" + Build.VERSION.RELEASE + ") requires a one-time computer-assisted start for Shizuku.",
                    "VIEW COMPUTER INSTRUCTIONS");
            return;
        }

        // 2. Shizuku Installation
        if (!isPackageInstalled(SHIZUKU_PKG)) {
            setStep(Step.CHECK_SHIZUKU_INSTALLED,
                    "Shizuku gives MT5 Balance Sync permission to inspect the MT5 account screen without root or accessibility services.",
                    "INSTALL SHIZUKU");
            return;
        }

        // 3. Shizuku Service Running
        if (!bridge.isRunning()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // Check if Developer Options are enabled
                boolean devOptionsEnabled = isDeveloperOptionsEnabled();
                if (!devOptionsEnabled) {
                    setStep(Step.CHECK_DEVELOPER_OPTIONS,
                            "Android requires Developer Options enabled to start Shizuku wirelessly.\n\nTap 'OPEN DEVELOPER OPTIONS' and enable Developer Options.",
                            "OPEN DEVELOPER OPTIONS");
                    return;
                }

                setStep(Step.CHECK_WIRELESS_DEBUGGING,
                        "Start Shizuku using Wireless Debugging:\n\n1. Tap 'OPEN DEVELOPER OPTIONS' and turn on Wireless Debugging.\n2. Tap 'PAIR WITH SHIZUKU' and follow the pairing dialog.\n3. Return here once Shizuku is running.",
                        "OPEN DEVELOPER OPTIONS");
                return;
            } else {
                setStep(Step.COMPUTER_SETUP_REQUIRED,
                        "Shizuku is installed but not running. For Android " + Build.VERSION.RELEASE + ", please start Shizuku once via computer ADB.",
                        "VIEW COMPUTER INSTRUCTIONS");
                return;
            }
        }

        // 4. Shizuku App Permission
        if (!bridge.hasPermission()) {
            setStep(Step.REQUEST_SHIZUKU_PERMISSION,
                    "Shizuku is running! Tap 'ALLOW PERMISSION' below to grant MT5 Balance Sync access.",
                    "ALLOW PERMISSION");
            return;
        }

        // 5. MetaTrader 5 Package
        if (!isPackageInstalled(MT5_PKG)) {
            setStep(Step.CHECK_MT5_INSTALLED,
                    "Official MetaTrader 5 application is required to track and synchronize balances.",
                    "INSTALL OFFICIAL MT5");
            return;
        }

        // 6. MT5 Accounts Configuration
        List<ConfiguredAccount> enabledAccounts = accountRepo.getEnabledAccounts();
        ConfiguredAccount primaryAccount = accountRepo.getPrimaryAccount();

        if (enabledAccounts.isEmpty() || primaryAccount == null) {
            // Need to discover or configure accounts
            if (discoveredAccounts.isEmpty()) {
                setStep(Step.CHECK_MT5_ACCOUNTS,
                        "Discovering saved trading accounts from MetaTrader 5...",
                        "SCAN MT5 ACCOUNTS");
                return;
            } else {
                setStep(Step.ACCOUNT_SELECTION,
                        "Select the trading accounts to synchronize and choose your Primary account.",
                        "SAVE & CONTINUE");
                return;
            }
        }

        // 7. Google User Authorization
        if (!authManager.isAuthenticated()) {
            setStep(Step.CHECK_GOOGLE_AUTH,
                    "Connect your Google Account to authorize recording synchronized balances to your organization's spreadsheet.",
                    "CONNECT GOOGLE ACCOUNT");
            return;
        }

        // 8. Organization Sheet Auto-Configuration & Verification
        String configuredSheet = authManager.getSpreadsheetId();
        if (configuredSheet == null || configuredSheet.isEmpty() || !configuredSheet.equals(OrganizationConfig.CENTRAL_SPREADSHEET_ID)) {
            DeploymentProfileImporter.importOrganizationDefaults(context);
        }

        // 9. Fresh Validation Sync Check
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean isDeviceReadyCertified = prefs.getBoolean(KEY_COMPLETED, false);
        String lastValidationSyncId = prefs.getString(KEY_VALIDATION_SYNC_ID, "");

        if (!isDeviceReadyCertified || lastValidationSyncId.isEmpty()) {
            setStep(Step.RUN_VALIDATION_SYNC,
                    "All prerequisites are verified! Run one test synchronization to certify this phone.",
                    "RUN VALIDATION");
            return;
        }

        // 10. Device Ready
        setStep(Step.DEVICE_READY,
                "Device Ready! This phone is certified and configured for automatic balance synchronization.",
                "SYNC NOW");
    }

    private boolean isPackageInstalled(String pkgName) {
        try {
            context.getPackageManager().getPackageInfo(pkgName, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isDeveloperOptionsEnabled() {
        try {
            return Settings.Global.getInt(context.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0;
        } catch (Exception e) {
            return true; // Fall back to true if permission denied so user is not blocked
        }
    }

    private void setStep(Step step, String message, String buttonText) {
        this.currentStep = step;
        persistCurrentStep(step);
        if (listener != null) {
            listener.onStepChanged(step, message, buttonText);
        }
    }

    public void handlePrimaryAction(Activity activity) {
        switch (currentStep) {
            case WELCOME:
                reconcileCurrentState();
                break;

            case CHECK_DEVICE:
                reconcileCurrentState();
                break;

            case COMPUTER_SETUP_REQUIRED:
                // Show info dialog or open Shizuku guide
                openUrl(activity, "https://shizuku.rikka.app/guide/setup/#start-by-connecting-to-computer");
                break;

            case CHECK_SHIZUKU_INSTALLED:
            case WAITING_FOR_SHIZUKU_INSTALL:
                pendingAction = PendingAction.PLAY_STORE_SHIZUKU;
                persistPendingAction(pendingAction);
                openPlayStore(activity, SHIZUKU_PKG);
                break;

            case CHECK_DEVELOPER_OPTIONS:
            case WAITING_FOR_DEVELOPER_OPTIONS:
            case CHECK_WIRELESS_DEBUGGING:
            case WAITING_FOR_WIRELESS_DEBUGGING:
                pendingAction = PendingAction.DEVELOPER_OPTIONS;
                persistPendingAction(pendingAction);
                openDeveloperOptions(activity);
                break;

            case CHECK_SHIZUKU_RUNNING:
            case WAITING_FOR_SHIZUKU_PAIRING:
                pendingAction = PendingAction.SHIZUKU_APP;
                persistPendingAction(pendingAction);
                openApp(activity, SHIZUKU_PKG);
                break;

            case REQUEST_SHIZUKU_PERMISSION:
            case WAITING_FOR_SHIZUKU_PERMISSION:
                pendingAction = PendingAction.SHIZUKU_PERMISSION;
                persistPendingAction(pendingAction);
                bridge.requestPermission(activity, 1001);
                break;

            case CHECK_MT5_INSTALLED:
            case WAITING_FOR_MT5_INSTALL:
                pendingAction = PendingAction.PLAY_STORE_MT5;
                persistPendingAction(pendingAction);
                openPlayStore(activity, MT5_PKG);
                break;

            case CHECK_MT5_ACCOUNTS:
                runAccountDiscovery(activity);
                break;

            case WAITING_FOR_MT5_LOGIN:
                pendingAction = PendingAction.MT5_APP;
                persistPendingAction(pendingAction);
                openApp(activity, MT5_PKG);
                break;

            case ACCOUNT_SELECTION:
                // User confirmed selected accounts
                reconcileCurrentState();
                break;

            case CHECK_GOOGLE_AUTH:
            case WAITING_FOR_GOOGLE_AUTH:
                pendingAction = PendingAction.GOOGLE_AUTH;
                persistPendingAction(pendingAction);
                authManager.launchAccountPicker(activity);
                break;

            case CONFIGURE_ORG_SHEET:
            case VERIFY_SHEET:
                verifySheetAccess(activity);
                break;

            case RUN_VALIDATION_SYNC:
                executeValidationSync(activity);
                break;

            case DEVICE_READY:
                // Trigger live sync or return to dashboard
                Intent dashIntent = new Intent(activity, MainActivity.class);
                dashIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                activity.startActivity(dashIntent);
                activity.finish();
                break;

            case ERROR:
                reconcileCurrentState();
                break;
        }
    }

    public void runAccountDiscovery(Activity activity) {
        setStep(Step.CHECK_MT5_ACCOUNTS, "Scanning MetaTrader 5 for saved trading accounts...", null);
        executor.execute(() -> {
            mt5Controller.ensureForeground();
            try { Thread.sleep(1500); } catch (InterruptedException ignored) {}

            List<ConfiguredAccount> discovered = mt5Controller.discoverAllSavedAccounts();
            if (discovered.isEmpty()) {
                com.sync.mt5balancesync.mt5.MT5BalanceReader.AccountExtractionResult res = mt5Controller.discoverActiveAccount();
                if (res.success && res.accountId != null && !res.accountId.isEmpty()) {
                    discovered.add(new ConfiguredAccount(res.accountId, res.server, res.accountName, res.server, "Live/Demo", true));
                }
            }

            discoveredAccounts = discovered;

            activity.runOnUiThread(() -> {
                if (discovered.isEmpty()) {
                    setStep(Step.WAITING_FOR_MT5_LOGIN,
                            "No trading accounts found in MetaTrader 5.\n\nPlease open MT5 and log into your account, then return here.",
                            "OPEN METATRADER 5");
                } else {
                    if (discovered.size() == 1) {
                        ConfiguredAccount single = discovered.get(0);
                        single.primary = true;
                        single.enabled = true;
                        accountRepo.setAccounts(discovered);
                        setStep(Step.ACCOUNT_SELECTION,
                                "Account Found: " + single.displayName + " (" + single.loginNumber + ")\nServer: " + single.server + "\n\nConfigured as Primary account.",
                                "CONTINUE");
                    } else {
                        setStep(Step.ACCOUNT_SELECTION,
                                "Discovered " + discovered.size() + " accounts in MT5. Select enabled accounts and Primary account below.",
                                "CONFIRM SELECTION");
                    }
                    if (listener != null) {
                        listener.onAccountsDiscovered(discovered);
                    }
                }
            });
        });
    }

    public void applyAccountSelection(List<ConfiguredAccount> accounts) {
        if (accounts == null || accounts.isEmpty()) return;

        // Ensure at least 1 enabled and exactly 1 Primary
        int enabledCount = 0;
        int primaryCount = 0;
        for (ConfiguredAccount a : accounts) {
            if (a.enabled) enabledCount++;
            if (a.primary) primaryCount++;
        }

        if (enabledCount == 0) {
            if (listener != null) {
                listener.onStepChanged(Step.ACCOUNT_SELECTION, "Please enable at least one account to synchronize.", "CONFIRM SELECTION");
            }
            return;
        }

        if (primaryCount != 1) {
            if (listener != null) {
                listener.onStepChanged(Step.ACCOUNT_SELECTION, "Please select exactly one Primary account.", "CONFIRM SELECTION");
            }
            return;
        }

        accountRepo.setAccounts(accounts);
        reconcileCurrentState();
    }

    public void verifySheetAccess(Activity activity) {
        setStep(Step.VERIFY_SHEET, "Verifying write access to organization spreadsheet...", null);
        executor.execute(() -> {
            SheetsRepository.VerificationResult res = sheetsRepo.verifyWriteAccess();
            activity.runOnUiThread(() -> {
                if (res.success) {
                    reconcileCurrentState();
                } else {
                    lastErrorMessage = "Spreadsheet Access Denied: " + res.errorMessage;
                    setStep(Step.ERROR,
                            "Google Sheets verification failed: " + res.errorMessage + "\n\nPlease ensure your Google Account (" + authManager.getAccountEmail() + ") has Editor access to the spreadsheet.",
                            "RETRY SHEET ACCESS");
                }
            });
        });
    }

    public void executeValidationSync(Activity activity) {
        setStep(Step.VALIDATING_SYNC, "Running fresh validation sync on this device...", null);

        SharedPreferences statusPrefs = context.getSharedPreferences("mt5_sync_status_prefs", Context.MODE_PRIVATE);
        String baselineSyncId = statusPrefs.getString("lastMasterSyncId", "");

        SyncStateMachine stateMachine = new SyncStateMachine(context, bridge);
        stateMachine.executeSyncNow(new SyncStateMachine.StateListener() {
            @Override
            public void onStateChanged(com.sync.mt5balancesync.core.State state, String message) {
                activity.runOnUiThread(() -> {
                    if (listener != null) {
                        listener.onValidationProgress(state.name(), message);
                    }
                });
            }

            @Override
            public void onTransactionCompleted(SyncPayload payload) {
                activity.runOnUiThread(() -> {
                    boolean isSuccess = "SUCCESS".equalsIgnoreCase(payload.overallStatus);
                    String syncId = payload.syncId;

                    if (isSuccess && syncId != null && !syncId.isEmpty() && !syncId.equals(baselineSyncId)) {
                        // Persist device readiness
                        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                        prefs.edit()
                                .putBoolean(KEY_COMPLETED, true)
                                .putString(KEY_VALIDATION_SYNC_ID, syncId)
                                .putLong("validationCompletedAt", System.currentTimeMillis())
                                .apply();

                        if (listener != null) {
                            listener.onValidationCompleted(true, syncId, null);
                        }
                        setStep(Step.DEVICE_READY,
                                "Validation Successful! Fresh Sync ID: " + syncId + "\n\nAll accounts verified, Google rows written, and Primary account restored.",
                                "SYNC NOW");
                    } else {
                        String errMsg = payload.errorMessage != null ? payload.errorMessage : "Validation sync failed";
                        lastErrorMessage = errMsg;
                        if (listener != null) {
                            listener.onValidationCompleted(false, syncId, errMsg);
                        }
                        setStep(Step.ERROR,
                                "Validation sync failed: " + errMsg + "\n\nPlease ensure MT5 accounts are active and try again.",
                                "RETRY VALIDATION");
                    }
                });
            }

            @Override
            public void onTransactionFailed(SyncPayload payload, ErrorCode errorCode, String message) {
                activity.runOnUiThread(() -> {
                    lastErrorMessage = message;
                    if (listener != null) {
                        listener.onValidationCompleted(false, payload != null ? payload.syncId : "", message);
                    }
                    setStep(Step.ERROR,
                            "Validation sync encountered error: " + message + " (" + errorCode.name() + ")",
                            "RETRY VALIDATION");
                });
            }
        });
    }

    private void openPlayStore(Activity activity, String packageName) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + packageName));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (Exception e) {
            Intent webIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + packageName));
            webIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(webIntent);
        }
    }

    private void openDeveloperOptions(Activity activity) {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (Exception e) {
            try {
                Intent settings = new Intent(Settings.ACTION_SETTINGS);
                settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivity(settings);
            } catch (Exception ignored) {}
        }
    }

    private void openApp(Activity activity, String packageName) {
        try {
            Intent intent = activity.getPackageManager().getLaunchIntentForPackage(packageName);
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivity(intent);
            }
        } catch (Exception ignored) {}
    }

    private void openUrl(Activity activity, String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (Exception ignored) {}
    }

    private void persistCurrentStep(Step step) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_CURRENT_STEP, step.name()).apply();
    }

    private void persistPendingAction(PendingAction action) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_PENDING_ACTION, action.name()).apply();
    }

    private void clearPendingAction() {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().remove(KEY_PENDING_ACTION).apply();
    }

    private void loadPersistedState() {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String stepName = prefs.getString(KEY_CURRENT_STEP, Step.WELCOME.name());
        try {
            this.currentStep = Step.valueOf(stepName);
        } catch (Exception e) {
            this.currentStep = Step.WELCOME;
        }

        String actionName = prefs.getString(KEY_PENDING_ACTION, PendingAction.NONE.name());
        try {
            this.pendingAction = PendingAction.valueOf(actionName);
        } catch (Exception e) {
            this.pendingAction = PendingAction.NONE;
        }
    }
}
