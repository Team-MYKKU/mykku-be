package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.config.AdminSecurityProperties
import com.example.mykku.admin.dto.dailymessage.DailyMessageVisibilityChangeRequest
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.dailymessage.application.usecase.ChangeDailyMessageVisibilityUseCaseImpl
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("어드민 하루 덕담 공개 상태 API 통합 테스트 (생성 JSON visibility, PATCH /admin/api/v1/dailymessages/{id}/visibility)")
class AdminDailyMessageVisibilityApiControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var properties: AdminSecurityProperties

    private lateinit var sessionId: String

    @BeforeEach
    fun setUp() {
        sessionId = getAdminSessionId()
    }

    @AfterEach
    fun tearDown() {
        properties.crossOriginGuard.enabled = false
    }

    @Nested
    @DisplayName("생성 JSON visibility")
    inner class Create {

        @Test
        @DisplayName("visibility를 보내지 않으면 공개로 저장한다(지금 의미)")
        fun `생략은 공개`() {
            val id = createdId(create(createBody(DATE)))

            assertThat(visibilityOf(id)).isEqualTo("PUBLIC")
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["PRIVATE", "TESTER_ONLY", "PUBLIC"])
        @DisplayName("지정한 공개 상태로 저장하고 생성 응답 모양은 그대로다(공개 상태를 내지 않는다)")
        fun `지정한 공개 상태로 저장`(visibility: String) {
            val response = create(createBody(DATE, "\"$visibility\""))

            assertThat(visibilityOf(createdId(response))).isEqualTo(visibility)
            assertThat(response.jsonPath().getMap<String, Any>("data").keys)
                .containsExactly("id", "title", "content", "date", "createdAt")
        }

        @ParameterizedTest(name = "{displayName} [{0} → {1}]")
        @CsvSource("0, PRIVATE", "1, TESTER_ONLY", "2, PUBLIC")
        @DisplayName("숫자 0~2는 상수 선언 순서로 받는다(Jackson 전역 성질, 상수 순서를 바꾸지 않는다)")
        fun `숫자는 상수 순서`(number: Int, expected: String) {
            assertThat(visibilityOf(createdId(create(createBody(DATE, "$number"))))).isEqualTo(expected)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["\"HIDDEN\"", "\"tester_only\"", "3", "null", "\"\""])
        @DisplayName("모르는 값·소문자·숫자 3·null·빈 문자열은 400 C101 기본 문구이고 덕담이 생기지 않는다")
        fun `모르는 값은 C101`(visibility: String) {
            ErrorResponseBytes.assertExact(create(createBody(DATE, visibility)), CommonErrorCode.INVALID_INPUT)

            assertThat(count()).isZero()
        }

        @Test
        @DisplayName("테스터만으로 만든 덕담은 생성 직후부터 앱 목록에 없다")
        fun `테스터만으로 만들면 바로 숨는다`() {
            val id = createdId(create(createBody(DATE, "\"TESTER_ONLY\"")))

            assertThat(appMessageIds()).doesNotContain(id)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["PRIVATE", "TESTER_ONLY"])
        @DisplayName("숨긴 덕담이 있는 날짜에 공개 덕담을 만들면 지금처럼 409 DM301이다(D6 (a), 날짜당 하나)")
        fun `숨긴 덕담이 날짜를 차지한다`(visibility: String) {
            saveMessage(visibility = visibility)

            ErrorResponseBytes.assertExact(
                create(createBody(DATE, "\"PUBLIC\"")), DailyMessageErrorCode.DAILY_MESSAGE_DATE_ALREADY_EXISTS
            )
            assertThat(count()).isEqualTo(1)
        }
    }

    @Nested
    @DisplayName("PATCH 공개 상태 변경")
    inner class Change {

        @Test
        @DisplayName("바꾸면 200 id·visibility이고 행의 공개 상태와 수정 시각이 바뀌며, 같은 값으로 바꿔도 200이다")
        fun `변경 응답`() {
            val id = saveMessage()
            val before = updatedAt(id)

            val response = patch(id, """{"visibility":"TESTER_ONLY"}""")

            assertBody(
                response, """{"message":"데일리 메시지 공개 상태가 변경되었습니다","data":{"id":$id,"visibility":"TESTER_ONLY"}}"""
            )
            assertThat(visibilityOf(id)).isEqualTo("TESTER_ONLY")
            assertThat(updatedAt(id)).isAfter(before)
            assertThat(patch(id, """{"visibility":"TESTER_ONLY"}""").statusCode).isEqualTo(200)
        }

        @Test
        @DisplayName("테스터만으로 바꾸면 일반 회원 상세가 404 DM001이 되고, 공개로 되돌리면 다시 200이다")
        fun `바꾸면 앱 노출이 따라 바뀐다`() {
            val member = createAndSaveMember()
            val id = saveMessage()

            patch(id, """{"visibility":"TESTER_ONLY"}""").then().statusCode(200)
            ErrorResponseBytes.assertExact(detail(member.id, id), DailyMessageErrorCode.DAILY_MESSAGE_NOT_FOUND)
            patch(id, """{"visibility":"PUBLIC"}""").then().statusCode(200)
            assertThat(detail(member.id, id).statusCode).isEqualTo(200)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["{}", """{"visibility":null}"""])
        @DisplayName("visibility 누락·null은 400 C101 필드 메시지이고 공개 상태는 그대로다")
        fun `누락과 null은 필드 메시지`(body: String) {
            val id = saveMessage()

            val response = patch(id, body)

            assertThat(response.statusCode).isEqualTo(400)
            assertThat(response.jsonPath().getString("code")).isEqualTo(CommonErrorCode.INVALID_INPUT.code)
            assertThat(response.jsonPath().getString("message"))
                .isEqualTo(DailyMessageVisibilityChangeRequest.VISIBILITY_REQUIRED)
            assertThat(visibilityOf(id)).isEqualTo("PUBLIC")
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = [HIDDEN_BODY, """{"visibility":"public"}""", """{"visibility":3}""", ""])
        @DisplayName("모르는 값·소문자·숫자 3·빈 요청 본문은 400 C101 기본 문구이고 공개 상태는 그대로다")
        fun `모르는 값은 기본 문구`(body: String) {
            val id = saveMessage()

            ErrorResponseBytes.assertExact(patch(id, body), CommonErrorCode.INVALID_INPUT)

            assertThat(visibilityOf(id)).isEqualTo("PUBLIC")
        }

        @ParameterizedTest(name = "{displayName} [{0} → {1}]")
        @CsvSource("0, PRIVATE", "1, TESTER_ONLY", "2, PUBLIC")
        @DisplayName("숫자 0~2는 상수 선언 순서로 받는다")
        fun `숫자는 상수 순서`(number: Int, expected: String) {
            val id = saveMessage()

            assertThat(patch(id, """{"visibility":$number}""").statusCode).isEqualTo(200)

            assertThat(visibilityOf(id)).isEqualTo(expected)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["999999", "0", "-1"])
        @DisplayName("없는 id·0·음수 id는 404 DM001이고 다른 덕담은 그대로다")
        fun `없는 id는 DM001`(dailyMessageId: String) {
            val other = saveMessage()

            val response = patchPath(dailyMessageId, """{"visibility":"PRIVATE"}""")

            ErrorResponseBytes.assertExact(response, DailyMessageErrorCode.DAILY_MESSAGE_NOT_FOUND)
            assertThat(visibilityOf(other)).isEqualTo("PUBLIC")
        }

        @Test
        @DisplayName("공개 상태를 바꿔도 날짜 검사를 하지 않는다(D6 (a)에서는 같은 날짜 덕담이 하나뿐이다)")
        fun `변경은 날짜를 보지 않는다`() {
            val id = saveMessage(visibility = "PRIVATE")

            assertThat(patch(id, """{"visibility":"PUBLIC"}""").statusCode).isEqualTo(200)

            assertThat(visibilityOf(id)).isEqualTo("PUBLIC")
        }

        @Test
        @DisplayName("바꾸면 커밋 뒤 INFO 로그 한 줄을 남기고, 없는 id면 남기지 않는다")
        fun `변경 로그`() {
            val id = saveMessage()

            LogCapture(ChangeDailyMessageVisibilityUseCaseImpl::class.java).use { capture ->
                patch(id, """{"visibility":"PRIVATE"}""").then().statusCode(200)
                patchPath("999999", """{"visibility":"PRIVATE"}""").then().statusCode(404)
                assertThat(capture.messages(Level.INFO))
                    .containsExactly("admin change daily message visibility dailyMessageId=$id visibility=PRIVATE")
            }
        }

        @Test
        @DisplayName("관리자 세션이 없으면 401 AD202이고, 교차 출처 쓰기 거부를 켜면 다른 출처의 변경도 401이며 공개 상태는 그대로다")
        fun `세션 없음과 교차 출처는 401`() {
            val id = saveMessage()

            val noSession = RestAssured.given().redirects().follow(false).contentType(ContentType.JSON)
                .body("""{"visibility":"PRIVATE"}""").patch("/admin/api/v1/dailymessages/$id/visibility")
            properties.crossOriginGuard.enabled = true
            val crossOrigin = RestAssured.given().sessionId(sessionId).contentType(ContentType.JSON)
                .header("Sec-Fetch-Site", "cross-site").header("Origin", "https://evil.example")
                .body("""{"visibility":"PRIVATE"}""").patch("/admin/api/v1/dailymessages/$id/visibility")

            ErrorResponseBytes.assertExact(noSession, AdminErrorCode.UNAUTHORIZED)
            ErrorResponseBytes.assertExact(crossOrigin, AdminErrorCode.UNAUTHORIZED)
            assertThat(visibilityOf(id)).isEqualTo("PUBLIC")
        }
    }

    @Nested
    @DisplayName("어드민 화면은 공개 상태와 상관없이 모든 덕담을 보인다")
    inner class AdminScreens {

        @Test
        @DisplayName("덕담 목록·수정 화면은 비공개·테스터만 덕담도 200이다")
        fun `어드민 목록과 수정 화면`() {
            val private = saveMessage(title = "비공개 덕담 제목", visibility = "PRIVATE")
            saveMessage(title = "테스터만 덕담 제목", visibility = "TESTER_ONLY", date = "2026-12-02")

            val listHtml = admin().get("/admin/dailymessage").then().statusCode(200).extract().asString()

            assertThat(listHtml).contains("비공개 덕담 제목", "테스터만 덕담 제목")
            val editHtml = admin().get("/admin/dailymessage/$private/edit").then().statusCode(200)
                .extract().asString()
            assertThat(editHtml).contains("비공개 덕담 제목")
        }
    }

    private fun create(body: String): Response =
        admin().contentType(ContentType.JSON).body(body).post("/admin/api/v1/dailymessages")

    private fun createBody(date: String, visibility: String? = null): String {
        val visibilityField = visibility?.let { ""","visibility":$it""" } ?: ""
        return """{"title":"공개 상태 덕담","content":"좋은 하루","date":"$date"$visibilityField}"""
    }

    private fun createdId(response: Response): Long {
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response.jsonPath().getLong("data.id")
    }

    private fun patch(id: Long, body: String): Response = patchPath(id.toString(), body)

    private fun patchPath(id: String, body: String): Response =
        admin().contentType(ContentType.JSON).body(body).patch("/admin/api/v1/dailymessages/$id/visibility")

    private fun appMessageIds(): List<Long> = RestAssured.given().queryParam("date", "2026-12-31")
        .get("/api/v1/daily-messages").jsonPath().getList("data.content.id", Long::class.java)

    private fun detail(memberPk: Long, id: Long): Response =
        RestAssured.given().headers(createAuthHeaders(memberPk)).get("/api/v1/daily-messages/$id")

    private fun admin() = RestAssured.given().sessionId(sessionId)

    private fun saveMessage(title: String = "덕담", visibility: String = "PUBLIC", date: String = DATE): Long {
        jdbcTemplate.update(INSERT_MESSAGE, title, date, visibility, SEED_TIME, SEED_TIME)
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM daily_message", Long::class.java)!!
    }

    private fun count(): Long =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM daily_message", Long::class.java)!!

    private fun visibilityOf(id: Long): String =
        jdbcTemplate.queryForObject("SELECT visibility FROM daily_message WHERE id = ?", String::class.java, id)!!

    private fun updatedAt(id: Long): LocalDateTime = jdbcTemplate.queryForObject(
        "SELECT updated_at FROM daily_message WHERE id = ?", LocalDateTime::class.java, id
    )!!

    private fun assertBody(response: Response, expected: String) {
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(expected)
    }

    private companion object {
        const val DATE = "2026-12-01"
        const val HIDDEN_BODY = """{"visibility":"HIDDEN"}"""
        const val INSERT_MESSAGE = "INSERT INTO daily_message (title, content, date, visibility, created_at, " +
            "updated_at) VALUES (?, '좋은 하루', ?, ?, ?, ?)"
        val SEED_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
    }
}
