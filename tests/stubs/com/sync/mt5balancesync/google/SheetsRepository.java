package com.sync.mt5balancesync.google;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class SheetsRepository {
    private SheetsRepository() {}

    public static final List<String> OPEN_POSITION_TELEMETRY_COLUMNS = Arrays.asList(
            "Timestamp", "Sync ID", "Account ID", "Base Balance", "Net Equity",
            "Free Margin", "Instrument", "Lot Size", "Entry Price", "Current Price",
            "Running PnL"
    );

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
}

