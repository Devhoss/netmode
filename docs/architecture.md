# NetMode architecture (Phase 2 + 3)

One APK, one engine, no OEM control paths. The only device-specific thing in the app is *guidance text*
produced after a probe fails.

```mermaid
flowchart TD
    tile[NetModeTileService<br/>onStartListening / onClick] --> engine
    ui[MainActivity<br/>diagnostics + manual test] --> engine

    engine[NetworkModeManager] --> probe[BackendProbe]
    engine --> subs[Subscriptions<br/>live SIM inventory]
    engine --> base[BaselineStore<br/>SIM-bound snapshots]
    engine --> modes[NetModes<br/>bitmask algebra]
    engine --> ctl[ShizukuController]

    ctl -->|binder| svc[NetUserService<br/>uid 2000]
    svc -->|path 1| phone[platform phone service<br/>explicit subId]
    svc -->|path 2| tm[TelephonyManager<br/>fallback only]
```

## Components

| Component | Responsibility | Notes |
|---|---|---|
| `NetModeTileService` | QS tile: render real state, one-tap toggle | Tappable in setup states: opens the manual Settings guide when a helper is unavailable, or the app with the setup reason when no SIM/telephony is available |
| `MainActivity` | Diagnostics, per-SIM targeting, manual switching, baseline tools, report copy | Plain views; no AndroidX; starts the keep-ready service when automatic reconnect is on |
| `ManualModeActivity` | OEM-aware step-by-step Settings instructions and Settings shortcut | Works without Wi-Fi, root or a helper; never attempts UI automation |
| `BridgeKeeperService` | Low-priority `specialUse` foreground service; watches helper liveness while keep-ready is on | Relaunches the helper when `adbd` advertises a connect port; never enables Wireless debugging; stopped by explicit Stop/Forget |
| `BridgeBootReceiver` | Restarts `BridgeKeeperService` on `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` | Only when keep-ready is on; does not start a helper by itself |
| `NetworkModeManager` | Read → decide → write → verify; baseline capture/restore | The only place that writes |
| `BackendProbe` | Ordered capability test: telephony → SIM → Shizuku running → authorized → bound → privileged read | Guidance appears only if step 6 fails with a permission error |
| `Subscriptions` | Live `SubscriptionInfo` inventory incl. slot, carrier, mcc/mnc | Never cached; drives SIM identity |
| `BaselineStore` | Pre-change mask per subscription, bound to SIM identity | `captureIfNeeded`, `validate`, `reset` |
| `NetModes` | Bitmask algebra and labels | 4G = current minus NR, 5G = current plus NR; no device constants |
| `ShizukuController` | Shizuku binder lifecycle, authorization, UserService binding | Injects no permissions, runs no commands |
| `NetUserService` | Three AIDL methods: read mask, write mask, service info | Narrow by design, see security audit |
| `ReflectiveTelephony` | Platform phone-service call with explicit `subId`, shell-command fallback | Tolerates 3-arg and 5-arg OEM AIDL shapes; on Android 17 hidden-API enforcement blocks the reflective write, so it falls back to `cmd phone set-allowed-network-types-for-users -s <slot> <bitmask>` (see `docs/android-17-write-path.md`) |

## Bitmask policy

```
4G mode   : target = current & ~NR   (+ LTE if nothing else is left)
5G auto   : target = current | NR    (+ LTE)
restore   : target = baseline.mask   (never derived from the current mask)
```

Every other allowed bit (GSM/UMTS/HSPA/HSPA+/LTE_CA/TD_SCDMA/CDMA…) is preserved untouched. No A53-specific
mask exists in the code; the phone's own value is the input.

## State model (three separate facts, never merged)

1. **Preference** — `getAllowedNetworkTypesForReason(REASON_USER)` per subscription, read live.
2. **Applied?** — readback equality within a 7 s window after the write. Otherwise `NOT APPLIED`.
3. **Registered technology** — `getDataNetworkType` / `getVoiceNetworkType`, shown only in the app, never used
   to light the tile. A SIM that merely *allows* 5G is never displayed as being on 5G.

## Tile state machine

| Condition | Tile | Tap does |
|---|---|---|
| Probe READY, NR allowed | ACTIVE, 4-bar icon, label "5G auto", subtitle = SIM | toggle to 4G |
| Probe READY, NR absent | INACTIVE, bars+× icon, label "4G", subtitle = SIM | toggle to 5G |
| Busy | "Switching…" | ignored (single-flight guard) |
| Helper unavailable or another probe/read failure | INACTIVE, alert icon, label "Manual switch", subtitle "Tap for phone Settings" | opens `ManualModeActivity` with the exact reason and OEM steps |
| No telephony / no active SIM | UNAVAILABLE, alert icon | — (nothing actionable) |

Binding is waited on for up to 2.5 s inside `onClick`/`refresh` so the first tap after a cold start switches
instead of bouncing to the app.

### Why the tile cannot promise instant external sync

Android publishes **no** broadcast for "allowed network types changed". Consequences, stated honestly:

* Opening the shade (`onStartListening`) re-reads live state — correct at that moment.
* The activity re-reads in `onResume`, so returning to it never shows a stale mask.
* Our own writes refresh the tile immediately after verification.
* A change made *elsewhere* (Samsung Settings, another app, the modem falling back by itself) will not move
  the tile until the next `onStartListening` or until NetMode performs its next read. No polling loop is used
  to paper over this; doing so would cost battery for a cosmetic refresh.

## Failure handling

