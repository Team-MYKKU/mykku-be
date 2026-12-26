package com.example.mykku.feed.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contract.header.HeaderSummary
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.application.dto.CreateFeedCommentCommand
import com.example.mykku.feed.application.port.input.CreateFeedCommentUseCase
import com.example.mykku.feed.application.usecase.CreateFeedCommentUseCaseImpl
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.notification.application.event.FeedCommentedEvent
import com.example.mykku.notification.domain.vo.NotificationType
import com.example.mykku.notification.support.CapturedNotificationLogs
import com.example.mykku.notification.support.CommunityApi
import com.example.mykku.notification.support.CommunityNotificationControllerTestSupport
import com.example.mykku.notification.support.CommunityNotificationLogs
import com.example.mykku.util.HibernateStatisticsDelta
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationEventPublisher
import org.springframework.transaction.support.TransactionTemplate
import java.nio.charset.StandardCharsets.UTF_8
import java.time.LocalDate

@DisplayName("피드 댓글 알림 통합 테스트 - 켠 상태에서 보이는 댓글·답글만 피드 작성자에게 FEED_COMMENT를 만들고 제외 규칙·응답 동일성을 지킨다")
class FeedCommentNotificationControllerTest : CommunityNotificationControllerTestSupport() {

    @Autowired
    private lateinit var createFeedCommentUseCase: CreateFeedCommentUseCase

    @Autowired
    private lateinit var memberRepository: MemberRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var eventPublisher: ApplicationEventPublisher

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Test
    fun `다른 회원이 댓글을 달면 작성자가 댓글을 붙인 FEED_COMMENT 알림 한 건을 받고 로그에 댓글·닉네임이 없다`() {
        val logs = CommunityNotificationLogs.during { commentOk(actor, feed, COMMENT) }

        assertThat(notificationRows()).containsExactly(commentRow(actor, feed, COMMENT))
        assertCommentView(CommunityApi.notifications(token(author)).single(), actor, COMMENT)
        assertThat(CommunityApi.unreadCount(token(author))).isEqualTo(1)
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
        assertThat(logs.messages).noneMatch { it.contains(COMMENT) || it.contains(ACTOR_NICKNAME) }
    }

    @Test
    fun `댓글·답글 작성 응답은 켠 상태에서도 끈 상태와 같은 상태·본문·헤더다 - 켬`() {
        assertCommentAndReplyResponsesUnchanged()
    }

    @Test
    fun `댓글·답글 작성 응답은 켠 상태에서도 끈 상태와 같은 상태·본문·헤더다 - 끔`() {
        communityNotificationProperties.enabled = false

        assertCommentAndReplyResponsesUnchanged()
    }

