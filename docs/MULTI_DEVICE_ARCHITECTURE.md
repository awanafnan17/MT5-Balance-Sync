# Multi-Device Architecture Specification: MT5 Android Balance Sync

## 1. System Vision & Portability Philosophy

The MT5 Android Balance Sync system is engineered to operate reliably across a diverse, heterogeneous fleet of client-owned Android devices without requiring code modifications per hardware model.

The TECNO KI5k (Android 12) serves strictly as **Reference Device #1**. The system is explicitly decoupled from any TECNO-specific screen dimensions, resource layout assumptions, OEM quirks, or hard-coded sleep timings.

```
+-----------------------------------------------------------------------------+
|                                 CORE PRINCIPLE                              |
|   "Discover what this Android device supports, configure itself dynamically,|
|    validate non-destructively, and refuse all unsafe assumptions."          |
+-----------------------------------------------------------------------------+
```

### 1.1 Key Portability Challenges Addressed
- **Diverse Hardware**: Differing screen resolutions, aspect ratios (16:9, 18:9, 20:9), display densities (mdpi to xxxhdpi), and physical form factors.
- **Android Fragmentation**: Operating across Android 9 through Android 14+, each with differing background limits, cgroup isolation policies, and permissions.
- **OEM Battery Aggression**: Custom power managers (HiOS Power Marathon, MIUI MIUI Battery Saver, OneUI Device Care, ColorOS Battery Management).
- **MT5 Scaling & Layout Variations**: Varied broker names, account counts, font scalings, and dynamic UI hierarchy configurations.
- **Network Diversity**: Strict cellular-first operation with Wi-Fi permanently disabled; hotspot co-existence.

---

## 2. Operational Model: On-Demand Execution

The production application operates strictly as an **On-Demand Transaction Coordinator**, completely eliminating continuous 5-minute background polling loops.

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> SYNC_NOW: User taps "SYNC NOW"
    SYNC_NOW --> VALIDATE_ENV: Environment Check
    VALIDATE_ENV --> FOREGROUND_MT5: Privileged Launch
    FOREGROUND_MT5 --> NAVIGATE_ACCOUNTS: Ensure Accounts Screen
    NAVIGATE_ACCOUNTS --> VERIFY_ACCOUNT: Confirm Configured Account
    VERIFY_ACCOUNT --> EXTRACT_BALANCE: Structured Balance Extraction
    EXTRACT_BALANCE --> SYNC_SHEETS: Push to Google Sheets (or Offline Queue)
    SYNC_SHEETS --> SHOW_RESULT: Update Dashboard & Return to Quiescence
    SHOW_RESULT --> IDLE: Rest State
```

1. **Rest State**: Between transactions, the application resides in `IDLE`. The device screen may turn off and enter deep system sleep (Doze).
2. **Trigger**: An explicit user action (e.g., tapping **SYNC NOW** or an explicit OS work intent).
3. **Transaction Scope**: One complete atomic sync run is initiated, executed, recorded, and finalized.
4. **Immediate Settlement**: Upon completion (or failure), the transaction is persisted, the screen/display requirements are released, and the app returns to `IDLE`.

---

## 3. Strict Safety & Integrity Boundaries

The system operates strictly as an external, authorized Android UI coordinator. The following boundaries are **non-negotiable architectural invariants**:

| Category | Invariant Rule | Rationale |
|:---|:---|:---|
| **MT5 Code & Memory** | **ZERO modification, zero hooking, zero process memory inspection, zero library injection.** | Preserves MT5 binary integrity, terms of service, and cryptographic validation. |
| **MT5 Storage & DB** | **ZERO direct modification or reading of internal MT5 app data databases.** | All data is obtained strictly from authorized UI surfaces. |
| **Network & Traffic** | **ZERO MITM, proxying, or packet inspection of MT5 broker communications.** | Eliminates any compromise of broker SSL/TLS channels. |
| **Credentials & Auth** | **ZERO capture, storage, entry, or manipulation of MT5 passwords or master credentials.** | Accounts must be pre-saved and authenticated by the user inside MT5. |
| **Trading Operations** | **ZERO trading actions: no order placement, modification, closure, or position changes.** | Read-only balance auditing system. |
| **Android Security** | **ZERO AccessibilityService usage, zero keyguard bypass, zero SELinux subversion.** | Prevents security downgrades and maintains strict policy compliance. |
| **Input Provenance** | **ZERO hardware spoofing or pseudo-random "human evasion" gestures.** | Input uses standard, documented Android shell dispatch mechanisms. |

---

## 4. Input Architecture & The Settlement Loop

Production input dispatch interacts exclusively through documented Android framework shell interfaces encapsulated by Shizuku.

### 4.1 Input Invariants
- **No Raw Device Writes**: Direct character device writes to `/dev/input/event*` are strictly forbidden.
- **Normal Android Dispatch**: Commands use Android standard input primitives (`input tap <x> <y>`, `input swipe <x1> <y1> <x2> <y2> <duration>`, `input keyevent <keycode>`).
- **The Settlement Loop**: Every single user-interface interaction must follow the strict 5-stage settlement cycle:

```
[ACTION] 
   ↓
