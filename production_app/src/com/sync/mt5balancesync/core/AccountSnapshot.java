package com.sync.mt5balancesync.core;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * AccountSnapshot represents the full account-level and Trade-view state of an MT5 account at sync time.
 * Fields: Balance, Equity, Free Margin, Margin (Nullable), Margin Level (Nullable), Open Trade Count, Total Floating P/L.
 */
public class AccountSnapshot implements Serializable {

    public String syncId;
    public String deviceId;
    public String timestampIso;
    public String accountId;
    public String server;
    public String accountName;
    public double balance;
    public double equity;
    public Double margin;       // Nullable if not exposed
    public double freeMargin;
    public Double marginLevel;  // Nullable if not exposed
    public int openTradeCount;
    public Double totalFloatingPnL; // 0.0 when zero-positions structurally proven, else null
    public String currency;
    public String status;       // "SUCCESS", "NO_OPEN_POSITIONS", "FAILED", etc.
    public String failureReason;
    public final List<OpenTradeMetric> openTrades;

    public AccountSnapshot() {
        this.syncId = "";
        this.deviceId = "";
        this.timestampIso = "";
        this.accountId = "";
        this.server = "";
        this.accountName = "";
        this.balance = 0.0;
        this.equity = 0.0;
        this.margin = null;
        this.freeMargin = 0.0;
        this.marginLevel = null;
        this.openTradeCount = 0;
        this.totalFloatingPnL = null;
        this.currency = "";
        this.status = "SUCCESS";
        this.failureReason = "";
        this.openTrades = new ArrayList<>();
    }

    public AccountSnapshot(String syncId, String deviceId, String timestampIso,
                           String accountId, String server, String accountName,
                           double balance, double equity, Double margin,
                           double freeMargin, Double marginLevel,
                           int openTradeCount, Double totalFloatingPnL,
                           String currency, String status) {
        this.syncId = syncId != null ? syncId : "";
        this.deviceId = deviceId != null ? deviceId : "";
        this.timestampIso = timestampIso != null ? timestampIso : "";
        this.accountId = accountId != null ? accountId : "";
        this.server = server != null ? server : "";
        this.accountName = accountName != null ? accountName : "";
        this.balance = balance;
        this.equity = equity;
        this.margin = margin;
        this.freeMargin = freeMargin;
        this.marginLevel = marginLevel;
        this.openTradeCount = openTradeCount;
        this.totalFloatingPnL = totalFloatingPnL;
        this.currency = currency != null ? currency : "";
        this.status = status != null ? status : "SUCCESS";
        this.failureReason = "";
        this.openTrades = new ArrayList<>();
    }

    public void addTrade(OpenTradeMetric trade) {
        if (trade != null) {
            this.openTrades.add(trade);
        }
    }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("syncId", syncId);
            obj.put("deviceId", deviceId);
            obj.put("timestampIso", timestampIso);
            obj.put("accountId", accountId);
            obj.put("server", server);
            obj.put("accountName", accountName);
            obj.put("balance", balance);
            obj.put("equity", equity);
            if (margin != null) {
                obj.put("margin", margin.doubleValue());
            } else {
                obj.put("margin", JSONObject.NULL);
            }
            obj.put("freeMargin", freeMargin);
            if (marginLevel != null) {
                obj.put("marginLevel", marginLevel.doubleValue());
            } else {
                obj.put("marginLevel", JSONObject.NULL);
            }
            obj.put("openTradeCount", openTradeCount);
            if (totalFloatingPnL != null) {
                obj.put("totalFloatingPnL", totalFloatingPnL.doubleValue());
            } else {
                obj.put("totalFloatingPnL", JSONObject.NULL);
            }
            obj.put("currency", currency);
            obj.put("status", status);
            obj.put("failureReason", failureReason);

