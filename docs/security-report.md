# NetMode Bridge PoC — Security and Lifecycle Audit

Package: `com.hossam.netmode.bridgepoc` (original PoC audit) — integrated app is `com.hossam.netmode`
Target device: Samsung SM-A536B (Galaxy A53 5G), Android 16 / One UI 8, non-root, uid 2000 (shell) helper
Audit date: 2026-12-23 · Scope: the PoC as implemented (pairing, privileged helper, loopback command channel, manifest, lifecycle)
Method: design review against the stated implementation plus measured behaviour supplied by the team; Android/ADB platform behaviour verified against primary sources (see References). No code was modified, no phone was contacted, and `E:\dev` was not touched during this audit.

> **Update 0.4.9 (2026-12-30).** This document began as the PoC audit. Where it below mentions a 30/45-minute
> idle exit, an uninstall orphan helper, "no foreground service", or the old 4-permission manifest,
> **Addendum 3 at the end supersedes it**: the helper now has a package-presence lease, explicit in-app
> Stop/Forget sends STOP and disables automatic relaunch, a user-enabled low-priority `specialUse` foreground
> service plus boot receiver handle reconnect (never enabling Wireless debugging), and the manifest is listed in
> `docs/security-audit.md`. Measured A53 results are in `docs/a53-acceptance-0.4.9.md`; OnePlus 12 remains
> hardware-unverified.

---

## 1. Executive summary

The design is sound in its core bet: use the device's own `adbd` as the privilege broker, run a short-lived helper at uid 2000, and expose only five verbs over loopback behind a 128-bit token. That removes the second app, the on-device Shizuku-style service, and any shell execution in the privileged path — all real reductions in attack surface.

Three structural facts dominate the risk picture, and none of them are implementation bugs:

1. **Pairing gives the app a full ADB key.** Once paired, the app's RSA-2048 key is in `adb_keys` like any workstation key: no scoping, no per-key capability, no expiry. A leaked private key is a remote shell on the LAN while wireless debugging is on. The only revocation is `Settings → Wireless debugging → Paired devices → Forget`, plus revoking the app's stored key and token.
2. **The helper is a shell process, not a restricted service.** The five-verb protocol limits *the app*; it does not limit *the uid*. Anything that can run an `app_process` at uid 2000 already has full shell. Binder-only hand-off is not impossible in principle, only currently impossible without a second app (measured: `CONTEXT=none`; `ActivityThread.systemMain` refused for non-`SYSTEM_UID`; `ServiceManager.addService` refused for the shell domain).
3. **The helper outlives the app's consent unless the user stops it.** It survives app force-stop (measured) and, on the A53, turning wireless debugging off; on a OnePlus 12 it died when wireless debugging was switched off. As of 0.4.9, explicit in-app **Stop helper and automatic reconnect** / **Forget pairing on this phone** ends the helper immediately and disables automatic relaunch; uninstalling NetMode ends it through a package-presence lease (two confirmed misses, about 5–10 minutes while awake; sleep can delay). System *Paired devices → Forget* alone still does not stop a running helper, so in-app Stop/Forget must come first.

Within the token channel the cryptography is adequate (128-bit token, constant-time compare over the whole line, 512-byte cap, 5-second read timeout, one connection at a time, ephemeral port printed over the authenticated ADB channel). The weaknesses are around *when* the token is disclosed and who is allowed to hold the socket: the token appears in the argv of the `sh -c` launch wrapper (SEC-03), the app has no way to know it is talking to its own helper before it sends the token (SEC-04), and one local app holding a connection locks the helper out of its owner (SEC-05).

Severity roll-up: 1 critical (design-inherent, accepted), 2 high, 6 medium, 6 low, 3 informational. Nothing found requires abandoning the approach; the highest-value fixes are a challenge-response handshake before the token is sent, moving the token out of argv, and a revocation-aware lifetime for the helper.

### Top six risks, ranked

| # | Risk | Why it matters |
|---|------|----------------|
| 1 | App's ADB key is a device-wide shell credential (SEC-01) | Key theft = remote shell; no scoping exists in ADB; revocation is manual and easy to miss |
| 2 | Helper survives force-stop, uninstall and "Forget device" (SEC-02, SEC-07, SEC-09) | Privileged uid-2000 process persists after the user believes they revoked it |
| 3 | Token is visible in the launch wrapper's argv (SEC-03) | Any uid-2000 process or root reads it from `/proc/*/cmdline`; token is a bearer credential |
| 4 | No peer check before the token is transmitted (SEC-04) | A rogue app that binds the port first harvests the token; helper identity is unverified |
| 5 | Single-connection model is a local DoS (SEC-05) | Any installed app can hold the socket and deny the owner control |
| 6 | The uid-2000 authority is far wider than the op set (SEC-08) | The protocol constrains the app, not the process; review must keep it that way |

---

## 2. The system as implemented (baseline for findings)

```
 [app: uid 10xxx]                                    [adbd: uid 2000, root-ish dhcp]
   |  1. generate RSA-2048 + self-signed cert (BouncyCastle), store MODE_PRIVATE
   |  2. SPAKE2 pair with OS pairing server over 127.0.0.1:<pair-port>
   |     (6-digit code typed by user into a RemoteInput reply on our notification)
   v
 libadb-android (TLS to adbd)  --3. shell-->  sh -c "printf '%s\n' TOKEN | CLASSPATH=apk \
                                                 setsid app_process /system/bin \
                                                 com.hossam.netmode.bridgepoc.HelperMain PORT >/dev/null 2>&1 &"
   |                                                   |
   |  4. READY <port> on the ADB shell stdout         v
   |                                          [helper: uid 2000, session leader]
   |  5. TCP 127.0.0.1:<port>  ─────────────────────►  token line -> verbs
   |                                                   READ <subId>
   |                                                   WRITE <subId> <mask>
   |                                                   INFO | PING | STOP
   |                                                   -> ITelephony via "phone" binder
```

Trust boundaries: (B1) app ↔ adbd, TLS + RSA host key, cryptographically strong; (B2) app ↔ helper, unauthenticated TCP on loopback until the token line arrives; (B3) helper ↔ `phone` binder, authenticated by uid 2000 and the platform's own permission checks; (B4) user ↔ app, the pairing code and the notification reply.

Assets: the ADB private key (A1), the helper token (A2), the live privileged channel (A3), the user's allowed-network-types setting (A4), and the ambient authority of uid 2000 (A5).

---

## 3. Findings

Status legend — **Confirmed**: observed by measurement, or fixed by the launch string/manifest as described. **Design-inherent**: cannot be removed without changing the architecture; must be accepted and documented. **Verify**: depends on code that is not observable from the implementation description; check with the recipe in §11 before calling it closed.

