package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.config.AdminSecurityProperties
import com.example.mykku.admin.dto.event.EventVisibilityChangeRequest
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.application.usecase.ChangeEventVisibilityUseCaseImpl
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LogCapture
import com.example.mykku.util.MultipartParts.image
import com.example.mykku.util.MultipartParts.text
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.MultiPartSpecification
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

@DisplayName("어드민 이벤트 공개 상태 API 통합 테스트 (생성 폼 visibility, PATCH /admin/api/v1/events/{eventId}/visibility)")
class AdminEventVisibilityApiControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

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
    @DisplayName("생성 폼 visibility")
    inner class Create {

        @Test
        @DisplayName("visibility를 보내지 않거나 빈 값으로 보내면 공개로 저장한다(지금 의미)")
        fun `생략과 빈 값은 공개`() {
            val omitted = createdId(postEvent(createParts("생략")))
            val blank = createdId(postEvent(createParts("빈 값") + text("visibility", "")))

            assertThat(visibilityOf(omitted)).isEqualTo("PUBLIC")
            assertThat(visibilityOf(blank)).isEqualTo("PUBLIC")
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["PRIVATE", "TESTER_ONLY", "PUBLIC"])
        @DisplayName("지정한 공개 상태로 저장하고 생성 응답 모양은 그대로다(공개 상태를 내지 않는다)")
        fun `지정한 공개 상태로 저장`(visibility: String) {
            val response = postEvent(createParts() + text("visibility", visibility))

            assertThat(visibilityOf(createdId(response))).isEqualTo(visibility)
            assertThat(response.jsonPath().getMap<String, Any>("data")).doesNotContainKey("visibility")
        }

        @Test
        @DisplayName("테스터만으로 만든 이벤트는 생성 직후부터 일반 회원 목록에 없다")
        fun `테스터만으로 만들면 바로 숨는다`() {
            val member = createAndSaveMember()
            val id = createdId(postEvent(createParts() + text("visibility", "TESTER_ONLY")))

            val ids = RestAssured.given().headers(createAuthHeaders(member.id)).get("/api/v1/events?status=ALL")
                .jsonPath().getList("data.content.id", Long::class.java)

            assertThat(ids).doesNotContain(id)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["HIDDEN", "tester_only", "3", "0", "2"])
        @DisplayName("모르는 값·소문자·숫자(0~3)는 같은 폼의 type처럼 400 C101이고 이미지를 올리지 않으며 이벤트가 생기지 않는다")
        fun `모르는 값은 C101`(visibility: String) {
            val response = postEvent(createParts() + text("visibility", visibility))

            assertThat(response.statusCode).isEqualTo(400)
            assertThat(response.jsonPath().getString("code")).isEqualTo(CommonErrorCode.INVALID_INPUT.code)
            assertThat(testImageUploadService.uploadedUrls).isEmpty()
            assertThat(eventJpaRepository.count()).isZero()
        }
    }

    @Nested
    @DisplayName("PATCH 공개 상태 변경")
    inner class Change {

        @Test
        @DisplayName("바꾸면 200 id·visibility이고 행의 공개 상태와 수정 시각이 바뀌며, 같은 값으로 바꿔도 200이다")
        fun `변경 응답`() {
            val id = saveEvent()
            val before = updatedAt(id)

            val response = patch(id, """{"visibility":"TESTER_ONLY"}""")

            assertBody(response, """{"message":"이벤트 공개 상태가 변경되었습니다","data":{"id":$id,"visibility":"TESTER_ONLY"}}""")
            assertThat(visibilityOf(id)).isEqualTo("TESTER_ONLY")
            assertThat(updatedAt(id)).isAfter(before)
            assertThat(patch(id, """{"visibility":"TESTER_ONLY"}""").statusCode).isEqualTo(200)
        }

        @Test
        @DisplayName("테스터만으로 바꾸면 일반 회원 상세가 404 EV001이 되고, 공개로 되돌리면 다시 200이다")
        fun `바꾸면 앱 노출이 따라 바뀐다`() {
            val member = createAndSaveMember()
            val id = saveEvent()

            patch(id, """{"visibility":"TESTER_ONLY"}""").then().statusCode(200)
            ErrorResponseBytes.assertExact(detail(member.id, id), EventErrorCode.EVENT_NOT_FOUND)
            patch(id, """{"visibility":"PUBLIC"}""").then().statusCode(200)
            assertThat(detail(member.id, id).statusCode).isEqualTo(200)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["{}", """{"visibility":null}"""])
        @DisplayName("visibility 누락·null은 400 C101 필드 메시지이고 공개 상태는 그대로다")
        fun `누락과 null은 필드 메시지`(body: String) {
            val id = saveEvent()

            val response = patch(id, body)

            assertThat(response.statusCode).isEqualTo(400)
            assertThat(response.jsonPath().getString("code")).isEqualTo(CommonErrorCode.INVALID_INPUT.code)
            assertThat(response.jsonPath().getString("message"))
                .isEqualTo(EventVisibilityChangeRequest.VISIBILITY_REQUIRED)
            assertThat(visibilityOf(id)).isEqualTo("PUBLIC")
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = [HIDDEN_BODY, """{"visibility":"public"}""", """{"visibility":3}""", ""])
        @DisplayName("모르는 값·소문자·숫자 3·빈 요청 본문은 400 C101 기본 문구이고 공개 상태는 그대로다")
        fun `모르는 값은 기본 문구`(body: String) {
            val id = saveEvent()

            ErrorResponseBytes.assertExact(patch(id, body), CommonErrorCode.INVALID_INPUT)

            assertThat(visibilityOf(id)).isEqualTo("PUBLIC")
        }

        @ParameterizedTest(name = "{displayName} [{0} → {1}]")
        @CsvSource("0, PRIVATE", "1, TESTER_ONLY", "2, PUBLIC")
        @DisplayName("숫자 0~2는 상수 선언 순서로 받는다(Jackson 전역 성질, 상수 순서를 바꾸지 않는다)")
        fun `숫자는 상수 순서`(number: Int, expected: String) {
            val id = saveEvent()

            assertThat(patch(id, """{"visibility":$number}""").statusCode).isEqualTo(200)

            assertThat(visibilityOf(id)).isEqualTo(expected)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["999999", "0", "-1"])
        @DisplayName("없는 id·0·음수 id는 404 EV001이고 다른 이벤트는 그대로다")
        fun `없는 id는 EV001`(eventId: String) {
            val other = saveEvent()

            val response = patchPath(eventId, """{"visibility":"PRIVATE"}""")

            ErrorResponseBytes.assertExact(response, EventErrorCode.EVENT_NOT_FOUND)

            assertThat(visibilityOf(other)).isEqualTo("PUBLIC")
        }

        @Test
        @DisplayName("바꾸면 커밋 뒤 INFO 로그 한 줄을 남기고, 없는 id면 남기지 않는다")
        fun `변경 로그`() {
            val id = saveEvent()

            LogCapture(ChangeEventVisibilityUseCaseImpl::class.java).use { capture ->
                patch(id, """{"visibility":"PRIVATE"}""").then().statusCode(200)
                patchPath("999999", """{"visibility":"PRIVATE"}""").then().statusCode(404)
                assertThat(capture.messages(Level.INFO))
                    .containsExactly("admin change event visibility eventId=$id visibility=PRIVATE")
            }
        }

        @Test
        @DisplayName("관리자 세션이 없으면 401 AD202이고 공개 상태는 그대로다")
        fun `세션 없음은 401`() {
            val id = saveEvent()

            val response = RestAssured.given().redirects().follow(false).contentType(ContentType.JSON)
                .body("""{"visibility":"PRIVATE"}""").patch("/admin/api/v1/events/$id/visibility")

            ErrorResponseBytes.assertExact(response, AdminErrorCode.UNAUTHORIZED)
            assertThat(visibilityOf(id)).isEqualTo("PUBLIC")
        }

        @Test
        @DisplayName("교차 출처 쓰기 거부를 켜면 다른 출처의 변경은 401 AD202이고 공개 상태는 그대로다")
        fun `교차 출처 변경은 401`() {
            val id = saveEvent()
            properties.crossOriginGuard.enabled = true

            val response = RestAssured.given().sessionId(sessionId).contentType(ContentType.JSON)
                .header("Sec-Fetch-Site", "cross-site").header("Origin", "https://evil.example")
                .body("""{"visibility":"PRIVATE"}""").patch("/admin/api/v1/events/$id/visibility")

            ErrorResponseBytes.assertExact(response, AdminErrorCode.UNAUTHORIZED)
            assertThat(visibilityOf(id)).isEqualTo("PUBLIC")
        }
    }

    private fun postEvent(parts: List<MultiPartSpecification>): Response {
        var spec = RestAssured.given().sessionId(sessionId).contentType("multipart/form-data")
        parts.forEach { spec = spec.multiPart(it) }
        return spec.post("/admin/api/v1/events")
    }

    private fun createParts(title: String = "공개 상태 이벤트"): List<MultiPartSpecification> = listOf(
        text("title", title),
        text("startedAt", "2026-12-01T00:00:00"),
        text("expiredAt", "2099-12-07T23:59:59"),
        image("thumbnailImage")
    )

    private fun createdId(response: Response): Long {
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response.jsonPath().getLong("data.id")
    }

    private fun patch(eventId: Long, body: String): Response = patchPath(eventId.toString(), body)

    private fun patchPath(eventId: String, body: String): Response = RestAssured.given().sessionId(sessionId)
        .contentType(ContentType.JSON).body(body).patch("/admin/api/v1/events/$eventId/visibility")

    private fun detail(memberPk: Long, eventId: Long): Response =
        RestAssured.given().headers(createAuthHeaders(memberPk)).get("/api/v1/events/$eventId")

    private fun saveEvent(): Long {
        val entity = EventJpaEntity(
            title = "이벤트", startedAt = LocalDateTime.now().minusDays(1), expiredAt = LocalDateTime.now().plusDays(1),
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
        val id = eventJpaRepository.save(entity).id!!
        jdbcTemplate.update("UPDATE event SET updated_at = ? WHERE id = ?", SEED_TIME, id)
        return id
    }

    private fun visibilityOf(eventId: Long): String =
        jdbcTemplate.queryForObject("SELECT visibility FROM event WHERE id = ?", String::class.java, eventId)!!

    private fun updatedAt(eventId: Long): LocalDateTime =
        jdbcTemplate.queryForObject("SELECT updated_at FROM event WHERE id = ?", LocalDateTime::class.java, eventId)!!

    private fun assertBody(response: Response, expected: String) {
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(expected)
    }

    private companion object {
        const val HIDDEN_BODY = """{"visibility":"HIDDEN"}"""
        val SEED_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
    }
}
