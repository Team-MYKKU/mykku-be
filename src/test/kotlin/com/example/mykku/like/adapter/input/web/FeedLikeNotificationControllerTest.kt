package com.example.mykku.like.adapter.input.web

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contract.header.HeaderSummary
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.like.application.dto.LikeFeedCommand
import com.example.mykku.like.application.port.input.LikeFeedUseCase
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.application.event.FeedLikedEvent
import com.example.mykku.notification.application.event.NotificationEventListener
import com.example.mykku.notification.domain.vo.NotificationType
import com.example.mykku.notification.support.CapturedNotificationLogs
import com.example.mykku.notification.support.CommunityApi
import com.example.mykku.notification.support.CommunityNotificationControllerTestSupport
import com.example.mykku.notification.support.CommunityNotificationLogs
import com.example.mykku.util.HibernateStatisticsDelta
import io.restassured.RestAssured
import io.restassured.response.Response
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationEventPublisher
import org.springframework.core.NestedRuntimeException
import org.springframework.core.env.Environment
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import java.nio.charset.StandardCharsets.UTF_8
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@DisplayName("피드 좋아요 알림 통합 테스트 - 켠 상태에서 피드 작성자에게 FEED_LIKE를 만들고 제외 규칙·응답 동일성·트랜잭션 경계를 지킨다")
class FeedLikeNotificationControllerTest : CommunityNotificationControllerTestSupport() {

    @Autowired
    private lateinit var likeFeedUseCase: LikeFeedUseCase

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var notificationEventListener: NotificationEventListener

    @Autowired
    private lateinit var eventPublisher: ApplicationEventPublisher

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var environment: Environment

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Test
    fun `다른 회원이 피드에 좋아요를 누르면 작성자가 FEED_LIKE 알림 한 건을 받고 푸시를 한 번 맡기며 로그에 닉네임이 없다`() {
        val logs = CommunityNotificationLogs.during { likeOk(actor, feed) }

        assertThat(notificationRows()).containsExactly(likeRow(actor, feed))
        assertLikeView(CommunityApi.notifications(token(author)).single(), actor, feed)
        assertLikeView(CommunityApi.unreadNotifications(token(author)).single(), actor, feed)
        assertThat(CommunityApi.unreadCount(token(author))).isEqualTo(1)
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
        assertThat(logs.messages).noneMatch { it.contains(ACTOR_NICKNAME) }
    }

    @Test
    fun `켠 상태 좋아요의 SQL 수 - 끈 상태 수에 리스너의 차단·설정·보낸 회원·중복·쿨다운·지금 게시판 공개 상태 확인과 저장만 더해진다`() {
        val statements = HibernateStatisticsDelta(entityManagerFactory).statements { likeOk(actor, feed) }

        assertThat(statements).isEqualTo(OFF_LIKE_STATEMENTS + LISTENER_STATEMENTS + osivOffExtra())
        assertThat(notificationCount()).isEqualTo(1)
    }

    @Test
    fun `좋아요 응답은 켠 상태에서도 끈 상태와 같은 상태·본문·헤더다 - 켬`() {
        assertLikeResponseUnchanged(CommunityApi.likeFeed(token(actor), feed.id!!))
    }

    @Test
    fun `좋아요 응답은 켠 상태에서도 끈 상태와 같은 상태·본문·헤더다 - 끔`() {
        communityNotificationProperties.enabled = false

        assertLikeResponseUnchanged(CommunityApi.likeFeed(token(actor), feed.id!!))
    }

    @Test
    fun `끈 상태에서는 다른 회원이 좋아요를 눌러도 알림과 푸시가 없다`() {
        communityNotificationProperties.enabled = false

        assertNothingCreated(CommunityNotificationLogs.during { likeOk(actor, feed) })
    }

    @Test
    fun `작성자가 자기 피드에 좋아요를 누르면 알림이 없다`() {
        assertNothingCreated(CommunityNotificationLogs.during { likeOk(author, feed) })
    }

    @Test
    fun `작성자가 좋아요한 회원을 차단했으면 알림이 없다`() {
        block(blocker = author, blocked = actor)

        assertNothingCreated(CommunityNotificationLogs.during { likeOk(actor, feed) })
    }

    @Test
    fun `좋아요한 회원이 작성자를 차단했으면 알림이 없다`() {
        block(blocker = actor, blocked = author)

        assertNothingCreated(CommunityNotificationLogs.during { likeOk(actor, feed) })
    }