| ID | Severity | Issue | Fix | Status |
|----|----------|-------|-----|--------|
| SEC-01 | Critical | The app's pairing key is a full ADB host key in `adb_keys`; compromise yields a shell at uid 2000 for as long as the pairing lasts, over the LAN while wireless debugging is on. No scoping exists. | Treat the key as a device credential: rotate on every revoke, keep wireless debugging off except during provisioning (§10), never export the key off-device, and document the revocation path in-app. | Design-inherent |
| SEC-02 | High | Helper survives app force-stop and is re-attachable by a new app process; on the A53 it also survives system "Forget device", "Revoke authorizations" and turning wireless debugging off (on a OnePlus 12 it died with the toggle). Privileged control persists after the user's system-settings revoke gesture. | 0.4.9: explicit in-app Stop/Forget sends `STOP`, clears the token/port and disables automatic relaunch; a package-presence lease ends the helper after uninstall (two misses of `/system/bin/pm list packages <package>`, ~5–10 min awake; failed checks ignored). Do not key off `adb_wifi_enabled`, because operating with Wireless debugging off is a supported case. Document ordering: in-app Stop/Forget first, then system Paired devices → Forget. | Mitigated in 0.4.9 (system Forget alone still leaves a running helper; helper survives force-stop by design) |
| SEC-03 | High | The token is an argument to the `sh -c` wrapper (`printf '%s\n' <token> \| …`), so it is in that shell's argv — readable by any uid-2000 process and by root, and visible in `ps`. | Do not use a shell wrapper: write the token to the ADB shell's stdin channel and `exec` `app_process` directly, or pass only `SHA-256(token)` and require an HMAC challenge-response. Never echo it in the pairing UI or logs. | Confirmed by construction |
| SEC-04 | Medium | Nothing authenticates the helper before the token is sent. If a rogue app binds the port first, the app connects and hands over the token; `READY <port>` over the ADB channel narrows this but does not prove peer identity. | Make the first exchange a challenge: app sends `INFO <nonce>`, helper replies `INFO uid=2000 <HMAC(token,nonce)>`, and the app refuses to send the token unless both match. Reject fixed/guessed ports entirely. | Verify (gap if `INFO` uid check absent) |
| SEC-05 | Medium | One connection at a time, so any installed app can hold the socket open and lock the owner out (`SEC-05a` DoS), and the pre-auth read path parses attacker-controlled bytes for up to 5 s (`SEC-05b`). | Serve at most two connections with the authenticated one reserved, use a 500 ms deadline for the pre-auth line, and close the listener whenever no authenticated session exists (app reconnects per operation). | Confirmed |
| SEC-06 | Medium | No failed-attempt throttling or lockout. Brute force is infeasible against 128 bits, but an unlimited oracle is unnecessary exposure on a socket every local app can reach. | After 3 bad tokens in 60 s, close the listener and exit; log a single redacted line. | Confirmed gap |
| SEC-07 | Medium | Revocation is an illusion: `Settings → Paired devices → Forget` and `Revoke adb debugging authorizations` stop adbd from accepting the key but do not stop the helper, which no longer needs adbd. | Fold into SEC-02; surface a "Stop helper and automatic reconnect" action next to "Forget pairing on this phone", and state the ordering in the UI copy: stop the helper, then forget the pairing. | Mitigated in 0.4.9: Stop/Forget both send `STOP`, clear the stored port/token and stop the keep-ready service; docs and dialogs state the ordering. System Forget alone still does not stop a running helper. |
| SEC-08 | Medium | The op set bounds the app, not the uid. A shell-uid `app_process` can run arbitrary code; the five verbs are a policy, not a sandbox. | Accept and document. Enforce in review: no `Runtime.exec`, no file APIs, no `PackageManager`; the only helper process execution is the fixed-argument `/system/bin/pm list packages <package>` lease check (validated package name). The Android 17 write fallback in `ReflectiveTelephony` uses a fixed `cmd phone …` argv. Add a unit test asserting the helper class graph stays narrow. | Design-inherent |
| SEC-09 | Medium | On uninstall the token dies with the app's prefs but the helper keeps running with a bearer secret nobody holds, holding the port and `phone` access until the 45-minute idle timer. | Replace the idle timeout with a package-presence lease: poll `/system/bin/pm list packages <com.hossam.netmode>` every 5 min; after two confirmed absent answers exit; a failed query never kills a working helper. Explicit Stop/Forget is immediate. | Mitigated in 0.4.9 (measured on A53: absent-package helper exited after ~10 min, between 9m53s and 10m13s elapsed; present-package helper stayed alive; sleep can delay the lease) |
| SEC-10 | Low | The launcher activity is exported (required for `LAUNCHER`), so any app can bring the pairing flow to the foreground to bait the user. | Ignore action extras (already done), show the paired key fingerprint and target port on the confirm screen, require an explicit tap before writing the token, and keep the flow `singleTask`. | Confirmed |
| SEC-11 | Low | The six-digit code transits a notification reply (`RemoteInput`), so it exists in notification content and in app memory. | Post the request as `VISIBILITY_SECRET`, never include the code itself in the notification, clear the `RemoteInput` text after use, and never persist or log the reply. | Verify |
| SEC-12 | Low | No foreground service for in-flight operations, so a cached app is frozen by the app freezer when the screen goes off; a long operation stalls silently mid-flight while the helper stays up. | Keep operations short and user-initiated (current design). 0.4.9 adds a `specialUse` foreground service only for keep-ready helper recovery, not for modal UI operations (§10). | Accepted; recovery-only FGS added in 0.4.9 |
| SEC-13 | Low | `libadb-android:3.1.1` pulls `bcprov-jdk15to18:1.81`, which is in the affected range of CVE-2025-14813 (fixed in 1.81.1); a second, separately-declared BouncyCastle can coexist and shadow it. | Pin a single `bcprov` ≥ 1.84 (or 1.81.1 minimum), keep one version on the classpath, and exclude `bcpkix`/`bcutil` if unused. | Confirmed (pom) |
| SEC-14 | Low | Supply chain: libadb-android is dual `GPL-3.0-or-later OR Apache-2.0` but its POM declares `license: Other`; it bundles `spake2-android:2.2.1`, which is **LGPL-3.0** (a GPL-3.0-only sibling module also exists); that SPAKE2 implementation is self-described as unaudited, and a downstream fork had to strip `System.out` prints of intermediate key material — which in our design is the ADB channel. | Elect Apache-2.0 in `NOTICE`, ship the LGPL notice plus a written offer/source pointer for spake2, verify no key material or private scalar is printed to stdout by any dependency (it would land in the ADB stream), and prefer the pinned AAR over a floating `+`. | Confirmed |
| SEC-15 | Low | The AAR is resolved from JitPack, which builds from source on demand; no checksum or signature is verified. | Add `gradle/verification-metadata.xml`, or vendor the AAR in-tree with a SHA-256 recorded in `NOTICE`. | Confirmed |
| SEC-16 | Info | `allowBackup=false` covers cloud backup and (on 12+) D2D transfer, but no explicit `dataExtractionRules` documents that the ADB key must never leave the device. | Add `android:dataExtractionRules` excluding all `sharedpref` files, so OEM transfer tools (Smart Switch) and future teammates get an explicit signal. | Verify |
| SEC-17 | Info | Token, code, port, and key fingerprint could reach logcat through debug paths. | Gate all such logging behind `BuildConfig.DEBUG`, and assert in release tests that the token string never appears in `logcat`. | Verify |
| SEC-18 | Info | If `PING`/`INFO` are answered before authentication they form a presence oracle ("NetMode helper is running on this device"). | Require the token as the first line for every verb including `PING`; keep `INFO <nonce>` as the only pre-auth exchange, and make it non-committal when the nonce is absent. | Verify |

---

## 4. Threat model

### 4.1 Actors and what they can do

