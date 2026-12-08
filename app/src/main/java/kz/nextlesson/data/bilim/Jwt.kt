package kz.nextlesson.data.bilim

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import java.util.Base64

/** Чтение срока действия JWT без проверки подписи (проверяет сервер). Токен нигде не логируется. */
object Jwt {
    fun expiresAtEpochSec(token: String): Double? {
        val parts = token.split(".")
        if (parts.size != 3) return null
        return try {
            val payload = String(Base64.getUrlDecoder().decode(parts[1]), Charsets.UTF_8)
            (Json.parseToJsonElement(payload).jsonObject["exp"] as? JsonPrimitive)?.doubleOrNull
        } catch (e: Exception) {
            null
        }
    }

    /** true, если токен истёк или истекает в ближайшие [skewSec] секунд. Если срок неизвестен — false. */
    fun isExpired(token: String, nowEpochSec: Long, skewSec: Long = 60): Boolean {
        val exp = expiresAtEpochSec(token) ?: return false
        return nowEpochSec + skewSec >= exp
    }
}
