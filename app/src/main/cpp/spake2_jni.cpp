// SPDX-License-Identifier: Apache-2.0
//
// JNI bridge between io.github.muntashirakon.crypto.spake2.Spake2Context and BoringSSL's SPAKE2.
//
// This deliberately adds nothing of its own: every value (roles, identity strings including their
// trailing NUL, password bytes, message framing, key length) is passed straight through to the
// SPAKE2_* functions in BoringSSL that AOSP's platform/packages/modules/adb/pairing_auth calls, so the
// wire transcript stays byte-identical to what adbd expects.
//
// Provenance: BoringSSL ddb2ca4b48fca9a1c468d83dc513b837331843ac (2025-07-31, Apache-2.0).

#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include <openssl/curve25519.h>

namespace {

uint8_t* copyBytes(JNIEnv* env, jbyteArray array, size_t* length) {
    *length = static_cast<size_t>(env->GetArrayLength(array));
    if (*length == 0) {
        return nullptr;
    }
    uint8_t* bytes = static_cast<uint8_t*>(malloc(*length));
    if (bytes == nullptr) {
        return nullptr;
    }
    env->GetByteArrayRegion(array, 0, static_cast<jsize>(*length),
                            reinterpret_cast<jbyte*>(bytes));
    return bytes;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_io_github_muntashirakon_crypto_spake2_Spake2Context_nativeCreate(
    JNIEnv* env, jclass, jint role, jbyteArray myName, jbyteArray theirName) {
    if (myName == nullptr || theirName == nullptr) {
        return 0;
    }
    size_t myNameLength = 0;
    size_t theirNameLength = 0;
    uint8_t* myNameBytes = copyBytes(env, myName, &myNameLength);
    uint8_t* theirNameBytes = copyBytes(env, theirName, &theirNameLength);

    SPAKE2_CTX* ctx = SPAKE2_CTX_new(role == 0 ? spake2_role_alice : spake2_role_bob,
                                     myNameBytes, myNameLength,
                                     theirNameBytes, theirNameLength);
    free(myNameBytes);
    free(theirNameBytes);
    return reinterpret_cast<jlong>(ctx);
}

JNIEXPORT jint JNICALL
Java_io_github_muntashirakon_crypto_spake2_Spake2Context_nativeGenerate(
    JNIEnv* env, jclass, jlong handle, jbyteArray password, jbyteArray out) {
    SPAKE2_CTX* ctx = reinterpret_cast<SPAKE2_CTX*>(handle);
    if (ctx == nullptr || password == nullptr || out == nullptr) {
        return -1;
    }
    size_t passwordLength = 0;
    uint8_t* passwordBytes = copyBytes(env, password, &passwordLength);
    if (passwordLength > 0 && passwordBytes == nullptr) {
        return -1;
    }

    size_t maxOut = static_cast<size_t>(env->GetArrayLength(out));
    uint8_t* buffer = static_cast<uint8_t*>(malloc(maxOut == 0 ? 1 : maxOut));
    if (buffer == nullptr) {
        free(passwordBytes);
        return -1;
    }
    size_t outLength = 0;
    int ok = SPAKE2_generate_msg(ctx, buffer, &outLength, maxOut, passwordBytes, passwordLength);
    free(passwordBytes);
    if (!ok) {
        free(buffer);
        return -1;
    }
    env->SetByteArrayRegion(out, 0, static_cast<jsize>(outLength),
                            reinterpret_cast<jbyte*>(buffer));
    free(buffer);
    return static_cast<jint>(outLength);
}

JNIEXPORT jint JNICALL
Java_io_github_muntashirakon_crypto_spake2_Spake2Context_nativeProcess(
    JNIEnv* env, jclass, jlong handle, jbyteArray theirMessage, jbyteArray outKey) {
    SPAKE2_CTX* ctx = reinterpret_cast<SPAKE2_CTX*>(handle);
    if (ctx == nullptr || theirMessage == nullptr || outKey == nullptr) {
        return -1;
    }
    size_t messageLength = 0;
    uint8_t* messageBytes = copyBytes(env, theirMessage, &messageLength);
    if (messageLength == 0 || messageBytes == nullptr) {
        free(messageBytes);
        return -1;
    }

    size_t maxOut = static_cast<size_t>(env->GetArrayLength(outKey));
    uint8_t* buffer = static_cast<uint8_t*>(malloc(maxOut == 0 ? 1 : maxOut));
    if (buffer == nullptr) {
        free(messageBytes);
        return -1;
    }
    size_t outLength = 0;
    int ok = SPAKE2_process_msg(ctx, buffer, &outLength, maxOut, messageBytes, messageLength);
    free(messageBytes);
    if (!ok) {
        free(buffer);
        return -1;
    }
    env->SetByteArrayRegion(outKey, 0, static_cast<jsize>(outLength),
                            reinterpret_cast<jbyte*>(buffer));
    free(buffer);
    return static_cast<jint>(outLength);
}

JNIEXPORT void JNICALL
Java_io_github_muntashirakon_crypto_spake2_Spake2Context_nativeFree(
    JNIEnv*, jclass, jlong handle) {
    SPAKE2_CTX* ctx = reinterpret_cast<SPAKE2_CTX*>(handle);
    if (ctx != nullptr) {
        SPAKE2_CTX_free(ctx);
    }
}

}  // extern "C"
