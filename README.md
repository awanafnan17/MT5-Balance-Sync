# MT5 Balance Sync

### Read-only Android telemetry without OCR or an AccessibilityService

[![Java](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white)](production_app/src)
[![Android](https://img.shields.io/badge/Android-8%2B-3DDC84?logo=android&logoColor=white)](production_app/AndroidManifest.xml)
[![Tests](https://img.shields.io/badge/tests-XML_fixture_suite-2563EB)](tests/UnitTests.java)
[![Status](https://img.shields.io/badge/status-source_release-F59E0B)](#project-status)

MT5 Balance Sync is an Android engineering project that reads balance, equity, margin and open-position telemetry from the official MetaTrader 5 interface, validates the result, restores the preferred account and writes structured rows to Google Sheets.

The interesting constraint was doing this **without OCR and without an Android AccessibilityService**. The application reads the native Android UI hierarchy through an explicitly approved Shizuku bridge, maps semantic resource IDs, verifies two settled snapshots and rejects incomplete or mismatched data before it is exported.

> This public repository is a sanitized, source-only portfolio release. It is for authorized devices and accounts only. It does not place trades, automate login, bypass a lock screen or provide bot-detection evasion. Use it only where the application owner and service terms permit automation.

## The problem I solved

A screenshot-based pipeline would have been fragile across screen density, themes, number formats and device models. It would also add OCR latency and recognition errors. I designed a deterministic alternative:

1. discover the device, MT5 package and Shizuku capability;
2. foreground MT5 and acquire its native UI hierarchy;
3. locate controls by resource ID and semantic structure before using bounds as a fallback;
4. capture two snapshots after a bounded settlement delay;
5. reject account mismatches, missing metrics and unstable position structures;
6. restore the preferred account even when another account was inspected;
7. persist the full transaction locally before a network write;
8. append idempotent account and position rows to Google Sheets.

This turns a visually driven mobile workflow into a testable state machine with explicit failure modes.

## What is technically notable

| Area | Implementation |
|---|---|
| Extraction | Native `uiautomator` XML hierarchy, not screenshots or OCR |
| Privileged bridge | Shizuku Binder with explicit runtime permission and shell UID checks |
| Navigation | Ranked selectors: resource IDs, relationships, text, content descriptions and calculated bounds |
| Validation | Double-snapshot settlement, account identity checks and strict numeric parsing |
| Multi-account flow | Discovery, controlled switching and primary-account restoration |
| Reliability | Single-threaded finite-state machine, timeouts, retry/backoff and atomic local queueing |
| Telemetry | Account metrics, trade metrics and a canonical 11-column open-position matrix |
| Export | Google Sheets REST API with OAuth, tab creation and duplicate-sync defense |
| Diagnostics | Sanitized support reports and explicit error codes |

## Architecture

```mermaid
flowchart LR
    U[User taps Sync Now] --> P[Environment and permission checks]
    P --> M[Foreground MT5]
    M --> H[Read native UI hierarchy]
    H --> V[Validate two settled snapshots]
    V --> A[Account and position models]
    A --> L[Atomic local persistence]
    L --> G[Google Sheets export]
    G --> R[Restore preferred account]
    V -->|invalid or unstable| E[Typed failure and safe stop]
```

The extraction path uses text already exposed by Android's view hierarchy. It never performs pixel recognition. Position rows are accepted only when the symbol, lot size, entry price, current price and running P/L are all present and numeric.

## Repository map

```text
production_app/
  src/                  Android application source
  res/                  layouts, styles and FileProvider paths
  AndroidManifest.xml   minimal permissions and non-exported internal screens
docs/                   state machine, architecture and telemetry notes
tests/
  UnitTests.java        synthetic XML and model tests
  stubs/                small JVM-only Android/JSON/XML test doubles
scripts/
  run_public_tests.sh   reproducible source-release checks
```

Compiled APKs, signing keys, third-party binary archives, device dumps, screenshots, logs, real account data, OAuth material and production spreadsheet identifiers are not included.

## Run the public test suite

Requirements: OpenJDK 17 and Python 3.10 or newer.

```bash
./scripts/run_public_tests.sh
```

The JVM suite uses synthetic MT5 hierarchies and covers localized number parsing, selector ranking, identity mismatch detection, unstable snapshots, missing position fields, repeated symbols, zero-position sentinel rows and idempotency keys. The Python suites cover onboarding coordination, deployment-state validation and support-file path safety.

## Building the Android application

This repository intentionally omits APKs, Shizuku binary libraries and signing material. To create an internal build:

1. install Android SDK 34 or newer and OpenJDK 17;
2. obtain the Shizuku API/provider artifacts from the official Shizuku project and review their license;
3. place the required build-time dependencies in a local, ignored location or migrate the source into your organization's Gradle build;
4. configure your own Google OAuth Android client and destination spreadsheet at runtime;
5. sign the APK with your own keystore outside the repository;
6. validate the app first with synthetic/demo accounts on a device you own.

Do not reuse an organization's signing certificate, OAuth setup, spreadsheet ID or device profile from another deployment.

## Project status

The core source and synthetic fixture suites are published for portfolio review. The public release does not include a ready-to-install APK, production configuration or a claim of compatibility with future MT5 UI versions. Resource IDs and view structures can change, so a new MT5 release requires regression testing before use.

## Responsible use

This is a read-only telemetry and systems-engineering project, not a trading bot. It must not be used to hide automation, defeat anti-abuse controls or access data without permission. Read [SECURITY.md](SECURITY.md) before adapting the bridge or deploying the application.

