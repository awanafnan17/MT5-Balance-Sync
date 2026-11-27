package com.sync.mt5balancesync.mt5;

import com.sync.mt5balancesync.core.ErrorCode;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MT5BalanceReader extracts, normalizes, parses, and validates account balance data
 * from the live MT5 UI hierarchy with stale data protection and identity verification.
 */
public class MT5BalanceReader {

    private static final Pattern CURRENCY_CODE_PATTERN = Pattern.compile("(?i)\\b(USD|EUR|GBP|JPY|AUD|CAD|CHF|NZD|USDT|BTC|ETH|ZAR)\\b");
    private static final Pattern CURRENCY_SYMBOL_PATTERN = Pattern.compile("([\\$\\€\\£\\¥\\₹])");

    public static class ParsedBalance {
        public final boolean isValid;
        public final double amount;
        public final String currency;
        public final String rawString;
        public final ErrorCode errorCode;

        public ParsedBalance(boolean isValid, double amount, String currency, String rawString, ErrorCode errorCode) {
            this.isValid = isValid;
            this.amount = amount;
            this.currency = currency != null ? currency : "";
            this.rawString = rawString != null ? rawString : "";
            this.errorCode = errorCode;
        }

        public static ParsedBalance invalid(ErrorCode code, String raw) {
            return new ParsedBalance(false, 0.0, "", raw, code);
        }

        public static ParsedBalance valid(double amount, String currency, String raw) {
            return new ParsedBalance(true, amount, currency, raw, ErrorCode.NONE);
        }
    }

    public static class AccountExtractionResult {
        public final boolean success;
        public final ErrorCode errorCode;
        public final String accountId;
        public final String server;
        public final String accountName;
        public final ParsedBalance balance;
        public final String message;

        public AccountExtractionResult(boolean success, ErrorCode errorCode, String accountId, String server, String accountName, ParsedBalance balance, String message) {
            this.success = success;
            this.errorCode = errorCode;
            this.accountId = accountId != null ? accountId : "";
            this.server = server != null ? server : "";
            this.accountName = accountName != null ? accountName : "";
            this.balance = balance;
            this.message = message != null ? message : "";
        }

        public static AccountExtractionResult failure(ErrorCode code, String msg) {
            return new AccountExtractionResult(false, code, "", "", "", null, msg);
        }
    }

    /**
     * Parses raw balance text (e.g. "1 234.56 USD", "1,234.56", "1 234.56", "1234.56", "$1,234.56", "-500.25 EUR")
     */
    public static ParsedBalance parseBalanceString(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return ParsedBalance.invalid(ErrorCode.BALANCE_NOT_FOUND, raw);
        }

        String cleaned = raw.replace('\u00A0', ' ').replace('\u202F', ' ').trim();

        // 1. Detect Currency Code / Symbol
        String currency = "";
        Matcher codeMatcher = CURRENCY_CODE_PATTERN.matcher(cleaned);
        if (codeMatcher.find()) {
            currency = codeMatcher.group(1).toUpperCase();
        } else {
            Matcher symMatcher = CURRENCY_SYMBOL_PATTERN.matcher(cleaned);
            if (symMatcher.find()) {
                currency = symMatcher.group(1);
            }
        }

        // 2. Isolate numeric component
        // Remove currency letters and symbols
        String numStr = cleaned.replaceAll("(?i)[a-z\\$\\€\\£\\¥\\₹]", "").trim();

        // Handle space thousands separators: "1 234.56" -> "1234.56"
        numStr = numStr.replaceAll("\\s+", "");

        // Determine decimal vs thousand formatting
        // Case A: European "1.234,56"
        if (numStr.matches("^-?\\d{1,3}(\\.\\d{3})*,\\d{2}$")) {
            numStr = numStr.replace(".", "").replace(',', '.');
        } 
        // Case B: Standard US/UK "1,234.56"
        else if (numStr.matches("^-?\\d{1,3}(,\\d{3})*\\.\\d+$")) {
            numStr = numStr.replace(",", "");
        }
        // Case C: Comma decimal without thousands separator "-1234,56"
        else if (numStr.matches("^-?\\d+,\\d+$")) {
            numStr = numStr.replace(',', '.');
        }
        // Case D: Plain or already dot separated "1234.56"
        else {
            numStr = numStr.replace(",", "");
        }