[SETTLEMENT DELAY] (minimum 500-1000ms adaptive wait)
   ↓
[FRESH UI HIERARCHY] (uiautomator dump)
   ↓
[VERIFY POSTCONDITION] (target state / node present?)
   ↓
[CONTINUE / RETRY / ABORT]
```

Never assume that successful execution of a shell command implies that the target Android activity or MT5 window has transitioned.

---

## 5. Multi-Layer Selector Engine

Absolute pixel coordinates are **strictly forbidden** as primary element locators. All target interactions are dynamically resolved at runtime through a ranked multi-layer selector engine.

```mermaid
graph TD
    A[Target Element Query] --> L1{Level 1: Stable Resource-ID}
    L1 -- Found --> B[Extract Runtime Bounds]
    L1 -- Missing --> L2{Level 2: Resource-ID + Sibling/Parent}
    L2 -- Found --> B
    L2 -- Missing --> L3{Level 3: Exact Visible Text}
    L3 -- Found --> B
    L3 -- Missing --> L4{Level 4: Normalized Text / Regex Pattern}
    L4 -- Found --> B
    L4 -- Missing --> L5{Level 5: Content Description}
    L5 -- Found --> B
    L5 -- Missing --> L6{Level 6: Class + Structural Container Index}
    L6 -- Found --> B
    L6 -- Missing --> L7{Level 7: Dynamic Bounded Coordinates}
    L7 -- Found --> B
    L7 -- Exhausted --> F[Return SELECTOR_NOT_FOUND]
    B --> P[Apply 15% Inward Padding]
    P --> T[Dispatch Interaction to Safe Center]
