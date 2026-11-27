package com.sync.mt5balancesync.google;

import android.content.Context;

import com.sync.mt5balancesync.core.AccountSnapshot;
import com.sync.mt5balancesync.core.ErrorCode;
import com.sync.mt5balancesync.core.OpenTradeMetric;
import com.sync.mt5balancesync.core.SyncPayload;
import com.sync.mt5balancesync.network.BackoffPolicy;
import com.sync.mt5balancesync.network.ConnectivityMonitor;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * SheetsRepository handles formatting rows, ensuring required sheet tabs exist,
 * and synchronizing multi-account records (AccountMetrics, TradeMetrics, legacy Sheet1)
 * via Google Sheets REST API v4.
 */
public class SheetsRepository {

    public static volatile boolean sSimulateUploadFailure = false;

    public static final String TAB_LEGACY = "Sheet1";
    public static final String TAB_ACCOUNT_METRICS = "AccountMetrics";
    public static final String TAB_TRADE_METRICS = "TradeMetrics";
    public static final String TAB_OPEN_POSITION_TELEMETRY = "OpenPositionTelemetry";

    public static final List<String> ACCOUNT_METRICS_COLUMNS = Arrays.asList(
            "Timestamp", "Sync ID", "Device ID", "Account", "Server", "Balance",
            "Equity", "Margin", "Free Margin", "Margin Level", "Open Trade Count",
            "Total Floating P/L", "Currency", "Status"
    );

    public static final List<String> TRADE_METRICS_COLUMNS = Arrays.asList(
            "Timestamp", "Sync ID", "Device ID", "Account", "Server", "Trade Index",
            "Symbol", "Direction", "Lots", "Open Price", "Current Price", "Stop Loss",
            "Take Profit", "Floating P/L", "Currency", "Status"
    );

    public static final List<String> OPEN_POSITION_TELEMETRY_COLUMNS = Arrays.asList(
            "Timestamp", "Sync ID", "Account ID", "Base Balance", "Net Equity",
            "Free Margin", "Instrument", "Lot Size", "Entry Price", "Current Price",
            "Running PnL"
    );

    private final Context context;
    private final GoogleAuthManager authManager;
    private final PendingSyncQueue pendingQueue;
    private final BackoffPolicy backoffPolicy;

    public SheetsRepository(Context context) {
        this.context = context.getApplicationContext();
        this.authManager = new GoogleAuthManager(context);
        this.pendingQueue = new PendingSyncQueue(context);
        this.backoffPolicy = new BackoffPolicy(3, 1000, 2.0);
    }

    public static List<Object> generateRow(String timestamp, String syncId, String deviceId,
                                           String account, String server, double balance,
                                           String currency, String status) {
        List<Object> row = new ArrayList<>();
        row.add(timestamp != null ? timestamp : "");
        row.add(syncId != null ? syncId : "");
        row.add(deviceId != null ? deviceId : "");
        row.add(account != null ? account : "");
        row.add(server != null ? server : "");
        row.add(balance);
        row.add(currency != null ? currency : "");
        row.add(status != null ? status : "");
        return row;
    }

    public static class VerificationResult {
        public final boolean success;
        public final int httpCode;
        public final String accountEmail;
        public final String details;
        public final String errorMessage;

        public VerificationResult(boolean success, int httpCode, String email, String details, String error) {
            this.success = success;
            this.httpCode = httpCode;
            this.accountEmail = email != null ? email : "";
            this.details = details != null ? details : "";
            this.errorMessage = error != null ? error : "";
        }
    }

