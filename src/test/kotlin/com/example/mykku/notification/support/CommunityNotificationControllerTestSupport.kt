package com.example.mykku.notification.support

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.adapter.output.event.CommunityNotificationProperties
import com.example.mykku.notification.domain.vo.NotificationType
import io.restassured.RestAssured
import io.restassured.http.ContentType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.ResultSet

abstract class CommunityNotificationControllerTestSupport : BaseControllerTest() {

    @Autowired
    protected lateinit var communityNotificationProperties: CommunityNotificationProperties

    @Autowired
    protected lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    protected lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    protected lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    private var originalEnabled: Boolean = false
    private var originalReceiverAllowlist: List<String> = emptyList()

    protected lateinit var author: MemberJpaEntity
    protected lateinit var actor: MemberJpaEntity
    protected lateinit var other: MemberJpaEntity
    protected lateinit var feed: FeedJpaEntity

    @BeforeEach
    fun enableCommunityNotification() {
        originalEnabled = communityNotificationProperties.enabled
        originalReceiverAllowlist = communityNotificationProperties.receiverAllowlist
        communityNotificationProperties.enabled = true
        communityNotificationProperties.receiverAllowlist = emptyList()
        fillConnectionPool(CONNECTIONS)
        author = saveMember("cnauthor", AUTHOR_NICKNAME)
        actor = saveMember("cnactor", ACTOR_NICKNAME)
        other = saveMember("cnother", OTHER_NICKNAME)
        feed = saveFeed(author, "알림 피드")
    }

    @AfterEach
    fun restoreCommunityNotification() {
        communityNotificationProperties.enabled = originalEnabled
        communityNotificationProperties.receiverAllowlist = originalReceiverAllowlist
    }

    protected fun token(member: MemberJpaEntity): String = getBearerToken(member.id)

    protected fun saveMember(key: String, nickname: String, memberId: String? = key): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, nickname = nickname, email = "$key@example.com", socialId = key)

    protected fun saveFeed(owner: MemberJpaEntity, title: String): FeedJpaEntity =
        feedJpaRepository.save(
            FeedJpaEntity(title = title, content = FEED_CONTENT, board = createAndSaveBoard(), member = owner)
        )

    protected fun saveComment(
        target: FeedJpaEntity,
        writer: MemberJpaEntity,
        parent: FeedCommentJpaEntity? = null
    ): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "기존 댓글", feed = target, member = writer, parentComment = parent)
        )

    protected fun block(blocker: MemberJpaEntity, blocked: MemberJpaEntity) {
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocker, blocked = blocked))
    }

    protected fun turnOff(member: MemberJpaEntity, type: NotificationType) {
        RestAssured.given().header("Authorization", token(member))
            .contentType(ContentType.JSON)
            .body(mapOf("notificationType" to type.name, "isEnabled" to false))
            .`when`().patch("/api/v1/notification-settings")
            .then().statusCode(200)
    }

    protected fun notificationRows(): List<NotificationRow> =
        jdbcTemplate.query(SELECT_NOTIFICATIONS) { resultSet, _ -> NotificationRow.of(resultSet) }

    protected fun notificationCount(): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notification", Int::class.java)!!

    data class NotificationRow(
        val type: String,
        val senderId: Long?,
        val receiverId: Long,
        val content: String,
        val relatedResourceId: Long?,
        val relatedResourceType: String?,
        val isRead: Boolean
    ) {
        companion object {
            fun of(resultSet: ResultSet): NotificationRow = NotificationRow(
                type = resultSet.getString("type"),
                senderId = resultSet.getObject("sender_id", Long::class.javaObjectType),
                receiverId = resultSet.getLong("receiver_id"),
                content = resultSet.getString("content"),
                relatedResourceId = resultSet.getObject("related_resource_id", Long::class.javaObjectType),
                relatedResourceType = resultSet.getString("related_resource_type"),
                isRead = resultSet.getBoolean("is_read")
            )
        }
    }

    protected companion object {
        const val CONNECTIONS = 3
        const val AUTHOR_NICKNAME = "작성덕후"
        const val ACTOR_NICKNAME = "남긴덕후"
        const val OTHER_NICKNAME = "제삼덕후"
        const val FEED_CONTENT = "피드 본문"
        const val JSON_HEADERS = "HTTP 200 | 헤더 [Content-Type, X-Request-ID] | Content-Type application/json | " +
            "X-Request-ID 생성값(^[0-9a-f]{8}\$)"
        private const val SELECT_NOTIFICATIONS = "SELECT type, sender_id, receiver_id, content, related_resource_id, " +
            "related_resource_type, is_read FROM notification ORDER BY id"
    }
}