```

### 5.1 Selector Fallback Hierarchy

1. **Level 1 — Stable Resource-ID**: Direct match on known canonical IDs (e.g., `id/balance`, `id/user_name`, `id/account_current_card`).
2. **Level 2 — Resource-ID + Structural Relationship**: Matching within verified parent containers or relative to anchor nodes (e.g., `id/balance` inside `id/rv_accounts` child card).
3. **Level 3 — Exact Visible Text**: Literal text matching (e.g., `"Manage accounts"`, `"Quotes"`).
4. **Level 4 — Normalized Text / Semantic Pattern**: Regex matching invariant text patterns across localization or spacing differences (e.g., `(?i)balance:\s*([0-9\s.,]+)\s*([A-Z]{3})`).
5. **Level 5 — Content Description**: Semantic accessibility descriptions (`content-desc="Open navigation drawer"`).
6. **Level 6 — Class + Structural Hierarchy**: Locating by widget type inside bounded parent (e.g., first `android.widget.TextView` immediately following an account header inside `android.widget.LinearLayout`).
7. **Level 7 — Dynamically Derived Bounded Coordinates**: Computing interactive zones based on runtime container bounds, never device screen constants.

### 5.2 Dynamic Bounded Interior Padding
Once element bounds `[left, top, right, bottom]` are resolved from live XML:
- Width $W = \text{right} - \text{left}$; Height $H = \text{bottom} - \text{top}$.
- Inward padding margin: $P_x = 0.15 \times W$, $P_y = 0.15 \times H$.
- Safe target tap coordinate:
  $$X_{\text{safe}} = \text{left} + P_x + \frac{W - 2P_x}{2} = \frac{\text{left} + \text{right}}{2}$$
  $$Y_{\text{safe}} = \text{top} + P_y + \frac{H - 2P_y}{2} = \frac{\text{top} + \text{bottom}}{2}$$
This guarantees touches land safely inside the active touch receiver, preventing edge-misses caused by UI border margins or dynamic corner radiuses.

---

## 6. Device Profile System

Every device automatically generates and persists a `DeviceProfile` during initial onboarding. No manufacturer, model, or screen dimension values are hardcoded in application logic.

### 6.1 `DeviceProfile` Data Model
```json
{
  "profileVersion": 1,
  "deviceId": "SYNTHETIC-DEVICE-001",
  "manufacturer": "TECNO",
  "model": "TECNO KI5k",
  "brand": "TECNO",
  "product": "KI5k-GL",
  "androidVersion": "12",
  "apiLevel": 31,
  "buildFingerprint": "TECNO/KI5k-GL/TECNO-KI5k:12/SP1A.210812.016/...",
  "display": {
    "widthPx": 720,
    "heightPx": 1612,
    "densityDpi": 320,
    "fontScale": 1.0,
    "navigationMode": "GESTURE",
    "orientation": "PORTRAIT"
  },
  "mt5": {
    "packageName": "net.metaquotes.metatrader5",
    "versionName": "500.6119",
    "versionCode": 6119,
    "installed": true
  },
  "shizuku": {
    "versionCode": 1086,
    "running": true,
    "mode": "ADB_SHELL",
    "serverUid": 2000
  },
  "capabilities": {
    "supportsUiAutomator": true,
    "supportsStandardInput": true,
    "supportsScreenWake": true,
    "batteryOptimizationWhitelisted": true,
    "cellularDataActive": true
  },
  "timings": {
    "minRenderDelayMs": 500,
    "uiSettlementTimeoutMs": 8000,
    "brokerConnectionTimeoutMs": 25000
  },
  "setupCompletedAt": "2026-09-14T03:10:04Z",
  "lastValidatedAt": "2026-09-14T07:22:47Z"
}
```

---

## 7. Device Capability Matrix

During onboarding and self-diagnostics, each device evaluates its environment against an explicit capability matrix:

| Capability | Detection Method | Required Status | Action if Failed |
|:---|:---|:---|:---|
| **Shizuku Running** | `PrivilegedBridge.isRunning()` | `PASS` | Guide user to launch Shizuku / start via ADB |
| **Shizuku Permission** | `PrivilegedBridge.hasPermission()` | `PASS` | Trigger one-tap permission request dialog |
| **Shell Privilege** | `PrivilegedBridge.getUid() == 2000` | `PASS` | Abort; verify non-root ADB shell authorization |
| **UI Hierarchy Extraction** | `PrivilegedBridge.dumpUi()` returns valid XML | `PASS` | Check uiautomator availability or SELinux policies |
| **Standard Shell Input** | Execution of non-destructive tap / query | `PASS` | Verify input subsystem availability |
| **Screen Wake / State** | Query power state & wake capability | `PASS` | Warn installer if keyguard policy prevents automation |
| **MT5 Package** | `pm path net.metaquotes.metatrader5` | `PASS` | Prompt user to install MetaTrader 5 |
| **Cellular Connectivity** | `activeNetworkInfo.getType() == TYPE_MOBILE` | `PASS` | Warn user if mobile data is disabled (Wi-Fi is OFF) |
| **Battery Optimization** | `deviceidle whitelist` verification | `PASS / WARNING` | Apply whitelist or guide user to disable restrictions |
| **Google Sheets Reachability**| HTTPS handshake to `sheets.googleapis.com` | `PASS` | Queue offline if unreachable |

---

## 8. State-Driven Wait Engine & UI Settlement

Fixed `sleep()` calls are strictly prohibited in production flows. The system uses adaptive polling driven by UI structure settlement.

### 8.1 Adaptive Wait Engine Implementation
```
function waitForExpectedState(selector, timeoutMs, minDelayMs = 500):
    sleep(minDelayMs)
    startTime = currentTimeMillis()
    while (currentTimeMillis() - startTime < timeoutMs):
        tree = PrivilegedBridge.dumpUi()
        if (selector.matches(tree)):
            return SUCCESS(tree)
        sleep(250) // Short polling interval
    return TIMEOUT_ERROR
```

### 8.2 UI Settlement Detection
For complex dynamic screens (such as account switching where spinner dots or animated balances occur):
1. Capture `Tree_1`.
2. Wait 300 ms.
3. Capture `Tree_2`.
4. If the target element's node hash and bounding box `[left,top,right,bottom]` in `Tree_1` match `Tree_2`, the layout is declared `LAYOUT_STABLE`.

---

## 9. Dynamic Scroll Engine

Scrolling utilizes normalized relative screen coordinates calculated dynamically from the active `DeviceProfile`:

$$\text{startX} = \text{width} \times 0.5$$
$$\text{startY} = \text{height} \times 0.75$$
$$\text{endY} = \text{height} \times 0.25$$
$$\text{duration} = 300\,\text{ms}$$

- **Verification Before Scroll**: Confirm that a scrollable container (`scrollable="true"`, e.g., `android.widget.ScrollView`, `androidx.recyclerview.widget.RecyclerView`) is present in the active hierarchy.
- **Verification After Scroll**: Capture fresh hierarchy. Compare visible children to verify that position changed or target element became visible.
- **Boundary Stop**: If the hierarchy remains identical after a scroll action, the scroll boundary has been reached; terminate search to prevent infinite loops.

---

## 10. Shizuku Portability Abstraction: `PrivilegedBridge`

All privileged operations are isolated behind a clean interface. No application business logic directly references Shizuku SDK classes.

```java
public interface PrivilegedBridge {
    boolean isAvailable();
    boolean isRunning();
    boolean hasPermission();
    int getUid();
    
