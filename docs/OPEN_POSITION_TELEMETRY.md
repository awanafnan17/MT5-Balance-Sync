# Open Position Telemetry Matrix Specification

## 1. Executive Summary
The Open Position Telemetry Matrix ("Complex Object Node Array Extraction for Active Market Rows") introduces a canonical, flat, one-row-per-position reporting sheet: `OpenPositionTelemetry`. It operates directly via privileged Shizuku Android UIAutomator XML hierarchy extraction without OCR, memory inspection, database hooks, or brokerage traffic interception.

## 2. Canonical 11-Column Google Sheet Schema
Tab name: `OpenPositionTelemetry`

The matrix uses exactly 11 columns in this strict order with zero hidden status columns:

| Column Index | Column Header | Data Type / Representation | Description |
| :--- | :--- | :--- | :--- |
| **1** | `Timestamp` | `yyyy-MM-dd HH:mm:ss` (UTC) | Readable capture timestamp |
| **2** | `Sync ID` | UUID String | Shared Master Sync ID across all accounts in the same Sync Now operation |
| **3** | `Account ID` | Numeric String | Real MT5 Account Login (e.g. `5056054873`) |
| **4** | `Base Balance` | Decimal (`%.2f`) | Real extracted account balance from settled snapshot |
| **5** | `Net Equity` | Decimal (`%.2f`) | Real extracted account equity from settled snapshot |
| **6** | `Free Margin` | Decimal (`%.2f`) | Real extracted free margin from settled snapshot |
| **7** | `Instrument` | String | Extracted market symbol (e.g. `EURUSD`, `XAUUSD`, or `NONE` for sentinel) |
| **8** | `Lot Size` | Decimal (`%.2f`) | Trade volume in lots (or `0.00` for sentinel) |
| **9** | `Entry Price` | Decimal (`%.5f` / `%.2f`) | Open price (5 decimals for forex, 2 for metals/indices, `0.00` for sentinel) |
| **10** | `Current Price` | Decimal (`%.5f` / `%.2f`) | Current market price (or `0.00` for sentinel) |
| **11** | `Running PnL` | Decimal (`%.2f`) | Floating profit/loss preserving sign (`-125.75` / `340.50`, or `0.00` for sentinel) |

## 3. Row Semantics & Zero-Position Sentinel Row
1. **Populated State (N > 0 open positions)**:
   - Appends exactly N rows for that account.
   - `Base Balance`, `Net Equity`, and `Free Margin` are repeated on each row from the same settled account snapshot.
   - Each row isolates metrics belonging solely to that exact structural position container.
   - Multiple positions of the same symbol (e.g. two EURUSD orders) produce independent rows without collapsing.

2. **Zero-Position State (N == 0 open positions structurally proven)**:
   - Every processed account remains visible in the telemetry matrix even with no positions open.
   - Exactly ONE sentinel row is generated per account:
     - `Instrument` = `NONE`
     - `Lot Size` = `0.00`
     - `Entry Price` = `0.00`
     - `Current Price` = `0.00`
     - `Running PnL` = `0.00`
     - `Base Balance` = real extracted balance
     - `Net Equity` = real extracted equity
     - `Free Margin` = real extracted free margin
     - `Account ID` = real account ID
     - `Sync ID` = master Sync ID
     - `Timestamp` = capture timestamp

3. **Data Integrity & Incomplete Metric Protection**:
   - Zero is never used as a substitute for a missing metric on a live position.
   - If an open position container lacks or fails to parse any required field (`symbol`, `lotSize`, `entryPrice`, `currentPrice`, `runningPnL`), the capture fails with `POSITION_METRIC_INCOMPLETE` without writing corrupted data.

## 4. Double-Snapshot Settlement Protocol
Before volatile telemetry is parsed:
1. Navigate semantically to MT5 Trade view (`net.metaquotes.metatrader5:id/trades`).
2. Verify account identity matches target account.
3. Capture Snapshot A.
4. Settle for 500–750 ms (configured: 650 ms).
5. Capture Snapshot B.
6. Compare:
   - Account balance / equity presence and values
   - `trades` ListView presence
   - Position container count
   - Child node structure and bounds
7. If structure differs, repeat comparison with bounded 15-second timeout.
8. Parse only after two consecutive structurally stable snapshots.

## 5. Idempotency & Duplicate Defense
- Each telemetry row carries a deterministic internal idempotency key:
  - Open position: `masterSyncId:accountId:positionIndex`
  - Sentinel row: `masterSyncId:accountId:ZERO_POSITION`
- Before appending to `OpenPositionTelemetry`, `SheetsRepository.hasSyncId` verifies that the `masterSyncId` does not already exist in column B. Retried offline queue flushes never generate duplicate rows.
