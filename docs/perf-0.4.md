# NetMode 0.4.0 — resource and battery check (Samsung A53 5G)

Measured 2026-12-24 with the release build installed and connected (helper running as `shell`,
uid 2000). Phone plugged in on USB, so drain in mAh cannot be isolated; CPU time and memory are the
hard numbers, and the idle CPU check is the reliable battery signal.

## Memory

| Process | PSS | RSS |
| --- | --- | --- |
| `com.hossam.netmode` (app, idle after use) | 57.7 MB | 116 MB |
| `com.hossam.netmode` (after heavy UI use) | 63.8 MB | 122 MB |
| `app_process` (the helper, uid 2000) | — | 55–58 MB |

The app's PSS is mostly the two crypto libraries it already had to load (Bouncy Castle for the ADB
certificate, Conscrypt for TLS to adbd) plus the 4 MB APK; nothing new was added for 0.4.0 except the
icons (~180 KB on disk).

## CPU, idle

Screen off for 180 s, no interaction:

| Process | CPU time before | CPU time after | Delta | Average |
| --- | --- | --- | --- | --- |
| app `com.hossam.netmode` | 136+115 jiffies | 140+119 | 0.08 s | ~0.04 % of one core |
| helper `app_process` | 333+161 | 334+161 | 0.01 s | ~0.006 % |

So in steady state both processes sleep; the only wake-up is the 4-second probe while the app's home
screen is actually in front (it stops on `onPause`), and `onStartListening` of the tile when the shade
opens. Neither keeps a wakelock.

## CPU, active use

Over a 5-minute window that included opening the app, switching modes, screenshots and reinstalls:

- helper `app_process`: 0.7 % of one core
- app: 0 %

Battery stats for the app's uid since install (covers all the 0.4.0 testing, so not an everyday run):
`Total cpu time: u=2m41s s=1m3s`, `Total running: 1h18m`, screen-off CPU 0.415 mAh-equivalent. No
alarm or job wakes, no wakelocks of ours beyond the pairing notification's.

## Notes for a fair drain number

Unplugging and letting the phone sit would give a mAh figure. With USB charging attached, the charge
counter rose during the test even though NetMode used almost no CPU. Do this on the phone if a number
is wanted: let it sit unplugged for an hour with the helper running, then compare `dumpsys battery`
level against a second hour with the helper stopped.
