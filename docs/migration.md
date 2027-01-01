# NetMode — Pairing and Migration Guide

**App:** NetMode 0.4.9 (the same app, package `com.hossam.netmode`) · **Phone tested on:** Samsung Galaxy A53 5G, Android 16, One UI 8; OnePlus 12 remains hardware-unverified
**What changed:** this build talks to your phone over **Wireless debugging** instead of using Shizuku, reconnects by itself when Wireless debugging returns, and gives a manual phone-Settings path when it cannot.
**Who this is for:** anyone setting it up for the first time, and anyone moving back from it.

You do not need to understand Android internals to follow this. Every step is a tap or a type. The whole
setup takes about three minutes, and you only do it once per pairing — not once per launch.

---

## 1. The one-minute version

1. Turn on **Developer options** and **Wireless debugging** on your phone.
2. In NetMode's setup screen tap **Pair this phone**, then open **Pair device with pairing code** in
   Settings. Your phone shows a six-digit code and a number like `192.168.1.24:37105`.
3. Pull down the NetMode notification, tap **Enter code**, type the six digits shown in Settings and tap
   **Send**. Keep the Settings dialog open until it finishes (see §5).
4. Back in NetMode tap **Connect**. Leave **Wireless debugging** switched on while you use the bridge. That is it.

The catch, and it is the only catch: **after every phone restart, Android switches Wireless debugging off.**
Turn it back on yourself and NetMode's keep-ready service reconnects automatically — no new code and no
Reconnect tap. When you are away from Wi-Fi and cannot turn Wireless debugging on, use **Change in phone
Settings** for the manual fallback (see §6).

---

## 2. What "pairing" actually is, and why only once

Android will not let an app or a helper program talk to its debugging interface until the two sides have
exchanged a long random key and each has agreed to trust the other. That exchange is what "pairing" means. It
is the same idea as pairing wireless earbuds: once the trust is recorded, both sides just reconnect.

- **The code is the proof.** Your phone generates a six-digit number, valid for about two minutes and only
  inside that dialog. Passing the correct code to the phone inside those two minutes is how the key gets
  exchanged. Nobody can skip this step, including NetMode.
- **One pairing, not one per session.** The key is stored twice: on the phone, in its list of trusted
  debugging keys, and inside NetMode's private storage. After that, NetMode presents the key and is let in
  without any code.
- **The key survives phone restarts and NetMode restarts.** It does not survive: forgetting the pairing on the
  phone, uninstalling NetMode, or the phone's storage being wiped.
- **Pairing and "being connected" are different things.** Pairing happens once. Connecting happens every time
  the bridge starts, and it only works while Wireless debugging is on.

---

## 3. Before you start

- Your phone's **battery is above about 20%**, so it does not die mid-exchange.
- You are on **Wi-Fi** — Wireless debugging will not stay on over mobile data (One UI asks you to connect to
  Wi-Fi first).
- You can see the phone screen while you use NetMode, because the code appears on the phone.
- NetMode is installed and you have opened it at least once.

---

## 4. Turn on Developer options (skip if already visible in Settings)

1. **Settings → About phone → Software information**.
2. Tap **Build number** seven times. After the third tap a countdown appears; keep tapping.
3. Enter your PIN, pattern or password when asked.
4. Go back to **Settings**. A new **Developer options** entry now sits near the bottom.

You can turn Developer options off again later without losing the pairing, but you must keep it on while you
need Wireless debugging.

---

## 5. Pair, step by step

**1. Switch Wireless debugging on.**

**Settings → Developer options → Wireless debugging** → tap the toggle.

If Android asks *"Allow wireless debugging on this network?"*, tap **Allow**. If your Wi-Fi is a public or
guest network (café, hotel, office guest SSID), the toggle may refuse — use a trusted network.

The screen now shows your phone's IP address and a port, for example `192.168.1.24:34567` (Android picks
a different number each time). **Do not type this
into NetMode.** It is the "connect" port, not the "pair" port, and the two are always different numbers.

**2. Open the pairing dialog.**

Tap **Pair device with pairing code**.

A dialog appears with two things:

