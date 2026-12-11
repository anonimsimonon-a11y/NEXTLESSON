package kz.nextlesson.data.bilim

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

class BilimClassException(val kind: Kind, message: String) : Exception(message) {
    enum class Kind {
        /** 401: токен недействителен или истёк. */
        AUTH_EXPIRED,

        /** 403: доступ запрещён (в т.ч. защита сайта). */
        FORBIDDEN,
        NETWORK,
        SERVER,
        PARSE,

        /** Аккаунт не ученика (родитель/учитель): пока не поддерживается. */
        UNSUPPORTED_ROLE,
    }
}

/** Данные, нужные для запросов расписания. Хранятся в зашифрованном виде (см. TokenStore). */
data class Session(
    val accessToken: String,
    val refreshToken: String?,
    val schoolId: Long,
    val eduYear: Int,
    val studentSchoolUuid: String,
    val groupId: Long,
    val language: String = "ru",
)

/** Новая пара токенов после обновления. [refresh] может отсутствовать — тогда остаётся прежний. */
data class Tokens(val access: String, val refresh: String?)

data class Profile(
    val schoolId: Long,
    val eduYear: Int,
    val studentSchoolUuid: String,
    val groupId: Long,
)

/**
 * Клиент неофициального API BilimClass. Эндпоинты и параметры подтверждены реальными запросами сайта
 * (диагностика 2026-12-08):
 *  - GET /api/v2/os/user-info — профиль (school_id, studentInfo.studentSchoolUuid, group.id, school.eduYears)
 *  - GET /api/v4/os/clientoffice/schedule?schoolId&eduYear&studentSchoolUuid&date=дд.мм.гггг&groupId
 * Заголовки: Authorization: Bearer <JWT>, X-School-Id, X-Localization.
 * Вход выполняется на странице сайта (Cloudflare Turnstile); пароль приложению недоступен.
 * Токены и пароли не логируются.
 */
