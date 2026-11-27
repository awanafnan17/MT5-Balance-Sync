package com.sync.mt5balancesync.google;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Manages local persistence and retrieval of pending Google Sheets balance uploads.
 * Guarantees duplicate defense, idempotent tracking, and offline retention.
 */
public class PendingSyncQueue {

    private static final String PREF_NAME = "mt5_pending_sync_queue";
    private static final String KEY_PENDING = "pending_syncs_json";

    private final SharedPreferences prefs;

    public PendingSyncQueue(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public synchronized List<PendingSync> getAllPending() {
        List<PendingSync> activeList = new ArrayList<>();
        for (PendingSync p : loadAllFromStorage()) {
            if (p.uploadState != PendingSync.UploadState.UPLOADED) {
                activeList.add(p);
            }
        }
        return activeList;
    }

    public synchronized List<PendingSync> getAllHistory() {
        return loadAllFromStorage();
    }

    public synchronized void addPending(PendingSync item) {
        if (item == null) return;
        List<PendingSync> list = loadAllFromStorage();

        // Idempotency: Check if item with identical syncId already exists
        boolean updated = false;
        for (int i = 0; i < list.size(); i++) {
            PendingSync existing = list.get(i);
            if (existing.syncId != null && !existing.syncId.isEmpty() && existing.syncId.equals(item.syncId)) {
                // If existing is already UPLOADED, prevent duplicate upload
                if (existing.uploadState == PendingSync.UploadState.UPLOADED) {
                    return;
                }
                list.set(i, item);
                updated = true;
                break;
            }
        }

        if (!updated) {
            list.add(item);
        }
        saveAll(list);
    }

    public synchronized void updatePending(PendingSync item) {
        if (item == null) return;
        List<PendingSync> list = loadAllFromStorage();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(item.id)) {
                list.set(i, item);
                saveAll(list);
                return;
            }
        }
    }

    public synchronized void markUploaded(String id) {
        List<PendingSync> list = loadAllFromStorage();
        for (PendingSync p : list) {
            if (p.id.equals(id)) {
                p.uploadState = PendingSync.UploadState.UPLOADED;
                p.lastAttemptAtMs = System.currentTimeMillis();
                saveAll(list);
                return;
            }
        }
    }

    public synchronized void removePending(String id) {
        List<PendingSync> list = loadAllFromStorage();
        boolean removed = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(id)) {
                list.remove(i);
                removed = true;
                break;
            }
        }
        if (removed) {
            saveAll(list);
        }
    }

    public synchronized int getPendingCount() {
        return getAllPending().size();
    }

    public synchronized void clear() {
        prefs.edit().remove(KEY_PENDING).apply();
    }

    private List<PendingSync> loadAllFromStorage() {
        List<PendingSync> list = new ArrayList<>();
        String jsonStr = prefs.getString(KEY_PENDING, null);
        if (jsonStr != null && !jsonStr.isEmpty()) {
            try {
                JSONArray arr = new JSONArray(jsonStr);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject obj = arr.getJSONObject(i);
                    PendingSync p = PendingSync.fromJson(obj.toString());
                    if (p != null) {
                        list.add(p);
                    }
                }
            } catch (Exception ignored) {}
        }
        return list;
    }

    private void saveAll(List<PendingSync> list) {
        JSONArray arr = new JSONArray();
        for (PendingSync p : list) {
            arr.put(p.toJson());
        }
        prefs.edit().putString(KEY_PENDING, arr.toString()).apply();
    }
}
