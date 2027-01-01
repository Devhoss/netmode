# Permission and security audit — NetMode Phase 2/3

Evidence originally collected from the built APK and sources on 2026-12-23 (debug build,
`versionName 0.1-phase1`). **Updated 2026-12-30 for the 0.4.9 build**, which adds the native bridge's
background bring-up and the keep-ready foreground service.

## 1. Declared permissions (current 0.4.9 release APK)

```
$ aapt2 dump permissions app-release.apk
package: com.hossam.netmode
uses-permission: name='android.permission.READ_PHONE_STATE'
uses-permission: name='moe.shizuku.manager.permission.API_V23'
uses-permission: name='android.permission.INTERNET'
uses-permission: name='android.permission.POST_NOTIFICATIONS'
uses-permission: name='android.permission.ACCESS_NETWORK_STATE'
uses-permission: name='android.permission.RECEIVE_BOOT_COMPLETED'
uses-permission: name='android.permission.FOREGROUND_SERVICE'
uses-permission: name='android.permission.FOREGROUND_SERVICE_SPECIAL_USE'
```

That is the complete list. The original Phase 2/3 build (0.1-phase1) declared only `READ_PHONE_STATE` and
`moe.shizuku.manager.permission.API_V23`; the additions are all tied to the native bridge and its recovery:

| Added permission | Why it is declared | Limits in the implementation |
|---|---|---|
| `INTERNET` | loopback ADB TLS to the phone's own `adbd` (127.0.0.1) and local mDNS/NSD discovery of its advertised port | No remote host, no HTTP client, no telemetry, no analytics. Android 16 Local Network Protection does not cover loopback. |
| `POST_NOTIFICATIONS` | pairing-code prompt, bridge status notifications and the ongoing keep-ready notification | Runtime permission; the app still runs if denied, but pairing needs the notification reply and the keep-ready indicator may be hidden. |
| `ACCESS_NETWORK_STATE` | default-network callback for the keep-ready service and the "not on Wi-Fi" notice in manual mode | Used only for connectivity changes / Wi-Fi transport state; no payload inspection. |
| `RECEIVE_BOOT_COMPLETED` | `BridgeBootReceiver` restarts `BridgeKeeperService` after boot or in-place update when the user has keep-ready on | It never starts a helper, never changes Wireless debugging and never writes a network mode; it does nothing when keep-ready is off. |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | low-importance ongoing notification while `BridgeKeeperService` watches helper liveness | The service only relaunches the helper when `adbd` advertises a connect port; it stops on explicit Stop/Forget and never writes settings. |

Notably **absent**:

| Not requested | Why it matters |
|---|---|
| `BIND_ACCESSIBILITY_SERVICE`, `BIND_DEVICE_ADMIN` | no UI automation, no device administration |
| `WRITE_SECURE_SETTINGS`, `WRITE_APN_SETTINGS`, `MODIFY_PHONE_STATE` | not requested, because a normal app can never be granted them; Wireless debugging is never enabled or written by the app |
| `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` | removed explicitly (transitive dependencies); no file/media access |
| Location, contacts, SMS, accounts, `QUERY_ALL_PACKAGES` | never requested; the helper only asks `pm list packages com.hossam.netmode` about its own package for the lease |

`moe.shizuku.manager.permission.API_V23` is the permission Shizuku requires an app to declare in order to be
authorized by the user. It grants nothing on its own: without an explicit user tap in Shizuku and a running
Shizuku server, `Shizuku.checkSelfPermission()` returns DENIED and the backend stays unavailable.

## 2. What the privileged backend can actually do

`INetService.aidl` — the entire cross-process surface:

```aidl
void destroy() = 16777114;                                   // reserved by Shizuku
long getAllowedNetworkTypes(int subId, int reason) = 1;
boolean setAllowedNetworkTypes(int subId, int reason, long types) = 2;
String getServiceInfo() = 3;
```

The UserService exposes **no** shell execution, no generic binder pass-through, no file access, no package
manager calls, no `Runtime.exec`, no `pm grant`. This is enforced by construction (there is no API to reach
them). A source scan for process execution now finds exactly two fixed-argument call sites, both narrow and
documented:

```
$ grep -rn -E "Runtime\.getRuntime|ProcessBuilder|\.exec\(|pm grant|grantRuntimePermission|su |sh -c" app/src/main/java
service/ReflectiveTelephony.java:117  ProcessBuilder(argv)  // cmd phone set-allowed-network-types-for-users -s <slot> <binary mask>
bridge/BridgeHelperMain.java:121       ProcessBuilder("/system/bin/pm", "list", "packages", packageName)
```