    // Core capabilities
    CommandResult executeCommand(String command);
    boolean launchPackage(String packageName);
    boolean dispatchTap(int x, int y);
    boolean dispatchSwipe(int x1, int y1, int x2, int y2, int durationMs);
    boolean dispatchKeyevent(int keyCode);
    
    // UI Hierarchy
    String dumpUiHierarchy();
    
    // Power & Screen
    PowerState getPowerState();
    boolean wakeScreen();
}
```

If future deployments require alternative privilege providers (e.g., local root daemon, MDM device owner, or system-signed agent), only the `PrivilegedBridge` implementation is swapped; the entire state machine and MT5 UI mapping layer remain 100% unchanged.

---

## 11. Network Architecture & Resilience

- **Cellular-First Invariant**: The system operates exclusively on cellular mobile data. Wi-Fi is assumed to be permanently OFF.
- **Hotspot Co-Existence**: Hotspot may be active; network detection explicitly validates internet reachability rather than network interface types.
- **Zero Radio Toggling**: The system will **never** toggle Airplane Mode or reset the cellular modem automatically.
- **Bounded Retry with Local Queue**: If network connectivity drops:
  1. Complete the MT5 balance extraction locally.
  2. Cache the complete result in encrypted local storage (`PendingSyncQueue`).
  3. Mark transaction state as `PENDING_UPLOAD`.
  4. Perform lightweight upload retries when connectivity is confirmed, without re-opening or disturbing MT5.

---

## 12. Google Sheets Integration & Transaction Model

### 12.1 Row Data Model
Each transaction records synchronized readings for both accounts with a shared unique `SyncId`:

| Field | Type | Description | Example |
|:---|:---|:---|:---|
| `Timestamp` | ISO 8601 | UTC timestamp of balance capture | `2026-09-14T12:50:00Z` |
| `SyncId` | UUIDv4 | Unique identifier for the on-demand sync cycle | `a1c4b8e2-9d33-4f71-a204-71b539c8901a` |
| `DeviceId` | String | Unique reference identifier of the phone | `TECNO-KI5k-09876` |
| `AccountType` | Enum | `PRIMARY` or `SECONDARY` | `PRIMARY` |
| `AccountId` | String | Account login number extracted from MT5 | `99900001` |
| `Server` | String | Broker server name extracted from MT5 | `Synthetic-Demo` |
| `AccountName` | String | User-selected display name | `Demo User` |
| `Balance` | Decimal | Normalized numeric balance value | `9758.77` |
| `Currency` | String | Currency identifier | `USD` |
| `Status` | Enum | `SUCCESS`, `PARTIAL`, `TIMEOUT`, `FAILED` | `SUCCESS` |

### 12.2 Partial Transaction Preservation
If Account A is successfully read, but Account B fails (e.g., broker server timeout):
- Account A's valid data is **never discarded**.
- The transaction record captures Account A as `SUCCESS` and Account B as `TIMEOUT`.
- Google Sheets row status records `PARTIAL`.
- Both accounts share the same `SyncId` to maintain traceability.

---

## 13. Logging & Exportable Support Reports

1. **Structured Local Logging**: Application logs all state transitions and UI decisions without storing credentials:
   - `[2026-09-14 12:50:01] [STATE:VERIFY_ACCOUNT_A] Selector matched node id/balance bounds=[220,525][500,610]`
   - `[2026-09-14 12:50:02] [BALANCE_PARSED] Value: 9758.77 Currency: USD Confidence: 1.0`
2. **Exportable Diagnostic Bundle**: For remote support on client phones, users can generate a one-tap **Support Package** (`support_report.json`):
   - Included: `DeviceProfile`, Android OS info, capability matrix, MT5 version, recent state transition logs, last error codes.
   - Excluded: Passwords, tokens, private account balances, Wi-Fi credentials.
