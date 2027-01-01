# NetMode

**Switch a phone between 4G Only and 5G Auto from one button — and only claim a switch the phone confirmed.**

NetMode is a single Android APK that changes a phone's *allowed network types* between

- **4G Only** — 5G/NR removed from the allowed set, LTE and the usual fallbacks kept;
- **5G Auto** — 5G/NR allowed alongside LTE, the way the phone ships.

No root, no PC, no custom ROM. It works on Samsung's own One UI build and adapts at runtime to other
Android 12+ devices. Verified on a **Samsung Galaxy A53 5G** (One UI 8, Android 16); the OnePlus 13 is
the first external target and remains *unverified* until its owner runs the acceptance test.

| Home | Connected | Setup | Advanced |
|---|---|---|---|
| ![Home](docs/screenshots/home-light.png) | ![5G Auto](docs/screenshots/home-dark.png) | ![Setup](docs/screenshots/setup.png) | ![Advanced](docs/screenshots/advanced.png) |

| Splash | Quick Settings glyphs | Launcher icon |
|---|---|---|
| ![Splash](docs/screenshots/splash.png) | ![QS tile](docs/screenshots/qs.png) | ![Icon](docs/screenshots/icon.png) |

## Features

- **One two-option selector** (`4G Only` / `5G Auto`). Tapping the other option applies it immediately
  and reports back only after a read-only **readback** proves the phone accepted the new value.
- **Honest status**: the live registered network (*Connected to*) and the allowed preference
  (*Mode allowed*) are shown separately and never conflated. If 5G is allowed but the phone is
  registered on 4G, the app says so.
- **Per-SIM**: when the phone has two SIMs, a chip selector picks the target SIM; every SIM keeps its
  own original-preference baseline, bound to the SIM identity.
- **Quick Settings tile**: `4G Only` / `5G Auto` / `Switching…` / `Manual switch`, re-read from the
  device every time the shade opens. When the helper is unavailable, tapping it opens the manual
  Settings guide instead of a dead end.
- **Guided setup** for the one-time Wireless debugging permission, with a plain-language "Why is this
  needed?", a keep-ready foreground service that reconnects when Wireless debugging returns, and a
  manual fallback that works without Wi-Fi.
- **Advanced screen**: restore the original preference, save/forget the baseline, stop the helper and
  automatic reconnect, Shizuku authorization, forget the pairing, and a copyable diagnostics report.
- **Material 3 styling in code** (no extra UI dependency), light and dark themes, accessible labels.

## How it works

`TelephonyManager.setAllowedNetworkTypesForReason(ALLOWED_NETWORK_TYPES_REASON_USER, …)` requires
`MODIFY_PHONE_STATE`, which a normal app cannot hold. The shell user (uid 2000) does. NetMode borrows
that identity through the phone's own Wireless debugging (ADB), and keeps an optional Shizuku path.

```
NetMode UI / QS tile
        │  read → decide → write → verify (NetworkModeManager)
        ▼
   Backends (chosen per call)
   ├── NativeBridgeBackend ──► BridgeHelperClient (HMAC-SHA256, per-connection nonce)
   │                              └─► helper in app_process, uid 2000 (BridgeHelperMain)
   │                                    └─► ReflectiveTelephony (framework phone service)
   ├── ShizukuBackend (optional) ──► UserService in uid 2000 via Shizuku
   └── none ──► setup guidance
```

**Native bridge (default).** The app pairs with its own device's `adbd` over loopback (Wireless
debugging; six-digit code; pairing implemented natively from AOSP's `pairing_auth` semantics over
BoringSSL). A short-lived shell command then starts a helper out of the same APK, running as uid 2000
and serving only five narrow operations: read the mask, write the mask, info, ping, stop. The helper
mints a 128-bit token; every request carries a nonce and an HMAC-SHA256, and the app refuses any
helper that does not report uid 2000. It stays alive while NetMode is installed (uninstall ends it
through a package-presence lease) and is stopped explicitly by **Stop helper and automatic
reconnect** or **Forget pairing**.

