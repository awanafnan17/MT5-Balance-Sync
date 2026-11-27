package com.sync.mt5balancesync.google;

public final class GoogleAuthManager {
    private GoogleAuthManager() {}

    public static String extractSpreadsheetId(String input) {
        if (input == null) return "";
        String trimmed = input.trim();
        String marker = "/spreadsheets/d/";
        if (!trimmed.contains(marker)) return trimmed;
        int start = trimmed.indexOf(marker) + marker.length();
        int end = trimmed.indexOf('/', start);
        if (end == -1) end = trimmed.indexOf('?', start);
        return end == -1 ? trimmed.substring(start) : trimmed.substring(start, end);
    }
}

