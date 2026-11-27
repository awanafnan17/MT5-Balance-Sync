#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TEST_BIN="${ROOT_DIR}/.test-bin"

if [[ -x /opt/homebrew/opt/openjdk@17/bin/javac ]]; then
  export JAVA_HOME="/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"
  export PATH="/opt/homebrew/opt/openjdk@17/bin:${PATH}"
fi

rm -rf "${TEST_BIN}"
mkdir -p "${TEST_BIN}"
trap 'rm -rf "${TEST_BIN}"' EXIT

find "${ROOT_DIR}/tests/stubs" -name '*.java' -print0 \
  | xargs -0 javac -source 8 -target 8 -d "${TEST_BIN}"

SOURCES=(
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/BuildConfig.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/core/ErrorCode.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/core/State.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/core/OpenTradeMetric.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/core/OpenPositionTelemetryRow.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/core/AccountSnapshot.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/core/SyncPayload.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/device/DeviceProfile.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/google/PendingSync.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/mt5/ConfiguredAccount.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/mt5/MT5BalanceReader.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/mt5/MT5Selectors.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/mt5/MT5TradeReader.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/mt5/MT5UiMapper.java"
  "${ROOT_DIR}/production_app/src/com/sync/mt5balancesync/network/BackoffPolicy.java"
  "${ROOT_DIR}/tests/UnitTests.java"
)

javac -source 8 -target 8 -cp "${TEST_BIN}" -d "${TEST_BIN}" "${SOURCES[@]}"
java -cp "${TEST_BIN}" tests.UnitTests

cd "${ROOT_DIR}"
python3 -m unittest \
  tests/test_self_onboarding_coordinator.py \
  tests/test_deployment_state_machine.py \
  tests/test_support_file_provider.py

