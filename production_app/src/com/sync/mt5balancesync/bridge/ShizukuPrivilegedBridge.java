package com.sync.mt5balancesync.bridge;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.ParcelFileDescriptor;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;

import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;

/**
 * Production implementation of PrivilegedBridge utilizing Shizuku.
 * Provides resilient execution, listener hooks for binder recovery, and automated input dispatch.
 */
public class ShizukuPrivilegedBridge implements PrivilegedBridge {

    private final Context context;
    private static volatile ShizukuPrivilegedBridge sInstance;

    public static synchronized ShizukuPrivilegedBridge getInstance(Context context) {
        if (sInstance == null) {
            sInstance = new ShizukuPrivilegedBridge(context.getApplicationContext());
        }
        return sInstance;
    }

    private ShizukuPrivilegedBridge(Context context) {
        this.context = context;
    }

    @Override
    public boolean isInstalled() {
        try {
            context.getPackageManager().getPackageInfo("moe.shizuku.privileged.api", 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    @Override
    public boolean isAvailable() {
        return Shizuku.pingBinder();
    }

    @Override
    public boolean isRunning() {
        try {
            return Shizuku.pingBinder() && Shizuku.getBinder() != null;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public boolean hasPermission() {
        try {
            if (!isRunning()) return false;
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public void requestPermission(Activity activity, int requestCode) {
        try {
            if (isRunning()) {
                Shizuku.requestPermission(requestCode);
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public int getUid() {
        try {
            if (isRunning()) {
                return Shizuku.getUid();
            }
        } catch (Throwable ignored) {}
        return -1;
    }

    @Override
    public CommandResult executeSafeCommand(String command) {
        try {
            IShizukuService service = IShizukuService.Stub.asInterface(Shizuku.getBinder());
            if (service == null) {
                return new CommandResult(-1, "", "Shizuku service binder is null");
            }
            String[] cmd = new String[]{"sh", "-c", command};
            IRemoteProcess proc = service.newProcess(cmd, null, null);
            
            StringBuilder stdout = new StringBuilder();
            ParcelFileDescriptor outPfd = proc.getInputStream();
            if (outPfd != null) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(outPfd.getFileDescriptor())))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        stdout.append(line).append("\n");
                    }
                }
            }

            StringBuilder stderr = new StringBuilder();
            ParcelFileDescriptor errPfd = proc.getErrorStream();
            if (errPfd != null) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(errPfd.getFileDescriptor())))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        stderr.append(line).append("\n");
                    }
                }
            }

            int exitCode = proc.waitFor();
            return new CommandResult(exitCode, stdout.toString(), stderr.toString());
        } catch (Throwable t) {
            return new CommandResult(-1, "", "Exception executing command: " + t.getMessage());
        }
    }

    @Override
    public boolean launchPackage(String packageName) {
        CommandResult res = executeSafeCommand("am start -n " + packageName + "/.ui.MainActivity -a android.intent.action.MAIN -c android.intent.category.LAUNCHER 2>/dev/null || monkey -p " + packageName + " -c android.intent.category.LAUNCHER 1");
        return res.isSuccess();
    }

    @Override
    public boolean performTap(int x, int y) {
        CommandResult res = executeSafeCommand("input tap " + x + " " + y);
        return res.isSuccess();
    }

    @Override
    public boolean performSwipe(int x1, int y1, int x2, int y2, int durationMs) {
        CommandResult res = executeSafeCommand("input swipe " + x1 + " " + y1 + " " + x2 + " " + y2 + " " + durationMs);
        return res.isSuccess();
    }

    @Override
    public boolean performKeyevent(int keyCode) {
        CommandResult res = executeSafeCommand("input keyevent " + keyCode);
        return res.isSuccess();
    }

    @Override
    public String dumpUiHierarchy() {
        String targetPath = "/data/local/tmp/dump_window.xml";
        for (int i = 0; i < 2; i++) {
            CommandResult dumpRes = executeSafeCommand("uiautomator dump --compressed " + targetPath + " >/dev/null 2>&1 && cat " + targetPath);
            if (dumpRes.isSuccess() && dumpRes.stdout.contains("<hierarchy")) {
                return dumpRes.stdout;
            }
            try { Thread.sleep(400); } catch (InterruptedException ignored) {}
        }
        return "";
    }

    @Override
    public PowerState getScreenState() {
        CommandResult res = executeSafeCommand("dumpsys power | grep -i mWakefulness");
        if (res.isSuccess()) {
            String out = res.stdout.toLowerCase();
            if (out.contains("awake")) return PowerState.AWAKE;
            if (out.contains("asleep")) return PowerState.ASLEEP;
            if (out.contains("dozing")) return PowerState.DOZING;
        }
        return PowerState.UNKNOWN;
    }

    @Override
    public boolean wakeScreen() {
        CommandResult res = executeSafeCommand("input keyevent KEYCODE_WAKEUP");
        return res.isSuccess();
    }
}