| Actor | Capability | Impact on this design | Mitigation in place / needed |
|-------|------------|-----------------------|------------------------------|
| **A1 Local malicious app (unprivileged, holds `INTERNET`)** | Bind any port on 127.0.0.1, connect to any loopback port, read its own logs, start exported activities. Cannot read our prefs, cannot see the ADB channel, cannot read another uid's `/proc` entries on modern Android. | Port squatting before the helper binds → token harvest (SEC-04); connection-flood DoS (SEC-05); brute force is infeasible at 128 bits (SEC-06); presence oracle (SEC-18). Cannot reach the privileged path without the token. | Challenge-response before token; bounded concurrency; ephemeral port announced over the authenticated ADB channel; no fixed port. |
| **A2 Local app with its own ADB pairing (or a second paired workstation)** | Full shell at uid 2000, exactly like the user's PC. | Not a weakness of *this* app, but it means "paired" is not "only us": any key in `adb_keys` is equivalent. | Accept; treat the device as multi-host; the token channel does not defend against A2 because A2 can read the helper's argv (SEC-03) — the argv fix raises the bar here specifically. |
| **A3 Rooted device / root malware** | Read `MODE_PRIVATE` prefs (ADB private key, token), read `/proc/*/environ` and `cmdline`, attach to the app, call `phone` directly. | Complete compromise. No mitigation is possible at this layer: `adb_keys` and the prefs are plain files under root. Note the ADB key cannot be moved to `AndroidKeyStore` because libadb needs the exported private key to sign the ADB challenge. | Accept and state plainly: the threat model excludes root. Recommend `AndroidKeyStore`-wrapped storage (encrypting the PEM with a non-exportable AES key) so a *file-only* exfiltration (backup, forensic image, mis-scoped `run-as`) yields nothing. |
| **A4 Physical access (unlocked device, attacker with a few minutes)** | Enable Developer options + wireless debugging, pair their own key, install the app, run the pairing flow themselves. | Persistent shell; our helper is the least of it. | Lock screen + Developer options off by default; the app should show a persistent banner while a helper is alive, and provide a one-tap "Stop helper + Forget". |
| **A5 ADB-over-Wi-Fi on a hostile network** | See 127.0.0.1? No — but the LAN sees the adbd TLS server: `_adb-tls-connect._tcp` is advertised over mDNS with the device GUID and port, and the TLS server listens on all interfaces while wireless debugging is on. | An on-LAN attacker learns the device is debugging-enabled and gets an unlimited pairing-code oracle only if a pairing server is up (six digits, short-lived, code shown on the device). With a stolen key (SEC-01) it is a direct remote shell. Also: traffic on the legacy `adb tcpip` port would be plaintext, but this design never enables it. | Pair over loopback only, keep wireless debugging off outside provisioning (§3.2), and never call `adb tcpip`. mDNS exposure disappears when the toggle is off, which is why closing the door matters. |
| **A6 Supply chain** | Compromised or vulnerable AAR/JAR, tampered JitPack build, LGPL/GPL contamination, unaudited crypto. | The ADB key and the helper's token both pass through third-party code (libadb, spake2, BouncyCastle). A malicious build could exfiltrate either. | Pin + verify checksums, elect licences deliberately, and keep the crypto surface to: RSA keygen/signing (BouncyCastle), TLS (BouncyCastle or Conscrypt), SPAKE2 (spake2). All three are on the critical path — treat any dependency bump as a security review item. |

### 4.2 What the design gets right

- The privileged path never touches a shell: no `Runtime.exec`, no file APIs, no `PackageManager`. The blast radius of a bug in the app is "the five verbs", not "arbitrary command execution".
- The listener binds `127.0.0.1` explicitly, never `0.0.0.0` — it is not reachable from Wi-Fi at all.
- The token is rotated per helper launch and read from stdin, so it is not in the helper's argv or environment.
- Token comparison is constant-time over the whole line, which removes the classic early-exit timing oracle; 512-byte cap and 5 s timeout remove unbounded-read and slowloris primitives.
- Manifest in 0.4.9: `READ_PHONE_STATE`, `INTERNET`, `POST_NOTIFICATIONS`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, and the Shizuku authorization permission; `allowBackup=false`; `BridgeBootReceiver` exported only for system `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED`; pairing receiver and keep-ready service not exported; extras honoured only when debuggable. No root, secure-settings write, accessibility, location, storage or package-enumeration permission.

---

## 5. The loopback token channel

### 5.1 Protocol surface

| Verb | Precondition | Notes |
|------|--------------|-------|
| *(token line)* | none | 128-bit hex, constant-time compare, must precede everything |
| `READ <subId>` | authenticated | returns the current mask |
| `WRITE <subId> <mask>` | authenticated | `setAllowedNetworkTypesForReason(subId, REASON_USER, mask)` |
| `INFO` | authenticated (recommended) | must report `uid=2000`; recommended to add `INFO <nonce>` → `HMAC(token, nonce)` |
| `PING` | authenticated (recommended) | presence oracle if open |
| `STOP` | authenticated | clean exit |

### 5.2 Replay

Commands carry no nonce, so anyone who can read one authenticated exchange can replay it — a `WRITE` replays cleanly. Loopback reads require root or uid 2000, so this is only reachable by A2/A3, who do not need it. **Verdict: accepted for a PoC.** If the channel later carries anything stateful (e.g. a "grant this app network access" verb), add a monotonically increasing sequence number and reject out-of-order ids.

### 5.3 Brute force

128-bit token space with constant-time comparison and no length-dependent behaviour: infeasible. The real limit is *availability*, not secrecy — an attacker who can make 10⁶ attempts per second still needs ~10²² years. **Verdict: adequate.** Add the 3-strike lockout anyway (SEC-06) so the socket is not an unlimited oracle, and so buggy clients cannot spin.

### 5.4 The unauthenticated window (timing and behaviour)

Before the token line, the helper has already: accepted the connection, started a reader, and applied a 5 s read deadline. A prober can measure connect latency (a running helper accepts instantly) and can distinguish "listener exists" from "connection refused" — this is the presence oracle (SEC-18), and it is also how squatting detection must work in reverse: the *app* should be the one who authenticates the peer, not the other way round.

Timing inside the token comparison is not exploitable (constant-time over the whole line, and the line length is bounded). What *is* observable is the difference between "connection accepted then closed" and "connection refused", which is unavoidable for any TCP listener. **Verdict: acceptable**, with `PING` behind the token.

### 5.5 Connection-flood DoS

Today: exactly one connection is served at a time. A rogue app that connects and holds the socket with a partial line (up to 5 s per attempt, then reconnects) makes the helper unavailable to its owner indefinitely, at near-zero cost to the attacker. It also burns shell-uid CPU and battery. This is the cheapest local attack on the design and it needs no token.

Fixes, in order of preference:

1. **Close the listener when not in a session.** The app reconnects per operation anyway; keeping a listener alive between operations only creates attack surface. `STOP`/`IDLE` semantics become "close listener, keep process" is *not* worth it — prefer exit.
2. **Reserve capacity**: serve at most two connections, and let an authenticated session pre-empt an unauthenticated one.
3. **Short pre-auth deadline** (500 ms) so a stalled line costs almost nothing.
4. Treat 3 aborted pre-auth connections in 60 s as hostile: close listener, exit, and let the app relaunch.

### 5.6 Port squatting

The attack: a rogue app binds the port before the helper does, so the app's client connects to the attacker and sends the token.

Why the current design is *mostly* safe: the helper binds an ephemeral port and reports it as `READY <port>` on the ADB shell channel, which is TLS-authenticated end to end (B1). A squatter cannot know the port in advance, and if the helper fails to bind it exits rather than continuing. So the app will normally never connect to a squatter.

Where it still breaks:

- If the app ever retries a port from a previous session, or falls back to a fixed/guessed port, the token goes to whoever holds it.
- The client sends the token as its *first* line, so a squatter learns the token immediately — and then holds both the port and the app's belief that the helper is ready. Nothing in the client distinguishes helper from squatter.

