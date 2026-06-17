package com.fedflaee.smarthealth.security

import android.content.Context
import android.util.Base64
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

object ServerVerification {

    fun loadTAPublicKey(context: Context): PublicKey {

        val keyText = context.assets
            .open("ta_public.pem")
            .bufferedReader()
            .use { it.readText() }

        val cleaned = keyText
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace("\n", "")
            .trim()

        val decoded = Base64.decode(cleaned, Base64.DEFAULT)

        val spec = X509EncodedKeySpec(decoded)

        return KeyFactory
            .getInstance("RSA")
            .generatePublic(spec)
    }


    fun verifyServerCertificate(
        taPublicKey: PublicKey,
        serverId: String,
        serverPublicKey: String,
        signatureHex: String
    ): Boolean {

        val cleanedKey = serverPublicKey
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace("\n", "")
            .trim()

        val message = "$serverId:$serverPublicKey".toByteArray()

        val signatureBytes = signatureHex.chunked(2)
            .map { it.toInt(16).toByte() }
            .toByteArray()

        val sig = Signature.getInstance("SHA256withRSA")
        sig.initVerify(taPublicKey)
        sig.update(message)

        return sig.verify(signatureBytes)
    }
}