- a **six-digit code**, for example `482 913`
- an **IP address & port**, for example `192.168.1.24:37105`

This port is the **pairing port**. It is different from the port on the main Wireless debugging screen, and it
changes every time you open this dialog. That is normal.

**Keep this dialog open.** It is the only place the code exists. Close it and that code stops working; reopening
it gives you a new code and a new port.

**3. Let NetMode pair through its notification.**

In NetMode's setup screen, tap **Pair this phone**. A NetMode notification says it is listening. Keep the
Settings pairing dialog open. NetMode finds the pairing port automatically and its notification changes to
**Enter code**. Pull the notification down, tap **Enter code**, type the six digits (`482913` — spaces do not
matter) and tap **Send**.

If the pairing window does not appear automatically, close and reopen it in Settings and tap **Pair this
phone** again. If the connect port cannot be found after pairing, tap **Enter the connection port manually**
and type the number after the colon shown next to “IP address & Port” on the main Wireless debugging screen —
not the pairing port.

**4. Watch for the result, then Connect.**

Within a few seconds the pairing dialog closes or shows success and the NetMode setup card changes to
**Paired**. Close the Settings dialog, return to NetMode and tap **Connect**. NetMode is ready.

---

## 6. The one rule: Wireless debugging is the door — NetMode never opens it for you

NetMode's helper is started through **Wireless debugging**, and in 0.4.9 a low-priority notification and
keep-ready service keep it recoverable:

- **NetMode cannot switch Wireless debugging on for you, and it will not try.** There is no Android permission
  or API that lets an ordinary app flip that switch — it is a deliberate security boundary. NetMode never
  writes `adb_wifi_enabled` or turns the toggle on.
- **Turn it on after every restart, every system update, and every time Wi-Fi changes.** Android turns it off
  by itself in those cases. Once you turn it back on, NetMode's keep-ready service relaunches the helper by
  itself; you do not need to pair again or tap Reconnect.
- **While it is on, keep it on** for automatic switching. Turning Wireless debugging off does not kill the
  helper on the A53, but OxygenOS/ColorOS (OnePlus 12) is known to kill it; in that case NetMode waits and
  relaunches the helper when you turn Wireless debugging back on.
- **Away from Wi-Fi, Wireless debugging usually cannot be turned on.** Use the manual fallback: from the home
  warning card, tile, setup screen or Advanced, tap **Change in phone Settings** (or **Manual switch** on the
  tile). `ManualModeActivity` shows the Samsung / OnePlus / generic path and opens phone Settings. NetMode
  cannot read or verify a manually chosen mode, and it says so.
- **Stop helper and automatic reconnect** in Advanced stops the helper and the keep-ready service and turns
  off automatic relaunch until your next successful Connect. The helper also exits after NetMode is
  uninstalled (package-presence lease, typically 5–10 minutes while the phone is awake).

Everything else — the key, the pairing, your settings — is remembered. Only the switch itself is not.

---

## 7. How to check it worked

Three signals, in order of reliability. Check all three the first time.

**1. The status line in NetMode.** It should show a connected/paired state and stay there. What matters is
that it is not showing "Not connected", "Offline" or "Waiting for pairing" after a few seconds. (Exact wording
varies by build; the state, not the text, is the test.)

**2. The toggle behaves.** Switch the bridge off and on in NetMode. It should come back to connected by
itself, with no code, no dialog and no error. If it asks for a code again, the pairing did not take — redo §5.

**3. The phone remembers NetMode.** Go to **Settings → Developer options → Wireless debugging → Paired
devices**. NetMode Bridge should be listed there. If it is listed, the phone trusts NetMode and will keep
trusting it until you remove it.

**A good result:** status connected, toggle round-trips without a code, NetMode listed under Paired devices.
**A bad result:** listed in Paired devices but the toggle keeps failing — that is a port or helper problem, not
a pairing problem. See §11.

---

## 8. How to revoke access completely

Do these in this order. The order matters: the phone's trust is separate from the app's stored key, and the
phone's **Paired devices → Forget** alone does not stop a running helper (the helper no longer needs adbd).
Uninstalling alone leaves the phone still ready to trust NetMode's key if it ever appears again.

