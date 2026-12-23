> **Status update (2026-12-23):** the LGPL-3.0 `spake2-android` component described in section 4 has
> been **removed** from the build and is no longer shipped. SPAKE2 now comes from our own
> `libnetmode_pairing.so`, compiled from `app/src/main/cpp/spake2_jni.cpp` against BoringSSL
> `ddb2ca4b48fca9a1c468d83dc513b837331843ac` (Apache-2.0). Section 4 is kept below as the historical
> record of what the boundary looked like; section 3.1 is the current notice for the native component.
> The authoritative current list is `docs/dependency-inventory.md`.

# Third-Party Notices — NetMode Bridge PoC

**Application:** NetMode Bridge PoC (closed-source)
**Package:** `com.hossam.netmode.bridgepoc`
**Release:** record the `versionName` of the build this notice ships with: `________`
**Platform:** Android 16 / One UI 8 (Samsung Galaxy A53 5G)
**Notice date:** 23 December 2026

This document lists every third-party component bundled in the NetMode Bridge PoC APK, the licence each is
distributed under, the copyright line that must be preserved, and where the full licence text is available —
both to recipients of this document and inside the app itself.

---

## 0. How these versions were established

Each entry below was read from the artefact's published metadata, not assumed. The two source documents are
libadb-android 3.1.1's JitPack POM plus its Gradle module metadata, and spake2's JitPack POM:

- `https://jitpack.io/io/github/muntashirakon/libadb-android/3.1.1/libadb-android-3.1.1.pom`
- `https://jitpack.io/io/github/muntashirakon/libadb-android/3.1.1/libadb-android-3.1.1.module`
- `https://jitpack.io/com/github/MuntashirAkon/spake2-java/spake2-android/2.2.1/spake2-android-2.2.1.pom`
- `https://raw.githubusercontent.com/MuntashirAkon/libadb-android/master/COPYING`

What ships *inside* each artefact (including whether it carries a licence file at all) was checked by listing
the published AAR and jar, not assumed — see §3 and §4.

Two findings from that reading that change what this notice must say:

1. **libadb-android 3.1.1 is dual-licensed**, not plain Apache-2.0. Its POM declares `<license><name>Other</name>`,
   while its `COPYING` file states `SPDX-License-Identifier: GPL-3.0-or-later or Apache-2.0`. A closed-source
   APK is only lawful here because this build **elects Apache-2.0** out of that dual grant. That election is a
   record worth keeping deliberately — see §1.
2. **Only one Bouncy Castle artefact is pulled in by these dependencies: `org.bouncycastle:bcprov-jdk15to18:1.81`.**
   libadb's module metadata requires exactly that. `bcprov-jdk18on`, `bcutil` and `bcpkix` do **not** appear in
   libadb 3.1.1's or spake2 2.2.1's metadata, so they are not here on libadb's account. If the app module declares
   them itself (for its own crypto), record them separately and hold them at **1.81** as well — see §3.4. Do not
   publish a notices file claiming `jdk18on` unless the resolved graph actually contains it.

---

## 1. Summary table

| # | Component | Coordinates | Version | Licence | Status |
|---|---|---|---|---|---|
| 1 | libadb-android | `io.github.muntashirakon:libadb-android` | 3.1.1 | GPL-3.0-or-later **or** Apache-2.0 (this build elects **Apache-2.0**) | Bundled — cleared |
| 2 | spake2-android | `com.github.MuntashirAkon.spake2-java:spake2-android` | 2.2.1 | LGPL-3.0 | Bundled — **PENDING REPLACEMENT** |
| 3 | Bouncy Castle Provider | `org.bouncycastle:bcprov-jdk15to18` | 1.81 | Bouncy Castle Licence (= MIT) | Bundled — cleared |
| 4 | AndroidX Annotation | `androidx.annotation:annotation` | 1.9.1 | Apache-2.0 | Bundled — cleared |
| 5 | Kotlin standard library | `org.jetbrains.kotlin:kotlin-stdlib` | floor 1.9.24, actual = app's Kotlin plugin version | Apache-2.0 | Bundled — **version to pin, see §5** |

These five are the complete closure of the two third-party chains this document was asked to document:
libadb-android 3.1.1 requires `androidx.annotation:annotation:1.9.1` and `bcprov-jdk15to18:1.81`;
`spake2-android:2.2.1` requires `androidx.annotation:annotation:1.9.1`; and
`androidx.annotation:annotation:1.9.1` requires `kotlin-stdlib:1.9.24`.

