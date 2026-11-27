# Security and responsible use

MT5 Balance Sync is a source-only research release for reading data from accounts that the device owner is already authorized to access.

## Boundaries

- It does not place, modify or close trades.
- It does not read passwords or automate a login form.
- It stops when Android reports that the device is securely locked.
- It does not contain OCR, screen-image recognition or an AccessibilityService.
- It must not be used to evade platform controls, impersonate another user, access another person's account or violate MetaTrader, broker, Google or device-management terms.

The Android UI hierarchy and Shizuku shell bridge are powerful interfaces. Run the application only on a device you own or administer, with accounts you are authorized to inspect. Review the commands in `ShizukuPrivilegedBridge` before building or installing the application.

## Data handling

Account identifiers, balances, positions, device identifiers and Google Sheet destinations are sensitive. The public repository contains synthetic fixtures only. Real diagnostics, screenshots, logs, APKs, signing material, OAuth tokens, deployment profiles and spreadsheet identifiers are intentionally excluded.

Do not commit:

- production account numbers, broker names or balances;
- OAuth access or refresh tokens;
- Google spreadsheet IDs used by a real organization;
- Android signing keys, keystores or signing-property files;
- device dumps, screenshots, UI hierarchies or support bundles from a real phone.

## Reporting a vulnerability

Open a private security advisory in the repository. Do not post credentials, account data or device dumps in a public issue.

