# NetMode — ADB pairing licence decision

**Scope:** an Android app that pairs with its own device's `adbd` over loopback (Wireless debugging, SPAKE2 + the OS six-digit code) and then opens ADB streams. Today that runs on `com.github.MuntashirAkon:libadb-android:3.1.1`, which drags in an LGPL-3.0 SPAKE2 implementation. The product ships as a closed-source APK and the team will not hand-roll cryptography.

**Method:** every licence statement below was read from a primary source and is linked. Nothing here is legal advice; it is an evidence pack for your counsel's decision. Versions are the ones actually resolved by the POMs, not assumed.

---

## Recommendation

**Replace the pairing step, keep the transport.** Elect Apache-2.0 for `libadb-android` and keep it for `connect()` / `openStream()`, exclude `spake2-android` from the graph, and vendor Shizuku's `adb_pairing.cpp` (Apache-2.0) compiled from source into your own pairing library (e.g. `libnetmode_pairing.so`) against a BoringSSL snapshot taken after 2025-02-03 (BoringSSL's relicensing date), so the whole native stack is Apache-2.0 with zero copyleft.

Why this and not the status quo:

- LGPL-3.0 §4(d) has no workable answer for a signed, closed APK. The library is not a user-replaceable module: the Java side is compiled into DEX inside the APK, and the native side is a `.so` inside the same signed APK, so the recipient cannot relink or substitute it (§2).
- The Apache-2.0 route removes the question entirely: no source offer, no relinkable object code, no installation-information argument, only attribution plus a copy of the Apache-2.0 text.
- The alternative that avoids the NDK (pure-Kotlin SPAKE2) currently rests on a three-week-old, unaudited, zero-star repository — wrong place to be an early adopter for the code that authenticates a six-digit pairing code (§4). Keep it as the documented fallback if Android builds without the NDK become a hard requirement.

Ship the NOTICE in §7 verbatim (fill in two commit pins), bundle the Apache-2.0 text, and run the exclusion check in §5 in CI.

---

## 1. What you ship today, exactly

Resolved from the JitPack POM for 3.1.1 and its dependencies' POMs.