**This is a real gap unless the app verifies peer identity before sending the token.** Two checks, both cheap:

1. `INFO` must report `uid=2000` — a squatter is an app at uid ≥ 10000 and must either lie (it can) or be caught. On its own this is weak, because a hostile app can reply `uid=2000`.
2. `INFO <nonce>` must return `HMAC(token, nonce)` with the nonce the app just generated. A squatter cannot compute this without the token, and the token is exactly what the app has not yet sent. This is the only check in the list that is cryptographically sound, and it should be the handshake, with the `uid=2000` check kept as a cheap assertion.

Recommended order: connect → `INFO <nonce>` → verify `uid=2000` **and** HMAC → only then send the token → `READ`/`WRITE`.

### 5.7 Token theft paths

| Path | Reachable by | Verdict |
|------|--------------|---------|
| `/proc/<helper>/argv` | Read but **contains no token by design** (stdin, not argv) — this part is right | Safe |
| `/proc/<helper>/environ` | Same-uid (2000) and root; also inherited by any child | Safe today (no children); keep it that way |
| `/proc/<sh-wrapper>/cmdline` | **Contains the token** in the `sh -c` launch string; any uid-2000 process and root | **Gap — SEC-03** |
| App `MODE_PRIVATE` prefs | Root only on production builds (`/data/data/...` is not readable by shell) | Acceptable; wrap the PEM with `AndroidKeyStore` (see A3) |
| Logcat | No longer readable by other apps, but present in bugreports | Redact (SEC-17) |
| The ADB stream itself | TLS to adbd; safe | Safe |

Redaction rules to hold: the token never appears in UI, logs, crash reports, `SharedPreferences` names, notification text, or the launch command line. The pairing code never appears in notification content or logs. The private key never leaves `MODE_PRIVATE` storage and never appears in an `Exception` message (wrap keygen in a handler that logs an error code only).

---

## 6. adbd trust: the app's key is a device-wide credential

`libadb` authenticates by answering adbd's challenge with the app's RSA key; adbd accepts any key present in `adb_keys`. There is no per-key scope, no "this key may only spawn `app_process`", and no expiry. Concretely, a leaked private key means:

- **Full shell at uid 2000** on the device, while the pairing exists — equivalent to a paired developer workstation. Package install/uninstall, `pm grant`, `settings put`, reading most of `/sdcard`, `am`, `dumpsys`, and spawning a helper of its own.
- **Remote reachability on the LAN** whenever wireless debugging is on, because adbd's TLS server listens on all interfaces and is advertised over mDNS. The key is not bound to loopback.
- **Persistence beyond the app**: the key works even if the app is uninstalled, until the pairing entry is removed.

Can it be scoped? **No.** ADB has no capability model for authorized keys; the trust unit is "this key may talk to adbd". The only narrowing levers are environmental: keep wireless debugging off outside provisioning, keep the app's key sole-purpose (never reuse it), and rotate it.

Revocation path, in the order the user should apply it:

1. In-app **Stop helper** (stops the uid-2000 process — this is the step that actually ends privileged control; SEC-02/SEC-07).
2. In-app **Forget key** (deletes the private key + token from prefs and clears the pairing UI state).
3. System **Settings → Developer options → Wireless debugging → Paired devices → <app or device> → Forget**, or **Revoke adb debugging authorizations** for a blanket reset. This is what removes the public key from `adb_keys` and invalidates every key at once.
4. Turn **Wireless debugging** off (closes the TLS server, removes mDNS advertisement, and resets to `0` on reboot — measured).

The app should say in clear words that step 3 alone does not stop a running helper.

---

## 7. The helper as shell: what the op set does and does not bound

The helper runs `app_process` at uid 2000 with `CLASSPATH` pointing at the APK. That is the same primitive Shizuku and every on-device ADB tool uses. Its SELinux domain is `shell`, which is one of the more permissive non-root domains and can reach a set of platform services through binder — including `phone`, which is why `ITelephony.getAllowedNetworkTypesForReason` / `setAllowedNetworkTypesForReason` work at uid 2000. Non-SDK interface restrictions, which stop an app from reflecting on `ITelephony`, are enforced per caller domain and process type, so the same reflection that fails inside the app succeeds here.

So: **the five verbs are a property of our code, not of the process.** A shell-uid `app_process` can, in general, `Runtime.exec("sh")`, read files it can read, install packages via `pm`'s binder, and call any service the `shell` domain is allowed to call. If an attacker can get code into the helper (or spawn their own at uid 2000), the protocol is irrelevant. What the protocol does buy us:

- the app — the component exposed to user input and to the network stack of the UI — cannot be tricked into running arbitrary commands, because it has no verb for it;
- a code review can assert "no process execution, no file APIs, no package manager" and have that be true and checkable;
- an audit of the app's own compromise (say, a malicious intent) yields network-mode flips at worst, not shell.

### 7.1 Why binder hand-off is not possible today (the measurements)

- `CONTEXT=none`: `ActivityThread.systemMain()`/any `Context` constructor path refuses a non-app uid; without a `Context` there is no `registerReceiver`, no `ContentResolver`, no service registration.
- `ActivityThread.systemMain` is refused for anything that is not `SYSTEM_UID`; registering a platform service (`ServiceManager.addService`) is refused for the `shell` domain, whose `service_manager add` permission is limited to a short allowlist of names — none of which let a helper publish *its own* interface under a name an app could bind to.
- Therefore the helper cannot host a binder service, and the app cannot call it over binder. Binder would have been better on one specific axis: `Binder.getCallingUid()` gives the callee the caller's identity, which is exactly what a TCP loopback socket cannot provide (there is no `SO_PEERCRED` for TCP). That missing peer identity is the root reason for the token, and the reason SEC-04 matters.

### 7.2 What would change this

- **A platform-signed API** (OEM partnership, or an AOSP change exposing a `NetworkModeManager`-style public API with a normal permission) — this is the only path that removes the ADB dependency entirely.
- **A privileged system app or an OEM-provided bound service** that the app binds to with a signature/`allowlist` permission — the clean architecture, unavailable to an unprivileged installer.
- **A relaying second app** — precisely the component this project exists to delete.
- AOSP could in principle allow `app_process`-spawned processes to add a service, but that would be a large, deliberate policy change (it would hand every shell-uid process a binder endpoint), so it is not a roadmap to count on.

Note the direction that *is* possible today: the helper can *call* the app over binder (resolve a provider through `ServiceManager` and use raw `Parcel` calls, no `Context` needed). That gives helper→app push, not app→helper request/response with caller identity, so it does not replace the socket; it is only useful if we ever need the helper to notify the app (e.g. "my mask changed underneath you").

---

## 8. Lifecycle (updated for 0.4.9)

```
 [unpaired] --pair+key--> [paired, no helper] --spawn--> [helper: LISTENING] --token--> [SESSION]
                                   ^                          |   \                        |
                                   |                          |    \--app uninstalled--> exit (lease)
                                   |                          |    \--STOP------------> exit
                                   |                          |    \--crash-----------> exit
                                   +--- re-attach (new app process), or keep-ready service relaunch
```

