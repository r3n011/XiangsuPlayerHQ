package com.theveloper.pixelplay.data.backup.module

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.theveloper.pixelplay.data.backup.model.PreferenceEntry
import timber.log.Timber

/** DataStore Preferences ↔ 跨端 PreferenceEntry 编解码。 */
object PreferenceCodec {

    fun encode(key: String, value: Any): PreferenceEntry? = when (value) {
        is String -> PreferenceEntry(key = key, type = "string", stringValue = value)
        is Int -> PreferenceEntry(key = key, type = "int", intValue = value)
        is Long -> PreferenceEntry(key = key, type = "long", longValue = value)
        is Boolean -> PreferenceEntry(key = key, type = "boolean", booleanValue = value)
        is Float -> PreferenceEntry(key = key, type = "float", floatValue = value)
        is Double -> PreferenceEntry(key = key, type = "double", doubleValue = value)
        is Set<*> -> PreferenceEntry(
            key = key,
            type = "string_set",
            stringSetValue = value.filterIsInstance<String>()
        )
        else -> null
    }

    fun apply(preferences: MutablePreferences, entry: PreferenceEntry) {
        when (entry.type) {
            "string" -> entry.stringValue?.let { preferences[stringPreferencesKey(entry.key)] = it }
            "int" -> (entry.intValue ?: entry.longValue?.toInt() ?: entry.doubleValue?.toInt())
                ?.let { preferences[intPreferencesKey(entry.key)] = it }
            "long" -> (entry.longValue ?: entry.intValue?.toLong() ?: entry.doubleValue?.toLong())
                ?.let { preferences[longPreferencesKey(entry.key)] = it }
            "boolean" -> entry.booleanValue?.let { preferences[booleanPreferencesKey(entry.key)] = it }
            "float" -> (entry.floatValue ?: entry.doubleValue?.toFloat())
                ?.let { preferences[floatPreferencesKey(entry.key)] = it }
            "double" -> (entry.doubleValue ?: entry.floatValue?.toDouble())
                ?.let { preferences[doublePreferencesKey(entry.key)] = it }
            "string_set" -> entry.stringSetValue?.let { preferences[stringSetPreferencesKey(entry.key)] = it.toSet() }
        }
    }
}

/** SharedPreferences ↔ JSON 友好 Map（Set<String> 转 List）。 */
object SharedPrefsCodec {

    fun read(prefs: SharedPreferences): Map<String, Any> {
        val result = linkedMapOf<String, Any>()
        prefs.all.forEach { (key, value) ->
            @Suppress("UNCHECKED_CAST")
            when (value) {
                is Set<*> -> result[key] = value.filterIsInstance<String>()
                is String, is Int, is Long, is Boolean, is Float -> result[key] = value
            }
        }
        return result
    }

    fun readStrings(prefs: SharedPreferences): Map<String, String> =
        prefs.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()

    fun write(prefs: SharedPreferences, values: Map<String, Any?>, overwrite: Boolean) {
        val editor = prefs.edit()
        if (overwrite) editor.clear()
        values.forEach { (key, raw) ->
            when (raw) {
                is String -> editor.putString(key, raw)
                is Int -> editor.putInt(key, raw)
                is Long -> editor.putLong(key, raw)
                is Boolean -> editor.putBoolean(key, raw)
                is Float -> editor.putFloat(key, raw)
                is Collection<*> -> editor.putStringSet(key, raw.filterIsInstance<String>().toSet())
                is Number -> editor.putString(key, raw.toString())
                null -> Unit
            }
        }
        editor.apply()
    }
}

/**
 * 凭据 SharedPreferences 打开器：优先 EncryptedSharedPreferences，失败回退明文库。
 *
 * 备份凭据模块必须真正读加密库（任务要求），所以这里与各 Repository 使用同一
 * MasterKey + 同名文件，可读取到已登录账号的 Cookie / token。
 */
class SecretPrefs(private val context: Context) {

    private val cache = mutableMapOf<String, SharedPreferences>()

    fun open(encryptedName: String, fallbackName: String): SharedPreferences =
        cache.getOrPut(encryptedName) {
            runCatching {
                val masterKey = MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    context,
                    encryptedName,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            }.getOrElse { error ->
                Timber.w(error, "SecretPrefs: $encryptedName 加密库不可用，回退明文 $fallbackName")
                context.getSharedPreferences(fallbackName, Context.MODE_PRIVATE)
            }
        }

    /** 同时读取加密库与明文库；加密库为空时回退明文值。 */
    fun readWithFallback(encryptedName: String, fallbackName: String): Map<String, String> {
        val encrypted = runCatching { readStrings(open(encryptedName, fallbackName)) }.getOrDefault(emptyMap())
        if (encrypted.isNotEmpty()) return encrypted
        return runCatching {
            readStrings(context.getSharedPreferences(fallbackName, Context.MODE_PRIVATE))
        }.getOrDefault(emptyMap())
    }

    fun write(encryptedName: String, fallbackName: String, values: Map<String, String?>) {
        val prefs = open(encryptedName, fallbackName)
        val editor = prefs.edit()
        values.forEach { (key, value) ->
            if (!value.isNullOrBlank()) editor.putString(key, value)
        }
        editor.apply()
    }

    private fun readStrings(prefs: SharedPreferences): Map<String, String> =
        prefs.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()
}