    public VerificationResult verifyWriteAccess() {
        String email = authManager.getAccountEmail();
        String spreadsheetId = authManager.getSpreadsheetId();
        if (email.isEmpty() || spreadsheetId.isEmpty()) {
            return new VerificationResult(false, 0, email, "", "Missing Google account or spreadsheet ID");
        }
        String token = authManager.getOrRefreshToken();
        if (token == null || token.isEmpty()) {
            return new VerificationResult(false, 0, email, "", "Unable to acquire or refresh OAuth access token");
        }
        try {
            ensureTabExists(spreadsheetId, TAB_ACCOUNT_METRICS, token, ACCOUNT_METRICS_COLUMNS);
            ensureTabExists(spreadsheetId, TAB_OPEN_POSITION_TELEMETRY, token, OPEN_POSITION_TELEMETRY_COLUMNS);
            String content = readSheetValues(spreadsheetId, TAB_OPEN_POSITION_TELEMETRY + "!A1:K1", token);
            return new VerificationResult(true, 200, email, content, "");
        } catch (Exception e) {
            return new VerificationResult(false, 500, email, "", e.getMessage());
        }
    }

    public String readSheetValues(String spreadsheetId, String range, String accessToken) throws Exception {
        String urlStr = "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId + "/values/" + range;
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("GET");
        conn.setRequestProperty("Authorization", "Bearer " + accessToken);
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);