**1. Stop/forget inside NetMode first** — ends privileged control and automatic relaunch immediately. Open
**NetMode → Advanced & diagnostics** and tap **Stop helper and automatic reconnect** (stops the helper and
the keep-ready service and turns automatic reconnect off) or **Forget pairing on this phone** (also wipes
the app's stored ADB key and token). The pairing entry in Settings is still there until step 2.

**2. Forget the pairing on the phone** — removes the phone's half of the trust:

> **Settings → Developer options → Wireless debugging → Paired devices** → tap **NetMode** (or the entry
> beginning `adb-`) → **Forget** (or the bin/trash icon) → confirm.

**3. Uninstall NetMode.** This wipes the app's private storage. If you skipped step 1, the helper ends itself
through its package-presence lease after about 5–10 minutes while the phone is awake (sleep can delay it);
explicit Stop in step 1 is immediate. If you cleared app storage instead of uninstalling, reboot the phone or
uninstall NetMode to end any helper left behind.

**4. (Old installs only) Uninstall the separate helper app**, if your old setup had one. Current NetMode has
no separate helper app.

**5. Optional nuclear option** — go to **Settings → Developer options** and tap **Revoke USB debugging
authorizations**, then **OK**. This drops *every* debugging key the phone trusts, including a PC you use for
development. Every device has to pair again afterwards.

**6. Optional tidy-up:** switch **Wireless debugging** off, and **Developer options** off, if you do not want
them at all.

**Checking that revocation worked:** reopen **Paired devices** — the entry should be gone — and try the
bridge's toggle. It must fail, and it must fail *asking for a pairing code*, not quietly connecting. A quiet
connection means a key is still somewhere.

---

## 9. Going back to the Shizuku-based build

The old build used Shizuku instead of pairing. To go back:

1. **Revoke first**, in the order in §8 steps 1–5. A leftover pairing is a leftover way into your phone, and
   the old build does not use it.
2. **Uninstall NetMode Bridge.** Do not install the Shizuku build on top of the paired build: the signing
   keys and stored data differ, and a version mismatch on top of an old key store produces confusing failures.
3. **Install the Shizuku-based NetMode APK** (your previous copy — same package name, `com.hossam.netmode.bridgepoc`,
   so a full uninstall first avoids an "app not installed" signature clash).
4. **Install or update the Shizuku app**, if your setup keeps it separate.
5. **Start Shizuku.** Shizuku itself also needs **Wireless debugging** on while it starts: open Shizuku → **Start
   via wireless debugging** → pair using the phone's own dialog exactly as in §5 (Shizuku pairs itself in the
   background), then wait for "Shizuku is running".
6. **Open NetMode and grant it Shizuku permission** when the phone asks.
7. You can switch Wireless debugging off after Shizuku is running, but — as with this build — Android will have
   turned it off after the next restart, and Shizuku will need it on again to restart itself.

**What you get back:** no stored ADB key, no paired entry on the phone, and Shizuku can be stopped from inside
its own app. **What you give up:** Shizuku has to be restarted after each reboot, and the bridge cannot work
while Shizuku is stopped.

---

## 10. What you are giving up by pairing

Say this plainly: **the key NetMode receives at pairing is a full ADB key for your phone.** It is not a limited
permission and it is not scoped to the bridge.

- On the phone, it lives in the same list as the key a laptop gets when you run `adb` on it. Anything that
  holds that key can act as a terminal on your phone — install and uninstall apps, read a great deal of app
  data, take screenshots, simulate taps, change many system settings. It is **not root** and it cannot decrypt
  your locked storage, but it is far stronger than any normal app permission.
- It is stored on the phone (as trust) and inside NetMode's private storage. It never leaves your phone for a
  server; it is not uploaded anywhere by this app.
- The trust on the phone **outlives uninstalling NetMode.** That is exactly why §8 removes it explicitly.
- Anyone who obtains a copy of the key while it is still trusted on the phone can use it without any code,
  from any device on the same network. If there is any chance that happened, do §8 steps 1–2 immediately — stop
  the helper in NetMode first, then forget the phone's entry, which is the thing that gives the key power.