            JSONArray tradesArr = new JSONArray();
            for (OpenTradeMetric t : openTrades) {
                tradesArr.put(t.toJson());
            }
            obj.put("openTrades", tradesArr);
        } catch (Exception ignored) {}
        return obj;
    }

    public static AccountSnapshot fromJson(JSONObject obj) {
        if (obj == null) return null;
        AccountSnapshot s = new AccountSnapshot();
        s.syncId = obj.optString("syncId", "");
        s.deviceId = obj.optString("deviceId", "");
        s.timestampIso = obj.optString("timestampIso", "");
        s.accountId = obj.optString("accountId", "");
        s.server = obj.optString("server", "");
        s.accountName = obj.optString("accountName", "");
        s.balance = obj.optDouble("balance", 0.0);
        s.equity = obj.optDouble("equity", 0.0);
        if (obj.has("margin") && !obj.isNull("margin")) {
            s.margin = obj.optDouble("margin");
        }
        s.freeMargin = obj.optDouble("freeMargin", 0.0);
        if (obj.has("marginLevel") && !obj.isNull("marginLevel")) {
            s.marginLevel = obj.optDouble("marginLevel");
        }
        s.openTradeCount = obj.optInt("openTradeCount", 0);
        if (obj.has("totalFloatingPnL") && !obj.isNull("totalFloatingPnL")) {
            s.totalFloatingPnL = obj.optDouble("totalFloatingPnL");
        }
        s.currency = obj.optString("currency", "");
        s.status = obj.optString("status", "SUCCESS");
        s.failureReason = obj.optString("failureReason", "");

        JSONArray arr = obj.optJSONArray("openTrades");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject tObj = arr.optJSONObject(i);
                if (tObj != null) {
                    s.openTrades.add(OpenTradeMetric.fromJson(tObj));
                }
            }
        }
        return s;
    }

    /**
     * Columns:
     * Timestamp, Sync ID, Device ID, Account, Server, Balance, Equity, Margin,
     * Free Margin, Margin Level, Open Trade Count, Total Floating P/L, Currency, Status
     */
    public List<Object> toAccountMetricsGoogleRow() {
        List<Object> row = new ArrayList<>();
        row.add(timestampIso);
        row.add(syncId);
        row.add(deviceId);
        row.add(accountId);
        row.add(server);
        row.add(balance);
        row.add(equity);
        row.add(margin != null ? margin : "");
        row.add(freeMargin);
        row.add(marginLevel != null ? marginLevel : "");
        row.add(openTradeCount);
        row.add(totalFloatingPnL != null ? totalFloatingPnL : "");
        row.add(currency);
        row.add(status);
        return row;
    }

    /**
     * Preserves legacy Sheet1 format (8 columns):
     * Timestamp, Sync ID, Device ID, Account, Server, Balance, Currency, Status
     */
    public List<Object> toLegacySheet1Row() {
        List<Object> row = new ArrayList<>();
        row.add(timestampIso);
        row.add(syncId);
        row.add(deviceId);
        row.add(accountId);
        row.add(server);
        row.add(balance);
        row.add(currency);
        row.add(status);
        return row;
    }

    /**
     * Generates OpenPositionTelemetry rows:
     * - Exactly N rows for N open positions
     * - Exactly 1 sentinel row (Instrument=NONE) if zero positions structurally proven (openTradeCount == 0)
     */
    public List<OpenPositionTelemetryRow> toOpenPositionTelemetryRows() {
        List<OpenPositionTelemetryRow> rows = new ArrayList<>();
        if ("FAILED".equalsIgnoreCase(status)) {
            // Do not append corrupted or incomplete rows for failed captures
            return rows;
        }
        if (openTradeCount == 0 || openTrades.isEmpty()) {
            rows.add(OpenPositionTelemetryRow.createSentinel(
                    timestampIso, syncId, accountId, balance, equity, freeMargin
            ));
        } else {
            for (OpenTradeMetric ot : openTrades) {
                rows.add(new OpenPositionTelemetryRow(
                        timestampIso, syncId, accountId,
                        balance, equity, freeMargin,
                        ot.symbol, ot.lots, ot.openPrice, ot.currentPrice, ot.floatingPnL,
                        false, ot.tradeIndex
                ));
            }
        }
        return rows;
    }
}
