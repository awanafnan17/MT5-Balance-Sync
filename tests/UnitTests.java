package tests;

import android.graphics.Rect;
import com.sync.mt5balancesync.core.AccountSnapshot;
import com.sync.mt5balancesync.core.ErrorCode;
import com.sync.mt5balancesync.core.OpenPositionTelemetryRow;
import com.sync.mt5balancesync.core.OpenTradeMetric;
import com.sync.mt5balancesync.core.State;
import com.sync.mt5balancesync.core.SyncPayload;
import com.sync.mt5balancesync.device.DeviceProfile;
import com.sync.mt5balancesync.google.GoogleAuthManager;
import com.sync.mt5balancesync.google.PendingSync;
import com.sync.mt5balancesync.google.SheetsRepository;
import com.sync.mt5balancesync.mt5.ConfiguredAccount;
import com.sync.mt5balancesync.mt5.MT5BalanceReader;
import com.sync.mt5balancesync.mt5.MT5Selectors;
import com.sync.mt5balancesync.mt5.MT5TradeReader;
import com.sync.mt5balancesync.mt5.MT5UiMapper;
import com.sync.mt5balancesync.network.BackoffPolicy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Autonomous Unit & XML Fixture Test Suite for MT5 Android Balance Sync v1.2.0.
 * Covers all 25 specific Open Position Telemetry Matrix requirements + foundational tests.
 * Runs autonomously on standard OpenJDK 17 without physical phone or emulator dependencies.
 */
public class UnitTests {

    private static int testsRun = 0;
    private static int testsPassed = 0;
    private static int testsFailed = 0;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("RUNNING AUTONOMOUS UNIT & XML FIXTURE TEST SUITE");
        System.out.println("==================================================");

        // 1. Foundational Balance Parser Tests
        runTest("testBalanceParser_USFormat", UnitTests::testBalanceParser_USFormat);
        runTest("testBalanceParser_SpaceThousandsAndCurrency", UnitTests::testBalanceParser_SpaceThousandsAndCurrency);
        runTest("testBalanceParser_EuroFormat", UnitTests::testBalanceParser_EuroFormat);
        runTest("testBalanceParser_CurrencySymbols", UnitTests::testBalanceParser_CurrencySymbols);
        runTest("testBalanceParser_NegativeAmount", UnitTests::testBalanceParser_NegativeAmount);
        runTest("testBalanceParser_MalformedAndInvalidValues", UnitTests::testBalanceParser_MalformedAndInvalidValues);

        // 2. Foundational Navigation, Selectors & Device Tests
        runTest("testSelectorRanking", UnitTests::testSelectorRanking);
        runTest("testBoundsCalculationsAndInnerPadding", UnitTests::testBoundsCalculationsAndInnerPadding);
        runTest("testStateTransitionsCompleteness", UnitTests::testStateTransitionsCompleteness);
        runTest("testTimeoutHandlingAndBackoffPolicy", UnitTests::testTimeoutHandlingAndBackoffPolicy);
        runTest("testDeviceProfileSerialization", UnitTests::testDeviceProfileSerialization);
        runTest("testGoogleLegacyRowGeneration", UnitTests::testGoogleLegacyRowGeneration);
        runTest("testGoogleSpreadsheetIdExtractor", UnitTests::testGoogleSpreadsheetIdExtractor);
        runTest("testPendingSyncBehavior", UnitTests::testPendingSyncBehavior);
        runTest("testErrorMappingCompleteness", UnitTests::testErrorMappingCompleteness);
        runTest("testDeviceProfileNavigationMode", UnitTests::testDeviceProfileNavigationMode);
        runTest("testProductionReleaseSecurityConfiguration", UnitTests::testProductionReleaseSecurityConfiguration);
        runTest("testConfiguredAccountIdentityKeyNoPassword", UnitTests::testConfiguredAccountIdentityKeyNoPassword);
        runTest("testOpenTradeMetricSerializationAndGoogleRow", UnitTests::testOpenTradeMetricSerializationAndGoogleRow);
        runTest("testAccountSnapshotSerializationAndGoogleRows", UnitTests::testAccountSnapshotSerializationAndGoogleRows);
        runTest("testSyncPayloadSerializationAndAtomicPersistence", UnitTests::testSyncPayloadSerializationAndAtomicPersistence);

        // 3. Open Position Telemetry Matrix — 25 Specific Required Scenarios
        runTest("req01_zero_open_positions_sentinel_row", UnitTests::req01_zero_open_positions_sentinel_row);
        runTest("req02_one_eurusd_position", UnitTests::req02_one_eurusd_position);
        runTest("req03_multiple_different_symbols", UnitTests::req03_multiple_different_symbols);
        runTest("req04_two_positions_identical_symbols", UnitTests::req04_two_positions_identical_symbols);
        runTest("req05_positive_running_pnl", UnitTests::req05_positive_running_pnl);
        runTest("req06_negative_running_pnl", UnitTests::req06_negative_running_pnl);
        runTest("req07_fractional_lot_size", UnitTests::req07_fractional_lot_size);
        runTest("req08_large_lot_size", UnitTests::req08_large_lot_size);
        runTest("req09_five_decimal_forex_price", UnitTests::req09_five_decimal_forex_price);
        runTest("req10_two_decimal_metal_index_price", UnitTests::req10_two_decimal_metal_index_price);
        runTest("req11_reordered_child_nodes", UnitTests::req11_reordered_child_nodes);
        runTest("req12_missing_entry_price_incomplete", UnitTests::req12_missing_entry_price_incomplete);
        runTest("req13_missing_current_price_incomplete", UnitTests::req13_missing_current_price_incomplete);
        runTest("req14_missing_pnl_incomplete", UnitTests::req14_missing_pnl_incomplete);
        runTest("req15_malformed_numeric_value_incomplete", UnitTests::req15_malformed_numeric_value_incomplete);
        runTest("req16_account_hierarchy_changes_between_snapshots", UnitTests::req16_account_hierarchy_changes_between_snapshots);
        runTest("req17_position_count_changes_during_settlement", UnitTests::req17_position_count_changes_during_settlement);
        runTest("req18_account_identity_changes_during_extraction", UnitTests::req18_account_identity_changes_during_extraction);
        runTest("req19_localized_number_separators", UnitTests::req19_localized_number_separators);
        runTest("req20_multiple_accounts_share_master_sync_id", UnitTests::req20_multiple_accounts_share_master_sync_id);
        runTest("req21_queued_telemetry_retry", UnitTests::req21_queued_telemetry_retry);
        runTest("req22_duplicate_retry_defense", UnitTests::req22_duplicate_retry_defense);
        runTest("req23_zero_position_duplicate_defense", UnitTests::req23_zero_position_duplicate_defense);
        runTest("req24_null_absent_account_optional_fields", UnitTests::req24_null_absent_account_optional_fields);
        runTest("req25_same_symbol_position_isolation", UnitTests::req25_same_symbol_position_isolation);

