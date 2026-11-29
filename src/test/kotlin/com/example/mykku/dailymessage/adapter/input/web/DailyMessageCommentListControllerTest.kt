package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("하루 덕담 댓글 목록 정렬·페이지 통합 테스트")
class DailyMessageCommentListControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("댓글 목록 조회 - 최상위 댓글은 id 순서가 아닌 작성 시각 최신순이고 size 2면 page 0은 2개·hasNext true, page 1은 1개·false다")
    fun `getComments - 최상위 댓글을 createdAt 최신순으로 size 2씩 page 0·1로 나눈다`() {
        val scenario = saveListScenario()
        val (newest, middle, oldest) = scenario.newestFirst

        requestPage(scenario.target, page = 0, hasNext = true)
            .body("data.comments.id", contains(newest.id!!.toInt(), middle.id!!.toInt()))
            .body("data.comments.createdAt", contains("2026-01-01T12:00:00", "2026-01-01T11:00:00"))
        requestPage(scenario.target, page = 1, hasNext = false)
            .body("data.comments.id", contains(oldest.id!!.toInt()))
            .body("data.comments[0].replies.id", contains(scenario.reply.id!!.toInt()))
    }

    @Test
    @DisplayName("댓글 목록 조회 - 마지막 페이지를 넘는 page 5는 200이고 comments가 빈 배열이며 totalElements는 3, hasNext는 false다")
    fun `getComments - 마지막 페이지를 넘는 page는 빈 comments와 전체 개수를 돌려준다`() {
        val scenario = saveListScenario()

        requestPage(scenario.target, page = 5, hasNext = false)
            .body("data.comments.size()", equalTo(0))
    }

    @Test
    @DisplayName("댓글 목록 조회 - 다른 덕담과 그 댓글이 저장돼 있어도 없는 덕담 id로 조회하면 404 DM001")
    fun `getComments - 다른 덕담이 있어도 없는 덕담 id면 404 DM001을 반환한다`() {
        saveListScenario()

        requestComments(MISSING_DAILY_MESSAGE_ID, page = 0, size = PAGE_SIZE)
            .statusCode(404)
            .body("code", equalTo(DailyMessageErrorCode.DAILY_MESSAGE_NOT_FOUND.code))
    }

    private fun saveListScenario(): ListScenario {
        val author = createAndSaveMember(memberId = "dmlistauthor", email = "dmlistauthor@example.com")
        val decoy = saveComment(saveDailyMessage("다른 덕담"), author, "다른 덕담 댓글")
        val target = saveDailyMessage("목록 덕담")
        val comments = (0..2).map { saveComment(target, author, "최상위 댓글 $it") }
        val reply = saveComment(target, author, "답글", comments[2])
        setCreatedAt(comments[0], hour = 11)
        setCreatedAt(comments[1], hour = 12)
        setCreatedAt(comments[2], hour = 10)
        setCreatedAt(decoy, hour = 13)
        setCreatedAt(reply, hour = 14)
        return ListScenario(target = target, newestFirst = listOf(comments[1], comments[0], comments[2]), reply = reply)
    }

    private fun saveDailyMessage(title: String): DailyMessageJpaEntity =
        dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = title, content = "내용", date = LocalDate.now()))

    private fun saveComment(
        dailyMessage: DailyMessageJpaEntity,
        author: MemberJpaEntity,
        content: String,
        parent: DailyMessageCommentJpaEntity? = null
    ): DailyMessageCommentJpaEntity = dailyMessageCommentJpaRepository.save(
        DailyMessageCommentJpaEntity(
            content = content,
            dailyMessage = dailyMessage,
            member = author,
            parentComment = parent
        )
    )

    private fun setCreatedAt(comment: DailyMessageCommentJpaEntity, hour: Int) {
        val createdAt = LocalDateTime.of(2026, 1, 1, hour, 0)
        assertThat(jdbcTemplate.update(UPDATE_CREATED_AT, createdAt, comment.id)).isEqualTo(1)
    }

    private fun requestPage(dailyMessage: DailyMessageJpaEntity, page: Int, hasNext: Boolean): ValidatableResponse =
        requestComments(dailyMessage.id!!, page = page, size = PAGE_SIZE)
            .statusCode(200)
            .body("data.totalElements", equalTo(TOP_LEVEL_COUNT))
            .body("data.totalPages", equalTo(TOTAL_PAGES))
            .body("data.currentPage", equalTo(page))
            .body("data.pageSize", equalTo(PAGE_SIZE))
            .body("data.hasNext", equalTo(hasNext))

    private fun requestComments(dailyMessageId: Long, page: Int, size: Int): ValidatableResponse =
        RestAssured.given()
            .queryParam("page", page)
            .queryParam("size", size)
            .`when`()
            .get("/api/v1/daily-messages/{dailyMessageId}/comments", dailyMessageId)
            .then()

    private data class ListScenario(
        val target: DailyMessageJpaEntity,
        val newestFirst: List<DailyMessageCommentJpaEntity>,
        val reply: DailyMessageCommentJpaEntity
    )

    private companion object {
        const val MISSING_DAILY_MESSAGE_ID = 999_999L
        const val PAGE_SIZE = 2
        const val TOP_LEVEL_COUNT = 3
        const val TOTAL_PAGES = 2
        const val UPDATE_CREATED_AT = "UPDATE daily_message_comment SET created_at = ? WHERE id = ?"
    }
}
