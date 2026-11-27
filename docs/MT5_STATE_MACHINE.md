# MT5 Precondition State Machine Specification (Version 1.2.0 — Open Position Telemetry Matrix)

## 1. Overview & Architectural Philosophy

The MT5 Balance Sync transaction engine is implemented as a deterministic, finite state machine (FSM). 

Each state transition is strictly governed by **precondition verification** before any action, and **postcondition settlement verification** following the action. Blind timing delays and unverified tap chains are strictly prohibited.

**Version 1.2.0 Scope**: Generalized Multi-Account (`Account A` ↔ `Account B`) synchronization, native XML Trade-view metrics extraction, double-snapshot settlement verification (500–750ms bounded settlement loop), canonical flat `OpenPositionTelemetry` 11-column matrix, zero-position sentinel rows (`Instrument=NONE`), container-isolated open position telemetry extraction, and atomic offline payload persistence.

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> ENVIRONMENT_CHECK: User triggers "SYNC NOW"
    
    ENVIRONMENT_CHECK --> SHIZUKU_CHECK: MT5 Installed (Pass)
    ENVIRONMENT_CHECK --> ERROR: MT5 Missing
    
    SHIZUKU_CHECK --> DEVICE_LOCK_CHECK: Shizuku Running & Permitted
    SHIZUKU_CHECK --> ERROR: Shizuku Missing / Denied
    
    DEVICE_LOCK_CHECK --> WAKE_DEVICE: Screen Unlocked
    DEVICE_LOCK_CHECK --> ERROR: Keyguard Locked (DEVICE_LOCKED)
    
    WAKE_DEVICE --> OPEN_MT5: Display Awake
    
    OPEN_MT5 --> WAIT_MT5: Package Dispatched
    WAIT_MT5 --> VERIFY_MT5_STATE: Window Settled
    WAIT_MT5 --> ERROR: Timeout
    
    VERIFY_MT5_STATE --> ACCOUNT_SYNC_LOOP: Accounts Discovered
    
    state ACCOUNT_SYNC_LOOP {
        [*] --> SWITCH_TO_TARGET
        SWITCH_TO_TARGET --> WAIT_TARGET_SETTLED: Inactive Card Tapped
        WAIT_TARGET_SETTLED --> READ_ACCOUNT_METRICS: Identity & Server Verified
        READ_ACCOUNT_METRICS --> NAVIGATE_TO_TRADE: Accounts Balance Captured
        NAVIGATE_TO_TRADE --> EXTRACT_TRADE_METRICS: Trade View Ready
        EXTRACT_TRADE_METRICS --> NEXT_ACCOUNT: Snapshot & Positions Parsed
        NEXT_ACCOUNT --> SWITCH_TO_TARGET: More Accounts
        NEXT_ACCOUNT --> [*]: All Accounts Processed
    }
    
    ACCOUNT_SYNC_LOOP --> RESTORE_PRIMARY_ACCOUNT: Sync Loop Completed
    RESTORE_PRIMARY_ACCOUNT --> PERSIST_PAYLOAD_LOCALLY: Primary Verified Restored
    
    PERSIST_PAYLOAD_LOCALLY --> SYNC_GOOGLE: Atomic Offline Storage Saved
    SYNC_GOOGLE --> COMPLETE: Google Sheets Updated
    SYNC_GOOGLE --> COMPLETE: Queued Offline (Network Fail)
    
    COMPLETE --> IDLE: Return to MainActivity
    ERROR --> IDLE: Display Error & Return to MainActivity
```

---

## 2. Multi-Account State Specifications

### Step 1: `SYNC_CYCLE_BEGIN syncId=<UUID>`
Master UUID is generated at initiation. Logcat logs the unique transaction boundary.

### Step 2: `ENVIRONMENT_CHECK` & `SHIZUKU_CHECK`
Validates MT5 package installation, Shizuku binder connectivity, and Shell UID 2000 permissions.

### Step 3: `DEVICE_LOCK_CHECK` & `WAKE_DEVICE`
Ensures keyguard is not locked and display wakefulness is active.

### Step 4: `OPEN_MT5` & `WAIT_MT5`
Launches or foregrounds `net.metaquotes.metatrader5` and verifies top-level window rendering.

### Step 5: Account Synchronization Loop (`Account A` -> `Account B`)
For each enabled account in `AccountRepository`:
1. **Semantic Switch**: If not active, locate inactive card in `rv_accounts` matching `loginNumber` + `server`.
2. **Login Confirmation**: If "Login to an account" screen appears with saved credentials, automatically tap "SIGN IN".
3. **Readiness Gate**: Verify target `loginNumber` and `server` on active card; wait for balance population (up to 30s timeout).
4. **Capture Balance**: Read active balance from Accounts screen.
5. **Navigate to Trade**: Open Trade tab (`trades` ListView).
6. **Capture Trade Metrics & Open Position Telemetry**:
   - Double-snapshot settlement protocol: captures Snapshot A, waits 650ms, captures Snapshot B; verifies hierarchy stability (identity, ListView presence, position count, child structure) within a bounded 15s timeout.
   - Extracts: Balance, Equity, Free Margin (mandatory), Margin (Nullable), Margin Level (Nullable).
   - Structural container isolation: extracts each open position (`Instrument`, `Lot Size`, `Entry Price`, `Current Price`, `Running PnL`).
   - If required metrics are missing on a live position: fails with explicit internal `POSITION_METRIC_INCOMPLETE` without writing corrupted data.
   - Zero-Position Sentinel Row: if `openTradeCount == 0` is structurally proven, generates exactly ONE sentinel row per account (`Instrument=NONE`, `0.00` metrics with real balance, equity, freeMargin, accountId, syncId, timestamp).

### Step 6: `RESTORE_PRIMARY_ACCOUNT`
Before completing the cycle, the state machine restores Account A (primary) so that the user's main trading account is left active.
- Primary restore is **mandatory** for overall cycle success.
- If primary restore fails, `payload.overallStatus` is marked `FAILED` and `ErrorCode.ACCOUNT_SWITCH_FAILED` is flagged.
- Physical reference device verification proved Account A (`5056054873 — MetaQuotes-Demo`) was successfully restored and active at the end of the production cycle.

### Step 7: Atomic Offline Persistence (`SyncPayload`)
Complete payload containing all account snapshots, trade rows, and `OpenPositionTelemetryRow` models is persisted to local storage (`mt5_sync_payload_store`) before any network call. Retries never re-open MT5.

### Step 8: Google Sheets Upload
Synchronizes to:
1. `OpenPositionTelemetry`: Canonical 11-column flat matrix with exact header (`Timestamp, Sync ID, Account ID, Base Balance, Net Equity, Free Margin, Instrument, Lot Size, Entry Price, Current Price, Running PnL`).
2. `AccountMetrics`: 14-column account-level diagnostics.
3. `TradeMetrics`: 16-column detailed position table.
4. `Sheet1`: 8-column legacy compatibility log.

Duplicate defense is enforced across all tabs using `masterSyncId` and row-level idempotency keys. If network is offline, payload remains queued locally.

### Step 9: `SYNC_CYCLE_END syncId=<UUID> status=<STATUS>`
Logs cycle conclusion and brings `MainActivity` back to front.
- Certified Status: `SYNC_CYCLE_END syncId=2a820c79-7391-49cf-803d-5ea7982e78e1 status=SUCCESS`

