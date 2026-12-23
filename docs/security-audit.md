# Permission and security audit — NetMode Phase 2/3

Evidence collected from the built APK and sources on 2026-12-23 (debug build, `versionName 0.1-phase1`).

## 1. Declared permissions (from the built APK)

```
$ aapt2 dump permissions app-debug.apk
package: com.hossam.netmode
uses-permission: name='android.permission.READ_PHONE_STATE'
uses-permission: name='moe.shizuku.manager.permission.API_V23'
```

That is the complete list. Notably **absent**:

| Not requested | Why it matters |
|---|---|
| `INTERNET` / `ACCESS_NETWORK_STATE` (network sockets) | the app cannot phone home; there is no cloud, account or ads |
| `RECEIVE_BOOT_COMPLETED` | nothing runs after a reboot |
| `FOREGROUND_SERVICE` / any bound always-on service | no background execution, no polling |
| `BIND_ACCESSIBILITY_SERVICE`, `BIND_DEVICE_ADMIN` | no UI automation, no device administration |
| `WRITE_SECURE_SETTINGS`, `WRITE_APN_SETTINGS`, `MODIFY_PHONE_STATE` | not requested, because a normal app can never be granted them |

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
manager calls, no `Runtime.exec`/`ProcessBuilder`, no `pm grant`. This is enforced by construction (there is no
API to reach them) and verified by source scan:

```
$ grep -rn -E "Runtime\.getRuntime|ProcessBuilder|exec\(|pm grant|grantRuntimePermission|su |sh -c" app/src/main/java
(no matches)
```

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

Collected and shown (device-local only, never transmitted — there is no internet permission):
manufacturer, model, device/hardware name, Android version + API level, build id, security patch, SIM slot count,
subscription ids, carrier name, mcc/mnc, allowed-network bitmask, registered RAT, baseline timestamp,
Shizuku state and shell uid.

Never read or stored: phone number, IMSI, ICCID, IMEI/serial, contacts, SMS, call logs, location, installed-app
list, account identities. The diagnostic block is copied to the clipboard only when the user taps **Copy
report**.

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
