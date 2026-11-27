package com.sync.mt5balancesync.config;

/**
 * Organization-wide non-secret configuration constants.
 * Compiled directly into the standalone organization APK.
 *
 * STRICT INVARIANT:
 * Contains ZERO secrets, passwords, OAuth tokens, personal data,
 * device serials, or reference account numbers.
 */
public final class OrganizationConfig {

    public static final String ORGANIZATION_NAME = "User Configured";
    public static final String CENTRAL_SPREADSHEET_ID = "";
    public static final String PREFERRED_ACCOUNT_MODE = "discover";
    public static final boolean OPEN_POSITION_TELEMETRY = true;

    private OrganizationConfig() {
        // Prevent instantiation
    }
}
