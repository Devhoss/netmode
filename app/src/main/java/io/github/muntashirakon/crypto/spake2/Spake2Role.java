// SPDX-License-Identifier: Apache-2.0
package io.github.muntashirakon.crypto.spake2;

/**
 * Which side of the SPAKE2 exchange a context plays.
 * <p>
 * The package and type names deliberately match the {@code spake2-android} artifact that libadb-android
 * was compiled against: libadb calls {@code io.github.muntashirakon.crypto.spake2.Spake2Context}
 * directly, so supplying our own implementation under the same name is what lets the LGPL dependency be
 * removed without touching libadb or the ADB pairing protocol.
 */
public enum Spake2Role {
    Alice,
    Bob
}
