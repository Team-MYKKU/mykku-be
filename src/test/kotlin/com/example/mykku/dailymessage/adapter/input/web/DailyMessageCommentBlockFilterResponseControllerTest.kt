package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeDailyMessageCommentJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeDailyMessageCommentJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("차단 관계가 있는 작성자의 덕담 댓글 작성·수정 응답 본문 현재 동작 실서버 테스트 (ARCH-03 사전)")
class DailyMessageCommentBlockFilterResponseControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var likeDailyMessageCommentJpaRepository: LikeDailyMessageCommentJpaRepository

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var viewer: MemberJpaEntity
    private lateinit var dailyMessage: DailyMessageJpaEntity
    private lateinit var myComment: DailyMessageCommentJpaEntity

    @BeforeEach
    fun setUp() {
        viewer = saveMember("viewer", "조회자")
        val iBlocked = saveMember("iblocked", "내가차단")
        val blocksMe = saveMember("blocksme", "나를차단")
        val normal = saveMember("normal", "일반회원")
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = viewer, blocked = iBlocked))
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocksMe, blocked = viewer))
        dailyMessage = dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = "덕담", content = "본문", date = DAY))
        myComment = saveComment(viewer, "내 덕담 댓글", null, 0)
        listOf(iBlocked, blocksMe, normal).forEachIndexed { index, author ->
            val reply = saveComment(author, "내 댓글의 답글 $index", myComment, index + 1L)
            likeDailyMessageCommentJpaRepository.save(
                LikeDailyMessageCommentJpaEntity(member = normal, dailyMessageComment = reply)
            )
        }
    }

    @Test
    @DisplayName("현재 동작 - 덕담 댓글 수정 응답의 replies와 replyCount는 양방향 차단 회원의 답글을 뺀다")
    fun `updateComment - 현재 동작 - 차단 관계가 있는 작성자의 덕담 댓글 수정 응답 본문 바이트`() {
        val response = request()
            .contentType(ContentType.JSON)
            .body(UpdateDailyMessageCommentRequest(content = "수정한 덕담 댓글"))
            .put("/api/v1/daily-messages/comments/{commentId}", myComment.id)

        assertBody(
            response,
            """{"message":"댓글이 성공적으로 수정되었습니다.","data":{"id":1,"content":"수정한 덕담 댓글",""" +
                """"author":$VIEWER,"likeCount":0,"isLiked":false,"replies":[{"id":4,"content":"내 댓글의 답글 2",""" +
                """"author":$NORMAL,"likeCount":1,"isLiked":false,"createdAt":"<time>","updatedAt":"<time>"}],""" +
                """"replyCount":1,"createdAt":"<time>","updatedAt":"<time>"}}"""
        )
    }

    @Test
    @DisplayName("현재 동작 - 차단 관계가 있는 회원의 덕담 댓글 작성 응답은 replies가 비어 있다")
    fun `createComment - 현재 동작 - 차단 관계가 있는 작성자의 덕담 댓글 작성 응답 본문 바이트`() {
        val response = request()
            .contentType(ContentType.JSON)
            .body(CreateDailyMessageCommentRequest(content = "새 덕담 댓글"))
            .post("/api/v1/daily-messages/{dailyMessageId}/comments", dailyMessage.id)

        assertBody(
            response,
            """{"message":"댓글이 성공적으로 등록되었습니다.","data":{"id":5,"content":"새 덕담 댓글",""" +
                """"author":$VIEWER,"likeCount":0,"isLiked":false,"replies":[],"replyCount":0,""" +
                """"createdAt":"<time>","updatedAt":"<time>"}}"""
        )
    }

    private fun saveComment(
        author: MemberJpaEntity,
        content: String,
        parent: DailyMessageCommentJpaEntity?,
        hours: Long
    ): DailyMessageCommentJpaEntity {
        val comment = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(
                content = content,
                dailyMessage = dailyMessage,
                parentComment = parent,
                member = author
            )
        )
        val at = BASE.plusHours(hours)
        jdbcTemplate.update(UPDATE_COMMENT_TIMES, at, at, comment.id)
        return comment
    }

    private fun saveMember(memberId: String, nickname: String): MemberJpaEntity =
        createAndSaveMember(
            memberId = memberId,
            nickname = nickname,
            email = "$memberId@example.com",
            socialId = "$memberId-social",
            profileImage = "https://cdn.example.com/$memberId.png"
        )

    private fun request(): RequestSpecification = RestAssured.given().headers(createAuthHeaders(viewer.id))

    private fun assertBody(response: Response, expected: String) {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8).replace(TIME, "\"$1\":\"<time>\"")).isEqualTo(expected)
    }

    private companion object {
        val DAY: LocalDate = LocalDate.of(2026, 11, 1)
        val BASE: LocalDateTime = LocalDateTime.of(2026, 11, 1, 9, 0)
        val TIME = Regex("\"(createdAt|updatedAt)\":\"[^\"]*\"")
        const val VIEWER = """{"memberId":"viewer","nickname":"조회자",""" +
            """"profileImage":"https://cdn.example.com/viewer.png","role":null}"""
        const val NORMAL = """{"memberId":"normal","nickname":"일반회원",""" +
            """"profileImage":"https://cdn.example.com/normal.png","role":null}"""
        const val UPDATE_COMMENT_TIMES = "UPDATE daily_message_comment SET created_at = ?, updated_at = ? WHERE id = ?"
    }
}