| Event | Measured behaviour (0.4.9 on the A53, Android 16) | Assessment | Action |
|-------|-----------------------------------------------------|------------|--------|
| **App force-stop** | Helper survives; a new app process re-attaches. The keep-ready foreground service/notification stays while the app is running for keep-ready; force-stopping the app also stops its service. | **Acceptable but must be explicit.** It is the feature that makes the design usable (no re-pair per launch). App force-stop alone is not a helper revoke; use in-app Stop/Forget. | Low-priority ongoing notification while keep-ready is on; "Stop helper and automatic reconnect" in Advanced. |
| **App force-stop + prefs intact** | Re-attach works because token and port are persisted | Correct. Persisted port is never trusted without the `NONCE`/HMAC handshake (fixed, SEC-04). | Keep the handshake. |
| **Helper crash / killed** | Socket disappears; keep-ready service sees it missing within one poll (60 s alive / 30 s missing-retry) plus connect-only mDNS and network callbacks | Fine. Only risk is a half-written mask (`WRITE` applied, response lost). | A53: helper killed with Wi-Fi + Wireless debugging on was relaunched within 75 s; with Wi-Fi off the service waited without relaunching; after Wi-Fi + Wireless debugging returned, helper came back within ~65 s. App reads back after every write. |
| **Device reboot** | Helper dies; `adb_wifi_enabled` resets to `0`; `BridgeBootReceiver` restarts the keep-ready service when keep-ready is on | Correct: privileged state does not survive reboot and adbd is not listening; no auto-enable of Wireless debugging. | Notification says waiting for Wireless debugging; user turns it on; service relaunches helper, no re-pairing. A53 testing in `docs/a53-acceptance-0.4.9.md`. |
| **No requests / idle** | No idle timeout in 0.4.9. The helper stays alive while `com.hossam.netmode` is installed; lifetime is governed by the package lease and explicit Stop. | Deliberate: the old 30-minute idle exit stranded the user away from Wi-Fi. | Lease query is fixed `/system/bin/pm list packages <package>` every 5 min; two confirmed misses exit; failed query ignored. |
| **Explicit Stop / Forget** | `STOP` → exit; token/port cleared; `keep_ready=false`; service stopped; notification removed; background relaunch refused until next successful user Connect. | The primary revoke affordance (SEC-07). | A53: Stop killed helper, stopped service and notification, and left auto-reconnect off until Setup Connect. |
| **System *Paired devices → Forget* / Revoke authorizations while helper runs** | Stops adbd accepting the key but does not stop the running helper on the A53. | Still misleading as the *only* revoke gesture. | In-app **Stop helper and automatic reconnect** / **Forget pairing on this phone** first, then system Forget; documented in Setup/Advanced and `docs/migration.md`. |
| **Wireless debugging toggled off** | A53: helper keeps serving (measured). OnePlus 12: helper dies (measured on earlier build); keep-ready service waits and relaunches when the toggle returns on A53; OnePlus 12 0.4.9 path unverified. App never writes or enables Wireless debugging. | Not a revocation control; an OEM-dependent lifetime event. | Service starts connect-only discovery only when helper is missing; never calls `settings put` or enables debugging. |
| **App uninstalled** | Package-presence lease exits helper after two confirmed absent answers (~5–10 min while awake; sleep may delay the check). | Mitigated in 0.4.9 (SEC-09). A failed lease query never kills a working helper. | A53: dummy helper launched with missing package `com.hossam.netmode.absent` exited after ~10 min (absent at 10m13s elapsed, present at 9m53s); the real helper with the installed package stayed alive. Explicit Stop before uninstall is immediate. |
| **App data cleared** | Prefs gone → key and token gone → helper unreachable, pairing entry dead; the package is still installed, so the lease does not fire and the helper remains until reboot or uninstall. | Benign but leaves a dead `adb_keys` entry and an unreachable helper. | Document "Clear data = re-pair required; Stop helper first (or reboot) to end the old helper." Residual risk (below). |
| **OTA / One UI update** | Pairing entries survive app updates; `MY_PACKAGE_REPLACED` restarts the keep-ready service when keep-ready is on; system updates may reset `adb_wifi_enabled` and kill uid-2000 processes (reboot implied) | Expect re-provisioning of Wireless debugging after OTA/reboot | App verifies helper liveness through the service; pairing persists. |

---

## 9. Manifest, permissions, transport, and degraded modes

Declared in 0.4.9 (exact APK output in `docs/security-audit.md`): `READ_PHONE_STATE`, `INTERNET`, `POST_NOTIFICATIONS`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, and `moe.shizuku.manager.permission.API_V23`. The original PoC declared only `INTERNET` and `POST_NOTIFICATIONS`; the additions exist only for the native bridge's keep-ready recovery, never for remote networking or telephony writes. Still absent: `QUERY_ALL_PACKAGES`, `WRITE_SECURE_SETTINGS`, `WRITE_APN_SETTINGS`, `MODIFY_PHONE_STATE`, storage, location, accessibility, device-admin. The privileged telephony calls happen at uid 2000, where the platform's own checks apply. `BridgeKeeperService` is not exported; `BridgeBootReceiver` is exported only for system `BOOT_COMPLETED`/`MY_PACKAGE_REPLACED`; the pairing receiver is not exported; `allowBackup=false`.

Points to keep or fix:

- **`allowBackup=false`** is correct and is the main defence for the ADB key. Add explicit `android:dataExtractionRules` excluding all prefs (SEC-16) — this documents intent and covers OEM transfer tools that do not consult `allowBackup`.
- **Exported launcher activity**: required. Extras ignored outside `debuggable` builds is a good, deliberate choice — keep it and add a test for it. Bind the pairing confirm screen to a fresh nonce so a re-delivered intent cannot re-run a stale flow (SEC-10).
- **Receiver `exported=false`**: correct; the reply path should keep using a `PendingIntent` to a non-exported receiver/activity.
- **Cleartext traffic**: there is nothing to configure, because there is no HTTP. The loopback channel is a raw `Socket`, and Android's `cleartextTrafficPermitted` policy explicitly does not apply to `java.net.Socket` — the platform documents that the flag is honoured "on a best effort basis" and that there is "no expectation that the `Socket` API will honor this flag". So `usesCleartextTraffic` and a network security config are both irrelevant here; do not add them as if they were a control. The actual protection on B2 is the token plus (recommended) the HMAC handshake; on B1 it is adbd's TLS.
- **Notification permission denial (`POST_NOTIFICATIONS` denied, Android 13+)**: the `RemoteInput` reply never appears, so the OS pairing code cannot be delivered through the notification. The manual port/code entry fallback is therefore not a nicety — it is the *only* path, and it should be reachable from a visible "Pair manually" button rather than from an error state. Detect the denial (`areNotificationsEnabled()`), explain why the permission is wanted, and deep-link to the app's notification settings. Degradation is graceful: pairing works, just typed rather than tapped.
- **Notification visibility**: the reply notification contains no secret, but it should be `VISIBILITY_SECRET` anyway (it reveals that a debugging pairing is in progress) and must not be dismissible into a state where the pairing code is orphaned.

---

## 10. Android 16 / One UI 8 specifics

