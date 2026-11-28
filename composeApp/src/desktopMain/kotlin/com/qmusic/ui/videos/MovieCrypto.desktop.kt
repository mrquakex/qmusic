package com.qmusic.ui.videos

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

internal actual fun movieMd5(data: ByteArray): ByteArray = MessageDigest.getInstance("MD5").digest(data)

internal actual fun movieAesCbcDecrypt(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray? = runCatching {
    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
    cipher.doFinal(data)
}.getOrNull()
