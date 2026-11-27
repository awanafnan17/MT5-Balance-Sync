package com.sync.mt5balancesync.core;

import org.json.JSONObject;

import java.io.Serializable;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * OpenPositionTelemetryRow models a single flat telemetry record for the
 * canonical "OpenPositionTelemetry" Google Sheets tab.
 *
 * Exactly 11 Columns in exact order:
 * 1. Timestamp (yyyy-MM-dd HH:mm:ss UTC)
 * 2. Sync ID
 * 3. Account ID
 * 4. Base Balance
 * 5. Net Equity
 * 6. Free Margin
 * 7. Instrument
 * 8. Lot Size
 * 9. Entry Price
 * 10. Current Price
 * 11. Running PnL
 *
 * Internal metadata:
 * - zeroPositionSentinel: true when structurally proven zero positions
 * - positionIndex: structural position container index
 */
public class OpenPositionTelemetryRow implements Serializable {

    public String timestamp;
    public String masterSyncId;
    public String accountId;
    public double baseBalance;
    public double netEquity;
    public double freeMargin;
    public String instrument;
    public double lotSize;
    public double entryPrice;
    public double currentPrice;
    public double runningPnL;
    public boolean zeroPositionSentinel;
    public int positionIndex;

    public OpenPositionTelemetryRow() {
        this.timestamp = "";
        this.masterSyncId = "";
        this.accountId = "";
        this.baseBalance = 0.0;
        this.netEquity = 0.0;
        this.freeMargin = 0.0;
        this.instrument = "NONE";
        this.lotSize = 0.0;
        this.entryPrice = 0.0;
        this.currentPrice = 0.0;
        this.runningPnL = 0.0;
        this.zeroPositionSentinel = false;
        this.positionIndex = 0;
    }

    public OpenPositionTelemetryRow(String timestamp, String masterSyncId, String accountId,
                                   double baseBalance, double netEquity, double freeMargin,
                                   String instrument, double lotSize, double entryPrice,
                                   double currentPrice, double runningPnL,
                                   boolean zeroPositionSentinel, int positionIndex) {
        this.timestamp = timestamp != null ? timestamp : "";
        this.masterSyncId = masterSyncId != null ? masterSyncId : "";
        this.accountId = accountId != null ? accountId : "";
        this.baseBalance = baseBalance;
        this.netEquity = netEquity;
        this.freeMargin = freeMargin;
        this.instrument = instrument != null ? instrument : "NONE";
        this.lotSize = lotSize;
        this.entryPrice = entryPrice;
        this.currentPrice = currentPrice;
        this.runningPnL = runningPnL;
        this.zeroPositionSentinel = zeroPositionSentinel;
        this.positionIndex = positionIndex;
    }

    /**
     * Factory for zero-position sentinel row.
     * Structurally proven empty state: Instrument=NONE, Lot Size=0.00, Entry Price=0.00,
     * Current Price=0.00, Running PnL=0.00, with real Balance, Equity, and Free Margin.
     */
    public static OpenPositionTelemetryRow createSentinel(String timestamp, String masterSyncId,
                                                          String accountId, double baseBalance,
                                                          double netEquity, double freeMargin) {
        return new OpenPositionTelemetryRow(
                timestamp, masterSyncId, accountId,
                baseBalance, netEquity, freeMargin,
                "NONE", 0.0, 0.0, 0.0, 0.0,
                true, 0
        );
    }

    /**
     * Deterministic internal row idempotency key.
     * Incorporates masterSyncId, accountId, and positionIndex / ZERO_POSITION.
     */
    public String getIdempotencyKey() {
        if (zeroPositionSentinel) {
            return masterSyncId + ":" + accountId + ":ZERO_POSITION";
        }
        return masterSyncId + ":" + accountId + ":" + positionIndex;
    }

    /**
     * Formats price according to instrument conventions:
     * - 0.00 for sentinel / zero
     * - 5 decimal places for forex (< 100.0) e.g. 1.10250, 1.08500
     * - 2 decimal places for indices/metals (>= 100.0) e.g. 2510.50
     */
    public static String formatPrice(double price) {
        if (price == 0.0) return "0.00";
        if (Math.abs(price) < 100.0) {
            return String.format(Locale.US, "%.5f", price);
        }
        return String.format(Locale.US, "%.2f", price);
    }

    public static String formatDisplayTimestamp(Date date) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
        return sdf.format(date != null ? date : new Date());
    }

    public static String toDisplayTimestamp(String isoOrFormatted) {
        if (isoOrFormatted == null || isoOrFormatted.trim().isEmpty()) {
            return formatDisplayTimestamp(new Date());
        }
        if (isoOrFormatted.matches("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}$")) {
            return isoOrFormatted;
        }
        try {
            SimpleDateFormat isoSdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            isoSdf.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = isoSdf.parse(isoOrFormatted);
            return formatDisplayTimestamp(d);
        } catch (Exception e) {
            return isoOrFormatted;
        }
    }

    /**
     * Converts to exact 11 Google Sheet values in canonical order:
     * Timestamp, Sync ID, Account ID, Base Balance, Net Equity, Free Margin,
     * Instrument, Lot Size, Entry Price, Current Price, Running PnL.
     */
    public List<Object> toGoogleRow() {
        List<Object> row = new ArrayList<>(11);
        row.add(toDisplayTimestamp(timestamp));
        row.add(masterSyncId);
        row.add(accountId);
        row.add(String.format(Locale.US, "%.2f", baseBalance));
        row.add(String.format(Locale.US, "%.2f", netEquity));
        row.add(String.format(Locale.US, "%.2f", freeMargin));
        row.add(instrument);
        row.add(String.format(Locale.US, "%.2f", lotSize));
        row.add(formatPrice(entryPrice));
        row.add(formatPrice(currentPrice));
        row.add(String.format(Locale.US, "%.2f", runningPnL));
        return row;
    }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("timestamp", timestamp);
            obj.put("masterSyncId", masterSyncId);
            obj.put("accountId", accountId);
            obj.put("baseBalance", baseBalance);
            obj.put("netEquity", netEquity);
            obj.put("freeMargin", freeMargin);
            obj.put("instrument", instrument);
            obj.put("lotSize", lotSize);
            obj.put("entryPrice", entryPrice);
            obj.put("currentPrice", currentPrice);
            obj.put("runningPnL", runningPnL);
            obj.put("zeroPositionSentinel", zeroPositionSentinel);
            obj.put("positionIndex", positionIndex);
        } catch (Exception ignored) {}
        return obj;
    }

    public static OpenPositionTelemetryRow fromJson(JSONObject obj) {
        if (obj == null) return null;
        OpenPositionTelemetryRow row = new OpenPositionTelemetryRow();
        row.timestamp = obj.optString("timestamp", "");
        row.masterSyncId = obj.optString("masterSyncId", "");
        row.accountId = obj.optString("accountId", "");
        row.baseBalance = obj.optDouble("baseBalance", 0.0);
        row.netEquity = obj.optDouble("netEquity", 0.0);
        row.freeMargin = obj.optDouble("freeMargin", 0.0);
        row.instrument = obj.optString("instrument", "NONE");
        row.lotSize = obj.optDouble("lotSize", 0.0);
        row.entryPrice = obj.optDouble("entryPrice", 0.0);
        row.currentPrice = obj.optDouble("currentPrice", 0.0);
        row.runningPnL = obj.optDouble("runningPnL", 0.0);
        row.zeroPositionSentinel = obj.optBoolean("zeroPositionSentinel", false);
        row.positionIndex = obj.optInt("positionIndex", 0);
        return row;
    }
}