- **Loopback from background apps is fine.** Local Network Protection in Android 16 gates access to LAN ranges (`10/8`, `172.16/12`, `192.168/16`, link-local, CGNAT, multicast/broadcast) behind a permission for apps that target 36 and opt in; the platform's definition of a local network does not include loopback, and loopback traffic stays inside the host namespace. Android 17 enforces `ACCESS_LOCAL_NETWORK` for LAN access and additionally blocks *cross-profile* loopback traffic — so if the app is ever used inside a work profile or secondary user while adbd runs outside it, re-measure before assuming it works.
- **The helper itself does not need the app's process.** The privileged process is separate and is not subject to app freezer, App Standby, or Doze by the app-level mechanisms. **0.4.9 adds a recovery-only foreground service**: `BridgeKeeperService` uses type `specialUse` with `FOREGROUND_SERVICE_SPECIAL_USE` and the required `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE">` justification. It exists only to notice a missing helper and relaunch it when `adbd` advertises a connect port; it shows a low-importance ongoing notification, never writes settings, and stops on explicit Stop/Forget. `dataSync` would be a poor fit (time-capped on 15+, intended for transfer) and `connectedDevice` is a poor fit (no external device). `BridgeBootReceiver` restarts it after boot/update only when keep-ready is on; it does not start a helper on boot. Long session/Doze behaviour on Samsung and OnePlus is not fully verified (see acceptance record).
- **Cached apps are frozen** (Android 12+). If the user leaves the app mid-pairing, the socket read can stall and the reply can time out. Handle it as "operation interrupted, retry" rather than as a failure of the helper.
- **OEM battery management and a setsid helper**: One UI's sleep/deep-sleep lists and "Put unused apps to sleep" act on *apps*, so a uid-2000 `app_process` is not placed on a sleep list. It is also not protected by any foreground-service or job mechanism for its own lifetime: it has whatever oom adjustment a shell-spawned process gets, and Samsung's memory pressure policy ("Suspend execution for cached apps", Device care) may still reap processes under pressure. Measured behaviour (survives force-stop, dies on reboot) is consistent with that. Do not rely on the helper surviving a long screen-off period; the keep-ready service relaunches it when possible, and re-attach is cheap and idempotent. OEM battery limits on the app can delay the keep-ready service itself (A53 overnight/Doze and OnePlus 12 are not fully measured).
- **`adb_wifi_enabled` resets to `0` on reboot**, so the pre-reboot state is not a persistence vector. Confirm the reset is also honoured after an OTA.
- **Roadmap risk**: Google has been discussing restricting on-device ADB (loopback clients talking to adbd), precisely because a local socket to adbd has been used for privilege escalation. That discussion does not change anything shipped in Android 16, but it is a reason to keep the ADB dependency behind an interface (`Provisioner`) that a future binder-based or OEM-signed implementation could replace without touching the UI.
- **`adb` 37.0.0 / Android 17** introduces "adb Wi-Fi 2.0" with auto-connect on trusted networks. If the phone later auto-connects to a paired workstation on such a network, assume the ADB door is open more often, which raises the value of SEC-01's "close it after provisioning" advice.

### Recommended "close the door" provisioning flow

1. User enables wireless debugging, pairs (in-app).
2. App spawns the helper and reads `READY <port>`.
3. App performs the `INFO <nonce>` → HMAC handshake.
4. App issues `settings put global adb_wifi_enabled 0` (or drives the toggle equivalent) to stop adbd's TLS server and remove the mDNS advertisement.
5. App keeps working through the helper for the session.

