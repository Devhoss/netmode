# Removing the Shizuku dependency — privilege bridge research

**Question:** can NetMode bootstrap its own shell-level helper, so a user installs one APK and needs no
separate Shizuku manager?

**Answer:** yes, and the honest engineering choice is your **Approach B** (native ADB bootstrapper), because
Approach A (embedding Shizuku) is *Approach B plus a large fork of somebody else's stack* — Shizuku itself is
bootstrapped by an embedded ADB client. Both need the same Android mechanism; A adds ~2.5 MB of machinery, a
Kotlin/hidden-API fork to maintain, and a security model we would have to rebuild anyway.

Everything below was measured on the Galaxy A53 5G (One UI 8 / Android 16) or read from primary sources
(Shizuku's own APK and repository, AOSP adb docs).

---

## 1. What actually grants the privilege (and what cannot)

| Path to `MODIFY_PHONE_STATE` | Available without root? | Notes |
|---|---|---|
| App's own permission | ❌ | `signature\|privileged`; a third-party APK can never hold it |
| Carrier privileges (UICC cert) | ❌ in practice | needs carrier-signed app or SIM certificate |
| Device Owner via DPM (`Dhizuku`-style) | ⚠️ but useless here | DPM gives device-admin powers, **not** telephony permissions |
| `adb` shell identity (uid 2000) | ✅ | the only viable route: shell is granted `MODIFY_PHONE_STATE` (verified `granted=true` on the A53) |
| root | ✅ | excluded by the brief |

So a single APK cannot avoid *an ADB bootstrap*. The only question is whether we write/fork the small part
(the ADB client + our helper) or the large part (Shizuku's server, starter, manager bindings, `rish`,
UserService plumbing).

---

## 2. Measured facts from the A53 (2026-12-23)

| Fact | Evidence |
|---|---|
| adbd's wireless listener is reachable from the device itself on loopback | `toybox nc -w 2 127.0.0.1 38711` → `rc=0` |
| adbd listens on all interfaces (incl. loopback) as uid 2000 | `/proc/net/tcp6`: `…:9737` (=38711) state `0A` (LISTEN), uid `2000` |
| Two transports coexist (USB + TCP) | `adb devices -l` shows `RZCTB0HMQ5L` and `adb-RZCTB0HMQ5L-En8xbF._adb-tls-connect._tcp` |
| Wireless debugging is a settings toggle a privileged caller can flip | `adb shell settings put global adb_wifi_enabled 1` (was `0`; now on) |
| No static port property to read | `getprop service.adb.tls.port` empty; port is random (38711) and advertised over mDNS |
| mDNS advertises the connect/pair endpoints | `adb mdns services` → `_adb-tls-connect._tcp 192.168.100.12:38711` |
| A process launched as shell from our own APK dex works | our probes ran `CLASSPATH=…/probe.dex app_process …` as uid 2000 throughout Phase 0–3 |
| Shizuku does **not** register a platform service | `service list` has no `shizuku` entry; it hands its binder to apps through a ContentProvider |
| Shizuku already embeds an ADB client | APK ships `libadb.so` (90 KB), `librish.so`, `libshizuku.so`, `assets/rish_shizuku.dex` |

That last two rows are the whole argument for B: Shizuku does exactly what Approach B proposes, then adds a
manager UI, an authorization system and a UserService framework on top.

---

## 3. Approach A — embedded Shizuku

### What it is, concretely

From the installed APK and `github.com/RikkaApps/Shizuku` (Apache-2.0):

| Piece | Role | Size / form |
|---|---|---|
| `libadb.so` | Shizuku's own ADB protocol client (pairing + TLS + shell) | 90 KB × 4 ABIs |
| `starter/` (`shizuku_starter`) | connects to adbd, launches the server as shell | module + native glue |
| `server/` (`shizuku_server`, Kotlin) | holds the shell identity, runs UserServices | part of a 1.75 MB dex |
| `manager/` | UI + authorization + provider that hands the binder to client apps | Kotlin/AndroidX |
| `rish/` | an **arbitrary remote shell** (`rish`) for end users | extra attack surface |
| AIDL surface | `IShizukuService`, `IRemoteProcess`, `IShizukuApplication`, UserService plumbing | several AIDL files |

Binder hand-off (measured/confirmed): the server is **not** in `ServiceManager`. It passes `IShizukuService`
to the manager app in an Intent extra (`shizuku.privileged.api.intent.extra.BINDER`), and the manager's
`ShizukuManagerProvider` re-serves it to authorized apps under `shizuku.manager.permission.MANAGER`.

### What embedding would really involve

1. Fork 6 Gradle modules (`api`, `common`, `provider`, `server`, `server-shared`, `starter`) plus the `shell`
   and `rish` parts we do **not** want.
2. Patch package-name and authority constants that are baked in (`moe.shizuku.privileged.api`,
   `…permission.MANAGER`), because the server and provider assume the manager's identity.
3. Rebuild Shizuku's authorization model from scratch — the manager is *the* security boundary; with it gone,
   "who may use my shell identity" becomes our problem. The framework also drags in
   `dev.rikka.tools.refine` + hidden-API stub generation, i.e. a build-time dependency on private Android
   interfaces.
4. Ship and maintain that fork against Android 17 changes (see §5), with our own understanding of code we did
   not write.

**Licensing:** Apache-2.0. Redistribution is permitted with the licence text, NOTICE and a statement of
changes; the Shizuku name/logo must not be used to imply endorsement. Legally fine — the cost is maintenance,
not law.

**Net gain over Approach B: none.** The bootstrap (`libadb` + wireless debugging + pairing) is *inside*
Approach A too; we would still need the user to enable wireless debugging and pair. We would simply be
carrying a heavier, less auditable version of the same mechanism.

---

## 4. Approach B — native ADB bootstrapper

### Flow

```mermaid
sequenceDiagram
    participant U as User
    participant N as NetMode
    participant A as adbd (wireless debugging)
    participant H as NetMode helper (uid 2000)

    U->>N: enable Wireless debugging, tap Pair
    N->>A: pair (SPAKE2 + 6-digit code) → client key trusted
    N->>A: connect (TLS)
    N->>A: shell: CLASSPATH=<base.apk> app_process … HelperMain
    A->>H: spawn as shell (uid 2000)
    H->>N: bind INetService (only read/write/info)
    N->>H: getAllowedNetworkTypes / setAllowedNetworkTypes
    H-->>N: mask (readback verification unchanged)
```

### What it needs

| Need | Reality |
|---|---|
| ADB protocol incl. SPAKE2 pairing | solved: `libadb-android` 3.1.1 (Muntashir Al-Islam, maintained, 428★), dual-licensed **GPL-3.0-or-later OR Apache-2.0** → usable under Apache-2.0. Deps: `bcprov-jdk15to18`, `spake2-java`, optionally conscrypt |
| Port discovery | mDNS browse `_adb-tls-connect._tcp` / `_adb-tls-pairing._tcp`, with **manual port entry** as a guaranteed fallback (the port is visible in Settings → Wireless debugging). No static property exists |
| Re-pair after reboot | not needed: the paired key persists; only the port changes |
| Launch the helper | `app_process` with our APK as classpath — verified on this device in Phase 0–3 |
| IPC app ⇄ helper | binder handed over in an Intent extra (Shizuku's own technique, measured above) or TCP loopback + token |
| `INTERNET` permission | **technically unavoidable**: the ADB transport is TLS over a TCP socket to `127.0.0.1:<port>` (or the Wi-Fi IP). No unix-socket route is usable by an app (`/dev/socket/adbd` is a restricted socket) |
| APK size | `libadb` + BouncyCastle + SPAKE2 (+ conscrypt if we skip the hidden-API bypass). Release/R8 estimate **≈1.5–3 MB** on top of today's 212 KB; exact number only after a PoC build |
| Samsung | expected identical to Shizuku: shell keeps `MODIFY_PHONE_STATE` (verified) and wireless debugging is a stock toggle |
| OnePlus / ColorOS | **no bypass**: permission monitoring trims the *shell* permission set, and the ADB transport is irrelevant to which permissions adb holds. Same probe, same guidance, same limitation |

### Security posture (why this stays honest)

* The helper exposes **three** operations — read mask, write mask, service info — the same `INetService` we
  already ship. No shell, no `rish`, no `IRemoteProcess`, no file access.
* NetMode itself holds the ADB client, so the "who may use shell" question has exactly one answer: our own app.
  We can additionally protect the internal binder with a signature-level permission.
* Authorization remains OS-mediated: the user pairs with a code that Android generates and displays; we cannot
  self-authorize, and we never ask for root.
* The one new permission is `INTERNET`. To keep that honest we can commit to loopback-only use (no network
  code paths, no DNS, no remote hosts) and document it — but the permission itself cannot be dropped.

---

## 5. The two real risks for both approaches

1. **Port randomization + reboot.** Wireless debugging keeps its paired key but changes port on every toggle
   and reboot. mDNS discovery handles it; manual entry is the fallback. Since 0.4.9 a boot receiver restarts
   the keep-ready foreground service, which relaunches the helper once the user turns Wireless debugging back
   on (the app never turns it on). Measured on the A53 (Android 16): see
   `docs/a53-acceptance-0.4.9.md`. The OnePlus 12 (OxygenOS 16 / Android 17) path remains hardware-unverified.
2. **Android 17 local-network permission.** From `targetSdk` 37 ("Bun"), `NsdManager` browsing requires
   `ACCESS_LOCAL_NETWORK`, otherwise only services chosen through a system UI picker are resolvable. Mitigation
   is already in the design: manual port entry keeps working without mDNS.

---

## 6. Comparison

| Criterion | Embedded Shizuku (A) | Native ADB bootstrapper (B) |
|---|---|---|
| **Single APK** | Yes, but a fork of 6 modules | Yes — our app + one small library |
| **Initial setup** | Enable Wireless debugging → pair (same as B), or root | Enable Wireless debugging → pair once with code; mDNS or manual port |
| **Reboot recovery** | Server process must be restarted; embedding *could* auto-restart it, same work as B | Helper must be relaunched; boot receiver + mDNS can plausibly automate it (unverified) |
| **Security** | Must re-create Shizuku's authorization layer or expose shell to anything that can reach our provider; `rish`/`IRemoteProcess` surface to strip | One binder, three methods, one consumer (us). Authorization stays OS-mediated (pairing code) |
| **APK size** | ≈2.5 MB Shizuku-equivalent (1.75 MB dex + native libs) on top of NetMode | ≈1.5–3 MB (libadb + BC + SPAKE2); measurable in the PoC |
| **Maintenance** | Fork of a Kotlin/server project using hidden APIs and a refine plugin; every Android release is our problem twice (upstream + our patches) | One dependency we can update, plus ~400 lines of glue; hidden APIs limited to launching `app_process` |
| **Samsung compatibility** | Works today (Shizuku runs on the A53) | Expected identical (same adb, same shell uid); to be verified in the PoC |
| **OnePlus compatibility** | Works only with permission monitoring handled (Shizuku's documented requirement) | Identical: *the OEM trims shell permissions, not the transport* — embedding ADB does not bypass it |
| **Root needed** | No | No |
| **New permissions** | none beyond Shizuku's own provider plumbing | `INTERNET` (loopback ADB transport) |
| **Reversibility** | Hard to unwind later | Backend is one interface; Shizuku support can stay as a fallback |

---

## 7. Recommendation

**Build Approach B, keep the existing backends.**

```
NetworkModeManager ──> INetService ──┬─> ShizukuBackend      (today, if Shizuku is installed)
   (unchanged engine,                 ├─> NativeBridgeBackend (new: our own helper over adb)
    unchanged verification)           └─> (none) → honest "unavailable" + system-settings fallback
```

* The engine, readback verification, baseline safety and tile logic do not change — they already talk to
  `INetService`.
* NetMode keeps working exactly as it does today for anyone who has Shizuku; the bridge is an additional
  backend chosen at runtime, so nothing that works today can regress.
* The helper reuses the same telephony code (`NetUserService`), only its transport changes.

### PoC scope (separate app id, separate module — NetMode untouched)

`com.hossam.netmode.bridgepoc`, in `E:\dev\netmode-bridge-poc`:

1. Pair with a 6-digit code, then connect (libadb), showing the resolved port from mDNS and manual entry.
2. Launch `HelperMain` from our own APK via `app_process`; prove uid 2000 and `getAllowedNetworkTypesForReason`
   through the helper binder.
3. One real toggle on the A53 with readback, against **sub 1** (the safe SIM), then restore.
4. Measure: APK size, cold-start time to a working helper, behaviour after toggling wireless debugging off/on,
   after a reboot, and after killing the helper.

**Falsifiers I will report honestly if they occur:** adbd refusing an on-device client on One UI 8; the binder
hand-off being blocked by SELinux; or the size landing above ~5 MB.

### Decision needed from you

`INTERNET` becomes unavoidable in this design (TLS to the local adbd port). The brief says "no INTERNET unless
technically unavoidable" — this is that case. The alternatives are to stay Shizuku-dependent (current state) or
to ship the heavier embedded fork, which still needs adb, still needs wireless debugging, and still does not
bypass OEM permission monitoring.

---

## 12. PoC results (measured after this research was written)

The isolated PoC (`E:\dev\netmode-bridge-poc`, `com.hossam.netmode.bridgepoc`) confirmed the recommendation and
produced three findings that change the plan. Full detail: `netmode-bridge-poc/docs/poc-report.md`.

**Confirmed.** One APK paired with the phone's own adbd (SPAKE2, six-digit code), launched a helper as **uid 2000**,
and switched `sub 1` both directions with readback verification — with **Wi-Fi disabled** and **Wireless debugging
disabled** (`adb_wifi_enabled=0`). The helper also survived an app `force-stop` and re-attached. Release APK 2.76 MB,
**one permission: `INTERNET`**.

**Finding 1 — the binder hand-off is not available.** A uid-2000 `app_process` cannot obtain a `Context` on
Android 16 (`ActivityThread.systemMain()` is refused for non-SYSTEM_UID), so it cannot start an activity to pass an
`IBinder`, and it cannot register a platform service. Shizuku escapes this only because a *second* app (its manager)
sits in the middle, holding a provider. Removing Shizuku therefore means replacing the binder with a
token-authenticated loopback channel carrying the same three operations. That is what the PoC ships.

**Finding 2 — helper survival depends on how the shell is closed.** Helpers launched through the app's own ADB
session were killed when the app dropped that session, despite `setsid` and detached stdio. Backgrounding the launch
with `&` (so the shell exits before adbd tears the session down) fixed it: the helper then survived the disconnect,
Wi-Fi off, Wireless debugging off and app death.

**Finding 2b — one OEM still kills it when Wireless debugging goes off.** On a OnePlus 12 (OxygenOS 16 /
Android 17) the helper dies as soon as Wireless debugging is switched off, so the phone needs it left on, unlike
the A53. The helper now also detaches its stdio from the adb shell right after the READY handshake (closing fds 1
and 2 and pointing `System.out`/`System.err` at `/dev/null`, with stdin already on `/dev/null`), which removes the
last shared resource with the adbd session. Whether that is enough on OxygenOS is unconfirmed; the diagnostics
`service: uid=… pid=…` line tells whether the process is alive or gone the next time it happens. It does not: the OnePlus 12 diagnostics after switching Wireless debugging off read
`helper not answering [ConnectException]`, i.e. the process is gone, so ColorOS sweeps adb-spawned
processes when adbd stops. Since the app cannot prevent an OS kill, it instead listens for adbd's
advertised port (mDNS, as the setup screen already did) while the helper is missing and starts a new one
by itself as soon as the user turns Wireless debugging back on — no Reconnect tap, and still no
turning Wireless debugging on behind the user's back. In 0.4.9 this watcher moved into a low-priority
`specialUse` foreground service (`BridgeKeeperService`), so it also survives the app being closed and is
restarted after boot / in-place update by `BridgeBootReceiver` while the user has keep-ready enabled. The
A53 measurements are in `docs/a53-acceptance-0.4.9.md`; the OnePlus 12 path is still not hardware-tested.

**Finding 3 — reboot recovery cannot be silent.** `adb_wifi_enabled` came back as `0` after a reboot, so after a
restart there is no endpoint to relaunch the helper from until the user turns Wireless debugging on again.
Reconnect after the user re-enables it needs **no re-pairing** (the key persists). Silent recovery would need a
one-time `WRITE_SECURE_SETTINGS` grant — deliberately not requested, and not a product goal. Instead the app
shows a low-priority "waiting for Wireless debugging" notification, and when the user turns the switch on the
keep-ready service relaunches the helper by itself. Away from Wi-Fi, where Wireless debugging cannot be turned
on, `ManualModeActivity` gives OEM-specific Settings paths so the user is not stranded.

**One licence caveat.** `libadb-android` is Apache-2.0-clean, but its transitive `spake2-java` is **LGPL-3.0**, on
the pairing path only. Apache-only would require replacing SPAKE2 or open-sourcing the app.

**Verdict unchanged, with gates:** integrate only after the reboot story, the pairing UX (notification + RemoteInput,
not the PoC's broadcast scaffolding) and the LGPL decision are settled. Keep Shizuku as the production backend until
then.

## 13. Post-PoC implementation update (0.4.9, 2026-12-30)

The gates above were settled in the integrated app: pairing UX uses the notification/reply flow, the SPAKE2
LGPL dependency was replaced with Apache-2.0 BoringSSL, and the helper now has a package-presence lease
instead of an idle timeout (it queries `pm list packages <package>` with fixed arguments every 5 minutes and
exits after two confirmed misses; explicit Stop/Forget is immediate). A user-enabled, low-priority
`specialUse` foreground service (`BridgeKeeperService`) plus `BridgeBootReceiver` handle reconnect when
Wireless debugging returns, and `ManualModeActivity` covers the no-Wi-Fi/no-helper case. It never enables
Wireless debugging, never writes a debugging setting, and adds no root/Shizuku/accessibility path.
The A53 (Android 16) validation is recorded in `docs/a53-acceptance-0.4.9.md`; OnePlus 12 (Android 17)
remains unverified on hardware.
