package com.sync.mt5balancesync.device;

import java.util.ArrayList;
import java.util.List;

/**
 * DeviceCompatibilityAdvisor provides OEM-tailored guidance for battery, USB, and sleep endurance.
 * Does NOT force changes blindly; detects environment and offers actionable advice.
 */
public class DeviceCompatibilityAdvisor {

    public static class Recommendation {
        public final String title;
        public final String description;
        public final String severity; // INFO, WARNING, CRITICAL

        public Recommendation(String title, String description, String severity) {
            this.title = title;
            this.description = description;
            this.severity = severity;
        }
    }

    public static List<Recommendation> getRecommendations(DeviceProfile profile) {
        List<Recommendation> list = new ArrayList<>();

        String mfg = profile.manufacturer != null ? profile.manufacturer.toUpperCase() : "";

        // Universal Android 9+ USB recommendation for computer-started Shizuku
        if (profile.apiLevel >= 28) {
            list.add(new Recommendation(
                    "Default USB Configuration",
                    "For unrooted devices started via computer ADB, ensure Developer Options -> Default USB Configuration is set to 'No data transfer' (Charge Only) to prevent ADB service resets when the USB cable is disconnected.",
                    "WARNING"
            ));
        }

        // Android 11+ ADB timeout
        if (profile.apiLevel >= 30) {
            list.add(new Recommendation(
                    "Disable ADB Authorization Timeout",
                    "In Developer Options, enable 'Disable adb authorization timeout' to prevent Android from revoking ADB privileges during sleep.",
                    "INFO"
            ));
        }

        // OEM specific power management
        if (mfg.contains("TECNO") || mfg.contains("INFINIX") || mfg.contains("ITEL")) {
            list.add(new Recommendation(
                    "HiOS / Transsion Power Marathon",
                    "Exclude both MT5 Balance Sync and Shizuku from Battery Saver / Power Marathon background restriction.",
                    "WARNING"
            ));
        } else if (mfg.contains("XIAOMI") || mfg.contains("REDMI") || mfg.contains("POCO")) {
            list.add(new Recommendation(
                    "MIUI / HyperOS Security Settings",
                    "Enable 'USB Debugging (Security Settings)' and set Battery Saver to 'No Restrictions' for Shizuku and MT5 Balance Sync.",
                    "WARNING"
            ));
        } else if (mfg.contains("SAMSUNG")) {
            list.add(new Recommendation(
                    "Samsung OneUI Sleeping Apps",
                    "Add MT5 Balance Sync and Shizuku to 'Never Sleeping Apps' in Device Care.",
                    "INFO"
            ));
        } else if (mfg.contains("HUAWEI") || mfg.contains("HONOR")) {
            list.add(new Recommendation(
                    "EMUI App Launch",
                    "Change App Launch from 'Automatic' to 'Manage Manually' (allow Auto-launch, Secondary launch, and Run in background).",
                    "WARNING"
            ));
        }

        return list;
    }
}
