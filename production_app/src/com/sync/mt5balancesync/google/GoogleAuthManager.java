package com.sync.mt5balancesync.google;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.accounts.AccountManagerCallback;
import android.accounts.AccountManagerFuture;
import android.accounts.OperationCanceledException;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * Manages Google authentication credentials and target spreadsheet configurations securely.
 * Uses official Android AccountManager with Google Play Services.
 * Cryptographically bound to the app's package and permanent release SHA-1 certificate.
 * Never hardcodes secrets or client secrets into source.
 */
public class GoogleAuthManager {

    private static final String TAG = "GoogleAuthManager";
    private static final String PREF_NAME = "mt5_google_auth_prefs";
    private static final String KEY_ACCESS_TOKEN = "access_token";
    private static final String KEY_TOKEN_EXPIRY = "token_expiry_ms";
    private static final String KEY_ACCOUNT_EMAIL = "account_email";
    private static final String KEY_SPREADSHEET_ID = "spreadsheet_id";
    private static final String KEY_SPREADSHEET_NAME = "spreadsheet_name";
    private static final String KEY_CLIENT_ID = "oauth_client_id";

    public static final String OAUTH_SCOPE = "oauth2:https://www.googleapis.com/auth/spreadsheets";
    public static final int REQUEST_CODE_PICK_ACCOUNT = 2001;
    public static final int REQUEST_CODE_CONSENT = 2002;

    public interface AuthCallback {
        void onSuccess(String email, String token);
        void onError(String errorMessage);
    }

    private final SharedPreferences prefs;
    private final Context context;

