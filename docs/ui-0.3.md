# NetMode 0.3 — UI overview

The 0.3 redesign replaces the diagnostic button column with three screens for a non-technical user.
The engine underneath (`NetworkModeManager`, backends, pairing, HMAC channel, SIM isolation,
baselines, readback) is unchanged; only the presentation and the tile wording changed.

## Screens and navigation

```
Home (MainActivity)
 ├─ Setup flow (SetupActivity)        only when the backend is not usable yet
 └─ Advanced (AdvancedActivity)       diagnostics, recovery, connection controls
```

- **Home** is a single scroll: header with a status chip, the connection-mode selector, the live
  "Right now" card, a SIM selector (only when the phone has more than one active SIM), the setup card
  when needed, and a footer link to Advanced.
- **Setup** is a three-step walkthrough (turn on Wireless debugging → pair → connect) with the
  system Settings screen opened for the user and the pairing code collected from a notification.
- **Advanced** groups everything technical: restore original preference, save current as original,
  forget the original, stop helper, Shizuku authorization, forget pairing, system network settings,
  and the diagnostics block with Copy.

## Home components

| Component | Behaviour |
| --- | --- |
| Status chip | `Connected` (green), `Setup needed` (amber), `Switching…` (blue). Reflects the probe, not a cached mask. |
| Connection mode selector | One two-option control: **4G Only** / **5G Auto**. The selected option is filled; tapping the other one applies it immediately. No separate Apply buttons. |
| Options while working | The tapped option reads `Switching…` and the control ignores further taps until the readback finishes. |
| Description line | Explains the selected mode in plain words, or says setup is needed. |
| Result line | After a switch: `4G Only is on now.` / `5G Auto is on now.` in green, or the phone's refusal in red. |
| Right now card | Two rows: **Connected to** (the live registered network, e.g. `4G LTE`, `5G`, `No connection`) and **Mode allowed** (the allowed-network preference: `4G Only`, `5G Auto`, `Legacy only`). The two are never merged. |
| Mismatch note | When 5G is allowed but the phone is registered on 4G: "5G is allowed, but the phone is connected on 4G. Your carrier decides which network it registers on." |
| SIM card | Appears only with two or more SIMs; chip per SIM, selected one filled. Changing it changes the target SIM and re-reads state. |
| Setup card | Shows `Finish setup` (never paired), `Reconnect after restart` (paired, Wireless debugging off), `No SIM card found`, or `This phone has no mobile network`. One button opens the setup flow, plus an expandable "Why is this needed?" paragraph. |
| Footer | `Advanced & diagnostics ›` and the version. |

## States

| State | Header chip | Selector | Other |
| --- | --- | --- | --- |
| Ready | Connected | Shows the real preference selected | Right now populated |
| Switching | Switching… | Tapped option shows `Switching…`, not tappable | — |
| Setup needed (never paired) | Setup needed | Nothing selected, description says setup is needed | Setup card with `Set up` |
| Reconnect after restart / Wireless debugging off | Setup needed | As above | Setup card with `Reconnect` and the restart explanation |
| Binding in progress | Setup needed | As above | Setup card shows `Connecting…` for the first two probes, then the button |
| No SIM / no telephony | Setup needed | As above | Setup card with the matching explanation |

## Theming and accessibility

- Light and dark palettes are chosen from the system night mode (`Palette.of`), Material 3 colour
  roles: background, surface, primary/container, success, warning, error.
- Rounded cards (24 dp), one filled control per choice, generous 44 dp+ touch targets, text
  13.5–15 sp body and 11 sp small-caps section labels.
- Content is laid out with window insets so nothing sits under the status bar or gesture bar; system
  bar icons follow the theme (dark icons on light).
- The screen is only rebuilt when the state actually changes (a state signature gates `render()`),
  so TalkBack focus is not lost every refresh. Every control has a `contentDescription` stating its
  state ("4G Only, selected") and semantic selected state.
- No new permissions; no dependency added (the look is built from platform views).

## Quick Settings tile

Labels now match the app wording: `4G Only`, `5G Auto`, `Switching…`, `Setup needed` (subtitle
carries the short reason). Setup-needed states stay tappable and open the app.

## Code map

- `ui/Palette.java` — the two colour sets.
- `ui/Ui.java` — dp, rounded shapes, ripples, buttons, insets, system bars.
- `MainActivity.java` — home.
- `ui/SetupActivity.java` — guided setup.
- `ui/AdvancedActivity.java` — advanced and diagnostics.
- `tile/NetModeTileService.java` — label wording only.
