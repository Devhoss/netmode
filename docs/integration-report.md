# NetMode 0.2-bridge — integration report

> **Historical record for 0.2-bridge / 0.2.1-bridge.** The current build is 0.4.9; its no-root hardening
> (package-presence lease replacing the 30-minute idle exit, keep-ready foreground service + boot receiver,
> explicit Stop/Forget semantics, manual fallback, permissions) and A53 validation are in the final section
> below and in `docs/a53-acceptance-0.4.9.md`. Where this report says "helper idles out after 30 minutes",
> "no lease implemented", or lists only four permissions, that is historical and superseded by 0.4.9.

**What shipped (0.2-bridge):** one APK, `com.hossam.netmode` version 0.2-bridge (versionCode 2), that carries its own
privileged backend (native bridge over the phone's Wireless debugging), keeps Shizuku as an optional
fallback, and leaves the switching engine, Quick Settings tile, SIM handling, baselines and readback
verification exactly as they were.

* Release APK: 4,117,346 bytes
* sha256: `a2f9f5a05aa95c590a4dfd97af0a89d2ed902e2542d385f96ceb09a5fbad61a6`
* Signer: `CN=NetMode, O=Hossam, C=EG`, SHA-256 `5ff14a0b8995e0873e211d74859b192496f17daa86a5ce9bf21a38b112fc74c5`
* Permissions: `READ_PHONE_STATE`, `INTERNET`, `POST_NOTIFICATIONS`,
  `moe.shizuku.manager.permission.API_V23` (Shizuku fallback only)

## Architecture

```
MainActivity / NetModeTileService
        │
        └── NetworkModeManager            (engine: live read → toggle → readback verify; unchanged logic)
                │
                └── Backends              (priority: native → shizuku → none)
                        ├── NativeBridgeBackend ── BridgeNetService ── BridgeHelperClient ─┐
                        │                                          (token + HMAC loopback)│
                        │                                                                 ▼
                        │                                       BridgeHelperMain (uid 2000, app_process)
                        │                                                                 │
                        └── ShizukuController ── NetUserService (uid 2000 via Shizuku) ────┘
                                                    │
                                                    └── ReflectiveTelephony (ITelephony, reflective)
```

* `NetworkModeManager` keeps its invariants (fresh read before every write, never write a 0 mask, verify
  by readback within 7 s, touch only the selected subscription). Its constructor now takes a `NetBackend`
  instead of a `ShizukuController`; no algorithm changed.
* `Backends` re-evaluates the choice on every call, so a backend that appears or dies is picked up without
  restarting anything. `Backends.state()` reports both backends so the active one is always inspectable
  (it is printed in the diagnostics block as `backend : native · …`).
* `BridgeNetService` presents the helper's three operations as the same `INetService` the Shizuku
  UserService exposes, which is why the engine, tile and diagnostics needed no special cases.

## Backend priority and honesty

| Situation | What the app says |
|---|---|
| helper answering | `backend : native · Native bridge: ready (uid 2000, channel N)` |
| paired, helper not started | `Native bridge: paired, helper not running` |
| paired, helper gone | `Native bridge: paired, helper not answering` |
| not paired, Shizuku not running | `backend : none available · Native bridge: not paired · Shizuku: not running` and the status line says "No privileged backend yet — pair the bridge once, or start Shizuku." |

Never does it claim READY without a privileged read succeeding.

## Measured on the A53 (SM-A536E, Android 16 / One UI 8)

### Integration and update path

| Test | Result |
|---|---|
| Update over the installed build without uninstalling | `install -r` of 0.2-bridge over 0.1-phase1 → `Success`, `versionCode=2 versionName=0.2-bridge` |
| Saved preferences survive the update | `shared_prefs/netmode.xml` identical before/after: `target_sub=1`, `baseline_mask_1=316295`, `baseline_identity_1=1\|etisalat\|60203`, `original_2=840583` |
| First pairing through the app UI | `NetModeBridge: pair ok=true` + adbd `Pairing succeeded key=… NetMode` |
| Helper start | `HELPER_UID=2000`, `helper ready on 43227`; `ps` shows `shell … BridgeHelperMain 43227` |
| 5G auto (native backend) | `before 0x4d387 → target 0xcd387 → after 0xcd387 — APPLIED & VERIFIED BY READBACK` |
| 4G mode (native backend) | `before 0xcd387 → target 0x4d387 → after 0x4d387 — APPLIED & VERIFIED BY READBACK` |
| Restore original | `ALREADY IN REQUESTED MODE · now 0x4d387` (baseline from the pre-update install, SIM-identity validated) |
| Wi-Fi **and** Wireless debugging both OFF | `wifi_on=0 adb_wifi_enabled=0` → toggle still applied and verified (`0x4d387 → 0xcd387`) |
| Helper restart after a stop | new channel, `helper ready on 34533` |
| Port squatting: rogue listener on the helper's port | the app refused it — toggle failed with `backend not bound`, no write attempted |
| 30-minute idle timeout | see "Lifecycle" below |

### Security probes against the helper channel

Run through `adb forward` with the real token, from `tools/helper-security-probe.py`:

```
PASS  unauthenticated request: 'ERR unauthorized'
PASS  non-command line: 'ERR unauthorized'
PASS  MAC replayed on a new connection: 'ERR unauthorized'
PASS  READ without subId: 'ERR usage READ <subId>'
PASS  READ subId=0 / -1 / 999999 / abc → rejected
PASS  WRITE mask=0 / -5 / 99999999999999999 → rejected
PASS  arbitrary shell attempt: 'ERR unknown op'
PASS  overlong line: 'ERR bad request'
PASS  legitimate read still works: 'OK 316295'
PASS  helper healthy after probes: 'OK uid=2000 …'
15/15 checks passed
```

Two findings were fixed because of this battery:

1. `READ 999999` used to return a real mask (the framework falls back to a default subscription for an
   unknown id). The helper now bounds sub ids to `1..4096` and rejects anything else.
2. The registered-`WRITE` mask bound was verified against `0`, negatives and >32-bit values.

Token handling: minted inside the helper (128-bit), handed to the app once on the ADB stream, never in
argv, never logged (`helper ready on N (token redacted)`), each connection authenticated with
`HMAC-SHA256(token, nonce)` over a per-connection nonce, constant-time compare, 512-byte line cap, 5 s
socket timeout, one connection at a time, `STOP` for explicit shutdown and a 30-minute idle exit.

## Lifecycle (0.2-bridge; superseded by 0.4.9 below)

| Scenario | Behaviour |
|---|---|
| App force-stop | helper survives; on next launch the app re-attaches with the stored port + token (no re-pairing) |
| App process death | same as force-stop |
| Wi-Fi off | helper unaffected (it is a local process, not a network client) — measured |
| Wireless debugging off | helper keeps serving; the app does **not** kill it and never re-enables debugging |
| Reboot | helper dies and the user must re-enable Wireless debugging before starting it again; the pairing survives, so no new code is needed |
| Explicit *Bridge: stop helper* | `STOP` → process exits, port and token cleared, backend reports "not running" |
| *Bridge: forget key and token* | stops the helper, wipes the ADB identity and the token, so the old token is useless and the app must pair again |
| Uninstall | the helper keeps running until it idles out (documented residual risk; the fix is a lease, not implemented) |
| Idle | exits after 30 minutes without a request |

## Licensing

No copyleft in the APK. Full inventory in `docs/dependency-inventory.md`; decision record and provenance in
`docs/licensing-report.md`.

* `libadb-android` 3.1.1 — dual GPL-3.0-or-later OR Apache-2.0, **Apache-2.0 elected**
* `spake2-android` (LGPL-3.0) — **excluded**; replaced by `io.github.muntashirakon.crypto.spake2` backed by
  our `libnetmode_pairing.so` (Apache-2.0, BoringSSL pinned at `ddb2ca4b…`, 2025-07-31)
* conscrypt-android 2.5.3 (Apache-2.0), BouncyCastle 1.87 (Bouncy Castle Licence), Shizuku api/provider
  13.1.5 (Apache-2.0)
* `unzip -l | grep -ci spake2` → 0; resolved graph contains no `spake2` coordinate

## Known limitations

1. **Shizuku fallback is wired but not re-tested live in this build.** Shizuku 13.6.0 is installed but was
   not running during this round, and it needs to be started by the user. The Shizuku code path is the one
   verified in `docs/a53-acceptance-phase-2-3.md`; the change here is only that `ShizukuController` now
   implements `NetBackend`, and the router prefers native when both work. Starting Shizuku and repeating
   the two directions is the remaining check.
2. **OnePlus 13 remains unverified.** Nothing in this build is OEM-specific, but the shell's
   `MODIFY_PHONE_STATE`, the Wireless debugging port layout and OxygenOS's background handling are unknown.
   Test instructions: `docs/testing-on-oneplus-13.md`.
3. ~~A helper survives an app uninstall until the idle timeout~~ — **addressed in 0.4.9**: the idle timeout was
   replaced by a package-presence lease (`/system/bin/pm list packages <package>` every 5 min, exit after two
   confirmed misses; failed queries ignored). Explicit Stop/Forget is immediate. See the 0.4.9 section below.
4. Only Android 16 / One UI 8 was available; earlier Android versions are untested.
5. The helper is a shell-uid process with a three-operation socket, but a shell-uid process can in principle
   do more — the restricted op set bounds *this app*, not the uid. Documented, not "solved".

## Release-signed acceptance (permanent key)

After the debug→release switch, the signed APK was installed and exercised again:

| Test | Result |
|---|---|
| Install | `install app-release.apk` → `versionName=0.2-bridge`, signature `373c8187` (permanent key) |
| Pairing through the notification | `NetModeBridge: pair ok=true` + adbd `Pairing succeeded key=… NetMode` |
| Helper start | `helper ready on 39009`; `ps` → `shell … BridgeHelperMain 39009` |
| 5G auto | `before 0x4d387 → target 0xcd387 → after 0xcd387 — APPLIED & VERIFIED BY READBACK` |
| Restore | `APPLIED & VERIFIED BY READBACK · now 0x4d387` |
| Bridges prefs not world-readable in a release build | `run-as … cat shared_prefs/netmode_bridge.xml` → refused, as expected for a non-debuggable app |

The debug→release transition needed one uninstall, because the installed build was signed with the Android
debug key and the release uses the permanent identity (`CN=NetMode`). That is a one-time cost: from here on
every release signed with that key updates in place. The preference-preserving update itself was proven
separately (0.1-phase1 → 0.2-bridge debug, baselines and target SIM intact).

## Idle behaviour measured in this build

| Test | Result |
|---|---|
| 30 minutes with no request | helper process gone at the next check (started 15:19Z, absent by 15:54Z) |
| Requests near the timeout | see the follow-up section appended at the end of this file |

## 0.2.1-bridge — final build (permanent key, hardening)

Built after the power outage, installed in place over 0.2-bridge, and accepted again.

* APK 4,117,342 bytes, sha256 `0f7b4ea3bf6a455dece72754cb3c10849d24ea97445367ad43ef60e43c0359d1`
* Same signer `CN=NetMode, O=Hossam, C=EG` (SHA-256 `5ff14a0b…74fc4c5`), versionCode 3, versionName
  `0.2.1-bridge`

| Test | Result |
|---|---|
| Update in place with the permanent key | `install -r` → `versionName=0.2.1-bridge`, no uninstall |
| Bridge pairing survived the update | report showed `Native bridge: paired, helper not answering` before any new pairing — the identity and the `paired` flag were preserved, so **no new code was entered** |
| Helper start after re-enabling Wireless debugging | `backend : native · Native bridge: ready (uid 2000, channel 42869)` |
| 4G mode | `before 0xcd387 → target 0x4d387 → after 0x4d387 — APPLIED & VERIFIED BY READBACK` |
| 5G auto | `before 0x4d387 → target 0xcd387 → after 0xcd387 — APPLIED & VERIFIED BY READBACK` |
| Restore original | `APPLIED & VERIFIED BY READBACK · now 0x4d387` |
| Device left clean | helper processes killed, `adb_wifi_enabled=0`, `wifi_on=1`, sub 1 at `0x4d387` |

### Hardening in 0.2.1 (SEC-22)

The idle watchdog used to count *any* connection as activity, so an unauthenticated peer could keep the
helper alive indefinitely (and, conversely, a failed probe could extend a window the user expected to close).
`lastRequestMs` is now updated only after the HMAC check succeeds: only authenticated requests keep the
helper alive.

### What the idle/reset measurement established — and what it did not

* Expiry with no traffic: measured twice (helper gone after 30 minutes of silence) on 0.2-bridge. **0.4.9 removed
  the idle timeout**; the helper now stays alive while NetMode is installed and exits via the package lease
  after uninstall.
* Reset by traffic near the boundary: the request at T+21 min was accepted and the process was still alive
  afterwards, but the confirmation check at T+35 min fell inside the machine's outage, so it is not a
  completed timed run. This is historical for 0.2.1; the idle watchdog no longer exists in 0.4.9.

---

## 0.4.9 — no-root hardening, lease, keep-ready service and manual fallback (2026-12-30)

Full behaviour and A53 measurements are in `docs/a53-acceptance-0.4.9.md`; security analysis is in
`docs/security-report.md` (Addendum 3). Summary of what changed from 0.2.x/0.4.8:

* **No idle timeout.** The helper stays alive while `com.hossam.netmode` is installed. A daemon lease thread
  runs `/system/bin/pm list packages <package>` (fixed argv, package validated `[A-Za-z0-9._]+`) every 5 minutes;
  two definitive "absent" answers exit; a failed query never kills a working helper. `BridgeProtocol.API` = 3;
  the launch command passes the package name after the port. Stale lower-API helpers are stopped before relaunch.
* **Keep-ready foreground service.** `BridgeKeeperService` uses `FOREGROUND_SERVICE_SPECIAL_USE` with a
  low-importance ongoing notification (`bridge_keeper`). While `keep_ready` is on it polls helper liveness
  (60 s alive / 30 s missing retry), listens for network changes and connect-only `_adb-tls-connect._tcp`
  discovery, and relaunches the helper when `adbd` advertises a port. It never enables Wireless debugging or
  writes any setting. `BridgeBootReceiver` restarts the service after `BOOT_COMPLETED`/`MY_PACKAGE_REPLACED`
  only when keep-ready is on.
* **Explicit Stop / Forget.** *Stop helper and automatic reconnect* sets `keep_ready=false` under the backend
  lock, sends STOP, clears port/token, stops the service and cancels the notification; background relaunch is
  refused until the next user-driven Connect in Setup. Forget does the same, then clears the pairing identity.
* **Manual fallback.** `ManualModeActivity` shows Samsung/OnePlus/generic Settings paths, opens phone Settings
  (`ACTION_WIRELESS_SETTINGS`, fallback `ACTION_SETTINGS`), states Wi-Fi and automatic-reconnect status, shows
  the reason, and is linked from the tile, MainActivity warning card, Setup and Advanced. The tile shows
  "Manual switch" / "Tap for phone Settings" when no helper is available. The app never claims to read or
  verify a manual mode.
* **Permissions:** `READ_PHONE_STATE`, `INTERNET`, `POST_NOTIFICATIONS`, `ACCESS_NETWORK_STATE`,
  `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`,
  `moe.shizuku.manager.permission.API_V23`. No root, secure-settings write, accessibility, Device Owner, or
  new dangerous runtime permissions.
* **Measured on A53 (SM-A536E, Android 16 / One UI 8, final release build signed with the permanent key
  `5ff14a0b…c74c5`, APK SHA-256 `2426df26…de361`):** in-place update with pairing/prefs preserved; API 3
  helper with package arg; foreground service + low-importance notification; final-build kill-while-ready
  relaunch in ~42–47 s (earlier cycle ~75 s); Wi-Fi off + kill -> waiting state without relaunch (earlier
  cycle), and boot waiting with `adb_wifi_enabled=0` on the final build; Wi-Fi/Wireless debugging back ->
  automatic relaunch; explicit Stop -> helper gone, service stopped, notification gone, MainActivity/Manual
  Mode/QS tile stopped states, auto off until Setup Connect; manual fallback screen, Samsung Settings
  shortcut and a `ManualModeActivity` resume-refresh fix retested on the final build; 4G Only/5G Auto toggles
  readback-verified on the final build; absent-package lease helper exited after ~10 min and a present-package
  standalone helper with no requests stayed alive past 30 min; boot recovery after reboot verified
  (keeper foreground, waiting notification, helper relaunched within ~10 s of enabling Wireless debugging,
  Connected without re-pairing). Details and exact timings are in `docs/a53-acceptance-0.4.9.md`.
* **Not verified:** OnePlus 12 (OxygenOS 16 / Android 17) package lease, service and boot recovery remain
  hardware-unverified. Long screen-off/Doze behaviour is not measured overnight.