        int code = conn.getResponseCode();
        if (code >= 200 && code < 300) {
            String resp = readResponse(conn);
            conn.disconnect();
            return resp;
        } else {
            String err = readErrorResponse(conn);
            conn.disconnect();
            throw new Exception("HTTP " + code + ": " + err);
        }
    }

    public synchronized int retryPendingQueue() {
        List<SyncPayload> pendingList = SyncPayload.getPendingPayloads(context);
        int successCount = 0;
        for (SyncPayload p : pendingList) {
            UploadResult res = syncPayload(p);
            if (res.success) {
                successCount++;
            }
        }
        return successCount;
    }

    public static class UploadResult {
        public final boolean success;
        public final String status; // SUCCESS, QUEUED_OFFLINE, AUTH_REQUIRED, FAILED
        public final ErrorCode errorCode;
        public final String message;

        public UploadResult(boolean success, String status, ErrorCode errorCode, String message) {
            this.success = success;
            this.status = status;
            this.errorCode = errorCode;
            this.message = message != null ? message : "";
        }

        public static UploadResult success() {
            return new UploadResult(true, "SUCCESS", ErrorCode.NONE, "Payload uploaded successfully");
        }

        public static UploadResult queuedOffline(String reason) {
            return new UploadResult(false, "QUEUED_OFFLINE", ErrorCode.NETWORK_OFFLINE, reason);
        }

        public static UploadResult authRequired(String reason) {
            return new UploadResult(false, "AUTH_REQUIRED", ErrorCode.GOOGLE_AUTH_REQUIRED, reason);
        }

        public static UploadResult failure(ErrorCode code, String msg) {
            return new UploadResult(false, "FAILED", code, msg);
        }
    }

    /**
     * Synchronizes a complete multi-account SyncPayload to Google Sheets:
     * 1. Preserves legacy Sheet1
     * 2. Appends AccountMetrics tab
     * 3. Appends TradeMetrics tab (if open positions exist)
     */
    public UploadResult syncPayload(SyncPayload payload) {
        if (payload == null || payload.accountSnapshots.isEmpty()) {
            return UploadResult.failure(ErrorCode.BALANCE_INVALID, "Payload contains no account data");
        }

        // Persist locally BEFORE Google upload
        payload.persistLocally(context);

        String spreadsheetId = authManager.getSpreadsheetId();
        String accessToken = authManager.getOrRefreshToken();

        if (spreadsheetId.isEmpty() || accessToken.isEmpty()) {
            return UploadResult.authRequired("Spreadsheet or Google authorization missing. Queued locally.");
        }

        boolean simulateFailure = com.sync.mt5balancesync.BuildConfig.ENABLE_ENGINEERING_HOOKS && sSimulateUploadFailure;
        if (!ConnectivityMonitor.isOnline(context) || simulateFailure) {
            return UploadResult.queuedOffline("Device is offline. Queued locally.");
        }

        try {
            // Ensure tabs and headers exist
            ensureTabExists(spreadsheetId, TAB_ACCOUNT_METRICS, accessToken, ACCOUNT_METRICS_COLUMNS);
            ensureTabExists(spreadsheetId, TAB_TRADE_METRICS, accessToken, TRADE_METRICS_COLUMNS);
            ensureTabExists(spreadsheetId, TAB_OPEN_POSITION_TELEMETRY, accessToken, OPEN_POSITION_TELEMETRY_COLUMNS);

            boolean duplicateDetected = hasSyncId(spreadsheetId, TAB_OPEN_POSITION_TELEMETRY, payload.syncId, accessToken);
            if (!duplicateDetected) {
                // 1. Append legacy Sheet1 rows
                List<List<Object>> legacyRows = new ArrayList<>();
                for (AccountSnapshot s : payload.accountSnapshots) {
                    legacyRows.add(s.toLegacySheet1Row());
                }
                sendBatchAppendRequest(spreadsheetId, TAB_LEGACY + "!A:H", accessToken, legacyRows);

                // 2. Append AccountMetrics rows
                List<List<Object>> accountRows = new ArrayList<>();
                for (AccountSnapshot s : payload.accountSnapshots) {
                    accountRows.add(s.toAccountMetricsGoogleRow());
                }
                sendBatchAppendRequest(spreadsheetId, TAB_ACCOUNT_METRICS + "!A:N", accessToken, accountRows);

                // 3. Append TradeMetrics rows (if open positions exist)
                List<List<Object>> tradeRows = new ArrayList<>();
                for (AccountSnapshot s : payload.accountSnapshots) {
                    for (OpenTradeMetric t : s.openTrades) {
                        tradeRows.add(t.toGoogleRow());
                    }
                }
                if (!tradeRows.isEmpty()) {
                    sendBatchAppendRequest(spreadsheetId, TAB_TRADE_METRICS + "!A:P", accessToken, tradeRows);
                }

                // 4. Append OpenPositionTelemetry rows (canonical clean reporting matrix)
                List<List<Object>> telemetryRows = new ArrayList<>();
                for (AccountSnapshot s : payload.accountSnapshots) {
                    for (com.sync.mt5balancesync.core.OpenPositionTelemetryRow row : s.toOpenPositionTelemetryRows()) {
                        telemetryRows.add(row.toGoogleRow());
                    }
                }
                if (!telemetryRows.isEmpty()) {
                    sendBatchAppendRequest(spreadsheetId, TAB_OPEN_POSITION_TELEMETRY + "!A:K", accessToken, telemetryRows);
                }
            }

            // Mark uploaded in local storage
            SyncPayload.markUploaded(context, payload.syncId);
            return UploadResult.success();

        } catch (Exception e) {
            return UploadResult.queuedOffline("Upload failed: " + e.getMessage() + ". Retained in offline queue.");
        }
    }

    public boolean hasSyncId(String spreadsheetId, String tabName, String syncId, String accessToken) {
        if (syncId == null || syncId.isEmpty()) return false;
        try {
            String content = readSheetValues(spreadsheetId, tabName + "!B:B", accessToken);
            if (content != null && content.contains("\"" + syncId + "\"")) {
                return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    public synchronized void ensureTabExists(String spreadsheetId, String tabName, String accessToken, List<String> headerColumns) throws Exception {
        // Step 1: Check if tab exists via spreadsheet metadata
        String metaUrl = "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId + "?fields=sheets.properties.title";
        HttpURLConnection conn = (HttpURLConnection) new URL(metaUrl).openConnection();
        conn.setRequestMethod("GET");
        conn.setRequestProperty("Authorization", "Bearer " + accessToken);
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);

        int code = conn.getResponseCode();
        boolean tabExists = false;
        if (code >= 200 && code < 300) {
            String resp = readResponse(conn);
            JSONObject meta = new JSONObject(resp);
            JSONArray sheets = meta.optJSONArray("sheets");
            if (sheets != null) {
                for (int i = 0; i < sheets.length(); i++) {
                    JSONObject s = sheets.getJSONObject(i);
                    JSONObject props = s.optJSONObject("properties");
                    if (props != null && tabName.equalsIgnoreCase(props.optString("title"))) {
                        tabExists = true;
                        break;
                    }
                }
            }
        }
        conn.disconnect();

        // Step 2: If tab does not exist, create it via batchUpdate addSheet
        if (!tabExists) {
            String batchUrl = "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId + ":batchUpdate";
            HttpURLConnection batchConn = (HttpURLConnection) new URL(batchUrl).openConnection();
            batchConn.setRequestMethod("POST");
            batchConn.setRequestProperty("Authorization", "Bearer " + accessToken);
            batchConn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            batchConn.setDoOutput(true);

            JSONObject addSheetObj = new JSONObject();
            JSONObject props = new JSONObject();
            props.put("title", tabName);
            addSheetObj.put("properties", props);

            JSONObject req = new JSONObject();
            req.put("addSheet", addSheetObj);

            JSONArray reqs = new JSONArray();
            reqs.put(req);

            JSONObject payload = new JSONObject();
            payload.put("requests", reqs);

            try (OutputStream os = batchConn.getOutputStream()) {
                os.write(payload.toString().getBytes("UTF-8"));
                os.flush();
            }
            batchConn.getResponseCode();
            batchConn.disconnect();
        }

        // Step 3: Ensure header row exists
        String checkRange = tabName + "!A1:Z1";
        String valUrl = "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId + "/values/" + checkRange;
        HttpURLConnection valConn = (HttpURLConnection) new URL(valUrl).openConnection();
        valConn.setRequestMethod("GET");
        valConn.setRequestProperty("Authorization", "Bearer " + accessToken);

        int valCode = valConn.getResponseCode();
        boolean headerExists = false;
        if (valCode >= 200 && valCode < 300) {
            String valResp = readResponse(valConn);
            JSONObject valObj = new JSONObject(valResp);
            JSONArray vals = valObj.optJSONArray("values");
            if (vals != null && vals.length() > 0) {
                headerExists = true;
            }
        }
        valConn.disconnect();

        if (!headerExists) {
            String putUrl = "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId + "/values/" + tabName + "!A1?valueInputOption=USER_ENTERED";
            HttpURLConnection putConn = (HttpURLConnection) new URL(putUrl).openConnection();
            putConn.setRequestMethod("PUT");
            putConn.setRequestProperty("Authorization", "Bearer " + accessToken);
            putConn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            putConn.setDoOutput(true);

            JSONObject body = new JSONObject();
            JSONArray values = new JSONArray();
            JSONArray headerRow = new JSONArray();
            for (String col : headerColumns) {
                headerRow.put(col);
            }
            values.put(headerRow);
            body.put("values", values);

            try (OutputStream os = putConn.getOutputStream()) {
                os.write(body.toString().getBytes("UTF-8"));
                os.flush();
            }
            putConn.getResponseCode();
            putConn.disconnect();
        }
    }

    private boolean sendBatchAppendRequest(String spreadsheetId, String range, String accessToken, List<List<Object>> rows) throws Exception {
        if (rows.isEmpty()) return true;

        String endpoint = "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId + "/values/" + range + ":append?valueInputOption=USER_ENTERED";
        URL url = new URL(endpoint);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Authorization", "Bearer " + accessToken);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        conn.setDoOutput(true);

        JSONObject payload = new JSONObject();
        JSONArray valuesArray = new JSONArray();
        for (List<Object> row : rows) {
            JSONArray rowArray = new JSONArray();
            for (Object val : row) {
                rowArray.put(val);
            }
            valuesArray.put(rowArray);
        }
        payload.put("values", valuesArray);

        byte[] postData = payload.toString().getBytes("UTF-8");
        try (OutputStream os = conn.getOutputStream()) {
            os.write(postData);
            os.flush();
        }

        int code = conn.getResponseCode();
        if (code >= 200 && code < 300) {
            conn.disconnect();
            return true;
        } else {
            if (code == 401) {
                authManager.invalidateToken(context);
            }
            String err = readErrorResponse(conn);
            conn.disconnect();
            throw new Exception("HTTP " + code + ": " + err);
        }
    }

    private static String readResponse(HttpURLConnection conn) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    private static String readErrorResponse(HttpURLConnection conn) {
        try {
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getErrorStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
