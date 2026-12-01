package io.github.milahajek.hayek

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Šifrování slov „datovým klíčem“ (AES-256-GCM). Datový klíč sám je zabalený klíčem v bezpečném čipu telefonu,
 * který jde použít jen přímo při ověření otiskem (viz SecureStore). Každý záznam je svázaný se svým místem (slotem),
 * takže záznamy nejde mezi sebou zaměnit.
 */
object SealBox {
    fun newKey(): ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }

    fun encrypt(key: ByteArray, slot: String, text: String): ByteArray {
        require(key.size == 32)
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(slot.toByteArray(Charsets.UTF_8))
        return iv + c.doFinal(text.toByteArray(Charsets.UTF_8))
    }

    fun decrypt(key: ByteArray, slot: String, record: ByteArray): String {
        require(key.size == 32 && record.size > 12 + 16)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, record.copyOfRange(0, 12)))
        c.updateAAD(slot.toByteArray(Charsets.UTF_8))
        return String(c.doFinal(record, 12, record.size - 12), Charsets.UTF_8)
    }
}