    public GoogleAuthManager(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public boolean isAuthenticated() {
        String token = getAccessToken();
        return token != null && !token.isEmpty();
    }

    public String getAccessToken() {
        return prefs.getString(KEY_ACCESS_TOKEN, "");
    }

    public String getAccountEmail() {
        return prefs.getString(KEY_ACCOUNT_EMAIL, "");
    }

    public String getSpreadsheetId() {
        return prefs.getString(KEY_SPREADSHEET_ID, "");
    }

    public String getSpreadsheetName() {
        return prefs.getString(KEY_SPREADSHEET_NAME, "Sheet1");
    }

    public String getClientId() {
        return prefs.getString(KEY_CLIENT_ID, "");
    }

    public void setClientId(String clientId) {
        prefs.edit().putString(KEY_CLIENT_ID, clientId != null ? clientId.trim() : "").apply();
    }

    public void setAuth(String email, String accessToken, long expiresInMs) {
        long expiry = System.currentTimeMillis() + (expiresInMs > 0 ? expiresInMs : 3600000);
        prefs.edit()
                .putString(KEY_ACCOUNT_EMAIL, email != null ? email : "")
                .putString(KEY_ACCESS_TOKEN, accessToken != null ? accessToken : "")
                .putLong(KEY_TOKEN_EXPIRY, expiry)
                .apply();
    }

    public void setSpreadsheetTarget(String spreadsheetId, String spreadsheetName) {
        String cleanId = extractSpreadsheetId(spreadsheetId);
        prefs.edit()
                .putString(KEY_SPREADSHEET_ID, cleanId)
                .putString(KEY_SPREADSHEET_NAME, spreadsheetName != null && !spreadsheetName.trim().isEmpty() ? spreadsheetName.trim() : "Sheet1")
                .apply();
    }

    public static String extractSpreadsheetId(String input) {
        if (input == null) return "";
        String trimmed = input.trim();
        if (trimmed.contains("/spreadsheets/d/")) {
            int start = trimmed.indexOf("/spreadsheets/d/") + "/spreadsheets/d/".length();
            int end = trimmed.indexOf("/", start);
            if (end == -1) {
                end = trimmed.indexOf("?", start);
            }
            if (end == -1) {
                return trimmed.substring(start);
            } else {
                return trimmed.substring(start, end);
            }
        }
        return trimmed;
    }

    public void clearAuth() {
        String oldToken = getAccessToken();
        if (!oldToken.isEmpty()) {
            try {
                AccountManager.get(context).invalidateAuthToken("com.google", oldToken);
            } catch (Throwable ignored) {}
        }
        prefs.edit()
                .remove(KEY_ACCESS_TOKEN)
                .remove(KEY_TOKEN_EXPIRY)
                .remove(KEY_ACCOUNT_EMAIL)
                .apply();
    }

    public void invalidateToken(Context ctx) {
        String oldToken = getAccessToken();
        if (!oldToken.isEmpty()) {
            try {
                AccountManager.get(ctx).invalidateAuthToken("com.google", oldToken);
            } catch (Throwable ignored) {}
            prefs.edit().remove(KEY_ACCESS_TOKEN).apply();
        }
    }

    /**
     * Retrieves the current access token, or refreshes it via AccountManager if running on
     * a background thread and token is missing or expired.
     */
    public String getOrRefreshToken() {
        String token = getAccessToken();
        long expiry = prefs.getLong(KEY_TOKEN_EXPIRY, 0);
        String email = getAccountEmail();

        if (!token.isEmpty() && System.currentTimeMillis() < (expiry - 300000)) {
            return token;
        }

        if (email != null && !email.isEmpty() && Looper.myLooper() != Looper.getMainLooper()) {
            try {
                Account account = new Account(email, "com.google");
                AccountManager am = AccountManager.get(context);
                Bundle bundle = am.getAuthToken(account, OAUTH_SCOPE, null, false, null, null).getResult();
                if (bundle != null && bundle.containsKey(AccountManager.KEY_AUTHTOKEN)) {
                    String freshToken = bundle.getString(AccountManager.KEY_AUTHTOKEN);
                    if (freshToken != null && !freshToken.isEmpty()) {
                        setAuth(email, freshToken, 3600000);
                        return freshToken;
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to refresh token in background: " + e.getMessage());
            }
        }

        return token;
    }

    /**
     * Launches the system Google Account Picker dialog.
     */
    public void launchAccountPicker(Activity activity) {
        try {
            Account preselected = null;
            String currentEmail = getAccountEmail();
            if (currentEmail != null && !currentEmail.isEmpty()) {
                preselected = new Account(currentEmail, "com.google");
            }
            Intent intent = AccountManager.newChooseAccountIntent(
                    preselected,
                    null,
                    new String[]{"com.google"},
                    true,
                    null,
                    null,
                    null,
                    null
            );
            activity.startActivityForResult(intent, REQUEST_CODE_PICK_ACCOUNT);
        } catch (Exception e) {
            Log.e(TAG, "Error launching account picker: " + e.getMessage(), e);
        }
    }

    /**
     * Requests an OAuth2 access token for the given Google account.
     * If user consent is required, Google Play Services prompts the user.
     */
    public void requestAuthToken(Activity activity, String email, AuthCallback callback) {
        if (email == null || email.trim().isEmpty()) {
            if (callback != null) callback.onError("No Google account selected.");
            return;
        }
        String cleanEmail = email.trim();
        prefs.edit().putString(KEY_ACCOUNT_EMAIL, cleanEmail).apply();

        Account account = new Account(cleanEmail, "com.google");
        AccountManager am = AccountManager.get(activity);
        Bundle options = new Bundle();

        am.getAuthToken(
                account,
                OAUTH_SCOPE,
                options,
                activity,
                new AccountManagerCallback<Bundle>() {
                    @Override
                    public void run(AccountManagerFuture<Bundle> future) {
                        try {
                            Bundle bundle = future.getResult();
                            if (bundle.containsKey(AccountManager.KEY_INTENT)) {
                                Intent intent = bundle.getParcelable(AccountManager.KEY_INTENT);
                                if (intent != null) {
                                    activity.startActivityForResult(intent, REQUEST_CODE_CONSENT);
                                }
                            } else if (bundle.containsKey(AccountManager.KEY_AUTHTOKEN)) {
                                String token = bundle.getString(AccountManager.KEY_AUTHTOKEN);
                                setAuth(cleanEmail, token, 3600000);
                                if (callback != null) callback.onSuccess(cleanEmail, token);
                            } else {
                                if (callback != null) callback.onError("No auth token or consent intent returned.");
                            }
                        } catch (OperationCanceledException e) {
                            if (callback != null) callback.onError("Google sign-in was canceled.");
                        } catch (Exception e) {
                            Log.e(TAG, "Auth error: " + e.getMessage(), e);
                            if (callback != null) callback.onError("Google Auth Failed: " + e.getMessage());
                        }
                    }
                },
                new Handler(Looper.getMainLooper())
        );
    }
}
