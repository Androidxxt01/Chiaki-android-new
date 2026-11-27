// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.regist

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.metallic.chiaki.common.SavedDataValidator

internal object PsnAccount {
    private const val PREFS = "psn_account_secure"
    private const val ACCESS = "access_token"
    private const val REFRESH = "refresh_token"
    private const val ACCOUNT_ID = "account_id"

    private fun preferences(context: Context): SharedPreferences? {
        SavedDataValidator.initialize(context)
        return try {
            EncryptedSharedPreferences.create(
                context,
                PREFS,
                MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch(e: Exception) {
            SavedDataValidator.logFailure("psn.preferences.open", "read failed")
            SavedDataValidator.warn()
            null
        }
    }

    private fun removeEntry(prefs: SharedPreferences, key: String, label: String) {
        try { prefs.edit().remove(key).apply() } catch(_: Exception) {}
        SavedDataValidator.logFailure(label, "invalid value removed")
        SavedDataValidator.warn()
    }

    /** Returns the failed check only when a stored account id was actually invalid. */
    private fun validateStored(prefs: SharedPreferences): String? {
        val encoded = try {
            prefs.getString(ACCOUNT_ID, null)
        } catch(e: Exception) {
            removeEntry(prefs, ACCOUNT_ID, "psn.account_id")
            return "psn.account_id"
        }
        if(encoded == null)
            return null
        if(!SavedDataValidator.validAccountId(encoded)) {
            removeEntry(prefs, ACCOUNT_ID, "psn.account_id")
            return "psn.account_id"
        }
        return null
    }

    fun accountIssue(context: Context): String? {
        val prefs = preferences(context) ?: return null
        return validateStored(prefs)
    }

    fun accountId(context: Context): String? {
        val prefs = preferences(context) ?: return null
        if(validateStored(prefs) != null)
            return null
        return try { prefs.getString(ACCOUNT_ID, null) } catch(_: Exception) { null }
    }

    fun clearAccountId(context: Context) {
        val prefs = preferences(context) ?: return
        try { prefs.edit().remove(ACCOUNT_ID).apply() } catch(_: Exception) {}
    }

    fun save(context: Context, access: String, refresh: String, accountId: String) {
        val prefs = preferences(context) ?: return
        try {
            prefs.edit().putString(ACCESS, access).putString(REFRESH, refresh)
                .putString(ACCOUNT_ID, accountId).apply()
        } catch(e: Exception) {
            SavedDataValidator.logFailure("psn.preferences.save", "write failed")
            SavedDataValidator.warn()
        }
    }

    fun clear(context: Context) {
        val prefs = preferences(context) ?: return
        try { prefs.edit().clear().apply() } catch(_: Exception) {}
    }
}
