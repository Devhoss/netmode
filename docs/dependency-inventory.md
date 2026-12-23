# Dependency inventory — NetMode Bridge PoC release APK

Measured on 2026-12-23 from the shipped artefacts. The authoritative commands are quoted so the list can
be re-derived after any change.

```
$ gradle :app:dependencies --configuration releaseRuntimeClasspath
$ aapt2 dump permissions app-release.apk
$ unzip -l app-release.apk | grep -E '\.so|classes'
$ apksigner verify --print-certs app-release.apk
```

Release APK: 4,064,834 bytes, sha256 `7560637b2cbc713ba0f983b7b1490fc2f33e6c12511857edf722014b73b4a9af`,
V2 signer `CN=NetMode Bridge PoC, O=NetMode, C=EG` (`f2caa7c2…e7d28682`).

## Java/Kotlin dependencies

| Artifact | Version | Licence | Notes |
|---|---|---|---|
| `com.github.MuntashirAkon:libadb-android` | 3.1.1 | GPL-3.0-or-later **OR** Apache-2.0 — we elect Apache-2.0 | ADB transport, pairing connection, TLS-PSK, PeerInfo exchange |
| `androidx.annotation:annotation` | 1.9.1 | Apache-2.0 | annotations only |
| `androidx.annotation:annotation-jvm` | 1.9.1 | Apache-2.0 | annotations only |
| `org.jetbrains:annotations` | 13.0 | Apache-2.0 | annotations only |
| `org.bouncycastle:bcprov-jdk15to18` | 1.87 | Bouncy Castle Licence (MIT-style) | RSA-2048 key + self-signed certificate for the ADB identity |
| `org.bouncycastle:bcpkix-jdk15to18` | 1.87 | Bouncy Castle Licence | certificate builder |
| `org.bouncycastle:bcutil-jdk15to18` | 1.87 | Bouncy Castle Licence | transitive |
| `org.conscrypt:conscrypt-android` | 2.5.3 | Apache-2.0 | TLS provider with PSK support |

Excluded and **not present**: `com.github.MuntashirAkon.spake2-java:spake2-android:2.2.1` (LGPL-3.0).

## Native code inside the APK

| Library | Size (arm64-v8a) | Origin | Licence |
|---|---|---|---|
| `libnetmode_pairing.so` | 1,324,920 B | our `app/src/main/cpp/spake2_jni.cpp` + BoringSSL `crypto` | Apache-2.0 |
| `libconscrypt_jni.so` | 2,103,592 B | `org.conscrypt:conscrypt-android:2.5.3` | Apache-2.0 |

No `libspake2.so` is present (`unzip -l | grep -ci spake2` → 0).

BoringSSL is pinned to `ddb2ca4b48fca9a1c468d83dc513b837331843ac` (2025-07-31), i.e. after the project's
relicensing to Apache-2.0 (2025-02-03), so the two OpenSSL/SSLeay acknowledgment sentences that older
snapshots require do not apply. `third_party/fetch-deps.sh` reproduces the exact source tree.

## Permissions

```
android.permission.INTERNET              (loopback ADB transport)
android.permission.POST_NOTIFICATIONS    (pairing code prompt + status)
```

Everything else the transitive dependencies declare (`READ_PHONE_STATE`, `READ_EXTERNAL_STORAGE`,
`WRITE_EXTERNAL_STORAGE`) is stripped with `tools:node="remove"`.

## Reproducing the native build

```
third_party/fetch-deps.sh                 # pins BoringSSL
third_party/build-native.sh               # NDK 27.1.12297006 + CMake 3.22.1 → jniLibs/arm64-v8a
./gradlew :app:assembleRelease
```

## Copyleft status

No LGPL-3.0 or GPL component remains in the release APK: the only dual-licensed artifact is
`libadb-android`, and the Apache-2.0 option is elected, which the NOTICE in
`docs/third-party-notices.md` records explicitly.
