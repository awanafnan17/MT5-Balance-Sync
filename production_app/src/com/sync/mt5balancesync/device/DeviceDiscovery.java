package com.sync.mt5balancesync.device;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import com.sync.mt5balancesync.bridge.PrivilegedBridge;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Discovers live system, hardware, screen, and application properties dynamically.
 */
public class DeviceDiscovery {

    public static DeviceProfile discoverDevice(Context context, PrivilegedBridge bridge) {
        DeviceProfile profile = new DeviceProfile();

        // Hardware & OS
        profile.manufacturer = Build.MANUFACTURER;
        profile.model = Build.MODEL;
        profile.androidVersion = Build.VERSION.RELEASE;
        profile.apiLevel = Build.VERSION.SDK_INT;

        // Device Unique Identifier (fallback to Android ID)
        try {
            String androidId = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
            profile.deviceId = (androidId != null && !androidId.isEmpty()) ? androidId : Build.SERIAL;
        } catch (Throwable t) {
            profile.deviceId = "DEV-" + System.currentTimeMillis();
        }

        // Display
        try {
            WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            DisplayMetrics dm = new DisplayMetrics();
            if (wm != null && wm.getDefaultDisplay() != null) {
                wm.getDefaultDisplay().getRealMetrics(dm);
                profile.widthPx = dm.widthPixels;
                profile.heightPx = dm.heightPixels;
                profile.densityDpi = dm.densityDpi;
            }
        } catch (Throwable ignored) {}

        profile.fontScale = context.getResources().getConfiguration().fontScale;
        int orient = context.getResources().getConfiguration().orientation;
        profile.orientation = (orient == Configuration.ORIENTATION_LANDSCAPE) ? "LANDSCAPE" : "PORTRAIT";

        // Navigation Mode Detection
        try {
            int navMode = Settings.Secure.getInt(context.getContentResolver(), "navigation_mode", -1);
            if (navMode == 2) {
                profile.navigationMode = "GESTURE";
            } else if (navMode == 1) {
                profile.navigationMode = "TWO_BUTTON";
            } else if (navMode == 0) {
                profile.navigationMode = "THREE_BUTTON";
            } else {
                profile.navigationMode = "STANDARD";
            }
        } catch (Throwable ignored) {
            profile.navigationMode = "STANDARD";
        }

        // MT5 Package Detection
        profile.mt5Package = "net.metaquotes.metatrader5";
        try {
            PackageInfo pInfo = context.getPackageManager().getPackageInfo(profile.mt5Package, 0);
            profile.mt5Installed = true;
            profile.mt5Version = pInfo.versionName;
            profile.mt5VersionCode = pInfo.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            profile.mt5Installed = false;
        }

        // Privilege / Shizuku Detection
        if (bridge != null) {
            profile.shizukuRunning = bridge.isRunning();
            profile.shizukuUid = bridge.getUid();
            profile.supportsStandardInput = true;
            profile.supportsUiAutomator = true;
        }

        // Power / Battery Optimization
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                profile.batteryOptimizationWhitelisted = pm.isIgnoringBatteryOptimizations(context.getPackageName());
            }
        } catch (Throwable ignored) {}

        // Network
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null && cm.getActiveNetwork() != null) {
                NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
                if (nc != null) {
                    if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                        profile.primaryNetworkType = "CELLULAR";
                    } else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                        profile.primaryNetworkType = "WIFI";
                    } else {
                        profile.primaryNetworkType = "OTHER";
                    }
                }
            }
        } catch (Throwable ignored) {}

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
        profile.lastValidatedAt = sdf.format(new Date());

        return profile;
    }
}
