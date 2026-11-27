package com.sync.mt5balancesync.mt5;

import org.json.JSONObject;
import java.io.Serializable;
import java.util.UUID;

/**
 * ConfiguredAccount models an MT5 trading account configured for synchronization.
 * Identity Key: account/login number + server.
 * Passwords are NEVER captured, stored, or part of ConfiguredAccount identity.
 */
public class ConfiguredAccount implements Serializable {

    public String id;
    public String loginNumber;
    public String server;
    public String displayName;
    public String broker;
    public String accountType; // "Demo", "Real", etc.
    public boolean enabled;
    public boolean primary;
    public String discoveryMetadata;

    public ConfiguredAccount() {
        this.id = UUID.randomUUID().toString();
        this.loginNumber = "";
        this.server = "";
        this.displayName = "";
        this.broker = "";
        this.accountType = "Demo";
        this.enabled = true;
        this.primary = true;
        this.discoveryMetadata = "";
    }

    public ConfiguredAccount(String loginNumber, String server, String displayName, String broker) {
        this.id = UUID.randomUUID().toString();
        this.loginNumber = loginNumber != null ? loginNumber : "";
        this.server = server != null ? server : "";
        this.displayName = displayName != null ? displayName : "";
        this.broker = broker != null ? broker : "";
        this.accountType = "Demo";
        this.enabled = true;
        this.primary = true;
        this.discoveryMetadata = "";
    }

    public ConfiguredAccount(String loginNumber, String server, String displayName, String broker, String accountType, boolean primary) {
        this.id = UUID.randomUUID().toString();
        this.loginNumber = loginNumber != null ? loginNumber : "";
        this.server = server != null ? server : "";
        this.displayName = displayName != null ? displayName : "";
        this.broker = broker != null ? broker : "";
        this.accountType = accountType != null ? accountType : "Demo";
        this.enabled = true;
        this.primary = primary;
        this.discoveryMetadata = "";
    }

    /**
     * Stable account identity key consisting of account/login number and server.
     */
    public String getAccountKey() {
        return (loginNumber != null ? loginNumber.trim() : "") + "@" + (server != null ? server.trim() : "");
    }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("id", id);
            obj.put("loginNumber", loginNumber);
            obj.put("server", server);
            obj.put("displayName", displayName);
            obj.put("broker", broker);
            obj.put("accountType", accountType);
            obj.put("enabled", enabled);
            obj.put("primary", primary);
            obj.put("discoveryMetadata", discoveryMetadata);
        } catch (Exception ignored) {}
        return obj;
    }

    public static ConfiguredAccount fromJson(String jsonStr) {
        if (jsonStr == null || jsonStr.isEmpty()) return null;
        try {
            JSONObject obj = new JSONObject(jsonStr);
            ConfiguredAccount acc = new ConfiguredAccount();
            acc.id = obj.optString("id", UUID.randomUUID().toString());
            acc.loginNumber = obj.optString("loginNumber", "");
            acc.server = obj.optString("server", "");
            acc.displayName = obj.optString("displayName", "");
            acc.broker = obj.optString("broker", "");
            acc.accountType = obj.optString("accountType", "Demo");
            acc.enabled = obj.optBoolean("enabled", true);
            acc.primary = obj.optBoolean("primary", true);
            acc.discoveryMetadata = obj.optString("discoveryMetadata", "");
            return acc;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public String toString() {
        return displayName + " (" + loginNumber + ") - " + server + (primary ? " [PRIMARY]" : "");
    }
}