It is **not** necessarily the complete list for the APK. The app module's own dependencies (AndroidX core,
Compose, appcompat, OkHttp and the like, if present) are outside these two chains and outside what could be
read here. Anything they add needs its own section before release — §7 shows the one command that produces the
authoritative list. Treat the table above as verified-but-possibly-incomplete until that command has been run
against the shipping build.

---

## 2. Apache-2.0 components

Sections 2.1 and 2.2 are both Apache-2.0. The full licence text is reproduced once in **Appendix A** and applies
to each of them.

Apache-2.0 obligations met by this distribution:

- **(a) A copy of the licence travels with the software.** Appendix A of this file, plus
  `assets/licenses/Apache-2.0.txt` inside the APK (§6).
- **(b) Modified files must be marked.** No third-party file was modified; the AARs are consumed unmodified
  from their published coordinates. Nothing to mark.
- **(c) Copyright, patent, trademark and attribution notices must be retained.** The copyright lines in 2.1 and
  2.2 are retained here and in the packaged licence files.
- **(d) A `NOTICE` file must be carried if the upstream artefact ships one.** libadb-android's repository root
  contains `COPYING`, `LICENSES/`, `README.md` and `SERVICES.md`, and no `NOTICE` file; AndroidX's annotation
  artefact ships none either. This section therefore serves as the attribution display, which is the required
  fallback.

### 2.1 libadb-android 3.1.1

- **Name:** libadb-android ("ADB library for Android")
- **Coordinates:** `io.github.muntashirakon:libadb-android:3.1.1`
- **Author:** Muntashir Al-Islam — <https://github.com/MuntashirAkon/libadb-android>

**Licence election (record this decision, do not let it drift):**

> libadb-android is distributed under `SPDX-License-Identifier: GPL-3.0-or-later or Apache-2.0`.
> NetMode Bridge PoC elects the **Apache License, Version 2.0** branch of that dual licence for the
> `com.hossam.netmode.bridgepoc` application. The GPL-3.0-or-later branch is not relied upon and must not be
> relied upon by any derivative of this APK, because a GPL branch would make the closed-source application's
> corresponding source a distribution obligation.

**Required attribution sentence:**

