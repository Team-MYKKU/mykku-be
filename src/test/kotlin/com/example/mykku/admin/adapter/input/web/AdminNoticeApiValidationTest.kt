package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.dto.notice.NoticeRequestMessages
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.notice.adapter.output.persistence.entity.NoticeJpaEntity
import com.example.mykku.util.NoticeSeedTime.SEED_TIME
import com.example.mykku.notice.adapter.output.persistence.repository.NoticeJpaRepository
import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.util.Jackson2Mappers
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Named
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("어드민 공지사항 쓰기 API 입력 검증 통합 테스트")
class AdminNoticeApiValidationTest : BaseControllerTest() {

    @Autowired
    private lateinit var noticeJpaRepository: NoticeJpaRepository

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @Nested
    @DisplayName("M1 작성")
    inner class Create {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @MethodSource("com.example.mykku.admin.adapter.input.web.AdminNoticeApiValidationTest#createFieldErrors")
        @DisplayName("제목·본문 키가 있을 때의 빈 값·공백만·길이 초과와 고정 여부·게시 상태 누락·null은 400 C101 필드 메시지이고 공지가 생기지 않는다")
        fun `필드 메시지`(body: String, message: String) {
            assertInvalid(post(body), message)

            assertThat(noticeJpaRepository.count()).isZero()
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @MethodSource("com.example.mykku.admin.adapter.input.web.AdminNoticeApiValidationTest#createDefaultErrors")
        @DisplayName("제목·본문 키 누락·null, 빈 요청 본문, JSON 형식 오류, 모르는·소문자 상태, 타입 불일치는 400 C101 기본 문구다")
        fun `기본 문구`(body: String) {
            assertInvalid(post(body), CommonErrorCode.INVALID_INPUT.message)

            assertThat(noticeJpaRepository.count()).isZero()
        }

        @Test
        @DisplayName("여러 필드가 함께 틀리면 필드 메시지를 \", \"로 잇는다(순서는 정해져 있지 않아 집합으로 비교)")
        fun `여러 필드 실패`() {
            val body = json("title" to " ", "content" to "", "isPinned" to null, "status" to null)

            val message = assertInvalid(post(body))

            assertThat(message.split(", ")).containsExactlyInAnyOrder(
                NoticeRequestMessages.TITLE_REQUIRED,
                NoticeRequestMessages.CONTENT_REQUIRED,
                NoticeRequestMessages.PINNED_REQUIRED,
                NoticeRequestMessages.STATUS_REQUIRED
            )
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @MethodSource("com.example.mykku.admin.adapter.input.web.AdminNoticeApiValidationTest#acceptedLengths")
        @DisplayName("UTF-16 단위로 제목 100·본문 10,000까지는 200이고 저장값이 보낸 값과 같다(이모지는 2단위)")
        fun `통과 경계`(title: String, content: String) {
            val response = post(json("title" to title, "content" to content))

            assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
            val stored = noticeJpaRepository.findById(response.jsonPath().getLong("data.id")).orElseThrow()
            assertThat(stored.title).isEqualTo(title)
            assertThat(stored.content).isEqualTo(content)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @MethodSource("com.example.mykku.admin.adapter.input.web.AdminNoticeApiValidationTest#createOrdinalTwoStatuses")
        @DisplayName("숫자 status 2(숫자·문자열)는 세 번째 상수 TESTER_ONLY로 받아 작성하고 게시 시각은 없다(D3, 400 C101에서 바뀜)")
        fun `숫자 status 2로 작성`(body: String) {
            val response = post(body)

            assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
            val stored = noticeJpaRepository.findById(response.jsonPath().getLong("data.id")).orElseThrow()
            assertThat(stored.status).isEqualTo(NoticeStatus.TESTER_ONLY)
            assertThat(stored.publishedAt).isNull()
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @MethodSource("com.example.mykku.admin.adapter.input.web.AdminNoticeApiValidationTest#createOutOfRangeStatuses")
        @DisplayName("상수 범위 밖 숫자 status 3(숫자·문자열)으로 작성하면 400 C101 기본 문구이고 공지가 생기지 않는다")
        fun `범위 밖 숫자 status로 작성`(body: String) {
            assertInvalid(post(body), CommonErrorCode.INVALID_INPUT.message)

            assertThat(noticeJpaRepository.count()).isZero()
        }

        @Test
        @DisplayName("Jackson이 문자열로 바꿀 수 있는 값(제목에 숫자 1)은 막지 않고 문자열 \"1\"로 저장한다(문서 그대로)")
        fun `숫자 제목은 문자열로 받는다`() {
            val response = post(json("title" to 1))

            assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
            val stored = noticeJpaRepository.findById(response.jsonPath().getLong("data.id")).orElseThrow()
            assertThat(stored.title).isEqualTo("1")
        }
    }

    @Nested
    @DisplayName("M2 수정")
    inner class Update {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @MethodSource("com.example.mykku.admin.adapter.input.web.AdminNoticeApiValidationTest#updateErrors")
        @DisplayName("제목·본문·고정 여부 규칙은 작성과 같고, 400이면 공지는 그대로다")
        fun `수정 검증`(body: String, message: String) {
            val id = saveNotice()

            assertInvalid(put(id, body), message)

            assertThat(noticeJpaRepository.findById(id).orElseThrow().title).isEqualTo(ORIGINAL_TITLE)
        }

        @Test
        @DisplayName("수정 본문에 status를 넣어도 무시되고(모르는 필드) 게시 상태는 바뀌지 않는다")
        fun `수정은 상태를 바꾸지 않는다`() {
            val id = saveNotice()

            val response = put(id, json("status" to "PUBLISHED", "title" to "바뀐 제목"))

            assertThat(response.statusCode).isEqualTo(200)
            val stored = noticeJpaRepository.findById(id).orElseThrow()
            assertThat(stored.status).isEqualTo(NoticeStatus.DRAFT)
            assertThat(stored.publishedAt).isNull()
            assertThat(stored.title).isEqualTo("바뀐 제목")
        }
    }

    @Nested
    @DisplayName("M3 게시 상태 전환")
    inner class ChangeStatus {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @MethodSource("com.example.mykku.admin.adapter.input.web.AdminNoticeApiValidationTest#statusErrors")
        @DisplayName("status 누락·null은 필드 메시지, 모르는·소문자 값과 빈 요청 본문은 기본 문구이고 공지는 그대로다")
        fun `전환 검증`(body: String, message: String) {
            val id = saveNotice()

            assertInvalid(patch(id, body), message)

            assertThat(noticeJpaRepository.findById(id).orElseThrow().status).isEqualTo(NoticeStatus.DRAFT)
        }

        @Test
        @DisplayName("현재 동작 - 숫자 status는 상수 순서(0 DRAFT, 1 PUBLISHED)로 받아들인다(Jackson 전역 성질, 상수 순서를 바꾸지 않는다)")
        fun `숫자 status는 순서로 받는다`() {
            val id = saveNotice()

            val response = patch(id, """{"status":1}""")

            assertThat(response.statusCode).isEqualTo(200)
            assertThat(noticeJpaRepository.findById(id).orElseThrow().status).isEqualTo(NoticeStatus.PUBLISHED)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @MethodSource("com.example.mykku.admin.adapter.input.web.AdminNoticeApiValidationTest#changeOrdinalTwoStatuses")
        @DisplayName("숫자 status 2(숫자·문자열)는 TESTER_ONLY로 바꾼다(D3, 400 C101에서 바뀜)")
        fun `숫자 status 2는 테스터만으로 바꾼다`(body: String) {
            val id = saveNotice()

            assertThat(patch(id, body).statusCode).isEqualTo(200)

            assertThat(noticeJpaRepository.findById(id).orElseThrow().status).isEqualTo(NoticeStatus.TESTER_ONLY)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @MethodSource("com.example.mykku.admin.adapter.input.web.AdminNoticeApiValidationTest#changeOutOfRangeStatuses")
        @DisplayName("상수 범위 밖 숫자 status 3(숫자·문자열)은 400 C101 기본 문구이고 공지는 그대로다")
        fun `범위 밖 숫자 status는 거부한다`(body: String) {
            val id = saveNotice()

            assertInvalid(patch(id, body), CommonErrorCode.INVALID_INPUT.message)

            assertThat(noticeJpaRepository.findById(id).orElseThrow().status).isEqualTo(NoticeStatus.DRAFT)
        }
    }

    private fun post(body: String): Response =
        RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON).body(body).post(NOTICES)

    private fun put(id: Long, body: String): Response =
        RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON).body(body).put("$NOTICES/$id")

    private fun patch(id: Long, body: String): Response = RestAssured.given().sessionId(adminSessionId)
        .contentType(ContentType.JSON).body(body).patch("$NOTICES/$id/status")

    private fun assertInvalid(response: Response, message: String) {
        assertThat(assertInvalid(response)).isEqualTo(message)
    }

    private fun assertInvalid(response: Response): String {
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(400)
        assertThat(response.jsonPath().getString("code")).isEqualTo(CommonErrorCode.INVALID_INPUT.code)
        return response.jsonPath().getString("message")
    }

    private fun saveNotice(): Long {
        val notice = NoticeJpaEntity(
            title = ORIGINAL_TITLE, content = "본문", status = NoticeStatus.DRAFT, isPinned = false, publishedAt = null,
            createdAt = SEED_TIME, updatedAt = SEED_TIME
        )
        return noticeJpaRepository.save(notice).id!!
    }

    companion object {
        private const val NOTICES = "/admin/api/v1/notices"
        private const val ORIGINAL_TITLE = "원래 제목"
        private val CREATE = listOf("title" to "제목", "content" to "본문", "isPinned" to true, "status" to "DRAFT")
        private val UPDATE = listOf("title" to "새 제목", "content" to "새 본문", "isPinned" to false)

        @JvmStatic
        fun createFieldErrors(): List<Arguments> = textFieldErrors(CREATE) + listOf(
            case("상태 누락", jsonWithout(CREATE, "status"), NoticeRequestMessages.STATUS_REQUIRED),
            case("상태 null", jsonOf(CREATE, "status" to null), NoticeRequestMessages.STATUS_REQUIRED)
        )

        @JvmStatic
        fun createDefaultErrors(): List<Arguments> = listOf(
            case("제목 키 누락", jsonWithout(CREATE, "title")),
            case("제목 null", jsonOf(CREATE, "title" to null)),
            case("본문 키 누락", jsonWithout(CREATE, "content")),
            case("본문 null", jsonOf(CREATE, "content" to null)),
            case("빈 요청 본문", ""),
            case("JSON 형식 오류", """{"title":"제목","""),
            case("모르는 상태", jsonOf(CREATE, "status" to "HIDDEN")),
            case("소문자 상태", jsonOf(CREATE, "status" to "draft")),
            case("고정 여부 타입 불일치", jsonOf(CREATE, "isPinned" to "yes"))
        )

        @JvmStatic
        fun acceptedLengths(): List<Arguments> = listOf(
            case("제목 100자·본문 10,000자", "가".repeat(100), "나".repeat(10_000)),
            case("이모지 제목 50개(100단위)", "😀".repeat(50), "본문"),
            case("이모지 본문 5,000개(10,000단위)", "제목", "😀".repeat(5_000))
        )

        @JvmStatic
        fun updateErrors(): List<Arguments> = textFieldErrors(UPDATE) + listOf(
            case("제목 키 누락", jsonWithout(UPDATE, "title"), CommonErrorCode.INVALID_INPUT.message),
            case("본문 null", jsonOf(UPDATE, "content" to null), CommonErrorCode.INVALID_INPUT.message)
        )

        @JvmStatic
        fun statusErrors(): List<Arguments> = listOf(
            case("상태 누락", "{}", NoticeRequestMessages.STATUS_REQUIRED),
            case("상태 null", """{"status":null}""", NoticeRequestMessages.STATUS_REQUIRED),
            case("모르는 상태", """{"status":"HIDDEN"}""", CommonErrorCode.INVALID_INPUT.message),
            case("소문자 상태", """{"status":"published"}""", CommonErrorCode.INVALID_INPUT.message),
            case("빈 요청 본문", "", CommonErrorCode.INVALID_INPUT.message)
        )

        @JvmStatic
        fun createOrdinalTwoStatuses(): List<Arguments> = listOf(
            case("숫자 2", jsonOf(CREATE, "status" to 2)),
            case("문자열 \"2\"", jsonOf(CREATE, "status" to "2"))
        )

        @JvmStatic
        fun createOutOfRangeStatuses(): List<Arguments> = listOf(
            case("숫자 3", jsonOf(CREATE, "status" to 3)),
            case("문자열 \"3\"", jsonOf(CREATE, "status" to "3"))
        )

        @JvmStatic
        fun changeOrdinalTwoStatuses(): List<Arguments> = listOf(
            case("숫자 2", """{"status":2}"""),
            case("문자열 \"2\"", """{"status":"2"}""")
        )

        @JvmStatic
        fun changeOutOfRangeStatuses(): List<Arguments> = listOf(
            case("숫자 3", """{"status":3}"""),
            case("문자열 \"3\"", """{"status":"3"}""")
        )

        private fun textFieldErrors(defaults: List<Pair<String, Any?>>): List<Arguments> = listOf(
            case("빈 제목", jsonOf(defaults, "title" to ""), NoticeRequestMessages.TITLE_REQUIRED),
            case("공백만인 제목", jsonOf(defaults, "title" to " \t\n "), NoticeRequestMessages.TITLE_REQUIRED),
            case("101자 제목", jsonOf(defaults, "title" to "가".repeat(101)), NoticeRequestMessages.TITLE_SIZE),
            case("이모지 51개 제목", jsonOf(defaults, "title" to "😀".repeat(51)), NoticeRequestMessages.TITLE_SIZE),
            case("빈 본문", jsonOf(defaults, "content" to ""), NoticeRequestMessages.CONTENT_REQUIRED),
            case("공백만인 본문", jsonOf(defaults, "content" to "  \n  "), NoticeRequestMessages.CONTENT_REQUIRED),
            case("10,001자 본문", jsonOf(defaults, "content" to "가".repeat(10_001)), NoticeRequestMessages.CONTENT_SIZE),
            case("고정 여부 누락", jsonWithout(defaults, "isPinned"), NoticeRequestMessages.PINNED_REQUIRED),
            case("고정 여부 null", jsonOf(defaults, "isPinned" to null), NoticeRequestMessages.PINNED_REQUIRED),
            case("pinned 키만", pinnedKeyOnly(defaults), NoticeRequestMessages.PINNED_REQUIRED)
        )

        private fun case(label: String, first: String, vararg rest: String): Arguments =
            Arguments.of(Named.of(label, first), *rest)

        private fun pinnedKeyOnly(defaults: List<Pair<String, Any?>>): String {
            val fields = linkedMapOf(*defaults.filter { it.first != "isPinned" }.toTypedArray())
            fields["pinned"] = true
            return Jackson2Mappers.PLAIN.writeValueAsString(fields)
        }

        private fun jsonWithout(defaults: List<Pair<String, Any?>>, key: String): String =
            Jackson2Mappers.PLAIN.writeValueAsString(linkedMapOf(*defaults.filter { it.first != key }.toTypedArray()))

        private fun jsonOf(defaults: List<Pair<String, Any?>>, vararg overrides: Pair<String, Any?>): String {
            val fields = linkedMapOf(*defaults.toTypedArray())
            overrides.forEach { (key, value) -> fields[key] = value }
            return Jackson2Mappers.PLAIN.writeValueAsString(fields)
        }

        private fun json(vararg overrides: Pair<String, Any?>): String = jsonOf(CREATE, *overrides)
    }
}
