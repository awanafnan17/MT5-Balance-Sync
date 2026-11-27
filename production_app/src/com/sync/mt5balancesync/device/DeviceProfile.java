package com.sync.mt5balancesync.device;

import org.json.JSONObject;
import java.io.Serializable;

/**
 * DeviceProfile encapsulates all runtime-discovered hardware, OS, and application parameters.
 * Generated dynamically during onboarding without hardcoding OEM constants.
 */
public class DeviceProfile implements Serializable {

    public String deviceId = "";
    public String manufacturer = "";
    public String model = "";
    public String androidVersion = "";
    public int apiLevel = 0;
    public int widthPx = 0;
    public int heightPx = 0;
    public int densityDpi = 0;
    public float fontScale = 1.0f;
    public String orientation = "PORTRAIT";
    public String navigationMode = "UNKNOWN";

    public String mt5Package = "net.metaquotes.metatrader5";
    public String mt5Version = "";
    public int mt5VersionCode = 0;
    public boolean mt5Installed = false;

    public int shizukuVersion = 0;
    public String shizukuMode = "ADB_SHELL";
    public int shizukuUid = -1;
    public boolean shizukuRunning = false;

    public boolean supportsUiAutomator = true;
    public boolean supportsStandardInput = true;
    public boolean batteryOptimizationWhitelisted = false;
    public String primaryNetworkType = "CELLULAR";

    public boolean setupCompleted = false;
    public String setupCompletedAt = "";
    public String lastValidatedAt = "";

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("deviceId", deviceId);
            obj.put("manufacturer", manufacturer);
            obj.put("model", model);
            obj.put("androidVersion", androidVersion);
            obj.put("apiLevel", apiLevel);
            obj.put("widthPx", widthPx);
            obj.put("heightPx", heightPx);
            obj.put("densityDpi", densityDpi);
            obj.put("fontScale", (double) fontScale);
            obj.put("orientation", orientation);
            obj.put("navigationMode", navigationMode);
            obj.put("mt5Package", mt5Package);
            obj.put("mt5Version", mt5Version);
            obj.put("mt5VersionCode", mt5VersionCode);
            obj.put("mt5Installed", mt5Installed);
            obj.put("shizukuVersion", shizukuVersion);
            obj.put("shizukuMode", shizukuMode);
            obj.put("shizukuUid", shizukuUid);
            obj.put("shizukuRunning", shizukuRunning);
            obj.put("supportsUiAutomator", supportsUiAutomator);
            obj.put("supportsStandardInput", supportsStandardInput);
            obj.put("batteryOptimizationWhitelisted", batteryOptimizationWhitelisted);
            obj.put("primaryNetworkType", primaryNetworkType);
            obj.put("setupCompleted", setupCompleted);
            obj.put("setupCompletedAt", setupCompletedAt);
            obj.put("lastValidatedAt", lastValidatedAt);
        } catch (Exception ignored) {}
        return obj;
    }

    public static DeviceProfile fromJson(String jsonStr) {
        DeviceProfile p = new DeviceProfile();
        if (jsonStr == null || jsonStr.isEmpty()) return p;
        try {
            JSONObject obj = new JSONObject(jsonStr);
            p.deviceId = obj.optString("deviceId", "");
            p.manufacturer = obj.optString("manufacturer", "");
            p.model = obj.optString("model", "");
            p.androidVersion = obj.optString("androidVersion", "");
            p.apiLevel = obj.optInt("apiLevel", 0);
            p.widthPx = obj.optInt("widthPx", 0);
            p.heightPx = obj.optInt("heightPx", 0);
            p.densityDpi = obj.optInt("densityDpi", 0);
            p.fontScale = (float) obj.optDouble("fontScale", 1.0);
            p.orientation = obj.optString("orientation", "PORTRAIT");
            p.navigationMode = obj.optString("navigationMode", "UNKNOWN");
            p.mt5Package = obj.optString("mt5Package", "net.metaquotes.metatrader5");
            p.mt5Version = obj.optString("mt5Version", "");
            p.mt5VersionCode = obj.optInt("mt5VersionCode", 0);
            p.mt5Installed = obj.optBoolean("mt5Installed", false);
            p.shizukuVersion = obj.optInt("shizukuVersion", 0);
            p.shizukuMode = obj.optString("shizukuMode", "ADB_SHELL");
            p.shizukuUid = obj.optInt("shizukuUid", -1);
            p.shizukuRunning = obj.optBoolean("shizukuRunning", false);
            p.supportsUiAutomator = obj.optBoolean("supportsUiAutomator", true);
            p.supportsStandardInput = obj.optBoolean("supportsStandardInput", true);
            p.batteryOptimizationWhitelisted = obj.optBoolean("batteryOptimizationWhitelisted", false);
            p.primaryNetworkType = obj.optString("primaryNetworkType", "CELLULAR");
            p.setupCompleted = obj.optBoolean("setupCompleted", false);
            p.setupCompletedAt = obj.optString("setupCompletedAt", "");
            p.lastValidatedAt = obj.optString("lastValidatedAt", "");
        } catch (Exception ignored) {}
        return p;
    }
}
