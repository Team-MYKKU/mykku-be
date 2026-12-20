package com.example.mykku.notice.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.notice.adapter.output.persistence.entity.NoticeJpaEntity
import com.example.mykku.notice.adapter.output.persistence.repository.NoticeJpaRepository
import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.notice.exception.NoticeErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.JwtTestTokens
import com.example.mykku.util.NoticeSeedTime.SEED_TIME
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8
import java.time.LocalDateTime

@DisplayName("앱 공지사항 API 통합 테스트(목록 GET /api/v1/notices·상세 GET /api/v1/notices/{noticeId}, 인증 불필요)")
class NoticeControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var noticeJpaRepository: NoticeJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Nested
    @DisplayName("가시성")
    inner class Visibility {

        @Test
        @DisplayName(
            "목록에는 게시 공지만 나오고, 비공개 초안·비공개로 내린 공지·게시 시각이 미래인 공지는 항목에도 없고 " +
                "쪽이 꽉 차 count 쿼리가 따로 돌 때의 전체 수에도 없다"
        )
        fun `목록은 보이는 공지만`() {
            val published = listOf(PAST, PAST.plusDays(2)).map { save("게시 공지", NoticeStatus.PUBLISHED, it) }
            save("비공개 초안", NoticeStatus.DRAFT, null, pinned = true)
            save("내린 공지", NoticeStatus.DRAFT, PAST.plusDays(1), pinned = true)
            insertFuture("미래 공지")

            list().then().statusCode(200).body("data.content.id", contains(published[1].toInt(), published[0].toInt()))
            list(mapOf("size" to "1")).then().statusCode(200)
                .body("data.content.id", contains(published[1].toInt()))
                .body("data.totalElements", equalTo(2))
                .body("data.totalPages", equalTo(2))
        }

        @Test
        @DisplayName("게시 공지는 상세가 보이고, 비공개 초안·내린 공지·미래 공지는 있어도 상세가 404 NT001이다")
        fun `상세는 보이는 공지만`() {
            val published = save("게시 공지", NoticeStatus.PUBLISHED, PAST)
            val hidden = listOf(
                save("비공개 초안", NoticeStatus.DRAFT, null),
                save("내린 공지", NoticeStatus.DRAFT, PAST),
                insertFuture("미래 공지")
            )

            detail(published).then().statusCode(200).body("data.title", equalTo("게시 공지"))
            hidden.forEach { ErrorResponseBytes.assertExact(detail(it), NoticeErrorCode.NOTICE_NOT_FOUND) }
        }

        @Test
        @DisplayName("보이던 공지를 지우면 목록에서 빠지고 상세는 404 NT001이다")
        fun `삭제한 공지`() {
            val deleted = save("지울 공지", NoticeStatus.PUBLISHED, PAST)
            val kept = save("남길 공지", NoticeStatus.PUBLISHED, PAST)
            noticeJpaRepository.deleteById(deleted)

            list().then().statusCode(200).body("data.content.id", contains(kept.toInt()))
            ErrorResponseBytes.assertExact(detail(deleted), NoticeErrorCode.NOTICE_NOT_FOUND)
        }
    }

    @Nested
    @DisplayName("정렬")
    inner class Order {

        @Test
        @DisplayName("고정 공지가 게시 시각과 관계없이 먼저이고, 고정끼리·일반끼리는 게시 시각 최신순이다")
        fun `고정 먼저 그다음 최신순`() {
            val oldPinned = save("오래된 고정", NoticeStatus.PUBLISHED, PAST, pinned = true)
            val newest = save("최신 일반", NoticeStatus.PUBLISHED, PAST.plusDays(10))
            val middle = save("중간 일반", NoticeStatus.PUBLISHED, PAST.plusDays(5))
            val newPinned = save("새 고정", NoticeStatus.PUBLISHED, PAST.plusDays(1), pinned = true)

            list().then().statusCode(200)
                .body("data.content.id", contains(newPinned.toInt(), oldPinned.toInt(), newest.toInt(), middle.toInt()))
                .body("data.content.isPinned", contains(true, true, false, false))
        }

        @Test
        @DisplayName("게시 시각이 같은 공지 2건은 id가 큰 공지가 먼저다")
        fun `동률은 id 내림차순`() {
            val first = save("먼저 쓴 공지", NoticeStatus.PUBLISHED, PAST)
            val second = save("나중에 쓴 공지", NoticeStatus.PUBLISHED, PAST)

            list().then().statusCode(200).body("data.content.id", contains(second.toInt(), first.toInt()))
        }

        @Test
        @DisplayName("고정 공지가 size보다 많으면 고정 순서가 다음 쪽으로 이어지고 일반 공지는 그 뒤에 온다")
        fun `고정 공지가 쪽을 넘는다`() {
            val pinned = (1L..3L).map { save("고정 $it", NoticeStatus.PUBLISHED, PAST.plusDays(it), pinned = true) }
            val normal = save("일반", NoticeStatus.PUBLISHED, PAST.plusDays(30))

            list(mapOf("page" to "0", "size" to "2")).then().statusCode(200)
                .body("data.content.id", contains(pinned[2].toInt(), pinned[1].toInt()))
                .body("data.isLast", equalTo(false))
            list(mapOf("page" to "1", "size" to "2")).then().statusCode(200)
                .body("data.content.id", contains(pinned[0].toInt(), normal.toInt()))
                .body("data.isLast", equalTo(true))
        }
    }

    @Nested
    @DisplayName("쪽")
    inner class Paging {

        @Test
        @DisplayName("page·size를 생략하면 page 0·size 20이고, 보이는 공지가 21건이면 첫 쪽 20건·전체 21·쪽 수 2·마지막 아님이다")
        fun `기본 쪽`() {
            (1L..21L).forEach { save("공지 $it", NoticeStatus.PUBLISHED, PAST.plusMinutes(it)) }

            list().then().statusCode(200)
                .body("data.content.size()", equalTo(20))
                .body("data.page", equalTo(0))
                .body("data.size", equalTo(20))
                .body("data.totalElements", equalTo(21))
                .body("data.totalPages", equalTo(2))
                .body("data.isLast", equalTo(false))
        }

        @Test
        @DisplayName("size로 자른 마지막 쪽은 남은 항목이고, 마지막 쪽을 넘은 page는 빈 content에 전체 수·쪽 수 그대로·마지막 쪽이다")
        fun `마지막 쪽과 그 너머`() {
            (1L..3L).forEach { save("공지 $it", NoticeStatus.PUBLISHED, PAST.plusMinutes(it)) }
            save("비공개", NoticeStatus.DRAFT, null)

            list(mapOf("page" to "1", "size" to "2")).then().statusCode(200)
                .body("data.content.size()", equalTo(1))
                .body("data.totalElements", equalTo(3))
                .body("data.isLast", equalTo(true))
            list(mapOf("page" to "5", "size" to "2")).then().statusCode(200)
                .body("data.content", empty<Any>())
                .body("data.page", equalTo(5))
                .body("data.totalElements", equalTo(3))
                .body("data.totalPages", equalTo(2))
                .body("data.isLast", equalTo(true))
        }

        @Test
        @DisplayName("page가 Int 최대값(오프셋 = Int 최대값, size 1)이어도 isLast는 true다 — PageImpl.isLast의 Int 넘침을 쓰지 않는다")
        fun `page Int 최대값의 isLast`() {
            save("공지", NoticeStatus.PUBLISHED, PAST)

            list(mapOf("page" to Int.MAX_VALUE.toString(), "size" to "1")).then().statusCode(200)
                .body("data.content", empty<Any>())
                .body("data.page", equalTo(Int.MAX_VALUE))
                .body("data.totalElements", equalTo(1))
                .body("data.isLast", equalTo(true))
        }

        @ParameterizedTest
        @ValueSource(strings = ["page=2147483648", "size=2147483648", "page=-2147483649"])
        @DisplayName("Int 범위를 넘는 page·size는 범위 검사(C103·C104) 전에 400 C106이다")
        fun `Int 범위 밖 숫자는 C106`(query: String) {
            val (key, value) = query.split("=")
            ErrorResponseBytes.assertExact(list(mapOf(key to value)), CommonErrorCode.INVALID_PARAMETER_TYPE)
        }

        @Test
        @DisplayName("보이는 공지가 없으면 빈 content·전체 수 0·쪽 수 0·마지막 쪽이다")
        fun `빈 목록`() {
            save("비공개 초안", NoticeStatus.DRAFT, null)

            assertThat(body(list())).isEqualTo(
                """{"message":"$LIST_MESSAGE","data":{"content":[],"page":0,"size":20,""" +
                    """"totalElements":0,"totalPages":0,"isLast":true}}"""
            )
        }
    }

    @Nested
    @DisplayName("응답 본문")
    inner class ResponseBody {

        @Test
        @DisplayName(
            "목록 응답은 message와 data(content 항목 id·title·isPinned·publishedAt, " +
                "page·size·totalElements·totalPages·isLast) 순서 그대로다"
        )
        fun `목록 응답 바이트`() {
            val normal = save("1.3.0 업데이트 안내", NoticeStatus.PUBLISHED, LocalDateTime.of(2026, 2, 10, 9, 30))
            val pinned = save("12월 정기 점검 안내", NoticeStatus.PUBLISHED, MICROS_PAST, pinned = true)

            assertThat(body(list())).isEqualTo(
                """{"message":"$LIST_MESSAGE","data":{"content":[""" +
                    """{"id":$pinned,"title":"12월 정기 점검 안내","isPinned":true,""" +
                    """"publishedAt":"2026-01-01T09:00:00.123456"},""" +
                    """{"id":$normal,"title":"1.3.0 업데이트 안내","isPinned":false,"publishedAt":"2026-02-10T09:30:00"}""" +
                    """],"page":0,"size":20,"totalElements":2,"totalPages":1,"isLast":true}}"""
            )
        }

        @Test
        @DisplayName("상세 응답은 message와 data(id·title·content·isPinned·publishedAt) 순서 그대로이고 본문 줄바꿈은 \\n이다")
        fun `상세 응답 바이트`() {
            val id = save("12월 정기 점검 안내", NoticeStatus.PUBLISHED, MICROS_PAST, pinned = true, content = "첫 줄\n둘째 줄")

            assertThat(body(detail(id))).isEqualTo(
                """{"message":"$DETAIL_MESSAGE","data":{"id":$id,"title":"12월 정기 점검 안내",""" +
                    """"content":"첫 줄\n둘째 줄","isPinned":true,"publishedAt":"2026-01-01T09:00:00.123456"}}"""
            )
        }

        @Test
        @DisplayName("제목·본문은 관리자가 넣은 문자열을 가공 없이 돌려준다(HTML 태그·URL·이모지·CRLF 그대로)")
        fun `본문은 가공하지 않는다`() {
            val title = "<b>점검</b> & 안내 😀"
            val content = "첫 줄\r\n<script>alert(1)</script>\nhttps://example.com/a?b=1&c=2 javascript:alert(1)"
            val id = save(title, NoticeStatus.PUBLISHED, PAST, content = content)

            detail(id).then().statusCode(200)
                .body("data.title", equalTo(title))
                .body("data.content", equalTo(content))
            list().then().statusCode(200).body("data.content.title", contains(title))
        }
    }

    @Nested
    @DisplayName("상세 404·형식 오류")
    inner class NotFound {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["999999", "0", "-1"])
        @DisplayName("다른 공지가 보여도 없는 id·0·음수 id의 상세는 404 NT001이다")
        fun `없는 id는 404`(noticeId: String) {
            save("보이는 공지", NoticeStatus.PUBLISHED, PAST)

            ErrorResponseBytes.assertExact(detailOf(noticeId), NoticeErrorCode.NOTICE_NOT_FOUND)
        }

        @Test
        @DisplayName("숫자가 아닌 id의 상세는 400 C106이다")
        fun `숫자가 아닌 id는 C106`() {
            ErrorResponseBytes.assertExact(detailOf("abc"), CommonErrorCode.INVALID_PARAMETER_TYPE)
        }
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(TokenVariant::class)
    @DisplayName(
        "쓸 수 없는 토큰(형식 오류·만료·리프레시·다른 서명·없는 회원)과 테스터가 아닌 회원의 유효 토큰은 비로그인과 같다 " +
            "- 테스터만 공지가 있어도 목록·상세는 헤더 없을 때와 같은 200 응답이다"
    )
    fun `쓸 수 없는 토큰은 비로그인과 같다`(variant: TokenVariant) {
        val id = save("공지", NoticeStatus.PUBLISHED, PAST, pinned = true)
        save("테스터 공지", NoticeStatus.TESTER_ONLY, null)
        val authorization = variant.authorization(jwtTestTokens, createAndSaveMember().id!!)

        listOf(LIST_PATH, "$LIST_PATH/$id").forEach { path ->
            val anonymous = RestAssured.given().get(path)
            val withToken = RestAssured.given().header(HttpHeaders.AUTHORIZATION, authorization).get(path)
            assertThat(listOf(anonymous.statusCode, withToken.statusCode)).`as`(path).containsOnly(200)
            assertThat(body(withToken)).`as`(path).isEqualTo(body(anonymous))
        }
    }

    enum class TokenVariant(private val make: (JwtTestTokens, Long) -> String) {
        MALFORMED({ _, _ -> "Bearer x" }),
        LOWERCASE_BEARER({ tokens, memberPk -> "bearer " + tokens.access(memberPk) }),
        EXPIRED_ACCESS({ tokens, memberPk -> JwtTestTokens.bearer(tokens.expiredAccess(memberPk)) }),
        REFRESH({ tokens, memberPk -> JwtTestTokens.bearer(tokens.refresh(memberPk)) }),
        OTHER_SECRET({ tokens, memberPk -> JwtTestTokens.bearer(tokens.otherSecretAccess(memberPk)) }),
        MISSING_MEMBER({ tokens, _ -> JwtTestTokens.bearer(tokens.access(MISSING_MEMBER_PK)) }),
        VALID_ACCESS({ tokens, memberPk -> JwtTestTokens.bearer(tokens.access(memberPk)) });

        fun authorization(tokens: JwtTestTokens, memberPk: Long): String = make(tokens, memberPk)
    }

    private fun list(query: Map<String, String> = emptyMap()): Response =
        RestAssured.given().queryParams(query).get(LIST_PATH)

    private fun detail(id: Long): Response = detailOf(id.toString())

    private fun detailOf(noticeId: String): Response = RestAssured.given().get("$LIST_PATH/$noticeId")

    private fun body(response: Response): String = String(response.asByteArray(), UTF_8)

    private fun save(
        title: String,
        status: NoticeStatus,
        publishedAt: LocalDateTime?,
        pinned: Boolean = false,
        content: String = "본문"
    ): Long {
        val entity = NoticeJpaEntity(
            title = title, content = content, status = status, isPinned = pinned, publishedAt = publishedAt,
            createdAt = SEED_TIME, updatedAt = SEED_TIME
        )
        return noticeJpaRepository.save(entity).id!!
    }

    private fun insertFuture(title: String): Long {
        jdbcTemplate.update(
            "INSERT INTO notice (title, content, status, is_pinned, published_at, created_at, updated_at) " +
                "VALUES (?, '본문', 'PUBLISHED', TRUE, DATE_ADD(NOW(6), INTERVAL 1 DAY), NOW(6), NOW(6))",
            title
        )
        return jdbcTemplate.queryForObject("SELECT id FROM notice WHERE title = ?", Long::class.java, title)!!
    }

    private companion object {
        const val LIST_PATH = "/api/v1/notices"
        const val LIST_MESSAGE = "공지사항 목록을 성공적으로 조회했습니다."
        const val DETAIL_MESSAGE = "공지사항을 성공적으로 조회했습니다."
        const val MISSING_MEMBER_PK = 999_999L
        val PAST: LocalDateTime = LocalDateTime.of(2026, 1, 5, 9, 0)
        val MICROS_PAST: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0, 0, 123_456_000)
    }
}
