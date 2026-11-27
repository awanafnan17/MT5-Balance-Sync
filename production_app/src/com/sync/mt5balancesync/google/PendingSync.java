package com.sync.mt5balancesync.google;

import org.json.JSONObject;
import java.io.Serializable;
import java.util.UUID;

/**
 * Hardened model of an offline balance reading waiting for Google Sheets upload.
 * Tracks full lifecycle states: PENDING, UPLOADING, UPLOADED, FAILED_RETRYABLE, FAILED_FINAL.
 */
public class PendingSync implements Serializable {

    public enum UploadState {
        PENDING,
        UPLOADING,
        UPLOADED,
        FAILED_RETRYABLE,
        FAILED_FINAL
    }

    public String id;
    public String syncId;
    public String deviceId;
    public String timestampIso;
    public long createdAtMs;
    public String accountId;
    public String server;
    public double balance;
    public String currency;
    public String status;
    public int attemptCount;
    public int retryCount; // Alias for backward compatibility
    public long lastAttemptAtMs;
    public String lastError;
    public UploadState uploadState;

    public PendingSync() {
        this.id = UUID.randomUUID().toString();
        this.syncId = "";
        this.deviceId = "";
        this.timestampIso = "";
        this.createdAtMs = System.currentTimeMillis();
        this.accountId = "";
        this.server = "";
        this.balance = 0.0;
        this.currency = "";
        this.status = "PENDING";
        this.attemptCount = 0;
        this.retryCount = 0;
        this.lastAttemptAtMs = 0L;
        this.lastError = "";
        this.uploadState = UploadState.PENDING;
    }

    public PendingSync(String syncId, String deviceId, String timestampIso, String accountId, String server, double balance, String currency, String status) {
        this.id = UUID.randomUUID().toString();
        this.syncId = syncId != null ? syncId : "";
        this.deviceId = deviceId != null ? deviceId : "";
        this.timestampIso = timestampIso != null ? timestampIso : "";
        this.createdAtMs = System.currentTimeMillis();
        this.accountId = accountId != null ? accountId : "";
        this.server = server != null ? server : "";
        this.balance = balance;
        this.currency = currency != null ? currency : "";
        this.status = status != null ? status : "VALIDATED";
        this.attemptCount = 0;
        this.retryCount = 0;
        this.lastAttemptAtMs = 0L;
        this.lastError = "";
        this.uploadState = UploadState.PENDING;
    }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("id", id);
            obj.put("syncId", syncId);
            obj.put("deviceId", deviceId);
            obj.put("timestampIso", timestampIso);
            obj.put("createdAtMs", createdAtMs);
            obj.put("accountId", accountId);
            obj.put("server", server);
            obj.put("balance", balance);
            obj.put("currency", currency);
            obj.put("status", status);
            obj.put("attemptCount", attemptCount > 0 ? attemptCount : retryCount);
            obj.put("retryCount", retryCount > 0 ? retryCount : attemptCount);
            obj.put("lastAttemptAtMs", lastAttemptAtMs);
            obj.put("lastError", lastError);
            obj.put("uploadState", uploadState != null ? uploadState.name() : UploadState.PENDING.name());
        } catch (Exception ignored) {}
        return obj;
    }

    public static PendingSync fromJson(String jsonStr) {
        if (jsonStr == null || jsonStr.isEmpty()) return null;
        try {
            JSONObject obj = new JSONObject(jsonStr);
            PendingSync p = new PendingSync();
            p.id = obj.optString("id", UUID.randomUUID().toString());
            p.syncId = obj.optString("syncId", "");
            p.deviceId = obj.optString("deviceId", "");
            p.timestampIso = obj.optString("timestampIso", "");
            p.createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis());
            p.accountId = obj.optString("accountId", "");
            p.server = obj.optString("server", "");
            p.balance = obj.optDouble("balance", 0.0);
            p.currency = obj.optString("currency", "");
            p.status = obj.optString("status", "PENDING");
            p.retryCount = obj.optInt("retryCount", 0);
            p.attemptCount = obj.optInt("attemptCount", p.retryCount);
            if (p.retryCount == 0 && p.attemptCount > 0) p.retryCount = p.attemptCount;
            p.lastAttemptAtMs = obj.optLong("lastAttemptAtMs", 0L);
            p.lastError = obj.optString("lastError", "");
            String stateStr = obj.optString("uploadState", "PENDING");
            try {
                p.uploadState = UploadState.valueOf(stateStr);
            } catch (Exception e) {
                p.uploadState = UploadState.PENDING;
            }
            return p;
        } catch (Exception e) {
            return null;
        }
    }
}