class BilimClassService(
    private val baseUrl: String = "https://api.bilimclass.kz",
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
) {
    private val dateParam = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    private companion object {
        const val REFRESH_PATH = "api/v2/os/refresh_token"
    }

    suspend fun fetchProfile(accessToken: String, language: String = "ru"): Profile {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("api/v2/os/user-info")
            .build()
        val body = get(url, accessToken, schoolId = null, language = language)
        return try {
            parseProfile(body)
        } catch (e: BilimClassException) {
            throw e
        } catch (e: Exception) {
            throw BilimClassException(BilimClassException.Kind.PARSE, "Не удалось разобрать профиль")
        }
    }

    suspend fun fetchWeek(session: Session, anyDateOfWeek: LocalDate): List<DaySchedule> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("api/v4/os/clientoffice/schedule")
            .addQueryParameter("schoolId", session.schoolId.toString())
            .addQueryParameter("eduYear", session.eduYear.toString())
            .addQueryParameter("studentSchoolUuid", session.studentSchoolUuid)
            .addQueryParameter("date", dateParam.format(anyDateOfWeek))
            .addQueryParameter("groupId", session.groupId.toString())
            .build()
        val body = get(url, session.accessToken, session.schoolId, session.language)
        return try {
            ScheduleParser.parse(body)
        } catch (e: ScheduleParseException) {
            throw BilimClassException(BilimClassException.Kind.PARSE, e.message ?: "Ошибка разбора расписания")
        }
    }

    /**
     * Обновление токена. По коду сайта: POST {uriTmp}/refresh_token, тело {"refreshToken": <cookie r_t>},
     * ответ содержит access_token и refresh_token. Адрес входа на сайте — {uriAuthTmp}/login = /api/v2/os/login;
     * значение uriTmp в отчёте диагностики не найдено, предполагается тот же префикс /api/v2/os (НЕ подтверждено
     * запросом). Если адрес неверный, сервер вернёт 404 — это сохранится в строке диагностики синхронизации.
     */
    suspend fun refreshTokens(session: Session): Tokens = withContext(Dispatchers.IO) {
        val rt = session.refreshToken
        if (rt.isNullOrBlank()) {
            throw BilimClassException(BilimClassException.Kind.AUTH_EXPIRED, "Нет токена обновления")
        }
        val url = baseUrl.toHttpUrl().newBuilder().addPathSegments(REFRESH_PATH).build()
        val payload = buildJsonObject { put("refreshToken", rt) }.toString()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer ${session.accessToken}")
            .header("X-Localization", session.language)
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()
        val body = try {
            http.newCall(request).execute().use { resp ->
                when {
                    resp.code == 400 || resp.code == 401 || resp.code == 403 || resp.code == 412 || resp.code == 422 ->
                        throw BilimClassException(
                            BilimClassException.Kind.AUTH_EXPIRED,
                            "Токен обновления отклонён (${resp.code}): ${serverMessage(resp)}",
                        )
                    resp.code == 404 || resp.code == 405 ->
                        throw BilimClassException(BilimClassException.Kind.AUTH_EXPIRED, "Адрес обновления токена не найден (${resp.code}): нужен повторный вход")
                    !resp.isSuccessful ->
                        throw BilimClassException(BilimClassException.Kind.SERVER, "Ошибка обновления токена (${resp.code})")
                    else -> resp.body?.string().orEmpty()
                }
            }
        } catch (e: IOException) {
            throw BilimClassException(BilimClassException.Kind.NETWORK, "Нет связи с сервером")
        }
        parseTokens(body)
    }

    /** Короткое пояснение из ответа сервера об ошибке (поле message/error); длинные токеноподобные строки скрываются. */
    private fun serverMessage(resp: okhttp3.Response): String {
        val text = try {
            resp.body?.string().orEmpty()
        } catch (e: IOException) {
            ""
        }
        val msg = try {
            val o = Json.parseToJsonElement(text).jsonObject
            o["message"].text() ?: o["error"].text() ?: o["detail"].text()
        } catch (e: Exception) {
            null
        }
        return (msg ?: text)
            .replace(Regex("[A-Za-z0-9_\\-]{24,}"), "<long>")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(100)
            .ifEmpty { "без пояснения" }
    }

    internal fun parseTokens(body: String): Tokens {
        val root = try {
            Json.parseToJsonElement(body).jsonObject
        } catch (e: Exception) {
            throw BilimClassException(BilimClassException.Kind.PARSE, "Ответ обновления токена не разобран")
        }
        // Токены на верхнем уровне (как в ответе входа); на случай обёртки — также внутри data.
        val src = if (root["access_token"] != null) root else root["data"].obj() ?: root
        val access = src["access_token"].text()
        if (access.isNullOrBlank()) {
            throw BilimClassException(BilimClassException.Kind.AUTH_EXPIRED, "В ответе нет access_token")
        }
        return Tokens(access, src["refresh_token"].text()?.takeIf { it.isNotBlank() })
    }

    internal fun parseProfile(body: String): Profile {
        val data = Json.parseToJsonElement(body).jsonObject["data"].obj()
            ?: throw BilimClassException(BilimClassException.Kind.PARSE, "В профиле нет data")
        val role = data["role"].text()
        if (role != "student") {
            throw BilimClassException(
                BilimClassException.Kind.UNSUPPORTED_ROLE,
                "Поддерживаются только аккаунты учеников",
            )
        }
        val schoolId = data["school_id"].long() ?: parseFail("school_id")
        val uuid = data["studentInfo"].obj()?.get("studentSchoolUuid").text() ?: parseFail("studentSchoolUuid")
        val groupId = data["group"].obj()?.get("id").long() ?: parseFail("group.id")
        val years = data["school"].obj()?.get("eduYears").arr()?.mapNotNull { it.obj() } ?: emptyList()
        val year = (years.firstOrNull { it["isCurrent"].bool() == true } ?: years.maxByOrNull { it["eduYear"].long() ?: 0L })
            ?.get("eduYear").long()?.toInt() ?: parseFail("eduYear")
        return Profile(schoolId, year, uuid, groupId)
    }

    private fun parseFail(field: String): Nothing =
        throw BilimClassException(BilimClassException.Kind.PARSE, "В профиле нет поля $field")

    private suspend fun get(
        url: okhttp3.HttpUrl,
        accessToken: String,
        schoolId: Long?,
        language: String,
    ): String = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $accessToken")
            .header("X-Localization", language)
        if (schoolId != null) builder.header("X-School-Id", schoolId.toString())

        try {
            http.newCall(builder.build()).execute().use { resp ->
                when {
                    resp.code == 401 ->
                        throw BilimClassException(BilimClassException.Kind.AUTH_EXPIRED, "Сессия истекла")
                    resp.code == 403 ->
                        throw BilimClassException(BilimClassException.Kind.FORBIDDEN, "Доступ запрещён")
                    !resp.isSuccessful ->
                        throw BilimClassException(BilimClassException.Kind.SERVER, "Ошибка сервера (${resp.code})")
                    else -> resp.body?.string().orEmpty()
                }
            }
        } catch (e: IOException) {
            throw BilimClassException(BilimClassException.Kind.NETWORK, "Нет связи с сервером")
        }
    }
}
