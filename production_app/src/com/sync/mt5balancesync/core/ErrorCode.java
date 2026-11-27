package com.sync.mt5balancesync.core;

/**
 * Standardized error codes for the MT5 Balance Sync system.
 */
public enum ErrorCode {
    NONE("No error"),
    DEVICE_LOCKED("Phone screen is locked with PIN/Pattern/Password. Please unlock your device."),
    SHIZUKU_NOT_INSTALLED("Shizuku app is not installed on this device."),
    SHIZUKU_NOT_RUNNING("Shizuku service is not running. Please open Shizuku and start it."),
    SHIZUKU_PERMISSION_DENIED("Permission to communicate with Shizuku was denied."),
    SHIZUKU_BINDER_LOST("Lost connection to Shizuku server."),
    MT5_NOT_INSTALLED("MetaTrader 5 application is not installed on this device."),
    MT5_LAUNCH_FAILED("Unable to launch or bring MetaTrader 5 to the foreground."),
    MT5_UI_UNKNOWN("Unrecognized screen layout inside MetaTrader 5."),
    CONFIGURED_ACCOUNT_NOT_FOUND("Configured account is not present in MetaTrader 5."),
    ACCOUNT_IDENTITY_MISMATCH("Active MetaTrader 5 account does not match configured account."),
    BALANCE_NOT_FOUND("Balance node was not found on the active MetaTrader 5 account card."),
    BALANCE_INVALID("Balance text could not be parsed as a valid numeric currency amount."),
    NETWORK_OFFLINE("Mobile cellular network is offline. Please enable mobile data."),
    NETWORK_TIMEOUT("Network request timed out."),
    GOOGLE_AUTH_REQUIRED("Google account authorization is required."),
    GOOGLE_UPLOAD_FAILED("Failed to synchronize row with Google Sheets."),
    UI_STATE_TIMEOUT("Timed out waiting for MetaTrader 5 screen layout to settle."),
    FEATURE_NOT_VALIDATED("Requested feature is scaffolded but not validated in this version."),
    ACCOUNT_SWITCH_FAILED("Failed to switch to target MT5 account or switch timed out."),
    POSITION_METRIC_INCOMPLETE("Failed to reliably associate all required metrics for an open position container."),
    UNKNOWN_DEVICE_BEHAVIOR("Encountered unexpected device behavior.");

    private final String userDescription;

    ErrorCode(String userDescription) {
        this.userDescription = userDescription;
    }

    public String getUserDescription() {
        return userDescription;
    }
}
