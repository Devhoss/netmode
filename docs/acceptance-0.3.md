# NetMode 0.3.0 — acceptance record (Samsung A53 5G, `RZCTB0HMQ5L`)

Build: `dist/netmode-0.4.0.apk` — SHA-256
`aa6c0f23f96cbdcb491a3b08a8748bdcf57d457a459e8a240b9a5347cc944446`, versionCode 7, versionName 0.4.0.
(Icon + splash: concept A "Split Pill", adaptive icon with monochrome layer, Quick Settings glyphs
replaced with the same pill in 4G/5G/setup states, Android 12+ splash on the brand blue.)
Signed with the permanent key (`CN=NetMode, O=Hossam, C=EG`, SHA-256
`5ff14a0b8995e0873e211d74859b192496f17daa86a5ce9bf21a38b112fc74c5`), installed in place over 0.2.1.
Installed `base.apk` hash matches the artifact. Permissions unchanged: READ_PHONE_STATE, INTERNET,
POST_NOTIFICATIONS, `moe.shizuku.manager.permission.API_V23`.

## UI states

| State | How it was reached | Result |
| --- | --- | --- |
| Setup needed · never paired | not exercised on this phone (already paired); covered by the setup screen with `Set up` | text reviewed in code |
| Setup needed · Reconnect after restart | helper not answering after restart | amber card "Reconnect after restart", `Reconnect` button, "Why is this needed?" expander |
| Setup flow | `Reconnect` → Setup screen | three steps, `Paired ✓`, `Open Developer options` opened Developer options, `Connect` found the port via mDNS and started the helper → "NetMode is ready." |
| Connected | `Done` back to home | green `Connected` chip, selector shows the real preference, Right now populated |
| Switching | tap the other option | tapped option shows `Switching…`, control ignores further taps |
| 4G Only | started state for SIM 2 | `4G Only` selected, "Connected to 4G LTE", "Mode allowed 4G Only" |
| 5G Auto | tap `5G Auto` on SIM 2 | "5G Auto is on now." (readback verified); "Mode allowed 5G Auto"; mismatch note "5G is allowed, but the phone is connected on 4G…" |
| 4G Only again | tap `4G Only` on SIM 2 | "4G Only is on now." (readback verified) |
| SIM 1 | tap `SIM 1 · we` chip | shows that SIM's own preference |
| SIM 1 → 5G Auto → 4G Only | tap both options | both verified, then restored |
| Light and dark | system night mode toggled; all three screens captured | both themes readable, status bar icons follow the theme |
| Accessibility | `uiautomator` hierarchy | every control exposes a text/description and state; screen now only redraws on state change, so the UI idles for TalkBack and automation |

## Switching (verified by readback, release build, permanent key)

- SIM 2: 4G Only → 5G Auto → "5G Auto is on now." → Right now `Mode allowed 5G Auto`.
- SIM 2: 5G Auto → 4G Only → "4G Only is on now." → Right now `Mode allowed 4G Only`.
- SIM 1: 4G Only → 5G Auto → "5G Auto is on now." → 5G Auto → 4G Only → "4G Only is on now.".
- Left on: SIM 1 = 4G Only (`0x4d387`), SIM 2 = 5G Auto (`0xcd387`) — the baseline device state.
- Registered network is reported separately from the allowed mode: the phone reports `4G LTE` while
  `5G Auto` is set, and the UI says so instead of pretending 5G is connected.

## Quick Settings tile

- Tile added with `cmd statusbar add-tile`; present as the first tile.
- 5G Auto state: content description `5G allowed on SIM 2 · etisalat`, subtitle `SIM 2 · etisalat`.
- Tile tap → `4G, NR disabled on SIM 2 · etisalat` (switch reflected in the tile and in the app).
- Tile tap again → `5G allowed on SIM 2 · etisalat`.
- Tile labels updated to `4G Only` / `5G Auto` / `Switching…` / `Setup needed` (with the short reason
  as subtitle).

## Setup flow detection

- Developer options on this phone are on: step 1 shows the enabled text and a filled
  `Open Developer options` button that opened Settings → Developer options (confirmed by the screen
  title and the master `On` switch).
- Developer options off path is implemented: the step explains how to unlock it (About phone →
  Software information → tap Build number seven times), offers `Open About phone` and a
  "I've turned it on — check again" link, and flips automatically when the setting changes. Not
  exercised live because turning the phone's Developer options master switch off is a user setting.

## Re-pairing after "Forget pairing" (added after 0.3.0 testing)

The user forgot the pairing and re-paired. Findings and fix:

- Tapping the pairing notification used to open the app. Android closes the Settings
  "Pair device with wireless debugging" window as soon as another app comes to the front, so the
  pairing port died and the code was refused (`ECONNREFUSED`). The old notification copy invited
  exactly that tap.
- Fixed: pairing notifications no longer have a content intent (tapping the body does nothing), only
  one notification is posted when the code is needed (the "looking for the port" card is cancelled, so
  there is no group to expand first), and the text says what to do: title "Type the 6-digit pairing
  code", body "Open this notification, tap Enter code, type the 6 digits Settings shows, Send".
- An in-app "type the code here" field was tried and removed: opening the app closes the Settings
  window too, so it cannot work. Android has no API to pre-open the notification's text field; one tap
  on the action button opens it.
- "Enter the connection port manually" is now shown only after pairing and its dialog says plainly
  that this is the connection port, not the 6-digit pairing code (that dialog never paired anything).
- 0.3.2: after pairing, the code prompt stayed in the shade with the RemoteInput "sending" spinner
  because the receiver never cancelled it. Fixed: the receiver cancels the code prompt on success,
  rejection and failure; status notifications (Paired / rejected) auto-dismiss after 10 s.
- Verified live on 0.3.2: Forget pairing → Set up → Pair this phone → pairing dialog open → notification
  → Enter code → 6 digits → Send → Paired → Connect → "NetMode is ready." → home `Connected`, 5G Auto,
  `Mode allowed 5G Auto`. The registration still reports `4G LTE`.

## Cleanup done in the same pass

- `com.hossam.netmode.bridgepoc` uninstalled; PoC dex files and `helper.log` removed from
  `/data/local/tmp`.
- All three stale `netmode-bridge-poc` entries removed from Wireless debugging → Paired devices; the
  production `NetMode` entry kept.
- Device left with Wireless debugging on, the helper running, and NetMode showing `Connected`.

## Still open / not covered here

- Shizuku fallback: Shizuku 13.6.0 is installed but was not running, so the fallback path was not
  re-exercised in this build (unchanged from 0.2.1).
- OnePlus 13 remains unverified.
- The "request near the 30-minute idle boundary resets the timer" timed run is still not measured
  (only the 30-minute expiry is).