A low-priority foreground service keeps the bridge recoverable: when the helper is gone it watches
for `adbd`'s advertised connect port and relaunches the helper as soon as Wireless debugging is
available again, without opening the app or re-pairing. It never turns Wireless debugging on, never
writes a debugging setting, and does not run after an explicit Stop/Forget. If Wireless debugging
cannot be enabled (for example on mobile data), the tile and app offer a manual Settings guide and
say plainly that automatic switching is paused.

**Shizuku (optional fallback).** If Shizuku is installed and authorized, it is used when the native
helper is not available.

### Truthfulness rules

1. **Preference** is `getAllowedNetworkTypesForReason(REASON_USER)`, read live per subscription.
2. **Applied?** is the bitmask read back within 7 s. No match → not applied; never reported as success.
3. **Registered technology** is reported separately from the allowed mode.
4. A read of `0` is never used as the basis of a write.
5. `settings global preferred_network_mode*` is never read or written (on One UI 8 it does not move the
   modem and would only fake success).

Toggle algebra — no per-device masks anywhere:

```
4G Only : current & ~NR          (+ LTE if nothing else remains)
5G Auto : current | NR | LTE
restore : the stored baseline for that SIM identity
```

## Install

1. Download `NetMode-<version>.apk` from the [Releases](../../releases) page and install it
   (Android 13 or newer).
2. Open **NetMode → Set up** and follow three steps:
   1. turn on **Wireless debugging** in Developer options (the screen opens from the app),
   2. pair the phone with itself — a notification asks for the 6-digit code Settings shows,
   3. tap **Connect**; NetMode finds the port and starts its helper.
3. Use the selector, the Quick Settings tile, or the notification.

Android turns Wireless debugging off at every restart. NetMode's keep-ready service waits for it to
come back: turn Wireless debugging on again and the helper reconnects by itself, with no new pairing.
NetMode never enables Wireless debugging for you. If you are away from Wi-Fi and Wireless debugging
cannot be turned on, use **Change in phone Settings** (also reachable from the tile) to switch the
mode manually.

## Build

Requirements: JDK 17, Android SDK platform 36, NDK r27+ (the pairing library is prebuilt in
`app/src/main/jniLibs/`; see `art/` and `app/src/main/cpp/` for provenance).
Gradle is wrapped.

```bash
./gradlew :app:assembleDebug            # installable debug build
./gradlew :app:assembleRelease          # minified, signed (needs keystore/keystore.properties)
```

`local.properties` points at the SDK (`sdk.dir=…`). The release signing identity lives outside version
control; see [docs/RELEASE.md](docs/RELEASE.md).

Release checklist:

```bash
aapt2 dump permissions app/build/outputs/apk/release/app-release.apk
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
sha256sum app/build/outputs/apk/release/app-release.apk
```

Manifest permissions are: `READ_PHONE_STATE`, `INTERNET`, `POST_NOTIFICATIONS`,
`ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`,
`FOREGROUND_SERVICE_SPECIAL_USE`, and `moe.shizuku.manager.permission.API_V23`. None is a dangerous
runtime permission beyond phone state and notifications; there is no root, no secure-settings write,
and no accessibility permission.

## Repository layout

```
app/src/main/java/com/hossam/netmode/
  MainActivity.java                home screen (all views built in code)
  ui/Palette.java, ui/Ui.java      theme colours and builders
  ui/SetupActivity.java            guided setup
  ui/ManualModeActivity.java       manual Settings fallback when the helper is unavailable
  ui/AdvancedActivity.java         recovery, diagnostics
  tile/NetModeTileService.java     Quick Settings tile
  net/NetworkModeManager.java      read → decide → write → verify; baselines
  net/NetModes.java                bitmask algebra and labels
  net/BackendProbe.java            ordered capability probe
  net/Backends.java                native → Shizuku → none, chosen per call
  net/ApplyResult.java             outcome incl. readback verdict
  bridge/                          native bridge: pairing, identity, client, helper, keeper, boot receiver
  shizuku/                         Shizuku controller and UserService
  service/                         uid-2000 service and reflective telephony
  telephony/, store/, capability/, diag/
app/src/main/cpp/ + jniLibs/       BoringSSL-backed pairing library (arm64-v8a)
app/src/main/aidl/                 INetService
app/src/main/res/                  icon, splash, tile glyphs, strings
art/                               icon/splash generators and concept renders
tools/                             helper security probe
docs/                              reports and acceptance records
```

