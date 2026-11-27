package com.sync.mt5balancesync.ui;

import android.accounts.AccountManager;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.sync.mt5balancesync.R;
import com.sync.mt5balancesync.bridge.PrivilegedBridge;
import com.sync.mt5balancesync.bridge.ShizukuPrivilegedBridge;
import com.sync.mt5balancesync.core.ErrorCode;
import com.sync.mt5balancesync.core.State;
import com.sync.mt5balancesync.core.SyncStateMachine;
import com.sync.mt5balancesync.core.SyncTransaction;
import com.sync.mt5balancesync.device.CapabilityMatrix;
import com.sync.mt5balancesync.device.DeviceDiscovery;
import com.sync.mt5balancesync.device.DeviceProfile;
import com.sync.mt5balancesync.diagnostics.AppLogger;
import com.sync.mt5balancesync.diagnostics.DeviceCheck;
import com.sync.mt5balancesync.BuildConfig;
import com.sync.mt5balancesync.google.GoogleAuthManager;
import com.sync.mt5balancesync.google.PendingSyncQueue;
import com.sync.mt5balancesync.google.SheetsRepository;
import com.sync.mt5balancesync.mt5.AccountRepository;
import com.sync.mt5balancesync.mt5.ConfiguredAccount;
import com.sync.mt5balancesync.mt5.MT5Controller;

import android.content.pm.ApplicationInfo;
import android.os.Build;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Production Home Screen Dashboard.
 * Displays Device Status, Configured Account, Last Extracted Balance, Google Sync Status,
 * and prominent on-demand SYNC NOW action.
 */
public class MainActivity extends Activity {

    private final ExecutorService backgroundExecutor = Executors.newSingleThreadExecutor();

    private PrivilegedBridge bridge;
    private SyncStateMachine stateMachine;
    private AccountRepository accountRepo;
    private GoogleAuthManager authManager;
    private SheetsRepository sheetsRepo;
    private PendingSyncQueue pendingQueue;

    // UI elements
    private TextView tvDeviceInfo;
    private LinearLayout layoutStatusBadge;
    private TextView tvStatusTitle;
    private TextView tvStatusSubtitle;
    private LinearLayout layoutAccountCard;
    private TextView tvAccountInfo;
    private TextView tvAccountDetails;
    private TextView tvLastBalance;
    private TextView tvLastSyncTime;
    private LinearLayout layoutGoogleStatus;
    private TextView tvGoogleSyncStatus;
    private ProgressBar progressSync;
    private TextView tvSyncProgressMsg;
    private Button btnSyncNow;
    private Button btnRunDeviceCheck;
    private Button btnDiagnostics;
    private Button btnReconfigure;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bridge = ShizukuPrivilegedBridge.getInstance(this);
        stateMachine = new SyncStateMachine(this, bridge);
        accountRepo = new AccountRepository(this);
        authManager = new GoogleAuthManager(this);
        sheetsRepo = new SheetsRepository(this);
        pendingQueue = new PendingSyncQueue(this);

