package com.sync.mt5balancesync.ui;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.sync.mt5balancesync.R;
import com.sync.mt5balancesync.bridge.PrivilegedBridge;
import com.sync.mt5balancesync.bridge.ShizukuPrivilegedBridge;
import com.sync.mt5balancesync.device.CapabilityMatrix;
import com.sync.mt5balancesync.device.DeviceCompatibilityAdvisor;
import com.sync.mt5balancesync.device.DeviceDiscovery;
import com.sync.mt5balancesync.device.DeviceProfile;
import com.sync.mt5balancesync.diagnostics.AppLogger;
import com.sync.mt5balancesync.diagnostics.DeviceCheck;
import com.sync.mt5balancesync.diagnostics.DiagnosticExporter;

import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * DiagnosticsActivity displays detailed capability evaluation, OEM recommendations,
 * recent audit logs, and allows generating sanitized support packages.
 */
public class DiagnosticsActivity extends Activity {

    private final java.util.concurrent.ExecutorService backgroundExecutor = java.util.concurrent.Executors.newSingleThreadExecutor();

    private PrivilegedBridge bridge;
    private TextView tvDiagSummary;
    private LinearLayout containerLiveStatus;
    private LinearLayout containerCapabilities;
    private LinearLayout containerRecommendations;
    private TextView tvRecentLogs;
    private Button btnExportReport;
    private Button btnRefreshAudit;

    @Override
    protected void onDestroy() {
        super.onDestroy();
        backgroundExecutor.shutdown();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_diagnostics);

        bridge = ShizukuPrivilegedBridge.getInstance(this);

        tvDiagSummary = findViewById(R.id.tv_diag_summary);
        containerLiveStatus = findViewById(R.id.container_live_status);
        containerCapabilities = findViewById(R.id.container_capabilities);
        containerRecommendations = findViewById(R.id.container_recommendations);
        tvRecentLogs = findViewById(R.id.tv_recent_logs);
        btnExportReport = findViewById(R.id.btn_export_report);
        btnRefreshAudit = findViewById(R.id.btn_refresh_audit);

        btnExportReport.setOnClickListener(v -> exportReport());
        btnRefreshAudit.setOnClickListener(v -> runAudit());

