package com.sync.mt5balancesync.device;

import android.content.Context;
import com.sync.mt5balancesync.bridge.PrivilegedBridge;
import com.sync.mt5balancesync.diagnostics.DeviceCheck;
import com.sync.mt5balancesync.google.GoogleAuthManager;
import com.sync.mt5balancesync.mt5.AccountRepository;
import com.sync.mt5balancesync.mt5.ConfiguredAccount;

/**
 * Generates compact device compatibility reports formatted for cross-phone validation.
 */
public class DeviceCompatibilityReport {

    public static String generateCompactReport(Context context, PrivilegedBridge bridge) {
        DeviceProfile profile = DeviceDiscovery.discoverDevice(context, bridge);
        CapabilityMatrix.Evaluation eval = DeviceCheck.runFullAudit(context, bridge);
        GoogleAuthManager authManager = new GoogleAuthManager(context);
        AccountRepository accRepo = new AccountRepository(context);
        ConfiguredAccount primary = accRepo.getPrimaryAccount();

        String shizukuStatus = "FAIL";
        if (bridge != null && bridge.isRunning() && bridge.hasPermission() && bridge.getUid() == 2000) {
            shizukuStatus = "PASS";
        } else if (bridge != null && bridge.isRunning()) {
            shizukuStatus = "WARNING";
        }

        String mt5Launch = profile.mt5Installed ? "PASS" : "FAIL";
        String uiRec = "FAIL";
        if (eval.items.containsKey("UI Hierarchy Extraction") && eval.items.get("UI Hierarchy Extraction") == CapabilityMatrix.CheckStatus.PASS) {
            uiRec = "PASS";
        }

        String accDiscovery = (primary != null && !primary.loginNumber.isEmpty()) ? "PASS" : "FAIL";
        String balExtraction = "FAIL";
        if (eval.items.containsKey("Configured Account") && eval.items.get("Configured Account") == CapabilityMatrix.CheckStatus.PASS) {
            balExtraction = "PASS";
        }

        String googleAuth = authManager.isAuthenticated() ? "PASS" : "FAIL";
        String sheetsWrite = (!authManager.getSpreadsheetId().isEmpty() && authManager.isAuthenticated()) ? "PASS" : "FAIL";
        String screenSleep = (bridge != null && bridge.wakeScreen()) ? "PASS" : "FAIL";
        String syncNow = (shizukuStatus.equals("PASS") && mt5Launch.equals("PASS") && accDiscovery.equals("PASS")) ? "PASS" : "FAIL";

        String finalStatus = "COMPATIBLE";
        if (shizukuStatus.equals("FAIL") || mt5Launch.equals("FAIL") || uiRec.equals("FAIL")) {
            finalStatus = "NOT COMPATIBLE";
        } else if (shizukuStatus.equals("WARNING") || googleAuth.equals("FAIL") || sheetsWrite.equals("FAIL") || accDiscovery.equals("FAIL")) {
            finalStatus = "COMPATIBLE WITH WARNINGS";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("DEVICE: ").append(profile.manufacturer).append("\n");
        sb.append("MODEL: ").append(profile.model).append("\n");
        sb.append("ANDROID: ").append(profile.androidVersion).append("\n");
        sb.append("API: ").append(profile.apiLevel).append("\n\n");

        sb.append("SHIZUKU:\n").append(shizukuStatus).append("\n\n");
        sb.append("MT5 LAUNCH:\n").append(mt5Launch).append("\n\n");
        sb.append("MT5 UI RECOGNITION:\n").append(uiRec).append("\n\n");
        sb.append("ACCOUNT DISCOVERY:\n").append(accDiscovery).append("\n\n");
        sb.append("BALANCE EXTRACTION:\n").append(balExtraction).append("\n\n");
        sb.append("GOOGLE AUTH:\n").append(googleAuth).append("\n\n");
        sb.append("SHEETS WRITE:\n").append(sheetsWrite).append("\n\n");
        sb.append("SCREEN SLEEP:\n").append(screenSleep).append("\n\n");
        sb.append("SYNC NOW:\n").append(syncNow).append("\n\n");

        sb.append("FINAL:\n").append(finalStatus).append("\n");

        return sb.toString();
    }
}
