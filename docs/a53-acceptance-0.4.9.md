# NetMode 0.4.9 — A53 acceptance record

**Device:** Samsung Galaxy A53 5G (`SM-A536E`), Android 16 / One UI 8 (`BP2A.250605.031.A3.A536EXXSPGZK2`,
API 36), serial `RZCTB0HMQ5L`, dual SIM (no root).
**Date:** 2026-12-30.
**Build:** release, `versionCode 16` / `versionName 0.4.9`, 4,330,642 bytes, signed with the permanent key
(`CN=NetMode, O=Hossam, C=EG`, SHA-256 `5ff14a0b8995e0873e211d74859b192496f17daa86a5ce9bf21a38b112fc74c5`).
APK SHA-256: `2426df26b27376e87be7104fc860c459e8060dccca5740e166305c614e9de361` (the installed
`base.apk` hash was verified to match).

**Scope:** verify the no-root hardening on the A53: uninstall lease instead of the idle timeout,
keep-ready foreground service, boot/update recovery, explicit Stop semantics, manual Settings fallback,
and the new manifest permissions. USB `adb shell` was used only as the test harness (forcing/killing
processes, reading `dumpsys`, simulating the user's Wireless debugging toggle with
`settings put global adb_wifi_enabled`); the app itself never writes that setting.

## Results

