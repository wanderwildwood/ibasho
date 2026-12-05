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
        private const val UNCHECKED = "UNCHECKED_"
    }

    private fun key(serverUrl: String) = PREFIX + serverUrl.trim().trimEnd('/')

    fun get(serverUrl: String): String =
        EncryptedSettingsRepository.getInstance(context).getString(key(serverUrl))

    /**
     * Keeps [token]. [checked] is false for a token typed on the Invite screen: nothing can test
     * a token without making an account, so the Invite screen keeps showing it for correction.
     */
    fun set(serverUrl: String, token: String, checked: Boolean = true) {
        val enc = EncryptedSettingsRepository.getInstance(context)
        enc.putString(key(serverUrl), token.trim().ifEmpty { null })
        enc.putString(UNCHECKED + key(serverUrl), if (checked) null else "1")
    }

    /** True when the kept token was typed by hand and has not made an account yet. */
    fun isUnchecked(serverUrl: String): Boolean =
        EncryptedSettingsRepository.getInstance(context).getString(UNCHECKED + key(serverUrl)).isNotEmpty()

    /** Forgets the token for [serverUrl]. */
    fun clear(serverUrl: String) = set(serverUrl, "")
}
