package com.sync.mt5balancesync.mt5;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * AccountRepository manages persistent storage of ConfiguredAccounts.
 * Matches accounts using the stable identity key: account/login number + server.
 * Passwords are never stored or referenced.
 */
public class AccountRepository {

    private static final String PREF_NAME = "mt5_account_repo";
    private static final String KEY_ACCOUNTS = "configured_accounts_json";

    private final SharedPreferences prefs;

    public AccountRepository(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public synchronized List<ConfiguredAccount> getConfiguredAccounts() {
        List<ConfiguredAccount> list = new ArrayList<>();
        String jsonStr = prefs.getString(KEY_ACCOUNTS, null);
        if (jsonStr != null && !jsonStr.isEmpty()) {
            try {
                JSONArray arr = new JSONArray(jsonStr);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject obj = arr.getJSONObject(i);
                    ConfiguredAccount acc = ConfiguredAccount.fromJson(obj.toString());
                    if (acc != null) {
                        list.add(acc);
                    }
                }
            } catch (Exception ignored) {}
        }
        return list;
    }

    public synchronized ConfiguredAccount getPrimaryAccount() {
        List<ConfiguredAccount> accounts = getConfiguredAccounts();
        for (ConfiguredAccount acc : accounts) {
            if (acc.primary && acc.enabled) return acc;
        }
        return !accounts.isEmpty() ? accounts.get(0) : null;
    }

    public synchronized List<ConfiguredAccount> getEnabledAccounts() {
        List<ConfiguredAccount> result = new ArrayList<>();
        for (ConfiguredAccount acc : getConfiguredAccounts()) {
            if (acc.enabled) {
                result.add(acc);
            }
        }
        return result;
    }

    public synchronized ConfiguredAccount findAccount(String loginNumber, String server) {
        if (loginNumber == null) return null;
        String cleanLogin = loginNumber.trim();
        String cleanServer = server != null ? server.trim() : "";
        for (ConfiguredAccount acc : getConfiguredAccounts()) {
            if (acc.loginNumber.equals(cleanLogin)) {
                if (cleanServer.isEmpty() || acc.server.equalsIgnoreCase(cleanServer)) {
                    return acc;
                }
            }
        }
        return null;
    }

    public synchronized void saveAccount(ConfiguredAccount account) {
        if (account == null) return;
        List<ConfiguredAccount> accounts = getConfiguredAccounts();
        boolean found = false;
        for (int i = 0; i < accounts.size(); i++) {
            ConfiguredAccount existing = accounts.get(i);
            if (existing.getAccountKey().equalsIgnoreCase(account.getAccountKey()) || existing.id.equals(account.id)) {
                accounts.set(i, account);
                found = true;
                break;
            }
        }
        if (!found) {
            if (account.primary) {
                for (ConfiguredAccount a : accounts) a.primary = false;
            }
            accounts.add(account);
        }
        saveAll(accounts);
    }

    public synchronized void setAccounts(List<ConfiguredAccount> accounts) {
        saveAll(accounts);
    }

    public synchronized void clear() {
        prefs.edit().remove(KEY_ACCOUNTS).apply();
    }

    private void saveAll(List<ConfiguredAccount> accounts) {
        JSONArray arr = new JSONArray();
        for (ConfiguredAccount acc : accounts) {
            arr.put(acc.toJson());
        }
        prefs.edit().putString(KEY_ACCOUNTS, arr.toString()).apply();
    }
}
