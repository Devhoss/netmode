# Phase 0 — Feasibility & Implementation Plan
## Universal 4G / 5G Quick Settings Toggle (Samsung Galaxy A53 5G + OnePlus 13)

**Status:** Phase 0 complete. Switching mechanism **verified on real hardware** (Galaxy A53 5G, One UI 8 / Android 16).
OnePlus 13 support is **designed for, not yet verified** — see §7 for the acceptance protocol.

---

## 1. Verdict

| Question | Answer | Confidence |
|---|---|---|
| Can a third-party app change the modem's allowed network types without root? | **Yes**, on the A53 today, through the shell (`adb`) identity | Measured |
| Is Shizuku enough to get that identity? | **Yes** — a Shizuku **UserService** runs as uid 2000, which is what I used for the test | Measured (same uid, same call path) |
| Does One UI / Samsung block or virtualise the API? | **No**, but its own settings store does *not* reflect the change (see §4.3) | Measured |
| Will the same binary work on the OnePlus 13? | **Very likely** — same AOSP telephony API, same ColorOS-family base with working prior art | Unverified until acceptance test |
| Is one universal APK achievable? | **Yes.** No OEM-specific code is needed for the core switch | Design |

**Therefore: proceed. No root. No OEM fork. One APK.** The one thing we may still need per-OEM is *setup guidance*
(OxygenOS "Permission monitoring"), which is data, not code.

---

## 2. The mechanism, and why it is the only sane one

Android exposes exactly one public way to change which radio technologies the modem may use per subscription:

```java
TelephonyManager tm = telephonyManager.createForSubscriptionId(subId);
long before = tm.getAllowedNetworkTypesForReason(ALLOWED_NETWORK_TYPES_REASON_USER); // API 33+
tm.setAllowedNetworkTypesForReason(ALLOWED_NETWORK_TYPES_REASON_USER, bitmask);      // API 33+
```

Documented permission requirement (AOSP javadoc, `TelephonyManager.java`):

> Requires permission: `MODIFY_PHONE_STATE` **or** that the calling app has carrier privileges.

* `MODIFY_PHONE_STATE` is `signature|privileged` → a normal app can never hold it. Carrier privileges need a
  carrier-signed app or a UICC certificate → not distributable.
* The shell uid (2000) on the A53 **does** hold `MODIFY_PHONE_STATE`. That is the entire trick, and Shizuku hands it to us
  legitimately through ADB.

### Why a Shizuku *UserService* and not `ShizukuBinderWrapper`

`ShizukuBinderWrapper` + `ITelephony.Stub` compiled into our APK is the "obvious" approach and it is **dangerous here**:
transaction codes are positional, and the AIDL differs per OEM/version. Measured on the A53:

```
Samsung One UI 8 / Android 16:  setAllowedNetworkTypesForReason(int, int, long)          ← 3 args
AOSP Android 16:                setAllowedNetworkTypesForReason(int, int, long, String, String)  ← 5 args
```

An app built against the 5-arg stub calling a 3-arg service reuses a transaction slot that belongs to a *different*
method. A UserService sidesteps this completely: our code runs **inside a process that uses the device's own framework
classes**, so we call plain public `TelephonyManager` and the binding is always native to that device. It also means no
hidden-API bypass tricks, and no `cmd phone` shell-string fragility (see §4.4).

### Why not `settings put global preferred_network_mode*`

**Measured on the A53: writing that setting is cosmetic.** It persists and the Settings UI reads it back, but the modem
is untouched. Recorded evidence:

```
settings put global preferred_network_mode1 11   →  setting reads back 11
allowed types for sub 1                            →  UNCHANGED (0x4d387, NR-less set already)
```

So a `Settings`-based fallback would be a **false success indicator** — precisely what the brief forbids. The setting is
useful only as forensic evidence that something else (the OEM UI) changed the mode.

---

## 3. Measured evidence on the Galaxy A53 5G

Device: `SM-A536E`, Samsung, Android 16 / SDK 36, `BP2A.250605.031.A3.A536EXXSPGZK2`, CSC `UAE`, dual SIM
(SIM1 = `we`, SIM2 = `etisalat egypt`, default data subscription = sub 2).

All tests executed with the **shell identity (uid 2000)** via `app_process`, i.e. exactly the identity a Shizuku
UserService receives.

### 3.1 Capability probing

```
com.android.shell granted permissions (dumpsys package com.android.shell):
  android.permission.MODIFY_PHONE_STATE: granted=true
  android.permission.READ_PRIVILEGED_PHONE_STATE: granted=true
  android.permission.WRITE_SECURE_SETTINGS: granted=true
```