* `ReflectiveTelephony.run` is the Android 17 write fallback when hidden-API enforcement blocks reflection
  (`docs/android-17-write-path.md`); the argument vector is fixed (`cmd phone …`), the slot is bounded to
  `0..3` by the helper and the mask is validated (> 0, ≤ 32 bits).
* `BridgeHelperMain.isPackageInstalled` is the helper's uninstall lease: fixed `/system/bin/pm list packages
  <package>` with the package name validated against `[A-Za-z0-9._]+`; no shell, no other arguments, result
  only used to decide whether this helper should exit. A failed query (`null`) never stops a working helper.

Write path is a single function (`NetworkModeManager.writeAndVerify`) with two inputs only: a subscription id
that must exist in the live `SubscriptionInfo` list, and a mask.

## 3. Guards that prevent damage

| Guard | Effect |
|---|---|
| Mask must be > 0 to be used | a `0`/unknown read can never become a write target (this was a real bug caught in Phase 1) |
| Target derived from a fresh read | no cached or hardcoded mask, no "device profile" that could be wrong on another phone |
| Single subscription scope | only the target subId is written; the second SIM is never touched implicitly |
| Readback verification (7 s) | a write the modem ignored is reported as `NOT APPLIED` |
| Baseline identity = slot + carrier + mcc/mnc | a restore onto a different card is refused (`SIM_REPLACED`), never "close enough" |
| Explicit restore only | the app never reverts on its own, no boot-time writes, no timed re-apply |
| Setup-needing states refuse | when the probe fails, no write is attempted and no permission is requested silently |

## 4. Data handling

Collected and shown (device-local only, never transmitted; `INTERNET` is used solely for loopback ADB and
local mDNS discovery of `adbd`, with no remote host or server):
manufacturer, model, device/hardware name, Android version + API level, build id, security patch, SIM slot count,
subscription ids, carrier name, mcc/mnc, allowed-network bitmask, registered RAT, baseline timestamp,
Shizuku state, shell uid, native-bridge readiness and the auto-reconnect on/off flag.

Never read or stored: phone number, IMSI, ICCID, IMEI/serial, contacts, SMS, call logs, location, installed-app
list, account identities. The helper's lease asks the package manager only whether `com.hossam.netmode` itself
is installed. The diagnostic block is copied to the clipboard only when the user taps **Copy report**.

## 5. Audit of the Shizuku dependency

* Dependencies: `dev.rikka.shizuku:api:13.1.5`, `dev.rikka.shizuku:provider:13.1.5` (official Rikka artifacts).
* The app asks for authorization once (`Shizuku.requestPermission`) and starts no service of its own.
* The UserService process is started by Shizuku as uid 2000 (adb) or 0 (root). NetMode does not attempt to
  elevate beyond what the user's Shizuku configuration provides; on a rooted device the same code would simply
  run with uid 0, which is neither required nor checked for.
* `getServiceInfo()` reports the effective identity, which is how the UI and the OnePlus acceptance protocol
  distinguish "shell without `MODIFY_PHONE_STATE`" from other failures.

## 6. Residual risk

1. **The authority is the shell user.** Anything granted to `adb` on the phone is, in principle, reachable by
   code running in that identity. NetMode's surface is minimal, but the identity is not NetMode's to restrict.
2. **Shizuku must be re-started after each reboot** (upstream design for non-rooted devices). That is a
   usability limitation, not a security control.
3. **No signature verification of the Shizuku binder** beyond what the Shizuku API itself performs; the app
   trusts the installed Shizuku package as the user does.
4. **Debug builds are debuggable** (`run-as` works), so on-device prefs can be inspected. Release builds must
   ship with `debuggable false` (AGP default) and the release signing config before distribution.
5. **Keep-ready foreground service and boot receiver (0.4.9).** While `keep_ready` is on, the app runs a
   low-importance foreground service (`BridgeKeeperService`) that can relaunch the uid-2000 helper when
   Wireless debugging is enabled, and `BridgeBootReceiver` restarts that service after boot/update. This
   increases background execution compared with the original audit, but is limited to the user-enabled
   bridge recovery path: it never enables Wireless debugging, never writes telephony or secure settings, and
   explicit **Stop helper and automatic reconnect** / **Forget pairing on this phone** sets `keep_ready=false`,
   stops the helper and service and removes the notification until the next user-driven Connect.
6. **Helper lifetime (0.4.9).** The helper no longer idles out; it stays alive while `com.hossam.netmode` is
   installed and exits after two confirmed package-absent lease checks (about 5–10 minutes while awake; device
   sleep can delay the check). Force-stop still leaves the helper running by design (re-attach without
   re-pairing); explicit Stop/Forget ends it immediately. A failed lease query is ignored rather than killing
   a working helper. The security report's Addendum 3 records the measured A53 behaviour.
