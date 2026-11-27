package com.sync.mt5balancesync.core;

import org.json.JSONObject;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * OpenTradeMetric models a single isolated open trading position extracted from MT5 Trade view.
 * Guarantees structural isolation (EURUSD from container 1 never mixes with P/L of container 2).
 */
public class OpenTradeMetric implements Serializable {

    public String syncId;
    public String deviceId;
    public String timestampIso;
    public String accountId;
    public String server;
    public int tradeIndex;
    public String symbol;
    public String direction; // BUY, SELL, etc.
    public double lots;
    public double openPrice;
    public double currentPrice;
    public Double stopLoss;   // Nullable
    public Double takeProfit; // Nullable
    public double floatingPnL;
    public String currency;
    public String status;     // "OPEN", "NO_OPEN_POSITIONS", etc.

    public OpenTradeMetric() {
        this.syncId = "";
        this.deviceId = "";
        this.timestampIso = "";
        this.accountId = "";
        this.server = "";
        this.tradeIndex = 0;
        this.symbol = "";
        this.direction = "";
        this.lots = 0.0;
        this.openPrice = 0.0;
        this.currentPrice = 0.0;
        this.stopLoss = null;
        this.takeProfit = null;
        this.floatingPnL = 0.0;
        this.currency = "";
        this.status = "OPEN";
    }

    public OpenTradeMetric(String syncId, String deviceId, String timestampIso,
                           String accountId, String server, int tradeIndex,
                           String symbol, String direction, double lots,
                           double openPrice, double currentPrice,
                           Double stopLoss, Double takeProfit,
                           double floatingPnL, String currency, String status) {
        this.syncId = syncId != null ? syncId : "";
        this.deviceId = deviceId != null ? deviceId : "";
        this.timestampIso = timestampIso != null ? timestampIso : "";
        this.accountId = accountId != null ? accountId : "";
        this.server = server != null ? server : "";
        this.tradeIndex = tradeIndex;
        this.symbol = symbol != null ? symbol : "";
        this.direction = direction != null ? direction : "";
        this.lots = lots;
        this.openPrice = openPrice;
        this.currentPrice = currentPrice;
        this.stopLoss = stopLoss;
        this.takeProfit = takeProfit;
        this.floatingPnL = floatingPnL;
        this.currency = currency != null ? currency : "";
        this.status = status != null ? status : "OPEN";
    }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("syncId", syncId);
            obj.put("deviceId", deviceId);
            obj.put("timestampIso", timestampIso);
            obj.put("accountId", accountId);
            obj.put("server", server);
            obj.put("tradeIndex", tradeIndex);
            obj.put("symbol", symbol);
            obj.put("direction", direction);
            obj.put("lots", lots);
            obj.put("openPrice", openPrice);
            obj.put("currentPrice", currentPrice);
            if (stopLoss != null) {
                obj.put("stopLoss", stopLoss.doubleValue());
            } else {
                obj.put("stopLoss", JSONObject.NULL);
            }
            if (takeProfit != null) {
                obj.put("takeProfit", takeProfit.doubleValue());
            } else {
                obj.put("takeProfit", JSONObject.NULL);
            }
            obj.put("floatingPnL", floatingPnL);
            obj.put("currency", currency);
            obj.put("status", status);
        } catch (Exception ignored) {}
        return obj;
    }

    public static OpenTradeMetric fromJson(JSONObject obj) {
        if (obj == null) return null;
        OpenTradeMetric m = new OpenTradeMetric();
        m.syncId = obj.optString("syncId", "");
        m.deviceId = obj.optString("deviceId", "");
        m.timestampIso = obj.optString("timestampIso", "");
        m.accountId = obj.optString("accountId", "");
        m.server = obj.optString("server", "");
        m.tradeIndex = obj.optInt("tradeIndex", 0);
        m.symbol = obj.optString("symbol", "");
        m.direction = obj.optString("direction", "");
        m.lots = obj.optDouble("lots", 0.0);
        m.openPrice = obj.optDouble("openPrice", 0.0);
        m.currentPrice = obj.optDouble("currentPrice", 0.0);
        if (obj.has("stopLoss") && !obj.isNull("stopLoss")) {
            m.stopLoss = obj.optDouble("stopLoss");
        }
        if (obj.has("takeProfit") && !obj.isNull("takeProfit")) {
            m.takeProfit = obj.optDouble("takeProfit");
        }
        m.floatingPnL = obj.optDouble("floatingPnL", 0.0);
        m.currency = obj.optString("currency", "");
        m.status = obj.optString("status", "OPEN");
        return m;
    }

    /**
     * Columns:
     * Timestamp, Sync ID, Device ID, Account, Server, Trade Index, Symbol,
     * Direction, Lots, Open Price, Current Price, Stop Loss, Take Profit,
     * Floating P/L, Currency, Status
     */
    public List<Object> toGoogleRow() {
        List<Object> row = new ArrayList<>();
        row.add(timestampIso);
        row.add(syncId);
        row.add(deviceId);
        row.add(accountId);
        row.add(server);
        row.add(tradeIndex);
        row.add(symbol);
        row.add(direction);
        row.add(lots);
        row.add(openPrice);
        row.add(currentPrice);
        row.add(stopLoss != null ? stopLoss : "");
        row.add(takeProfit != null ? takeProfit : "");
        row.add(floatingPnL);
        row.add(currency);
        row.add(status);
        return row;
    }
}
