package kz.nextlesson.data.bilim

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.util.Base64

class BilimClassServiceTest {
    private lateinit var server: MockWebServer
    private lateinit var service: BilimClassService

    private val session = Session(
        accessToken = "header.payload.sig",
        refreshToken = null,
        schoolId = 111,
        eduYear = 2026,
        studentSchoolUuid = "11111111-1111-1111-1111-111111111111",
        groupId = 222,
    )

    @Before fun setUp() {
        server = MockWebServer().also { it.start() }
        service = BilimClassService(baseUrl = server.url("/").toString().trimEnd('/'))
    }

    @After fun tearDown() = server.shutdown()

    @Test fun `schedule request has confirmed path, query and headers`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"data":{"days":[]}}"""))
        service.fetchWeek(session, LocalDate.of(2026, 12, 8))
        val req = server.takeRequest()
        assertEquals("/api/v4/os/clientoffice/schedule", req.requestUrl!!.encodedPath)
        val u = req.requestUrl!!
        assertEquals("111", u.queryParameter("schoolId"))
        assertEquals("2026", u.queryParameter("eduYear"))
        assertEquals("11111111-1111-1111-1111-111111111111", u.queryParameter("studentSchoolUuid"))
        assertEquals("08.12.2026", u.queryParameter("date"))
        assertEquals("222", u.queryParameter("groupId"))
        assertEquals("Bearer header.payload.sig", req.getHeader("Authorization"))
        assertEquals("111", req.getHeader("X-School-Id"))
        assertEquals("ru", req.getHeader("X-Localization"))
    }

    @Test fun `refresh sends refreshToken and parses new tokens`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"success":true,"access_token":"new.access.tok","refresh_token":"new-refresh","exp_time":"2026-12-09 05:00:00"}"""))
        val t = service.refreshTokens(session.copy(refreshToken = "old-refresh"))
        assertEquals("new.access.tok", t.access)
        assertEquals("new-refresh", t.refresh)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/v2/os/refresh_token", req.requestUrl!!.encodedPath)
        assertTrue(req.body.readUtf8().contains("\"refreshToken\":\"old-refresh\""))
    }

    @Test fun `refresh without refresh token is AUTH_EXPIRED and sends nothing`() = runBlocking {
        val e = runCatching { service.refreshTokens(session.copy(refreshToken = null)) }.exceptionOrNull() as BilimClassException
        assertEquals(BilimClassException.Kind.AUTH_EXPIRED, e.kind)
        assertEquals(0, server.requestCount)
    }

    @Test fun `refresh rejection and 404 map to AUTH_EXPIRED`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(404))
        val s = session.copy(refreshToken = "r")
        val e1 = runCatching { service.refreshTokens(s) }.exceptionOrNull() as BilimClassException
        val e2 = runCatching { service.refreshTokens(s) }.exceptionOrNull() as BilimClassException
        assertEquals(BilimClassException.Kind.AUTH_EXPIRED, e1.kind)
        assertEquals(BilimClassException.Kind.AUTH_EXPIRED, e2.kind)
    }

    @Test fun `412 on refresh is AUTH_EXPIRED and carries the server message`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(412).setBody("""{"message":"Refresh token is not valid"}"""))
        val e = runCatching { service.refreshTokens(session.copy(refreshToken = "r")) }.exceptionOrNull() as BilimClassException
        assertEquals(BilimClassException.Kind.AUTH_EXPIRED, e.kind)
        assertTrue(e.message!!.contains("412"))
        assertTrue(e.message!!.contains("Refresh token is not valid"))
    }

    @Test fun `server message hides long token-like strings`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(412).setBody("""{"message":"bad abcdefghijklmnopqrstuvwxyz0123456789 token"}"""))
        val e = runCatching { service.refreshTokens(session.copy(refreshToken = "r")) }.exceptionOrNull() as BilimClassException
        assertTrue(!e.message!!.contains("abcdefghijklmnopqrstuvwxyz"))
        assertTrue(e.message!!.contains("<long>"))
    }

    @Test fun `refresh response without access_token is rejected`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"success":false}"""))
        val e = runCatching { service.refreshTokens(session.copy(refreshToken = "r")) }.exceptionOrNull() as BilimClassException
        assertEquals(BilimClassException.Kind.AUTH_EXPIRED, e.kind)
    }

    @Test fun `401 maps to AUTH_EXPIRED`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        val e = runCatching { service.fetchWeek(session, LocalDate.of(2026, 12, 8)) }.exceptionOrNull()
        assertTrue(e is BilimClassException)
        assertEquals(BilimClassException.Kind.AUTH_EXPIRED, (e as BilimClassException).kind)
    }

    @Test fun `403 maps to FORBIDDEN and 500 to SERVER`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(MockResponse().setResponseCode(500))
        val e1 = runCatching { service.fetchWeek(session, LocalDate.of(2026, 12, 8)) }.exceptionOrNull() as BilimClassException
        val e2 = runCatching { service.fetchWeek(session, LocalDate.of(2026, 12, 8)) }.exceptionOrNull() as BilimClassException
        assertEquals(BilimClassException.Kind.FORBIDDEN, e1.kind)
        assertEquals(BilimClassException.Kind.SERVER, e2.kind)
    }

    @Test fun `html instead of json maps to PARSE`() = runBlocking {
        server.enqueue(MockResponse().setBody("<html>challenge</html>"))
        val e = runCatching { service.fetchWeek(session, LocalDate.of(2026, 12, 8)) }.exceptionOrNull() as BilimClassException
        assertEquals(BilimClassException.Kind.PARSE, e.kind)
    }

    @Test fun `network failure maps to NETWORK`() = runBlocking {
        server.shutdown()
        val e = runCatching { service.fetchWeek(session, LocalDate.of(2026, 12, 8)) }.exceptionOrNull() as BilimClassException
        assertEquals(BilimClassException.Kind.NETWORK, e.kind)
    }

    // --- профиль (структура из реального ответа user-info, значения синтетические) ---

    private fun profileJson(role: String = "student") = """
        {"data": {"role": "$role", "school_id": 111,
          "studentInfo": {"studentSchoolUuid": "22222222-2222-2222-2222-222222222222"},
          "group": {"id": 333, "name": "9А"},
          "school": {"eduYears": [
            {"schoolId": 111, "eduYear": 2025, "isCurrent": false},
            {"schoolId": 111, "eduYear": 2026, "isCurrent": true}]}}}
    """.trimIndent()

    @Test fun `profile is parsed`() = runBlocking {
        server.enqueue(MockResponse().setBody(profileJson()))
        val p = service.fetchProfile("a.b.c")
        assertEquals(Profile(111, 2026, "22222222-2222-2222-2222-222222222222", 333), p)
        val req = server.takeRequest()
        assertEquals("/api/v2/os/user-info", req.requestUrl!!.encodedPath)
        assertEquals("Bearer a.b.c", req.getHeader("Authorization"))
    }

    @Test fun `non student role is rejected`() = runBlocking {
        server.enqueue(MockResponse().setBody(profileJson(role = "parent")))
        val e = runCatching { service.fetchProfile("a.b.c") }.exceptionOrNull() as BilimClassException
        assertEquals(BilimClassException.Kind.UNSUPPORTED_ROLE, e.kind)
    }

    // --- JWT ---

    private fun jwt(payloadJson: String): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        return enc.encodeToString("""{"alg":"RS256"}""".toByteArray()) + "." +
            enc.encodeToString(payloadJson.toByteArray()) + ".sig"
    }

    @Test fun `jwt exp is read, float exp supported`() {
        val t = jwt("""{"iat": 1000.5, "exp": 11800.25}""")
        assertEquals(11800.25, Jwt.expiresAtEpochSec(t)!!, 0.001)
    }

    @Test fun `jwt expiry with skew`() {
        val t = jwt("""{"exp": 10000}""")
        assertTrue(Jwt.isExpired(t, nowEpochSec = 9950, skewSec = 60))
        assertTrue(!Jwt.isExpired(t, nowEpochSec = 9000, skewSec = 60))
    }

    @Test fun `garbage token is not considered expired`() {
        assertTrue(!Jwt.isExpired("not-a-jwt", 1_000_000))
    }
}
