# Building and shipping NetMode

## What is in the APK

| Piece | Where |
|---|---|
| Switching engine, tile, diagnostics | `app/src/main/java/com/hossam/netmode/` |
| Native bridge (preferred backend) | `app/src/main/java/com/hossam/netmode/bridge/` |
| Shizuku backend (optional fallback) | `app/src/main/java/com/hossam/netmode/shizuku/`, `service/` |
| SPAKE2 replacement (Apache-2.0) | `app/src/main/java/io/github/muntashirakon/crypto/spake2/`, `app/src/main/cpp/spake2_jni.cpp` |
| Prebuilt native pairing library | `app/src/main/jniLibs/arm64-v8a/libnetmode_pairing.so` |

The native library is built from `netmode-bridge-poc/third_party/` (pinned BoringSSL + our JNI shim) with
`third_party/build-native.sh`, then copied into `app/src/main/jniLibs/`. Rebuild it whenever
`spake2_jni.cpp` or the BoringSSL pin changes; the Gradle build itself does not compile it.

## Build

```
export GRADLE_USER_HOME=/e/Android/gradle-home     # this machine's Gradle home
./gradlew :app:assembleDebug                        # or :app:assembleRelease
```

Outputs: `app/build/outputs/apk/{debug,release}/`.

## Signing identity

The release key is **permanent** and is *not* in this repository.

- Keystore: `~/.netmode-keystore/netmode-release.jks` (PKCS12, alias `netmode`, RSA-4096, valid 25 years)
- Properties: `~/.netmode-keystore/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`)
- `keystore/` in the project is a copy used only by Gradle and is listed in `.gitignore`.
- Certificate: `CN=NetMode, O=Hossam, C=EG`
  SHA-256 `5ff14a0b8995e0873e211d74859b192496f17daa86a5ce9bf21a38b112fc74c5`

`app/build.gradle.kts` reads `keystore/keystore.properties` when it exists and signs the release build with
it; without that file the release build is unsigned and can still be assembled for inspection.

### Back this up now

Copy **both** files in `~/.netmode-keystore/` somewhere safe (password manager archive, encrypted backup).
Losing them means the next release cannot update an installed NetMode — it would have to be uninstalled
first, losing baselines and the bridge pairing.

To rotate the identity deliberately: build a build with the new key, uninstall the old app once, install
the new one, and re-capture baselines. Never rotate by accident.

## Release checklist

```
./gradlew :app:assembleRelease
aapt2 dump permissions app/build/outputs/apk/release/app-release.apk     # expect the 8 permissions below
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
sha256sum app/build/outputs/apk/release/app-release.apk
unzip -l  app/build/outputs/apk/release/app-release.apk | grep '\.so'    # pairing + conscrypt only
```

Expected permissions: `READ_PHONE_STATE`, `INTERNET`, `POST_NOTIFICATIONS`, `ACCESS_NETWORK_STATE`,
`RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, and
`moe.shizuku.manager.permission.API_V23` (declared so the optional Shizuku backend can be authorized).
No storage, location, accessibility, device-admin, `WRITE_SECURE_SETTINGS` or `MODIFY_PHONE_STATE`
permission is declared; the keep-ready service uses `specialUse` with the manifest subtype property.

## Versioning

`versionCode` must increase for every build that should update an installed copy. `versionName` carries
the milestone tag (`0.4.9`).
