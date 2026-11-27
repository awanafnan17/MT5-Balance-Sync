package com.sync.mt5balancesync.core;

/**
 * Deterministic states for the on-demand single-account MT5 Balance Sync transaction.
 */
public enum State {
    IDLE,
    ENVIRONMENT_CHECK,
    SHIZUKU_CHECK,
    DEVICE_LOCK_CHECK,
    WAKE_DEVICE,
    OPEN_MT5,
    WAIT_MT5,
    VERIFY_MT5_STATE,
    NAVIGATE_TO_BALANCE_STATE,
    VERIFY_ACCOUNT,
    WAIT_FOR_ACCOUNT_DATA,
    READ_BALANCE,
    VALIDATE_BALANCE,
    CREATE_TRANSACTION,
    SYNC_GOOGLE,
    COMPLETE,
    ERROR
}