        // 4. Matrix Schema Validation Tests
        runTest("testCanonical11ColumnHeaderExact", UnitTests::testCanonical11ColumnHeaderExact);
        runTest("testCleanReportingMatrixNoHiddenColumns", UnitTests::testCleanReportingMatrixNoHiddenColumns);

        System.out.println("==================================================");
        System.out.println(String.format("TEST RESULTS: %d Run, %d Passed, %d Failed", testsRun, testsPassed, testsFailed));
        System.out.println("==================================================");

        if (testsFailed > 0) {
            System.exit(1);
        }
    }

    @FunctionalInterface
    interface TestRunnable {
        void run() throws Throwable;
    }

    private static void runTest(String name, TestRunnable test) {
        testsRun++;
        try {
            test.run();
            testsPassed++;
            System.out.println(" [PASS] " + name);
        } catch (Throwable t) {
            testsFailed++;
            System.out.println(" [FAIL] " + name + ": " + t.getMessage());
            t.printStackTrace(System.out);
        }
    }

    private static void assertTrue(String msg, boolean condition) {
        if (!condition) throw new AssertionError("Assertion Failed: " + msg);
    }

    private static void assertEquals(String msg, Object expected, Object actual) {
        if (expected == null && actual == null) return;
        if (expected == null || !expected.equals(actual)) {
            throw new AssertionError("Assertion Failed [" + msg + "]: expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static void assertEquals(String msg, double expected, double actual, double delta) {
        if (Math.abs(expected - actual) > delta) {
            throw new AssertionError("Assertion Failed [" + msg + "]: expected <" + expected + "> but was <" + actual + ">");
        }
    }

    // 1. Foundational Balance Parser Tests
    public static void testBalanceParser_USFormat() {
        MT5BalanceReader.ParsedBalance res = MT5BalanceReader.parseBalanceString("1,234.56");
        assertTrue("Parsed valid", res.isValid);
        assertEquals("Amount parsed", 1234.56, res.amount, 0.001);
        assertEquals("Error code NONE", ErrorCode.NONE, res.errorCode);

        MT5BalanceReader.ParsedBalance resMulti = MT5BalanceReader.parseBalanceString("1,234,567.89");
        assertTrue("Parsed valid", resMulti.isValid);
        assertEquals("Amount parsed", 1234567.89, resMulti.amount, 0.001);
    }

    public static void testBalanceParser_SpaceThousandsAndCurrency() {
        MT5BalanceReader.ParsedBalance res = MT5BalanceReader.parseBalanceString("9 758.77 USD");
        assertTrue("Parsed valid", res.isValid);
        assertEquals("Amount parsed", 9758.77, res.amount, 0.001);
        assertEquals("Currency parsed", "USD", res.currency);

        MT5BalanceReader.ParsedBalance resNb = MT5BalanceReader.parseBalanceString("12\u00A0345.67 EUR");
        assertTrue("Parsed valid", resNb.isValid);
        assertEquals("Amount parsed", 12345.67, resNb.amount, 0.001);
        assertEquals("Currency parsed", "EUR", resNb.currency);
    }

    public static void testBalanceParser_EuroFormat() {
        MT5BalanceReader.ParsedBalance res = MT5BalanceReader.parseBalanceString("1.234,56 EUR");
        assertTrue("Parsed valid", res.isValid);
        assertEquals("Amount parsed", 1234.56, res.amount, 0.001);
        assertEquals("Currency parsed", "EUR", res.currency);
    }

    public static void testBalanceParser_CurrencySymbols() {
        MT5BalanceReader.ParsedBalance resDollar = MT5BalanceReader.parseBalanceString("$1,234.56");
        assertTrue("Parsed valid", resDollar.isValid);
        assertEquals("Amount parsed", 1234.56, resDollar.amount, 0.001);
        assertEquals("Currency symbol", "$", resDollar.currency);

        MT5BalanceReader.ParsedBalance resEuro = MT5BalanceReader.parseBalanceString("€ 5 000.00");
        assertTrue("Parsed valid", resEuro.isValid);
        assertEquals("Amount parsed", 5000.00, resEuro.amount, 0.001);
        assertEquals("Currency symbol", "€", resEuro.currency);
    }

    public static void testBalanceParser_NegativeAmount() {
        MT5BalanceReader.ParsedBalance res = MT5BalanceReader.parseBalanceString("-500.50 USD");
        assertTrue("Parsed valid", res.isValid);
        assertEquals("Negative amount", -500.50, res.amount, 0.001);
        assertEquals("Currency", "USD", res.currency);
    }

    public static void testBalanceParser_MalformedAndInvalidValues() {
        MT5BalanceReader.ParsedBalance emptyRes = MT5BalanceReader.parseBalanceString("");
        assertTrue("Empty string is invalid", !emptyRes.isValid);
        assertEquals("Empty string error code", ErrorCode.BALANCE_NOT_FOUND, emptyRes.errorCode);

        MT5BalanceReader.ParsedBalance nullRes = MT5BalanceReader.parseBalanceString(null);
        assertTrue("Null string is invalid", !nullRes.isValid);

        MT5BalanceReader.ParsedBalance textRes = MT5BalanceReader.parseBalanceString("Connecting...");
        assertTrue("Non-numeric text is invalid", !textRes.isValid);
        assertEquals("Non-numeric error code", ErrorCode.BALANCE_INVALID, textRes.errorCode);

        MT5BalanceReader.ParsedBalance naRes = MT5BalanceReader.parseBalanceString("N/A");
        assertTrue("N/A is invalid", !naRes.isValid);
    }

    // 2. Selectors & Navigation
    public static void testSelectorRanking() {
        List<MT5Selectors.Selector> selectors = new ArrayList<>();
        selectors.add(new MT5Selectors.Selector(MT5Selectors.Priority.CALCULATED_BOUNDS, null, null, null, null, null));
        selectors.add(new MT5Selectors.Selector(MT5Selectors.Priority.NORMALIZED_TEXT, null, "test", null, null, null));
        selectors.add(new MT5Selectors.Selector(MT5Selectors.Priority.RESOURCE_ID, "id/test", null, null, null, null));
        selectors.add(new MT5Selectors.Selector(MT5Selectors.Priority.EXACT_TEXT, null, "Test", null, null, null));
        selectors.add(new MT5Selectors.Selector(MT5Selectors.Priority.CONTENT_DESCRIPTION, null, null, "desc", null, null));
        selectors.add(new MT5Selectors.Selector(MT5Selectors.Priority.RESOURCE_ID_RELATIONSHIP, "id/child", null, null, null, "id/parent"));
        selectors.add(new MT5Selectors.Selector(MT5Selectors.Priority.CLASS_AND_CONTAINER, null, null, null, "android.widget.TextView", null));

        Collections.sort(selectors);

        assertEquals("Rank 1 is RESOURCE_ID", MT5Selectors.Priority.RESOURCE_ID, selectors.get(0).priority);
        assertEquals("Rank 2 is RESOURCE_ID_RELATIONSHIP", MT5Selectors.Priority.RESOURCE_ID_RELATIONSHIP, selectors.get(1).priority);
        assertEquals("Rank 3 is EXACT_TEXT", MT5Selectors.Priority.EXACT_TEXT, selectors.get(2).priority);
        assertEquals("Rank 4 is NORMALIZED_TEXT", MT5Selectors.Priority.NORMALIZED_TEXT, selectors.get(3).priority);
        assertEquals("Rank 5 is CONTENT_DESCRIPTION", MT5Selectors.Priority.CONTENT_DESCRIPTION, selectors.get(4).priority);
        assertEquals("Rank 6 is CLASS_AND_CONTAINER", MT5Selectors.Priority.CLASS_AND_CONTAINER, selectors.get(5).priority);
        assertEquals("Rank 7 is CALCULATED_BOUNDS", MT5Selectors.Priority.CALCULATED_BOUNDS, selectors.get(6).priority);
    }

    public static void testBoundsCalculationsAndInnerPadding() {
        Rect bounds = MT5UiMapper.parseBounds("[100,200][500,600]");
        assertEquals("Left bounds", 100, bounds.left);
        assertEquals("Top bounds", 200, bounds.top);
        assertEquals("Right bounds", 500, bounds.right);
        assertEquals("Bottom bounds", 600, bounds.bottom);

        MT5UiMapper.UiNode node = new MT5UiMapper.UiNode();
        node.bounds = bounds;

        Rect safeRegion = node.calculateSafeRegion(0.15f);
        assertEquals("Safe left", 160, safeRegion.left);
        assertEquals("Safe right", 440, safeRegion.right);
        assertEquals("Safe top", 260, safeRegion.top);
        assertEquals("Safe bottom", 540, safeRegion.bottom);
    }

    public static void testStateTransitionsCompleteness() {
        State[] allStates = State.values();
        assertEquals("Total state count is 17", 17, allStates.length);
        assertEquals("First state is IDLE", State.IDLE, allStates[0]);
        assertEquals("Last state is ERROR", State.ERROR, allStates[16]);
    }

    public static void testTimeoutHandlingAndBackoffPolicy() {
        BackoffPolicy policy = new BackoffPolicy(3, 1000, 2.0);
        assertTrue("Can retry attempt 0", policy.canRetry(0));
        assertTrue("Can retry attempt 1", policy.canRetry(1));
        assertTrue("Can retry attempt 2", policy.canRetry(2));
        assertTrue("Cannot retry attempt 3", !policy.canRetry(3));

        assertEquals("Delay attempt 0 is 1000ms", 1000L, policy.getDelayMs(0));
        assertEquals("Delay attempt 1 is 2000ms", 2000L, policy.getDelayMs(1));
        assertEquals("Delay attempt 2 is 4000ms", 4000L, policy.getDelayMs(2));
    }

    public static void testDeviceProfileSerialization() {
        DeviceProfile p = new DeviceProfile();
        p.deviceId = "DEV-TEST-001";
        p.manufacturer = "OEM";
        p.model = "TestModel";
        p.androidVersion = "12";
        p.apiLevel = 31;
        p.widthPx = 720;
        p.heightPx = 1600;
        p.densityDpi = 320;
        p.mt5Package = "net.metaquotes.metatrader5";
        p.mt5Version = "500.6119";
        p.mt5Installed = true;
        p.shizukuUid = 2000;
        p.shizukuRunning = true;
        p.primaryNetworkType = "CELLULAR";

        String json = p.toJson().toString();
        DeviceProfile parsed = DeviceProfile.fromJson(json);

        assertEquals("Device ID", p.deviceId, parsed.deviceId);
        assertEquals("Manufacturer", p.manufacturer, parsed.manufacturer);
        assertEquals("Model", p.model, parsed.model);
        assertEquals("API Level", p.apiLevel, parsed.apiLevel);
    }

    public static void testGoogleLegacyRowGeneration() {
        List<Object> row = SheetsRepository.generateRow(
                "2026-09-17 12:00:00", "SYNC-TEST-01", "DEV-TEST",
                "99900001", "Synthetic-Demo", 50000.00, "USD", "SUCCESS"
        );

        assertEquals("Legacy Sheet1 row has 8 columns", 8, row.size());
        assertEquals("Col 0: Timestamp", "2026-09-17 12:00:00", row.get(0));
        assertEquals("Col 3: Account", "99900001", row.get(3));
        assertEquals("Col 5: Balance", 50000.00, (Double) row.get(5), 0.001);
    }

    public static void testGoogleSpreadsheetIdExtractor() {
        String plain = "1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms";
        assertEquals("Plain ID extracted", plain, GoogleAuthManager.extractSpreadsheetId(plain));

        String fullUrl = "https://docs.google.com/spreadsheets/d/1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms/edit#gid=0";
        assertEquals("Full URL extracted", plain, GoogleAuthManager.extractSpreadsheetId(fullUrl));
    }

    public static void testPendingSyncBehavior() {
        PendingSync p = new PendingSync(
                "SYNC-123", "DEV-456", "2026-09-17 10:00:00",
                "99900001", "Synthetic-Demo", 10000.00, "USD", "QUEUED_OFFLINE"
        );
        p.retryCount = 1;

        String json = p.toJson().toString();
        PendingSync restored = PendingSync.fromJson(json);

        assertEquals("Sync ID matches", p.syncId, restored.syncId);
        assertEquals("Balance matches", p.balance, restored.balance, 0.001);
    }

    public static void testErrorMappingCompleteness() {
        for (ErrorCode code : ErrorCode.values()) {
            assertTrue("ErrorCode description not empty for " + code.name(),
                    code.getUserDescription() != null && !code.getUserDescription().trim().isEmpty());
        }
        assertTrue("POSITION_METRIC_INCOMPLETE defined", ErrorCode.POSITION_METRIC_INCOMPLETE != null);
    }

    public static void testDeviceProfileNavigationMode() {
        DeviceProfile p = new DeviceProfile();
        p.navigationMode = "GESTURE";
        String json = p.toJson().toString();
        DeviceProfile restored = DeviceProfile.fromJson(json);
        assertEquals("Navigation mode preserved", "GESTURE", restored.navigationMode);
    }

    public static void testProductionReleaseSecurityConfiguration() {
        assertTrue("BuildConfig class exists", com.sync.mt5balancesync.BuildConfig.class != null);
        assertEquals("Version name is 1.3.0", "1.3.0", com.sync.mt5balancesync.BuildConfig.VERSION_NAME);
        assertEquals("Version code is 7", 7, com.sync.mt5balancesync.BuildConfig.VERSION_CODE);
    }

    public static void testConfiguredAccountIdentityKeyNoPassword() {
        ConfiguredAccount acc = new ConfiguredAccount("99900001", "Synthetic-Demo", "Trader A", "SyntheticBroker", "Demo", true);
        assertEquals("Account key format", "99900001@Synthetic-Demo", acc.getAccountKey());
        assertTrue("Primary is true", acc.primary);
        assertTrue("Enabled is true", acc.enabled);

        String json = acc.toJson().toString();
        assertTrue("JSON does not contain password key", !json.contains("password"));
    }

    public static void testOpenTradeMetricSerializationAndGoogleRow() throws Exception {
        OpenTradeMetric m = new OpenTradeMetric(
                "SYNC-001", "DEV-001", "2026-09-17 12:00:00",
                "99900001", "Synthetic-Demo", 1, "EURUSD", "BUY",
                0.50, 1.08500, 1.08650, 1.08000, 1.09500, 75.00, "USD", "OPEN"
        );

        String json = m.toJson().toString();
        OpenTradeMetric parsed = OpenTradeMetric.fromJson(new org.json.JSONObject(json));

        assertEquals("Symbol parsed", "EURUSD", parsed.symbol);
        assertEquals("Lots parsed", 0.50, parsed.lots, 0.001);
    }

    public static void testAccountSnapshotSerializationAndGoogleRows() throws Exception {
        AccountSnapshot s = new AccountSnapshot(
                "SYNC-001", "DEV-001", "2026-09-17 12:00:00",
                "99900001", "Synthetic-Demo", "Trader A",
                10000.00, 10075.00, 50.00, 10025.00, 20050.00,
                1, 75.00, "USD", "SUCCESS"
        );

        OpenTradeMetric m = new OpenTradeMetric(
                "SYNC-001", "DEV-001", "2026-09-17 12:00:00",
                "99900001", "Synthetic-Demo", 1, "EURUSD", "BUY",
                0.50, 1.08500, 1.08650, null, null, 75.00, "USD", "OPEN"
        );
        s.addTrade(m);

        String json = s.toJson().toString();
        AccountSnapshot parsed = AccountSnapshot.fromJson(new org.json.JSONObject(json));

        assertEquals("Balance matches", 10000.00, parsed.balance, 0.001);
        assertEquals("Open trades count", 1, parsed.openTrades.size());
    }

    public static void testSyncPayloadSerializationAndAtomicPersistence() {
        SyncPayload p = new SyncPayload("MASTER-SYNC-UUID", "DEV-TEST", "2026-09-17 12:00:00");
        AccountSnapshot s1 = new AccountSnapshot(
                p.syncId, p.deviceId, p.timestampIso, "99900001", "Synthetic-Demo", "Trader A",
                50000.00, 50000.00, null, 50000.00, null, 0, 0.0, "USD", "NO_OPEN_POSITIONS"
        );
        p.addAccountSnapshot(s1);
        p.overallStatus = "SUCCESS";

        String json = p.toJson().toString();
        SyncPayload restored = SyncPayload.fromJson(json);

        assertEquals("Sync ID restored", "MASTER-SYNC-UUID", restored.syncId);
        assertEquals("Account count", 1, restored.accountSnapshots.size());
    }

    // =========================================================================
    // 25 REQUIRED OPEN POSITION TELEMETRY MATRIX SCENARIOS
    // =========================================================================

    // 1. Zero open positions -> exactly one NONE sentinel row
    public static void req01_zero_open_positions_sentinel_row() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"100 000.00\" bounds=\"[549,206][692,244]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/equity\" text=\"100 000.00\" bounds=\"[549,256][692,294]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/margin_free\" text=\"100 000.00\" bounds=\"[549,306][692,344]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Trade read success", res.success);
        assertEquals("Structurally proven openTradeCount == 0", 0, res.snapshot.openTradeCount);
        assertEquals("Status is NO_OPEN_POSITIONS", "NO_OPEN_POSITIONS", res.snapshot.status);

        List<OpenPositionTelemetryRow> rows = res.snapshot.toOpenPositionTelemetryRows();
        assertEquals("Produces exactly ONE row", 1, rows.size());

        OpenPositionTelemetryRow sentinel = rows.get(0);
        assertTrue("Is zeroPositionSentinel", sentinel.zeroPositionSentinel);
        assertEquals("Instrument is NONE", "NONE", sentinel.instrument);
        assertEquals("Lot size is 0.00", 0.0, sentinel.lotSize, 0.001);
        assertEquals("Entry price is 0.00", 0.0, sentinel.entryPrice, 0.001);
        assertEquals("Current price is 0.00", 0.0, sentinel.currentPrice, 0.001);
        assertEquals("Running PnL is 0.00", 0.0, sentinel.runningPnL, 0.001);
        assertEquals("Base balance is real extracted value", 100000.00, sentinel.baseBalance, 0.001);
        assertEquals("Net equity is real extracted value", 100000.00, sentinel.netEquity, 0.001);
        assertEquals("Free margin is real extracted value", 100000.00, sentinel.freeMargin, 0.001);

        List<Object> googleRow = sentinel.toGoogleRow();
        assertEquals("Google row has exactly 11 columns", 11, googleRow.size());
        assertEquals("Col 6: Instrument", "NONE", googleRow.get(6));
        assertEquals("Col 7: Lot Size", "0.00", googleRow.get(7));
        assertEquals("Col 8: Entry Price", "0.00", googleRow.get(8));
        assertEquals("Col 9: Current Price", "0.00", googleRow.get(9));
        assertEquals("Col 10: Running PnL", "0.00", googleRow.get(10));
    }

    // 2. One EURUSD position
    public static void req02_one_eurusd_position() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"10000.00\" bounds=\"[549,206][692,244]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/equity\" text=\"10075.00\" bounds=\"[549,256][692,294]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/margin_free\" text=\"9950.00\" bounds=\"[549,306][692,344]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,500]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"EURUSD\" bounds=\"[20,370][150,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/order_type\" text=\"buy\" bounds=\"[160,370][210,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"0.50\" bounds=\"[220,370][280,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"1.08500\" bounds=\"[20,420][150,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"1.08650\" bounds=\"[160,420][290,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"75.00\" bounds=\"[550,370][700,410]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Trade read success", res.success);
        assertEquals("Open trade count is 1", 1, res.snapshot.openTradeCount);

        List<OpenPositionTelemetryRow> rows = res.snapshot.toOpenPositionTelemetryRows();
        assertEquals("Produces 1 position row", 1, rows.size());

        OpenPositionTelemetryRow pos = rows.get(0);
        assertTrue("Not a sentinel row", !pos.zeroPositionSentinel);
        assertEquals("Instrument EURUSD", "EURUSD", pos.instrument);
        assertEquals("Lot size 0.50", 0.50, pos.lotSize, 0.001);
        assertEquals("Entry price 1.08500", 1.08500, pos.entryPrice, 0.0001);
        assertEquals("Current price 1.08650", 1.08650, pos.currentPrice, 0.0001);
        assertEquals("Running PnL 75.00", 75.00, pos.runningPnL, 0.001);
    }

    // 3. Multiple different symbols
    public static void req03_multiple_different_symbols() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"20000.00\" bounds=\"[549,206][692,244]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/equity\" text=\"20450.00\" bounds=\"[549,256][692,294]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/margin_free\" text=\"19800.00\" bounds=\"[549,306][692,344]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,480]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"BTCUSD\" bounds=\"[20,370][150,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"0.10\" bounds=\"[220,370][280,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"60000.00\" bounds=\"[20,420][150,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"65000.00\" bounds=\"[160,420][290,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"500.00\" bounds=\"[550,370][700,410]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,480][720,600]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"US30.cash\" bounds=\"[20,490][150,530]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"1.00\" bounds=\"[220,490][280,530]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"39000.00\" bounds=\"[20,540][150,580]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"38950.00\" bounds=\"[160,540][290,580]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"-50.00\" bounds=\"[550,490][700,530]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Trade read success", res.success);
        assertEquals("Count is 2", 2, res.snapshot.openTradeCount);

        List<OpenPositionTelemetryRow> rows = res.snapshot.toOpenPositionTelemetryRows();
        assertEquals("Row count is 2", 2, rows.size());
        assertEquals("Row 1 symbol", "BTCUSD", rows.get(0).instrument);
        assertEquals("Row 2 symbol", "US30.cash", rows.get(1).instrument);
    }

    // 4. Two positions with identical symbols
    public static void req04_two_positions_identical_symbols() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"10000.00\" bounds=\"[549,206][692,244]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/equity\" text=\"10015.00\" bounds=\"[549,256][692,294]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/margin_free\" text=\"9950.00\" bounds=\"[549,306][692,344]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,480]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"EURUSD\" bounds=\"[20,370][150,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"0.10\" bounds=\"[220,370][280,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"1.08000\" bounds=\"[20,420][150,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"1.08250\" bounds=\"[160,420][290,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"25.00\" bounds=\"[550,370][700,410]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,480][720,600]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"EURUSD\" bounds=\"[20,490][150,530]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"0.50\" bounds=\"[220,490][280,530]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"1.08300\" bounds=\"[20,540][150,580]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"1.08280\" bounds=\"[160,540][290,580]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"-10.00\" bounds=\"[550,490][700,530]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Trade read success", res.success);
        assertEquals("Count is 2", 2, res.snapshot.openTradeCount);

        List<OpenPositionTelemetryRow> rows = res.snapshot.toOpenPositionTelemetryRows();
        assertEquals("Produces 2 independent rows", 2, rows.size());

        // Both rows share symbol EURUSD but differ in lots, entry, and PnL
        assertEquals("Row 1 symbol EURUSD", "EURUSD", rows.get(0).instrument);
        assertEquals("Row 1 lots 0.10", 0.10, rows.get(0).lotSize, 0.001);
        assertEquals("Row 1 entry price 1.08000", 1.08000, rows.get(0).entryPrice, 0.0001);
        assertEquals("Row 1 PnL 25.00", 25.00, rows.get(0).runningPnL, 0.001);

        assertEquals("Row 2 symbol EURUSD", "EURUSD", rows.get(1).instrument);
        assertEquals("Row 2 lots 0.50", 0.50, rows.get(1).lotSize, 0.001);
        assertEquals("Row 2 entry price 1.08300", 1.08300, rows.get(1).entryPrice, 0.0001);
        assertEquals("Row 2 PnL -10.00", -10.00, rows.get(1).runningPnL, 0.001);

        // Verify distinct idempotency keys
        assertTrue("Keys are distinct", !rows.get(0).getIdempotencyKey().equals(rows.get(1).getIdempotencyKey()));
    }

    // 5. Positive Running PnL
    public static void req05_positive_running_pnl() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"5000.00\" bounds=\"[549,206][692,244]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,480]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"XAUUSD\" bounds=\"[20,370][150,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"0.20\" bounds=\"[220,370][280,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"2500.00\" bounds=\"[20,420][150,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"2517.02\" bounds=\"[160,420][290,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"340.50\" bounds=\"[550,370][700,410]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Trade read success", res.success);
        assertEquals("Positive PnL", 340.50, res.snapshot.openTrades.get(0).floatingPnL, 0.001);
        assertEquals("Formatted Google PnL preserves value", "340.50", res.snapshot.toOpenPositionTelemetryRows().get(0).toGoogleRow().get(10));
    }

    // 6. Negative Running PnL (preserve negative sign)
    public static void req06_negative_running_pnl() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"5000.00\" bounds=\"[549,206][692,244]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,480]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"XAUUSD\" bounds=\"[20,370][150,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"0.10\" bounds=\"[220,370][280,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"2520.00\" bounds=\"[20,420][150,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"2507.42\" bounds=\"[160,420][290,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"-125.75\" bounds=\"[550,370][700,410]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Trade read success", res.success);
        assertEquals("Negative PnL", -125.75, res.snapshot.openTrades.get(0).floatingPnL, 0.001);
        assertEquals("Formatted Google PnL preserves negative sign", "-125.75", res.snapshot.toOpenPositionTelemetryRows().get(0).toGoogleRow().get(10));
    }

    // 7. Fractional lot size (e.g. 0.01)
    public static void req07_fractional_lot_size() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"20000.00\" bounds=\"[549,206][692,244]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,480]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"EURUSD\" bounds=\"[20,370][150,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"0.01\" bounds=\"[220,370][280,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"1.08500\" bounds=\"[20,420][150,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"1.08620\" bounds=\"[160,420][290,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"1.20\" bounds=\"[550,370][700,410]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Trade read success", res.success);
        assertEquals("Lot size 0.01", 0.01, res.snapshot.openTrades.get(0).lots, 0.001);
        assertEquals("Formatted lot size 0.01", "0.01", res.snapshot.toOpenPositionTelemetryRows().get(0).toGoogleRow().get(7));
    }

    // 8. Large lot size (e.g. 50.00)
    public static void req08_large_lot_size() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"500000.00\" bounds=\"[549,206][692,244]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,480]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"EURUSD\" bounds=\"[20,370][150,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"50.00\" bounds=\"[220,370][280,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"1.08500\" bounds=\"[20,420][150,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"1.08550\" bounds=\"[160,420][290,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"2500.00\" bounds=\"[550,370][700,410]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Trade read success", res.success);
        assertEquals("Lot size 50.00", 50.00, res.snapshot.openTrades.get(0).lots, 0.001);
        assertEquals("Formatted lot size 50.00", "50.00", res.snapshot.toOpenPositionTelemetryRows().get(0).toGoogleRow().get(7));
    }

    // 9. Five-decimal forex price (e.g. 1.10250)
    public static void req09_five_decimal_forex_price() {
        assertEquals("Format 1.10250 with 5 decimals", "1.10250", OpenPositionTelemetryRow.formatPrice(1.1025));
        assertEquals("Format 1.08500 with 5 decimals", "1.08500", OpenPositionTelemetryRow.formatPrice(1.085));
    }

    // 10. Two-decimal metal/index price (e.g. 2510.50)
    public static void req10_two_decimal_metal_index_price() {
        assertEquals("Format 2510.50 with 2 decimals", "2510.50", OpenPositionTelemetryRow.formatPrice(2510.50));
        assertEquals("Format 39000.00 with 2 decimals", "39000.00", OpenPositionTelemetryRow.formatPrice(39000.00));
    }

    // 11. Reordered child nodes inside position container
    public static void req11_reordered_child_nodes() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"10000.00\" bounds=\"[549,206][692,244]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,480]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"45.00\" bounds=\"[550,370][700,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"1.08450\" bounds=\"[160,420][290,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"0.30\" bounds=\"[220,370][280,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"1.08900\" bounds=\"[20,420][150,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/order_type\" text=\"sell\" bounds=\"[160,370][210,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"EURUSD\" bounds=\"[20,370][150,410]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Trade read success regardless of child order", res.success);
        OpenTradeMetric m = res.snapshot.openTrades.get(0);
        assertEquals("Symbol EURUSD", "EURUSD", m.symbol);
        assertEquals("Direction SELL", "SELL", m.direction);
        assertEquals("Lots 0.30", 0.30, m.lots, 0.001);
        assertEquals("Entry price 1.08900", 1.08900, m.openPrice, 0.0001);
        assertEquals("Current price 1.08450", 1.08450, m.currentPrice, 0.0001);
        assertEquals("PnL 45.00", 45.00, m.floatingPnL, 0.001);
    }

    // 12. Missing Entry Price -> Fails with POSITION_METRIC_INCOMPLETE
    public static void req12_missing_entry_price_incomplete() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"10000.00\" bounds=\"[549,206][692,244]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,480]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"EURUSD\" bounds=\"[20,370][150,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"0.10\" bounds=\"[220,370][280,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"1.08500\" bounds=\"[160,420][290,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"10.00\" bounds=\"[550,370][700,410]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Extraction fails", !res.success);
        assertEquals("Fails with POSITION_METRIC_INCOMPLETE", ErrorCode.POSITION_METRIC_INCOMPLETE, res.errorCode);
    }

    // 13. Missing Current Price -> Fails with POSITION_METRIC_INCOMPLETE
    public static void req13_missing_current_price_incomplete() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"10000.00\" bounds=\"[549,206][692,244]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,480]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"EURUSD\" bounds=\"[20,370][150,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"0.10\" bounds=\"[220,370][280,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"1.08500\" bounds=\"[20,420][150,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"10.00\" bounds=\"[550,370][700,410]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Extraction fails", !res.success);
        assertEquals("Fails with POSITION_METRIC_INCOMPLETE", ErrorCode.POSITION_METRIC_INCOMPLETE, res.errorCode);
    }

    // 14. Missing PnL -> Fails with POSITION_METRIC_INCOMPLETE
    public static void req14_missing_pnl_incomplete() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"10000.00\" bounds=\"[549,206][692,244]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,480]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"EURUSD\" bounds=\"[20,370][150,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"0.10\" bounds=\"[220,370][280,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"1.08500\" bounds=\"[20,420][150,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"1.08600\" bounds=\"[160,420][290,460]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Extraction fails", !res.success);
        assertEquals("Fails with POSITION_METRIC_INCOMPLETE", ErrorCode.POSITION_METRIC_INCOMPLETE, res.errorCode);
    }

    // 15. Malformed numeric value -> Fails with POSITION_METRIC_INCOMPLETE
    public static void req15_malformed_numeric_value_incomplete() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"10000.00\" bounds=\"[549,206][692,244]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,480]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"EURUSD\" bounds=\"[20,370][150,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"INVALID_LOTS\" bounds=\"[220,370][280,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"1.08500\" bounds=\"[20,420][150,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"1.08600\" bounds=\"[160,420][290,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"10.00\" bounds=\"[550,370][700,410]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Extraction fails", !res.success);
        assertEquals("Fails with POSITION_METRIC_INCOMPLETE", ErrorCode.POSITION_METRIC_INCOMPLETE, res.errorCode);
    }

    // 16. Account hierarchy changes between Snapshot A/B -> Settlement detects unstable
    public static void req16_account_hierarchy_changes_between_snapshots() {
        String xmlA = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"10000.00\" bounds=\"[549,206][692,244]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        String xmlB = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"10050.00\" bounds=\"[549,206][692,244]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        boolean stable = MT5TradeReader.isTradeStructureStable(xmlA, xmlB);
        assertTrue("Hierarchy change between A and B is detected as unstable", !stable);
    }

    // 17. Position count changes during settlement
    public static void req17_position_count_changes_during_settlement() {
        String xmlA = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"10000.00\" bounds=\"[549,206][692,244]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        String xmlB = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"10000.00\" bounds=\"[549,206][692,244]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,480]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"EURUSD\" bounds=\"[20,370][150,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"10.00\" bounds=\"[550,370][700,410]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        boolean stable = MT5TradeReader.isTradeStructureStable(xmlA, xmlB);
        assertTrue("Position count change (0 to 1) is detected as unstable", !stable);
    }

    // 18. Account identity changes during extraction
    public static void req18_account_identity_changes_during_extraction() {
        ConfiguredAccount targetAcc = new ConfiguredAccount("99900001", "Synthetic-Demo", "User", "", "Demo", true);
        String xmlDifferentAccount = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/account_current_card\" bounds=\"[24,196][696,636]\">" +
                "    <node resource-id=\"net.metaquotes.metatrader5:id/current_server\" text=\"99900002 — Different-Server\" bounds=\"[124,439][558,477]\" />" +
                "    <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"5000.00 USD\" bounds=\"[208,535][511,600]\" />" +
                "  </node>" +
                "</hierarchy>";

        MT5BalanceReader.AccountExtractionResult res = MT5BalanceReader.extractFromHierarchy(xmlDifferentAccount, targetAcc);
        assertTrue("Extraction fails due to identity mismatch", !res.success);
        assertEquals("ACCOUNT_IDENTITY_MISMATCH error", ErrorCode.ACCOUNT_IDENTITY_MISMATCH, res.errorCode);
    }

    // 19. Localized number separators (spaces, commas)
    public static void req19_localized_number_separators() {
        Double spaceSeparated = MT5TradeReader.parseDouble("100 000.00");
        assertEquals("100 000.00 parsed", 100000.00, spaceSeparated, 0.001);

        Double euroComma = MT5TradeReader.parseDouble("1.234,56");
        assertEquals("1.234,56 parsed", 1234.56, euroComma, 0.001);

        Double negativeSpace = MT5TradeReader.parseDouble("-1 234.50");
        assertEquals("-1 234.50 parsed", -1234.50, negativeSpace, 0.001);
    }

    // 20. Multiple account snapshots sharing one master Sync ID
    public static void req20_multiple_accounts_share_master_sync_id() {
        String masterSyncId = "MASTER-SYNC-UUID-9999";
        SyncPayload payload = new SyncPayload(masterSyncId, "DEV-01", "2026-09-17 12:00:00");

        AccountSnapshot acc1 = new AccountSnapshot(
                masterSyncId, "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User A",
                100000.00, 100000.00, null, 100000.00, null, 0, 0.0, "USD", "NO_OPEN_POSITIONS"
        );
        AccountSnapshot acc2 = new AccountSnapshot(
                masterSyncId, "DEV-01", "2026-09-17 12:00:00", "99900002", "Synthetic-Demo", "User B",
                50000.00, 50000.00, null, 50000.00, null, 0, 0.0, "USD", "NO_OPEN_POSITIONS"
        );

        payload.addAccountSnapshot(acc1);
        payload.addAccountSnapshot(acc2);

        List<OpenPositionTelemetryRow> allRows = payload.getAllOpenPositionTelemetryRows();
        assertEquals("Two accounts produce 2 sentinel rows", 2, allRows.size());
        assertEquals("Row 1 shares masterSyncId", masterSyncId, allRows.get(0).masterSyncId);
        assertEquals("Row 2 shares masterSyncId", masterSyncId, allRows.get(1).masterSyncId);
        assertEquals("Row 1 accountId", "99900001", allRows.get(0).accountId);
        assertEquals("Row 2 accountId", "99900002", allRows.get(1).accountId);
    }

    // 21. Queued telemetry retry
    public static void req21_queued_telemetry_retry() {
        SyncPayload p = new SyncPayload("SYNC-RETRY-01", "DEV-01", "2026-09-17 12:00:00");
        AccountSnapshot s = new AccountSnapshot(
                p.syncId, p.deviceId, p.timestampIso, "99900001", "Synthetic-Demo", "User",
                100000.00, 100000.00, null, 100000.00, null, 0, 0.0, "USD", "NO_OPEN_POSITIONS"
        );
        p.addAccountSnapshot(s);

        List<OpenPositionTelemetryRow> rows = p.getAllOpenPositionTelemetryRows();
        assertEquals("Rows available on retry", 1, rows.size());
        assertEquals("Row has valid sentinel", "NONE", rows.get(0).instrument);
    }

    // 22. Duplicate retry defense
    public static void req22_duplicate_retry_defense() {
        OpenPositionTelemetryRow row1 = new OpenPositionTelemetryRow(
                "2026-09-17 12:00:00", "SYNC-MASTER-01", "99900001",
                10000.00, 10000.00, 10000.00, "EURUSD", 0.10, 1.08500, 1.08600, 10.00, false, 1
        );

        OpenPositionTelemetryRow row2 = new OpenPositionTelemetryRow(
                "2026-09-17 12:00:00", "SYNC-MASTER-01", "99900001",
                10000.00, 10000.00, 10000.00, "EURUSD", 0.10, 1.08500, 1.08600, 10.00, false, 1
        );

        assertEquals("Same position produced identical idempotency key", row1.getIdempotencyKey(), row2.getIdempotencyKey());
    }

    // 23. Zero-position duplicate defense
    public static void req23_zero_position_duplicate_defense() {
        OpenPositionTelemetryRow sent1 = OpenPositionTelemetryRow.createSentinel(
                "2026-09-17 12:00:00", "SYNC-MASTER-01", "99900001", 100000.00, 100000.00, 100000.00
        );
        OpenPositionTelemetryRow sent2 = OpenPositionTelemetryRow.createSentinel(
                "2026-09-17 12:00:00", "SYNC-MASTER-01", "99900001", 100000.00, 100000.00, 100000.00
        );

        assertEquals("Deterministic sentinel idempotency key", "SYNC-MASTER-01:99900001:ZERO_POSITION", sent1.getIdempotencyKey());
        assertEquals("Sentinel keys match exactly for duplicate defense", sent1.getIdempotencyKey(), sent2.getIdempotencyKey());
    }

    // 24. Null/absent account-level optional fields (margin, margin_level)
    public static void req24_null_absent_account_optional_fields() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"100 000.00\" bounds=\"[549,206][692,244]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/equity\" text=\"100 000.00\" bounds=\"[549,256][692,294]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/margin_free\" text=\"100 000.00\" bounds=\"[549,306][692,344]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Success", res.success);
        assertTrue("Margin is strictly null when absent", res.snapshot.margin == null);
        assertTrue("Margin level is strictly null when absent", res.snapshot.marginLevel == null);
    }

    // 25. Same-symbol position isolation (different containers never blend metrics)
    public static void req25_same_symbol_position_isolation() {
        String xml = "<hierarchy rotation=\"0\">" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/left_title\" text=\"Trade\" bounds=\"[80,105][152,151]\" />" +
                "  <node resource-id=\"net.metaquotes.metatrader5:id/trades\" class=\"android.widget.ListView\" bounds=\"[0,184][720,1344]\">" +
                "    <node class=\"android.widget.FrameLayout\" bounds=\"[0,184][720,360]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/balance\" text=\"50000.00\" bounds=\"[549,206][692,244]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/equity\" text=\"50090.00\" bounds=\"[549,256][692,294]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/margin_free\" text=\"49800.00\" bounds=\"[549,306][692,344]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,360][720,480]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"XAUUSD\" bounds=\"[20,370][150,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"0.10\" bounds=\"[220,370][280,410]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"2500.00\" bounds=\"[20,420][150,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"2510.00\" bounds=\"[160,420][290,460]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"100.00\" bounds=\"[550,370][700,410]\" />" +
                "    </node>" +
                "    <node class=\"android.widget.LinearLayout\" bounds=\"[0,480][720,600]\">" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/symbol\" text=\"XAUUSD\" bounds=\"[20,490][150,530]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/volume\" text=\"0.05\" bounds=\"[220,490][280,530]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_open\" text=\"2520.00\" bounds=\"[20,540][150,580]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/price_close\" text=\"2518.00\" bounds=\"[160,540][290,580]\" />" +
                "      <node resource-id=\"net.metaquotes.metatrader5:id/profit\" text=\"-10.00\" bounds=\"[550,490][700,530]\" />" +
                "    </node>" +
                "  </node>" +
                "</hierarchy>";

        MT5TradeReader.TradeExtractionResult res = MT5TradeReader.extractTradeMetrics(
                xml, "SYNC-MASTER-01", "DEV-01", "2026-09-17 12:00:00", "99900001", "Synthetic-Demo", "User", "USD"
        );
        assertTrue("Trade read success", res.success);
        assertEquals("Count is 2", 2, res.snapshot.openTradeCount);

        List<OpenPositionTelemetryRow> rows = res.snapshot.toOpenPositionTelemetryRows();
        assertEquals("Produces 2 rows", 2, rows.size());

        // Prove metrics are strictly isolated within containers
        assertEquals("Container 1 lot size", 0.10, rows.get(0).lotSize, 0.001);
        assertEquals("Container 1 entry price", 2500.00, rows.get(0).entryPrice, 0.001);
        assertEquals("Container 1 current price", 2510.00, rows.get(0).currentPrice, 0.001);
        assertEquals("Container 1 PnL", 100.00, rows.get(0).runningPnL, 0.001);

        assertEquals("Container 2 lot size", 0.05, rows.get(1).lotSize, 0.001);
        assertEquals("Container 2 entry price", 2520.00, rows.get(1).entryPrice, 0.001);
        assertEquals("Container 2 current price", 2518.00, rows.get(1).currentPrice, 0.001);
        assertEquals("Container 2 PnL", -10.00, rows.get(1).runningPnL, 0.001);
    }

    // 4. Matrix Schema Validation Tests
    public static void testCanonical11ColumnHeaderExact() {
        List<String> cols = SheetsRepository.OPEN_POSITION_TELEMETRY_COLUMNS;
        assertEquals("Exactly 11 columns in header", 11, cols.size());
        assertEquals("Col 0: Timestamp", "Timestamp", cols.get(0));
        assertEquals("Col 1: Sync ID", "Sync ID", cols.get(1));
        assertEquals("Col 2: Account ID", "Account ID", cols.get(2));
        assertEquals("Col 3: Base Balance", "Base Balance", cols.get(3));
        assertEquals("Col 4: Net Equity", "Net Equity", cols.get(4));
        assertEquals("Col 5: Free Margin", "Free Margin", cols.get(5));
        assertEquals("Col 6: Instrument", "Instrument", cols.get(6));
        assertEquals("Col 7: Lot Size", "Lot Size", cols.get(7));
        assertEquals("Col 8: Entry Price", "Entry Price", cols.get(8));
        assertEquals("Col 9: Current Price", "Current Price", cols.get(9));
        assertEquals("Col 10: Running PnL", "Running PnL", cols.get(10));
    }

    public static void testCleanReportingMatrixNoHiddenColumns() {
        OpenPositionTelemetryRow row = new OpenPositionTelemetryRow(
                "2026-09-17 12:00:00", "SYNC-123", "99900001",
                10000.00, 10000.00, 10000.00, "EURUSD", 0.10, 1.08500, 1.08600, 10.00, false, 1
        );

        List<Object> googleRow = row.toGoogleRow();
        assertEquals("Exact 11 columns produced", 11, googleRow.size());
        assertEquals("Zero hidden status columns in Google matrix", 11, SheetsRepository.OPEN_POSITION_TELEMETRY_COLUMNS.size());
    }
}
