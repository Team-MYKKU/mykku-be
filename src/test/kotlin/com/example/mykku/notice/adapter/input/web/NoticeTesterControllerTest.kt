package com.example.mykku.notice.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notice.adapter.output.persistence.entity.NoticeJpaEntity
import com.example.mykku.notice.adapter.output.persistence.repository.NoticeJpaRepository
import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.notice.exception.NoticeErrorCode
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("공지 목록·상세 선택 인증 - 테스터 토큰이면 테스터만 공지도 보이고, 그 밖의 토큰은 헤더 없을 때와 같다(D5)")
class NoticeTesterControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var noticeJpaRepository: NoticeJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var general: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity
    private var published: Long = 0
    private var testerOnly: Long = 0
    private var draft: Long = 0

    @BeforeEach
    fun setUp() {
        general = createAndSaveMember(memberId = "general01", email = "general@example.com", socialId = "general")
        tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)
        published = save("공개 공지", NoticeStatus.PUBLISHED, publishedAt = PAST, createdAt = PAST)
        testerOnly = save("테스터 공지", NoticeStatus.TESTER_ONLY, publishedAt = null, createdAt = PAST.plusDays(1))
        draft = save("초안", NoticeStatus.DRAFT, publishedAt = null, createdAt = PAST.plusDays(2))
    }

    @Test
    @DisplayName("테스터 토큰이면 목록에 테스터만 공지가 작성 시각 기준으로 함께 나오고 개수에 들어가며, 비공개는 빠진다")
    fun `테스터 목록`() {
        val page = get(LIST, tester).jsonPath()

        assertThat(page.getList("data.content.id", Long::class.java)).containsExactly(testerOnly, published)
        assertThat(page.getString("data.content[0].publishedAt")).isEqualTo("2026-01-06T09:00:00")
        assertThat(page.getLong("data.totalElements")).isEqualTo(2)
    }

    @Test
    @DisplayName("테스터 토큰이면 테스터만 공지 상세가 200이고 게시 시각은 작성 시각이며, 비공개는 404 NT001이다")
    fun `테스터 상세`() {
        val detail = get("$LIST/$testerOnly", tester)

        assertThat(detail.statusCode).isEqualTo(200)
        assertThat(detail.jsonPath().getString("data.publishedAt")).isEqualTo("2026-01-06T09:00:00")
        ErrorResponseBytes.assertExact(get("$LIST/$draft", tester), NoticeErrorCode.NOTICE_NOT_FOUND)
    }

    @Test
    @DisplayName("테스터가 아닌 회원의 유효 토큰은 헤더 없을 때와 바이트가 같고, 테스터만 공지 상세는 404 NT001이다")
    fun `일반 회원 토큰은 비로그인과 같다`() {
        listOf(LIST, "$LIST/$published").forEach { path ->
            assertThat(body(get(path, general))).`as`(path).isEqualTo(body(RestAssured.given().get(path)))
        }
        ErrorResponseBytes.assertExact(get("$LIST/$testerOnly", general), NoticeErrorCode.NOTICE_NOT_FOUND)
    }

    @Test
    @DisplayName("테스터 지정을 해제하면 같은 토큰의 다음 요청부터 일반 회원과 같다")
    fun `해제 뒤에는 일반 회원`() {
        assertThat(get("$LIST/$testerOnly", tester).statusCode).isEqualTo(200)

        jdbcTemplate.update("UPDATE member SET is_tester = FALSE WHERE id = ?", tester.id)

        ErrorResponseBytes.assertExact(get("$LIST/$testerOnly", tester), NoticeErrorCode.NOTICE_NOT_FOUND)
        assertThat(body(get(LIST, tester))).isEqualTo(body(RestAssured.given().get(LIST)))
    }

    @Test
    @DisplayName("탈퇴한 테스터의 토큰은 비로그인과 같다(401 없이 공개 공지만)")
    fun `탈퇴한 테스터 토큰`() {
        val token = getBearerToken(tester.id)
        withdraw(tester)

        val response = RestAssured.given().header(HttpHeaders.AUTHORIZATION, token).get(LIST)

        assertThat(body(response)).isEqualTo(body(RestAssured.given().get(LIST)))
    }

    private fun get(path: String, member: MemberJpaEntity): Response =
        RestAssured.given().headers(createAuthHeaders(member.id)).get(path)

    private fun body(response: Response): String {
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return String(response.asByteArray(), Charsets.UTF_8)
    }

    private fun save(title: String, status: NoticeStatus, publishedAt: LocalDateTime?, createdAt: LocalDateTime): Long {
        val entity = NoticeJpaEntity(
            title = title, content = "본문", status = status, isPinned = false, publishedAt = publishedAt,
            createdAt = createdAt, updatedAt = createdAt
        )
        return noticeJpaRepository.save(entity).id!!
    }

    private companion object {
        const val LIST = "/api/v1/notices"
        val PAST: LocalDateTime = LocalDateTime.of(2026, 1, 5, 9, 0)
    }
}
