package com.sync.mt5balancesync.mt5;

import com.sync.mt5balancesync.core.AccountSnapshot;
import com.sync.mt5balancesync.core.ErrorCode;
import com.sync.mt5balancesync.core.OpenTradeMetric;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * MT5TradeReader extracts, normalizes, parses, and validates account-level metrics
 * (Balance, Equity, Margin, Free Margin, Margin Level) and isolated position metrics
 * directly from the MT5 Trade view hierarchy.
 *
 * Rules:
 * 1. Multi-node structural grouping: each position is parsed within its isolated container.
 * 2. Strict field validation: for actual positions, if instrument, lotSize, entryPrice,
 *    currentPrice, or runningPnL cannot be reliably associated, fail with POSITION_METRIC_INCOMPLETE.
 * 3. Zero open positions: structurally proven empty list -> openTradeCount=0, totalFloatingPnL=0.0,
 *    status=NO_OPEN_POSITIONS (produces exactly one NONE sentinel row in OpenPositionTelemetry).
 */
public class MT5TradeReader {

    private static final Pattern NUMERIC_CLEANER = Pattern.compile("[^0-9.,-]");

    public static class TradeExtractionResult {
        public final boolean success;
        public final ErrorCode errorCode;
        public final String message;
        public final AccountSnapshot snapshot;

        public TradeExtractionResult(boolean success, ErrorCode errorCode, String message, AccountSnapshot snapshot) {
            this.success = success;
            this.errorCode = errorCode;
            this.message = message != null ? message : "";
            this.snapshot = snapshot;
        }

        public static TradeExtractionResult success(AccountSnapshot snapshot) {
            return new TradeExtractionResult(true, ErrorCode.NONE, "Success", snapshot);
        }

        public static TradeExtractionResult failure(ErrorCode code, String msg) {
            return new TradeExtractionResult(false, code, msg, null);
        }
    }

    private static class ParsePositionResult {
        final OpenTradeMetric metric;
        final boolean incomplete;
        final String reason;

        ParsePositionResult(OpenTradeMetric metric) {
            this.metric = metric;
            this.incomplete = false;
            this.reason = "";
        }

        ParsePositionResult(String reason) {
            this.metric = null;
            this.incomplete = true;
            this.reason = reason;
        }
    }

    private static class PositionContainersResult {
        final List<OpenTradeMetric> trades;
        final ErrorCode errorCode;
        final String errorMessage;

        PositionContainersResult(List<OpenTradeMetric> trades) {
            this.trades = trades;
            this.errorCode = ErrorCode.NONE;
            this.errorMessage = "";
        }

        PositionContainersResult(ErrorCode code, String msg) {
            this.trades = new ArrayList<>();
            this.errorCode = code;
            this.errorMessage = msg;
        }
    }

