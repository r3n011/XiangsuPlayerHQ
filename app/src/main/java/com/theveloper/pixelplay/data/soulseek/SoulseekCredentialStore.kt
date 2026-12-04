package com.theveloper.pixelplay.data.soulseek

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import timber.log.Timber

/**
 * Soulseek 凭据存储。
 *
 * 日常搜索/下载使用自动生成的游客账号（Soulseek 服务器会自动注册新用户名），
 * 用户无需注册；只有开启「共享上传」时才需要填写自己的真实账号。
 *
 * 凭据存放在 EncryptedSharedPreferences，失败回退明文（与 ResearchAuthStore 同款），
 * 且两个 prefs 文件都加入备份排除清单。
 */
@Singleton
class SoulseekCredentialStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private companion object {
        const val ENCRYPTED_NAME = "soulseek_prefs"
        const val FALLBACK_NAME = "soulseek_prefs_fallback"
        const val KEY_GUEST_USER = "slsk_guest_username"
        const val KEY_GUEST_AUTH = "slsk_guest_auth"
        const val KEY_ACCOUNT_USER = "slsk_account_username"
        const val KEY_ACCOUNT_AUTH = "slsk_account_auth"
        const val KEY_CONSENT = "slsk_p2p_consent"
    }

    private val fallbackPrefs: SharedPreferences by lazy {
        context.getSharedPreferences(FALLBACK_NAME, Context.MODE_PRIVATE)
    }

    private val encryptedPrefs: SharedPreferences? by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                ENCRYPTED_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }.getOrElse { error ->
            Timber.w(error, "SoulseekCredentialStore: EncryptedSharedPreferences 不可用，回退明文存储")
            null
        }
    }

    private val prefs: SharedPreferences
        get() = encryptedPrefs ?: fallbackPrefs

    /** 游客账号：首次调用生成并持久化，之后不变。 */
    @Synchronized
    fun guestCredentials(): Pair<String, String> {
        val existingUser = prefs.getString(KEY_GUEST_USER, null)
        val existingSecret = prefs.getString(KEY_GUEST_AUTH, null)
        if (!existingUser.isNullOrBlank() && !existingSecret.isNullOrBlank()) {
            return existingUser to existingSecret
        }
        val username = "pp_" + UUID.randomUUID().toString().replace("-", "").take(10)
        val secret = UUID.randomUUID().toString().replace("-", "").take(16)
        prefs.edit()
            .putString(KEY_GUEST_USER, username)
            .putString(KEY_GUEST_AUTH, secret)
            .apply()
        return username to secret
    }

    /** 用户真实账号（仅共享上传使用）；未设置返回 null。 */
    fun accountCredentials(): Pair<String, String>? {
        val username = prefs.getString(KEY_ACCOUNT_USER, null)?.takeIf { it.isNotBlank() }
        val secret = prefs.getString(KEY_ACCOUNT_AUTH, null)?.takeIf { it.isNotBlank() }
        return if (username != null && secret != null) username to secret else null
    }

    fun setAccountCredentials(username: String, secret: String) {
        prefs.edit()
            .putString(KEY_ACCOUNT_USER, username.trim())
            .putString(KEY_ACCOUNT_AUTH, secret)
            .apply()
    }

    fun clearAccountCredentials() {
        prefs.edit()
            .remove(KEY_ACCOUNT_USER)
            .remove(KEY_ACCOUNT_AUTH)
            .apply()
    }

    fun guestUsername(): String = guestCredentials().first

    fun hasAcceptedConsent(): Boolean = prefs.getBoolean(KEY_CONSENT, false)

    fun setConsentAccepted(accepted: Boolean) {
        prefs.edit().putBoolean(KEY_CONSENT, accepted).apply()
    }
}