    @Test
    fun `다른 회원의 최상위 댓글에 답글을 달면 피드 작성자만 알림을 받고 부모 댓글 작성자는 받지 않는다`() {
        val parent = saveComment(feed, other)

        val logs = CommunityNotificationLogs.during { commentOk(actor, feed, REPLY, parent.id) }

        assertThat(notificationRows()).containsExactly(commentRow(actor, feed, REPLY))
        assertThat(CommunityApi.notifications(token(other))).isEmpty()
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `피드 작성자의 최상위 댓글에 다른 회원이 답글을 달면 작성자가 FEED_COMMENT 알림 한 건을 받는다`() {
        val parent = saveComment(feed, author)

        val logs = CommunityNotificationLogs.during { commentOk(actor, feed, REPLY, parent.id) }

        assertThat(notificationRows()).containsExactly(commentRow(actor, feed, REPLY))
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `답글 작성자가 자기 최상위 댓글에 답글을 달아도 피드 작성자가 알림 한 건을 받는다`() {
        val parent = saveComment(feed, actor)

        val logs = CommunityNotificationLogs.during { commentOk(actor, feed, REPLY, parent.id) }

        assertThat(notificationRows()).containsExactly(commentRow(actor, feed, REPLY))
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `커밋 뒤 리스너가 돌기 전에 댓글 단 회원이 탈퇴했으면 원문이 든 알림을 만들지 않는다`() {
        val logs = CommunityNotificationLogs.during {
            transactionTemplate.executeWithoutResult {
                eventPublisher.publishEvent(
                    FeedCommentedEvent(
                        feed.id!!, author.id, MISSING_MEMBER_PK, "떠난덕후", COMMENT,
                        contentVisibility = ContentVisibility.PUBLIC
                    )
                )
            }
        }

        assertNothingCreated(logs)
    }

    @Test
    fun `피드 작성자가 다른 회원의 댓글에 답글을 달면 아무도 알림을 받지 않는다`() {
        val parent = saveComment(feed, other)

        assertNothingCreated(CommunityNotificationLogs.during { commentOk(author, feed, REPLY, parent.id) })
    }

    @Test
    fun `답글을 부모로 준 답글은 목록에 보이지 않으므로 알림을 만들지 않는다`() {
        val reply = saveComment(feed, other, saveComment(feed, other))

        assertNothingCreated(CommunityNotificationLogs.during { commentOk(actor, feed, REPLY, reply.id) })
    }

    @Test
    fun `다른 피드의 댓글을 부모로 준 답글은 경로 피드와 부모 피드 작성자 모두에게 알림을 만들지 않고 WARN 한 줄을 남긴다`() {
        val parentFeed = saveFeed(other, "부모 피드")
        val parent = saveComment(parentFeed, other)

        val warnings = LogCapture(CreateFeedCommentUseCaseImpl::class.java).use { capture ->
            assertNothingCreated(CommunityNotificationLogs.during { commentOk(actor, feed, REPLY, parent.id) })
            capture.messages(Level.WARN)
        }

        assertThat(warnings).hasSize(1)
    }

    @Test
    fun `없는 댓글 id를 부모로 주면 최상위 댓글로 저장되어 작성자가 알림을 받는다`() {
        val logs = CommunityNotificationLogs.during { commentOk(actor, feed, COMMENT, MISSING_COMMENT_ID) }

        assertThat(notificationRows()).containsExactly(commentRow(actor, feed, COMMENT))
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `피드 작성자가 부모 댓글 작성자를 차단했으면 그 스레드의 답글은 알림을 만들지 않는다`() {
        val parent = saveComment(feed, other)
        block(blocker = author, blocked = other)

        assertNothingCreated(CommunityNotificationLogs.during { commentOk(actor, feed, REPLY, parent.id) })
    }

    @Test
    fun `부모 댓글 작성자가 피드 작성자를 차단했으면 그 스레드의 답글은 알림을 만들지 않는다`() {
        val parent = saveComment(feed, other)
        block(blocker = other, blocked = author)

        assertNothingCreated(CommunityNotificationLogs.during { commentOk(actor, feed, REPLY, parent.id) })
    }

    @Test
    fun `같은 회원이 댓글 두 개를 달면 알림은 둘이고 푸시는 쿨다운으로 한 번이다`() {
        val logs = CommunityNotificationLogs.during {
            commentOk(actor, feed, COMMENT)
            commentOk(actor, feed, REPLY)
        }

        assertThat(notificationRows()).containsExactly(commentRow(actor, feed, COMMENT), commentRow(actor, feed, REPLY))
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `1000자 댓글이면 문구와 합쳐 500자로 잘라 말줄임표로 끝낸 알림을 만든다`() {
        val longComment = "가".repeat(LONG_COMMENT_LENGTH)

        commentOk(actor, feed, longComment)

        val content = notificationRows().single().content
        assertThat(content).hasSize(MAX_CONTENT_LENGTH).startsWith(commentPrefix(actor)).endsWith("...")
    }

    @Test
    fun `빈 댓글도 알림을 만들고 문구가 댓글 자리 없이 끝난다`() {
        commentOk(actor, feed, "")

        assertThat(notificationRows().single().content).isEqualTo(commentPrefix(actor))
    }

    @Test
    fun `하루 덕담 댓글과 답글은 알림을 만들지 않는다`() {
        val dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "오늘의 덕담", content = "좋은 하루", date = LocalDate.of(2026, 1, 15))
        )

        val logs = CommunityNotificationLogs.during {
            val commentId = dailyMessageCommentOk(author, dailyMessage.id!!, null)
            dailyMessageCommentOk(actor, dailyMessage.id!!, commentId)
        }

        assertNothingCreated(logs)
    }

    @Test
    fun `댓글을 단 회원이 그 댓글을 지워도 이미 만든 알림은 그대로다`() {
        val commentId = commentOk(actor, feed, COMMENT)

        deleteOk("/api/v1/feeds/comments/{commentId}", commentId, actor)

        assertThat(notificationRows()).containsExactly(commentRow(actor, feed, COMMENT))
    }

    @Test
    fun `관리자가 댓글을 지워도 이미 만든 알림은 그대로다`() {
        val commentId = commentOk(actor, feed, COMMENT)

        val response = RestAssured.given().sessionId(getAdminSessionId())
            .`when`().delete("/admin/api/v1/feed-comments/{commentId}", commentId)
        assertThat(response.statusCode).isEqualTo(200)

        assertThat(notificationRows()).containsExactly(commentRow(actor, feed, COMMENT))
    }

    @Test
    fun `작성자가 피드를 지워도 알림은 그대로이고 그 피드 상세는 404 FD001이다`() {
        commentOk(actor, feed, COMMENT)

        deleteOk("/api/v1/feeds/{feedId}", feed.id!!, author)

        assertThat(notificationRows()).containsExactly(commentRow(actor, feed, COMMENT))
        val detail = RestAssured.given().`when`().get("/api/v1/feeds/{feedId}", feed.id)
        assertThat(detail.statusCode).isEqualTo(404)
        assertThat(detail.path<String>("code")).isEqualTo(FeedErrorCode.FEED_NOT_FOUND.code)
    }

    @Test
    fun `댓글 작성을 부른 바깥 트랜잭션이 롤백되면 댓글과 알림이 없다`() {
        val member = memberRepository.findById(MemberPk.of(actor.id))!!

        val logs = CommunityNotificationLogs.during {
            transactionTemplate.executeWithoutResult { status ->
                createFeedCommentUseCase.execute(CreateFeedCommentCommand(feed.id!!, COMMENT, null), member)
                status.setRollbackOnly()
            }
        }

        assertThat(feedCommentCount()).isZero()
        assertNothingCreated(logs)
    }

    @Test
    fun `작성자가 댓글 단 회원을 차단했으면 알림이 없다`() {
        block(blocker = author, blocked = actor)

        assertNothingCreated(CommunityNotificationLogs.during { commentOk(actor, feed, COMMENT) })
    }

    @Test
    fun `댓글 단 회원이 작성자를 차단했으면 알림이 없다`() {
        block(blocker = actor, blocked = author)

        assertNothingCreated(CommunityNotificationLogs.during { commentOk(actor, feed, COMMENT) })
    }

    @Test
    fun `작성자가 FEED_COMMENT 알림을 끄면 댓글 알림은 없고 같은 회원의 좋아요 알림은 만든다`() {
        turnOff(author, NotificationType.FEED_COMMENT)

        val logs = CommunityNotificationLogs.during {
            commentOk(actor, feed, COMMENT)
            assertThat(CommunityApi.likeFeed(token(actor), feed.id!!).statusCode).isEqualTo(200)
        }

        assertThat(notificationRows().map { it.type }).containsExactly(NotificationType.FEED_LIKE.name)
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `작성자가 탈퇴해 작성자가 없는 피드에 댓글을 달면 알림이 없다`() {
        withdraw(author)

        assertNothingCreated(CommunityNotificationLogs.during { commentOk(actor, feed, COMMENT) })
    }

    @Test
    fun `켠 상태 댓글·답글 작성의 SQL 수 - 끈 상태 수에 리스너의 차단·설정·보낸 회원·쿨다운·지금 게시판 공개 상태 확인과 저장만 더해진다`() {
        val parent = saveComment(feed, other)

        val commentStatements = countStatements { commentOk(actor, feed, COMMENT) }
        val replyStatements = countStatements { commentOk(actor, feed, REPLY, parent.id) }

        assertThat(commentStatements).isEqualTo(OFF_COMMENT_STATEMENTS + LISTENER_STATEMENTS)
        assertThat(replyStatements).isEqualTo(OFF_REPLY_STATEMENTS + LISTENER_STATEMENTS)
        assertThat(notificationCount()).isEqualTo(2)
    }

    @Test
    fun `끈 상태에서는 다른 회원이 댓글을 달아도 알림과 푸시가 없다`() {
        communityNotificationProperties.enabled = false

        assertNothingCreated(CommunityNotificationLogs.during { commentOk(actor, feed, COMMENT) })
    }

    private fun commentOk(
        writer: MemberJpaEntity,
        target: FeedJpaEntity,
        content: String,
        parentId: Long? = null
    ): Long {
        val response = CommunityApi.comment(token(writer), target.id!!, content, parentId)
        assertThat(response.statusCode).isEqualTo(200)
        return response.path<Int>("data.id").toLong()
    }

    private fun dailyMessageCommentOk(writer: MemberJpaEntity, dailyMessageId: Long, parentId: Long?): Long {
        val response = RestAssured.given().header("Authorization", token(writer))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to "덕담 댓글", "parentCommentId" to parentId))
            .`when`().post("/api/v1/daily-messages/{dailyMessageId}/comments", dailyMessageId)
        assertThat(response.statusCode).isEqualTo(200)
        return response.path<Int>("data.id").toLong()
    }

    private fun deleteOk(path: String, id: Long, requester: MemberJpaEntity) {
        val response = RestAssured.given().header("Authorization", token(requester)).`when`().delete(path, id)
        assertThat(response.statusCode).isEqualTo(200)
    }

    private fun assertCommentAndReplyResponsesUnchanged() {
        val comment = CommunityApi.comment(token(actor), feed.id!!, COMMENT)
        assertCommentResponse(comment, expectedCommentBody(1, COMMENT))
        val reply = CommunityApi.comment(token(actor), feed.id!!, REPLY, 1L)
        assertCommentResponse(reply, expectedCommentBody(2, REPLY))
    }

    private fun assertCommentResponse(response: Response, expectedBody: String) {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(maskedBody(response)).isEqualTo(expectedBody)
        assertThat(HeaderSummary.of(response, null)).isEqualTo(JSON_HEADERS)
    }

    private fun assertNothingCreated(logs: CapturedNotificationLogs) {
        assertThat(notificationCount()).isZero()
        assertThat(logs.pushedReceiverIds).isEmpty()
        assertThat(logs.errors).isEmpty()
    }

    private fun assertCommentView(view: Map<String, Any?>, sender: MemberJpaEntity, comment: String) {
        assertThat(view)
            .containsEntry("type", NotificationType.FEED_COMMENT.name)
            .containsEntry("senderNickname", sender.nickname)
            .containsEntry("content", commentPrefix(sender) + comment)
            .containsEntry("isRead", false)
            .containsEntry("relatedResourceId", feed.id!!.toInt())
            .containsEntry("relatedResourceType", RELATED_RESOURCE_TYPE)
    }

    private fun commentRow(sender: MemberJpaEntity, target: FeedJpaEntity, comment: String) = NotificationRow(
        type = NotificationType.FEED_COMMENT.name,
        senderId = sender.id,
        receiverId = target.member!!.id,
        content = commentPrefix(sender) + comment,
        relatedResourceId = target.id,
        relatedResourceType = RELATED_RESOURCE_TYPE,
        isRead = false
    )

    private fun commentPrefix(sender: MemberJpaEntity): String = "${sender.nickname}님이 회원님의 피드에 댓글을 남겼습니다: "

    private fun maskedBody(response: Response): String =
        TIMESTAMP.replace(String(response.asByteArray(), UTF_8)) { "\"${it.groupValues[1]}\":\"$MASKED_TIME\"" }

    private fun expectedCommentBody(id: Int, content: String): String =
        """{"message":"댓글이 성공적으로 등록되었습니다.","data":{"id":$id,"content":"$content",""" +
            """"author":{"memberId":"cnactor","nickname":"$ACTOR_NICKNAME","profileImage":"","role":null},""" +
            """"likeCount":0,"isLiked":false,"replies":[],"replyCount":0,""" +
            """"createdAt":"$MASKED_TIME","updatedAt":"$MASKED_TIME"}}"""

    private fun countStatements(action: () -> Unit): Long =
        HibernateStatisticsDelta(entityManagerFactory).statements(action)

    private fun feedCommentCount(): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM feed_comment", Int::class.java)!!

    private companion object {
        const val COMMENT = "멋져요"
        const val REPLY = "답글이에요"
        const val MISSING_COMMENT_ID = 999_999L
        const val MISSING_MEMBER_PK = 999_999_999L
        const val LONG_COMMENT_LENGTH = 1000
        const val MAX_CONTENT_LENGTH = 500
        const val RELATED_RESOURCE_TYPE = "FEED"
        const val MASKED_TIME = "<TIME>"
        const val BOARD_VISIBILITY_LOOKUP = 1L
        const val ACTIVITY_OUTBOX = 2L
        const val OFF_COMMENT_STATEMENTS = 13L + BOARD_VISIBILITY_LOOKUP + ACTIVITY_OUTBOX
        const val OFF_REPLY_STATEMENTS = 13L + BOARD_VISIBILITY_LOOKUP + ACTIVITY_OUTBOX
        const val LISTENER_BOARD_VISIBILITY_RECHECK = 1L
        const val LISTENER_STATEMENTS = 7L + LISTENER_BOARD_VISIBILITY_RECHECK
        val TIMESTAMP = Regex(
            "\"(createdAt|updatedAt)\":\"\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,9})?\""
        )
    }
}
