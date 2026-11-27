package com.sync.mt5balancesync.mt5;

import com.sync.mt5balancesync.core.ErrorCode;

/**
 * AccountSwitcher interface for transitioning between accounts inside MetaTrader 5.
 */
public interface AccountSwitcher {

    class SwitchResult {
        public final boolean success;
        public final ErrorCode errorCode;
        public final String message;
        public final long latencyMs;
        public final boolean identityMatched;
        public final boolean serverMatched;
        public final boolean balanceFound;

        public SwitchResult(boolean success, ErrorCode errorCode, String message, long latencyMs,
                            boolean identityMatched, boolean serverMatched, boolean balanceFound) {
            this.success = success;
            this.errorCode = errorCode;
            this.message = message != null ? message : "";
            this.latencyMs = latencyMs;
            this.identityMatched = identityMatched;
            this.serverMatched = serverMatched;
            this.balanceFound = balanceFound;
        }

        public static SwitchResult success(long latencyMs) {
            return new SwitchResult(true, ErrorCode.NONE, "Success", latencyMs, true, true, true);
        }

        public static SwitchResult failure(ErrorCode code, String msg, long latencyMs) {
            return new SwitchResult(false, code, msg, latencyMs, false, false, false);
        }
    }

    /**
     * Attempts to switch the active MT5 session to targetAccount using loginNumber + server.
     */
    SwitchResult switchAccount(ConfiguredAccount targetAccount);

    /**
     * Restores the session to the preferred/primary account.
     */
    SwitchResult restorePreferredAccount();
}
