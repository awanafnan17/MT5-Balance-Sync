package com.sync.mt5balancesync.mt5;

import com.sync.mt5balancesync.bridge.PrivilegedBridge;
import com.sync.mt5balancesync.core.ErrorCode;

/**
 * DefaultAccountSwitcher implements generalized, non-blind switching between MT5 accounts
 * based on the stable account key: account/login number + server.
 *
 * Enforces:
 * - Pre-switch active verification
 * - Dynamic card location in rv_accounts
 * - Login confirmation handling (SIGN IN tap if required)
 * - Maximum readiness settlement timeout (~30s)
 * - Identity and server postcondition verification
 */
public class DefaultAccountSwitcher implements AccountSwitcher {

    private final PrivilegedBridge bridge;
    private final MT5Controller mt5Controller;
    private final AccountRepository accountRepo;

    public DefaultAccountSwitcher(PrivilegedBridge bridge, MT5Controller mt5Controller, AccountRepository accountRepo) {
        this.bridge = bridge;
        this.mt5Controller = mt5Controller;
        this.accountRepo = accountRepo;
    }

    @Override
    public SwitchResult switchAccount(ConfiguredAccount targetAccount) {
        long startMs = System.currentTimeMillis();
        if (targetAccount == null || targetAccount.loginNumber == null || targetAccount.loginNumber.isEmpty()) {
            return SwitchResult.failure(ErrorCode.CONFIGURED_ACCOUNT_NOT_FOUND, "Target account is null or missing login number", 0);
        }

        if (bridge == null) {
            return SwitchResult.failure(ErrorCode.SHIZUKU_PERMISSION_DENIED, "PrivilegedBridge is null", 0);
        }

        // 1. Ensure MT5 is foregrounded
        mt5Controller.ensureForeground();

        // 2. Navigate to Accounts Screen
        if (!mt5Controller.navigateToAccountsScreen()) {
            return SwitchResult.failure(ErrorCode.MT5_UI_UNKNOWN, "Failed to navigate to MT5 Accounts screen", System.currentTimeMillis() - startMs);
        }

        // 3. Inspect fresh hierarchy to check if already active
        String dump = bridge.dumpUiHierarchy();
        if (dump == null || dump.isEmpty()) {
            return SwitchResult.failure(ErrorCode.MT5_UI_UNKNOWN, "Failed to capture UI hierarchy", System.currentTimeMillis() - startMs);
        }

        MT5UiMapper.UiNode root = MT5UiMapper.parseHierarchy(dump);
        if (root == null) {
            return SwitchResult.failure(ErrorCode.MT5_UI_UNKNOWN, "Failed to parse UI hierarchy", System.currentTimeMillis() - startMs);
        }

        if (isAccountActive(root, targetAccount)) {
            return SwitchResult.success(System.currentTimeMillis() - startMs);
        }

        // 4. Locate inactive target account card in rv_accounts
        MT5UiMapper.UiNode targetCard = findAccountCard(root, targetAccount);
        if (targetCard == null) {
            return SwitchResult.failure(ErrorCode.CONFIGURED_ACCOUNT_NOT_FOUND,
                    "Target account (" + targetAccount.loginNumber + " - " + targetAccount.server + ") not found in saved accounts list",
                    System.currentTimeMillis() - startMs);
        }

        // 5. Tap the target account card
        bridge.performTap(targetCard.getSafeCenterX(), targetCard.getSafeCenterY());

        // 6. Settle and immediately dismiss SIGN IN confirmation screen if prompted
        try { Thread.sleep(1200); } catch (InterruptedException ignored) {}
        bridge.performTap(360, 1450);
        try { Thread.sleep(1200); } catch (InterruptedException ignored) {}

        // 7. Poll up to 30 seconds for target account to become active and settled on Accounts screen
        long deadline = System.currentTimeMillis() + 30000;
        while (System.currentTimeMillis() < deadline) {
            try { Thread.sleep(1200); } catch (InterruptedException ignored) {}

            dump = bridge.dumpUiHierarchy();
            if (dump == null || dump.isEmpty()) {
                // If dump is empty due to non-idle state / login screen cursor, tap SIGN IN again to dismiss
                bridge.performTap(360, 1450);
                continue;
            }

            root = MT5UiMapper.parseHierarchy(dump);
            if (root == null) continue;

            // Check if still on Login screen
            MT5UiMapper.UiNode signInBtn = findSignInButton(root);
            if (signInBtn != null || dump.contains("Login to an account")) {
                bridge.performTap(360, 1450);
                try { Thread.sleep(1500); } catch (InterruptedException ignored) {}
                continue;
            }

            // Ensure we are on the Accounts screen if MT5 navigated away (e.g. into Quotes or Trade)
            if (!mt5Controller.verifyAccountsScreen()) {
                mt5Controller.navigateToAccountsScreen();
                try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                continue;
            }

            // Re-dump after navigating to Accounts screen
            dump = bridge.dumpUiHierarchy();
            if (dump == null || dump.isEmpty()) continue;
            root = MT5UiMapper.parseHierarchy(dump);
            if (root == null) continue;

            // Check active card
            if (isAccountActive(root, targetAccount)) {
                // Ensure balance is populated
                MT5UiMapper.UiNode balNode = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_CURRENT_BALANCE));
                if (balNode != null && !balNode.text.trim().isEmpty() && !balNode.text.toLowerCase().contains("connecting")) {
                    return SwitchResult.success(System.currentTimeMillis() - startMs);
                }
            }
        }

        return SwitchResult.failure(ErrorCode.ACCOUNT_SWITCH_FAILED,
                "Timed out waiting for account switch to " + targetAccount.loginNumber + " (" + targetAccount.server + ")",
                System.currentTimeMillis() - startMs);
    }

    @Override
    public SwitchResult restorePreferredAccount() {
        if (accountRepo == null) {
            return SwitchResult.failure(ErrorCode.CONFIGURED_ACCOUNT_NOT_FOUND, "Account repository is null", 0);
        }
        ConfiguredAccount primary = accountRepo.getPrimaryAccount();
        if (primary == null) {
            return SwitchResult.failure(ErrorCode.CONFIGURED_ACCOUNT_NOT_FOUND, "No primary account configured to restore", 0);
        }
        return switchAccount(primary);
    }

    private boolean isAccountActive(MT5UiMapper.UiNode root, ConfiguredAccount target) {
        if (root == null || target == null) return false;
        MT5UiMapper.UiNode serverNode = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_CURRENT_SERVER));
        if (serverNode != null && serverNode.text != null) {
            String text = serverNode.text.trim();
            boolean matchesLogin = text.contains(target.loginNumber);
            boolean matchesServer = target.server.isEmpty() || text.toLowerCase().contains(target.server.toLowerCase());
            if (matchesLogin && matchesServer) {
                return true;
            }
        }
        MT5UiMapper.UiNode activeCard = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_CURRENT_ACCOUNT_CARD));
        if (activeCard != null) {
            MT5UiMapper.UiNode cardServer = MT5UiMapper.findFirst(activeCard, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_CURRENT_SERVER));
            if (cardServer != null && cardServer.text != null) {
                String text = cardServer.text.trim();
                boolean matchesLogin = text.contains(target.loginNumber);
                boolean matchesServer = target.server.isEmpty() || text.toLowerCase().contains(target.server.toLowerCase());
                if (matchesLogin && matchesServer) {
                    return true;
                }
            }
        }
        return false;
    }

    private MT5UiMapper.UiNode findAccountCard(MT5UiMapper.UiNode root, ConfiguredAccount target) {
        if (root == null || target == null) return null;

        MT5UiMapper.UiNode recycler = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId(MT5Selectors.ID_ACCOUNTS_RECYCLER));
        if (recycler != null) {
            for (MT5UiMapper.UiNode child : recycler.children) {
                if (MT5Selectors.ID_CURRENT_ACCOUNT_CARD.equals(child.resourceId)) continue;
                MT5UiMapper.UiNode titleNode = MT5UiMapper.findFirst(child, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/account_title"));
                if (titleNode != null && titleNode.text != null) {
                    String text = titleNode.text.trim();
                    boolean matchesLogin = text.contains(target.loginNumber);
                    boolean matchesServer = target.server.isEmpty() || text.toLowerCase().contains(target.server.toLowerCase());
                    if (matchesLogin && matchesServer) {
                        return child;
                    }
                }
            }
        }

        return null;
    }

    private MT5UiMapper.UiNode findSignInButton(MT5UiMapper.UiNode root) {
        if (root == null) return null;
        MT5UiMapper.UiNode btn = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byExactText("SIGN IN"));
        if (btn != null) return btn;
        btn = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byExactText("Sign in"));
        if (btn != null) return btn;
        btn = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byNormalizedText("sign in"));
        if (btn != null) return btn;
        btn = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/btn_login"));
        if (btn != null) return btn;
        btn = MT5UiMapper.findFirst(root, MT5Selectors.Selector.byResourceId("net.metaquotes.metatrader5:id/sign_in"));
        return btn;
    }
}
