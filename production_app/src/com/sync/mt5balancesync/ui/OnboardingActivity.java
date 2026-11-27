package com.sync.mt5balancesync.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import com.sync.mt5balancesync.R;
import com.sync.mt5balancesync.bridge.PrivilegedBridge;
import com.sync.mt5balancesync.bridge.ShizukuPrivilegedBridge;
import com.sync.mt5balancesync.diagnostics.DiagnosticExporter;
import com.sync.mt5balancesync.diagnostics.SupportFileProvider;
import com.sync.mt5balancesync.mt5.ConfiguredAccount;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

/**
 * OnboardingActivity
 *
 * Client-facing setup assistant backed by SelfOnboardingCoordinator.
 * Simple, zero-terminal UX for non-technical users.
 */
public class OnboardingActivity extends Activity implements SelfOnboardingCoordinator.StateListener {

    private PrivilegedBridge bridge;
    private SelfOnboardingCoordinator coordinator;

    private TextView tvStepIndicator;
    private ProgressBar pbWizard;
    private TextView tvWizardTitle;
    private TextView tvWizardDesc;
    private TextView tvCardPrimaryText;
    private TextView tvCardSecondaryText;
    private LinearLayout containerAccounts;
    private EditText etSpreadsheetId;
    private Button btnCardAction;
    private Button btnExportSupport;
    private ProgressBar pbStageLoading;
    private TextView tvStageStatusMsg;
    private Button btnWizardBack;
    private Button btnWizardNext;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Shizuku.OnRequestPermissionResultListener permissionListener = (requestCode, grantResult) -> {
        if (requestCode == 1001) {
            mainHandler.post(() -> {
                if (coordinator != null) {
                    coordinator.reconcileCurrentState();
                }
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_onboarding);

        bridge = ShizukuPrivilegedBridge.getInstance(this);
        coordinator = new SelfOnboardingCoordinator(this, bridge, this);

        try {
            Shizuku.addRequestPermissionResultListener(permissionListener);
        } catch (Throwable ignored) {}

        initViews();
        setupListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (coordinator != null) {
            coordinator.reconcileCurrentState();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            Shizuku.removeRequestPermissionResultListener(permissionListener);
        } catch (Throwable ignored) {}
    }

    private void initViews() {
        tvStepIndicator = findViewById(R.id.tv_step_indicator);
        pbWizard = findViewById(R.id.pb_wizard);
        tvWizardTitle = findViewById(R.id.tv_wizard_title);
        tvWizardDesc = findViewById(R.id.tv_wizard_desc);
        tvCardPrimaryText = findViewById(R.id.tv_card_primary_text);
        tvCardSecondaryText = findViewById(R.id.tv_card_secondary_text);
        containerAccounts = findViewById(R.id.container_accounts);
        etSpreadsheetId = findViewById(R.id.et_spreadsheet_id);
        btnCardAction = findViewById(R.id.btn_card_action);
        btnExportSupport = findViewById(R.id.btn_export_support);
        pbStageLoading = findViewById(R.id.pb_stage_loading);
        tvStageStatusMsg = findViewById(R.id.tv_stage_status_msg);
        btnWizardBack = findViewById(R.id.btn_wizard_back);
        btnWizardNext = findViewById(R.id.btn_wizard_next);
    }

    private void setupListeners() {
        btnWizardNext.setOnClickListener(v -> {
            if (coordinator.getCurrentStep() == SelfOnboardingCoordinator.Step.ACCOUNT_SELECTION) {
                saveAccountSelectionAndContinue();
            } else {
                coordinator.handlePrimaryAction(this);
            }
        });

        btnWizardBack.setOnClickListener(v -> {
            finish();
        });

        btnExportSupport.setOnClickListener(v -> exportAndShareSupportReport());
    }

    @Override
    public void onStepChanged(SelfOnboardingCoordinator.Step step, String message, String actionButtonText) {
        mainHandler.post(() -> {
            tvStepIndicator.setText("Step " + step.stageNumber + " of 7");
            pbWizard.setProgress(step.stageNumber);
            tvWizardTitle.setText(step.title);
            tvWizardDesc.setText(getFriendlyDescriptionForStep(step));
            tvCardPrimaryText.setText(step.title);
            tvCardSecondaryText.setText(message != null ? message : "");

            // Hide dynamic containers by default
            containerAccounts.setVisibility(View.GONE);
            etSpreadsheetId.setVisibility(View.GONE);
            btnCardAction.setVisibility(View.GONE);
            pbStageLoading.setVisibility(View.GONE);
            tvStageStatusMsg.setVisibility(View.GONE);
            btnExportSupport.setVisibility(step == SelfOnboardingCoordinator.Step.ERROR ? View.VISIBLE : View.GONE);

            if (actionButtonText != null && !actionButtonText.isEmpty()) {
                btnWizardNext.setVisibility(View.VISIBLE);
                btnWizardNext.setText(actionButtonText);
                btnWizardNext.setEnabled(true);
            } else {
                btnWizardNext.setVisibility(View.GONE);
            }

            // Step-specific auxiliary UI
            if (step == SelfOnboardingCoordinator.Step.CHECK_WIRELESS_DEBUGGING) {
                btnCardAction.setVisibility(View.VISIBLE);
                btnCardAction.setText("OPEN SHIZUKU");
                btnCardAction.setOnClickListener(v -> {
                    Intent intent = getPackageManager().getLaunchIntentForPackage(SelfOnboardingCoordinator.SHIZUKU_PKG);
                    if (intent != null) startActivity(intent);
                });
            } else if (step == SelfOnboardingCoordinator.Step.ACCOUNT_SELECTION) {
                renderAccountSelectionUI(coordinator.getDiscoveredAccounts());
            } else if (step == SelfOnboardingCoordinator.Step.VALIDATING_SYNC) {
                pbStageLoading.setVisibility(View.VISIBLE);
                tvStageStatusMsg.setVisibility(View.VISIBLE);
                tvStageStatusMsg.setText("Synchronizing accounts & verifying Google Sheets read-back...");
            }
        });
    }

    private String getFriendlyDescriptionForStep(SelfOnboardingCoordinator.Step step) {
        switch (step) {
            case WELCOME:
                return "Let's prepare this phone for automated balance synchronization.";
            case CHECK_DEVICE:
            case COMPUTER_SETUP_REQUIRED:
                return "Checking phone capabilities and Android system compatibility.";
            case CHECK_SHIZUKU_INSTALLED:
            case WAITING_FOR_SHIZUKU_INSTALL:
                return "Shizuku provides secure access without rooting your phone.";
            case CHECK_DEVELOPER_OPTIONS:
            case WAITING_FOR_DEVELOPER_OPTIONS:
            case CHECK_WIRELESS_DEBUGGING:
            case WAITING_FOR_WIRELESS_DEBUGGING:
            case CHECK_SHIZUKU_RUNNING:
            case WAITING_FOR_SHIZUKU_PAIRING:
                return "Starting the privileged bridge service.";
            case REQUEST_SHIZUKU_PERMISSION:
            case WAITING_FOR_SHIZUKU_PERMISSION:
                return "Allowing MT5 Balance Sync to communicate with Shizuku.";
            case CHECK_MT5_INSTALLED:
            case WAITING_FOR_MT5_INSTALL:
            case CHECK_MT5_ACCOUNTS:
            case WAITING_FOR_MT5_LOGIN:
                return "Detecting and identifying your MetaTrader 5 trading accounts.";
            case ACCOUNT_SELECTION:
                return "Choose which trading accounts should be synchronized.";
            case CHECK_GOOGLE_AUTH:
            case WAITING_FOR_GOOGLE_AUTH:
                return "Authorizing secure write access to your organization's Google Sheet.";
            case CONFIGURE_ORG_SHEET:
            case VERIFY_SHEET:
                return "Verifying central spreadsheet connection and write permissions.";
            case RUN_VALIDATION_SYNC:
            case VALIDATING_SYNC:
                return "Executing a live production test to certify setup.";
            case DEVICE_READY:
                return "Setup complete! Your phone is fully operational.";
            case ERROR:
            default:
                return "Action required to complete setup.";
        }
    }

    @Override
    public void onAccountsDiscovered(List<ConfiguredAccount> accounts) {
        mainHandler.post(() -> renderAccountSelectionUI(accounts));
    }

    private void renderAccountSelectionUI(List<ConfiguredAccount> accounts) {
        if (accounts == null || accounts.isEmpty()) return;

        containerAccounts.removeAllViews();
        containerAccounts.setVisibility(View.VISIBLE);

        List<AccountRowHolder> holders = new ArrayList<>();

        for (int i = 0; i < accounts.size(); i++) {
            ConfiguredAccount acc = accounts.get(i);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, 12, 0, 12);
            row.setBackgroundResource(R.drawable.btn_secondary);

            LinearLayout topBar = new LinearLayout(this);
            topBar.setOrientation(LinearLayout.HORIZONTAL);
            topBar.setPadding(16, 8, 16, 4);

            CheckBox cbEnabled = new CheckBox(this);
            cbEnabled.setText(acc.displayName + " (" + acc.loginNumber + ")");
            cbEnabled.setTextColor(getResources().getColor(R.color.text_primary));
            cbEnabled.setTextSize(14);
            cbEnabled.setChecked(acc.enabled);
            topBar.addView(cbEnabled);

            row.addView(topBar);

            LinearLayout bottomBar = new LinearLayout(this);
            bottomBar.setOrientation(LinearLayout.HORIZONTAL);
            bottomBar.setPadding(48, 0, 16, 8);

            TextView tvServer = new TextView(this);
            tvServer.setText("Server: " + acc.server + "   ");
            tvServer.setTextColor(getResources().getColor(R.color.text_secondary));
            tvServer.setTextSize(12);
            bottomBar.addView(tvServer);

            RadioButton rbPrimary = new RadioButton(this);
            rbPrimary.setText("PRIMARY");
            rbPrimary.setTextColor(getResources().getColor(R.color.accent));
            rbPrimary.setTextSize(12);
            rbPrimary.setChecked(acc.primary);
            bottomBar.addView(rbPrimary);

            row.addView(bottomBar);
            containerAccounts.addView(row);

            AccountRowHolder holder = new AccountRowHolder(acc, cbEnabled, rbPrimary);
            holders.add(holder);

            rbPrimary.setOnClickListener(v -> {
                for (AccountRowHolder h : holders) {
                    h.radioPrimary.setChecked(h == holder);
                    if (h == holder) {
                        h.checkboxEnabled.setChecked(true);
                    }
                }
            });
        }

        containerAccounts.setTag(holders);
    }

    @SuppressWarnings("unchecked")
    private void saveAccountSelectionAndContinue() {
        Object tag = containerAccounts.getTag();
        if (tag instanceof List) {
            List<AccountRowHolder> holders = (List<AccountRowHolder>) tag;
            List<ConfiguredAccount> updated = new ArrayList<>();
            int enabledCount = 0;
            int primaryCount = 0;

            for (AccountRowHolder h : holders) {
                h.account.enabled = h.checkboxEnabled.isChecked();
                h.account.primary = h.radioPrimary.isChecked();
                if (h.account.enabled) enabledCount++;
                if (h.account.primary) primaryCount++;
                updated.add(h.account);
            }

            if (enabledCount == 0) {
                Toast.makeText(this, "Please enable at least one account to synchronize", Toast.LENGTH_LONG).show();
                return;
            }

            if (primaryCount != 1) {
                Toast.makeText(this, "Please select exactly one Primary account", Toast.LENGTH_LONG).show();
                return;
            }

            coordinator.applyAccountSelection(updated);
        } else {
            coordinator.reconcileCurrentState();
        }
    }

    private static class AccountRowHolder {
        final ConfiguredAccount account;
        final CheckBox checkboxEnabled;
        final RadioButton radioPrimary;

        AccountRowHolder(ConfiguredAccount account, CheckBox cb, RadioButton rb) {
            this.account = account;
            this.checkboxEnabled = cb;
            this.radioPrimary = rb;
        }
    }

    @Override
    public void onValidationProgress(String state, String details) {
        mainHandler.post(() -> {
            pbStageLoading.setVisibility(View.VISIBLE);
            tvStageStatusMsg.setVisibility(View.VISIBLE);
            tvStageStatusMsg.setText("[" + state + "] " + (details != null ? details : ""));
        });
    }

    @Override
    public void onValidationCompleted(boolean success, String syncId, String error) {
        mainHandler.post(() -> {
            pbStageLoading.setVisibility(View.GONE);
            tvStageStatusMsg.setVisibility(View.GONE);
            if (success) {
                Toast.makeText(this, "Validation Test Succeeded! Sync ID: " + syncId, Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "Validation Failed: " + error, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void exportAndShareSupportReport() {
        Toast.makeText(this, "Generating sanitized support package...", Toast.LENGTH_SHORT).show();
        btnExportSupport.setEnabled(false);

        Executors.newSingleThreadExecutor().execute(() -> {
            File reportFile = DiagnosticExporter.exportSanitizedReport(this, bridge);
            mainHandler.post(() -> {
                btnExportSupport.setEnabled(true);
                if (reportFile != null && reportFile.exists()) {
                    shareSupportFile(reportFile);
                } else {
                    Toast.makeText(this, "Failed to generate report", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void shareSupportFile(File file) {
        try {
            Uri contentUri = SupportFileProvider.getUriForFile(this, file);
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("application/json");
            shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, "MT5 Balance Sync Support Report - " + Build.MODEL);
            shareIntent.putExtra(Intent.EXTRA_TEXT, "MT5 Balance Sync diagnostic report for support troubleshooting (Zero secrets).");
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(shareIntent, "Share Support Report"));
        } catch (Exception e) {
            Toast.makeText(this, "Unable to launch share dialog: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
