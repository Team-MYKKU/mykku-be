package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.notice.adapter.output.persistence.entity.NoticeJpaEntity
import com.example.mykku.notice.adapter.output.persistence.repository.NoticeJpaRepository
import com.example.mykku.notice.domain.vo.NoticeStatus
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDateTime

@DisplayName("어드민 공지 테스터만 상태 통합 테스트 - 작성·전환과 게시 시각(D3·D15)")
class AdminNoticeTesterApiControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var noticeJpaRepository: NoticeJpaRepository

    private lateinit var sessionId: String

    @BeforeEach
    fun setUp() {
        sessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("테스터만으로 작성하면 200 status TESTER_ONLY이고 게시 시각은 null이다")
    fun `테스터만 작성`() {
        val response = admin().body(CREATE_TESTER).post(NOTICES)

        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        assertThat(response.jsonPath().getString("data.status")).isEqualTo("TESTER_ONLY")
        assertThat(response.jsonPath().getString("data.publishedAt")).isNull()
        assertThat(stored(response.jsonPath().getLong("data.id"))).isEqualTo(NoticeStatus.TESTER_ONLY to null)
    }

    @Test
    @DisplayName("게시한 공지를 테스터만으로 바꾸면 게시 시각은 그대로이고 다시 공개해도 처음 공개 시각이다")
    fun `공개에서 테스터만으로 바꾸고 되돌리기`() {
        val id = save(NoticeStatus.PUBLISHED, PUBLISHED_AT)

        assertThat(change(id, "TESTER_ONLY").jsonPath().getString("data.publishedAt")).isEqualTo(PUBLISHED_AT_TEXT)
        assertThat(change(id, "PUBLISHED").jsonPath().getString("data.publishedAt")).isEqualTo(PUBLISHED_AT_TEXT)
        assertThat(stored(id)).isEqualTo(NoticeStatus.PUBLISHED to PUBLISHED_AT)
    }

    @Test
    @DisplayName("게시한 적 없는 테스터만 공지를 공개하면 그때 게시 시각이 생기고, 비공개로 내리면 상태만 바뀐다")
    fun `게시한 적 없는 테스터만 공지 공개`() {
        val id = save(NoticeStatus.TESTER_ONLY, null)
        val other = save(NoticeStatus.TESTER_ONLY, null)

        val published = change(id, "PUBLISHED")
        val hidden = change(other, "DRAFT")

        assertThat(published.jsonPath().getString("data.publishedAt")).isNotNull()
        assertThat(stored(id).first).isEqualTo(NoticeStatus.PUBLISHED)
        assertThat(hidden.jsonPath().getString("data.status")).isEqualTo("DRAFT")
        assertThat(stored(other)).isEqualTo(NoticeStatus.DRAFT to null)
    }

    @Test
    @DisplayName("테스터만 공지를 테스터만으로 다시 바꿔도 200이고 그대로다")
    fun `같은 상태`() {
        val id = save(NoticeStatus.TESTER_ONLY, null)

        assertThat(change(id, "TESTER_ONLY").statusCode).isEqualTo(200)
        assertThat(stored(id)).isEqualTo(NoticeStatus.TESTER_ONLY to null)
    }

    private fun change(id: Long, status: String): Response {
        val response = admin().body("""{"status":"$status"}""").patch("$NOTICES/$id/status")
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response
    }

    private fun admin() = RestAssured.given().sessionId(sessionId).contentType(ContentType.JSON)

    private fun save(status: NoticeStatus, publishedAt: LocalDateTime?): Long {
        val entity = NoticeJpaEntity(
            title = "공지", content = "본문", status = status, isPinned = false, publishedAt = publishedAt,
            createdAt = SEED_TIME, updatedAt = SEED_TIME
        )
        return noticeJpaRepository.save(entity).id!!
    }

    private fun stored(id: Long): Pair<NoticeStatus, LocalDateTime?> =
        noticeJpaRepository.findById(id).orElseThrow().let { it.status to it.publishedAt }

    private companion object {
        const val NOTICES = "/admin/api/v1/notices"
        const val CREATE_TESTER = """{"title":"테스터 공지","content":"본문","isPinned":false,"status":"TESTER_ONLY"}"""
        const val PUBLISHED_AT_TEXT = "2026-12-02T10:00:00"
        val SEED_TIME: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
        val PUBLISHED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 2, 10, 0)
    }
}
