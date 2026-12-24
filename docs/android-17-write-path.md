# The write path on Android 17

## What happened

On a OnePlus 12 (CPH2583, OxygenOS 16 / Android 17, API 37) the app's own native bridge came up
normally and the read side worked:

```
backend : native · Native bridge: ready (uid 2000, channel 42845)
probe   : READY — shell uid 2000, preference readable   (0xdfbff, "5G allowed")
```

Every write failed, in both directions:

```
lastError = java.lang.NoSuchMethodException: setAllowedNetworkTypesForReason
UI        = FAILED — RemoteException: IllegalStateException: java.lang.NoSuchMethodException:
            setAllowedNetworkTypesForReason
```

The AOSP 17 `ITelephony.aidl` still declares
`boolean setAllowedNetworkTypesForReason(int subId, int reason, long allowedNetworkTypes)`, and the
same code works on the Samsung A53 (Android 16). The signature is not the problem: ART's non-SDK
interface enforcement reports a blocked reflective call as `NoSuchMethodException(<method name>)`,
and on Android 17 the setter is blocked while `getAllowedNetworkTypesForReason` is not. That is
exactly the split we saw — probe and read fine, write throws.

## What the app does now

`ReflectiveTelephony.setAllowedNetworkTypes` keeps the reflective call as the first attempt (it is
the path proven on Android 16) and, when it is rejected as a missing method, falls back to the
framework's own shell entry point, the same one `adb shell cmd phone` uses:

```
/system/bin/cmd phone set-allowed-network-types-for-users -s <slot> <bitmask as a binary string>
```

That command is handled inside the phone process (`TelephonyShellCommand`), gated by
`checkShellUid()` — the helper is uid 2000, so it qualifies — and it ends in the very same
`ITelephony.setAllowedNetworkTypesForReason(subId, REASON_USER, bitmask)` call. It takes a
*logical slot* (0-based SIM slot, which the phone process maps to a subId) rather than a subId, so
the slot now travels with the write: `INetService.setAllowedNetworkTypes(subId, slot, reason, types)`
→ `WRITE <subId> <mask> <slot>` on the helper channel. `SubscriptionInfo.simSlotIndex` supplies it,
read fresh on every switch like the mask itself.

The bitmask argument is `Long.parseLong(text, 2)` on the framework side, hence `Long.toBinaryString`.

The write is still accepted only if the readback agrees: the verification loop in
`NetworkModeManager` is unchanged, so a fallback that the platform refused shows up as a failed
verify, not as a silent success.

## Diagnostics

When both paths fail the message carries both outcomes, e.g.

```
the phone service refused the change (reflection: setAllowedNetworkTypesForReason;
cmd phone: set-allowed-network-types-for-users: No valid NETWORK_TYPES_BITMASK)
```

## A helper left over from an earlier build

The write request grew a field, so a helper process still running from an earlier APK cannot parse
it. Rather than let that surface as a confusing failure after an in-place update, the helper now
reports a protocol level in `INFO` (`api=2`) and the app refuses a helper whose level it does not
recognise: the home screen shows the orange "Reconnect needed" card, and Reconnect starts a helper
from the installed build. The write path also maps the raw `ERR usage WRITE` reply to the same
advice, in case an older helper is reached before the probe notices.

## Verified

- Samsung SM-A536E (Android 16): 0.4.4 switches 4G Only ↔ 5G Auto both ways with the reflective path,
  readback confirmed on both.
- OnePlus 12 (Android 17): the fallback has not been confirmed on the device yet; the diagnostics
  above are what a failure there will report.