Step 4 removes the LAN exposure and makes SEC-01 much less reachable, at the cost that a helper crash requires re-provisioning. Verify on-device that the helper survives the toggle (it should: the toggle stops adbd's TLS server, not adbd, and the helper is already detached).

---

## 11. Verification recipe (for the team, on the device)

```bash
# 1. Does INFO report uid 2000 and answer the nonce? (SEC-04)
printf '%s\n' "$TOKEN" | nc 127.0.0.1 "$PORT"       # expect OK READY-ish, then INFO uid=2000 <hmac>
# 2. Is the token visible in a process command line? (SEC-03)
adb shell 'for p in /proc/[0-9]*; do tr "\0" " " < $p/cmdline 2>/dev/null; echo; done' | grep -F "$TOKEN"
# 3. Does the helper survive revocation? (SEC-02/SEC-07)
#    Forget the pairing in Settings, then repeat step 1 -> expect connection refused
# 4. Do 3 bad tokens close the listener? (SEC-06)
printf 'deadbeef\n' | nc 127.0.0.1 "$PORT"          # x3, then expect refused
# 5. Concurrency DoS (SEC-05): hold a connection open, then try the real client
nc 127.0.0.1 "$PORT" & sleep 600                    # expect owner still served
# 6. After `adb shell settings put global adb_wifi_enabled 0`, does the helper still answer? (§10)
# 7. Does the helper process exit when the package is absent (lease)? Launch with a nonexistent package and
#    check after the two 5-minute lease checks; expect exit ~5–10 min awake (A53 measured ~10 min).
# 8. Does explicit Stop/Forget kill the helper, stop BridgeKeeperService and set auto off?
```

---

## 12. Residual risk statement

After the fixes above, the following residual risks remain and must be accepted explicitly by whoever ships this:

1. **A paired device is a fully debug-enabled device.** The app's key cannot be scoped; while a pairing exists, anyone who obtains the private key (root, forensic image, a compromised build) has a shell at uid 2000, and on the LAN while wireless debugging is on. Mitigation is procedural: keep the pairing short-lived, close wireless debugging after provisioning, and document revocation. Accepting this is the price of avoiding a second app.
2. **The helper is a shell process.** The restricted verb set protects the app, not the platform. Any code execution at uid 2000 — by us, by a future contributor, or by a compromised dependency running inside the helper — is equivalent to shell. The mitigation is reviewer discipline plus a mechanical test that the helper class graph cannot reach process/file/package APIs.
3. **A local app can degrade availability.** Even with bounded concurrency and lockouts, an installed app can repeatedly connect and force helper restarts. This is a nuisance-level DoS, not a confidentiality or integrity break, and it inherits the device's general "malicious app" exposure.
4. **Root and physical access are out of scope by construction.** Nothing here survives an attacker with root or an unlocked device, and the private key cannot be hidden from root because libadb needs it exported.
5. **Third-party crypto and protocol code is unaudited and unpinned by default.** libadb-android (dual-licensed, with an LGPL SPAKE2 inside), BouncyCastle (one known-affected version reachable through the POM), and JitPack's source-built artifacts are all on the trust path. Pin versions, verify checksums, ship notices, and treat every bump as a security change.
6. **Platform drift.** On-device ADB access is an active area for Google (proposals to restrict loopback-to-adbd, the Android 17 local-network and cross-profile changes, adb Wi-Fi 2.0 auto-connect). The design's life expectancy depends on the ADB door staying open in its current form; keep a `Provisioner` seam so a platform-signed path can replace it.
7. **Uninstall lease timing and Clear data (0.4.9).** The uninstall lease is best-effort: two confirmed package-absent checks ~5 minutes apart, so cleanup takes about 5–10 minutes while the device is awake, and device sleep/Doze can delay it. Explicit Stop/Forget is immediate. Force-stop intentionally leaves the helper running for re-attach. Clearing app storage (not uninstalling) leaves the package installed, so the lease does not fire and the helper remains unreachable with no token until the next reboot or uninstall; the app documents this and users can Stop the helper first.
8. **Background recovery surface (0.4.9).** `BridgeKeeperService` and `BridgeBootReceiver` add a user-enabled background component (low-importance ongoing notification, mDNS browse of `_adb-tls-connect._tcp`, 60 s/30 s liveness polling). They never enable Wireless debugging, never write telephony/secure settings, and stop when keep-ready is off. OEM battery management can delay or prevent recovery; OnePlus 12 / OxygenOS 16 / Android 17 behaviour with the service is hardware-unverified.

**Overall judgement:** acceptable as a PoC on a device the owner controls, provided the token-channel and lifecycle fixes (SEC-02, SEC-03, SEC-04, SEC-05, SEC-06) land before any distribution beyond the author's phone, and provided the revocation story in the UI tells the truth about what "Forget" does and does not stop. As of 0.4.9 the token-channel fixes and the lifecycle mitigations (explicit Stop/Forget, package lease, keep-ready service) are implemented; the revocation copy states that system Forget alone does not stop a running helper.

---

## 13. References

1. Android Debug Bridge — wireless debugging, paired devices, "Revoke adb debugging authorizations", adb Wi-Fi 2.0 in Android 17: <https://developer.android.com/tools/adb>
2. AOSP `adb` — architecture of ADB Wi-Fi (pairing server, RSA-2048 x509, six-digit code, `persist.adb.tls_server.enable`, mDNS `_adb-tls-connect._tcp`): <https://android.googlesource.com/platform/packages/modules/adb/+/refs/heads/main/docs/dev/adb_wifi.md>
3. AOSP `adb` — user man page (`~/.android/adbkey`, `adb_keys`): <https://android.googlesource.com/platform/packages/modules/adb/+/refs/heads/main/docs/user/adb.1.md>
4. Restrictions on non-SDK interfaces (why an app cannot reflect on `ITelephony`, and why a shell-uid process can): <https://developer.android.com/guide/app-compatibility/restrictions-non-sdk-interfaces>
5. AOSP ART hidden-API enforcement (caller domain / process type): <https://android.googlesource.com/platform/art/+/refs/heads/main/runtime/hidden_api.cc>
6. Local Network Permission (Android 16 opt-in, Android 17 enforcement): <https://developer.android.com/privacy-and-security/local-network-permission>
7. Local network definition (LAN ranges; loopback not included): <https://developer.android.com/privacy-and-security/local-network-definition>
8. Foreground service types (`specialUse`, `connectedDevice`, `dataSync`): <https://developer.android.com/develop/background-work/services/fgs/service-types>
9. Changes to foreground services (Android 14/15/16): <https://developer.android.com/develop/background-work/services/fgs/changes>
10. Behaviour changes for all apps on Android 16: <https://developer.android.com/about/versions/16/behavior-changes-all>
11. Behaviour changes for apps targeting Android 16 (local network guidance): <https://developer.android.com/about/versions/16/behavior-changes-16>
12. Android 12 behaviour changes — cached apps freezer: <https://developer.android.com/about/versions/12/behavior-changes-12>
13. Notification runtime permission (`POST_NOTIFICATIONS`): <https://developer.android.com/develop/ui/views/notifications/notification-permission>
14. Direct reply / `RemoteInput` actions: <https://developer.android.com/develop/ui/views/notifications/build-notification#reply-action>
15. Notification trampoline restriction: <https://developer.android.com/about/versions/12/behavior-changes-12#notification-trampolines>
16. `NetworkSecurityPolicy` — cleartext flag is best effort and `java.net.Socket` is not covered: <https://android.googlesource.com/platform/frameworks/base/+/HEAD/core/java/android/security/NetworkSecurityPolicy.java>
17. `proc_pid_environ(5)` (environment readable by the owning uid / privileged processes): <https://man7.org/linux/man-pages/man5/proc_pid_environ.5.html> and `proc(5)`: <https://man7.org/linux/man-pages/man5/proc.5.html>
18. Bouncy Castle licence (MIT-style, not LGPL): <https://www.bouncycastle.org/licence.html>
19. Bouncy Castle release notes / CVEs (1.78, 1.80.2, 1.81.1): <https://github.com/bcgit/bc-java/blob/main/docs/releasenotes.md>
20. CVE-2025-14813 (bcprov affected in 1.59–1.80.1, 1.81<1.81.1, 1.82<1.84): <https://www.cve.org/CVERecord?id=CVE-2025-14813>
21. CVE-2025-8885 (bcprov ≤ 1.77): <https://www.cve.org/CVERecord?id=CVE-2025-8885>
22. libadb-android (dual GPL-3.0-or-later OR Apache-2.0; POM dependency list; README note about the LGPL dependency): <https://github.com/MuntashirAkon/libadb-android>
23. spake2-java / spake2-android (LGPL-3.0, unaudited, BoringSSL-compatible): <https://github.com/MuntashirAkon/spake2-java>
24. Samsung support — sleeping apps and background usage limits: <https://www.samsung.com/ae/support/mobile-devices/how-to-manage-sleeping-apps-to-save-battery-life-on-your-galaxy-device/>
25. OWASP MASTG — cleartext traffic and low-level socket APIs: <https://mas.owasp.org/MASTG/>

---

# Addendum — findings addressed in the native-pairing round (2026-12-23)

| Finding | Status | Evidence |
|---|---|---|
| SEC-03 token in `sh -c` argv | **Fixed differently** | The token is no longer passed anywhere: the helper mints it and prints `READY <port> <token>` on the ADB stream. `ps -A -o ARGS \| grep HelperMain` shows only `app_process /system/bin …HelperMain <port>` |
| SEC-04 no peer authentication before the token | **Fixed** | Helper sends `NONCE <hex>` first; the app answers `CMD <HMAC-SHA256(token,nonce)> …`. The token never crosses the socket, so a port squatter cannot harvest or replay it |
| Port squatting | **Fixed** | The app refuses any helper whose `INFO` does not report `uid=2000` |
| Token in logs | **Fixed** | `HELPER_READY … token=<redacted>`; the launch command contains no secret to redact |
| Supply chain: LGPL-3.0 SPAKE2 | **Fixed** | Removed; replaced by Apache-2.0 BoringSSL at a pinned commit (see `docs/licensing-report.md`) |
| Supply chain: BouncyCastle 1.81 (CVE range) | **Fixed** | The graph now resolves bcprov/bcpkix/bcutil **1.87** |
| SEC-02/SEC-07 helper outlives force-stop, uninstall and "Forget device" | **Partially mitigated (further in 0.4.9)** | Explicit *Stop helper*, `STOP` before *Forget pairing*, and in 0.4.9 a package-presence lease replaces the 30-minute idle exit (two confirmed `pm list packages` misses, ~5–10 min awake; failed checks ignored). System Paired devices → Forget alone still does not stop a running helper; see Addendum 3 |
| SEC-05/SEC-06 DoS and pre-auth throttling | **Open** | One connection at a time with a 5 s timeout; no per-source throttling. Local-only, low impact |
| Op-set bounds the app, not the uid | **Open by design** | Documented; only a second app or a platform-signed API could change it |

Test-only intent extras (`--es action …`) are now ignored unless the build is debuggable, verified on the
release APK (`ignoring action extras in a release build`).

---

# Addendum 2 — integrated NetMode 0.2-bridge (2026-12-23)

## Probe results (all on the shipped helper, via `adb forward`)

`tools/helper-security-probe.py` sends 15 probes and expects 15 rejections/successes; the run is recorded in
`docs/integration-report.md`. Summary: unauthenticated access, non-command lines, MAC replay across
connections, missing arity, invalid subscription ids, invalid masks, unknown ops (including a shell
attempt), overlong lines and legitimate access all behave correctly, and the helper stays healthy.

## Findings fixed in this round

| ID | Issue | Fix |
|---|---|---|
| SEC-19 | `READ 999999` returned a real mask: the platform falls back to a default subscription for an unknown id, so a bogus id could be used to read (and, via `WRITE`, write) a subscription the caller did not name | The helper bounds subscription ids to `1..4096` and rejects everything else |
| SEC-20 | Nothing verified that the *port owner* is our helper when the app talks to a stored port | The client refuses any server whose greeting is not `NONCE …`; measured: a rogue listener on the helper's port makes the operation fail with "backend not bound" instead of writing through it |
| SEC-21 | The bridge token was reachable in a debuggable build's prefs | Release builds are not debuggable, so `run-as` cannot read `shared_prefs/netmode_bridge.xml` (measured); the token stays app-private |

## Residual risks (as of 0.4.9, with measurements)

* The paired ADB key is a full ADB key for the phone. Pairing is user-initiated, revocable in
  Settings → Wireless debugging → Paired devices, and the app offers **Forget pairing on this phone**.
* The helper is no longer unlimited by an idle timeout: it stays alive while `com.hossam.netmode` is installed.
  Uninstall ends it via the package-presence lease (~5–10 min awake; sleep can delay); explicit **Stop helper
  and automatic reconnect** / **Forget pairing** is immediate. Force-stop leaves it running by design, and
  clearing app storage leaves it running but unreachable until reboot/uninstall (the package is still
  installed). System Paired devices → Forget alone does not stop a running helper.
* The shell uid could do more than the five operations; the op set bounds this app, not the platform. The only
  process execution is the fixed `cmd phone …` write fallback and the fixed `pm list packages <package>` lease.
* 0.4.9 adds a keep-ready `specialUse` foreground service and boot/package-replaced receiver; both are gated by
  `keep_ready`, stop on explicit Stop/Forget, never enable Wireless debugging and never write network modes.

## Permissions in the integrated 0.4.9 release APK

```
android.permission.READ_PHONE_STATE              SIM/subscription listing
android.permission.INTERNET                      loopback ADB transport + local mDNS discovery
android.permission.POST_NOTIFICATIONS            pairing prompt + keep-ready notification
android.permission.ACCESS_NETWORK_STATE          network callback + Wi-Fi notice in manual mode
android.permission.RECEIVE_BOOT_COMPLETED        restart keep-ready service only when keep_ready is on
android.permission.FOREGROUND_SERVICE            keep-ready service
android.permission.FOREGROUND_SERVICE_SPECIAL_USE keep-ready service type
moe.shizuku.manager.permission.API_V23           optional Shizuku fallback
```
No storage permissions, no `WRITE_SECURE_SETTINGS`, no accessibility/device-admin, no privileged permissions.

---

# Addendum 3 — no-root hardening 0.4.9 (2026-12-30)

## What changed

* **Uninstall lease replaces the idle timeout.** `BridgeHelperMain` no longer exits after 30 minutes of
  inactivity. It receives the package name as a validated launch argument and, every 5 minutes, runs the fixed
  command `/system/bin/pm list packages <package>` (no shell). A definitive absent answer increments a miss
  counter; two misses exit the helper. A failed/uncertain query is ignored. `BridgeProtocol.API` is now 3 and a
  helper from an earlier API is stopped before relaunch.
* **Explicit Stop/Forget is immediate and sticky.** `stopAndDisableAuto()` sets `keep_ready=false` under the
  same lock used by background relaunch, sends `STOP`, clears the stored port/token, stops
  `BridgeKeeperService` and cancels its notification. The next successful user-driven Connect in
  `SetupActivity` re-enables keep-ready. Forget also stops the helper and wipes the ADB identity.
* **Keep-ready foreground service.** `BridgeKeeperService` (`specialUse` + `FOREGROUND_SERVICE_SPECIAL_USE`)
  shows a low-importance ongoing notification (`bridge_keeper`). While keep-ready is on it polls helper liveness
  (60 s alive / 30 s missing retry), listens for default-network changes and connect-only `adbd` mDNS, and
  relaunches the helper when a port appears. It never writes a setting and never enables Wireless debugging.
  `BridgeBootReceiver` restarts it on `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` only when keep-ready is on.
* **Manual fallback.** `ManualModeActivity` shows Samsung / OnePlus / generic Settings steps, opens phone
  Settings (`ACTION_WIRELESS_SETTINGS` with `ACTION_SETTINGS` fallback), shows Wi-Fi and auto-reconnect state,
  and is linked from the tile, home warning card, setup and Advanced. It does not automate Settings, and the
  app states it cannot read or verify a manual change.
* **Tile/manual honesty.** Without a usable helper the tile shows "Manual switch" / "Tap for phone Settings"
  and opens the manual guide instead of a dead end. `MainActivity` shows "Helper offline" or "Automatic
  reconnect is off" with the manual fallback and reason.

## A53 (SM-A536E, Android 16 / One UI 8) measurements — all PASS unless noted

* Final release build (`versionCode 16`, `versionName 0.4.9`, APK SHA-256 `2426df26…de361`, permanent key
  cert `5ff14a0b…c74c5`) installed in place over 0.4.8 (`install -r`): pairing/prefs preserved, existing
  pairing trust shown; helper launched with API 3 and `com.hossam.netmode` package argument (`ps` shows
  `BridgeHelperMain <port> com.hossam.netmode`); keep-ready defaulted on; `BridgeKeeperService` foreground with
  `types=0x40000000`, channel `bridge_keeper`.
* With helper killed while Wi-Fi and Wireless debugging were on: service relaunched helper in ~42–47 s on the
  final build (earlier cycle with the same logic: ~75 s).
* With Wi-Fi off and helper killed (earlier cycle): service stayed in "waiting for Wireless debugging" and did
  not relaunch; after Wi-Fi and Wireless debugging were enabled again: helper relaunched within ~65 s and app
  showed Connected.
* Explicit Stop on the final build: helper gone, service stopped, active notification gone; MainActivity showed
  "Automatic reconnect is off" and manual fallback; Manual Mode showed the stopped-state notice; the QS tile
  showed "Manual switch / Tap for phone Settings" and opened Manual Mode; Setup Connect started a fresh
  helper and re-enabled keep-ready. A stale Manual Mode notice after Connect was found and fixed by rebuilding
  on resume; retested and passed.
* Manual fallback screen: showed authentic Samsung Settings path, Wi-Fi/auto-reconnect status, reason; opening
  phone Settings landed on Samsung Connections settings (verified on the final build too).
* Mode switching on the A53: 4G Only and 5G Auto toggled and readback-verified with the final build.
* Lease: a standalone helper launched from the final APK as uid 2000 with nonexistent package
  `com.hossam.netmode.absent` exited after ~10 min (between 9m53s and 10m13s elapsed, two 5-minute lease
  misses); a standalone helper with installed `com.hossam.netmode` and no client/requests stayed alive past
  30 minutes, confirming the old idle timeout is gone.
* Boot recovery on the final build: after reboot `adb_wifi_enabled=0`, no helper, launcher in front;
  `BridgeBootReceiver` started `BridgeKeeperService` foreground (~50–54 s after `boot_completed` detection on
  One UI) with the "NetMode waiting for Wireless debugging" notification; after enabling Wireless debugging the
  helper relaunched within ~10 s and MainActivity showed Connected without re-pairing or Connect.
* Long screen-off/Doze behaviour was not measured overnight; exact timings are in
  `docs/a53-acceptance-0.4.9.md`.

## Not verified

* **OnePlus 12 (OxygenOS 16 / Android 17):** no hardware available. The package-presence `pm list packages`
  lease, the keep-ready service under OxygenOS background management, and boot recovery after Wireless
  debugging toggles remain unverified on that phone. Do not claim OnePlus results from A53 data.
* **Long screen-off / Doze:** the service and lease were not run overnight; OEM battery management may delay
  polling or recovery.
