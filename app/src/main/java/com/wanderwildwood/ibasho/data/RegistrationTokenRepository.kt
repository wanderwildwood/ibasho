package com.wanderwildwood.ibasho.data

import android.content.Context
import com.wanderwildwood.ibasho.utils.SingletonHolder


/**
 * A server's registration token, kept so this phone can invite someone (the join slice,
 * 2026-12-05: anyone in the family can invite, as in Life360). Upstream kept none; here it sits
 * in the encrypted settings, never in an export, one per server address.
 */
class RegistrationTokenRepository private constructor(private val context: Context) {

    companion object :
        SingletonHolder<RegistrationTokenRepository, Context>(::RegistrationTokenRepository) {
        private const val PREFIX = "KEY_REGISTRATION_TOKEN_"
    }

    private fun key(serverUrl: String) = PREFIX + serverUrl.trim().trimEnd('/')

    fun get(serverUrl: String): String =
        EncryptedSettingsRepository.getInstance(context).getString(key(serverUrl))

    fun set(serverUrl: String, token: String) {
        EncryptedSettingsRepository.getInstance(context).putString(key(serverUrl), token.trim().ifEmpty { null })
    }
}