### 3.2 Read path (per SIM, correct subId handling)

```
defaultDataSubId = 2,  active subscription ids = [2, 1]
sub 2  allowed(REASON_USER) = GPRS|EDGE|UMTS|HSDPA|HSUPA|HSPA|LTE|HSPA+|GSM|LTE_CA|NR   (0xcd387)   ← "5G auto"
sub 1  allowed(REASON_USER) = GPRS|EDGE|UMTS|HSDPA|HSUPA|HSPA|LTE|HSPA+|GSM|LTE_CA      (0x4d387)   ← "4G"
```

Note this is a real-world gift: the phone already had SIM1 in the 4G state, set through One UI. Our written value for
"4G mode" is **byte-identical** to what Samsung's own UI produced. That is the strongest available validation that our
bitmask model matches the OEM's intent.

### 3.3 Write path — both directions, with readback and restore

```
target sub 2, original  = 0xcd387 (…|LTE_CA|NR)
setAllowedNetworkTypesForReason(sub 2, REASON_USER, 0x4d387)  →  result = true
  readback after 2.5 s  = 0x4d387                              <== APPLIED
setAllowedNetworkTypesForReason(sub 2, REASON_USER, 0xcd387)  →  result = true
  readback after 2.0 s  = 0xcd387                              <== RESTORED
```

No SecurityException, no OEM guard, no delay beyond ~2 s. Original state was restored; the phone was left as found.

### 3.4 What the A53 can and cannot prove

* The A53 is currently camped on **LTE band 3**, `isNrAvailable = false`, `isEnDcAvailable = false` at the serving cell.
  `ril.5g_rf = 1` and `ril.enabled_5g_rf = 1`, so the hardware is enabled — there is no NR coverage here to attach to.
* Consequence: on this device we can prove **preference changes and readback**. We cannot prove "the status bar now says
  5G", because the network would not give us NR either way. Any 5G *registration* claim must come from a device in
  coverage (the OnePlus owner, ideally).

### 3.5 Samsung behaviour notes that shape the app

1. `settings global preferred_network_mode1/2` does **not** follow API changes (still `26,9` after our write).
   → Never use it as the source of truth. Truth = `getAllowedNetworkTypesForReason`.
2. `cmd phone set-allowed-network-types-for-users <bitmask>` **fails** on this build for every encoding I tried
   (`4096`, `36868`, `316295`, `0x1000`, `LTE`, `LTE|GSM|UMTS`): `No valid NETWORK_TYPES_BITMASK`; with a leading
   subId it returns `failed` and logs `setAllowedNetworkTypesForReason: Invalid subscriptionId:-1`.
   → The `cmd phone` path is version-fragile and undocumented. Use it only as a diagnostic probe.
3. Dual-SIM is properly partitioned: per-sub reads and writes work, and changing one SIM does not touch the other.
   Default target = default data subscription (sub 2 here), user-overridable.

---

## 4. OnePlus 13 research (external target)

### 4.1 Device / OS baseline

| Item | Value |
|---|---|
| Model | OnePlus 13 (`CPH2655` global/US-class, `CPH2649` IN, etc.) |
| SoC | Qualcomm Snapdragon 8 Elite (`SM8750`, platform `sun`) |
| OS | OxygenOS 16 on Android 16 (e.g. `CPH2655_16.0.10.501(EX01)`), OxygenOS 16.1+ newer |
| Base | ColorOS — i.e. **Oppo telephony stack on a Qualcomm RIL**, not Exynos/Samsung |
| SIM | Dual nano-SIM (region-dependent eSIM), dual-standby |

### 4.2 What transfers and what does not

* **Transfers:** the AOSP `TelephonyManager` allowed-network-types API is Qualcomm-generic AOSP code, not Samsung code.
  Nothing in our implementation depends on One UI. The bitmask constants are AOSP constants.
* **Does not transfer:** the *setup path*. Shizuku on ColorOS-family builds has a documented limitation that Samsung does
  not have.
* **Unknowns that only the device can answer:** whether shell is granted `MODIFY_PHONE_STATE` on OxygenOS 16; the exact
  `ITelephony` AIDL shape (irrelevant with a UserService, which is one reason that design was chosen); eSIM vs pSIM
  subscription ids; whether the OEM re-writes the bitmask after a reboot.

### 4.3 Shizuku on ColorOS / OxygenOS — the real risk

