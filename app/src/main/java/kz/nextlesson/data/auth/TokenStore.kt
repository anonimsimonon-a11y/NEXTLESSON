package kz.nextlesson.data.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kz.nextlesson.data.bilim.Session

/**
 * Хранилище сессии: токены и идентификаторы шифруются (Android Keystore, AES-256).
 * Пароль приложение не получает и не хранит.
 */
class TokenStore(context: Context) {
    private val appContext = context.applicationContext

    private fun prefs(): SharedPreferences {
        val key = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            FILE,
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun save(s: Session) {
        prefs().edit()
            .putString(K_ACCESS, s.accessToken)
            .putString(K_REFRESH, s.refreshToken)
            .putLong(K_SCHOOL, s.schoolId)
            .putInt(K_YEAR, s.eduYear)
            .putString(K_STUDENT, s.studentSchoolUuid)
            .putLong(K_GROUP, s.groupId)
            .putString(K_LANG, s.language)
            .apply()
    }

    fun load(): Session? = try {
        val p = prefs()
        val access = p.getString(K_ACCESS, null)
        val student = p.getString(K_STUDENT, null)
        if (access == null || student == null) {
            null
        } else {
            Session(
                accessToken = access,
                refreshToken = p.getString(K_REFRESH, null),
                schoolId = p.getLong(K_SCHOOL, 0),
                eduYear = p.getInt(K_YEAR, 0),
                studentSchoolUuid = student,
                groupId = p.getLong(K_GROUP, 0),
                language = p.getString(K_LANG, "ru") ?: "ru",
            )
        }
    } catch (e: Exception) {
        // Повреждённое хранилище или потерянный ключ: начинаем с чистого листа.
        clear()
        null
    }

    fun clear() {
        try {
            appContext.deleteSharedPreferences(FILE)
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val FILE = "nl_secure_session"
        const val K_ACCESS = "access"
        const val K_REFRESH = "refresh"
        const val K_SCHOOL = "school"
        const val K_YEAR = "year"
        const val K_STUDENT = "student"
        const val K_GROUP = "group"
        const val K_LANG = "lang"
    }
}
