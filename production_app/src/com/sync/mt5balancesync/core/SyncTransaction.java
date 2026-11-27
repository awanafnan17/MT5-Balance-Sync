package com.sync.mt5balancesync.core;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * SyncTransaction models an individual on-demand sync execution.
 * Multi-account collections are supported via accountResults list.
 */
public class SyncTransaction implements Serializable {

    public static class AccountReading implements Serializable {
        public String accountId;
        public String server;
        public String accountName;
        public double balance;
        public String currency;
        public String status; // SUCCESS, TIMEOUT, FAILED

        public AccountReading(String accountId, String server, String accountName, double balance, String currency, String status) {
            this.accountId = accountId != null ? accountId : "";
            this.server = server != null ? server : "";
            this.accountName = accountName != null ? accountName : "";
            this.balance = balance;
            this.currency = currency != null ? currency : "";
            this.status = status != null ? status : "SUCCESS";
        }
    }

    public final String syncId;
    public final long startedAtMs;
    public long completedAtMs;
    public String deviceId;
    public final List<AccountReading> accountResults;
    public String networkState;
    public String googleStatus; // SUCCESS, QUEUED_OFFLINE, FAILED
    public String finalStatus;  // SUCCESS, PARTIAL, FAILED
    public ErrorCode errorCode;
    public String errorMessage;

    public SyncTransaction(String deviceId) {
        this.syncId = UUID.randomUUID().toString();
        this.startedAtMs = System.currentTimeMillis();
        this.completedAtMs = 0;
        this.deviceId = deviceId != null ? deviceId : "UNKNOWN_DEVICE";
        this.accountResults = new ArrayList<>();
        this.networkState = "UNKNOWN";
        this.googleStatus = "PENDING";
        this.finalStatus = "PENDING";
        this.errorCode = ErrorCode.NONE;
        this.errorMessage = "";
    }

    public void addAccountResult(AccountReading reading) {
        this.accountResults.add(reading);
    }

    public void finalizeTransaction(String status, ErrorCode code, String msg) {
        this.completedAtMs = System.currentTimeMillis();
        this.finalStatus = status;
        this.errorCode = code;
        this.errorMessage = msg != null ? msg : "";
    }
}
