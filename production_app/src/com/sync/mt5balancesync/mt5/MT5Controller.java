package com.sync.mt5balancesync.mt5;

import com.sync.mt5balancesync.bridge.PrivilegedBridge;
import com.sync.mt5balancesync.core.ErrorCode;

import java.util.ArrayList;
import java.util.List;

/**
 * MT5Controller coordinates high-level UI automation, screen navigation,
 * account discovery, balance extraction, and Trade-view metric collection.
 */
public class MT5Controller {

    private final PrivilegedBridge bridge;
    private final String mt5Package;

    public MT5Controller(PrivilegedBridge bridge, String mt5Package) {
        this.bridge = bridge;
        this.mt5Package = (mt5Package != null && !mt5Package.isEmpty()) ? mt5Package : "net.metaquotes.metatrader5";
    }

    public boolean ensureForeground() {
        return bridge.launchPackage(mt5Package);
    }

    /**
     * Navigates to the Accounts screen if not already there.
     */
    public boolean navigateToAccountsScreen() {
        if (verifyAccountsScreen()) {
            return true;
        }

        // Tap Quotes first to ensure stable tab state if coming from Trade/Charts
        bridge.performTap(80, 1400);
        try { Thread.sleep(600); } catch (InterruptedException ignored) {}

        // Step 1: Check fresh hierarchy
        String dump = bridge.dumpUiHierarchy();
        if (dump != null && !dump.isEmpty()) {
            MT5UiMapper.UiNode root = MT5UiMapper.parseHierarchy(dump);
            if (root != null) {
                // Check if navigation drawer is already open (look for "Manage accounts")
                MT5UiMapper.UiNode manageAccNode = MT5UiMapper.findFirst(root, MT5Selectors.getManageAccountsSelectors());
                if (manageAccNode != null) {
                    bridge.performTap(manageAccNode.getSafeCenterX(), manageAccNode.getSafeCenterY());
                    try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                    return verifyAccountsScreen();
                }

                // Open Navigation Drawer via hamburger button or top-left actionbar_back
                MT5UiMapper.UiNode drawerBtn = MT5UiMapper.findFirst(root, MT5Selectors.getNavigationDrawerSelectors());
                if (drawerBtn != null) {
                    bridge.performTap(drawerBtn.getSafeCenterX(), drawerBtn.getSafeCenterY());
                } else {
                    MT5UiMapper.UiNode backBtn = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/actionbar_back"));
                    if (backBtn != null) {
                        bridge.performTap(backBtn.getSafeCenterX(), backBtn.getSafeCenterY());
                    } else {
                        bridge.performTap(40, 130);
                    }
                }
            }
        } else {
            bridge.performTap(40, 130);
        }

        try { Thread.sleep(1000); } catch (InterruptedException ignored) {}

        // Look for Manage Accounts in the opened drawer
        dump = bridge.dumpUiHierarchy();
        if (dump != null && !dump.isEmpty()) {
            MT5UiMapper.UiNode root = MT5UiMapper.parseHierarchy(dump);
            if (root != null) {
                MT5UiMapper.UiNode manageAccNode = MT5UiMapper.findFirst(root, MT5Selectors.getManageAccountsSelectors());
                if (manageAccNode != null) {
                    bridge.performTap(manageAccNode.getSafeCenterX(), manageAccNode.getSafeCenterY());
                    try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                } else {
                    bridge.performTap(256, 186);
                    try { Thread.sleep(1200); } catch (InterruptedException ignored) {}
                }
            }
        } else {
            bridge.performTap(256, 186);
            try { Thread.sleep(1200); } catch (InterruptedException ignored) {}
        }

        for (int i = 0; i < 5; i++) {
            if (verifyAccountsScreen()) {
                return true;
            }
            try { Thread.sleep(600); } catch (InterruptedException ignored) {}
        }
        return false;
    }