    /**
     * Parses the Trade view XML hierarchy into an AccountSnapshot with trade rows.
     */
    public static TradeExtractionResult extractTradeMetrics(String xmlHierarchy, String syncId, String deviceId,
                                                             String timestampIso, String accountId, String server,
                                                             String accountName, String currency) {
        if (xmlHierarchy == null || !xmlHierarchy.contains("<hierarchy")) {
            return TradeExtractionResult.failure(ErrorCode.MT5_UI_UNKNOWN, "Hierarchy dump is empty or malformed");
        }

        MT5UiMapper.UiNode root = MT5UiMapper.parseHierarchy(xmlHierarchy);
        if (root == null) {
            return TradeExtractionResult.failure(ErrorCode.MT5_UI_UNKNOWN, "Failed to parse UI XML");
        }

        // Verify Trade Screen Title or ListView presence
        MT5UiMapper.UiNode titleNode = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/left_title"));
        boolean hasTradeTitle = titleNode != null && "Trade".equalsIgnoreCase(titleNode.text.trim());
        MT5UiMapper.UiNode tradesList = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/trades"));

        if (!hasTradeTitle && tradesList == null) {
            return TradeExtractionResult.failure(ErrorCode.MT5_UI_UNKNOWN, "Not on MT5 Trade screen");
        }

        // 1. Account-Level Trade Metrics
        MT5UiMapper.UiNode balanceNode = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/balance"));
        MT5UiMapper.UiNode equityNode = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/equity"));
        MT5UiMapper.UiNode freeMarginNode = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/margin_free"));
        MT5UiMapper.UiNode marginNode = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/margin"));
        MT5UiMapper.UiNode marginLevelNode = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/margin_level"));
        MT5UiMapper.UiNode floatingPnlHeaderNode = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/profit_header"));

        if (balanceNode == null || balanceNode.text.trim().isEmpty()) {
            return TradeExtractionResult.failure(ErrorCode.BALANCE_NOT_FOUND, "Balance node not found in Trade view");
        }

        Double parsedBalance = parseDouble(balanceNode.text);
        if (parsedBalance == null) {
            return TradeExtractionResult.failure(ErrorCode.BALANCE_INVALID, "Invalid balance format in Trade view: " + balanceNode.text);
        }

        Double parsedEquity = equityNode != null ? parseDouble(equityNode.text) : parsedBalance;
        if (parsedEquity == null) parsedEquity = parsedBalance;

        Double parsedFreeMargin = freeMarginNode != null ? parseDouble(freeMarginNode.text) : parsedEquity;
        if (parsedFreeMargin == null) parsedFreeMargin = parsedEquity;

        Double parsedMargin = (marginNode != null && !marginNode.text.trim().isEmpty()) ? parseDouble(marginNode.text) : null;
        Double parsedMarginLevel = (marginLevelNode != null && !marginLevelNode.text.trim().isEmpty()) ? parseDouble(marginLevelNode.text) : null;

        // 2. Position Containers Isolation & Strict Field Validation
        List<OpenTradeMetric> openTrades = new ArrayList<>();
        if (tradesList != null) {
            PositionContainersResult containersResult = findPositionContainers(
                    tradesList, syncId, deviceId, timestampIso, accountId, server, currency
            );
            if (containersResult.errorCode != ErrorCode.NONE) {
                return TradeExtractionResult.failure(containersResult.errorCode, containersResult.errorMessage);
            }
            openTrades.addAll(containersResult.trades);
        }

        int tradeCount = openTrades.size();
        Double totalFloatingPnL;
        String status;

        if (tradeCount == 0) {
            openTrades.clear();
            totalFloatingPnL = 0.0; // Structurally proven zero open positions
            status = "NO_OPEN_POSITIONS";
        } else {
            status = "SUCCESS";
            double sum = 0.0;
            for (OpenTradeMetric ot : openTrades) {
                sum += ot.floatingPnL;
            }
            if (floatingPnlHeaderNode != null && !floatingPnlHeaderNode.text.trim().isEmpty()) {
                Double headerPnL = parseDouble(floatingPnlHeaderNode.text);
                totalFloatingPnL = (headerPnL != null) ? headerPnL : sum;
            } else {
                totalFloatingPnL = sum;
            }
        }

        AccountSnapshot snapshot = new AccountSnapshot(
                syncId, deviceId, timestampIso, accountId, server, accountName,
                parsedBalance, parsedEquity, parsedMargin, parsedFreeMargin, parsedMarginLevel,
                tradeCount, totalFloatingPnL, currency, status
        );

        for (OpenTradeMetric ot : openTrades) {
            snapshot.addTrade(ot);
        }

        return TradeExtractionResult.success(snapshot);
    }