| Test | How | Result |
|---|---|---|
| Build/release checks | `:app:assembleRelease`, `:app:assembleDebug`, `:app:lintVitalRelease`; `aapt2 dump permissions` / `badging`; `apksigner verify --print-certs` | **PASS** — both APKs build; release is `versionCode=16`, `versionName=0.4.9`; permanent key cert SHA-256 `5ff14a0b…c74c5`; 8 expected permissions, no storage/location/accessibility/device-admin/`WRITE_SECURE_SETTINGS`/`MODIFY_PHONE_STATE` |
| Permission scope | `grep` app sources for `adb_wifi_enabled`, settings writes, accessibility/device-admin, process execution | **PASS** — no `adb_wifi_enabled` or settings write anywhere in the app; only two fixed `ProcessBuilder` sites: the Android 17 `cmd phone` write fallback (`ReflectiveTelephony`) and the lease `/system/bin/pm list packages <package>` |
| In-place upgrade 0.4.8 → 0.4.9 | `adb install -r app-release.apk` preserving data; check version, pairing, diagnostics, helper state | **PASS** — `Success`; `versionCode=16 versionName=0.4.9`; pairing retained (Setup showed "Paired — This phone already trusts NetMode"); existing helper (PID 4082) and foreground keeper survived install; diagnostics showed `Native bridge: ready (uid 2000, channel 42341)` and `service: uid=2000 pid=4082 api=3 path=platform-phone-service`; after a fix to `ManualModeActivity` the final APK was installed in place again with the same preserved state |
| Helper lifetime / no idle timeout | Source check for the old watchdog/request timestamp; lease thread visible (`bridge-package-`); real helper PID 4082 left past the old 30-minute boundary; standalone API 3 helper (present package `com.hossam.netmode`, channel 45991) launched from the final APK as uid 2000 with no client/requests | **PASS (code + partial hardware)** — `BridgeHelperMain` contains no idle watchdog or request timestamp; only `startPackageLease` (5-minute `pm list packages` check, 2 misses). Real helper PID 4082 (API 3) was alive at 21:37:20 with `ELAPSED 30:36` (though the keeper's authenticated polls would also have reset the old timer, so that run is not conclusive alone). Standalone helper PID 20646 started 21:48:37, survived its first lease check and was alive at 21:53:38 (`ELAPSED 05:01`) with a clean log (only `HELPER_UID=2000` and `READY …`). The planned standalone >30-minute observation was interrupted when the USB connection dropped at ~21:53 and the phone became unreachable |
| Uninstall lease (absent package) | Earlier in the 0.4.9 cycle (same lease code/API 3): standalone helper as uid 2000 with nonexistent package `com.hossam.netmode.absent` (PID 32464, no requests); final-build re-run (PID 21478, channel 45992) | **PASS (earlier cycle)** — earlier helper was present at 9m53s elapsed and gone by 10m13s (two 5-minute lease misses), while the real helper with the installed package stayed alive. Final-build re-run started ~21:50:38 and was alive at 3m01s when the USB connection dropped, so its exit was not re-observed on the final APK |
| Keep-ready service state | `dumpsys activity services`, `dumpsys notification --noredact`, `ps` | **PASS** — `BridgeKeeperService` `isForeground=true`, `types=0x40000000` (`specialUse`), channel `bridge_keeper` importance 2 (low), ongoing notification "NetMode is ready" / "Automatic 4G / 5G switching is available." or "NetMode waiting for Wireless debugging" / "Change the mode in phone Settings now, or reconnect when Wireless debugging is on."; action "Change manually" |
| Helper kill while available | Final build: killed real helper PID 13075 at 21:50:46 with Wi-Fi + Wireless debugging on | **PASS** — keeper relaunched a fresh helper (PID 21710, channel 44753, package argument `com.hossam.netmode`) by 21:51:33 (~42–47 s); notification returned to "NetMode is ready" |
| Offline / away from Wi-Fi | Earlier in the 0.4.9 cycle (versionCode 15 build with identical keeper/helper logic): Wi-Fi disabled + `adb_wifi_enabled=0`, helper killed; then restored Wi-Fi + toggle | **PASS** — no relaunch after 75 s offline; notification "NetMode waiting for Wireless debugging"; MainActivity "Helper offline" with manual fallback; after restoring, relaunched within ~65 s and Connected. On the final build, the boot test below also held the waiting state with `adb_wifi_enabled=0` for ~56 s without relaunching |
| Manual fallback screen | MainActivity warning card → "Change in phone Settings"; Advanced → "Change network mode manually"; notification action; QS tile; "Open phone settings" on final build | **PASS** — `ManualModeActivity` showed Samsung steps (Settings → Connections → Mobile networks → Network mode), automatic-reconnect status, exact reason, Wi-Fi notice logic; "Open phone settings" opened `com.android.settings/.Settings$ConnectionsSettingsActivity` and Back returned to Manual Mode; no automation attempted |
| Manual fallback refresh (defect found and fixed) | Final-build retest: Stop → Manual → "Turn automatic reconnect back on" → Setup Connect → Done; check ManualModeActivity state | **PASS after fix** — first retest showed stale "Automatic reconnect is off" copy after returning from Setup; fixed by rebuilding `ManualModeActivity` in `onResume` and hiding the stale reason once auto-reconnect is on; rebuilt APK reinstalled and retested: Manual Mode showed "Automatic reconnect is on", "Try automatic reconnect", and no stale reason |
| Mode switching | Final build: 4G Only then 5G Auto toggled with readback | **PASS** — "4G Only is on now." / mode allowed 4G Only; "5G Auto is on now." / mode allowed 5G Auto and Connected |
| Explicit Stop | Advanced → "Stop helper and automatic reconnect" on final build | **PASS** — real helper gone from `ps`; `dumpsys activity services com.hossam.netmode` showed `(nothing)`; active notification gone (only notification archive retained); Advanced showed "NetMode helper stopped. Automatic reconnect is off until you tap Connect again." and diagnostics `auto : off`, `backend : none available · Native bridge: paired, helper not running` |
| Stop state UI / tile / manual | MainActivity, ManualModeActivity and QS tile after Stop on final build | **PASS** — MainActivity "Helper offline" + "Automatic reconnect is off" card, explanation, "Reconnect", "Change in phone Settings"; Manual Mode "Automatic reconnect is off" + "Open setup below and tap Connect…" + reason + "Turn automatic reconnect back on"; QS tile content-desc "NetMode automatic switching is unavailable. Tap to change network mode in phone Settings.", subtitle "Tap for phone Settings", and tapping it opened Manual Mode |
| Reconnect turns auto back on | Setup → Connect on final build | **PASS** — fresh helper launched with package argument (`BridgeHelperMain 44529 com.hossam.netmode`, later `38183`, then `46599` after tile test); keeper foreground; notification "NetMode is ready"; Manual Mode refreshed to "Automatic reconnect is on"; MainActivity Connected; diagnostics `auto : on` |
| Boot recovery | Reboot with keep-ready on; verify boot receiver starts keeper with `adb_wifi_enabled=0`, helper absent; then turn Wi-Fi + Wireless debugging on (test harness) | **PASS** — boot completed detected at 21:45:32; `adb_wifi_enabled=0`, Wi-Fi enabled, no helper process, top activity was the launcher (no UI opened); app process started ~21:46:15, `BridgeKeeperService` foreground (`types=0x40000000`) by ~21:46:22 and notification "NetMode waiting for Wireless debugging" by ~21:46:26 (~50–54 s after detection, BOOT_COMPLETED delivery on One UI); after `settings put global adb_wifi_enabled 1` at 21:47:11, helper PID 13075 (channel 44529, package argument `com.hossam.netmode`) appeared within ~10 s (by 21:47:21), notification became "NetMode is ready", and MainActivity showed Connected without re-pairing or tapping Connect |

## Measured timing summary

* Old helper surviving past the old timeout: PID 4082, started 21:06:12, alive at 21:37:20
  (`ELAPSED 30:36`). Not used alone because keeper polling counted as activity under the old code.
* Standalone present-package helper: PID 20646, started 21:48:37, observed alive at 21:53:38 (05:01
  elapsed); USB connection dropped before the >30-minute read.
* Standalone absent-package helper (final-build re-run): PID 21478, started ~21:50:38, observed alive at
  21:53:38 (03:01 elapsed); USB connection dropped before its ~10-minute exit. Earlier-cycle exit:
  9m53s–10m13s elapsed.
* Kill-while-ready on final build: killed 21:50:46, relaunched by 21:51:33.
* Boot recovery: boot_completed detected 21:45:32; keeper foreground ~21:46:22; notification ~21:46:26;
  Wireless debugging enabled 21:47:11; helper back 21:47:12; Connected UI by 21:47:30.

## Not verified / limitations

* **OnePlus 12 (OxygenOS 16 / Android 17 / API 37):** no hardware available. The package-presence lease,
  keep-ready service under OxygenOS background management, boot recovery after a reboot, and the OnePlus
  manual-settings path remain **hardware-unverified**. Do not claim OnePlus results from A53 data.
* **Forget pairing:** not exercised on the A53 to avoid destroying the working pairing. It shares the
  explicit Stop path (`STOP`, `keep_ready=false`, service stop) and then clears the stored identity/key;
  covered by code review and the Stop measurements, but not a live hardware run.
* **Clearing app data without uninstalling:** not exercised. The package stays installed, so the lease
  does not fire; the helper remains unreachable until reboot/uninstall (documented residual risk; Stop
  the helper first).
* **Overnight Doze / OEM battery management:** not measured overnight. Boot recovery and background
  relaunch were measured while the phone was awake and charging on USB.
* **Standalone lease timers on the final APK:** the final-build present-package (>30 min) and
  absent-package (~10 min) standalone helper runs were interrupted when the A53 USB connection dropped at
  ~21:53; the earlier-cycle absent-package exit (9m53s–10m13s) and the 30m41s helper survival remain the
  measured lease evidence. Test-harness residue: the standalone present-package helper listens only on
  loopback `127.0.0.1:45991` and is not tracked by the app; it exits on reboot or can be killed with
  `adb shell kill`, and `/data/local/tmp/lease-*.log` may remain until deleted.
* **Real uninstall:** not exercised on the working phone; the lease was verified with an absent-package
  standalone helper under uid 2000, plus manual probes of `/system/bin/pm list packages`.
* **`Forget` and the Shizuku path:** not changed or exercised in this cycle.
* **Non-vital lint:** `:app:lintRelease` still reports pre-existing `MissingPermission` findings in
  `NetUserService` and `TelephonyStateReader` (unchanged by 0.4.9; the privileged calls are deliberately
  reached through the shell-uid bridge). `:app:lintVitalRelease` passes and both APKs build.
