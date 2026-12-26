package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.HibernateStatisticsDelta
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.env.Environment
import java.time.LocalDate

@DisplayName("덕담 댓글 작성·수정·목록의 SQL 수 현재 동작 (P34-② MAINT-26·27 기준, 수정은 덕담 공개 상태 조회 +1)")
class DailyMessageCommentStatementCountTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var environment: Environment

    private lateinit var author: MemberJpaEntity
    private lateinit var dailyMessage: DailyMessageJpaEntity
    private lateinit var comment: DailyMessageCommentJpaEntity

    private val osivOn: Boolean by lazy {
        environment.getProperty("spring.jpa.open-in-view", Boolean::class.java, true)
    }

    @BeforeEach
    fun setUpFixture() {
        author = createAndSaveMember(memberId = "stmtdm", email = "stmtdm@example.com", socialId = "stmtdm")
        dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "SQL 덕담", content = "본문", date = LocalDate.of(2026, 3, 1))
        )
        comment = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "댓글", dailyMessage = dailyMessage, member = author)
        )
    }

    @Test
    @DisplayName("작성(최상위·답글)·수정(다른 내용·같은 내용)·목록의 SQL 수")
    fun `덕담 댓글 SQL 수`() {
        val actual = linkedMapOf(
            "최상위 작성" to statements { post(null) },
            "답글 작성" to statements { post(comment.id) },
            "다른 내용 수정" to statements { put("다른 내용") },
            "같은 내용 수정" to statements { put("다른 내용") },
            "목록" to statements { list() }
        )

        assertThat(actual).containsExactlyEntriesOf(if (osivOn) EXPECTED_OSIV_ON else EXPECTED_OSIV_OFF)
    }

    private fun statements(request: () -> Response): Long =
        HibernateStatisticsDelta(entityManagerFactory).statements {
            assertThat(request().statusCode).isEqualTo(200)
        }

    private fun post(parentId: Long?): Response =
        authorized().contentType(ContentType.JSON).body(CreateDailyMessageCommentRequest("새 댓글", parentId))
            .post("/api/v1/daily-messages/{dailyMessageId}/comments", dailyMessage.id)

    private fun put(content: String): Response =
        authorized().contentType(ContentType.JSON).body(UpdateDailyMessageCommentRequest(content))
            .put("/api/v1/daily-messages/comments/{commentId}", comment.id)

    private fun list(): Response =
        authorized().get("/api/v1/daily-messages/{dailyMessageId}/comments", dailyMessage.id)

    private fun authorized() = RestAssured.given().headers(createAuthHeaders(author.id))

    private companion object {
        const val VISIBILITY_LOOKUP = 1L
        const val ACTIVITY_OUTBOX = 2L
        val EXPECTED_OSIV_ON = linkedMapOf(
            "최상위 작성" to 13L + ACTIVITY_OUTBOX,
            "답글 작성" to 13L + ACTIVITY_OUTBOX,
            "다른 내용 수정" to 9L + VISIBILITY_LOOKUP,
            "같은 내용 수정" to 8L + VISIBILITY_LOOKUP,
            "목록" to 9L
        )
        val EXPECTED_OSIV_OFF = linkedMapOf(
            "최상위 작성" to 14L + ACTIVITY_OUTBOX,
            "답글 작성" to 14L + ACTIVITY_OUTBOX,
            "다른 내용 수정" to 9L + VISIBILITY_LOOKUP,
            "같은 내용 수정" to 8L + VISIBILITY_LOOKUP,
            "목록" to 9L
        )
    }
}
