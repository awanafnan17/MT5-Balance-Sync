package com.sync.mt5balancesync.bridge;

import android.app.Activity;

/**
 * PrivilegedBridge abstracts all high-privilege framework interactions (Shizuku, ADB shell, or future root).
 * Core transaction logic, state machines, and UI mappers interact strictly with this interface.
 */
public interface PrivilegedBridge {

    boolean isInstalled();

    boolean isAvailable();

    boolean isRunning();

    boolean hasPermission();

    void requestPermission(Activity activity, int requestCode);

    int getUid();

    CommandResult executeSafeCommand(String command);

    boolean launchPackage(String packageName);

    boolean performTap(int x, int y);

    boolean performSwipe(int x1, int y1, int x2, int y2, int durationMs);

    boolean performKeyevent(int keyCode);

    String dumpUiHierarchy();

    PowerState getScreenState();

    boolean wakeScreen();

    // Result container
    class CommandResult {
        public final int exitCode;
        public final String stdout;
        public final String stderr;

        public CommandResult(int exitCode, String stdout, String stderr) {
            this.exitCode = exitCode;
            this.stdout = stdout != null ? stdout : "";
            this.stderr = stderr != null ? stderr : "";
        }

        public boolean isSuccess() {
            return exitCode == 0;
        }

        @Override
        public String toString() {
            return "CommandResult{exit=" + exitCode + ", out='" + stdout.trim() + "', err='" + stderr.trim() + "'}";
        }
    }

    enum PowerState {
        AWAKE,
        ASLEEP,
        DOZING,
        UNKNOWN
    }
}