| Failure | Behaviour |
|---|---|
| Shizuku not running | Tile + app report it; switching refused; authorization kept for later |
| Shizuku dies mid-session | Binder-dead listener clears the backend; tile flips to alert; no crash, no stale state |
| Shizuku restarted | Sticky binder-received listener re-binds; next read succeeds |
| Shell lacks `MODIFY_PHONE_STATE` | Probe reports it; OEM guidance (and its side effects) shown; no write attempted |
| Read returns 0 | Refused: a target is never computed from an unusable read |
| Write accepted, readback differs | `NOT APPLIED — service accepted, modem read back …`, tile stays truthful |
| SIM removed / replaced | Baseline identity mismatch → restore refused, re-capture offered |
| No active subscription | Probe stops at `NO_SUBSCRIPTION`; tile shows no-SIM |
| Helper unavailable (no Wi-Fi / Wireless debugging off / OEM kill) | Tile, app and notification state it plainly; `ManualModeActivity` opens OEM Settings steps; keep-ready service waits for Wireless debugging to return when auto reconnect is on |

## Threading

All privileged work runs on a single background executor (one in the app process for the activity, one static
executor in the tile service). UI/tile updates are posted to the main looper. UI reads are event-driven (shade
open, tap, Shizuku lifecycle, manual refresh). The only background polling is `BridgeKeeperService`: while the
user has keep-ready enabled it checks helper liveness every 60 s when alive and every 30 s when missing (plus a
default-network callback and connect-only mDNS discovery), so it can relaunch the helper when a port appears.
An explicit Stop/Forget sets keep-ready off, stops the service and removes the notification.

## Deliberate non-goals

* No OEM adapters: none is justified by evidence so far. Samsung's quirk (stale `preferred_network_mode`
  setting) is handled by never reading that setting, not by an adapter class.
* No root path, no arbitrary shell, no `settings put` writes (measured cosmetic on One UI 8). The only process
  execs are the fixed Android 17 write fallback (`cmd phone set-allowed-network-types-for-users`) and the fixed
  package-presence lease (`/system/bin/pm list packages <package>`); see `docs/security-audit.md`.
* No auto-switching on boot or network change. The only background component is the user-enabled keep-ready
  foreground service (`BridgeKeeperService`), restarted by `BridgeBootReceiver` after boot/update. It never
  enables Wireless debugging and never writes a network mode: it only relaunches the helper when `adbd`
  advertises a connect port. Explicit Stop/Forget disables it until the next user-driven Connect.

---

## 0.2-bridge: the privileged layer is now pluggable

The engine (`NetworkModeManager`) is unchanged in behaviour and now depends on `NetBackend` instead of a
concrete `ShizukuController`:

```
NetworkModeManager ──> NetBackend (interface)
                        ├── Backends            priority: native → shizuku → none; re-evaluated per call
                        │     ├── NativeBridgeBackend  (this app's own helper over ADB, uid 2000)
                        │     └── ShizukuController    (optional fallback, uid 2000 via Shizuku)
```

Both backends expose the same `INetService`, so the tile, diagnostics, baseline handling and the
readback-verification loop are identical whichever one serves a request. `Backends.state()` names the active
one and the diagnostics block prints it (`backend : native · …`).

The native path in one line: pair once over Wireless debugging → the app launches `BridgeHelperMain` as
shell through its own ADB session → the helper serves READ, WRITE, INFO, PING and STOP on a loopback socket
authenticated with a helper-minted token and a per-connection HMAC nonce. Details, measurements and
limitations: `docs/integration-report.md`, `docs/security-report.md`, `docs/licensing-report.md`.

## 0.4.9 — no-root hardening and manual fallback

* **Helper lifetime is a package-presence lease, not an idle timeout.** The launch command passes the package
  name (validated `[A-Za-z0-9._]+`); once every 5 minutes the helper runs the fixed command
  `/system/bin/pm list packages <package>` (no shell, no arbitrary arguments). A definitive "absent" increments
  a miss counter; two misses exit the helper (typically 5–10 minutes after uninstall while the device is awake;
  device sleep can delay the check). A failed query is ignored, so a broken check never kills a working helper.
  `BridgeProtocol.API` is 3; stale lower-API helpers are stopped before relaunch.
* **Keep-ready foreground service.** `BridgeKeeperService` uses `FOREGROUND_SERVICE_SPECIAL_USE` with a
  low-importance ongoing notification (`bridge_keeper`). While `keep_ready` is on, it detects a missing helper
  and relaunches it when mDNS or a network change reveals `adbd`'s connect port. It never writes debugging
  settings or enables Wireless debugging.
* **Boot/update recovery.** `BridgeBootReceiver` restarts the keep-ready service on `BOOT_COMPLETED` and
  `MY_PACKAGE_REPLACED` when `keep_ready` is on. After a reboot the helper still has to wait for the user to
  turn Wireless debugging on; no new pairing is needed.
* **Explicit Stop/Forget.** *Stop helper and automatic reconnect* sets `keep_ready=false` under the backend
  lock, sends STOP, stops the service and removes the notification; background relaunch is refused until the
  next successful user-driven Connect in `SetupActivity`. Forget does the same, then wipes the pairing/key.
* **Manual fallback.** `ManualModeActivity` gives Samsung / OnePlus / generic Settings paths, opens phone
  Settings without automation, reports Wi-Fi and automatic-reconnect state, and is reachable from the tile,
  the app warning card, setup and Advanced. Nothing claims to read or verify a manual change.
* **Verification:** see `docs/a53-acceptance-0.4.9.md` (A53 / Android 16 results; OnePlus 12 remains
  hardware-unverified).