        runAudit();
    }

    private void runAudit() {
        tvDiagSummary.setText("Running full capability audit in background...");
        btnRefreshAudit.setEnabled(false);

        backgroundExecutor.execute(() -> {
            DeviceProfile profile = DeviceDiscovery.discoverDevice(this, bridge);
            CapabilityMatrix.Evaluation eval = DeviceCheck.runFullAudit(this, bridge);
            List<DeviceCompatibilityAdvisor.Recommendation> recs = DeviceCompatibilityAdvisor.getRecommendations(profile);
            List<AppLogger.LogEntry> logs = AppLogger.getInstance(this).getRecentLogs(25);

            // Fetch live status elements
            boolean shizukuInstalled = isAppInstalled("moe.shizuku.privileged.api");
            boolean shizukuRunning = bridge != null && bridge.isRunning();
            boolean shizukuPerm = bridge != null && bridge.hasPermission();

            boolean mt5Installed = isAppInstalled("net.metaquotes.metatrader5");
            com.sync.mt5balancesync.mt5.AccountRepository accRepo = new com.sync.mt5balancesync.mt5.AccountRepository(this);
            List<com.sync.mt5balancesync.mt5.ConfiguredAccount> accounts = accRepo.getConfiguredAccounts();
            int enabledAccCount = accRepo.getEnabledAccounts().size();
            com.sync.mt5balancesync.mt5.ConfiguredAccount primaryAcc = accRepo.getPrimaryAccount();

            com.sync.mt5balancesync.google.GoogleAuthManager authManager = new com.sync.mt5balancesync.google.GoogleAuthManager(this);
            boolean googleAuth = authManager.isAuthenticated();
            String sheetId = authManager.getSpreadsheetId();
            boolean sheetConfigured = sheetId != null && !sheetId.isEmpty();

            android.content.SharedPreferences statusPrefs = getSharedPreferences("mt5_sync_status_prefs", MODE_PRIVATE);
            String lastSync = statusPrefs.getString("lastSyncStatus", "NOT_RUN");
            String lastReadback = statusPrefs.getString("lastGoogleReadbackStatus", "NOT_RUN");
            String lastPrimaryRestore = statusPrefs.getString("lastPrimaryRestoreStatus", "NOT_RUN");
            String lastSyncId = statusPrefs.getString("lastMasterSyncId", "");

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                btnRefreshAudit.setEnabled(true);
                renderLiveStatus(shizukuInstalled, shizukuRunning, shizukuPerm, mt5Installed, accounts.size(), enabledAccCount, primaryAcc, googleAuth, sheetConfigured, lastSync, lastReadback, lastPrimaryRestore, lastSyncId);
                renderAuditViews(eval, recs, logs);
            });
        });
    }

    private boolean isAppInstalled(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void renderLiveStatus(boolean shizukuInstalled, boolean shizukuRunning, boolean shizukuPerm,
                                  boolean mt5Installed, int accountCount, int enabledCount,
                                  com.sync.mt5balancesync.mt5.ConfiguredAccount primary,
                                  boolean googleAuth, boolean sheetConfigured,
                                  String lastSync, String lastReadback, String lastPrimaryRestore, String lastSyncId) {
        if (containerLiveStatus == null) return;
        containerLiveStatus.removeAllViews();

        // App Version
        String appVer = com.sync.mt5balancesync.BuildConfig.VERSION_NAME + " (Build " + com.sync.mt5balancesync.BuildConfig.VERSION_CODE + ")";
        addLiveStatusRow("APP", appVer, true, "Installed & Verified");

        // Shizuku
        String shizukuText = (shizukuInstalled ? "✓ Installed  " : "✗ Not Installed  ") +
                (shizukuRunning ? "✓ Running  " : "✗ Not Running  ") +
                (shizukuPerm ? "✓ Permission Granted" : "✗ Permission Missing");
        boolean shizukuAllOk = shizukuInstalled && shizukuRunning && shizukuPerm;
        addLiveStatusRow("SHIZUKU", shizukuAllOk ? "Ready (UID 2000)" : "Action Required", shizukuAllOk, shizukuText);

        // MT5
        boolean mt5Ok = mt5Installed && accountCount > 0 && enabledCount > 0 && primary != null;
        String mt5Detail = (mt5Installed ? "✓ Installed  " : "✗ Not Installed  ") +
                accountCount + " accounts (" + enabledCount + " enabled, Primary: " + (primary != null ? primary.loginNumber : "None") + ")";
        addLiveStatusRow("MT5", mt5Ok ? "Configured" : "Action Required", mt5Ok, mt5Detail);

        // Google
        boolean googleOk = googleAuth && sheetConfigured;
        String googleDetail = (googleAuth ? "✓ Authorized  " : "✗ Not Authorized  ") +
                (sheetConfigured ? "✓ Org Sheet Set" : "✗ Sheet Missing");
        addLiveStatusRow("GOOGLE", googleOk ? "Connected" : "Action Required", googleOk, googleDetail);

        // Last Validation
        boolean syncOk = "SUCCESS".equalsIgnoreCase(lastSync);
        boolean readbackOk = "SUCCESS".equalsIgnoreCase(lastReadback);
        boolean restoreOk = "SUCCESS".equalsIgnoreCase(lastPrimaryRestore);
        boolean validationAllOk = syncOk && readbackOk && restoreOk;
        String valDetail = "Sync: " + lastSync + " | Readback: " + lastReadback + " | Primary: " + lastPrimaryRestore + (lastSyncId.isEmpty() ? "" : " (ID: " + lastSyncId + ")");
        addLiveStatusRow("VALIDATION", validationAllOk ? "Certified Live" : "Pending Live Validation", validationAllOk, valDetail);
    }

    private void addLiveStatusRow(String category, String status, boolean isOk, String detail) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, 8, 0, 8);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvCat = new TextView(this);
        tvCat.setText(category);
        tvCat.setTextColor(getResources().getColor(R.color.text_primary));
        tvCat.setTextSize(13);
        tvCat.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams catLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        tvCat.setLayoutParams(catLp);

        TextView tvBadge = new TextView(this);
        tvBadge.setText(isOk ? "✓ " + status : "✗ " + status);
        tvBadge.setTextSize(11);
        tvBadge.setPadding(16, 6, 16, 6);
        tvBadge.setBackgroundResource(isOk ? R.drawable.bg_badge_ready : R.drawable.bg_badge_danger);
        tvBadge.setTextColor(getResources().getColor(isOk ? R.color.success : R.color.danger));

        topRow.addView(tvCat);
        topRow.addView(tvBadge);
        row.addView(topRow);

        if (detail != null && !detail.isEmpty()) {
            TextView tvDetail = new TextView(this);
            tvDetail.setText(detail);
            tvDetail.setTextColor(getResources().getColor(R.color.text_secondary));
            tvDetail.setTextSize(11);
            tvDetail.setPadding(0, 4, 0, 0);
            row.addView(tvDetail);
        }

        containerLiveStatus.addView(row);
    }

    private void renderAuditViews(CapabilityMatrix.Evaluation eval, List<DeviceCompatibilityAdvisor.Recommendation> recs, List<AppLogger.LogEntry> logs) {
        tvDiagSummary.setText("Audit Status: " + eval.getSummaryStatus());

        // Render Capability Matrix
        containerCapabilities.removeAllViews();
        for (Map.Entry<String, CapabilityMatrix.CheckStatus> entry : eval.items.entrySet()) {
            String name = entry.getKey();
            CapabilityMatrix.CheckStatus status = entry.getValue();
            String detail = eval.details.get(name);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, 8, 0, 8);
            row.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
            textCol.setLayoutParams(textLp);

            TextView tvName = new TextView(this);
            tvName.setText(name);
            tvName.setTextColor(getResources().getColor(R.color.text_primary));
            tvName.setTextSize(13);
            textCol.addView(tvName);

            if (detail != null && !detail.isEmpty()) {
                TextView tvDetail = new TextView(this);
                tvDetail.setText(detail);
                tvDetail.setTextColor(getResources().getColor(R.color.text_secondary));
                tvDetail.setTextSize(11);
                textCol.addView(tvDetail);
            }

            TextView tvBadge = new TextView(this);
            tvBadge.setText(status.name());
            tvBadge.setTextSize(11);
            tvBadge.setPadding(16, 6, 16, 6);

            if (status == CapabilityMatrix.CheckStatus.PASS) {
                tvBadge.setBackgroundResource(R.drawable.bg_badge_ready);
                tvBadge.setTextColor(getResources().getColor(R.color.success));
            } else if (status == CapabilityMatrix.CheckStatus.WARNING) {
                tvBadge.setBackgroundResource(R.drawable.bg_badge_warning);
                tvBadge.setTextColor(getResources().getColor(R.color.warning));
            } else {
                tvBadge.setBackgroundResource(R.drawable.bg_badge_danger);
                tvBadge.setTextColor(getResources().getColor(R.color.danger));
            }

            row.addView(textCol);
            row.addView(tvBadge);
            containerCapabilities.addView(row);
        }

        // Render Recommendations
        containerRecommendations.removeAllViews();
        for (DeviceCompatibilityAdvisor.Recommendation rec : recs) {
            LinearLayout recRow = new LinearLayout(this);
            recRow.setOrientation(LinearLayout.VERTICAL);
            recRow.setPadding(0, 8, 0, 8);

            TextView title = new TextView(this);
            title.setText("• " + rec.title);
            title.setTextColor(getResources().getColor(R.color.text_primary));
            title.setTextSize(13);

            TextView desc = new TextView(this);
            desc.setText(rec.description);
            desc.setTextColor(getResources().getColor(R.color.text_secondary));
            desc.setTextSize(11);
            desc.setPadding(12, 2, 0, 0);

            recRow.addView(title);
            recRow.addView(desc);
            containerRecommendations.addView(recRow);
        }

        // Render Recent Logs
        StringBuilder logSb = new StringBuilder();
        for (AppLogger.LogEntry log : logs) {
            logSb.append(log.timestamp.substring(11, 19)).append(" [")
                    .append(log.state).append("] ")
                    .append(log.event).append(" -> ")
                    .append(log.result).append("\n");
        }
        if (logs.isEmpty()) {
            logSb.append("No sync events recorded yet.");
        }
        tvRecentLogs.setText(logSb.toString());
    }

    private void exportReport() {
        Toast.makeText(this, "Generating sanitized support package...", Toast.LENGTH_SHORT).show();
        btnExportReport.setEnabled(false);

        backgroundExecutor.execute(() -> {
            File file = DiagnosticExporter.exportSanitizedReport(DiagnosticsActivity.this, bridge);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                btnExportReport.setEnabled(true);
                if (file != null && file.exists()) {
                    shareSupportFile(file);
                } else {
                    Toast.makeText(DiagnosticsActivity.this, "Failed to export diagnostic report", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void shareSupportFile(File file) {
        try {
            android.net.Uri contentUri = com.sync.mt5balancesync.diagnostics.SupportFileProvider.getUriForFile(this, file);
            android.content.Intent shareIntent = new android.content.Intent(android.content.Intent.ACTION_SEND);
            shareIntent.setType("application/json");
            shareIntent.putExtra(android.content.Intent.EXTRA_STREAM, contentUri);
            shareIntent.putExtra(android.content.Intent.EXTRA_SUBJECT, "MT5 Balance Sync Support Report - " + android.os.Build.MODEL);
            shareIntent.putExtra(android.content.Intent.EXTRA_TEXT, "MT5 Balance Sync diagnostic report for support troubleshooting (Zero secrets).");
            shareIntent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(android.content.Intent.createChooser(shareIntent, "Share Support Report"));
        } catch (Exception e) {
            Toast.makeText(this, "Unable to launch share dialog: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