## Documentation

| Document | What it covers |
|---|---|
| [docs/architecture.md](docs/architecture.md) | engine, backends, bridge protocol, tile state machine |
| [docs/acceptance-0.3.md](docs/acceptance-0.3.md) | measured acceptance on the A53 (UI states, switching, tile, pairing) |
| [docs/a53-acceptance-0.4.9.md](docs/a53-acceptance-0.4.9.md) | 0.4.9 A53 acceptance: lease, keep-ready service, Stop/Forget, manual fallback, boot recovery |
| [docs/integration-report.md](docs/integration-report.md) | 0.2 / 0.2.1 measured record plus the 0.4.9 hardening summary |
| [docs/ui-0.3.md](docs/ui-0.3.md) | screens, components, states, theming |
| [docs/security-audit.md](docs/security-audit.md), [docs/security-report.md](docs/security-report.md) | permissions, threat model, helper protocol |
| [docs/keystore-audit-0.3.md](docs/keystore-audit-0.3.md) | release signing identity audit |
| [docs/perf-0.4.md](docs/perf-0.4.md) | memory, CPU and idle numbers |
| [docs/RELEASE.md](docs/RELEASE.md) | signing, release ritual, backup |
| [docs/dependency-inventory.md](docs/dependency-inventory.md), [docs/licensing-report.md](docs/licensing-report.md), [docs/third-party-notices.md](docs/third-party-notices.md) | dependency licences and notices |
| [docs/oneplus-13-acceptance.md](docs/oneplus-13-acceptance.md) | protocol for the unverified OnePlus 13 |
| [docs/phase-0-feasibility.md](docs/phase-0-feasibility.md), [docs/privilege-bridge-research.md](docs/privilege-bridge-research.md) | research history |

## Known limitations

- **Wireless debugging resets on restart.** Android switches it off and NetMode cannot (and will not)
  turn it back on. NetMode reconnects by itself once you turn Wireless debugging on again; on mobile
  data without Wi-Fi, use the manual Settings guide.
- **The automatic path still depends on Wireless debugging.** Some OEMs, including OxygenOS/ColorOS,
  kill the helper when Wireless debugging goes off; the keep-ready service then waits to relaunch it.
  Without root or accessibility automation this cannot be guaranteed on a cellular-only reboot.
- **The keep-ready service shows a persistent low-priority notification.** It is what allows
  background reconnect; **Stop helper and automatic reconnect** turns it off.
- **Uninstall cleanup is a lease, not instant.** Every 5 minutes the helper checks whether NetMode is
  still installed and exits after two confirmed absences (typically 5–10 minutes while the phone is awake;
  device sleep can delay it). Explicit Stop/Forget is immediate. Clearing app data without uninstalling
  leaves an unreachable helper until the next reboot or uninstall; Stop the helper first.
- **A restore is refused after a SIM swap** until a new baseline is captured — by design.
- **The tile cannot follow changes made elsewhere** (OEM settings or another app): Android publishes no
  event for the preference; it re-reads when the shade opens and after its own writes.
- **Registered 5G cannot be forced**: allowing NR does not guarantee the carrier registers the phone on
  5G; the app shows what the phone reports.
- **OnePlus 13 and other OEMs are unverified.**

## Privacy

No accounts, no analytics, no telemetry, and no network server of any kind. The only background
component is the local keep-ready foreground service/notification; it never leaves the phone.
`INTERNET` is declared solely for the loopback ADB connection to the phone's own `adbd` (127.0.0.1)
and local mDNS discovery. Diagnostics contain manufacturer, model, API level, subscription ids and
bitmask values — never phone numbers, IMSI, ICCID or IMEI.

## Licence

MIT — see [LICENSE](LICENSE). Third-party components and their licences are listed in
[docs/third-party-notices.md](docs/third-party-notices.md) and
[docs/dependency-inventory.md](docs/dependency-inventory.md).
