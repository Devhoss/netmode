# A53 acceptance results — Phase 2 + 3

Device: Samsung Galaxy A53 5G (`SM-A536E`), One UI 8 / Android 16 (`BP2A.250605.031.A3.A536EXXSPGZK2`),
dual SIM — sub 2 = `we` (mcc/mnc 60204), sub 1 = `etisalat` (60203). Shizuku 13.6.0 (adb mode, uid 2000).
Date: 2026-12-23. All values read from the device, not from logs of intent.

## 1. The 4G-only SIM (requested additional test)

`sub 1` (`etisalat`) started this session at `0x4d387` — NR **absent**, i.e. the case where a naive
implementation that seeds "5G auto" from a remembered mask would fail.

| # | Action | Before | Target | After | Verdict |
|---|---|---|---|---|---|
| 1 | Read existing preference | — | — | `0x4d387` (LTE/GSM/UMTS/HSPA family, no NR) | read OK |
| 2 | Apply 5G auto | `0x4d387` | `0xcd387` | `0xcd387` | **APPLIED & VERIFIED BY READBACK** |
| 3 | Apply 4G | `0xcd387` | `0x4d387` | `0x4d387` | **APPLIED & VERIFIED BY READBACK** |
| 4 | Restore original | `0x4d387` | `0x4d387` (baseline) | `0x4d387` | **ALREADY IN REQUESTED MODE** |

Step 2 is the direct answer to the concern: the baseline for that SIM was captured as `0x4d387` (NR-free),
and enabling NR still produced `0xcd387`. The 5G-auto path is `current | NR`, independent of any stored mask.

Evidence: `docs/screenshots/app-report.png` (shows SIM 1/sub 1 target, baseline `0x4d387`, both verdicts).

## 2. Snapshot safety (SIM replacement guard)

| Step | Result |
|---|---|
| Baseline identity tampered to simulate a different card (`1\|etisalat\|60203` → `…\|99999`) | report shows `baseline : … · SIM_REPLACED` |
| Tap **Restore original preference** | **REFUSED**: "baseline belongs to a different SIM in that slot; use Re-capture baseline" — no write performed |
| Tap **Re-capture baseline now** | baseline rewritten with the current identity, validity back to `OK` |

## 3. Quick Settings tile

Tile added through the system (it appears as the first tile in the shade). One UI 8's compact grid is
icon-only, so state is carried by the icon *and* the lit/unlit background:

| State | Tile | Verified |
|---|---|---|
| 4G (NR absent) | bars + ×, unlit | screenshot `tile-4g.png` |
| 5G auto (NR allowed) | four bars, lit | screenshot `tile-5g.png` |
| Setup needed (Shizuku down) | alert ring, unlit, label "NetMode: Shizuku not running" | screenshot `tile-setup.png`, captured **after** killing `shizuku_server` while the shade was closed |

Functional sequence:

| # | Action | Result |
|---|---|---|
| 1 | Tap tile, sub 1 at `0x4d387` | sub 1 → `0xcd387`, sub 2 unchanged (`0x4d387`), tile flipped to lit |
| 2 | Tap tile again | sub 1 → `0x4d387`, tile flipped back |
| 3 | Kill `shizuku_server`, open shade | tile shows alert state — **no stale "4G" claim** |
| 4 | Restart Shizuku, open shade | tile re-reads and shows the true 4G state (binder re-bound inside the 2.5 s grace) |
| 5 | Tap tile | sub 1 → `0xcd387` again, verified by independent readback |

## 4. Defects found and fixed during this phase

1. **Tile bounced to the app on first tap** — the probe ran while the Shizuku UserService was still binding and
   treated `SERVICE_NOT_BOUND` as "not supported". Fixed with a bounded (2.5 s) bind wait in both `onClick`
   and `refresh`.
2. **`STATE_UNAVAILABLE` swallowed taps** — the intended "tap for setup" escape hatch could never fire, because
   Android does not deliver clicks to unavailable tiles. Setup-needing states are now `STATE_INACTIVE` with an
   alert icon; only "no SIM / no telephony" stays unavailable.
3. **Activity could show a stale mask** — resuming it from background did not re-read, so a change made
   elsewhere (or the tile's own earlier write) could be displayed as the current state. Fixed: the activity
   now re-reads in `onResume`. This was caught by an apparent mismatch between the app report and an
   independent binder read; the binder was right and the screen was stale.
4. **Report view ate scroll gestures** (`setTextIsSelectable`) — the buttons above it became unreachable.
   Replaced by a **Copy report** button.

## 5. Device state at the end

Both SIMs were returned to the exact masks present at session start:

```
sub 1 (etisalat) = 0x4d387   (4G, NR absent — as found)
sub 2 (we)       = 0xcd387   (5G allowed — as found)
```

Shizuku 13.6.0 and NetMode remain installed on the dev device; Shizuku must be started again after a reboot.

## 6. Not covered here

* NR registration (the serving cell reports `isNrAvailable=false`; the A53 cannot attach to 5G at this location).
* Any OnePlus 13 behaviour — see `docs/oneplus-13-acceptance.md`.
* Behaviour under an eSIM-only configuration, or with a carrier that rewrites the mask server-side.