> This product includes libadb-android 3.1.1, Copyright (C) Muntashir Al-Islam, developed by Muntashir Al-Islam
> (<https://github.com/MuntashirAkon/libadb-android>), licensed under the Apache License, Version 2.0.

**Copyright line to preserve:** `Copyright (C) Muntashir Al-Islam` (upstream `COPYING` names the project and
its contributors rather than a single year; the per-file headers in the library carry the year of writing).

**Full text:** Appendix A below; also `<repo>/LICENSES/Apache-2.0` upstream.

### 2.2 AndroidX Annotation 1.9.1

- **Name:** AndroidX Annotation
- **Coordinates:** `androidx.annotation:annotation:1.9.1`
- **Source:** <https://android.googlesource.com/platform/frameworks/support>

**Copyright line:** `Copyright (C) The Android Open Source Project` — the header form used in this artefact's
source files is `Copyright (C) 2013 The Android Open Source Project`; the year varies per file and must not be
rewritten.

**Required attribution sentence:**

> This product includes AndroidX Annotation 1.9.1, Copyright (C) The Android Open Source Project, licensed under
> the Apache License, Version 2.0.

**Full text:** Appendix A below.

**Note:** `androidx.annotation` is consumed as a Kotlin-multiplatform artefact. Only the JVM/Android variant is
packaged in this APK; the iOS, native and JS variants in the published metadata are not bundled and create no
obligation.

---

## 3. Bouncy Castle Provider — Bouncy Castle Licence

- **Name:** Bouncy Castle Provider (`bcprov-jdk15to18`)
- **Coordinates:** `org.bouncycastle:bcprov-jdk15to18:1.81`
- **Version:** **1.81** — required by libadb-android 3.1.1 (`runtime` scope). Confirmed present on Maven Central
  as `org/bouncycastle/bcprov-jdk15to18/1.81/`.
- **Author:** The Legion of the Bouncy Castle Inc. — <https://www.bouncycastle.org>
- **Licence:** Bouncy Castle Licence, which is the MIT licence verbatim, as published at
  <https://www.bouncycastle.org/licence.html>.

**Copyright line to preserve (as shipped in the 1.81 release, tag `r1rv81`):**

> Copyright (c) 2000–2023 The Legion of the Bouncy Castle Inc. (<https://www.bouncycastle.org>)

Do not advance this year to match the current date; it is upstream's notice for the version actually bundled.

**Required attribution sentence:**

> This product includes the Bouncy Castle Provider 1.81, Copyright (c) 2000–2023 The Legion of the Bouncy Castle
> Inc. (<https://www.bouncycastle.org>), licensed under the Bouncy Castle Licence (MIT).

**Full licence text (verbatim):**

```
Copyright (c) 2000-2023 The Legion of the Bouncy Castle Inc. (https://www.bouncycastle.org)

Permission is hereby granted, free of charge, to any person obtaining a copy of this software
and associated documentation files (the "Software"), to deal in the Software without restriction,
including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense,
and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so,
subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial
portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED,
INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR
PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE
LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
DEALINGS IN THE SOFTWARE.
```

`bcprov-jdk15to18-1.81.jar` carries **no** `META-INF` licence file — verified by listing the artefact. The text
is embedded as a Java class, `org/bouncycastle/LICENSE.class` (which is where the 2000–2023 line above was read
from), so the app must ship its own copy rather than rely on the jar. Packaged copy:
`assets/licenses/Bouncy-Castle-Licence.txt`; canonical published text:
<https://www.bouncycastle.org/licence.html>.

### 3.4 If `jdk18on`, `bcutil` or `bcpkix` are declared by the app module

The `jdk15to18` and `jdk18on` families are **different artefacts of the same library**, keyed to different
minimum Java levels; they are not interchangeable in one classpath, and running both means two copies of
`org.bouncycastle.*` in the dex. `bcutil` and `bcpkix` are companions of a provider of the same version — a
mismatch between `bcprov` and `bcpkix` versions fails at runtime, not at build time.

If the app's own dependency block adds any of them:

- Pin all of them to **1.81** to match libadb's `bcprov-jdk15to18:1.81`, or
- keep one family only and resolve `bcprov` for it at 1.81.

Whichever holds, each additional artefact gets **its own entry in the summary table** and the same required
attribution sentence above, with its own artifactId. Each embeds the identical text in its own
`org/bouncycastle/LICENSE.class`, so one `assets/licenses/Bouncy-Castle-Licence.txt` serves all of them — but the
table must list every artefact actually inside the APK. Confirm with the resolved graph (§7), not with the build file's intent.

---

## 4. spake2-android 2.2.1 — LGPL-3.0 — **PENDING REPLACEMENT**

> **STATUS: PENDING.** This component is scheduled for removal under the licensing report. It is documented
> here because it is inside the current build, and the LGPL-3.0 notice obligations below apply to every build
> that ships it. This section must not be deleted while the artefact is still in the APK; when the replacement
> lands, delete this section, remove the summary-table row, delete
> `assets/licenses/LGPL-3.0.txt` and `assets/licenses/GPL-3.0.txt` if nothing else needs them, and correct the
> APK's licence screen in the same change.

- **Name:** spake2-android (SPAKE2 implementation in Java, Android variant)
- **Coordinates:** `com.github.MuntashirAkon.spake2-java:spake2-android:2.2.1`
- **Note on naming:** the dependency is the `spake2-android` artefact of the `spake2-java` project. libadb
  3.1.1 requires `com.github.MuntashirAkon.spake2-java:spake2-android:2.2.1`, not an artefact called
  `spake2-java`; cite the coordinates exactly as above in the notice.
- **Author:** Muntashir Al-Islam — <https://github.com/MuntashirAkon/spake2-java>
- **Licence:** GNU Lesser General Public License, version 3.0 — declared in the POM as
  `<name>GNU Lesser General Public License v3.0</name>`. The shipped `LICENSE` is plain LGPL-3.0 with no "or
  later" clause, so the version is fixed at 3.0.
- **It is not pure Java.** Verified by listing the artefact: the AAR ships
  `jni/{arm64-v8a,armeabi-v7a,x86,x86_64}/libspake2.so`, and the SPAKE2 arithmetic lives in that native library
  (`Spake2Context` is a JNI wrapper). The LGPL obligation therefore covers a `.so` inside the signed APK as
  well as two Java classes — which is exactly why §4(d) cannot be satisfied here. The AAR carries no licence
  file of its own.

**Copyright line to preserve:**

> Copyright (C) 2021 Muntashir Al-Islam

**Required attribution sentence (this is the "prominent notice" LGPL-3.0 §4(a) demands):**

> This product includes spake2-android 2.2.1, Copyright (C) 2021 Muntashir Al-Islam
> (<https://github.com/MuntashirAkon/spake2-java>). This library is used in this product and the library and its
> use are covered by the GNU Lesser General Public License, version 3.0. A copy of the GNU General Public
> License, version 3.0 and of the GNU Lesser General Public License, version 3.0 accompanies this product.

**Full text pointers (LGPL-3.0 is not reproduced here — it is long, and a paraphrase is not acceptable):**

- LGPL-3.0: <https://www.gnu.org/licenses/lgpl-3.0.txt>
- GPL-3.0 (incorporated by reference by LGPL-3.0): <https://www.gnu.org/licenses/gpl-3.0.txt>
- Upstream copy as shipped: `LICENSE` at the root of the `spake2-java` repository
- Packaged copies for the in-app screen: `assets/licenses/LGPL-3.0.txt` and `assets/licenses/GPL-3.0.txt`

**Why LGPL-3.0 in a closed-source APK is a live problem, not a formality.** LGPL-3.0 §4 permits combining the
library into a proprietary work only if the recipient can relink the combined work against a modified version
of the library (§4(d)). An Android AAR is merged into the dex and cannot be swapped out by the recipient, so
that relink path has no practical equivalent in a signed APK unless its full corresponding source is published
and a rebuild path is offered. That is the reason this component is marked for replacement rather than
re-documented, and why it must not survive into a release build without a recorded decision to comply with §4
in full. **No `.so`, bytecode or asset of this library may be proguard-stripped or rewritten in a way that
obscures its origin** while the LGPL notice is being relied upon for it.

**Where the replacement plan lives:** `licensing-report.md` in this folder, §4 (why §4(d) fails for a signed
APK) and §5 (the Gradle exclusion plus vendoring Shizuku's Apache-2.0 `adb_pairing.cpp`). This notice should be
updated in the same change that lands that work, not afterwards.

**Interim obligations while the artefact is still bundled:** the §4(a) notice above must appear on the app's
licence screen; the two text files above must be in the APK; the copyright line must survive any Resource
Shrinking or R8 pass (it is a plain asset, so it will — but re-verify after enabling shrinking).

---

## 5. Kotlin standard library — Apache-2.0

- **Name:** Kotlin standard library
- **Coordinates:** `org.jetbrains.kotlin:kotlin-stdlib`
- **Version:** **to be pinned.** `androidx.annotation:annotation:1.9.1` declares `requires 1.9.24`, so 1.9.24 is
  the floor; the actual version in the APK is whatever the app module's Kotlin Gradle plugin resolves, which is
  normally newer. Read it from the resolved graph (§7) and replace this paragraph with the concrete version
  before publishing this notice. A notice that names a floor instead of a version is an unresolved item.
- **Author:** JetBrains s.r.o. — <https://kotlinlang.org>
- **Licence:** Apache-2.0, full text in Appendix A.

**Copyright line to preserve:** `Copyright 2010-<year> JetBrains s.r.o. and Kotlin Programming Language
contributors.` — take the year from the shipped artefact's `META-INF/LICENSE`; do not guess it.

**Required attribution sentence:**

> This product includes the Kotlin standard library version ____, Copyright 2010-<year> JetBrains s.r.o. and
> Kotlin Programming Language contributors, licensed under the Apache License, Version 2.0.

---

## 6. How these notices are reachable from the app

Distribution requires the notices to be reachable **without a network connection, without a paid tier and
without a browser** — a link to a website is not a copy of the licence.

**In the build:**

1. Full texts live at `assets/licenses/` with these exact names:
   `Apache-2.0.txt`, `Bouncy-Castle-Licence.txt`, `LGPL-3.0.txt`, `GPL-3.0.txt`.
2. An in-app licence screen reads those assets and lists every component in the §1 table with its version,
   licence and copyright line, followed by the full text. It must be reachable by navigation only — from the
   app's About/Settings surface, one or two taps from the first screen, no WebView and no internet permission
   needed.
3. This `third-party-notices.md` ships alongside the APK in every distributed copy (store listing file, sidecar
   in the download archive, or the product page's licence section), so the information exists outside the app
   too.

**To verify an actual build (do this before every release):**

```bash
# APK is a zip; check the four assets are present and non-empty
unzip -l app-release.apk | grep -E 'assets/licenses/(Apache-2.0|Bouncy-Castle-Licence|LGPL-3.0|GPL-3.0)\.txt'
```

On Windows without `unzip`, use `jar tf app-release.apk | findstr assets/licenses` or
`Expand-Archive` after renaming `app-release.apk` to `.zip`. A release build that lists fewer than four files
above is a failed release.

**Status of this section:** the asset paths and the screen's location are the contract this notice asserts. If
the shipped build puts them elsewhere, update this section and the app together — the obligation follows the
build, not this document.

---

## 7. Reproducing the dependency list

```bash
./gradlew :app:dependencies --configuration releaseRuntimeClasspath
```

Anything in that output whose group is not `android` or `com.hossam` must have a section in this file. Treat a
missing section as a release blocker. Re-run it whenever a dependency version changes, and update the notice
date at the top.

**Review triggers:** any version bump, any new dependency, removal of §4, any change to the licence screen, and
every release build.

---

## Appendix A — Apache License, Version 2.0

```
Apache License
Version 2.0, January 2004
http://www.apache.org/licenses/

TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION

1. Definitions.

"License" shall mean the terms and conditions for use, reproduction, and distribution as defined by Sections 1 through 9 of this document.

"Licensor" shall mean the copyright owner or entity authorized by the copyright owner that is granting the License.

"Legal Entity" shall mean the union of the acting entity and all other entities that control, are controlled by, or are under common control with that entity. For the purposes of this definition, "control" means (i) the power, direct or indirect, to cause the direction or management of such entity, whether by contract or otherwise, or (ii) ownership of fifty percent (50%) or more of the outstanding shares, or (iii) beneficial ownership of such entity.

"You" (or "Your") shall mean an individual or Legal Entity exercising permissions granted by this License.

"Source" form shall mean the preferred form for making modifications, including but not limited to software source code, documentation source, and configuration files.

"Object" form shall mean any form resulting from mechanical transformation or translation of a Source form, including but not limited to compiled object code, generated documentation, and conversions to other media types.

"Work" shall mean the work of authorship, whether in Source or Object form, made available under the License, as indicated by a copyright notice that is included in or attached to the work (an example is provided in the Appendix below).

"Derivative Works" shall mean any work, whether in Source or Object form, that is based on (or derived from) the Work and for which the editorial revisions, annotations, elaborations, or other modifications represent, as a whole, an original work of authorship. For the purposes of this License, Derivative Works shall not include works that remain separable from, or merely link (or bind by name) to the interfaces of, the Work and Derivative Works thereof.

"Contribution" shall mean any work of authorship, including the original version of the Work and any modifications or additions to that Work or Derivative Works thereof, that is intentionally submitted to Licensor for inclusion in the Work by the copyright owner or by an individual or Legal Entity authorized to submit on behalf of the copyright owner. For the purposes of this definition, "submitted" means any form of electronic, verbal, or written communication sent to the Licensor or its representatives, including but not limited to communication on electronic mailing lists, source code control systems, and issue tracking systems that are managed by, or on behalf of, the Licensor for the purpose of discussing and improving the Work, but excluding communication that is conspicuously marked or otherwise designated in writing by the copyright owner as "Not a Contribution."

"Contributor" shall mean Licensor and any individual or Legal Entity on behalf of whom a Contribution has been received by Licensor and subsequently incorporated within the Work.

2. Grant of Copyright License. Subject to the terms and conditions of this License, each Contributor hereby grants to You a perpetual, worldwide, non-exclusive, no-charge, royalty-free, irrevocable copyright license to reproduce, prepare Derivative Works of, publicly display, publicly perform, sublicense, and distribute the Work and such Derivative Works in Source or Object form.

3. Grant of Patent License. Subject to the terms and conditions of this License, each Contributor hereby grants to You a perpetual, worldwide, non-exclusive, no-charge, royalty-free, irrevocable (except as stated in this section) patent license to make, have made, use, offer to sell, sell, import, and otherwise transfer the Work, where such license applies only to those patent claims licensable by such Contributor that are necessarily infringed by their Contribution(s) alone or by combination of their Contribution(s) with the Work to which such Contribution(s) was submitted. If You institute patent litigation against any entity (including a cross-claim or counterclaim in a lawsuit) alleging that the Work or a Contribution incorporated within the Work constitutes direct or contributory patent infringement, then any patent licenses granted to You under this License for that Work shall terminate as of the date such litigation is filed.

4. Redistribution. You may reproduce and distribute copies of the Work or Derivative Works thereof in any medium, with or without modifications, and in Source or Object form, provided that You meet the following conditions:

(a) You must give any other recipients of the Work or Derivative Works a copy of this License; and

(b) You must cause any modified files to carry prominent notices stating that You changed the files; and

(c) You must retain, in the Source form of any Derivative Works that You distribute, all copyright, patent, trademark, and attribution notices from the Source form of the Work, excluding those notices that do not pertain to any part of the Derivative Works; and

(d) If the Work includes a "NOTICE" text file as part of its distribution, then any Derivative Works that You distribute must include a readable copy of the attribution notices contained within such NOTICE file, excluding those notices that do not pertain to any part of the Derivative Works, in at least one of the following places: within a NOTICE text file distributed as part of the Derivative Works; within the Source form or documentation, if provided along with the Derivative Works; or, within a display generated by the Derivative Works, if and wherever such third-party notices normally appear. The contents of the NOTICE file are for informational purposes only and do not modify the License. You may add Your own attribution notices within Derivative Works that You distribute, alongside or as an addendum to the NOTICE text from the Work, provided that such additional attribution notices cannot be construed as modifying the License.

You may add Your own copyright statement to Your modifications and may provide additional or different license terms and conditions for use, reproduction, or distribution of Your modifications, or for any such Derivative Works as a whole, provided Your use, reproduction, and distribution of the Work otherwise complies with the conditions stated in this License.

5. Submission of Contributions. Unless You explicitly state otherwise, any Contribution intentionally submitted for inclusion in the Work by You to the Licensor shall be under the terms and conditions of this License, without any additional terms or conditions. Notwithstanding the above, nothing herein shall supersede or modify the terms of any separate license agreement you may have executed with Licensor regarding such Contributions.

6. Trademarks. This License does not grant permission to use the trade names, trademarks, service marks, or product names of the Licensor, except as required for reasonable and customary use in describing the origin of the Work and reproducing the content of the NOTICE file.

7. Disclaimer of Warranty. Unless required by applicable law or agreed to in writing, Licensor provides the Work (and each Contributor provides its Contributions) on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied, including, without limitation, any warranties or conditions of TITLE, NON-INFRINGEMENT, MERCHANTABILITY, or FITNESS FOR A PARTICULAR PURPOSE. You are solely responsible for determining the appropriateness of using or redistributing the Work and assume any risks associated with Your exercise of permissions under this License.

8. Limitation of Liability. In no event and under no legal theory, whether in tort (including negligence), contract, or otherwise, unless required by applicable law (such as deliberate and grossly negligent acts) or agreed to in writing, shall any Contributor be liable to You for damages, including any direct, indirect, special, incidental, or consequential damages of any character arising as a result of this License or out of the use or inability to use the Work (including but not limited to damages for loss of goodwill, work stoppage, computer failure or malfunction, or any and all other commercial damages or losses), even if such Contributor has been advised of the possibility of such damages.

9. Accepting Warranty or Additional Liability. While redistributing the Work or Derivative Works thereof, You may choose to offer, and charge a fee for, acceptance of support, warranty, indemnity, or other liability obligations and/or rights consistent with this License. However, in accepting such obligations, You may act only on Your own behalf and on Your sole responsibility, not on behalf of any other Contributor, and only if You agree to indemnify, defend, and hold each Contributor harmless for any liability incurred by, or claims asserted against, such Contributor by reason of your accepting any such warranty or additional liability.

END OF TERMS AND CONDITIONS
```

---

## 3.1 `libnetmode_pairing.so` — our SPAKE2 binding (current)

Copyright 2026 the NetMode authors. Licensed under the Apache License, Version 2.0 (text in Appendix A).

This library contains our JNI shim plus a statically linked build of **BoringSSL**, pinned at commit
`ddb2ca4b48fca9a1c468d83dc513b837331843ac` (2025-07-31):

> BoringSSL is a fork of OpenSSL developed by Google. Copyright 2014-2025 Google Inc. and other
> contributors. Licensed under the Apache License, Version 2.0. See
> https://boringssl.googlesource.com/boringssl/+/ddb2ca4b48fca9a1c468d83dc513b837331843ac/LICENSE

The SPAKE2 roles, identity strings (`adb pair client`, `adb pair server`), message framing and key length
used by this library are those of the Android Open Source Project,
`platform/packages/modules/adb/pairing_auth` (Apache-2.0).

No OpenSSL/SSLeay acknowledgment is required at this revision: BoringSSL relicensed to Apache-2.0 on
2025-02-03, before the pinned commit.
