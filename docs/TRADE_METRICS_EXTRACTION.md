# MT5 Trade Metrics Extraction Specification & Architecture

## Overview
The MT5 Balance Sync application extracts high-fidelity account-level and trade-level metrics directly from the native Android MetaTrader 5 UI hierarchy (`net.metaquotes.metatrader5`).

Extraction operates entirely without OCR, AccessibilityServices, or MT5 binary modifications, utilizing Shizuku-privileged UIAutomator dumps with double-snapshot settlement verification.

---

## 1. Trade Screen Hierarchy & Resource Map

The MT5 Trade screen layout consists of a top toolbar (`id/actionbar_left` with `id/left_title` text="Trade") and a central `android.widget.ListView` (`id/trades`).

```
net.metaquotes.metatrader5:id/trades (ListView)
├── Header Container (FrameLayout)
│   ├── "Balance:" -> id/balance (TextView: e.g. "100 000.00")
│   ├── "Equity:" -> id/equity (TextView: e.g. "100 000.00")
│   ├── "Free margin:" -> id/margin_free (TextView: e.g. "100 000.00")
│   ├── [Optional] "Margin:" -> id/margin
│   └── [Optional] "Margin level:" -> id/margin_level
├── Position 1 Container (ViewGroup) [Isolated Container]
│   ├── id/symbol (TextView: "EURUSD")
│   ├── id/order_type (TextView: "buy")
│   ├── id/volume (TextView: "0.50")
│   ├── id/price_open (TextView: "1.08500")
│   ├── id/price_close (TextView: "1.08650")
│   ├── id/sl (TextView: "1.08000" or "-")
│   ├── id/tp (TextView: "1.09500" or "-")
│   └── id/profit (TextView: "75.00")
└── Position 2 Container (ViewGroup) [Isolated Container]
    └── ...
```

---

## 2. Multi-Node Structural Isolation Rule

To prevent cross-contamination of trade data (e.g. associating EURUSD from Position 1 with the P/L of Position 2), `MT5TradeReader` enforces strict structural container isolation:

1. **Child Traversal**: Each child container of `id/trades` is inspected independently.
2. **Container Classification**:
   - Containers containing `balance` or `equity` are identified as **Header Containers**.
   - Containers containing `symbol`, `order_type`, or `profit` are identified as **Position Containers**.
3. **Local Scope Parsing**: Position attributes (`symbol`, `lots`, `openPrice`, `currentPrice`, `SL`, `TP`, `profit`) are resolved solely within that container's subtree. No sibling or parent nodes are referenced.
4. **Deterministic Indexing**: Each parsed trade is assigned an incremental 1-based `tradeIndex`.

---

## 3. Capability Detection & Nullable Fields

The following fields are treated as **Capability-Detected / Nullable**:
- `margin`: Present only when leveraged positions are open and broker exposes margin. Remained `null` if absent.
- `marginLevel`: Present only when margin > 0. Remained `null` if absent.
- `stopLoss` (`sl`): Exposed as `null` if empty or displayed as `-`.
- `takeProfit` (`tp`): Exposed as `null` if empty or displayed as `-`.
- `totalFloatingPnL`: Set to `0.0` when zero-open-position state is structurally proven; otherwise aggregated from isolated containers or header profit node.

**Zero Fabrication Rule**: The parser never fabricates default or dummy values for absent fields.

---

## 4. Zero Open Positions & Sentinel Row Generation (v1.2.0)

When `id/trades` contains only the header card and zero position containers:
- `openTradeCount = 0`
- `openTrades = []`
- `totalFloatingPnL = 0.0`
- `status = "NO_OPEN_POSITIONS"`

In the canonical `OpenPositionTelemetry` Google Sheets matrix:
- Every processed account remains visible even when zero positions are open.
- Exactly ONE sentinel row is generated per account:
  - `Instrument = NONE`
  - `Lot Size = 0.00`
  - `Entry Price = 0.00`
  - `Current Price = 0.00`
  - `Running PnL = 0.00`
  - `Base Balance = real extracted balance`
  - `Net Equity = real extracted equity`
  - `Free Margin = real extracted free margin`
  - `Account ID = real account login`
  - `Sync ID = master Sync ID`
  - `Timestamp = capture timestamp (yyyy-MM-dd HH:mm:ss UTC)`

## 4.1 Strict Live Position Validation & POSITION_METRIC_INCOMPLETE

For real open positions (`openTradeCount > 0`):
- Never use zero as a substitute for a missing metric.
- Each position container MUST reliably provide:
  - `instrument != blank`
  - `lotSize` is valid numeric
  - `entryPrice` is valid numeric
  - `currentPrice` is valid numeric
  - `runningPnL` is valid numeric
- If any required field cannot be associated or parsed, the capture fails immediately with explicit internal:
  `POSITION_METRIC_INCOMPLETE`
- No corrupted or partial rows are appended to `OpenPositionTelemetry`.

---

## 5. Double-Snapshot Settlement Protocol

Before parsing the Trade screen, the system executes:
1. Capture XML Dump #1
2. Minimum ~750ms layout settlement pause
3. Capture XML Dump #2
4. Verification of structural stability across dumps
5. Parsing executed on settled DOM

---

## 6. Real-Hardware Live Extraction Results

Validated on reference device `TECNO KI5k` during production `SYNC NOW` (`syncId=2a820c79-7391-49cf-803d-5ea7982e78e1`):

| Metric | Account A (5056054873) | Account B (5056088893) | Validation Status |
|---|---|---|---|
| **Server** | `MetaQuotes-Demo` | `MetaQuotes-Demo` | PASS |
| **Trade Screen Navigation** | Successful | Successful | PASS |
| **Balance** | `100 000.00 USD` | `100 000.00 USD` | PASS |
| **Equity** | `100 000.00 USD` | `100 000.00 USD` | PASS |
| **Free Margin** | `100 000.00 USD` | `100 000.00 USD` | PASS |
| **Margin** | `null` (not exposed) | `null` (not exposed) | PASS (Zero Fabrication) |
| **Margin Level** | `null` (not exposed) | `null` (not exposed) | PASS (Zero Fabrication) |
| **Open Trade Count** | `0` | `0` | PASS |
| **Total Floating P/L** | `0.0` | `0.0` | PASS |
| **Position Containers** | `[]` | `[]` | PASS |
| **Account Status** | `NO_OPEN_POSITIONS` | `NO_OPEN_POSITIONS` | PASS |
| **TradeMetrics Live Write**| `NO LIVE POSITIONS` | `NO LIVE POSITIONS` | PASS (No Fabrication) |

