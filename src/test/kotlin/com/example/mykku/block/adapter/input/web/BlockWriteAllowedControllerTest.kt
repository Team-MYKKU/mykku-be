package com.example.mykku.block.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.dailymessage.adapter.input.web.CreateDailyMessageCommentRequest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.feed.adapter.input.web.dto.CreateFeedCommentRequest
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.time.LocalDate

@DisplayName("차단 관계의 쓰기 허용과 쓴 글이 보이는 범위 현재 동작 통합 테스트 (BUG-39)")
class BlockWriteAllowedControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var blocker: MemberJpaEntity
    private lateinit var blocked: MemberJpaEntity
    private lateinit var bystander: MemberJpaEntity
    private lateinit var board: BoardJpaEntity
    private lateinit var feed: FeedJpaEntity
    private lateinit var blockerComment: FeedCommentJpaEntity
    private lateinit var dailyMessage: DailyMessageJpaEntity
    private lateinit var blockerDailyComment: DailyMessageCommentJpaEntity

    @BeforeEach
    fun setUp() {
        blocker = saveMember("blocker")
        blocked = saveMember("blocked")
        bystander = saveMember("bystander")
        board = createAndSaveBoard()
        feed = feedJpaRepository.save(FeedJpaEntity(title = "피드", content = "본문", board = board, member = blocker))
        blockerComment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "댓글", feed = feed, member = blocker)
        )
        dailyMessage = dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = "덕담", content = "본문", date = DAY))
        blockerDailyComment = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "덕담 댓글", dailyMessage = dailyMessage, member = blocker)
        )
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocker, blocked = blocked))
    }

    @Test
    @DisplayName(
        "현재 동작 - 차단당한 회원이 차단한 회원의 피드에 댓글·답글, 피드·피드 댓글·덕담 댓글 좋아요, " +
            "덕담 댓글 답글을 남기는 요청은 모두 200이고 그대로 저장된다"
    )
    fun `현재 동작 - 차단 관계여도 상대 글에 쓰는 요청 6종은 모두 200이고 저장된다`() {
        val writes = writeAllAsBlocked()

        assertThat(feedCommentRowsOf(blocked))
            .containsExactly(listOf(writes.comment, null), listOf(writes.reply, blockerComment.id))
        assertThat(dailyReplyParentsOf(blocked)).containsExactly(blockerDailyComment.id)
        assertThat(likeRowsOf(blocked)).containsExactly(1, 1, 1)
    }

    @Test
    @DisplayName("현재 동작 - 차단한 회원의 피드·덕담 댓글 목록에는 차단당한 회원이 쓴 댓글과 답글이 빠진다")
    fun `현재 동작 - 차단한 회원에게는 상대가 쓴 댓글과 답글이 보이지 않는다`() {
        writeAllAsBlocked()

        feedComments(blocker)
            .body("data.comments.id", contains(blockerComment.id!!.toInt()))
            .body("data.comments[0].replies", empty<Any>())
        dailyComments(blocker)
            .body("data.comments.id", contains(blockerDailyComment.id!!.toInt()))
            .body("data.comments[0].replies", empty<Any>())
    }

    @Test
    @DisplayName(
        "현재 동작 - 차단당한 회원의 목록에는 자기 최상위 댓글은 보이고, " +
            "차단한 회원의 댓글에 단 자기 답글은 부모 댓글과 함께 보이지 않는다"
    )
    fun `현재 동작 - 차단당한 회원에게는 상대 댓글에 단 자기 답글이 부모와 함께 숨겨진다`() {
        val writes = writeAllAsBlocked()

        feedComments(blocked)
            .body("data.comments.id", contains(writes.comment.toInt()))
            .body("data.comments[0].replies", empty<Any>())
        dailyComments(blocked)
            .body("data.comments", empty<Any>())
    }

    @Test
    @DisplayName("현재 동작 - 제3자의 피드·덕담 댓글 목록에는 차단당한 회원이 쓴 댓글과 답글이 모두 보인다")
    fun `현재 동작 - 제3자에게는 차단당한 회원이 쓴 댓글과 답글이 보인다`() {
        val writes = writeAllAsBlocked()

        feedComments(bystander)
            .body("data.comments.id", containsInAnyOrder(writes.comment.toInt(), blockerComment.id!!.toInt()))
            .body("data.comments.find { it.id == ${blockerComment.id} }.replies.id", contains(writes.reply.toInt()))
        dailyComments(bystander)
            .body("data.comments.id", contains(blockerDailyComment.id!!.toInt()))
            .body("data.comments[0].replies.id", contains(writes.dailyReply.toInt()))
    }

    @Test
    @DisplayName("현재 동작 - 차단당한 회원이 누른 피드·덕담 댓글 좋아요는 차단한 회원이 보는 likeCount에도 들어간다")
    fun `현재 동작 - 차단당한 회원의 좋아요는 차단한 회원이 보는 likeCount에 포함된다`() {
        writeAllAsBlocked()

        get(blocker, "/api/v1/feeds/{feedId}", feed.id!!).body("data.likeCount", equalTo(1))
        get(blocker, "/api/v1/boards/{boardId}/feeds", board.id!!).body("data.feeds[0].likeCount", equalTo(1))
        dailyComments(blocker).body("data.comments[0].likeCount", equalTo(1))
    }

    @Test
    @DisplayName("현재 동작 - 피드 상세 commentCount는 차단한 회원에게는 차단당한 회원의 댓글·답글을 빼고 제3자에게는 모두 센다")
    fun `현재 동작 - 차단당한 회원의 댓글과 답글은 차단한 회원이 보는 commentCount에서만 빠진다`() {
        writeAllAsBlocked()

        get(blocker, "/api/v1/feeds/{feedId}", feed.id!!).body("data.commentCount", equalTo(1))
        get(bystander, "/api/v1/feeds/{feedId}", feed.id!!).body("data.commentCount", equalTo(3))
    }

    private fun writeAllAsBlocked(): BlockedWrites {
        val comment = postJson(FEED_COMMENTS, feed.id!!, CreateFeedCommentRequest("차단당한 회원의 댓글"))
        val reply = postJson(FEED_COMMENTS, feed.id!!, CreateFeedCommentRequest("차단당한 회원의 답글", blockerComment.id))
        val dailyReplyRequest = CreateDailyMessageCommentRequest("차단당한 회원의 덕담 답글", blockerDailyComment.id)
        val dailyReply = postJson(DAILY_COMMENTS, dailyMessage.id!!, dailyReplyRequest)
        like("/api/v1/likes/feeds/{feedId}", feed.id!!)
        like("/api/v1/likes/feed-comments/{feedCommentId}", blockerComment.id!!)
        like("/api/v1/likes/daily-message-comments/{dailyMessageCommentId}", blockerDailyComment.id!!)
        return BlockedWrites(comment, reply, dailyReply)
    }

    private fun postJson(path: String, id: Long, body: Any): Long =
        RestAssured.given()
            .headers(createAuthHeaders(blocked.id))
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .post(path, id)
            .then()
            .statusCode(200)
            .extract().path<Int>("data.id").toLong()

    private fun like(path: String, id: Long) {
        RestAssured.given()
            .headers(createAuthHeaders(blocked.id))
            .`when`()
            .post(path, id)
            .then()
            .statusCode(200)
    }

    private fun feedComments(viewer: MemberJpaEntity): ValidatableResponse =
        get(viewer, "/api/v1/feeds/{feedId}/comments", feed.id!!)

    private fun dailyComments(viewer: MemberJpaEntity): ValidatableResponse =
        get(viewer, DAILY_COMMENTS, dailyMessage.id!!)

    private fun get(viewer: MemberJpaEntity, path: String, id: Long): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .get(path, id)
            .then()
            .statusCode(200)

    private fun feedCommentRowsOf(member: MemberJpaEntity): List<List<Long?>> =
        jdbcTemplate.query(SELECT_FEED_COMMENTS, COMMENT_ROW, member.id)

    private fun dailyReplyParentsOf(member: MemberJpaEntity): List<Long?> =
        jdbcTemplate.queryForList(SELECT_DAILY_REPLY_PARENTS, Long::class.java, member.id)

    private fun likeRowsOf(member: MemberJpaEntity): List<Int?> =
        LIKE_TABLES.map { jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $it WHERE member_id = ?", INT, member.id) }

    private fun saveMember(name: String): MemberJpaEntity =
        createAndSaveMember(memberId = name, nickname = name, email = "$name@example.com", socialId = "social-$name")

    private data class BlockedWrites(val comment: Long, val reply: Long, val dailyReply: Long)

    private companion object {
        const val FEED_COMMENTS = "/api/v1/feeds/{feedId}/comments"
        const val DAILY_COMMENTS = "/api/v1/daily-messages/{dailyMessageId}/comments"
        const val SELECT_FEED_COMMENTS =
            "SELECT id, parent_comment_id FROM feed_comment WHERE member_id = ? ORDER BY id"
        const val SELECT_DAILY_REPLY_PARENTS =
            "SELECT parent_comment_id FROM daily_message_comment WHERE member_id = ? ORDER BY id"
        val LIKE_TABLES = listOf("like_feed", "like_feed_comment", "like_daily_message_comment")
        val INT = Int::class.java
        val COMMENT_ROW = RowMapper<List<Long?>> { rs, _ -> listOf(rs.getLong(1), rs.getObject(2) as Long?) }
        val DAY: LocalDate = LocalDate.of(2026, 11, 1)
    }
}
