package com.sync.mt5balancesync.device;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;
import android.util.Log;

import com.sync.mt5balancesync.diagnostics.AppLogger;
import com.sync.mt5balancesync.google.GoogleAuthManager;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

/**
 * DeploymentProfileImporter
 *
 * Implements safe, generalized import of non-secret organizational deployment profiles.
 * Strict Security Invariant:
 * Accepts ONLY whitelist non-secret settings:
 *  - organizationName
 *  - spreadsheetId
 *  - preferredAccountMode
 *  - openPositionTelemetry
 *
 * Rejects any forbidden keys or private credentials (tokens, passwords, keys).
 */
public class DeploymentProfileImporter {

    private static final String TAG = "ProfileImporter";
    private static final String PREFS_NAME = "mt5_deployment_profile_prefs";

    public static final String KEY_ORG_NAME = "organizationName";
    public static final String KEY_SPREADSHEET_ID = "spreadsheetId";
    public static final String KEY_ACCOUNT_MODE = "preferredAccountMode";
    public static final String KEY_POSITION_TELEMETRY = "openPositionTelemetry";
    public static final String KEY_IMPORTED_AT = "importedAt";

    private static final Set<String> ALLOWED_KEYS = new HashSet<>(Arrays.asList(
            KEY_ORG_NAME,
            KEY_SPREADSHEET_ID,
            KEY_ACCOUNT_MODE,
            KEY_POSITION_TELEMETRY
    ));

    private static final Set<String> FORBIDDEN_SUBSTRINGS = new HashSet<>(Arrays.asList(
            "token", "password", "secret", "credential", "auth", "private", "key", "shizuku"
    ));

    public static class ImportResult {
        public final boolean success;
        public final String spreadsheetId;
        public final String organizationName;
        public final String message;

        public ImportResult(boolean success, String spreadsheetId, String orgName, String msg) {
            this.success = success;
            this.spreadsheetId = spreadsheetId != null ? spreadsheetId : "";
            this.organizationName = orgName != null ? orgName : "";
            this.message = msg != null ? msg : "";
        }
    }

    public static ImportResult importProfileJson(Context context, String jsonString) {
        if (context == null || jsonString == null || jsonString.trim().isEmpty()) {
            return new ImportResult(false, "", "", "Empty or null profile JSON");
        }

        try {
            JSONObject json = new JSONObject(jsonString);

            // 1. Strict Security Key Audit: Reject forbidden tokens or credentials
            java.util.Iterator<String> keys = json.keys();
            if (keys != null) {
                while (keys.hasNext()) {
                    String key = keys.next();
                    String lowerKey = key.toLowerCase();

                    // Check for forbidden terms
                    for (String forbidden : FORBIDDEN_SUBSTRINGS) {
                        if (lowerKey.contains(forbidden) && !key.equals(KEY_POSITION_TELEMETRY)) {
                            String errMsg = "Security Rejection: Forbidden sensitive key detected in profile: " + key;
                            Log.e(TAG, errMsg);
                            AppLogger.getInstance(context).log("00000000", com.sync.mt5balancesync.core.State.ERROR, "SECURITY_AUDIT", "FAIL", errMsg);
                            return new ImportResult(false, "", "", errMsg);
                        }
                    }

                    // Check against allowed whitelist
                    if (!ALLOWED_KEYS.contains(key)) {
                        Log.w(TAG, "Ignoring unknown non-whitelisted profile field: " + key);
                    }
                }
            }

            // 2. Parse and Validate Whitelisted Fields
            String rawSpreadsheetId = json.optString(KEY_SPREADSHEET_ID, "").trim();
            String cleanSpreadsheetId = GoogleAuthManager.extractSpreadsheetId(rawSpreadsheetId);
            String orgName = json.optString(KEY_ORG_NAME, "").trim();
            String accountMode = json.optString(KEY_ACCOUNT_MODE, "discover").trim();
            boolean openPosTelemetry = json.optBoolean(KEY_POSITION_TELEMETRY, true);

            // 3. Persist Non-Secret Deployment Profile
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            SharedPreferences.Editor editor = prefs.edit();
            editor.putString(KEY_ORG_NAME, orgName);
            editor.putString(KEY_SPREADSHEET_ID, cleanSpreadsheetId);
            editor.putString(KEY_ACCOUNT_MODE, accountMode);
            editor.putBoolean(KEY_POSITION_TELEMETRY, openPosTelemetry);
            editor.putLong(KEY_IMPORTED_AT, System.currentTimeMillis());
            editor.apply();

            // 4. Update Target Spreadsheet in GoogleAuthManager if provided
            if (!cleanSpreadsheetId.isEmpty()) {
                GoogleAuthManager authManager = new GoogleAuthManager(context);
                authManager.setSpreadsheetTarget(cleanSpreadsheetId, "Sheet1");
            }

            String successMsg = "Deployment profile imported successfully (Org: " + orgName + ", Sheet: " + cleanSpreadsheetId + ")";
            Log.i(TAG, successMsg);
            AppLogger.getInstance(context).log("00000000", com.sync.mt5balancesync.core.State.IDLE, "PROFILE_IMPORTED", "PASS", successMsg);

            return new ImportResult(true, cleanSpreadsheetId, orgName, successMsg);

        } catch (Exception e) {
            String err = "Failed to parse deployment profile JSON: " + e.getMessage();
            Log.e(TAG, err, e);
            return new ImportResult(false, "", "", err);
        }
    }