    public boolean verifyAccountsScreen() {
        String dump = bridge.dumpUiHierarchy();
        if (dump == null || dump.isEmpty()) return false;
        MT5UiMapper.UiNode root = MT5UiMapper.parseHierarchy(dump);
        if (root == null) return false;
        if (MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_CURRENT_ACCOUNT_CARD)) != null) return true;
        if (MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_ACCOUNTS_RECYCLER)) != null) return true;
        MT5UiMapper.UiNode titleNode = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/left_title"));
        if (titleNode != null && "Accounts".equalsIgnoreCase(titleNode.text.trim())) return true;
        return false;
    }

    /**
     * Navigates to the Trade screen.
     */
    public boolean navigateToTradeScreen() {
        if (verifyTradeScreen()) {
            return true;
        }

        // Try tapping the bottom bar "Trade" tab if visible
        String dump = bridge.dumpUiHierarchy();
        if (dump != null) {
            MT5UiMapper.UiNode root = MT5UiMapper.parseHierarchy(dump);
            if (root != null) {
                MT5UiMapper.UiNode tradeTab = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/bottom_bar_trade"));
                if (tradeTab != null) {
                    bridge.performTap(tradeTab.getSafeCenterX(), tradeTab.getSafeCenterY());
                    try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                    if (verifyTradeScreen()) return true;
                }

                // If on Accounts screen, press back to return to main tabs
                MT5UiMapper.UiNode backBtn = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/actionbar_back"));
                if (backBtn != null && verifyAccountsScreen()) {
                    bridge.performTap(backBtn.getSafeCenterX(), backBtn.getSafeCenterY());
                    try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                }
            }
        }

        // Open Drawer to click Trade
        dump = bridge.dumpUiHierarchy();
        if (dump != null) {
            MT5UiMapper.UiNode root = MT5UiMapper.parseHierarchy(dump);
            if (root != null) {
                MT5UiMapper.UiNode navTrade = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/nav_trade"));
                if (navTrade != null) {
                    bridge.performTap(navTrade.getSafeCenterX(), navTrade.getSafeCenterY());
                    try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                    return verifyTradeScreen();
                }

                MT5UiMapper.UiNode backBtn = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/actionbar_back"));
                if (backBtn != null) {
                    bridge.performTap(backBtn.getSafeCenterX(), backBtn.getSafeCenterY());
                } else {
                    bridge.performSwipe(10, 500, 450, 500, 300);
                }
                try { Thread.sleep(1000); } catch (InterruptedException ignored) {}

                dump = bridge.dumpUiHierarchy();
                if (dump != null) {
                    root = MT5UiMapper.parseHierarchy(dump);
                    if (root != null) {
                        navTrade = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/nav_trade"));
                        if (navTrade != null) {
                            bridge.performTap(navTrade.getSafeCenterX(), navTrade.getSafeCenterY());
                            try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                        }
                    }
                }
            }
        }

        return verifyTradeScreen();
    }

    public boolean verifyTradeScreen() {
        String dump = bridge.dumpUiHierarchy();
        if (dump == null || dump.isEmpty()) return false;
        MT5UiMapper.UiNode root = MT5UiMapper.parseHierarchy(dump);
        if (root == null) return false;
        MT5UiMapper.UiNode titleNode = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/left_title"));
        if (titleNode != null && "Trade".equalsIgnoreCase(titleNode.text.trim())) return true;
        if (MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/trades")) != null) return true;
        return false;
    }

    /**
     * Discovers all saved accounts dynamically from MT5 Accounts screen without hardcoding.
     */
    public List<ConfiguredAccount> discoverAllSavedAccounts() {
        List<ConfiguredAccount> accounts = new ArrayList<>();
        if (!verifyAccountsScreen()) {
            if (!navigateToAccountsScreen()) {
                return accounts;
            }
        }

        String dump = bridge.dumpUiHierarchy();
        if (dump == null || dump.isEmpty()) return accounts;

        MT5UiMapper.UiNode root = MT5UiMapper.parseHierarchy(dump);
        if (root == null) return accounts;

        // 1. Discover Active Account
        MT5UiMapper.UiNode activeCard = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_CURRENT_ACCOUNT_CARD));
        if (activeCard != null) {
            ConfiguredAccount acc = parseAccountCard(activeCard, true);
            if (acc != null) {
                accounts.add(acc);
            }
        }

        // 2. Discover Inactive Saved Accounts from rv_accounts
        MT5UiMapper.UiNode recycler = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_ACCOUNTS_RECYCLER));
        if (recycler != null) {
            for (MT5UiMapper.UiNode child : recycler.children) {
                // Ignore the active card if contained inside recycler
                if (MT5Selectors.ID_CURRENT_ACCOUNT_CARD.equals(child.resourceId)) continue;

                MT5UiMapper.UiNode titleNode = MT5UiMapper.findFirst(child, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/account_title"));
                if (titleNode != null) {
                    ConfiguredAccount acc = parseAccountCard(child, false);
                    if (acc != null) {
                        accounts.add(acc);
                    }
                }
            }
        }

        return accounts;
    }

    private ConfiguredAccount parseAccountCard(MT5UiMapper.UiNode card, boolean isActive) {
        String loginNum = "";
        String serverName = "";
        String displayName = "";
        String accountType = "Demo";

        if (isActive) {
            MT5UiMapper.UiNode nameNode = MT5UiMapper.findFirst(card, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_CURRENT_USER_NAME));
            if (nameNode != null) displayName = nameNode.text.trim();

            MT5UiMapper.UiNode serverNode = MT5UiMapper.findFirst(card, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_CURRENT_SERVER));
            if (serverNode != null) {
                String text = serverNode.text.trim();
                int emDash = text.indexOf('—');
                if (emDash >= 0) {
                    loginNum = text.substring(0, emDash).trim();
                    serverName = text.substring(emDash + 1).trim();
                } else {
                    int hyphen = text.indexOf('-');
                    if (hyphen >= 0) {
                        loginNum = text.substring(0, hyphen).trim();
                        serverName = text.substring(hyphen + 1).trim();
                    } else {
                        loginNum = text.trim();
                    }
                }
            }
        } else {
            MT5UiMapper.UiNode nameNode = MT5UiMapper.findFirst(card, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/account_name"));
            if (nameNode != null) displayName = nameNode.text.trim();

            MT5UiMapper.UiNode titleNode = MT5UiMapper.findFirst(card, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/account_title"));
            if (titleNode != null) {
                String text = titleNode.text.trim();
                int emDash = text.indexOf('—');
                if (emDash >= 0) {
                    loginNum = text.substring(0, emDash).trim();
                    serverName = text.substring(emDash + 1).trim();
                } else {
                    int hyphen = text.indexOf('-');
                    if (hyphen >= 0) {
                        loginNum = text.substring(0, hyphen).trim();
                        serverName = text.substring(hyphen + 1).trim();
                    } else {
                        loginNum = text.trim();
                    }
                }
            }
        }

        if (loginNum.isEmpty()) return null;

        // Extract Demo / Real tag if exposed
        MT5UiMapper.UiNode tagNode = MT5UiMapper.findFirst(card, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/account_tags"));
        if (tagNode != null) {
            for (MT5UiMapper.UiNode c : tagNode.children) {
                if (!c.text.trim().isEmpty()) {
                    accountType = c.text.trim();
                    break;
                }
            }
        }

        ConfiguredAccount acc = new ConfiguredAccount(loginNum, serverName, displayName, "", accountType, isActive);
        return acc;
    }

    /**
     * Discovers active account details currently logged into MT5.
     */
    public MT5BalanceReader.AccountExtractionResult discoverActiveAccount() {
        if (!verifyAccountsScreen()) {
            if (!navigateToAccountsScreen()) {
                return MT5BalanceReader.AccountExtractionResult.failure(
                        ErrorCode.MT5_UI_UNKNOWN,
                        "Unable to navigate to MT5 Accounts screen"
                );
            }
        }

        String dump = bridge.dumpUiHierarchy();
        return MT5BalanceReader.extractFromHierarchy(dump, null);
    }

    /**
     * Reads active balance from Accounts screen.
     */
    public MT5BalanceReader.AccountExtractionResult readActiveBalance(ConfiguredAccount expectedAccount) {
        if (!verifyAccountsScreen()) {
            if (!navigateToAccountsScreen()) {
                return MT5BalanceReader.AccountExtractionResult.failure(
                        ErrorCode.MT5_UI_UNKNOWN,
                        "Unable to navigate to MT5 Accounts screen"
                );
            }
        }

        // Layout settlement check (~750ms interval)
        String dumpA = bridge.dumpUiHierarchy();
        try { Thread.sleep(750); } catch (InterruptedException ignored) {}
        String dumpB = bridge.dumpUiHierarchy();

        MT5UiMapper.UiNode treeA = MT5UiMapper.parseHierarchy(dumpA);
        MT5UiMapper.UiNode treeB = MT5UiMapper.parseHierarchy(dumpB);

        if (treeA != null && treeB != null) {
            boolean stable = MT5UiMapper.isLayoutStable(treeA, treeB, MT5Selectors.ID_CURRENT_BALANCE);
            if (!stable) {
                try { Thread.sleep(800); } catch (InterruptedException ignored) {}
                dumpB = bridge.dumpUiHierarchy();
            }
        }

        return MT5BalanceReader.extractFromHierarchy(dumpB != null && !dumpB.isEmpty() ? dumpB : dumpA, expectedAccount);
    }

    /**
     * Reads and extracts Trade-view metrics (Balance, Equity, Free Margin, Positions)
     * with double-snapshot settlement (~750ms).
     */
    public MT5TradeReader.TradeExtractionResult readTradeMetrics(ConfiguredAccount account, String syncId,
                                                                 String deviceId, String timestampIso) {
        if (!verifyTradeScreen()) {
            if (!navigateToTradeScreen()) {
                return MT5TradeReader.TradeExtractionResult.failure(
                        ErrorCode.MT5_UI_UNKNOWN,
                        "Unable to navigate to MT5 Trade screen"
                );
            }
        }

        long startTime = System.currentTimeMillis();
        long timeoutMs = 15000; // 15 seconds bounded settlement timeout
        String dumpA = bridge.dumpUiHierarchy();

        while (System.currentTimeMillis() - startTime < timeoutMs) {
            try { Thread.sleep(650); } catch (InterruptedException ignored) {}
            String dumpB = bridge.dumpUiHierarchy();

            if (MT5TradeReader.isTradeStructureStable(dumpA, dumpB)) {
                String accountId = account != null ? account.loginNumber : "";
                String server = account != null ? account.server : "";
                String accountName = account != null ? account.displayName : "";

                return MT5TradeReader.extractTradeMetrics(
                        dumpB, syncId, deviceId, timestampIso,
                        accountId, server, accountName, "USD"
                );
            }

            dumpA = dumpB;
        }

        return MT5TradeReader.TradeExtractionResult.failure(
                ErrorCode.UI_STATE_TIMEOUT,
                "Trade view hierarchy failed to settle within 15 seconds timeout."
        );
    }
}
