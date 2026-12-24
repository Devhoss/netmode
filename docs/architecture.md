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
| `NetModeTileService` | QS tile: render real state, one-tap toggle | Tappable in setup states so a tap can open the app instead of doing nothing |
| `MainActivity` | Diagnostics, per-SIM targeting, manual switching, baseline tools, report copy | Plain views; no AndroidX |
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
| Shizuku down / unauthorized / binding / shell refused / read failure | INACTIVE, alert icon, label "NetMode: <reason>" | opens the app with the exact reason |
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

## Threading

All privileged work runs on a single background executor (one in the app process for the activity, one static
executor in the tile service). UI/tile updates are posted to the main looper. No polling; every read is
event-driven (shade open, tap, Shizuku lifecycle, manual refresh).

## Deliberate non-goals

* No OEM adapters: none is justified by evidence so far. Samsung's quirk (stale `preferred_network_mode`
  setting) is handled by never reading that setting, not by an adapter class.
* No root path, no `cmd phone` shell strings, no `settings put` writes (measured cosmetic on One UI 8).
* No background service, no boot receiver, no auto-switching on boot.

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
shell through its own ADB session → the helper serves READ, WRITE, INFO (and STOP) on a loopback socket
authenticated with a helper-minted token and a per-connection HMAC nonce. Details, measurements and
limitations: `docs/integration-report.md`, `docs/security-report.md`, `docs/licensing-report.md`.
