package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeDailyMessageCommentJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeDailyMessageCommentJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("하루 덕담 댓글 좋아요 집계 통합 테스트")
class DailyMessageCommentLikeCountControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var likeDailyMessageCommentJpaRepository: LikeDailyMessageCommentJpaRepository

    @Test
    @DisplayName("댓글 목록 조회 - likeCount는 댓글·답글별 좋아요 행 수(2·1·0)이고 isLiked는 조회자 본인이 좋아요한 댓글만 true다")
    fun `getComments - likeCount는 댓글별 좋아요 행 수이고 isLiked는 조회자 본인 좋아요만 반영한다`() {
        val scenario = saveLikeScenario()

        requestComments(scenario.target.id!!, createAuthHeaders(scenario.viewer.id))
            .statusCode(200)
            .body("data.comments.id", containsInAnyOrder(*idsOf(scenario.popular, scenario.plain)))
            .hasLikes(commentPath(scenario.popular), count = 2, liked = true)
            .hasLikes(replyPath(scenario.popular, scenario.reply), count = 1, liked = false)
            .hasLikes(commentPath(scenario.plain), count = 0, liked = false)
    }

    @Test
    @DisplayName("댓글 목록 조회 - 비로그인 조회도 likeCount는 같고(2·1·0) 댓글·답글의 isLiked는 모두 false다")
    fun `getComments - 비로그인 조회도 likeCount는 같고 isLiked는 모두 false다`() {
        val scenario = saveLikeScenario()

        requestComments(scenario.target.id!!, emptyMap())
            .statusCode(200)
            .body("data.comments.id", containsInAnyOrder(*idsOf(scenario.popular, scenario.plain)))
            .hasLikes(commentPath(scenario.popular), count = 2, liked = false)
            .hasLikes(replyPath(scenario.popular, scenario.reply), count = 1, liked = false)
            .hasLikes(commentPath(scenario.plain), count = 0, liked = false)
    }

    @Test
    @DisplayName("댓글 수정 - 응답의 likeCount·isLiked도 좋아요 행 수(2)와 작성자 본인 좋아요(true)이고 답글은 1·false다")
    fun `updateComment - 수정 응답의 likeCount와 isLiked도 좋아요 행으로 집계한다`() {
        val scenario = saveLikeScenario()

        requestUpdate(scenario.popular.id!!, scenario.viewer)
            .statusCode(200)
            .body("data.id", equalTo(scenario.popular.id!!.toInt()))
            .body("data.content", equalTo(UPDATED_CONTENT))
            .body("data.likeCount", equalTo(2))
            .body("data.isLiked", equalTo(true))
            .body("data.replies.id", contains(scenario.reply.id!!.toInt()))
            .body("data.replies[0].likeCount", equalTo(1))
            .body("data.replies[0].isLiked", equalTo(false))
    }

    private fun saveLikeScenario(): LikeScenario {
        val viewer = saveMember("dmlikeviewer")
        val liker = saveMember("dmlikeliker")
        val replier = saveMember("dmlikereplier")
        saveDecoyLikes(replier, listOf(viewer, liker, replier))
        val target = saveDailyMessage("좋아요 덕담")
        val popular = saveComment(target, viewer, "좋아요 둘인 댓글")
        val reply = saveComment(target, replier, "좋아요 하나인 답글", popular)
        val plain = saveComment(target, viewer, "좋아요 없는 댓글")
        like(popular, viewer, liker)
        like(reply, liker)
        return LikeScenario(target = target, viewer = viewer, popular = popular, reply = reply, plain = plain)
    }

    private fun saveDecoyLikes(author: MemberJpaEntity, likers: List<MemberJpaEntity>) {
        val decoy = saveDailyMessage("미끼 덕담")
        repeat(DECOY_COMMENT_COUNT) { index ->
            like(saveComment(decoy, author, "미끼 댓글 $index"), *likers.toTypedArray())
        }
    }

    private fun saveMember(name: String): MemberJpaEntity =
        createAndSaveMember(memberId = name, email = "$name@example.com", socialId = name)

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

    private fun like(comment: DailyMessageCommentJpaEntity, vararg members: MemberJpaEntity) {
        members.forEach { member ->
            likeDailyMessageCommentJpaRepository.save(
                LikeDailyMessageCommentJpaEntity(member = member, dailyMessageComment = comment)
            )
        }
    }

    private fun requestComments(dailyMessageId: Long, headers: Map<String, String>): ValidatableResponse =
        RestAssured.given()
            .headers(headers)
            .`when`()
            .get("/api/v1/daily-messages/{dailyMessageId}/comments", dailyMessageId)
            .then()

    private fun requestUpdate(commentId: Long, member: MemberJpaEntity): ValidatableResponse = RestAssured.given()
        .headers(createAuthHeaders(member.id))
        .contentType(ContentType.JSON)
        .body(UpdateDailyMessageCommentRequest(content = UPDATED_CONTENT))
        .`when`()
        .put("/api/v1/daily-messages/comments/{commentId}", commentId)
        .then()

    private fun ValidatableResponse.hasLikes(path: String, count: Int, liked: Boolean): ValidatableResponse =
        body("$path.likeCount", equalTo(count)).body("$path.isLiked", equalTo(liked))

    private fun commentPath(comment: DailyMessageCommentJpaEntity): String =
        "data.comments.find { it.id == ${comment.id} }"

    private fun replyPath(parent: DailyMessageCommentJpaEntity, reply: DailyMessageCommentJpaEntity): String =
        "${commentPath(parent)}.replies.find { it.id == ${reply.id} }"

    private fun idsOf(vararg comments: DailyMessageCommentJpaEntity): Array<Int> =
        comments.map { it.id!!.toInt() }.toTypedArray()

    private data class LikeScenario(
        val target: DailyMessageJpaEntity,
        val viewer: MemberJpaEntity,
        val popular: DailyMessageCommentJpaEntity,
        val reply: DailyMessageCommentJpaEntity,
        val plain: DailyMessageCommentJpaEntity
    )

    private companion object {
        const val DECOY_COMMENT_COUNT = 2
        const val UPDATED_CONTENT = "수정한 댓글"
    }
}
