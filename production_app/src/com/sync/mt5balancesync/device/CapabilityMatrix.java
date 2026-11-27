package com.sync.mt5balancesync.device;

import android.content.Context;
import com.sync.mt5balancesync.bridge.PrivilegedBridge;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Evaluates the runtime environment against the required capability matrix.
 */
public class CapabilityMatrix {

    public enum CheckStatus {
        PASS,
        WARNING,
        FAIL
    }

    public static class Evaluation {
        public final Map<String, CheckStatus> items = new LinkedHashMap<>();
        public final Map<String, String> details = new LinkedHashMap<>();

        public void add(String capability, CheckStatus status, String detail) {
            items.put(capability, status);
            details.put(capability, detail);
        }

        public boolean isAllPassed() {
            for (CheckStatus s : items.values()) {
                if (s == CheckStatus.FAIL) return false;
            }
            return true;
        }

        public boolean hasWarnings() {
            for (CheckStatus s : items.values()) {
                if (s == CheckStatus.WARNING) return true;
            }
            return false;
        }

        public String getSummaryStatus() {
            if (!isAllPassed()) return "NOT READY";
            if (hasWarnings()) return "READY WITH WARNINGS";
            return "READY";
        }
    }

    public static Evaluation evaluate(Context context, PrivilegedBridge bridge, DeviceProfile profile) {
        Evaluation eval = new Evaluation();

        // 1. Shizuku Installed
        if (bridge.isInstalled()) {
            eval.add("Shizuku Installed", CheckStatus.PASS, "Installed on device");
        } else {
            eval.add("Shizuku Installed", CheckStatus.FAIL, "Package moe.shizuku.privileged.api not found");
        }

        // 2. Shizuku Running
        if (bridge.isRunning()) {
            eval.add("Shizuku Running", CheckStatus.PASS, "Server binder responsive");
        } else {
            eval.add("Shizuku Running", CheckStatus.FAIL, "Server is not running");
        }

        // 3. Shizuku Permission
        if (bridge.hasPermission()) {
            eval.add("Shizuku Permission", CheckStatus.PASS, "Permission GRANTED");
        } else {
            eval.add("Shizuku Permission", CheckStatus.FAIL, "Permission not granted");
        }

        // 4. Shell Privilege UID
        int uid = bridge.getUid();
        if (uid == 2000) {
            eval.add("Shell Privilege", CheckStatus.PASS, "Operating as shell (UID 2000)");
        } else if (uid >= 0) {
            eval.add("Shell Privilege", CheckStatus.WARNING, "UID: " + uid);
        } else {
            eval.add("Shell Privilege", CheckStatus.FAIL, "Invalid UID: " + uid);
        }

        // 5. UI Hierarchy Capability
        String dump = bridge.dumpUiHierarchy();
        if (dump != null && dump.contains("<hierarchy")) {
            eval.add("UI Hierarchy Extraction", CheckStatus.PASS, "UIAutomator dump functioning");
        } else {
            eval.add("UI Hierarchy Extraction", CheckStatus.FAIL, "UIAutomator dump returned empty/invalid");
        }

        // 6. Standard Shell Input
        PrivilegedBridge.CommandResult testInput = bridge.executeSafeCommand("echo test_input");
        if (testInput.isSuccess()) {
            eval.add("Standard Input", CheckStatus.PASS, "Input execution verified");
        } else {
            eval.add("Standard Input", CheckStatus.FAIL, "Input execution failed");
        }

        // 7. Screen Wake Capability
        if (bridge.wakeScreen()) {
            eval.add("Screen Wake Capability", CheckStatus.PASS, "Wake command verified");
        } else {
            eval.add("Screen Wake Capability", CheckStatus.WARNING, "Wake command unresponsive");
        }

        // 8. MT5 Installed
        if (profile.mt5Installed) {
            eval.add("MetaTrader 5 Installed", CheckStatus.PASS, "Version " + profile.mt5Version);
        } else {
            eval.add("MetaTrader 5 Installed", CheckStatus.FAIL, "MetaTrader 5 is not installed");
        }

        // 9. Cellular Network
        if ("CELLULAR".equalsIgnoreCase(profile.primaryNetworkType)) {
            eval.add("Cellular Network", CheckStatus.PASS, "Active Mobile Data connection");
        } else if ("WIFI".equalsIgnoreCase(profile.primaryNetworkType)) {
            eval.add("Cellular Network", CheckStatus.WARNING, "Active Wi-Fi (Production standard is Cellular)");
        } else {
            eval.add("Cellular Network", CheckStatus.FAIL, "No active internet connection");
        }

        // 10. Battery Optimization
        if (profile.batteryOptimizationWhitelisted) {
            eval.add("Battery Optimization", CheckStatus.PASS, "Exempted from battery restrictions");
        } else {
            eval.add("Battery Optimization", CheckStatus.WARNING, "App may be restricted by Doze");
        }

        return eval;
    }
}
