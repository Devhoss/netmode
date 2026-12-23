# Test NetMode on a OnePlus 13 (OxygenOS 16) — instructions for the test run

Nothing in NetMode is OnePlus-specific, but the shell identity, the Wireless debugging screen and OxygenOS
background handling are all unknown on that device, so it stays **unverified** until this pass is done on
the phone itself.

APK: NetMode 0.2-bridge (`com.hossam.netmode`), sha256 as printed with the build.

## 1. Install

1. Copy the APK to the phone and open it. Allow "install unknown apps" for the file manager if asked.
2. Open NetMode. Nothing privileged works yet — that is expected.

## 2. Pair the bridge (once)

1. In NetMode, tap **Bridge: set Wireless debugging port** … you can skip this until step 5.
2. Tap **Bridge: pair this phone (once)**. A notification "Looking for the pairing port…" appears.
3. Open **Settings → Developer options → Wireless debugging** and switch it **on** (NetMode never turns it
   on for you, and never will).
4. Tap **Pair device with pairing code**. A six-digit code and a port appear.
5. Pull down the notification shade: **"Enter the pairing code" → Enter code → type the six digits → Send**.
   The Settings dialog can stay in front the whole time.
6. Wait for the "Paired" notification. If it says "Pairing rejected", the code expired: reopen the dialog
   and repeat. Note the port shown next to the code (e.g. `192.168.1.20:37123`) — you need it next.

## 3. Start the helper

1. Back in NetMode: **Bridge: set Wireless debugging port** → type the port from step 6 → Save.
   (Or skip it: the app usually picks the port up by itself while it is watching.)
2. Tap **Bridge: start helper**. The status line changes to `Ready · <SIM>` and the report shows
   `backend : native · Native bridge: ready (uid 2000, channel …)`.
3. If it says "adbd refused the connection": Wireless debugging went off. Turn it back on and retry.

## 4. The actual test — please record what you see

| # | Action | Expected |
|---|---|---|
| 1 | Tap **Apply 5G auto (NR on)** | report shows `before …` `target …|NR` `after …|NR` and `APPLIED & VERIFIED BY READBACK` |
| 2 | Tap **Apply 4G mode (NR off)** | same, without `NR` in `after` |
| 3 | Tap **Restore original preference** | `ALREADY IN REQUESTED MODE` or a verified restore |
| 4 | Add the Quick Settings tile (edit the shade → drag NetMode out) and tap it | it toggles between 4G and 5G auto and the label matches reality |
| 5 | Turn **Wi-Fi off** (keep Wireless debugging as it is), then toggle again | still works — this is the case the bridge exists for |
| 6 | Turn **Wireless debugging off**, then toggle again | still works; the helper is a local process |
| 7 | Tap **Bridge: stop helper**, then **Bridge: start helper** (Wireless debugging on) | the second start succeeds with a new channel |
| 8 | Reboot the phone, then try to toggle | it must say a backend is missing, **not** silently fail. Re-enable Wireless debugging, start the helper; **no new pairing code** should be needed |
| 9 | If you have Shizuku installed and running | with the bridge stopped, the report should show `backend : shizuku` and the same two directions should work |

Please send back: the **Copy report** text after steps 1–2 and 8, plus a note for anything that behaved
differently, especially:

* whether OxygenOS's Developer options hides or renames "Pair device with pairing code";
* whether the six-digit notification flow worked, and whether the shade looked normal;
* whether OxygenOS killed the helper while the screen was off (try a toggle after 10 minutes idle);
* whether the QS tile can be added and whether its label updates.

## 5. If it fails

* `SHELL_MISSING_PERMISSION` / "shell lacks MODIFY_PHONE_STATE" — OxygenOS restricts the shell identity.
  That is a platform decision NetMode cannot bypass; the report will say so. Nothing to fix on your side.
* `adbd refused the connection` — Wireless debugging is off, or the pairing was removed
  (Settings → Wireless debugging → Paired devices).
* Anything else: the report block is the useful artefact. It contains no phone numbers, IMEI or IMSI.

## Uninstall / clean up

Settings → Wireless debugging → **Paired devices** → `NetMode` → Forget, then in NetMode tap
**Bridge: forget key and token**, then uninstall. Turning Wireless debugging off afterwards closes the
port entirely.