        try {
            double value = Double.parseDouble(numStr);
            if (Double.isNaN(value) || Double.isInfinite(value)) {
                return ParsedBalance.invalid(ErrorCode.BALANCE_INVALID, raw);
            }
            return ParsedBalance.valid(value, currency, raw);
        } catch (NumberFormatException e) {
            return ParsedBalance.invalid(ErrorCode.BALANCE_INVALID, raw);
        }
    }

    /**
     * Extracts and validates account data from the parsed MT5 hierarchy.
     */
    public static AccountExtractionResult extractFromHierarchy(String xmlHierarchy, ConfiguredAccount expectedAccount) {
        if (xmlHierarchy == null || !xmlHierarchy.contains("<hierarchy")) {
            return AccountExtractionResult.failure(ErrorCode.MT5_UI_UNKNOWN, "Hierarchy dump is empty or malformed");
        }

        MT5UiMapper.UiNode root = MT5UiMapper.parseHierarchy(xmlHierarchy);
        if (root == null) {
            return AccountExtractionResult.failure(ErrorCode.MT5_UI_UNKNOWN, "Failed to parse UI XML");
        }

        // Locate active account card or container (supporting both compressed and full hierarchy)
        MT5UiMapper.UiNode card = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_CURRENT_ACCOUNT_CARD));
        if (card == null) {
            card = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_ACCOUNTS_RECYCLER));
        }
        if (card == null) {
            card = root;
        }

        // Extract User Name
        MT5UiMapper.UiNode nameNode = MT5UiMapper.findFirst(card, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_CURRENT_USER_NAME));
        String userName = nameNode != null ? nameNode.text.trim() : "";

        // Extract Current Server / Login String (e.g., "12345678 — Broker-Demo")
        MT5UiMapper.UiNode serverNode = MT5UiMapper.findFirst(card, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_CURRENT_SERVER));
        String serverStr = serverNode != null ? serverNode.text.trim() : "";

        String loginNum = "";
        String serverName = "";
        if (serverStr.contains("—")) {
            String[] parts = serverStr.split("—");
            loginNum = parts[0].trim();
            serverName = parts.length > 1 ? parts[1].trim() : "";
        } else if (serverStr.contains("-")) {
            String[] parts = serverStr.split("-");
            loginNum = parts[0].trim();
            serverName = parts.length > 1 ? parts[1].trim() : "";
        } else {
            loginNum = serverStr;
            serverName = serverStr;
        }

        // Account Identity Verification
        if (expectedAccount != null && expectedAccount.loginNumber != null && !expectedAccount.loginNumber.isEmpty()) {
            if (!serverStr.contains(expectedAccount.loginNumber) && !loginNum.equals(expectedAccount.loginNumber)) {
                return AccountExtractionResult.failure(
                        ErrorCode.ACCOUNT_IDENTITY_MISMATCH,
                        "Detected account (" + loginNum + " - " + serverName + ") does not match configured account (" + expectedAccount.loginNumber + ")"
                );
            }
        }

        // Extract Balance Node
        MT5UiMapper.UiNode balanceNode = MT5UiMapper.findFirst(card, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_CURRENT_BALANCE));
        if (balanceNode == null || balanceNode.text.trim().isEmpty()) {
            return AccountExtractionResult.failure(ErrorCode.BALANCE_NOT_FOUND, "Balance node not found or empty on active card");
        }

        ParsedBalance balance = parseBalanceString(balanceNode.text);
        if (!balance.isValid) {
            return AccountExtractionResult.failure(balance.errorCode, "Invalid balance format: " + balanceNode.text);
        }

        return new AccountExtractionResult(
                true,
                ErrorCode.NONE,
                loginNum,
                serverName,
                userName,
                balance,
                "Successfully extracted balance"
        );
    }
}
