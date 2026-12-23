# OnePlus 13 acceptance test — NetMode Phase 2/3

You are testing **NetMode**, an app that switches a phone between **4G mode** (5G/NR disabled, 4G/3G/2G kept)
and **5G auto** (NR allowed) from one Quick Settings tile. It is developed and verified on a Samsung Galaxy
A53 5G; your OnePlus 13 is the first phone from a different manufacturer, so your run is the part that shows
it is not Samsung-only.

No root, no account, no internet permission, nothing collected about you.

**Important:** do **not** pre-emptively change developer settings. The app runs a real capability probe and
will tell you if — and only if — an OEM setting is actually in the way. Step 6 explains exactly what that
setting does before you touch it.

---

## 1. Install (about 3 minutes)

1. **NetMode** — open the `NetMode-*.apk`. Allow installs from that source when asked, then open the app.
2. **Shizuku** — from Google Play (`moe.shizuku.privileged.api`) or <https://shizuku.rikka.app/download/>.
   Open it once.
3. **Developer options** — Settings → About device → tap *Version* 7 times.
4. **Wireless debugging** — Settings → System → Developer options → *Wireless debugging* → on.
5. **Start Shizuku** — open Shizuku → *Start via wireless debugging* → allow the notification → *Pairing* →
   "Pair device with pairing code" → type the 6-digit code into Shizuku's notification → back in Shizuku tap
   **Start** and wait for "Shizuku is running".
6. **Authorize** — open NetMode → allow the *Phone* permission → tap **Authorize in Shizuku** → **Always
   allow**.
7. **Add the tile** — pull down the shade, tap the pencil/edit icon, drag **4G / 5G** into the active tiles.

## 2. Send me the diagnostic block (before switching anything)

In NetMode tap **Refresh state**, then **Copy report**, and send the text unchanged. It contains the phone
model, Android/OxygenOS build, Shizuku state and shell uid, SIM slots with subscription ids, the current
network preference per SIM, the technology actually registered, and the probe result.

It contains **no** phone number, IMSI, ICCID or IMEI.

The key line is:

```
probe     : READY — shell uid 2000, preference readable
```

If it says `READY`, everything works and you can skip step 6 entirely.

## 3. Test A — 4G mode, from the tile

1. Note what the status bar shows now (5G? LTE?).
2. Open the shade and tap the **4G / 5G** tile once. The tile shows "Switching…" then settles.
3. Open NetMode (tap the tile again if the shade is still open — it only toggles when ready) and check
   `lastResult`: it must say `APPLIED & VERIFIED BY READBACK`.
4. Copy the report again and send it.

Expected: the target line loses `NR`, readback matches, the phone re-registers on LTE. The tile becomes
unlit with the bars-and-× icon.

## 4. Test B — 5G auto, from the tile

1. Tap the tile again.
2. `lastResult` must again say `APPLIED & VERIFIED BY READBACK`, this time with `NR` back in the target.
3. Tell me whether a 5G icon appeared and whether it stayed, and roughly how long the data gap was.

## 5. Test C — the mode the app must never lie about

With 5G auto applied, go to Settings → Mobile network → SIM → *Preferred network type* and pick 4G, then
**without touching NetMode** reopen the shade. Tell me what the tile shows. (It re-reads on shade open, so it
should already show 4G; if it does not, that is a real finding and it is exactly what I want the exact
timing for.)

Then put the phone back: NetMode → **Restore original preference**.

## 6. Only if the probe fails

If `probe` says `SHELL_MISSING_PERMISSION`, this phone's `adb` identity is not allowed to change network
settings. On ColorOS/OxygenOS that is caused by **permission monitoring**, which trims the permission set
given to `adb`.

The setting to turn off is:

* Settings → System → Developer options → **Permission monitoring** (older builds), **or**
* **Disable system optimisation** on OxygenOS 16/16.1+ (and it only appears while the phone's language is
  **English** — Settings → System → Languages).

**What that switch does, before you change it:** it allows tools running over `adb` to grant and revoke app
permissions without an on-screen prompt. Turning it off removes that protection. It grants no root, installs
nothing, and gives NetMode no permission by itself.

Recommendation: turn it off only for the duration of this test, then turn it back on. A permission already
granted stays granted, and NetMode needs nothing from it except the network-settings capability of the shell.

After changing it: reboot, start Shizuku again, tap **Refresh state** — the probe should now be `READY`.

Do not change unrelated developer options: only a shell-permission problem needs a setting, and the app
reports that case by name.

## 7. Send back

```
Phone        : (from the report)
OS           : (Android + OxygenOS build)
Shizuku      : running? uid reported?
probe        : READY / SHELL_MISSING_PERMISSION / other line
Test A (4G)  : verdict + target/after lines
Test B (5G)  : verdict + target/after lines
Test C       : what the tile showed after the system-settings change
Status bar   : changed 5G↔LTE? yes/no/unknown
Data gap     : seconds, if any
Restore      : verdict line
Anything else: free text
```

## 8. If something looks wrong

* Tile shows **"NetMode: Shizuku not running"** → start Shizuku again (it must be restarted after every
  reboot; that is a Shizuku limitation, not a NetMode bug).
* Tile shows **"NetMode: Shizuku not authorized"** → open NetMode → *Authorize in Shizuku*.
* `NOT APPLIED — service accepted, modem read back …` → the OEM modem refused that direction; that is a real
  result, send it.
* Nothing works but the app runs → NetMode → **Open system network mode**, and tell me what entries OxygenOS
  offers there. Some builds hide the 5G/4G choice entirely, which is useful to know.
