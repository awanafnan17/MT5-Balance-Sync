package com.sync.mt5balancesync.mt5;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ranked semantic selector engine definitions for MT5 UI navigation and extraction.
 * Priority:
 * 1. Stable resource-id
 * 2. Resource-id + parent/sibling relationship
 * 3. Exact visible text
 * 4. Normalized semantic text
 * 5. Content-description
 * 6. Class + verified container structure
 * 7. Dynamically calculated bounded coordinates
 */
public class MT5Selectors {

    public enum Priority {
        RESOURCE_ID(1),
        RESOURCE_ID_RELATIONSHIP(2),
        EXACT_TEXT(3),
        NORMALIZED_TEXT(4),
        CONTENT_DESCRIPTION(5),
        CLASS_AND_CONTAINER(6),
        CALCULATED_BOUNDS(7);

        public final int rank;
        Priority(int rank) {
            this.rank = rank;
        }
    }

    public static class Selector implements Comparable<Selector> {
        public final Priority priority;
        public final String resourceId;
        public final String text;
        public final String contentDesc;
        public final String className;
        public final String parentResourceId;

        public Selector(Priority priority, String resourceId, String text, String contentDesc, String className, String parentResourceId) {
            this.priority = priority;
            this.resourceId = resourceId != null ? resourceId : "";
            this.text = text != null ? text : "";
            this.contentDesc = contentDesc != null ? contentDesc : "";
            this.className = className != null ? className : "";
            this.parentResourceId = parentResourceId != null ? parentResourceId : "";
        }

        public static Selector byResourceId(String resId) {
            return new Selector(Priority.RESOURCE_ID, resId, null, null, null, null);
        }

        public static Selector byExactText(String text) {
            return new Selector(Priority.EXACT_TEXT, null, text, null, null, null);
        }

        public static Selector byNormalizedText(String text) {
            return new Selector(Priority.NORMALIZED_TEXT, null, text, null, null, null);
        }

        public static Selector byContentDescription(String desc) {
            return new Selector(Priority.CONTENT_DESCRIPTION, null, null, desc, null, null);
        }

        public static Selector byParentAndId(String parentResId, String resId) {
            return new Selector(Priority.RESOURCE_ID_RELATIONSHIP, resId, null, null, null, parentResId);
        }

        @Override
        public int compareTo(Selector o) {
            return Integer.compare(this.priority.rank, o.priority.rank);
        }
    }

    // Common Known MT5 Selectors
    public static final String ID_CURRENT_ACCOUNT_CARD = "net.metaquotes.metatrader5:id/account_current_card";
    public static final String ID_CURRENT_BALANCE = "net.metaquotes.metatrader5:id/balance";
    public static final String ID_CURRENT_USER_NAME = "net.metaquotes.metatrader5:id/user_name";
    public static final String ID_CURRENT_SERVER = "net.metaquotes.metatrader5:id/current_server";
    public static final String ID_ACCOUNTS_RECYCLER = "net.metaquotes.metatrader5:id/rv_accounts";
    public static final String ID_MANAGE_ACCOUNTS = "net.metaquotes.metatrader5:id/manage_accounts";
    public static final String ID_TOOLBAR = "net.metaquotes.metatrader5:id/toolbar";

    // Fallback ranked selectors for Drawer / Manage Accounts
    public static List<Selector> getManageAccountsSelectors() {
        List<Selector> list = new ArrayList<>();
        list.add(Selector.byResourceId(ID_MANAGE_ACCOUNTS));
        list.add(Selector.byExactText("Manage accounts"));
        list.add(Selector.byNormalizedText("manage accounts"));
        list.add(Selector.byContentDescription("Manage accounts"));
        Collections.sort(list);
        return list;
    }

    // Fallback ranked selectors for Navigation Drawer toggle
    public static List<Selector> getNavigationDrawerSelectors() {
        List<Selector> list = new ArrayList<>();
        list.add(Selector.byContentDescription("Open navigation drawer"));
        list.add(Selector.byContentDescription("Show navigation"));
        list.add(Selector.byResourceId("net.metaquotes.metatrader5:id/navigation_button"));
        Collections.sort(list);
        return list;
    }

    // Fallback ranked selectors for Accounts Screen Title
    public static List<Selector> getAccountsScreenVerificationSelectors() {
        List<Selector> list = new ArrayList<>();
        list.add(Selector.byResourceId(ID_CURRENT_ACCOUNT_CARD));
        list.add(Selector.byExactText("Accounts"));
        list.add(Selector.byNormalizedText("accounts"));
        Collections.sort(list);
        return list;
    }
}