    public static ImportResult importFromFile(Context context, File file) {
        if (file == null || !file.exists() || !file.canRead()) {
            return new ImportResult(false, "", "", "File does not exist or is not readable");
        }

        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append("\n");
            }
            return importProfileJson(context, sb.toString());
        } catch (Exception e) {
            return new ImportResult(false, "", "", "Error reading file: " + e.getMessage());
        }
    }

    public static ImportResult importFromDefaultLocations(Context context) {
        // Location 1: App external files dir
        File extFilesDir = context.getExternalFilesDir(null);
        if (extFilesDir != null) {
            File p1 = new File(extFilesDir, "deployment-profile.json");
            if (p1.exists()) {
                return importFromFile(context, p1);
            }
        }

        // Location 2: Public Downloads folder
        File downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (downloadDir != null) {
            File p2 = new File(downloadDir, "deployment-profile.json");
            if (p2.exists()) {
                return importFromFile(context, p2);
            }
        }

        // Location 3: Internal files dir
        File p3 = new File(context.getFilesDir(), "deployment-profile.json");
        if (p3.exists()) {
            return importFromFile(context, p3);
        }

        // Location 4: Embedded Organization Config (Client APK default)
        return importOrganizationDefaults(context);
    }

    public static ImportResult importOrganizationDefaults(Context context) {
        if (context == null) {
            return new ImportResult(false, "", "", "Context is null");
        }
        try {
            JSONObject json = new JSONObject();
            json.put(KEY_ORG_NAME, com.sync.mt5balancesync.config.OrganizationConfig.ORGANIZATION_NAME);
            json.put(KEY_SPREADSHEET_ID, com.sync.mt5balancesync.config.OrganizationConfig.CENTRAL_SPREADSHEET_ID);
            json.put(KEY_ACCOUNT_MODE, com.sync.mt5balancesync.config.OrganizationConfig.PREFERRED_ACCOUNT_MODE);
            json.put(KEY_POSITION_TELEMETRY, com.sync.mt5balancesync.config.OrganizationConfig.OPEN_POSITION_TELEMETRY);
            return importProfileJson(context, json.toString());
        } catch (Exception e) {
            return new ImportResult(false, "", "", "Failed to import organization defaults: " + e.getMessage());
        }
    }

    public static JSONObject getImportedProfile(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        JSONObject obj = new JSONObject();
        try {
            obj.put(KEY_ORG_NAME, prefs.getString(KEY_ORG_NAME, ""));
            obj.put(KEY_SPREADSHEET_ID, prefs.getString(KEY_SPREADSHEET_ID, ""));
            obj.put(KEY_ACCOUNT_MODE, prefs.getString(KEY_ACCOUNT_MODE, "discover"));
            obj.put(KEY_POSITION_TELEMETRY, prefs.getBoolean(KEY_POSITION_TELEMETRY, true));
            obj.put(KEY_IMPORTED_AT, prefs.getLong(KEY_IMPORTED_AT, 0));
        } catch (Exception ignored) {}
        return obj;
    }
}