| Artifact | Version | Licence | Evidence |
|---|---|---|---|
| `com.github.MuntashirAkon:libadb-android` | 3.1.1 | **GPL-3.0-or-later OR Apache-2.0** (dual; you elect one) | [JitPack POM](https://jitpack.io/com/github/MuntashirAkon/libadb-android/3.1.1/libadb-android-3.1.1.pom) · [COPYING](https://github.com/MuntashirAkon/libadb-android/blob/master/COPYING) · [README §License](https://github.com/MuntashirAkon/libadb-android#license) |
| `androidx.annotation:annotation` | 1.9.1 | Apache-2.0 | [Google Maven POM](https://dl.google.com/dl/android/maven2/androidx/annotation/annotation/1.9.1/annotation-1.9.1.pom) (`<name>The Apache Software License, Version 2.0</name>`) |
| `org.bouncycastle:bcprov-jdk15to18` | 1.81 | Bouncy Castle Licence (MIT-style) | [Maven Central POM](https://repo1.maven.org/maven2/org/bouncycastle/bcprov-jdk15to18/1.81/bcprov-jdk15to18-1.81.pom) (`<name>Bouncy Castle Licence</name>`) · [text](https://www.bouncycastle.org/licence.html) |
| `com.github.MuntashirAkon.spake2-java:spake2-android` | 2.2.1 | **LGPL-3.0** ← the constraint | [JitPack POM](https://jitpack.io/com/github/MuntashirAkon/spake2-java/spake2-android/2.2.1/spake2-android-2.2.1.pom) (`<name>GNU Lesser General Public License v3.0</name>`) · [LICENSE](https://github.com/MuntashirAkon/spake2-java/blob/master/LICENSE) |
| `androidx.annotation:annotation` (again, via spake2-android) | 1.9.1 | Apache-2.0 | same POM |

Details that matter for the decision:

1. **The artefact is `spake2-android`, not `spake2-java`.** Group `com.github.MuntashirAkon.spake2-java`, module `spake2-android`, version `2.2.1` — that is the coordinate you need for any GPL exclusion or NOTICE entry.
2. **`libadb-android`'s POM declares its own licence as `Other` with an empty URL** ([POM](https://jitpack.io/com/github/MuntashirAkon/libadb-android/3.1.1/libadb-android-3.1.1.pom)), while the repository says:

   > `SPDX-License-Identifier: GPL-3.0-or-later or Apache-2.0`

   ([COPYING](https://github.com/MuntashirAkon/libadb-android/blob/master/COPYING)) and

   > "Dual licensed under the terms of GPL-3.0-or-later or Apache-2.0 license. Use whatever license you need for your project. *Note regarding the Apache-2.0 license, this library has an LGPL dependency which may go against the policy of some organizations such as ASF.*"

   ([README](https://github.com/MuntashirAkon/libadb-android#license)). The upstream author is telling you the LGPL dependency is the problem, not his code. Write your Apache-2.0 election into your own NOTICE, because the POM will not record it for you.
3. **The upstream README also warns the library has never had a security audit** ("This library has never gone through a security audit", [README](https://github.com/MuntashirAkon/libadb-android#readme)) — relevant to due diligence, not to licensing.
4. **Neither AAR ships licence files.** Verified by listing the artefacts: `libadb-android-3.1.1.aar` contains only `R.txt`, `AndroidManifest.xml`, `classes.jar`, `annotations.zip`, `aar-metadata.properties`; `spake2-android-2.2.1.aar` contains `R.txt`, `AndroidManifest.xml`, `classes.jar`, `aar-metadata.properties`, and `jni/{arm64-v8a,armeabi-v7a,x86,x86_64}/libspake2.so`. Notices in your APK are therefore entirely your responsibility.
5. **`spake2-android` is not pure Java.** `classes.jar` holds two classes (`io.github.muntashirakon.crypto.spake2.Spake2Context`, `Spake2Role`); the SPAKE2 maths lives in a stripped NDK r27 native library per ABI (e.g. 28,192 bytes for arm64-v8a). `Spake2Context` exposes `private static native long allocNewContext(int, byte[], byte[])` and friends, plus `setDisablePasswordScalarHack(boolean)` — a mirror of BoringSSL's switch. That is a second copy of BoringSSL-derived crypto entering your APK, under LGPL terms.
6. **Only the pairing path touches the LGPL code.** `libadb-android`'s pairing classes are `io.github.muntashirakon.adb.PairingAuthCtx` and `PairingConnectionCtx`; `PairingAuthCtx` holds `private final io.github.muntashirakon.crypto.spake2.Spake2Context mSpake2Ctx` (verified with `javap` on the AAR's `classes.jar`). `AdbConnection`, `AdbStream`, `AdbProtocol` do not reference SPAKE2 at all.

---

## 2. What LGPL-3.0 actually requires of a closed APK

Text quoted from the LGPL-3.0 as published by the FSF ([lgpl-3.0.txt](https://www.gnu.org/licenses/lgpl-3.0.txt)); the same document is the `LICENSE` of `spake2-java`.

### §4, opening paragraph

> "You may convey a Combined Work under terms of your choice that, taken together, effectively do not restrict modification of the portions of the Library contained in the Combined Work and reverse engineering for debugging such modifications, if you also do each of the following:"

### §4(a)–(c) — notices

> "a) Give prominent notice with each copy of the Combined Work that the Library is used in it and that the Library and its use are covered by this License.
>
> b) Accompany the Combined Work with a copy of the GNU GPL and this license document.
>
> c) For a Combined Work that displays copyright notices during execution, include the copyright notice for the Library among these notices, as well as a reference directing the user to the copies of the GNU GPL and this license document."

### §4(d) — the relink clause, which is the whole problem

> "d) Do one of the following:
>
> 0) Convey the Minimal Corresponding Source under the terms of this License, and the Corresponding Application Code in a form suitable for, and under terms that permit, the user to recombine or relink the Application with a modified version of the Linked Version to produce a modified Combined Work, in the manner specified by section 6 of the GNU GPL for conveying Corresponding Source.
>
> 1) Use a suitable shared library mechanism for linking with the Library. A suitable mechanism is one that (a) uses at run time a copy of the Library already present on the user's computer system, and (b) will operate properly with a modified version of the Library that is interface-compatible with the Linked Version."

### §4(e) — installation information

> "e) Provide Installation Information, but only if you would otherwise be required to provide such information under section 6 of the GNU GPL, and only to the extent that such information is necessary to install and execute a modified version of the Combined Work produced by recombining or relinking the Application with a modified version of the Linked Version."

### §6 — revised versions (why the "or later" wording matters)

> "Each version is given a distinguishing version number. If the Library as you received it specifies that a certain numbered version of the GNU Lesser General Public License "or any later version" applies to it, you have the option of following the terms and conditions either of that published version or of any later version published by the Free Software Foundation."

`spake2-java` ships the plain LGPL-3.0 text with no "or later" statement, so you are pinned to LGPL-3.0; there is no newer version to migrate to.

### The GPL-3.0 §6 machinery that §4(d)(0) and §4(e) import

From [GPL-3.0](https://www.gnu.org/licenses/gpl-3.0.txt):

> "6. Conveying Non-Source Forms.
>
> You may convey a covered work in object code form under the terms of sections 4 and 5, provided that you also convey the machine-readable Corresponding Source under the terms of this License, in one of these ways:"

> "A "User Product" is either (1) a "consumer product", which means any tangible personal property which is normally used for personal, family, or household purposes, or (2) anything designed or sold for incorporation into a dwelling."

> ""Installation Information" for a User Product means any methods, procedures, authorization keys, or other information required to install and execute modified versions of a covered work in that User Product from a modified version of its Corresponding Source. The information must suffice to ensure that the continued functioning of the modified object code is in no case prevented or interfered with solely because modification has been made."

> "If you convey an object code work under this section in, or with, or specifically for use in, a User Product, and the conveying occurs as part of a transaction in which the right of possession and use of the User Product is transferred to the recipient in perpetuity or for a fixed term (regardless of how the transaction is characterized), the Corresponding Source conveyed under this section must be accompanied by the Installation Information."

An Android phone bought by your user is a "User Product" on any reading. Your APK is conveyed "specifically for use in" it. So the moment you pick §4(d)(0), §4(e) pulls in the installation-information duty: whatever is needed to install and *run* a relinked build — including a working signing path and instructions — has to be conveyed.

### What a closed APK must therefore ship

1. Prominent notice that `spake2-android` 2.2.1 is used and covered by LGPL-3.0 (§4(a)).
2. Copies of both the GPL-3.0 and LGPL-3.0 texts (§4(b)).
3. The library's copyright notice in your in-app licence screen, plus a pointer to those texts (§4(c)).
4. A §4(d) route:
   - **§4(d)(0)**: the Minimal Corresponding Source (the `spake2-java` sources, i.e. `Spake2Context`/`Spake2Role` plus the native SPAKE2 sources) **and** your "Corresponding Application Code ... in a form suitable for, and under terms that permit, the user to recombine or relink" — for a closed app that means shipping app object code a user can relink with a modified library, plus the build recipe to produce a signed installable APK; or
   - **§4(d)(1)**: nothing you can do — the library must already be on the user's system and you must link against it at run time.
5. §4(e): installation information if you took §4(d)(0).

### Why "the .jar/.class files are already inside the APK" is not sufficient

Three independent reasons, each fatal on its own:

1. **DEX is not an object format you can relink.** The APK carries `classes.dex`, "class definitions and their associated adjunct data" for the ART runtime ([dex format](https://source.android.com/docs/core/runtime/dex-format)), produced by a compiler that has already inlined, desugared and merged every dependency. There is no linker that consumes DEX plus a modified library and emits a new APK; §4(d)(0)'s "recombine or relink ... in the manner specified by section 6" cannot be performed on what is in the APK.
2. **The native library is not user-replaceable either.** `libspake2.so` sits inside the same signed archive. Any edit invalidates the signature — "If you sign your APK using `apksigner` and make further changes to the APK, the APK's signature is invalidated" ([apksigner docs](https://developer.android.com/tools/apksigner)) — and re-signing needs your private key. A `.so` inside a signed APK is not "a copy of the Library already present on the user's computer system" in the §4(d)(1) sense; it is your build artefact, and the user cannot swap it.
3. **The Java side is bound at build time.** `PairingAuthCtx` references `io.github.muntashirakon.crypto.spake2.Spake2Context` by name in its compiled constant pool. There is no Java-level equivalent of `LD_LIBRARY_PATH` for that reference; substituting the class means rebuilding the app.

Practical corollary: if you keep LGPL-3.0, the *only* defensible structure is a §4(d)(0) bundle — library source, your app's relinkable object code, a full build recipe, a working re-signing path, and installation instructions — which is indistinguishable, commercially, from publishing your app's build. That is why the recommendation is to remove the dependency rather than to document it.

---

## 3. Alternative A — Shizuku's pairing implementation

### Licence and location (verified)

- Repository licence: Apache-2.0 ([Shizuku LICENSE](https://github.com/RikkaApps/Shizuku/blob/master/LICENSE)).
- Path: `manager/src/main/jni/adb_pairing.cpp` — confirmed present on `master`; the file implements `PairingContext_Constructor`, `_Msg`, `_InitCipher`, `_Encrypt`, `_Decrypt`, `_Destroy`, with the ADB identity strings `"adb pair client"` / `"adb pair server"` and the HKDF info `"adb pairing_auth aes-128-gcm key"` ([source](https://github.com/RikkaApps/Shizuku/blob/master/manager/src/main/jni/adb_pairing.cpp)). The two identity strings are the same constants AOSP's own pairing code uses ([pairing_auth.cpp](https://android.googlesource.com/platform/packages/modules/adb/+/refs/heads/main/pairing_auth/pairing_auth.cpp)).
- Built as a shared library named `adb` → `libadb.so` and **statically linked** against BoringSSL crypto:

  ```cmake
  add_library(adb SHARED adb_pairing.cpp misc.cpp)
  target_link_libraries(adb log boringssl::crypto_static cxx::cxx)
  ```

  ([CMakeLists.txt](https://github.com/RikkaApps/Shizuku/blob/master/manager/src/main/jni/CMakeLists.txt)).
- BoringSSL arrives as a prefab dependency pinned in Shizuku's build: `implementation 'io.github.vvb2060.ndk:boringssl:20250114'`, alongside `org.lsposed.libcxx:libcxx:27.0.12077973` ([manager/build.gradle](https://github.com/RikkaApps/Shizuku/blob/master/manager/build.gradle)). **20250114 predates BoringSSL's relicensing**, which matters below.
- The JNI class name is hard-wired: `env->RegisterNatives(env->FindClass("moe/shizuku/manager/adb/PairingContext"), ...)` with signatures `nativeConstructor(Z[B)J`, `nativeMsg(J)[B`, `nativeInitCipher(J[B)Z`, `nativeEncrypt(J[B)[B`, `nativeDecrypt(J[B)[B`, `nativeDestroy(J)V`. On the Java side that class is a file-level `private class PairingContext` inside `AdbPairingClient.kt` (compiled to the top-level JVM name `moe.shizuku.manager.adb.PairingContext`), loading `System.loadLibrary("adb")` ([AdbPairingClient.kt](https://github.com/RikkaApps/Shizuku/blob/master/manager/src/main/java/moe/shizuku/manager/adb/AdbPairingClient.kt)).

Reusing a Shizuku-built `libadb.so` as a binary therefore forces you to recreate that exact FQCN and method signatures. Compiling the `.cpp` yourself (Apache-2.0 permits it) lets you change the one string to your own class and removes the coupling — the modification just needs its own notice.

### BoringSSL licence — two states, and the date is the hinge

**Current upstream (what you get if you build today):** Apache-2.0.

> "Switch the license to Apache 2.0, matching OpenSSL upstream" — commit `33d1049b1f730d2725bb09b2256fd5fe4c46b17e`, 2025-02-03 ([commit](https://github.com/google/boringssl/commit/33d1049b1f730d2725bb09b2256fd5fe4c46b17e)); the same message notes fiat-crypto moves from MIT to Apache-2.0. The repository [LICENSE](https://github.com/google/boringssl/blob/main/LICENSE) is now the plain Apache-2.0 text, and there is **no `NOTICE` file** at the repo root (verified: `contents/NOTICE` → 404), so Apache-2.0 §4(d) has nothing extra to carry; §4(a) still obliges you to give recipients a copy of the licence: "You must give any other recipients of the Work or Derivative Works a copy of this License".

**Anything built before that date (including Shizuku's pinned `20250114`):** the old composite licence, which is the one that actually ships in Shizuku today.

> "BoringSSL is a fork of OpenSSL. As such, large parts of it fall under OpenSSL licensing. Files that are completely new have a Google copyright and an ISC license. ... The MIT license, for third_party/fiat, which, unlike other third_party directories, is compiled into non-test libraries, is included below."

([LICENSE at the parent of the relicense commit](https://github.com/google/boringssl/blob/bc5a527fd66a599a1c8e7a01e9b6b9e4c19f8e62/LICENSE) — any commit before 2025-02-03 carries this text). Two sentences in it are the ones you must reproduce in a binary redistribution:

> "3. All advertising materials mentioning features or use of this software must display the following acknowledgment: "This product includes software developed by the OpenSSL Project for use in the OpenSSL Toolkit. (http://www.openssl.org/)""

> "6. Redistributions of any form whatsoever must retain the following acknowledgment: "This product includes software developed by the OpenSSL Project for use in the OpenSSL Toolkit (http://www.openssl.org/)""

and, from the original SSLeay licence:

> "3. All advertising materials mentioning features or use of this software must display the following acknowledgement: "This product includes cryptographic software written by Eric Young (eay@cryptsoft.com)""

plus the ISC notice for new BoringSSL files and the MIT notice for `third_party/fiat`.

### What that means for your NOTICE

| BoringSSL snapshot you link | Obligations |
|---|---|
| **≥ 2025-02-03** (e.g. `io.github.vvb2060.ndk:boringssl:20251124`, whose version string post-dates the relicense — [Maven metadata](https://repo1.maven.org/maven2/io/github/vvb2060/ndk/boringssl/maven-metadata.xml)) | Apache-2.0 only: attribute "The BoringSSL Authors", ship the Apache-2.0 text. |
| **< 2025-02-03** (Shizuku's `20250114`, or reusing their prebuilt `libadb.so`) | OpenSSL + SSLeay advertising acknowledgments (two fixed sentences), ISC notice, fiat MIT notice, plus the Apache-2.0 text for the surrounding build. |

Both are permissive — this is attribution work, not a copyleft problem — but the pre-2025 wording imposes *fixed sentences*, so copy them exactly.

### Real redistribution prior art

**Jiumi** (Apache-2.0, 3,421 stars — [repo](https://github.com/ybblab/Jiumi), [NOTICE](https://github.com/ybblab/Jiumi/blob/main/NOTICE)) does precisely the recommended build, and its wording is the model:

> "1. Shizuku (moe.shizuku.manager.adb / libadb.so)
>    - JNI source: https://github.com/RikkaApps/Shizuku/tree/2650830c5b099ae0dd34fedf614d4f592ca05d65
>    - JNI license: Apache License 2.0; used for wireless ADB pairing.
>    - Statically linked BoringSSL source: https://github.com/google/boringssl/tree/571a7432a19592c620fa316abde47770dad4f82b
>    - BoringSSL retains its OpenSSL, original SSLeay, ISC and fiat-crypto MIT terms.
>      This product includes software developed by the OpenSSL Project for use in
>      the OpenSSL Toolkit (https://www.openssl.org/), and cryptographic software
>      written by Eric Young (eay@cryptsoft.com).
>    - Complete upstream licenses and notices are bundled under assets/licenses/libadb/."

**DD-Remote** (Apache-2.0, 600 stars — [NOTICE](https://github.com/ybblab/DD-Remote/blob/main/NOTICE)) adds provenance discipline and the licence-file map:

> "2. libadb.so, built from Shizuku's adb pairing JNI source (RikkaApps, Apache License 2.0) with statically linked BoringSSL (OpenSSL, SSLeay, ISC and fiat-crypto MIT terms) and the NDK C++ runtime. Source locks, build recipe and provenance are in host/android/third_party/libadb; licences in host/android/adb/src/main/assets/licenses/."

Note what both do that a lazy NOTICE does not: they pin the upstream commit for each component, name the build product, and say where the full texts live in the APK. Do the same.

---

## 4. Alternative B — the pure-Kotlin / pure-Java options

### `github.com/dinbtechit/spake2-boringssl` — viable, but young and unaudited

| Check | Result |
|---|---|
| Licence | Apache-2.0 — GitHub licence metadata `apache-2.0` ([API](https://api.github.com/repos/dinbtechit/spake2-boringssl)); repo ships `LICENSE` and `NOTICE` ([repo](https://github.com/dinbtechit/spake2-boringssl)) |
| Popularity / age | **0 stars, 0 forks**, created 2026-12-03T01:17:40Z, last push 2026-12-03T02:45:20Z, 73 KB, Kotlin ([API](https://api.github.com/repos/dinbtechit/spake2-boringssl)) |
| Claimed compatibility | "SPAKE2 over Edwards25519 in pure Kotlin (usable from Java), wire-compatible with BoringSSL and therefore with Android's ADB wireless-debugging pairing" ([README](https://github.com/dinbtechit/spake2-boringssl)) |
| Provenance | "Written from BoringSSL's SPAKE2 (`crypto/curve25519/spake25519.cc`, Apache-2.0), with field arithmetic following TweetNaCl (public domain) ... No code from other SPAKE2 implementations was used." |
| Security posture | "**Status: 0.x, not audited.**" and "The JVM gives no formal timing guarantees, so treat this as best effort." |
| Testing | `BoringSslInteropTest` runs both roles against a real BoringSSL C helper, but is skipped unless `BSSL_SPAKE2` points at the helper ([README](https://github.com/dinbtechit/spake2-boringssl)) |

Assessment: licence-clean, dependency-free, and architecturally the most convenient (no NDK, no per-ABI `.so` to package). But it is a one-month-old, single-author, zero-audience implementation of the exact primitive that authenticates a six-digit code against an active MITM window. Adopting it means you become the reviewer. Acceptable only with (i) the interop harness run in your own CI against the BoringSSL version you target, (ii) an independent read of the constant-time field arithmetic, and (iii) a fixed commit hash, not a moving branch.

### `cryptography-cafe/spake2` — MIT, but it is an empty template, and RFC 9382 is the wrong protocol

- Licence: MIT, "Copyright (c) 2019 Jack Grigg" ([LICENSE](https://raw.githubusercontent.com/cryptography-cafe/spake2/master/LICENSE)).
- Contents: the only implementation source file under `src/main/java/cafe/cryptography/spake2/` is the Gradle scaffold:

  ```java
  public class Library {
      public boolean someLibraryMethod() {
          return true;
      }
  }
  ```

  ([Library.java](https://github.com/cryptography-cafe/spake2/blob/master/src/main/java/cafe/cryptography/spake2/Library.java)); 8 commits, last one 2019-07-23 ([repo](https://github.com/cryptography-cafe/spake2)). There is no SPAKE2 implementation to depend on.

**Even if there were, RFC 9382 SPAKE2 is not ADB's SPAKE2.** ADB calls BoringSSL's `SPAKE2_CTX_new` / `SPAKE2_generate_msg` / `SPAKE2_process_msg` directly ([AOSP pairing_auth.cpp](https://android.googlesource.com/platform/packages/modules/adb/+/refs/heads/main/pairing_auth/pairing_auth.cpp)), and BoringSSL derives its group elements from its own seeds — the source carries the generator and the comment "edwards25519 point generation seed (M)" / "(N)" in its precomputation tables ([spake25519.cc](https://github.com/google/boringssl/blob/main/crypto/curve25519/spake25519.cc)). RFC 9382 instead fixes M and N per group in its Table 1 or derives them with RFC 9380 `hash_to_curve`, and derives the password scalar with a memory-hard function: "we fix two elements, M and N, in the prime-order subgroup of G, as defined in Table 1 of this document for common groups" and "we also assume A and B share integer w; typically, w = MHF(pw) mod p" ([RFC 9382 §3.2](https://www.rfc-editor.org/rfc/rfc9382.html#section-3.2)). A clean statement of the divergence:

> "The wire protocol (blinded messages) implements BoringSSL's SPAKE2 variant, **not** RFC 9382. The two are not interoperable (different M/N constants, transcript format, and key schedule)."

([deviceio/spake2 README](https://github.com/deviceio/spake2/blob/main/README.md) — an independent Apache-2.0 Elixir implementation that deliberately targets BoringSSL; it also notes that with a six-digit PIN "the shared secret can be brute-forced offline from a captured transcript").

So: an RFC 9382 library, whatever its licence, will not pair with `adbd`. Any candidate must be validated against BoringSSL bytes, not against the RFC.

---

## 5. Dropping `spake2-android` in Gradle

### Exact coordinates

- Group: `com.github.MuntashirAkon.spake2-java`
- Module: `spake2-android`
- Version: `2.2.1`

(`libadb-android`'s POM and Gradle module metadata both declare it under `<scope>runtime</scope>` / `java-runtime`, so the exclusion applies to the runtime classpath.)

### Exclusion

```groovy
dependencies {
    implementation('com.github.MuntashirAkon:libadb-android:3.1.1') {
        exclude group: 'com.github.MuntashirAkon.spake2-java', module: 'spake2-android'
    }
    // plus your own pairing implementation (see option (b) or (c))
}
```

Kotlin DSL equivalent:

```kotlin
implementation("com.github.MuntashirAkon:libadb-android:3.1.1") {
    exclude(group = "com.github.MuntashirAkon.spake2-java", module = "spake2-android")
}
```

### What breaks, precisely

- `io.github.muntashirakon.adb.PairingAuthCtx` holds `private final io.github.muntashirakon.crypto.spake2.Spake2Context mSpake2Ctx` (verified with `javap` on `libadb-android-3.1.1.aar` → `classes.jar`). With the dependency excluded, the class still compiles into the APK but cannot be instantiated: any code path that reaches `pair()` — i.e. `AbsAdbConnectionManager.pair(host, port, code)` — fails at runtime with `NoClassDefFoundError: io/github/muntashirakon/crypto/spake2/Spake2Context` (expected behaviour, not observed here; assert it in an instrumentation test before shipping).
- `PairingConnectionCtx` and its inner classes are affected the same way.
- **Nothing else breaks.** `AdbConnection`, `AdbStream`, `AdbProtocol`, `AdbConnectionManager.connect*` and `openStream()` have no SPAKE2 reference, so connecting to an already-paired `adbd` and opening streams is untouched. That is the whole point of the split: pairing is a one-shot provisioning step, transport is everything after it.

### Verification to put in CI

```bash
./gradlew :app:dependencies --configuration releaseRuntimeClasspath | grep -i spake2   # must be empty
unzip -l app-release.apk | grep -iE "spake2"                                          # must be empty
```

### One correctness trap when you do pairing yourself

The key you present during pairing is the key `adbd` remembers. AOSP's pairing exchanges a `PeerInfo` carrying the client's `ADB_RSA_PUB_KEY` inside the encrypted channel ([pairing_auth.cpp](https://android.googlesource.com/platform/packages/modules/adb/+/refs/heads/main/pairing_auth/pairing_auth.cpp)), and Shizuku's client sends exactly that (`PeerInfo(PeerInfo.Type.ADB_RSA_PUB_KEY.value, key.adbPublicKey)`) over a TLS socket, deriving the SPAKE2 password from the six-digit code **plus** TLS keying material (`Conscrypt.exportKeyingMaterial(sslSocket, "adb-label\u0000", null, 64)`) ([AdbPairingClient.kt](https://github.com/RikkaApps/Shizuku/blob/master/manager/src/main/java/moe/shizuku/manager/adb/AdbPairingClient.kt)). Your replacement pairing client must therefore use the *same* `PrivateKey`/`Certificate` that `AbsAdbConnectionManager.getPrivateKey()/getCertificate()` later presents, or pairing succeeds and `connect()` is still rejected.

---

## 6. Options compared

Effort and risk ratings are engineering judgement; the licence facts behind each column are the cited ones above.

| | (a) Ship as-is under LGPL-3.0 with a relink mechanism | (b) Shizuku Apache-2.0 JNI pairing | (c) `spake2-boringssl` Kotlin | (d) GPL-3.0 the whole app | (e) Require a PC for one-time pairing |
|---|---|---|---|---|---|
| **What you do** | Keep `spake2-android`; add LGPL/GPL texts, notice, source offer, and a §4(d)(0) relinkable app-object-code bundle + build recipe + installation information | Vendor `adb_pairing.cpp` into your own `.so` against a post-2025-02-03 BoringSSL; port the ~250-line pairing client; exclude `spake2-android`; ship NOTICE | Depend on a pinned commit of the Kotlin library; exclude `spake2-android`; ship Apache-2.0 notices | Relicense NetMode GPL-3.0 and publish sources | Keep pairing out of the app; user pairs from a workstation |
| **Effort** | Low to *look* compliant, very high to *be* compliant: publishing relinkable app object code, a reproducible build recipe, re-signing instructions, plus a maintained source-offer endpoint | 3–5 days: NDK + prefab build for 4 ABIs, JNI class naming, port TLS exporter + packet framing, key-consistency test matrix | 1–2 days: drop-in API is a near-literal match to `Spake2Context`; framing still yours to write | Build effort ~0; commercial effort enormous (source disclosure, no proprietary moat) | Low engineering, high UX cost; see caveat |
| **Legal risk** | **High.** Any court/audit reading of §4(d) will ask for relinkable application code; "we shipped the .jar in the APK" fails on three counts (§2). Residual risk stays forever and grows with every release | **Low.** Apache-2.0 for Shizuku code and for post-Feb-2025 BoringSSL; obligations are attribution + licence text. Pre-2025 BoringSSL adds two fixed acknowledgment sentences, still permissive | **Low.** Apache-2.0 | **None** for compliance; but GPL-3.0 obliges you to convey Corresponding Source to every user, and (like LGPL §4(e)) installation information for a User Product | **Low** — nothing copyleft ships |
| **Security risk** | Medium: `spake2-java` carries a second BoringSSL-derived blob you do not control and cannot patch; upstream states libadb "has never gone through a security audit" | **Lowest.** Same protocol code Shizuku ships to its own users on a BoringSSL you build and can patch on your own cadence | **Highest today.** 0 stars, created 2026-12-03, "not audited", JVM constant-time caveats; you are the first serious reviewer of the code that authenticates the pairing code | Unchanged from whatever you build | Medium, and see caveat |
| **Maintenance** | Ongoing: every app release must remain relinkable; source offer must stay live; LGPL text must ride along | Pin BoringSSL + Shizuku commit; rebuild `.so` per ABI when either moves; small surface (one C++ file you do not modify) | Pin a commit; track an unmaintained-looking repo; own the audit | Community PRs, forks, distro packaging | None in-app |
| **Verdict** | Only if the app is going open source anyway | **Recommended** | Fallback if the NDK is unacceptable | Strategic decision, not a licensing workaround | Not a substitute on its own |

**Caveat on (e):** pairing a workstation provisions *that workstation's* key. The documented flow is "you must pair your device to your workstation using a QR code or a pairing code" ([adb docs](https://developer.android.com/tools/adb#connect-to-a-device-over-wi-fi)), and `adbd` authorises whatever public key arrives in the pairing `PeerInfo`. A PC-side pairing therefore authorises the PC, not your app, so the app still cannot authenticate — unless it borrows the PC's key (bad) or you also ship root/Shizuku-based key injection (a different product). Treat (e) as "drop the feature", not "defer the feature".

---

## 7. Recommendation, spelled out

1. **Elect Apache-2.0 for `libadb-android` 3.1.1** and record the election in your NOTICE — the POM's licence field is `Other` with an empty URL, so your own attribution is the only durable evidence.
2. **Exclude `com.github.MuntashirAkon.spake2-java:spake2-android`** (§5) and delete every call to `pair()`.
3. **Build the pairing step yourself from Shizuku's JNI source**:
   - vendor `manager/src/main/jni/adb_pairing.cpp` + `adb_pairing.h` + `logging.h` + `misc.cpp` at a pinned Shizuku commit (Apache-2.0);
   - build with the NDK and CMake against `boringssl::crypto_static`, pinned to a snapshot **after 2025-02-03** so BoringSSL is Apache-2.0 (e.g. `io.github.vvb2060.ndk:boringssl:20251124`, whose version name postdates the relicense and which is listed in the Maven metadata alongside `-lto-ndk29` variants);
   - keep the registered class name in step with your own Java/Kotlin class (`RegisterNatives(FindClass(...))` in the `.cpp`), and note the edit as a modification under Apache-2.0 §4(b);
   - port the client side (TLS socket, `exportKeyingMaterial` with label `adb-label\0`, packet header version 1, `SPAKE2_MSG` then `PEER_INFO`) from `AdbPairingClient.kt`, sending the same RSA public key that `AbsAdbConnectionManager` will later present.
4. **Hand the paired key to `libadb-android`** for `connect()` and `openStream()` — no SPAKE2 code remains in the APK.
5. **Ship the NOTICE below plus the Apache-2.0 text** as `assets/licenses/Apache-2.0.txt`, surfaced in your in-app licence screen — Apache-2.0 §4(a) requires you to give recipients a copy of the licence, and since neither AAR carries a NOTICE file, this attribution list is the only place the upstream notices can live.

### NOTICE text to ship (recommended option b)

```text
NetMode
Copyright 2026 <Company>

This product includes software developed by <Company>,
licensed under the Apache License, Version 2.0.

========================================================================
Third-party software attributions
========================================================================

1. libadb-android 3.1.1 (io.github.muntashirakon.adb)
   - Source: https://github.com/MuntashirAkon/libadb-android
   - Copyright 2021 Muntashir Al-Islam
   - Dual licensed GPL-3.0-or-later or Apache-2.0. NetMode uses it under the
     Apache License, Version 2.0. Unmodified.
   - Licence text: assets/licenses/Apache-2.0.txt

2. ADB pairing JNI (libnetmode_pairing.so)
   - Derived from Shizuku, manager/src/main/jni/adb_pairing.cpp
     https://github.com/RikkaApps/Shizuku/tree/<SHIZUKU_COMMIT>
   - Copyright RikkaApps
   - Licensed under the Apache License, Version 2.0.
   - Modified: 2026, registered JNI class renamed from
     moe.shizuku.manager.adb.PairingContext to <your.class.Name>;
     no other functional changes.
   - Licence text: assets/licenses/Apache-2.0.txt

3. BoringSSL (statically linked into libnetmode_pairing.so)
   - Source: https://github.com/google/boringssl/tree/<BORINGSSL_COMMIT>
   - Copyright The BoringSSL Authors
   - Licensed under the Apache License, Version 2.0.
   - Licence text: assets/licenses/Apache-2.0.txt

4. AndroidX Annotation 1.9.1
   - Copyright The Android Open Source Project
   - Apache License, Version 2.0.
   - Licence text: assets/licenses/Apache-2.0.txt

5. Bouncy Castle Provider 1.81 (bcprov-jdk15to18), if retained
   - Copyright (c) 2000-2026 The Legion of the Bouncy Castle Inc.
     (https://www.bouncycastle.org)
   - Bouncy Castle Licence (MIT-style).
   - Licence text: assets/licenses/Bouncy-Castle.txt
```

### If you pin a BoringSSL older than 2025-02-03

Add these two sentences verbatim (they are required acknowledgments, not paraphrases):

```text
   - BoringSSL retains its OpenSSL, original SSLeay, ISC and fiat-crypto MIT
     terms. This product includes software developed by the OpenSSL Project
     for use in the OpenSSL Toolkit (http://www.openssl.org/), and
     cryptographic software written by Eric Young (eay@cryptsoft.com).
   - Full upstream notices: assets/licenses/boringssl-LICENSE.txt
```

### If you nevertheless choose the LGPL path (option a)

The NOTICE block must instead carry: LGPL-3.0 §4(a) notice for `spake2-android` 2.2.1 (Copyright Muntashir Al-Islam, LGPL-3.0), copies of GPL-3.0 **and** LGPL-3.0, the §4(d)(0) relink package (library source, app object code in relinkable form, build recipe, re-signing instructions), and the §4(e) installation information. Do not describe the APK contents as satisfying relinkability.

---

## Appendix A — sources

| Claim | Source |
|---|---|
| `libadb-android` 3.1.1 dependency set and licence field | https://jitpack.io/com/github/MuntashirAkon/libadb-android/3.1.1/libadb-android-3.1.1.pom |
| `libadb-android` dual licence election and LGPL caveat | https://github.com/MuntashirAkon/libadb-android/blob/master/COPYING · https://github.com/MuntashirAkon/libadb-android#license |
| `spake2-android` 2.2.1 = LGPL-3.0 | https://jitpack.io/com/github/MuntashirAkon/spake2-java/spake2-android/2.2.1/spake2-android-2.2.1.pom · https://github.com/MuntashirAkon/spake2-java/blob/master/LICENSE |
| androidx.annotation 1.9.1 = Apache-2.0 | https://dl.google.com/dl/android/maven2/androidx/annotation/annotation/1.9.1/annotation-1.9.1.pom |
| Bouncy Castle 1.81 licence | https://repo1.maven.org/maven2/org/bouncycastle/bcprov-jdk15to18/1.81/bcprov-jdk15to18-1.81.pom · https://www.bouncycastle.org/licence.html |
| LGPL-3.0 §4, §4(a)–(e), §6 | https://www.gnu.org/licenses/lgpl-3.0.txt |
| GPL-3.0 §6, "User Product", "Installation Information" | https://www.gnu.org/licenses/gpl-3.0.txt |
| DEX is runtime bytecode, not a linkable object format | https://source.android.com/docs/core/runtime/dex-format |
| Editing a signed APK invalidates the signature | https://developer.android.com/tools/apksigner |
| Android 14 restricts loading code from writable files | https://developer.android.com/about/versions/14/behavior-changes-14#safer-dynamic-code-loading |
| Shizuku licence (Apache-2.0) | https://github.com/RikkaApps/Shizuku/blob/master/LICENSE |
| Shizuku pairing JNI source and JNI class coupling | https://github.com/RikkaApps/Shizuku/blob/master/manager/src/main/jni/adb_pairing.cpp |
| Shizuku links BoringSSL statically | https://github.com/RikkaApps/Shizuku/blob/master/manager/src/main/jni/CMakeLists.txt |
| Shizuku pins `boringssl:20250114`, `libcxx:27.0.12077973` | https://github.com/RikkaApps/Shizuku/blob/master/manager/build.gradle |
| Shizuku client: TLS exporter, PeerInfo, packet framing | https://github.com/RikkaApps/Shizuku/blob/master/manager/src/main/java/moe/shizuku/manager/adb/AdbPairingClient.kt |
| BoringSSL relicensed to Apache-2.0 on 2025-02-03 | https://github.com/google/boringssl/commit/33d1049b1f730d2725bb09b2256fd5fe4c46b17e |
| Current BoringSSL licence (Apache-2.0, no NOTICE file) | https://github.com/google/boringssl/blob/main/LICENSE · https://api.github.com/repos/google/boringssl/contents/NOTICE |
| Pre-2025 BoringSSL composite licence and acknowledgment sentences | https://github.com/google/boringssl/blob/bc5a527fd66a599a1c8e7a01e9b6b9e4c19f8e62/LICENSE |
| `vvb2060:boringssl` available versions (incl. 20251124) | https://repo1.maven.org/maven2/io/github/vvb2060/ndk/boringssl/maven-metadata.xml |
| ADB uses BoringSSL SPAKE2 with `adb pair client` / `adb pair server` | https://android.googlesource.com/platform/packages/modules/adb/+/refs/heads/main/pairing_auth/pairing_auth.cpp |
| BoringSSL SPAKE2 M/N seeds (non-RFC derivation) | https://github.com/google/boringssl/blob/main/crypto/curve25519/spake25519.cc |
| RFC 9382 M/N and `w = MHF(pw) mod p` | https://www.rfc-editor.org/rfc/rfc9382.html#section-3.2 |
| "not interoperable" statement about BoringSSL vs RFC 9382 | https://github.com/deviceio/spake2/blob/main/README.md |
| `spake2-boringssl` licence, age, stars, audit status | https://api.github.com/repos/dinbtechit/spake2-boringssl · https://github.com/dinbtechit/spake2-boringssl |
| `cryptography-cafe/spake2` is MIT and an empty template | https://raw.githubusercontent.com/cryptography-cafe/spake2/master/LICENSE · https://github.com/cryptography-cafe/spake2/blob/master/src/main/java/cafe/cryptography/spake2/Library.java |
| Real-world NOTICE prior art | https://github.com/ybblab/Jiumi/blob/main/NOTICE · https://github.com/ybblab/DD-Remote/blob/main/NOTICE |
| Wireless debugging pairs a device to a workstation | https://developer.android.com/tools/adb#connect-to-a-device-over-wi-fi |

## Appendix B — how the artefact claims were checked

- Dependency graph and licence names: read from the JitPack POM and the Gradle module metadata of `libadb-android:3.1.1` (both fetched 2026-12-23).
- AAR contents: `libadb-android-3.1.1.aar` and `spake2-android-2.2.1.aar` downloaded from JitPack and listed; neither contains a licence or notice file; `spake2-android` contains `libspake2.so` for four ABIs.
- `PairingAuthCtx` → `Spake2Context` reference: `javap -classpath classes.jar -p io.github.muntashirakon.adb.PairingAuthCtx` on the extracted `libadb` AAR.
- `libspake2.so`: ELF aarch64 shared object, "for Android 21, built by NDK r27 (12077973)", stripped.
- Licence texts: GPL-3.0 fetched from gnu.org; the LGPL-3.0 text read is the copy shipped as `spake2-java`'s `LICENSE` (same LGPL-3.0 text as gnu.org). §4 and §6 quotations were checked string-for-string against those files.
- Not verified here (needs a build): that exclusion alone yields a working APK without `pair()`, and that a renamed JNI class pairs successfully. Both are cheap instrumentation-test items and should gate the migration.

---

# Decision and implementation (2026-12-23)

**Decision taken: Option 1 — build our own Apache-2.0 native pairing library.** The LGPL dependency is
gone from the shipped APK, not merely documented.

## What changed in the graph

| Before | After |
|---|---|
| `com.github.MuntashirAkon.spake2-java:spake2-android:2.2.1` (LGPL-3.0, four ABI `libspake2.so`) | excluded in `app/build.gradle.kts` |
| — | `app/src/main/java/io/github/muntashirakon/crypto/spake2/{Spake2Context,Spake2Role}.java` — our re-implementation of the same API, Apache-2.0 |
| — | `app/src/main/cpp/spake2_jni.cpp` + `libnetmode_pairing.so` (1,324,920 bytes, arm64-v8a), Apache-2.0, statically linked against BoringSSL |

`gradle :app:dependencies --configuration releaseRuntimeClasspath` now resolves exactly:

```
com.github.MuntashirAkon:libadb-android:3.1.1        Apache-2.0 (elected from the dual licence)
androidx.annotation:annotation:1.9.1                 Apache-2.0
androidx.annotation:annotation-jvm:1.9.1             Apache-2.0
org.jetbrains:annotations:13.0                       Apache-2.0
org.bouncycastle:bcprov-jdk15to18:1.87               Bouncy Castle Licence
org.bouncycastle:bcpkix-jdk15to18:1.87               Bouncy Castle Licence
org.bouncycastle:bcutil-jdk15to18:1.87               Bouncy Castle Licence
org.conscrypt:conscrypt-android:2.5.3                Apache-2.0
```

No `spake2` string appears anywhere in that graph (`grep -c spake2` → 0) and none in the APK listing
(`unzip -l … | grep -ci spake2` → 0).

## Pinned inputs

| Component | Revision | Licence | Evidence |
|---|---|---|---|
| BoringSSL | `ddb2ca4b48fca9a1c468d83dc513b837331843ac` (2025-07-31) | Apache-2.0 | `third_party/boringssl/LICENSE` at that commit; fetched by `third_party/fetch-deps.sh` |
| AOSP `platform/packages/modules/adb/pairing_auth` | read as the protocol reference (`pairing_auth.cpp` / `SPAKE2_*` usage) | Apache-2.0 | the JNI shim calls the same BoringSSL functions with the same roles and framing |
| spake2-java (reference for the Java API shape only) | replaced | LGPL-3.0 — **not shipped** | — |

## Why this is protocol-identical, not a re-invention

libadb-android compiles against exactly one SPAKE2 type — `io.github.muntashirakon.crypto.spake2.Spake2Context`,
constructed with `Spake2Role.Alice`, `"adb pair client\0"`, `"adb pair server\0"` and then driven with
`generateMessage(password)` / `processMessage(theirMessage)`. Our class keeps that name and those
signatures, and forwards every byte to BoringSSL's `SPAKE2_CTX_new` / `SPAKE2_generate_msg` /
`SPAKE2_process_msg` — the functions AOSP's `pairing_auth` itself calls. Nothing above it changed: the
TLS-PSK connection, the AES-128-GCM layer, the HKDF info string and the PeerInfo protobuf exchange are
still libadb's, unmodified.

Interoperability was proven against real adbd, not against our own code — see "Interop tests" in
`docs/a53-acceptance-repeat.md`.
