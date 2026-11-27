# Shizuku Multi-Device Onboarding & Compatibility Matrix

**Architecture Target**: Universal Android (API 26–36)  
**Privilege Level**: Shell UID 2000 (`u:r:shell:s0`)  
**Core Rule**: Detect OEM behavior dynamically before applying hardware-specific tweaks.

---

## 1. Universal Setup Flow (Applicable to All Android Devices)

Regardless of manufacturer or Android version, all devices follow this exact sequence:

```text
Install Shizuku App (v13.5.0+)
          ↓
Enable Developer Options (Tap Build Number 7 times)
          ↓
Enable USB Debugging (and Wireless Debugging if Wi-Fi available)
          ↓
Start Shizuku Server via USB ADB:
adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh
(or via official starter script: /data/local/tmp/shizuku_starter)
          ↓
Open MT5 Balance Sync App
          ↓
Grant Shizuku Permission in Dialog ("Allow all the time")
          ↓
Verify Shell UID == 2000
```

---

## 2. Device-Specific Compatibility Advisories

Different Android OEMs manage background processes, USB gadget resets, and ADB authorizations differently. `DeviceCompatibilityAdvisor.java` detects the device manufacturer and model dynamically and presents only the legitimate advisories needed for that specific device.

| Manufacturer | Detected Brand / Model | Known OEM Quirk | Specific Advisory / Resolution |
|:---|:---|:---|:---|
| **Transsion (TECNO / Infinix / itel)** | `TECNO`, `Infinix`, `itel` (HiOS / XOS) | **MTP Gadget Reset**: Disconnecting USB in MTP/Transfer mode resets ADB daemon, terminating Shizuku in non-root cgroups.<br>**Power Marathon**: Aggressive background process freezer. | 1. Set USB default configuration to **"No data transfer" / Charging only**.<br>2. Add Shizuku to **Power Marathon Whitelist**.<br>3. Disable ADB authorization timeout: `settings put global adb_allowed_connection_time 0`. |
| **Xiaomi / Redmi / POCO** | `Xiaomi`, `Redmi`, `POCO` (MIUI / HyperOS) | **Security Permission Requirement**: Disallows simulated input via ADB unless "USB Debugging (Security Settings)" is enabled with an active SIM card. | 1. Enable **USB Debugging (Security settings)** in Developer Options.<br>2. Set Battery Saver to **No Restrictions** for Shizuku and MT5 Balance Sync.<br>3. Enable **Autostart** for Shizuku. |
| **Samsung** | `Samsung` (One UI) | **Sleeping Apps Policy**: Automatically places apps unused for 3 days into Deep Sleep.<br>**Auto Blocker** (One UI 6+): Blocks ADB commands by default. | 1. In Settings > Battery > Background usage limits: Add Shizuku to **Never sleeping apps**.<br>2. If One UI 6+, turn off **Auto Blocker** (Settings > Security & Privacy > Auto Blocker) to permit ADB communication. |
| **Oppo / Realme / OnePlus** | `OPPO`, `Realme`, `OnePlus` (ColorOS / OxygenOS) | **10-Minute USB Debugging Auto-Off**: Automatically turns off USB debugging if not actively connected within 10 minutes. | 1. Disable **"Disable permission monitoring"** if touch events fail.<br>2. Turn off **"Automatically turn off USB debugging if no connection is made for 10 minutes"** in Developer Options. |
| **Google Pixel / Motorola / Stock AOSP** | `Google`, `Motorola`, `AOSP` | Standard AOSP compliance. Zero aggressive OEM process killers. | **Universal steps suffice**. No additional OEM battery adjustments required. Standard Doze handling (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`) applies. |

---

## 3. Dynamic Advisory Invariants

1. **Detect First, Never Blindly Apply**:
   - `DeviceCompatibilityAdvisor` checks `Build.MANUFACTURER` and `Build.BRAND`.
   - It only recommends OEM-specific tweaks if the detected device matches that specific manufacturer family.
2. **Zero Hardcoded Paths**:
   - Shizuku starter discovery inspects `/sdcard/Android/data/moe.shizuku.privileged.api/`, `/data/local/tmp/`, and the official app package library path dynamically.
3. **Graceful Degradation**:
   - If Shizuku server stops (e.g. after a full device reboot), the app immediately signals `SHIZUKU_NOT_RUNNING` and provides a one-tap guide to restart it over USB.

---

## 4. In-App Shizuku Lifecycle Detection States

The Setup Wizard (Page 3) dynamically evaluates Shizuku state and presents strictly actionable, non-technical instructions:

| Detected State | Diagnostic Evaluation | In-App Card Primary Text | On-Screen Action Presented to Installer |
|:---|:---:|:---|:---|
| **1. Not Installed** | `bridge.isInstalled() == false` | `Shizuku Service Status: NOT INSTALLED` | *"Action: Please install the Shizuku app to continue."* (No shell commands shown) |
| **2. Not Running** | `bridge.isRunning() == false` | `Shizuku Service Status: NOT RUNNING` | *"Action: Open Shizuku and start the service (via Wireless or USB debugging)."* |
| **3. Unpermissioned** | `bridge.hasPermission() == false` | `Shizuku Service Status: NOT GRANTED` | *"Action: Tap 'GRANT SHIZUKU PERMISSION' below to authorize."* (Displays button invoking system dialog) |
| **4. Ready** | `bridge.hasPermission() == true` | `Shizuku Service Status: ALL PASS` | Shows `Permission: GRANTED [PASS]` and enables **CONTINUE** |

### Zero-ADB Runtime Bootstrap Guarantee
In end-user production deployment, **ADB is never used to grant runtime permissions** (`adb shell pm grant` is prohibited). All authorizations occur natively through Shizuku's IPC binder and Android's native user-confirmation dialogs.