    @Test
    fun `작성자가 FEED_LIKE 알림을 끄면 좋아요 알림은 없고 같은 회원의 댓글 알림은 만든다`() {
        turnOff(author, NotificationType.FEED_LIKE)

        val logs = CommunityNotificationLogs.during {
            likeOk(actor, feed)
            assertThat(CommunityApi.comment(token(actor), feed.id!!, "좋아요는 꺼졌어요").statusCode).isEqualTo(200)
        }

        assertThat(notificationRows().map { it.type }).containsExactly(NotificationType.FEED_COMMENT.name)
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `작성자가 탈퇴해 작성자가 없는 피드에 좋아요를 누르면 알림이 없다`() {
        withdraw(author)

        assertNothingCreated(CommunityNotificationLogs.during { likeOk(actor, feed) })
    }

    @Test
    fun `프로필을 완료하지 않은 회원의 좋아요는 200이지만 알림이 없다 - 닉네임 없음과 아이디 없음`() {
        val noNickname = createAndSaveEmailMember("nonick@example.com", "password1!", memberId = "nonick")
        val noMemberId = saveMember("nomemberid", "아이디없음", memberId = null)

        val logs = CommunityNotificationLogs.during {
            likeOk(noNickname, feed)
            likeOk(noMemberId, feed)
        }

        assertNothingCreated(logs)
    }

    @Test
    fun `좋아요를 부른 바깥 트랜잭션이 롤백되면 좋아요 행과 알림이 없다`() {
        val logs = CommunityNotificationLogs.during {
            transactionTemplate.executeWithoutResult { status ->
                likeFeedUseCase.likeFeed(actorLike())
                status.setRollbackOnly()
            }
        }

        assertThat(likeFeedCount()).isZero()
        assertNothingCreated(logs)
    }

    @Test
    fun `좋아요를 부른 바깥 트랜잭션이 커밋 단계 flush에서 실패하면 좋아요 행과 알림이 없다`() {
        val logs = CommunityNotificationLogs.during {
            assertThrows<NestedRuntimeException> {
                transactionTemplate.executeWithoutResult {
                    likeFeedUseCase.likeFeed(actorLike())
                    memberJpaRepository.findById(actor.id).get().nickname = TOO_LONG_NICKNAME
                }
            }
        }

        assertThat(likeFeedCount()).isZero()
        assertNothingCreated(logs)
    }

    @Test
    fun `운영처럼 트랜잭션·EntityManager가 묶이지 않은 스레드에서 리스너를 불러도 알림 한 건을 만들고 같은 이벤트를 다시 불러도 한 건이다`() {
        val logs = CommunityNotificationLogs.during {
            assertThat(handleInPlainThread(likedEvent(actor, feed))).isTrue()
            assertThat(handleInPlainThread(likedEvent(actor, feed))).isTrue()
        }

        assertThat(notificationRows()).containsExactly(likeRow(actor, feed))
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `좋아요를 취소하고 다시 누르면 남아 있는 알림이 있어 새 알림과 푸시가 없다`() {
        val logs = CommunityNotificationLogs.during {
            likeOk(actor, feed)
            assertThat(CommunityApi.unlikeFeed(token(actor), feed.id!!).statusCode).isEqualTo(200)
            likeOk(actor, feed)
        }

        assertThat(notificationRows()).containsExactly(likeRow(actor, feed))
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `작성자가 그 알림을 지운 뒤 다시 누른 좋아요는 새 알림을 만들고 푸시한다`() {
        likeOk(actor, feed)
        val firstId = notificationIds().single()
        deleteNotification(author, firstId)
        assertThat(CommunityApi.unlikeFeed(token(actor), feed.id!!).statusCode).isEqualTo(200)

        val logs = CommunityNotificationLogs.during { likeOk(actor, feed) }

        assertThat(notificationIds()).hasSize(1).doesNotContain(firstId)
        assertThat(notificationRows()).containsExactly(likeRow(actor, feed))
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `좋아요 취소는 알림을 만들지 않는다 - 작성자가 알림을 지운 뒤 취소해도 0건`() {
        likeOk(actor, feed)
        deleteNotification(author, notificationIds().single())

        val logs = CommunityNotificationLogs.during {
            assertThat(CommunityApi.unlikeFeed(token(actor), feed.id!!).statusCode).isEqualTo(200)
        }

        assertNothingCreated(logs)
    }

    @Test
    fun `서로 다른 두 회원이 같은 피드에 좋아요하면 알림은 둘이고 푸시는 같은 피드 쿨다운으로 한 번이다`() {
        val logs = CommunityNotificationLogs.during {
            likeOk(actor, feed)
            likeOk(other, feed)
        }

        assertThat(notificationRows()).containsExactly(likeRow(actor, feed), likeRow(other, feed))
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `한 회원이 작성자의 다른 두 피드에 좋아요하면 알림은 둘이고 푸시는 같은 보낸 회원 쿨다운으로 한 번이다`() {
        val secondFeed = saveFeed(author, "두 번째 피드")

        val logs = CommunityNotificationLogs.during {
            likeOk(actor, feed)
            likeOk(actor, secondFeed)
        }

        assertThat(notificationRows()).containsExactly(likeRow(actor, feed), likeRow(actor, secondFeed))
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `같은 피드의 앞선 알림이 10분보다 오래됐으면 쿨다운이 끝나 다음 좋아요를 푸시한다`() {
        likeOk(actor, feed)
        moveCreatedAt(notificationIds().single(), LocalDateTime.now().minusMinutes(11))

        val logs = CommunityNotificationLogs.during { likeOk(other, feed) }

        assertThat(notificationCount()).isEqualTo(2)
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `같은 피드의 앞선 알림이 10분 안이면 다음 좋아요는 저장만 하고 푸시하지 않는다`() {
        likeOk(actor, feed)
        moveCreatedAt(notificationIds().single(), LocalDateTime.now().minusMinutes(9))

        val logs = CommunityNotificationLogs.during { likeOk(other, feed) }

        assertThat(notificationCount()).isEqualTo(2)
        assertThat(logs.pushedReceiverIds).isEmpty()
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `커밋 뒤 리스너가 돌기 전에 좋아요한 회원이 탈퇴했으면 알림을 만들지 않는다`() {
        val logs = CommunityNotificationLogs.during {
            transactionTemplate.executeWithoutResult {
                eventPublisher.publishEvent(FeedLikedEvent(
                    feed.id!!, author.id, MISSING_MEMBER_PK, "떠난덕후", contentVisibility = ContentVisibility.PUBLIC
                ))
            }
        }

        assertNothingCreated(logs)
    }

    @Test
    fun `받는 회원 허용 목록이 있으면 목록 안 회원의 피드 좋아요만 알림을 만든다`() {
        communityNotificationProperties.receiverAllowlist = listOf(author.id.toString())
        val outsiderFeed = saveFeed(other, "목록 밖 피드")

        val logs = CommunityNotificationLogs.during {
            likeOk(actor, feed)
            likeOk(actor, outsiderFeed)
        }

        assertThat(notificationRows()).containsExactly(likeRow(actor, feed))
        assertThat(logs.pushedReceiverIds).containsExactly(author.id)
        assertThat(logs.errors).isEmpty()
    }

    @Test
    fun `피드 댓글 좋아요·하루 덕담 댓글 좋아요·게시판 즐겨찾기는 알림을 만들지 않는다`() {
        val feedComment = saveComment(feed, author)
        val dailyMessageComment = saveDailyMessageComment(author)
        val board = createAndSaveBoard("즐겨찾기 게시판")

        val logs = CommunityNotificationLogs.during {
            postOk("/api/v1/likes/feed-comments/{feedCommentId}", feedComment.id!!)
            postOk("/api/v1/likes/daily-message-comments/{dailyMessageCommentId}", dailyMessageComment.id!!)
            postOk("/api/v1/likes/boards/{boardId}", board.id!!)
        }

        assertNothingCreated(logs)
    }

    private fun likeOk(liker: MemberJpaEntity, target: FeedJpaEntity) {
        assertThat(CommunityApi.likeFeed(token(liker), target.id!!).statusCode).isEqualTo(200)
    }

    private fun postOk(path: String, id: Long) {
        val response = RestAssured.given().header("Authorization", token(actor)).`when`().post(path, id)
        assertThat(response.statusCode).isEqualTo(200)
    }

    private fun handleInPlainThread(event: FeedLikedEvent): Boolean {
        val executor = Executors.newSingleThreadExecutor()
        try {
            return executor.submit(Callable { handleWhileUnbound(event) }).get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } finally {
            executor.shutdownNow()
        }
    }

    private fun handleWhileUnbound(event: FeedLikedEvent): Boolean {
        val unbound = TransactionSynchronizationManager.getResourceMap().isEmpty() &&
            !TransactionSynchronizationManager.isActualTransactionActive()
        notificationEventListener.handleFeedLikedEvent(event)
        return unbound
    }

    private fun assertLikeResponseUnchanged(response: Response) {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(LIKE_BODY)
        assertThat(HeaderSummary.of(response, null)).isEqualTo(JSON_HEADERS)
    }

    private fun assertNothingCreated(logs: CapturedNotificationLogs) {
        assertThat(notificationCount()).isZero()
        assertThat(logs.pushedReceiverIds).isEmpty()
        assertThat(logs.errors).isEmpty()
    }

    private fun assertLikeView(view: Map<String, Any?>, sender: MemberJpaEntity, target: FeedJpaEntity) {
        assertThat(view)
            .containsEntry("type", NotificationType.FEED_LIKE.name)
            .containsEntry("senderNickname", sender.nickname)
            .containsEntry("content", "${sender.nickname}$LIKED")
            .containsEntry("isRead", false)
            .containsEntry("relatedResourceId", target.id!!.toInt())
            .containsEntry("relatedResourceType", RELATED_RESOURCE_TYPE)
    }

    private fun likeRow(sender: MemberJpaEntity, target: FeedJpaEntity): NotificationRow = NotificationRow(
        type = NotificationType.FEED_LIKE.name,
        senderId = sender.id,
        receiverId = target.member!!.id,
        content = "${sender.nickname}$LIKED",
        relatedResourceId = target.id,
        relatedResourceType = RELATED_RESOURCE_TYPE,
        isRead = false
    )

    private fun likedEvent(liker: MemberJpaEntity, target: FeedJpaEntity): FeedLikedEvent =
        FeedLikedEvent(
            target.id!!, target.member!!.id, liker.id, liker.nickname!!, contentVisibility = ContentVisibility.PUBLIC
        )

    private fun actorLike() = LikeFeedCommand(actor.id, feed.id!!, ACTOR_NICKNAME, scope = ViewerScope.GENERAL)

    private fun likeFeedCount(): Int = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM like_feed", Int::class.java)!!

    private fun osivOffExtra(): Long =
        if (environment.getProperty("spring.jpa.open-in-view", Boolean::class.java, true)) 0L else 1L

    private fun notificationIds(): List<Long> =
        jdbcTemplate.queryForList("SELECT id FROM notification ORDER BY id", Long::class.java).requireNoNulls()

    private fun deleteNotification(receiver: MemberJpaEntity, notificationId: Long) {
        val response = RestAssured.given().header("Authorization", token(receiver))
            .`when`().delete("/api/v1/notifications/{notificationId}", notificationId)
        assertThat(response.statusCode).isEqualTo(200)
    }

    private fun moveCreatedAt(notificationId: Long, createdAt: LocalDateTime) {
        jdbcTemplate.update("UPDATE notification SET created_at = ? WHERE id = ?", createdAt, notificationId)
    }

    private fun saveDailyMessageComment(writer: MemberJpaEntity): DailyMessageCommentJpaEntity {
        val dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "오늘의 덕담", content = "좋은 하루", date = LocalDate.of(2026, 1, 15))
        )
        return dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "덕담 댓글", dailyMessage = dailyMessage, member = writer)
        )
    }

    private companion object {
        const val LIKED = "님이 회원님의 피드를 좋아합니다."
        const val RELATED_RESOURCE_TYPE = "FEED"
        const val TOO_LONG_NICKNAME = "컬럼 길이 10자를 넘는 닉네임입니다"
        const val TIMEOUT_SECONDS = 30L
        const val MISSING_MEMBER_PK = 999_999_999L
        const val BOARD_VISIBILITY_LOOKUP = 1L
        const val ACTIVITY_OUTBOX = 2L
        const val OFF_LIKE_STATEMENTS = 8L + BOARD_VISIBILITY_LOOKUP + ACTIVITY_OUTBOX
        const val LISTENER_BOARD_VISIBILITY_RECHECK = 1L
        const val LISTENER_STATEMENTS = 8L + LISTENER_BOARD_VISIBILITY_RECHECK
        const val LIKE_BODY = """{"message":"피드 좋아요가 성공적으로 처리되었습니다.",""" +
            """"data":{"id":1,"memberId":"cnactor","feedId":1}}"""
    }
}
