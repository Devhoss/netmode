# PoC cleanup report — 0.3.0

Date: 2026-12-23. Device: Samsung SM-A536E (`RZCTB0HMQ5L`).

The proof-of-concept bridge app and its on-device leftovers are gone. The production app, its pairing
identity and its preferences were not touched.

## Done

| Item | Action | Verification |
| --- | --- | --- |
| `com.hossam.netmode.bridgepoc` app | uninstalled with `adb uninstall` | `pm list packages \| grep -i netmode` returns only `com.hossam.netmode` |
| PoC helper processes | none running | `ps -A` shows no `BridgeHelperMain` / `app_process` helper |
| `/data/local/tmp/probe.dex`, `read.dex`, `set.dex`, `sig.dex` | deleted | directory listing after deletion |
| `/data/local/tmp/helper.log` (contained `HELPER_UID=2000`, `READY port=41315`) | deleted | directory listing after deletion |
| PoC APKs in temp distribution folders | none found | searched `~/.capy/work`, `E:\dev`, `Downloads`, `Desktop` |
| Production app | left installed, updated in place to 0.3.0 (`versionCode` 4) | `dumpsys package com.hossam.netmode` |
| Production pairing, prefs, Shizuku backend | untouched | home screen still reports the paired state and the same target SIM |

- Settings → Developer options → Wireless debugging → Paired devices entry `netmode-bridge-poc`
  (three stale rows had accumulated from the PoC pairing rounds): each removed with the row's
  **Forget** action. Samsung's list only refreshes when Wireless debugging is toggled off and on, so
  the removals were confirmed after a toggle. The list now shows `Hossa@ANONYMOUS` (this PC's ADB key)
  and `NetMode` only. The production `NetMode` entry was left untouched.

## Kept on purpose

- `E:\dev\netmode-bridge-poc` — PoC source, `third_party/` (BoringSSL pinned at
  `ddb2ca4b48fca9a1c468d83dc513b837331843ac`, `fetch-deps.sh`, `build-native.sh`), and its
  `docs/` (PoC report, licensing, security, notices, migration, acceptance). Kept as provenance and
  rollback reference until the production integration is independently validated.
- `~/.capy/work/netmode-0.1-phase1.apk` — rollback copy of the first release.
- Unrelated files in `/data/local/tmp` (`prefs_*.xml`, `tapkey_prefs.xml`, `study.sh`, ...) belong to
  other work and were not touched.
