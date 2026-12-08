package kz.nextlesson.data.bilim

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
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
