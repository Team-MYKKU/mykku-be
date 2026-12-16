package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.feed.adapter.output.persistence.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.support.CapturedNotificationLogs
import com.example.mykku.notification.support.CommunityApi
import com.example.mykku.notification.support.CommunityNotificationLogs
import com.example.mykku.util.HibernateStatisticsDelta
import io.restassured.response.Response
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.env.Environment
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("좋아요·댓글 알림 현재 동작 - 설정 없이(기본값) 피드 좋아요·댓글·답글 뒤 알림·푸시가 없고 댓글 작성 SQL 수가 그대로다 (BUG-32)")
class FeedLikeCommentNotificationCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var environment: Environment

    private lateinit var author: MemberJpaEntity
    private lateinit var actor: MemberJpaEntity
    private lateinit var other: MemberJpaEntity
    private lateinit var feed: FeedJpaEntity

    private val osivOff: Boolean by lazy {
        !environment.getProperty("spring.jpa.open-in-view", Boolean::class.java, true)
    }

    @BeforeEach
    fun setUp() {
        author = saveMember("cbauthor", "작성덕후")
        actor = saveMember("cbactor", "남긴덕후")
        other = saveMember("cbother", "제삼덕후")
        feed = saveFeed("알림 현재 동작 피드")
    }

    @Test
    fun `다른 회원이 피드에 좋아요를 눌러도 작성자 알림이 없고 푸시를 맡기지 않는다`() {
        val logs = CommunityNotificationLogs.during {
            assertThat(CommunityApi.likeFeed(getBearerToken(actor.id), feed.id!!).statusCode).isEqualTo(200)
        }

        assertNoNotification(logs)
    }

    @Test
    fun `다른 회원이 피드에 댓글을 달아도 작성자 알림이 없고 푸시를 맡기지 않는다`() {
        val logs = CommunityNotificationLogs.during {
            assertThat(CommunityApi.comment(getBearerToken(actor.id), feed.id!!, "멋져요").statusCode).isEqualTo(200)
        }

        assertNoNotification(logs)
    }

    @Test
    fun `다른 회원이 피드의 최상위 댓글에 답글을 달아도 작성자와 부모 댓글 작성자 알림이 없고 푸시를 맡기지 않는다`() {
        val parent = saveComment(feed, other, null)

        val logs = CommunityNotificationLogs.during {
            val response = CommunityApi.comment(getBearerToken(actor.id), feed.id!!, "답글이에요", parent.id)
            assertThat(response.statusCode).isEqualTo(200)
        }

        assertNoNotification(logs)
        assertThat(CommunityApi.notifications(getBearerToken(other.id))).isEmpty()
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(ParentCase::class)
    @DisplayName("댓글 작성 SQL 수 - 부모 없음·같은 피드 최상위 댓글·답글·다른 피드 댓글·없는 댓글 id 어느 경우든 그대로다")
    fun `댓글 작성의 SQL 수는 부모 종류별로 그대로다`(parentCase: ParentCase) {
        val parentId = parentIdOf(parentCase)
        lateinit var response: Response

        val statements = HibernateStatisticsDelta(entityManagerFactory).statements {
            response = CommunityApi.comment(getBearerToken(actor.id), feed.id!!, "SQL 수", parentId)
        }

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(statements).isEqualTo(expectedStatements(parentCase))
    }

    private fun assertNoNotification(logs: CapturedNotificationLogs) {
        assertThat(logs.pushedReceiverIds).isEmpty()
        assertThat(logs.errors).isEmpty()
        assertThat(notificationRowCount()).isZero()
        assertThat(CommunityApi.notifications(getBearerToken(author.id))).isEmpty()
        assertThat(CommunityApi.unreadNotifications(getBearerToken(author.id))).isEmpty()
        assertThat(CommunityApi.unreadCount(getBearerToken(author.id))).isZero()
    }

    private fun expectedStatements(parentCase: ParentCase): Long =
        parentCase.statements + if (osivOff) OSIV_OFF_EXTRA_STATEMENTS else 0L

    private fun parentIdOf(parentCase: ParentCase): Long? = when (parentCase) {
        ParentCase.NONE -> null
        ParentCase.SAME_FEED_TOP_LEVEL -> saveComment(feed, other, null).id
        ParentCase.REPLY -> saveComment(feed, other, saveComment(feed, other, null)).id
        ParentCase.OTHER_FEED -> saveComment(saveFeed("다른 피드"), other, null).id
        ParentCase.MISSING -> MISSING_COMMENT_ID
    }

    private fun notificationRowCount(): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notification", Int::class.java)!!

    private fun saveMember(memberId: String, nickname: String): MemberJpaEntity =
        createAndSaveMember(
            memberId = memberId, nickname = nickname, email = "$memberId@example.com", socialId = memberId
        )

    private fun saveFeed(title: String): FeedJpaEntity =
        feedJpaRepository.save(
            FeedJpaEntity(title = title, content = "내용", board = createAndSaveBoard(), member = author)
        )

    private fun saveComment(target: FeedJpaEntity, writer: MemberJpaEntity, parent: FeedCommentJpaEntity?) =
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "기존 댓글", feed = target, member = writer, parentComment = parent)
        )

    enum class ParentCase(val statements: Long) {
        NONE(13),
        SAME_FEED_TOP_LEVEL(13),
        REPLY(13),
        OTHER_FEED(13),
        MISSING(14)
    }

    private companion object {
        const val MISSING_COMMENT_ID = 999_999L
        const val OSIV_OFF_EXTRA_STATEMENTS = 1L
    }
}
