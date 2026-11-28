package com.wearports.ai.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * API keys encrypted with an AES-GCM key that lives in the Android Keystore
 * (hardware-backed on Galaxy Watch). Only ciphertext touches SharedPreferences,
 * and allowBackup=false keeps it off cloud backups.
 */
class KeyVault(context: Context) {
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)
    private val _configured = MutableStateFlow(load())
    /** Which providers currently have a key. Never exposes the key itself. */
    val configured: StateFlow<Set<Provider>> = _configured

    /** Demo mode: every provider looks configured and the service answers with mock data. */
    @Volatile var demo = false
        set(v) { field = v; _configured.value = load() }

    fun get(p: Provider): String? =
        if (demo) DEMO_KEY else prefs.getString(p.id, null)?.let { runCatching { decrypt(it) }.getOrNull() }

    fun has(p: Provider) = p in _configured.value

    fun set(p: Provider, key: String?) {
        val clean = key?.trim()?.takeIf { it.isNotEmpty() }
        prefs.edit().apply {
            if (clean == null) remove(p.id) else putString(p.id, encrypt(clean))
        }.apply()
        _configured.value = load()
    }

    /** Masked preview, e.g. "sk-…9f2a", for confirming which key is stored. */
    fun preview(p: Provider): String? = get(p)?.let { k ->
        if (k.length <= 8) "••••" else k.take(3) + "…" + k.takeLast(4)
    }

    private fun load() = if (demo) Provider.entries.toSet() else Provider.entries.filter { prefs.contains(it.id) }.toSet()

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        val out = c.iv + c.doFinal(plain.toByteArray())
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun decrypt(enc: String): String {
        val raw = Base64.decode(enc, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, raw, 0, 12))
        return String(c.doFinal(raw, 12, raw.size - 12))
    }

    companion object {
        private const val ALIAS = "wearai_api_keys"
        const val DEMO_KEY = "demo-key-0000"
    }
}
