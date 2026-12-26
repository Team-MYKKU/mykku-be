package com.example.mykku.notification.application.event

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.domain.vo.NotificationType
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.tuple
import org.assertj.core.groups.Tuple
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationEventPublisher
import org.springframework.core.NestedRuntimeException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate

@DisplayName("알림 리스너 트랜잭션 경계 - 이벤트를 직접 발행해 커밋 뒤에만 저장·롤백 시 미생성·예외 미전파를 본다 (ARCH-14)")
class NotificationEventListenerTransactionTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventPublisher: ApplicationEventPublisher

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var author: MemberJpaEntity
    private lateinit var actor: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        fillConnectionPool(CONNECTIONS)
        author = createAndSaveMember(memberId = "author", nickname = "작성덕후", email = "a@example.com", socialId = "a1")
        actor = createAndSaveMember(
            memberId = "actor",
            nickname = ACTOR_NICKNAME,
            email = "b@example.com",
            socialId = "b1"
        )
    }

    @Test
    fun `좋아요 이벤트를 발행한 트랜잭션이 커밋되기 전에는 알림이 없고 커밋된 뒤에 작성자 알림 한 건이 저장된다`() {
        transactionTemplate.executeWithoutResult {
            eventPublisher.publishEvent(FeedLikedEvent(
                FEED_ID, author.id, actor.id, ACTOR_NICKNAME, contentVisibility = ContentVisibility.PUBLIC
            ))
            assertThat(notificationRows()).isEmpty()
        }

        assertThat(notificationRows()).containsExactly(row(NotificationType.FEED_LIKE, "$ACTOR_NICKNAME$LIKED"))
    }

    @Test
    fun `댓글 이벤트도 발행한 트랜잭션이 커밋된 뒤에만 댓글을 붙인 문구로 알림을 저장한다`() {
        transactionTemplate.executeWithoutResult {
            eventPublisher.publishEvent(FeedCommentedEvent(
                FEED_ID, author.id, actor.id, ACTOR_NICKNAME, "멋져요", contentVisibility = ContentVisibility.PUBLIC
            ))
            assertThat(notificationRows()).isEmpty()
        }

        assertThat(notificationRows()).containsExactly(row(NotificationType.FEED_COMMENT, "$ACTOR_NICKNAME$COMMENTED"))
    }

    @Test
    fun `이벤트를 발행한 트랜잭션이 롤백되면 알림을 만들지 않는다`() {
        transactionTemplate.executeWithoutResult { status ->
            eventPublisher.publishEvent(FeedLikedEvent(
                FEED_ID, author.id, actor.id, ACTOR_NICKNAME, contentVisibility = ContentVisibility.PUBLIC
            ))
            status.setRollbackOnly()
        }

        assertThat(notificationRows()).isEmpty()
    }

    @Test
    fun `발행한 트랜잭션이 커밋 단계 flush에서 실패해 롤백되면 알림을 만들지 않는다`() {
        assertThrows<NestedRuntimeException> {
            transactionTemplate.executeWithoutResult {
                eventPublisher.publishEvent(FeedLikedEvent(
                    FEED_ID, author.id, actor.id, ACTOR_NICKNAME, contentVisibility = ContentVisibility.PUBLIC
                ))
                memberJpaRepository.findById(actor.id).get().nickname = TOO_LONG_NICKNAME
            }
        }

        assertThat(notificationRows()).isEmpty()
        assertThat(memberJpaRepository.findById(actor.id).get().nickname).isEqualTo(ACTOR_NICKNAME)
    }

    @Test
    fun `트랜잭션 밖에서 발행한 이벤트는 알림을 만들지 않는다`() {
        eventPublisher.publishEvent(FeedLikedEvent(
            FEED_ID, author.id, actor.id, ACTOR_NICKNAME, contentVisibility = ContentVisibility.PUBLIC
        ))

        assertThat(notificationRows()).isEmpty()
    }

    @Test
    fun `알림 저장이 실패해도 발행한 쪽으로 예외가 가지 않고 발행 트랜잭션의 쓰기는 커밋되며 리스너가 ERROR로 남긴다`() {
        val errors = LogCapture(NotificationEventListener::class.java).use { logs ->
            assertDoesNotThrow { publishLikeToMissingAuthorWithWrite() }
            logs.events(Level.ERROR)
        }

        assertThat(errors).hasSize(1)
        assertThat(errors.single().throwableProxy).isNotNull()
        assertThat(notificationRows()).isEmpty()
        assertThat(memberJpaRepository.findAll().map { it.memberId }).contains(BYSTANDER_ID)
    }

    private fun publishLikeToMissingAuthorWithWrite() {
        transactionTemplate.executeWithoutResult {
            createAndSaveMember(memberId = BYSTANDER_ID, email = "c@example.com", socialId = "c1")
            eventPublisher.publishEvent(FeedLikedEvent(
                FEED_ID, MISSING_MEMBER_PK, actor.id, ACTOR_NICKNAME, contentVisibility = ContentVisibility.PUBLIC
            ))
        }
    }

    private fun notificationRows(): List<Tuple> =
        jdbcTemplate.queryForList(SELECT_NOTIFICATIONS).map { row ->
            tuple(*NOTIFICATION_COLUMNS.map { row[it] }.toTypedArray())
        }

    private fun row(type: NotificationType, content: String): Tuple =
        tuple(type.name, actor.id, author.id, content, FEED_ID, false)

    private companion object {
        const val CONNECTIONS = 3
        const val FEED_ID = 42L
        const val MISSING_MEMBER_PK = 999_999_999L
        const val ACTOR_NICKNAME = "좋아요덕후"
        const val TOO_LONG_NICKNAME = "컬럼 길이 10자를 넘는 닉네임입니다"
        const val BYSTANDER_ID = "bystander"
        const val LIKED = "님이 회원님의 피드를 좋아합니다."
        const val COMMENTED = "님이 회원님의 피드에 댓글을 남겼습니다: 멋져요"
        val NOTIFICATION_COLUMNS =
            listOf("type", "sender_id", "receiver_id", "content", "related_resource_id", "is_read")
        val SELECT_NOTIFICATIONS = "SELECT ${NOTIFICATION_COLUMNS.joinToString()} FROM notification ORDER BY id"
    }
}