Official Shizuku setup guide, section *"the permission of adb is limited"*:

> **ColorOS (OPPO & OnePlus)** — Disable "Permission monitoring" in "Developer options".

This matters directly to us: when permission monitoring is active, the **shell permission set is trimmed**, and a
trimmed shell can lose `MODIFY_PHONE_STATE` — the one permission the whole design rests on. So on the OnePlus, "Shizuku
is running" is *not* sufficient; the shell must still be privileged when our app runs.

The guidance is also **stale for OxygenOS 16**: the entry moved or was renamed. Field reports:

* Shizuku issue #1224 comment, OnePlus 13R / OxygenOS 16: *"the old docs/workaround saying to disable Developer options →
  Permission monitoring did not apply because that setting was not present"*. The working setting was elsewhere in
  Developer options.
* ColorOS 16/17 and OxygenOS 16.1+: the switch appears as **"Disable system optimisation"** (or still "Disable
  permission monitoring" on older builds), and it **only shows when the phone's language is English**.

→ Our app must not just say "enable Shizuku". It must run a **live capability probe** (attempt the read, report the exact
result) and show OEM-specific guidance keyed off `Build.MANUFACTURER`/OEM version text, which is *data*, not
code-path branching.

### 4.4 Prior art (all of it Shizuku + this same API)

* `PanteraGS/netswitch` — **ColorOS 16** (OPPO Find X9 Pro), widget + QS tile, calls
  `setAllowedNetworkTypesForReason` through Shizuku. Closest proof that the ColorOS family permits this call.
* `m4dm4x100/5G-switch-` — QS tile via `Shizuku.newProcess("cmd phone …")`; author explicitly warns the command "varies
  by Android version and manufacturer", targets SIM slot 0 only, and admits the tile "remembers the last requested mode
  rather than independently reading back the modem's actual mode". Exactly the failure mode we refuse to ship.
* `Dhangofa/NetToggle` — Samsung One UI / Android 16 notes about Shizuku binder state and QS tile state refresh after
  the app is swiped from recents. Useful for Phase 3 hardening.
* `Abhi-ram-init/networktoggle` — same "never claim a switch happened until verified by hardware" principle.

---

## 5. Compatibility matrix

Legend: ✅ verified on hardware · 🟡 expected, designed for, needs the device · ⚪ unknown · ❌ not possible

| Capability | Galaxy A53 5G (One UI 8 / A16) | OnePlus 13 (OxygenOS 16 / A16) |
|---|---|---|
| Read allowed network types per SIM | ✅ (0xcd387 / 0x4d387 measured) | 🟡 AOSP API |
| Write 4G mode (NR removed, legacy kept) | ✅ applied in ~2.5 s | 🟡 |
| Write 5G auto (NR allowed) | ✅ applied in ~2 s | 🟡 |
| Per-SIM targeting without touching the other SIM | ✅ | 🟡 dual-SIM understood; eSIM ids to confirm |
| Shell holds `MODIFY_PHONE_STATE` | ✅ `granted=true` | ⚪ **gates everything** — probed at runtime |
| Shizuku UserService (shell uid) | ✅ same uid as test rig | 🟡 Shizuku 13.x on OOS 16 |
| OEM blocks `setAllowedNetworkTypesForReason` | ✅ not blocked | 🟡 ColorOS prior art says not blocked |
| OEM "Permission monitoring" restriction | ✅ not present | ⚠️ **present** — must be disabled; renamed on OOS 16 |
| `cmd phone …` shell path | ❌ rejected by build | ⚪ |
| `settings preferred_network_mode` reflects change | ❌ cosmetic (measured) | ⚪ assume cosmetic |
| NR registration observable | ⚠️ no NR coverage at test cell | 🟡 best place to prove it |
| Requires root | ❌ never | ❌ never |

---

## 6. Architecture (one APK, two backends, honest reporting)

```
QuickSettingsTileService ─┐
                          ├─> NetworkModeManager ──> BackendSelector ──┬─> ShizukuBackend ──(binder)──> NetUserService (uid 2000)
MainActivity (diagnostics)┘        │                                    └─> NativeBackend (will fail honestly)
                                   ├─> TelephonyStateReader  (preference + registered RAT + nrState)
                                   ├─> SubscriptionManagerHelper (which SIM, default data sub)
                                   ├─> CapabilityDetector    (device, OEM, API, modem capability constant)
                                   └─> PreferenceStore        (original bitmask per subId, for restore)
```

Modules named in the brief, mapped to what we actually need:

| Brief | Implementation |
|---|---|
| `QuickSettingsTileService` | Phase 3 — one tap, three states (4G / 5G auto / error), never optimistic |
| `NetworkModeManager` | Phase 2 — orchestrates read → apply → verify → persist |
| `DeviceCapabilityDetector` | Phase 2 — `Build.*`, API level, `isRadioInterfaceCapabilitySupported(CAPABILITY_USES_ALLOWED_NETWORK_TYPES_BITMASK)`, Shizuku state, live shell-permission probe |
| `SubscriptionManager` | Phase 2 — `SubscriptionManager.getActiveSubscriptionInfoList()`, default data sub, per-SIM selection |
| `ShizukuManager` | Phase 2 — binder lifecycle, permission request, UserService binding, death handling |
| `NetworkControlBackend` | Phase 2 — interface: `id()`, `isAvailable()`, `apply(subId, types)` → `Result(applied, readback, reason)` |
| `SamsungAdapter` / `OnePlusAdapter` | **Not planned.** No measured need. OEM differences are surfaced as *guidance text* and *capability flags*, not code branches. Revisit only if the OnePlus acceptance test proves a genuine divergence. |
| `SettingsFallback` | Deep-link to the OEM's own network-mode screen + explicit "unsupported here" reporting. Never a settings write pretending to be a switch. |

### State model (the brief's core requirement)

Three **separate** pieces of state, never conflated:

1. **Requested preference** — `getAllowedNetworkTypesForReason(REASON_USER)` per sub. Persisted snapshot of the original
   value, so "Restore original" is always one tap.
2. **Applied?** — readback equality *after* the write plus a bounded re-read (the A53 applied within ~2 s). If readback
   ≠ requested → status `FAILED`, tile shows an error, never success.
3. **Actually registered technology** — `ServiceState` / `TelephonyManager.getDataNetworkType(subId)` plus `nrState`
   from `dumpsys`-equivalent data. Shown as a separate "Registered: LTE / NR / …" line, and "5G allowed" is never
   rendered as "5G active".

Extras the A53 data forced into the design:

* The OEM settings store (`preferred_network_mode*`) is **not** read anywhere. 
* After OUR write, One UI's own "Network mode" screen may show a stale label. The app must say so, so the user does not
  conclude the write failed when it did not.

---

## 7. Phase plan

| Phase | Scope | Exit criteria |
|---|---|---|
| **0** ✅ | Research, hardware-verified mechanism, this document | Mechanism applied + read back + restored on A53 |
| **1** (next) | Minimal PoC: capability screen, read state, one-button 4G and 5G apply through Shizuku UserService, readback verdict | On A53: both directions applied and verified, survives Shizuku stop/restart, UI never lies |
| **2** | `NetworkModeManager` + backend selection + original-preference store + per-SIM targeting + reboot-safe behaviour | Same results through the engine API; unsupported paths reported as unsupported, not failed silently |
| **3** | QS tile: three states, transitional state, error state, refresh on `Shizuku` death and on network change, no polling | Tile reflects truth within ~1 s of a change made anywhere (tile, app, system UI) |
| **4** | Minimal UI: preference, registered tech, SIM picker, backend + permission status, Shizuku setup help, manual test | APK ≤ ~2 MB, no background service, no network permission |
| **5** | OnePlus 13 acceptance (`docs/oneplus-13-acceptance.md`): diagnostics export, both switching directions, reboot + Shizuku restart | Owner's report shows both directions `APPLIED` + `VERIFIED`, or an exact documented blocker |

Guiding rule for every phase: **the UI may only claim what the readback proved.**

---

## 8. Risks and mitigations

| # | Risk | Impact | Mitigation |
|---|---|---|---|
| R1 | Shell loses `MODIFY_PHONE_STATE` on another OEM (permission monitoring / trimmed shell) | Switch impossible there | Live probe at runtime; explicit "shell lacks MODIFY_PHONE_STATE" diagnosis + OEM setup guidance; never a false success |
| R2 | OEM silently ignores the write (returns true, no change) | User thinks it worked | Mandatory readback verify + explicit `FAILED (not applied by modem)` state; restore offer |
| R3 | Modem restart briefly drops data on switch | User surprise | Confirm-once, show transitional state, auto-revert if verification fails |
| R4 | Samsung's Settings UI shows a stale label after our write | Confusing | App states the discrepancy explicitly |
| R5 | No NR coverage at the A53 test cell | Cannot prove registration | Prove preference on A53; prove registration on the OnePlus (or A53 in a 5G area) |
| R6 | Dual-SIM: writing the wrong sub changes the wrong line | Real-world harm | Explicit sub selection; default = default data sub; never "all SIMs" |
| R7 | Bitmask semantics differ per OEM modem (e.g. LTE_CA bit) | Wrong fallback set | Build sets from AOSP constants; verify readback equals request; keep "4G" = *all legacy minus NR* rather than an OEM literal |
| R8 | Shizuku dies after reboot (unavoidable, by Shizuku design) | Tile stops working | Detect, degrade to "open settings" fallback, one-line fix hint; never a crash loop |
| R9 | QS tile state stale after process death (known in prior art, incl. One UI) | Misleading icon | Re-read from telephony on every `onStartListening`, no cached assumption |

---

## 9. Permissions, and what we deliberately do not take

| Permission / capability | Why |
|---|---|
| `READ_PHONE_STATE` | Read subscription ids, RAT, service state |
| `moe.shizuku.manager.permission.API_V23` | Required by the Shizuku API provider |
| Shizuku authorization (user tap) | Runs the UserService as shell |
| — | **No** `INTERNET`, **no** accounts, **no** analytics, **no** background service, **no** accessibility service, **no** root |

Diagnostics deliberately exclude phone numbers, IMSI/ICCID/IMEI, and any free-text. Manufacturer, model, API level,
OEM build string, subscription count, per-SIM `subId`, bitmask values and radio tech only.

---

## 10. What the OnePlus owner runs

See `docs/oneplus-13-acceptance.md`. In short: install APK → install + start Shizuku (wireless debugging) → disable
OEM permission monitoring → copy the app's diagnostic block → run 4G test → run 5G test → paste the two results back.
Everything is a click; nothing needs a computer.

---

## 11. Phase 1 addendum — verified inside the real app (Galaxy A53 5G)

Everything above was measured with a standalone `app_process` rig. Phase 1 then reproduced it through the
actual application: `MainActivity` → `NetworkModeManager` → Shizuku `UserService` (uid 2000) → phone service.
Evidence: `docs/screenshots/phase1-a53-verified.png`.

Sequence executed on the device, all self-consistent in the app's own report:

| Step | Result |
|---|---|
| Read, SIM 1 (sub 2, `we`) | `5G allowed · 0xcd387` |
| Read, SIM 2 (sub 1, `etisalat`) | `4G (NR disabled) · 0x4d387` |
| Apply 4G mode on sub 2 | `0xcd387 → 0x4d387`, **APPLIED & VERIFIED BY READBACK** |
| Apply 5G auto on sub 2 | `0x4d387 → 0xcd387`, **APPLIED & VERIFIED BY READBACK** |
| Original preference saved | `0xcd387` captured before the first write |
| Kill `shizuku_server` | app reports `Shizuku: not running`, `shellUid: -1`, switching refused, no crash |
| Restart Shizuku, relaunch | backend re-binds automatically, state re-read correctly |
| Restore original | `0x4d387 → 0xcd387`, **APPLIED & VERIFIED BY READBACK** |
| SIM 2 untouched throughout | `0x4d387` before and after — writes stayed on the selected subscription |

### Two real defects Phase 1 caught (both were honesty bugs, not switch bugs)

1. **`TelephonyManager` on a UserService Context returned `0`** (`NETWORK_TYPE_BITMASK_UNKNOWN`) instead of the
   real bitmask, while the platform phone service with an explicit `subId` returned the correct value. A naive
   implementation would have written `0 | NR` and *changed the customer's network mode based on a wrong read*.
   Fix: the backend now calls the platform phone service with an explicit subscription id first, uses
   `TelephonyManager` only as fallback, and **refuses to compute a target from a non-positive read**.
2. **Misleading cause text**: with Shizuku down, a `SecurityException` from the app's own process was reported
   as "shell lacks MODIFY_PHONE_STATE". Fix: the report now distinguishes "needs the Shizuku backend (app
   process lacks the permission)" from "the shell identity lacks the permission on this build" — the second is
   the OxygenOS symptom we must be able to recognise from the OnePlus owner's screenshot.

Both are recorded here because they show the readback discipline working: the app could have shown a green
"5G on" state in either case and it did not.

### Still unproven (needs the OnePlus 13, or the A53 in NR coverage)

* Whether an applied preference produces an actual NR registration — the A53's serving cell reports
  `isNrAvailable=false`, so the phone cannot register on 5G here regardless of preference.
* Everything in the OnePlus column of §5.
