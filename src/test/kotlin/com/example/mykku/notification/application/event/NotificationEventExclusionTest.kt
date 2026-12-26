package com.example.mykku.notification.application.event

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationEventPublisher
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate

@DisplayName("알림 리스너 제외 규칙 - 실제 차단 행으로 양방향 차단·작성자 없음·본인이면 커밋 뒤에도 알림이 없다 (MAINT-50)")
class NotificationEventExclusionTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventPublisher: ApplicationEventPublisher

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    private lateinit var author: MemberJpaEntity
    private lateinit var actor: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        fillConnectionPool(CONNECTIONS)
        author = createAndSaveMember(memberId = "author", nickname = "작성덕후", email = "a@example.com", socialId = "a1")
        actor = createAndSaveMember(memberId = "actor", nickname = "남긴덕후", email = "b@example.com", socialId = "b1")
    }

    @Test
    fun `작성자가 좋아요·댓글을 남긴 회원을 차단했으면 두 알림 모두 만들지 않는다`() {
        block(blocker = author, blocked = actor)

        publishLikeAndComment(authorId = author.id, actorId = actor.id)

        assertThat(notificationCount()).isZero()
    }

    @Test
    fun `좋아요·댓글을 남긴 회원이 작성자를 차단했으면 두 알림 모두 만들지 않는다`() {
        block(blocker = actor, blocked = author)

        publishLikeAndComment(authorId = author.id, actorId = actor.id)

        assertThat(notificationCount()).isZero()
    }

    @Test
    fun `작성자가 다른 회원만 차단했으면 좋아요·댓글 알림을 하나씩 만든다`() {
        val other = createAndSaveMember(memberId = "other", nickname = "제삼덕후", email = "c@example.com", socialId = "c1")
        block(blocker = author, blocked = other)

        publishLikeAndComment(authorId = author.id, actorId = actor.id)

        assertThat(notificationCount()).isEqualTo(2)
    }

    @Test
    fun `피드 작성자가 없으면 좋아요·댓글 알림을 만들지 않는다`() {
        publishLikeAndComment(authorId = null, actorId = actor.id)

        assertThat(notificationCount()).isZero()
    }

    @Test
    fun `작성자가 자기 피드에 남긴 좋아요·댓글은 알림을 만들지 않는다`() {
        publishLikeAndComment(authorId = author.id, actorId = author.id)

        assertThat(notificationCount()).isZero()
    }

    private fun publishLikeAndComment(authorId: Long?, actorId: Long) {
        transactionTemplate.executeWithoutResult {
            eventPublisher.publishEvent(FeedLikedEvent(
                FEED_ID, authorId, actorId, "남긴덕후", contentVisibility = ContentVisibility.PUBLIC
            ))
            eventPublisher.publishEvent(FeedCommentedEvent(
                FEED_ID, authorId, actorId, "남긴덕후", "멋져요", contentVisibility = ContentVisibility.PUBLIC
            ))
        }
    }

    private fun block(blocker: MemberJpaEntity, blocked: MemberJpaEntity) {
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocker, blocked = blocked))
    }

    private fun notificationCount(): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notification", Int::class.java)!!

    private companion object {
        const val CONNECTIONS = 3
        const val FEED_ID = 42L
    }
}