The trade is deliberate: pairing removes the Shizuku middleman and keeps working while the helper runs and the
keep-ready service can reconnect, at the cost of holding something that is as sensitive as a password to your
phone. Treat **Stop helper and automatic reconnect** / **Forget pairing on this phone** and the phone's
**Paired devices** list as the locks, and use both when you want out.

---

## 11. Troubleshooting

| Symptom | What it means | What to do |
|---|---|---|
| **Code rejected** — "wrong code", "pairing failed", or the dialog closes with an error | The code expired (about two minutes), or the code and the port came from different dialog openings | Close the dialog, reopen **Pair device with pairing code**, and copy the *new* code and the *new* port out of the same dialog. Type the six digits without spaces. Check the phone's clock is correct if it keeps failing. |
| **Pairing port not found** — "could not connect", "no service", timeout on the pair step | The pairing port changed, or was typed from the wrong screen; or the phone is on a network that blocks device-to-device traffic (guest Wi-Fi, some routers' "client isolation") | Reopen the pairing dialog and re-read the `IP:port` from **it** — never the port on the Wireless debugging screen. Keep the dialog open while pairing. If it still fails, put both devices on the same normal Wi-Fi network and retry; avoid guest SSIDs. |
| **adbd refused connection** — pairing worked, but the status line says refused/unauthorised | The phone's debugging service is not accepting on that port, usually because Wireless debugging was switched off, the Wi-Fi changed, or the port rotated | Confirm **Wireless debugging** is on and re-read the current port from the main screen. Toggle Wireless debugging off and on to get a fresh port, then reconnect in NetMode. If the phone shows an "Allow debugging?" prompt, accept it. |
| **Helper offline** — app chip says "Helper offline", tile says "Manual switch" | NetMode's keep-ready service is waiting for Wireless debugging, or Wireless debugging is unavailable (no Wi-Fi / it was turned off / OEM killed the helper) | Turn **Wireless debugging** on in Developer options and wait up to a minute; NetMode reconnects by itself without re-pairing. If you are away from Wi-Fi, tap **Change in phone Settings** or **Manual switch** and use the manual steps. If the card says **Automatic reconnect is off**, open Setup and tap **Connect** to turn it back on. Also allow NetMode to run unrestricted in **Settings → Apps → NetMode → Battery** if your OEM sleeps apps aggressively. |
| **Toggle reverts after reboot** — works until restart, then off and will not come back by itself | Expected Android behaviour: Wireless debugging is switched off on every boot, and the port changes with it | Turn **Settings → Developer options → Wireless debugging** back on; the low-priority NetMode notification says when the helper is ready again. NetMode's boot receiver restarts the keep-ready service but never enables Wireless debugging (§6). |
| **Away from Wi-Fi** — away from home / on mobile data and helper is offline | Wireless debugging normally needs Wi-Fi to turn on, so the automatic path cannot reconnect | Use **Change in phone Settings** (home warning card, Setup or Advanced) or the tile's **Manual switch**; `ManualModeActivity` shows the Samsung / OnePlus / generic steps and opens phone Settings. NetMode cannot verify a manual change and says so. |
| **Toggle fails on another OEM's phone** — non-Samsung phone, or a newer One UI than this build targets | Each manufacturer gates Developer options and Wireless debugging differently; some hide the pairing entry, forbid wireless debugging on non-trusted networks, or block background helpers harder | A53 / One UI 8 / Android 16 is hardware-verified for 0.4.9; the OnePlus 12 / OxygenOS 16 / Android 17 target is not hardware-verified yet (see `docs/a53-acceptance-0.4.9.md`). On any phone, find the same three things by name (**Developer options → Wireless debugging → Pair device with pairing code**), allow wireless debugging on the current network, exclude the app from battery optimisation, and if the pairing entry is missing, the OEM has removed it — use the Shizuku build instead (§9). |

**If nothing in the table fits:** revoke everything (§8), then set up again from §5. A clean pairing fixes most
of these, and revoking first costs nothing.