        initViews();
        setupListeners();
        com.sync.mt5balancesync.device.DeploymentProfileImporter.importFromDefaultLocations(this);
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        backgroundExecutor.shutdown();
    }

    private boolean areEngineeringHooksAllowed() {
        if (!BuildConfig.ENABLE_ENGINEERING_HOOKS) {
            return false;
        }
        try {
            return (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        } catch (Throwable t) {
            return false;
        }
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;

        // Safe, non-secret deployment profile import (strictly validates non-secret whitelist)
        if (intent.hasExtra("import_deployment_profile") || "com.sync.mt5balancesync.ACTION_IMPORT_PROFILE".equals(intent.getAction())) {
            com.sync.mt5balancesync.device.DeploymentProfileImporter.importFromDefaultLocations(this);
            refreshDashboard();
        }
        // Safe sanitized diagnostic export (zero passwords, tokens, or private secrets)
        if (intent.getBooleanExtra("export_diagnostics", false) || "com.sync.mt5balancesync.ACTION_EXPORT_DIAGNOSTICS".equals(intent.getAction())) {
            backgroundExecutor.execute(() -> {
                com.sync.mt5balancesync.diagnostics.DiagnosticExporter.exportSanitizedReport(this, bridge);
            });
        }
        // Launch standard system Google Account picker (Physical user consent required)
        if (intent.getBooleanExtra("trigger_google_auth", false) || "com.sync.mt5balancesync.ACTION_TRIGGER_GOOGLE_AUTH".equals(intent.getAction())) {
            authManager.launchAccountPicker(this);
        }

        // Security Barrier: Reject engineering intent hooks from external callers in production release builds
        if (!areEngineeringHooksAllowed()) {
            android.util.Log.d("SecurityAudit", "External engineering intent hooks are strictly disabled in production release builds.");
            return;
        }

        if (intent.hasExtra("set_spreadsheet_id")) {
            String sheetId = intent.getStringExtra("set_spreadsheet_id");
            authManager.setSpreadsheetTarget(sheetId, "Sheet1");
            Toast.makeText(this, "Spreadsheet ID Updated: " + authManager.getSpreadsheetId(), Toast.LENGTH_SHORT).show();
            refreshDashboard();
        }
        if (intent.hasExtra("set_client_id")) {
            authManager.setClientId(intent.getStringExtra("set_client_id"));
        }
        if (intent.hasExtra("simulate_upload_failure")) {
            SheetsRepository.sSimulateUploadFailure = intent.getBooleanExtra("simulate_upload_failure", false);
            Toast.makeText(this, "Simulate Upload Failure: " + SheetsRepository.sSimulateUploadFailure, Toast.LENGTH_SHORT).show();
        }
        if (intent.getBooleanExtra("trigger_sync_now", false)) {
            triggerSyncNow();
        }
        if (intent.getBooleanExtra("trigger_pending_upload", false)) {
            triggerPendingUpload();
        }
        if (intent.getBooleanExtra("verify_sheets_access", false)) {
            Executors.newSingleThreadExecutor().execute(() -> {
                SheetsRepository.VerificationResult res = sheetsRepo.verifyWriteAccess();
                android.util.Log.i("SheetsVerification", "VERIFY_RESULT: success=" + res.success + " http=" + res.httpCode + " email=" + res.accountEmail + " details=" + res.details + " error=" + res.errorMessage);
                runOnUiThread(() -> {
                    Toast.makeText(this, "API Access: " + (res.success ? "PASS (200 OK)" : "FAIL: " + res.errorMessage), Toast.LENGTH_LONG).show();
                });
            });
        }
        if (intent.getBooleanExtra("dump_sheet_rows", false)) {
            Executors.newSingleThreadExecutor().execute(() -> {
                try {
                    String token = authManager.getOrRefreshToken();
                    String content = sheetsRepo.readSheetValues(authManager.getSpreadsheetId(), authManager.getSpreadsheetName() + "!A:H", token);
                    android.util.Log.i("SheetsVerification", "SHEET_ROWS_DUMP: " + content);
                } catch (Exception e) {
                    android.util.Log.e("SheetsVerification", "SHEET_ROWS_ERROR: " + e.getMessage());
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshDashboard();
    }

    private void initViews() {
        tvDeviceInfo = findViewById(R.id.tv_device_info);
        layoutStatusBadge = findViewById(R.id.layout_status_badge);
        tvStatusTitle = findViewById(R.id.tv_status_title);
        tvStatusSubtitle = findViewById(R.id.tv_status_subtitle);
        layoutAccountCard = findViewById(R.id.layout_account_card);
        tvAccountInfo = findViewById(R.id.tv_account_info);
        tvAccountDetails = findViewById(R.id.tv_account_details);
        tvLastBalance = findViewById(R.id.tv_last_balance);
        tvLastSyncTime = findViewById(R.id.tv_last_sync_time);
        layoutGoogleStatus = findViewById(R.id.layout_google_status);
        tvGoogleSyncStatus = findViewById(R.id.tv_google_sync_status);
        progressSync = findViewById(R.id.progress_sync);
        tvSyncProgressMsg = findViewById(R.id.tv_sync_progress_msg);
        btnSyncNow = findViewById(R.id.btn_sync_now);
        btnRunDeviceCheck = findViewById(R.id.btn_run_device_check);
        btnDiagnostics = findViewById(R.id.btn_diagnostics);
        btnReconfigure = findViewById(R.id.btn_reconfigure);
    }

    private void setupListeners() {
        btnSyncNow.setOnClickListener(v -> triggerSyncNow());

        btnRunDeviceCheck.setOnClickListener(v -> {
            Toast.makeText(this, "Running device capability audit...", Toast.LENGTH_SHORT).show();
            backgroundExecutor.execute(() -> {
                CapabilityMatrix.Evaluation eval = DeviceCheck.runFullAudit(MainActivity.this, bridge);
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "Device Status: " + eval.getSummaryStatus(), Toast.LENGTH_SHORT).show();
                    applyAuditStatus(eval);
                });
            });
        });

        btnDiagnostics.setOnClickListener(v -> {
            startActivity(new Intent(this, DiagnosticsActivity.class));
        });

        btnReconfigure.setOnClickListener(v -> {
            startActivity(new Intent(this, OnboardingActivity.class));
        });

        View.OnClickListener accountClickListener = v -> showAccountManagementDialog();
        if (layoutAccountCard != null) {
            layoutAccountCard.setOnClickListener(accountClickListener);
        }
        tvAccountInfo.setOnClickListener(accountClickListener);
        tvAccountDetails.setOnClickListener(accountClickListener);

        View.OnClickListener googleConfigListener = v -> showGoogleConfigDialog();
        if (layoutGoogleStatus != null) {
            layoutGoogleStatus.setOnClickListener(googleConfigListener);
        }
        tvGoogleSyncStatus.setOnClickListener(googleConfigListener);
    }

    private void showGoogleConfigDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Google Sheets Integration");

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 20, 40, 20);

        TextView tvAccount = new TextView(this);
        String email = authManager.getAccountEmail();
        boolean isAuth = authManager.isAuthenticated();
        tvAccount.setText("Google Account: " + (isAuth && !email.isEmpty() ? email + " (Linked)" : "Not Linked"));
        tvAccount.setTextSize(14);
        tvAccount.setPadding(0, 0, 0, 16);
        layout.addView(tvAccount);

        TextView tvLabel = new TextView(this);
        tvLabel.setText("Spreadsheet ID or URL:");
        tvLabel.setTextSize(13);
        layout.addView(tvLabel);

        final EditText etSheet = new EditText(this);
        etSheet.setText(authManager.getSpreadsheetId());
        etSheet.setHint("Paste Spreadsheet ID or full URL");
        layout.addView(etSheet);

        int pendingCount = pendingQueue.getPendingCount();
        if (pendingCount > 0) {
            TextView tvQueue = new TextView(this);
            tvQueue.setText("Pending Offline Records: " + pendingCount);
            tvQueue.setTextColor(getResources().getColor(R.color.warning));
            tvQueue.setPadding(0, 16, 0, 0);
            layout.addView(tvQueue);
        }

        builder.setView(layout);

        builder.setPositiveButton("SAVE SHEET", (dialog, which) -> {
            String input = etSheet.getText().toString().trim();
            if (!input.isEmpty()) {
                authManager.setSpreadsheetTarget(input, "Sheet1");
                Toast.makeText(this, "Spreadsheet Target Saved", Toast.LENGTH_SHORT).show();
            }
            refreshDashboard();
        });

        builder.setNeutralButton(isAuth ? "CHANGE ACCOUNT" : "LINK ACCOUNT", (dialog, which) -> {
            String input = etSheet.getText().toString().trim();
            if (!input.isEmpty()) {
                authManager.setSpreadsheetTarget(input, "Sheet1");
            }
            authManager.launchAccountPicker(this);
        });

        if (pendingCount > 0) {
            builder.setNegativeButton("UPLOAD PENDING", (dialog, which) -> {
                String input = etSheet.getText().toString().trim();
                if (!input.isEmpty()) {
                    authManager.setSpreadsheetTarget(input, "Sheet1");
                }
                triggerPendingUpload();
            });
        } else {
            builder.setNegativeButton("CLOSE", null);
        }

        builder.show();
    }

    private void triggerPendingUpload() {
        if (!authManager.isAuthenticated() || authManager.getSpreadsheetId().isEmpty()) {
            Toast.makeText(this, "Link Google Account & configure Spreadsheet ID first", Toast.LENGTH_LONG).show();
            return;
        }
        progressSync.setVisibility(View.VISIBLE);
        tvSyncProgressMsg.setVisibility(View.VISIBLE);
        tvSyncProgressMsg.setText("Uploading offline pending records...");

        Executors.newSingleThreadExecutor().execute(() -> {
            int uploaded = sheetsRepo.retryPendingQueue();
            runOnUiThread(() -> {
                progressSync.setVisibility(View.GONE);
                tvSyncProgressMsg.setVisibility(View.GONE);
                refreshDashboard();
                Toast.makeText(this, "Uploaded " + uploaded + " pending record(s) to Google Sheets", Toast.LENGTH_LONG).show();
            });
        });
    }

    private void refreshDashboard() {
        tvDeviceInfo.setText(Build.MANUFACTURER + " " + Build.MODEL + " • Android " + Build.VERSION.RELEASE);

        // Check if onboarding is needed
        List<ConfiguredAccount> enabledAccounts = accountRepo.getEnabledAccounts();
        ConfiguredAccount primary = accountRepo.getPrimaryAccount();
        if (primary == null) {
            tvAccountInfo.setText("No Account Configured");
            tvAccountDetails.setText("Tap to discover MT5 accounts");
            btnReconfigure.setText("SETUP DEVICE");
        } else {
            int totalEnabled = enabledAccounts.size();
            if (totalEnabled > 1) {
                tvAccountInfo.setText(primary.displayName + " (" + primary.loginNumber + ") + " + (totalEnabled - 1) + " more");
                tvAccountDetails.setText("Primary: " + primary.server + " • " + totalEnabled + " Accounts Enabled");
            } else {
                tvAccountInfo.setText(primary.displayName + " (" + primary.loginNumber + ")");
                tvAccountDetails.setText("Server: " + primary.server + " [PRIMARY]");
            }
            btnReconfigure.setText("SETUP WIZARD");
        }

        // Restore persisted last balance and sync time
        android.content.SharedPreferences dashPrefs = getSharedPreferences("mt5_dashboard_prefs", MODE_PRIVATE);
        String savedBal = dashPrefs.getString("last_balance", null);
        String savedTime = dashPrefs.getString("last_sync_time", null);
        if (savedBal != null) {
            tvLastBalance.setText(savedBal);
        }
        if (savedTime != null) {
            tvLastSyncTime.setText(savedTime);
        }

        // Google Sync Status
        int pending = pendingQueue.getPendingCount();
        if (authManager.isAuthenticated() && !authManager.getSpreadsheetId().isEmpty()) {
            if (pending > 0) {
                tvGoogleSyncStatus.setText("Linked (" + pending + " offline pending)");
            } else {
                tvGoogleSyncStatus.setText("Linked & Active");
            }
        } else {
            if (pending > 0) {
                tvGoogleSyncStatus.setText(pending + " Queued (Link Google)");
            } else {
                tvGoogleSyncStatus.setText("Not Configured");
            }
        }

        // Fast non-blocking status estimate for immediate UI responsiveness
        boolean hasPrivilege = bridge != null && bridge.isRunning() && bridge.hasPermission();
        if (!hasPrivilege) {
            layoutStatusBadge.setBackgroundResource(R.drawable.bg_badge_danger);
            tvStatusTitle.setTextColor(getResources().getColor(R.color.danger));
            tvStatusTitle.setText("NOT READY");
            tvStatusSubtitle.setText("Shizuku privilege required (Tap Setup Device)");
        } else if (primary == null || !authManager.isAuthenticated()) {
            layoutStatusBadge.setBackgroundResource(R.drawable.bg_badge_warning);
            tvStatusTitle.setTextColor(getResources().getColor(R.color.warning));
            tvStatusTitle.setText("READY WITH WARNINGS");
            tvStatusSubtitle.setText("Operational with non-critical warnings");
        } else {
            layoutStatusBadge.setBackgroundResource(R.drawable.bg_badge_ready);
            tvStatusTitle.setTextColor(getResources().getColor(R.color.success));
            tvStatusTitle.setText("READY");
            tvStatusSubtitle.setText("Privileged bridge and MT5 are active & validated");
        }

        // Run full heavyweight capability audit asynchronously without blocking UI thread
        backgroundExecutor.execute(() -> {
            CapabilityMatrix.Evaluation eval = DeviceCheck.runFullAudit(MainActivity.this, bridge);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                applyAuditStatus(eval);
            });
        });
    }

    private void applyAuditStatus(CapabilityMatrix.Evaluation eval) {
        String summary = eval.getSummaryStatus();
        tvStatusTitle.setText(summary);

        if ("READY".equals(summary)) {
            layoutStatusBadge.setBackgroundResource(R.drawable.bg_badge_ready);
            tvStatusTitle.setTextColor(getResources().getColor(R.color.success));
            tvStatusSubtitle.setText("Privileged bridge and MT5 are active & validated");
        } else if ("READY WITH WARNINGS".equals(summary)) {
            layoutStatusBadge.setBackgroundResource(R.drawable.bg_badge_warning);
            tvStatusTitle.setTextColor(getResources().getColor(R.color.warning));
            tvStatusSubtitle.setText("Operational with non-critical warnings");
        } else {
            layoutStatusBadge.setBackgroundResource(R.drawable.bg_badge_danger);
            tvStatusTitle.setTextColor(getResources().getColor(R.color.danger));
            tvStatusSubtitle.setText("Critical prerequisite requires action (Run Diagnostics)");
        }
    }

    private void triggerSyncNow() {
        if (stateMachine.isRunning()) return;

        // Phase 19: Lightweight Production Self-Check
        if (!bridge.isRunning()) {
            Toast.makeText(this, "Prerequisite Failed: Shizuku service is not running.", Toast.LENGTH_LONG).show();
            return;
        }
        if (!bridge.hasPermission()) {
            Toast.makeText(this, "Prerequisite Failed: Shizuku permission not granted.", Toast.LENGTH_LONG).show();
            return;
        }
        ConfiguredAccount primary = accountRepo.getPrimaryAccount();
        if (primary == null) {
            Toast.makeText(this, "Prerequisite Failed: No configured account. Tap SETUP WIZARD first.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            getPackageManager().getPackageInfo("net.metaquotes.metatrader5", 0);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            Toast.makeText(this, "Prerequisite Failed: MetaTrader 5 is not installed.", Toast.LENGTH_LONG).show();
            return;
        }
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(android.content.Context.KEYGUARD_SERVICE);
        if (km != null && km.isKeyguardLocked()) {
            Toast.makeText(this, "Prerequisite Failed: Device is locked. Please unlock screen first.", Toast.LENGTH_LONG).show();
            return;
        }

        btnSyncNow.setEnabled(false);
        progressSync.setVisibility(View.VISIBLE);
        tvSyncProgressMsg.setVisibility(View.VISIBLE);
        tvSyncProgressMsg.setText("Starting SYNC NOW transaction...");

        stateMachine.executeSyncNow(new SyncStateMachine.StateListener() {
            @Override
            public void onStateChanged(State state, String message) {
                runOnUiThread(() -> {
                    tvSyncProgressMsg.setText(message);
                });
            }

            @Override
            public void onTransactionCompleted(com.sync.mt5balancesync.core.SyncPayload payload) {
                runOnUiThread(() -> {
                    btnSyncNow.setEnabled(true);
                    progressSync.setVisibility(View.GONE);
                    tvSyncProgressMsg.setVisibility(View.GONE);

                    String balStr = "--.--";
                    if (payload != null && !payload.accountSnapshots.isEmpty()) {
                        com.sync.mt5balancesync.core.AccountSnapshot snap = payload.accountSnapshots.get(0);
                        balStr = String.format(Locale.US, "%.2f %s", snap.balance, snap.currency);
                        tvLastBalance.setText(balStr);
                    }

                    SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
                    String timeStr = "Today at " + sdf.format(new Date());
                    tvLastSyncTime.setText(timeStr);

                    getSharedPreferences("mt5_dashboard_prefs", MODE_PRIVATE).edit()
                            .putString("last_balance", balStr)
                            .putString("last_sync_time", timeStr)
                            .apply();

                    refreshDashboard();
                    Toast.makeText(MainActivity.this, "Sync Complete (" + (payload != null ? payload.overallStatus : "SUCCESS") + ")", Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onTransactionFailed(com.sync.mt5balancesync.core.SyncPayload payload, ErrorCode code, String message) {
                runOnUiThread(() -> {
                    btnSyncNow.setEnabled(true);
                    progressSync.setVisibility(View.GONE);
                    tvSyncProgressMsg.setVisibility(View.GONE);

                    refreshDashboard();
                    Toast.makeText(MainActivity.this, "Sync Failed [" + code.name() + "]: " + message, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == GoogleAuthManager.REQUEST_CODE_PICK_ACCOUNT) {
            if (resultCode == RESULT_OK && data != null) {
                String email = data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME);
                if (email != null && !email.isEmpty()) {
                    progressSync.setVisibility(View.VISIBLE);
                    tvSyncProgressMsg.setVisibility(View.VISIBLE);
                    tvSyncProgressMsg.setText("Authorizing " + email + " for Google Sheets...");
                    authManager.requestAuthToken(this, email, new GoogleAuthManager.AuthCallback() {
                        @Override
                        public void onSuccess(String accountEmail, String token) {
                            runOnUiThread(() -> {
                                progressSync.setVisibility(View.GONE);
                                tvSyncProgressMsg.setVisibility(View.GONE);
                                Toast.makeText(MainActivity.this, "Google Account Linked: " + accountEmail, Toast.LENGTH_SHORT).show();
                                refreshDashboard();
                            });
                        }

                        @Override
                        public void onError(String errorMessage) {
                            runOnUiThread(() -> {
                                progressSync.setVisibility(View.GONE);
                                tvSyncProgressMsg.setVisibility(View.GONE);
                                Toast.makeText(MainActivity.this, "Auth Error: " + errorMessage, Toast.LENGTH_LONG).show();
                                refreshDashboard();
                            });
                        }
                    });
                }
            }
        } else if (requestCode == GoogleAuthManager.REQUEST_CODE_CONSENT) {
            if (resultCode == RESULT_OK) {
                String email = authManager.getAccountEmail();
                if (email != null && !email.isEmpty()) {
                    progressSync.setVisibility(View.VISIBLE);
                    tvSyncProgressMsg.setVisibility(View.VISIBLE);
                    tvSyncProgressMsg.setText("Finalizing authorization...");
                    authManager.requestAuthToken(this, email, new GoogleAuthManager.AuthCallback() {
                        @Override
                        public void onSuccess(String accountEmail, String token) {
                            runOnUiThread(() -> {
                                progressSync.setVisibility(View.GONE);
                                tvSyncProgressMsg.setVisibility(View.GONE);
                                Toast.makeText(MainActivity.this, "Google Authorization Granted!", Toast.LENGTH_SHORT).show();
                                refreshDashboard();
                            });
                        }

                        @Override
                        public void onError(String errorMessage) {
                            runOnUiThread(() -> {
                                 progressSync.setVisibility(View.GONE);
                                 tvSyncProgressMsg.setVisibility(View.GONE);
                                 Toast.makeText(MainActivity.this, "Auth Error: " + errorMessage, Toast.LENGTH_LONG).show();
                                 refreshDashboard();
                             });
                         }
                     });
                 }
             }
         }
     }

    private void showAccountManagementDialog() {
        List<ConfiguredAccount> accounts = accountRepo.getConfiguredAccounts();
        if (accounts.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Manage MT5 Accounts")
                    .setMessage("No accounts currently configured. Would you like to discover accounts from MT5?")
                    .setPositiveButton("DISCOVER FROM MT5", (d, w) -> discoverAccountsFromMT5())
                    .setNegativeButton("CANCEL", null)
                    .show();
            return;
        }

        String[] items = new String[accounts.size()];
        for (int i = 0; i < accounts.size(); i++) {
            ConfiguredAccount a = accounts.get(i);
            items[i] = (a.primary ? "★ [PRIMARY] " : "") + a.loginNumber + " (" + a.server + ")\n" +
                       a.displayName + " • " + (a.enabled ? "[ENABLED]" : "[DISABLED]");
        }

        new AlertDialog.Builder(this)
                .setTitle("Configured MT5 Accounts (" + accounts.size() + ")")
                .setItems(items, (dialog, which) -> {
                    ConfiguredAccount selected = accounts.get(which);
                    showSingleAccountActionDialog(selected);
                })
                .setPositiveButton("DISCOVER FROM MT5", (dialog, which) -> discoverAccountsFromMT5())
                .setNegativeButton("CLOSE", (dialog, which) -> refreshDashboard())
                .show();
    }

    private void showSingleAccountActionDialog(ConfiguredAccount account) {
        String[] options = new String[]{
                account.enabled ? "Disable this account" : "Enable this account",
                account.primary ? "Already Primary Account" : "Set as Primary Account"
        };

        new AlertDialog.Builder(this)
                .setTitle(account.displayName + " (" + account.loginNumber + ")")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        account.enabled = !account.enabled;
                        if (!account.enabled && account.primary) {
                            account.primary = false;
                        }
                    } else if (which == 1) {
                        List<ConfiguredAccount> all = accountRepo.getConfiguredAccounts();
                        for (ConfiguredAccount a : all) {
                            a.primary = a.getAccountKey().equalsIgnoreCase(account.getAccountKey());
                        }
                        account.primary = true;
                        account.enabled = true;
                        accountRepo.setAccounts(all);
                        refreshDashboard();
                        showAccountManagementDialog();
                        return;
                    }
                    accountRepo.saveAccount(account);
                    refreshDashboard();
                    showAccountManagementDialog();
                })
                .setNegativeButton("BACK", (dialog, which) -> showAccountManagementDialog())
                .show();
    }

    private void discoverAccountsFromMT5() {
        Toast.makeText(this, "Discovering MT5 saved accounts...", Toast.LENGTH_SHORT).show();
        backgroundExecutor.execute(() -> {
            DeviceProfile profile = DeviceDiscovery.discoverDevice(this, bridge);
            MT5Controller ctrl = new MT5Controller(bridge, profile.mt5Package);
            ctrl.ensureForeground();
            try { Thread.sleep(1200); } catch (InterruptedException ignored) {}
            List<ConfiguredAccount> discovered = ctrl.discoverAllSavedAccounts();

            runOnUiThread(() -> {
                Intent bringBack = new Intent(this, MainActivity.class);
                bringBack.setFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                startActivity(bringBack);

                if (!discovered.isEmpty()) {
                    List<ConfiguredAccount> existing = accountRepo.getConfiguredAccounts();
                    for (ConfiguredAccount d : discovered) {
                        for (ConfiguredAccount ex : existing) {
                            if (ex.loginNumber.equals(d.loginNumber)) {
                                d.enabled = ex.enabled;
                                d.primary = ex.primary;
                                break;
                            }
                        }
                    }
                    boolean hasPrimary = false;
                    for (ConfiguredAccount a : discovered) {
                        if (a.primary && a.enabled) {
                            hasPrimary = true;
                            break;
                        }
                    }
                    if (!hasPrimary) {
                        discovered.get(0).primary = true;
                        discovered.get(0).enabled = true;
                    }
                    accountRepo.setAccounts(discovered);
                    refreshDashboard();
                    Toast.makeText(this, "Discovered " + discovered.size() + " accounts from MT5", Toast.LENGTH_SHORT).show();
                    showAccountManagementDialog();
                } else {
                    Toast.makeText(this, "No saved accounts found in MT5", Toast.LENGTH_LONG).show();
                }
            });
        });
    }
}
