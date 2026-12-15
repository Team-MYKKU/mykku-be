package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.util.KstTime
import com.example.mykku.notice.adapter.output.persistence.entity.NoticeJpaEntity
import com.example.mykku.util.NoticeSeedTime.SEED_TIME
import com.example.mykku.notice.adapter.output.persistence.repository.NoticeJpaRepository
import com.example.mykku.notice.application.port.input.DeleteNoticeUseCase
import com.example.mykku.notice.application.usecase.DeleteNoticeUseCaseImpl
import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.notice.exception.NoticeErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.Jackson2Mappers
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.http.Method
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@DisplayName("어드민 공지사항 쓰기 API 통합 테스트(M1~M4)")
class AdminNoticeApiControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var noticeJpaRepository: NoticeJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var clock: Clock

    @Autowired
    private lateinit var deleteNoticeUseCase: DeleteNoticeUseCase

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @Nested
    @DisplayName("M1 작성")
    inner class Create {

        @Test
        @DisplayName(
            "비공개로 만들면 200이고, 응답은 id·title·content·status·isPinned·publishedAt(null)·createdAt·updatedAt 순서이며 " +
                "저장한 행과 같다"
        )
        fun `비공개 작성 - 응답 바이트와 저장값`() {
            val response = json().body(createJson("content" to "첫 줄\n둘째 줄")).post(NOTICES)

            val data = dataOf(response)
            val id = data.path("id").asLong()
            val (createdAt, updatedAt) = listOf("createdAt", "updatedAt").map { data.path(it).asString() }
            val expected = """{"message":"공지사항이 생성되었습니다","data":{"id":$id,"title":"점검 안내",""" +
                """"content":"첫 줄\n둘째 줄","status":"DRAFT","isPinned":true,"publishedAt":null,""" +
                """"createdAt":"$createdAt","updatedAt":"$updatedAt"}}"""
            assertJsonBytes(response, expected)
            assertThat(row(id)).containsEntry("title", "점검 안내").containsEntry("content", "첫 줄\n둘째 줄")
                .containsEntry("status", "DRAFT").containsEntry("is_pinned", true).containsEntry("published_at", null)
                .containsEntry("created_at", micros(createdAt)).containsEntry("updated_at", micros(updatedAt))
        }

        @Test
        @DisplayName("게시로 만들면 게시 시각이 요청 중의 KST 지금 시각(마이크로초)이고 응답 값과 저장값이 같다")
        fun `게시 작성 - 게시 시각`() {
            val before = kstNow()
            val response = json().body(createJson("status" to "PUBLISHED", "isPinned" to false)).post(NOTICES)
            val after = kstNow()

            val data = dataOf(response)
            val stored = LocalDateTime.parse(row(data.path("id").asLong())["published_at"] as String)
            assertThat(data.path("status").asString()).isEqualTo("PUBLISHED")
            assertThat(data.path("isPinned").asBoolean()).isFalse()
            assertThat(LocalDateTime.parse(data.path("publishedAt").asString())).isEqualTo(stored)
            assertThat(stored).isBetween(before.truncatedTo(ChronoUnit.MICROS), after)
        }
    }

    @Nested
    @DisplayName("M2 수정")
    inner class Update {

        @Test
        @DisplayName("제목·본문·고정만 바꾸고 상태·게시 시각은 그대로이며, 응답은 수정 뒤 다시 읽은 값(수정 시각 = 저장값)이다")
        fun `수정 - 내용만 바뀌고 응답은 다시 읽은 값`() {
            val id = save(NoticeStatus.PUBLISHED, T1, pinned = false)

            val response = json().body(updateJson()).put("$NOTICES/$id")

            val data = dataOf(response)
            assertThat(response.jsonPath().getString("message")).isEqualTo("공지사항이 수정되었습니다")
            assertThat(listOf(data.path("title").asString(), data.path("content").asString()))
                .containsExactly("새 제목", "새 본문")
            assertThat(data.path("isPinned").asBoolean()).isTrue()
            assertThat(data.path("status").asString()).isEqualTo("PUBLISHED")
            assertThat(LocalDateTime.parse(data.path("publishedAt").asString())).isEqualTo(T1)
            assertThat(row(id)).containsEntry("published_at", text(T1)).containsEntry("status", "PUBLISHED")
                .containsEntry("updated_at", micros(data.path("updatedAt").asString()))
        }
    }

    @Nested
    @DisplayName("M3 게시 상태 전환(전이표 3~6행)")
    inner class ChangeStatus {

        @Test
        @DisplayName("게시 이력 없는 DRAFT를 게시하면 PUBLISHED이고 게시 시각은 요청 중의 KST 지금 시각이다")
        fun `DRAFT에서 게시`() {
            val id = save(NoticeStatus.DRAFT, null)
            val before = kstNow()

            val data = dataOf(status(id, "PUBLISHED"))

            val stored = LocalDateTime.parse(row(id)["published_at"] as String)
            assertThat(data.path("status").asString()).isEqualTo("PUBLISHED")
            assertThat(LocalDateTime.parse(data.path("publishedAt").asString())).isEqualTo(stored)
            assertThat(stored).isBetween(before.truncatedTo(ChronoUnit.MICROS), kstNow())
        }

        @Test
        @DisplayName("PUBLISHED를 비공개로 내리면 DRAFT이고 게시 시각은 그대로 남는다")
        fun `PUBLISHED에서 비공개`() {
            val id = save(NoticeStatus.PUBLISHED, T1)

            val data = dataOf(status(id, "DRAFT"))

            assertThat(data.path("status").asString()).isEqualTo("DRAFT")
            assertThat(LocalDateTime.parse(data.path("publishedAt").asString())).isEqualTo(T1)
            assertThat(row(id)).containsEntry("status", "DRAFT").containsEntry("published_at", text(T1))
        }

        @Test
        @DisplayName("내렸던 공지를 다시 게시하면 게시 시각은 처음 값 그대로다")
        fun `다시 게시 - 첫 게시 시각 유지`() {
            val id = save(NoticeStatus.DRAFT, T1)

            val data = dataOf(status(id, "PUBLISHED"))

            assertThat(LocalDateTime.parse(data.path("publishedAt").asString())).isEqualTo(T1)
            assertThat(row(id)).containsEntry("status", "PUBLISHED").containsEntry("published_at", text(T1))
        }

        @Test
        @DisplayName("게시 이력 없는 DRAFT를 다시 DRAFT로 해도 200이고 게시 시각은 null 그대로다")
        fun `DRAFT에서 DRAFT - null 유지`() {
            val id = save(NoticeStatus.DRAFT, null)

            val data = dataOf(status(id, "DRAFT"))

            assertThat(data.path("status").asString()).isEqualTo("DRAFT")
            assertThat(data.path("publishedAt").isNull).isTrue()
            assertThat(row(id)).containsEntry("status", "DRAFT").containsEntry("published_at", null)
        }

        @Test
        @DisplayName("PUBLISHED를 다시 게시해도 200이고 상태·게시 시각은 그대로이며 수정 시각만 지금 시각으로 바뀐다")
        fun `PUBLISHED에서 PUBLISHED - 그대로`() {
            val id = save(NoticeStatus.PUBLISHED, T1)
            val before = row(id)["updated_at"]

            val response = status(id, "PUBLISHED")

            val data = dataOf(response)
            assertThat(response.jsonPath().getString("message")).isEqualTo("공지사항 게시 상태가 변경되었습니다")
            assertThat(data.path("status").asString()).isEqualTo("PUBLISHED")
            assertThat(LocalDateTime.parse(data.path("publishedAt").asString())).isEqualTo(T1)
            assertThat(row(id)).containsEntry("status", "PUBLISHED").containsEntry("published_at", text(T1))
                .containsEntry("updated_at", micros(data.path("updatedAt").asString()))
            assertThat(row(id)["updated_at"]).isNotEqualTo(before)
        }
    }

    @Nested
    @DisplayName("M4 삭제")
    inner class Delete {

        @Test
        @DisplayName("삭제하면 200 data null이고 행이 사라지며, 커밋 뒤 INFO 로그를 남긴다")
        fun `삭제 - 응답과 로그`() {
            val id = save(NoticeStatus.PUBLISHED, T1)

            val response = LogCapture(DeleteNoticeUseCaseImpl::class.java).use { capture ->
                admin().delete("$NOTICES/$id").also {
                    assertThat(capture.messages(Level.INFO)).containsExactly("admin delete notice noticeId=$id")
                }
            }

            assertJsonBytes(response, """{"message":"공지사항이 삭제되었습니다","data":null}""")
            assertThat(noticeJpaRepository.existsById(id)).isFalse()
        }

        @Test
        @DisplayName("삭제를 부른 트랜잭션이 롤백되면 행이 남고 삭제 로그를 남기지 않는다(로그는 커밋 뒤에만)")
        fun `롤백된 삭제는 로그가 없다`() {
            val id = save(NoticeStatus.DRAFT, null)

            LogCapture(DeleteNoticeUseCaseImpl::class.java).use { capture ->
                TransactionTemplate(transactionManager).executeWithoutResult { status ->
                    deleteNoticeUseCase.execute(id)
                    status.setRollbackOnly()
                }
                assertThat(capture.messages(Level.INFO)).isEmpty()
            }

            assertThat(noticeJpaRepository.existsById(id)).isTrue()
        }

        @Test
        @DisplayName("지운 공지를 수정·전환·삭제하면 모두 404 NT001이고, 실패한 삭제는 로그를 남기지 않는다")
        fun `삭제 뒤 수정·전환·삭제는 404`() {
            val id = save(NoticeStatus.DRAFT, null)
            admin().delete("$NOTICES/$id").then().statusCode(200)

            LogCapture(DeleteNoticeUseCaseImpl::class.java).use { capture ->
                assertNotFound(json().body(updateJson()).put("$NOTICES/$id"))
                assertNotFound(status(id, "PUBLISHED"))
                assertNotFound(admin().delete("$NOTICES/$id"))
                assertThat(capture.messages(Level.INFO)).isEmpty()
            }
        }
    }

    @Nested
    @DisplayName("없는 id·형식이 틀린 id")
    inner class NotFound {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["999999", "0", "-1"])
        @DisplayName("없는 id·0·음수 id의 수정·전환·삭제는 404 NT001이고 다른 공지는 그대로다")
        fun `없는 id는 404 NT001`(noticeId: String) {
            val other = save(NoticeStatus.DRAFT, null)

            assertNotFound(json().body(updateJson()).put("$NOTICES/$noticeId"))
            assertNotFound(json().body("""{"status":"PUBLISHED"}""").patch("$NOTICES/$noticeId/status"))
            assertNotFound(admin().delete("$NOTICES/$noticeId"))
            assertThat(row(other)).containsEntry("status", "DRAFT").containsEntry("title", "공지")
        }

        @Test
        @DisplayName("숫자가 아닌 id는 400 C106이다")
        fun `숫자가 아닌 id는 C106`() {
            val responses = listOf(
                json().body(updateJson()).put("$NOTICES/abc"),
                json().body("""{"status":"PUBLISHED"}""").patch("$NOTICES/abc/status"),
                admin().delete("$NOTICES/abc")
            )

            responses.forEach { ErrorResponseBytes.assertExact(it, CommonErrorCode.INVALID_PARAMETER_TYPE) }
        }

        @Test
        @DisplayName("없는 id에 잘못된 본문을 보내면 404보다 400 C101이 먼저다")
        fun `없는 id라도 잘못된 본문은 C101`() {
            val update = json().body(updateJson("title" to "")).put("$NOTICES/$MISSING_ID")
            val change = json().body("""{"status":"HIDDEN"}""").patch("$NOTICES/$MISSING_ID/status")

            assertThat(listOf(update, change).map { it.statusCode }).containsOnly(400)
            assertThat(listOf(update, change).map { it.jsonPath().getString("code") })
                .containsOnly(CommonErrorCode.INVALID_INPUT.code)
        }
    }

    @Nested
    @DisplayName("인증·Content-Type")
    inner class AuthAndMediaType {

        @Test
        @DisplayName("관리자 세션 없이 부르면 M1~M4 모두 401 AD202이고 아무것도 바뀌지 않는다")
        fun `세션 없음은 401 AD202`() {
            val id = save(NoticeStatus.DRAFT, null)
            val anonymous = { RestAssured.given().contentType(ContentType.JSON) }

            val responses = listOf(
                anonymous().body(createJson()).post(NOTICES),
                anonymous().body(updateJson()).put("$NOTICES/$id"),
                anonymous().body("""{"status":"PUBLISHED"}""").patch("$NOTICES/$id/status"),
                anonymous().delete("$NOTICES/$id")
            )

            responses.forEach { ErrorResponseBytes.assertExact(it, AdminErrorCode.UNAUTHORIZED) }
            assertThat(noticeJpaRepository.findAll().map { it.id to it.status })
                .containsExactly(id to NoticeStatus.DRAFT)
        }

        @ParameterizedTest(name = "{displayName} [{0} {1}]")
        @CsvSource(
            "POST, text/plain", "POST, form", "POST, multipart",
            "PUT, text/plain", "PUT, form", "PUT, multipart",
            "PATCH, text/plain", "PATCH, form", "PATCH, multipart"
        )
        @DisplayName("JSON이 아닌 단순 요청 형식(text/plain·폼·multipart)은 M1~M3 모두 415 C203이고 아무것도 바뀌지 않는다")
        fun `JSON이 아닌 형식은 415`(method: String, format: String) {
            val id = save(NoticeStatus.DRAFT, null)

            val response = simpleRequest(admin(), format).request(method, pathOf(method, id))

            ErrorResponseBytes.assertExact(response, CommonErrorCode.UNSUPPORTED_MEDIA_TYPE)
            assertThat(noticeJpaRepository.findAll().map { it.id to it.status })
                .containsExactly(id to NoticeStatus.DRAFT)
            assertThat(row(id)).containsEntry("title", "공지")
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["text/plain", "form", "multipart"])
        @DisplayName("세션이 없으면 본문 형식을 보기 전에 401 AD202다(JSON이 아니어도 415가 아니다)")
        fun `세션 없음은 형식보다 먼저 401`(format: String) {
            val response = simpleRequest(RestAssured.given(), format).post(NOTICES)

            ErrorResponseBytes.assertExact(response, AdminErrorCode.UNAUTHORIZED)
            assertThat(noticeJpaRepository.count()).isZero()
        }
    }

    private fun admin(): RequestSpecification = RestAssured.given().sessionId(adminSessionId)

    private fun json(): RequestSpecification = admin().contentType(ContentType.JSON)

    private fun simpleRequest(spec: RequestSpecification, format: String): RequestSpecification = when (format) {
        "text/plain" -> spec.contentType(ContentType.TEXT).body(createJson())
        "form" -> spec.contentType(ContentType.URLENC).formParams(FORM_FIELDS)
        else -> FORM_FIELDS.entries.fold(spec) { request, (name, value) -> request.multiPart(name, value) }
    }

    private fun pathOf(method: String, id: Long): String = when (method) {
        "POST" -> NOTICES
        "PATCH" -> "$NOTICES/$id/status"
        else -> "$NOTICES/$id"
    }

    private fun status(id: Long, status: String): Response =
        json().body("""{"status":"$status"}""").request(Method.PATCH, "$NOTICES/$id/status")

    private fun save(status: NoticeStatus, publishedAt: LocalDateTime?, pinned: Boolean = true): Long {
        val entity = NoticeJpaEntity(
            title = "공지", content = "본문", status = status, isPinned = pinned, publishedAt = publishedAt,
            createdAt = SEED_TIME, updatedAt = SEED_TIME
        )
        return noticeJpaRepository.save(entity).id!!
    }

    private fun createJson(vararg overrides: Pair<String, Any?>): String = jsonOf(CREATE_FIELDS, overrides)

    private fun updateJson(vararg overrides: Pair<String, Any?>): String = jsonOf(UPDATE_FIELDS, overrides)

    private fun jsonOf(defaults: List<Pair<String, Any?>>, overrides: Array<out Pair<String, Any?>>): String {
        val fields = linkedMapOf(*defaults.toTypedArray())
        overrides.forEach { (key, value) -> fields[key] = value }
        return Jackson2Mappers.PLAIN.writeValueAsString(fields)
    }

    private fun dataOf(response: Response) = Jackson2Mappers.KOTLIN.readTree(okBody(response)).path("data")

    private fun okBody(response: Response): ByteArray {
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response.asByteArray()
    }

    private fun assertJsonBytes(response: Response, expected: String) {
        assertThat(response.header("Content-Type")).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(okBody(response), Charsets.UTF_8)).isEqualTo(expected)
    }

    private fun assertNotFound(response: Response) =
        ErrorResponseBytes.assertExact(response, NoticeErrorCode.NOTICE_NOT_FOUND)

    private fun row(id: Long): Map<String, Any?> = jdbcTemplate.queryForMap(
        "SELECT title, content, status, is_pinned, DATE_FORMAT(published_at, '$MICROS') AS published_at, " +
            "DATE_FORMAT(created_at, '$MICROS') AS created_at, DATE_FORMAT(updated_at, '$MICROS') AS updated_at " +
            "FROM notice WHERE id = ?",
        id
    )

    private fun kstNow(): LocalDateTime = KstTime.now(clock)

    private fun text(time: LocalDateTime): String = micros(time.toString())

    private fun micros(isoTime: String): String = LocalDateTime.parse(isoTime).toString().let {
        if (it.length == SECONDS_TEXT_LENGTH) "$it.000000" else it.padEnd(MICROS_TEXT_LENGTH, '0')
    }

    private companion object {
        const val NOTICES = "/admin/api/v1/notices"
        const val MISSING_ID = 999_999L
        const val MICROS = "%Y-%m-%dT%H:%i:%s.%f"
        const val SECONDS_TEXT_LENGTH = 19
        const val MICROS_TEXT_LENGTH = 26
        val T1: LocalDateTime = LocalDateTime.of(2026, 12, 1, 10, 0, 0, 123_456_000)
        val CREATE_FIELDS = listOf("title" to "점검 안내", "content" to "본문", "isPinned" to true, "status" to "DRAFT")
        val UPDATE_FIELDS = listOf("title" to "새 제목", "content" to "새 본문", "isPinned" to true)
        val FORM_FIELDS = mapOf("title" to "제목", "content" to "본문", "isPinned" to "true", "status" to "PUBLISHED")
    }
}
