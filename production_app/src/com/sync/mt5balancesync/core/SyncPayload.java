package com.sync.mt5balancesync.core;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * SyncPayload encapsulates an entire multi-account sync cycle under a single master syncId.
 * Persisted locally BEFORE Google upload to guarantee crash-resilient atomic offline operations.
 */
public class SyncPayload implements Serializable {

    private static final String PREF_NAME = "mt5_sync_payload_store";
    private static final String KEY_PAYLOAD_PREFIX = "payload_";
    private static final String KEY_PENDING_LIST = "pending_payload_ids";

    public String syncId;
    public String deviceId;
    public String timestampIso;
    public String overallStatus; // SUCCESS, PARTIAL, FAILED
    public ErrorCode errorCode;
    public String errorMessage;
    public final List<AccountSnapshot> accountSnapshots;

    public SyncPayload() {
        this.syncId = UUID.randomUUID().toString();
        this.deviceId = "";
        this.timestampIso = "";
        this.overallStatus = "PENDING";
        this.errorCode = ErrorCode.NONE;
        this.errorMessage = "";
        this.accountSnapshots = new ArrayList<>();
    }

    public SyncPayload(String syncId, String deviceId, String timestampIso) {
        this.syncId = (syncId != null && !syncId.isEmpty()) ? syncId : UUID.randomUUID().toString();
        this.deviceId = deviceId != null ? deviceId : "";
        this.timestampIso = timestampIso != null ? timestampIso : "";
        this.overallStatus = "PENDING";
        this.errorCode = ErrorCode.NONE;
        this.errorMessage = "";
        this.accountSnapshots = new ArrayList<>();
    }

    public void addAccountSnapshot(AccountSnapshot snapshot) {
        if (snapshot != null) {
            this.accountSnapshots.add(snapshot);
        }
    }

    public List<OpenPositionTelemetryRow> getAllOpenPositionTelemetryRows() {
        List<OpenPositionTelemetryRow> list = new ArrayList<>();
        for (AccountSnapshot s : accountSnapshots) {
            list.addAll(s.toOpenPositionTelemetryRows());
        }
        return list;
    }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("syncId", syncId);
            obj.put("deviceId", deviceId);
            obj.put("timestampIso", timestampIso);
            obj.put("overallStatus", overallStatus);
            obj.put("errorCode", errorCode.name());
            obj.put("errorMessage", errorMessage);

            JSONArray accountsArr = new JSONArray();
            for (AccountSnapshot s : accountSnapshots) {
                accountsArr.put(s.toJson());
            }
            obj.put("accountSnapshots", accountsArr);
        } catch (Exception ignored) {}
        return obj;
    }

    public static SyncPayload fromJson(String jsonStr) {
        if (jsonStr == null || jsonStr.isEmpty()) return null;
        try {
            JSONObject obj = new JSONObject(jsonStr);
            SyncPayload p = new SyncPayload();
            p.syncId = obj.optString("syncId", UUID.randomUUID().toString());
            p.deviceId = obj.optString("deviceId", "");
            p.timestampIso = obj.optString("timestampIso", "");
            p.overallStatus = obj.optString("overallStatus", "PENDING");
            String codeStr = obj.optString("errorCode", ErrorCode.NONE.name());
            try {
                p.errorCode = ErrorCode.valueOf(codeStr);
            } catch (Exception e) {
                p.errorCode = ErrorCode.NONE;
            }
            p.errorMessage = obj.optString("errorMessage", "");

            JSONArray arr = obj.optJSONArray("accountSnapshots");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject sObj = arr.optJSONObject(i);
                    if (sObj != null) {
                        p.accountSnapshots.add(AccountSnapshot.fromJson(sObj));
                    }
                }
            }
            return p;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Persists the complete SyncPayload locally before attempting Google Sheets upload.
     */
    public synchronized void persistLocally(Context context) {
        if (context == null) return;
        try {
            SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            SharedPreferences.Editor editor = prefs.edit();
            editor.putString(KEY_PAYLOAD_PREFIX + syncId, toJson().toString());

            // Track in pending list if not successful yet
            String pendingIds = prefs.getString(KEY_PENDING_LIST, "[]");
            JSONArray arr = new JSONArray(pendingIds);
            boolean found = false;
            for (int i = 0; i < arr.length(); i++) {
                if (syncId.equals(arr.optString(i))) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                arr.put(syncId);
                editor.putString(KEY_PENDING_LIST, arr.toString());
            }
            editor.apply();
        } catch (Exception ignored) {}
    }

    /**
     * Marks the payload as uploaded and removes from pending upload queue.
     */
    public static synchronized void markUploaded(Context context, String syncId) {
        if (context == null || syncId == null) return;
        try {
            SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            String pendingIds = prefs.getString(KEY_PENDING_LIST, "[]");
            JSONArray arr = new JSONArray(pendingIds);
            JSONArray updated = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                String id = arr.optString(i);
                if (!syncId.equals(id)) {
                    updated.put(id);
                }
            }
            prefs.edit().putString(KEY_PENDING_LIST, updated.toString()).apply();
        } catch (Exception ignored) {}
    }

    /**
     * Retrieves all pending payloads awaiting upload retry.
     */
    public static synchronized List<SyncPayload> getPendingPayloads(Context context) {
        List<SyncPayload> list = new ArrayList<>();
        if (context == null) return list;
        try {
            SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            String pendingIds = prefs.getString(KEY_PENDING_LIST, "[]");
            JSONArray arr = new JSONArray(pendingIds);
            for (int i = 0; i < arr.length(); i++) {
                String id = arr.optString(i);
                String jsonStr = prefs.getString(KEY_PAYLOAD_PREFIX + id, null);
                if (jsonStr != null) {
                    SyncPayload p = fromJson(jsonStr);
                    if (p != null) list.add(p);
                }
            }
        } catch (Exception ignored) {}
        return list;
    }
}
