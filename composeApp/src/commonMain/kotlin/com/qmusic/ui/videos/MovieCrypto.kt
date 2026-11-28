package com.qmusic.ui.videos

// The two primitives a film player's hidden settings need (the Bepeak player keeps its video address in a CryptoJS-style
// AES box); every platform here is a JVM, so both sides are the standard library's.

/** MD5 of [data]. */
internal expect fun movieMd5(data: ByteArray): ByteArray

/** AES-CBC with PKCS#7 padding: the plain bytes, or null when the key or the data does not fit. */
internal expect fun movieAesCbcDecrypt(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray?