    /**
     * Identifies whether a node within trades list represents a position container.
     */
    public static boolean isPositionContainer(MT5UiMapper.UiNode node) {
        if (node == null) return false;

        // Exclude header cards containing account metrics
        if (MT5UiMapper.findFirst(node, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/balance")) != null ||
            MT5UiMapper.findFirst(node, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/equity")) != null ||
            MT5UiMapper.findFirst(node, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/margin_free")) != null) {
            return false;
        }

        // Must contain position attributes
        if (MT5UiMapper.findFirst(node, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/symbol")) != null ||
            MT5UiMapper.findFirst(node, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/profit")) != null ||
            MT5UiMapper.findFirst(node, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/order_type")) != null ||
            MT5UiMapper.findFirst(node, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/price_open")) != null ||
            MT5UiMapper.findFirst(node, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/volume")) != null) {
            return true;
        }

        return false;
    }

    /**
     * Traverses children of trades ListView and isolates each trade container.
     */
    public static List<MT5UiMapper.UiNode> getPositionContainers(MT5UiMapper.UiNode tradesList) {
        List<MT5UiMapper.UiNode> list = new ArrayList<>();
        if (tradesList == null) return list;

        for (MT5UiMapper.UiNode child : tradesList.children) {
            if (isPositionContainer(child)) {
                list.add(child);
            } else {
                for (MT5UiMapper.UiNode grandchild : child.children) {
                    if (isPositionContainer(grandchild)) {
                        list.add(grandchild);
                    }
                }
            }
        }
        return list;
    }

    private static PositionContainersResult findPositionContainers(MT5UiMapper.UiNode tradesList, String syncId,
                                                                   String deviceId, String timestampIso,
                                                                   String accountId, String server,
                                                                   String currency) {
        List<OpenTradeMetric> results = new ArrayList<>();
        List<MT5UiMapper.UiNode> containers = getPositionContainers(tradesList);

        int index = 1;
        for (MT5UiMapper.UiNode container : containers) {
            ParsePositionResult parseRes = parseTradeContainer(
                    container, syncId, deviceId, timestampIso, accountId, server, currency, index
            );
            if (parseRes.incomplete) {
                return new PositionContainersResult(ErrorCode.POSITION_METRIC_INCOMPLETE, parseRes.reason);
            }
            results.add(parseRes.metric);
            index++;
        }

        return new PositionContainersResult(results);
    }

    /**
     * Parses all fields within a single structurally isolated position container.
     * Enforces strict validation: missing instrument, lotSize, entryPrice,
     * currentPrice, or runningPnL fails with incomplete=true.
     */
    private static ParsePositionResult parseTradeContainer(MT5UiMapper.UiNode container, String syncId, String deviceId,
                                                           String timestampIso, String accountId, String server,
                                                           String currency, int tradeIndex) {
        MT5UiMapper.UiNode symbolNode = MT5UiMapper.findFirst(container, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/symbol"));
        MT5UiMapper.UiNode orderTypeNode = MT5UiMapper.findFirst(container, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/order_type"));
        MT5UiMapper.UiNode volumeNode = MT5UiMapper.findFirst(container, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/volume"));
        MT5UiMapper.UiNode priceOpenNode = MT5UiMapper.findFirst(container, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/price_open"));
        MT5UiMapper.UiNode priceCloseNode = MT5UiMapper.findFirst(container, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/price_close"));
        MT5UiMapper.UiNode slNode = MT5UiMapper.findFirst(container, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/sl"));
        MT5UiMapper.UiNode tpNode = MT5UiMapper.findFirst(container, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/tp"));
        MT5UiMapper.UiNode profitNode = MT5UiMapper.findFirst(container, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/profit"));

        // 1. Instrument != blank
        if (symbolNode == null || symbolNode.text.trim().isEmpty()) {
            return new ParsePositionResult("Instrument symbol missing or empty in position container #" + tradeIndex);
        }
        String symbol = symbolNode.text.trim();

        // 2. Lot Size is valid numeric
        if (volumeNode == null || volumeNode.text.trim().isEmpty()) {
            return new ParsePositionResult("Lot size node missing for " + symbol + " (position #" + tradeIndex + ")");
        }
        Double lots = parseDouble(volumeNode.text);
        if (lots == null) {
            return new ParsePositionResult("Lot size could not be parsed as valid numeric: '" + volumeNode.text + "' for " + symbol);
        }

        // 3. Entry Price is valid numeric
        if (priceOpenNode == null || priceOpenNode.text.trim().isEmpty()) {
            return new ParsePositionResult("Entry price node missing for " + symbol + " (position #" + tradeIndex + ")");
        }
        Double openPrice = parseDouble(priceOpenNode.text);
        if (openPrice == null) {
            return new ParsePositionResult("Entry price could not be parsed as valid numeric: '" + priceOpenNode.text + "' for " + symbol);
        }

        // 4. Current Market Price is valid numeric
        if (priceCloseNode == null || priceCloseNode.text.trim().isEmpty()) {
            return new ParsePositionResult("Current price node missing for " + symbol + " (position #" + tradeIndex + ")");
        }
        Double currentPrice = parseDouble(priceCloseNode.text);
        if (currentPrice == null) {
            return new ParsePositionResult("Current price could not be parsed as valid numeric: '" + priceCloseNode.text + "' for " + symbol);
        }

        // 5. Running PnL is valid numeric
        if (profitNode == null || profitNode.text.trim().isEmpty()) {
            return new ParsePositionResult("Running PnL node missing for " + symbol + " (position #" + tradeIndex + ")");
        }
        Double floatingPnL = parseDouble(profitNode.text);
        if (floatingPnL == null) {
            return new ParsePositionResult("Running PnL could not be parsed as valid numeric: '" + profitNode.text + "' for " + symbol);
        }

        String direction = (orderTypeNode != null && !orderTypeNode.text.trim().isEmpty())
                ? orderTypeNode.text.trim().toUpperCase() : "BUY";
        Double sl = (slNode != null && !slNode.text.trim().isEmpty() && !slNode.text.trim().equals("-"))
                ? parseDouble(slNode.text) : null;
        Double tp = (tpNode != null && !tpNode.text.trim().isEmpty() && !tpNode.text.trim().equals("-"))
                ? parseDouble(tpNode.text) : null;

        OpenTradeMetric metric = new OpenTradeMetric(
                syncId, deviceId, timestampIso, accountId, server, tradeIndex,
                symbol, direction, lots, openPrice, currentPrice, sl, tp,
                floatingPnL, currency, "OPEN"
        );

        return new ParsePositionResult(metric);
    }

    /**
     * Verifies structural stability between two Trade hierarchy snapshots.
     * Compares Trade container presence, position-container count, symbols, and balance presence.
     */
    public static boolean isTradeStructureStable(String xmlA, String xmlB) {
        if (xmlA == null || xmlB == null) return false;
        MT5UiMapper.UiNode rootA = MT5UiMapper.parseHierarchy(xmlA);
        MT5UiMapper.UiNode rootB = MT5UiMapper.parseHierarchy(xmlB);
        if (rootA == null || rootB == null) return false;

        MT5UiMapper.UiNode listA = MT5UiMapper.findFirst(rootA, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/trades"));
        MT5UiMapper.UiNode listB = MT5UiMapper.findFirst(rootB, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/trades"));
        if (listA == null || listB == null) return false;

        // Compare position container counts
        List<MT5UiMapper.UiNode> containersA = getPositionContainers(listA);
        List<MT5UiMapper.UiNode> containersB = getPositionContainers(listB);
        if (containersA.size() != containersB.size()) return false;

        // Compare position details
        for (int i = 0; i < containersA.size(); i++) {
            MT5UiMapper.UiNode nodeA = containersA.get(i);
            MT5UiMapper.UiNode nodeB = containersB.get(i);

            MT5UiMapper.UiNode symA = MT5UiMapper.findFirst(nodeA, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/symbol"));
            MT5UiMapper.UiNode symB = MT5UiMapper.findFirst(nodeB, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/symbol"));
            if (symA != null && symB != null) {
                if (!symA.text.equals(symB.text)) return false;
            } else if (symA != symB) {
                return false;
            }
        }

        // Compare balance presence and value
        MT5UiMapper.UiNode balA = MT5UiMapper.findFirst(rootA, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/balance"));
        MT5UiMapper.UiNode balB = MT5UiMapper.findFirst(rootB, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/balance"));
        if (balA == null || balB == null) return false;
        if (!balA.text.equals(balB.text)) return false;

        return true;
    }

    public static Double parseDouble(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String cleaned = raw.replace('\u00A0', ' ').replace('\u202F', ' ').trim();
        cleaned = cleaned.replaceAll("(?i)[a-z\\$\\€\\£\\¥\\₹]", "").trim();
        cleaned = cleaned.replaceAll("\\s+", "");

        if (cleaned.isEmpty()) return null;

        // European 1.234,56
        if (cleaned.matches("^-?\\d{1,3}(\\.\\d{3})*,\\d+$")) {
            cleaned = cleaned.replace(".", "").replace(',', '.');
        } else if (cleaned.matches("^-?\\d{1,3}(,\\d{3})*\\.\\d+$")) {
            cleaned = cleaned.replace(",", "");
        } else if (cleaned.matches("^-?\\d+,\\d+$")) {
            cleaned = cleaned.replace(',', '.');
        } else {
            cleaned = cleaned.replace(",", "");
        }

        try {
            double val = Double.parseDouble(cleaned);
            if (Double.isNaN(val) || Double.isInfinite(val)) return null;
            return val;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static double parseDoubleOrDefault(String raw, double defVal) {
        Double d = parseDouble(raw);
        return d != null ? d : defVal;
    }
}
