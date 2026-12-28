package com.panelark.core

import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

internal fun verifyEcdsa(bytes: ByteArray, signature: ByteArray, publicKey: ByteArray): Boolean {
    val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(publicKey))
    return Signature.getInstance("SHA256withECDSA").run { initVerify(key); update(bytes); verify(signature) }
}
