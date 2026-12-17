package com.example.mykku.notification.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.notification.application.port.output.NotificationRepository
import com.example.mykku.notification.domain.entity.Notification
import com.example.mykku.notification.domain.vo.NotificationId
import com.example.mykku.notification.domain.vo.NotificationType
import com.example.mykku.util.HibernateStatisticsDelta
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("NotificationRepositoryAdapter 통합 테스트")
class NotificationRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var notificationRepository: NotificationRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private var receiverId: Long = 0
    private var senderId: Long = 0

    @BeforeEach
    fun setUp() {
        val receiver = createAndSaveMember(
            memberId = "receiver1",
            nickname = "수신자",
            email = "receiver@example.com",
            socialId = "receiver123"
        )
        val sender = createAndSaveMember(
            memberId = "sender1",
            nickname = "발신자",
            email = "sender@example.com",
            socialId = "sender123"
        )
        receiverId = receiver.id
        senderId = sender.id
    }

    @Nested
    @DisplayName("save 메서드")
    inner class Save {

        @Test
        @DisplayName("알림을 저장하면 ID가 부여된다")
        fun `알림 저장 - 정상 케이스`() {
            val notification = createNotification()

            val saved = notificationRepository.save(notification)

            assertThat(saved.id).isNotNull()
            assertThat(saved.id!!.value).isGreaterThan(0)
            assertThat(saved.type).isEqualTo(NotificationType.FEED_LIKE)
            assertThat(saved.receiverId).isEqualTo(receiverId)
            assertThat(saved.content).isEqualTo("테스트 알림 내용")
        }

        @Test
        @DisplayName("senderId가 null인 알림을 저장할 수 있다")
        fun `알림 저장 - senderId 없음`() {
            val notification = Notification.create(
                type = NotificationType.FEED_LIKE,
                senderId = null,
                receiverId = receiverId,
                content = "알림 내용"
            )

            val saved = notificationRepository.save(notification)

            assertThat(saved.id).isNotNull()
            assertThat(saved.senderId).isNull()
            assertThat(saved.type).isEqualTo(NotificationType.FEED_LIKE)
        }

        @Test
        @DisplayName("연관 리소스 정보를 포함한 알림을 저장할 수 있다")
        fun `알림 저장 - 연관 리소스 포함`() {
            val notification = Notification.create(
                type = NotificationType.FEED_COMMENT,
                senderId = senderId,
                receiverId = receiverId,
                content = "새로운 댓글이 달렸습니다",
                relatedResourceId = 100L,
                relatedResourceType = "FEED"
            )

            val saved = notificationRepository.save(notification)

            assertThat(saved.relatedResourceId).isEqualTo(100L)
            assertThat(saved.relatedResourceType).isEqualTo("FEED")
        }
    }

    @Nested
    @DisplayName("findById 메서드")
    inner class FindById {

        @Test
        @DisplayName("ID로 알림을 조회할 수 있다")
        fun `ID로 조회 - 정상 케이스`() {
            val saved = notificationRepository.save(createNotification())

            val found = notificationRepository.findById(saved.id!!)

            assertThat(found).isNotNull()
            assertThat(found!!.id).isEqualTo(saved.id)
            assertThat(found.content).isEqualTo("테스트 알림 내용")
        }

        @Test
        @DisplayName("존재하지 않는 ID로 조회하면 null을 반환한다")
        fun `ID로 조회 - 존재하지 않는 ID`() {
            val found = notificationRepository.findById(NotificationId(999999L))

            assertThat(found).isNull()
        }
    }

    @Nested
    @DisplayName("findAllByReceiverId 메서드")
    inner class FindAllByReceiverId {

        @Test
        @DisplayName("수신자 ID로 알림 목록을 페이징 조회할 수 있다")
        fun `수신자별 조회 - 정상 케이스`() {
            repeat(5) {
                notificationRepository.save(createNotification())
            }
            val pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt"))

            val page = notificationRepository.findAllByReceiverId(receiverId, pageable)

            assertThat(page.content).hasSize(5)
            assertThat(page.totalElements).isEqualTo(5)
        }

        @Test
        @DisplayName("다른 수신자의 알림은 조회되지 않는다")
        fun `수신자별 조회 - 다른 수신자`() {
            notificationRepository.save(createNotification())
            val otherReceiver = createAndSaveMember(
                memberId = "other",
                nickname = "다른유저",
                email = "other@example.com",
                socialId = "other123"
            )
            val pageable = PageRequest.of(0, 10)

            val page = notificationRepository.findAllByReceiverId(otherReceiver.id, pageable)

            assertThat(page.content).isEmpty()
        }

        @Test
        @DisplayName("페이징이 정상적으로 동작한다")
        fun `수신자별 조회 - 페이징`() {
            repeat(15) {
                notificationRepository.save(createNotification())
            }
            val pageable = PageRequest.of(1, 10)

            val page = notificationRepository.findAllByReceiverId(receiverId, pageable)

            assertThat(page.content).hasSize(5)
            assertThat(page.totalElements).isEqualTo(15)
            assertThat(page.totalPages).isEqualTo(2)
        }
    }

    @Nested
    @DisplayName("findAllByReceiverIdAndIsRead 메서드")
    inner class FindAllByReceiverIdAndIsRead {

        @Test
        @DisplayName("읽지 않은 알림만 조회할 수 있다")
        fun `읽음 상태별 조회 - 읽지 않은 알림`() {
            val unread = notificationRepository.save(createNotification())
            val read = notificationRepository.save(createNotification())
            val readDomain = notificationRepository.findById(read.id!!)!!
            readDomain.markAsRead()
            notificationRepository.save(readDomain)
            val pageable = PageRequest.of(0, 10)

            val page = notificationRepository.findAllByReceiverIdAndIsRead(receiverId, false, pageable)

            assertThat(page.content).hasSize(1)
            assertThat(page.content[0].id).isEqualTo(unread.id)
        }

        @Test
        @DisplayName("읽은 알림만 조회할 수 있다")
        fun `읽음 상태별 조회 - 읽은 알림`() {
            notificationRepository.save(createNotification())
            val read = notificationRepository.save(createNotification())
            val readDomain = notificationRepository.findById(read.id!!)!!
            readDomain.markAsRead()
            notificationRepository.save(readDomain)
            val pageable = PageRequest.of(0, 10)

            val page = notificationRepository.findAllByReceiverIdAndIsRead(receiverId, true, pageable)

            assertThat(page.content).hasSize(1)
            assertThat(page.content[0].isRead).isTrue()
        }

        @Test
        @DisplayName("다른 수신자의 읽지 않은 알림은 조회되지 않는다")
        fun `읽음 상태별 조회 - 다른 수신자의 읽지 않은 알림 제외`() {
            notificationRepository.save(createNotification(saveOtherReceiver()))
            val own = List(2) { notificationRepository.save(createNotification()).id }

            val page = notificationRepository.findAllByReceiverIdAndIsRead(receiverId, false, PageRequest.of(0, 10))

            assertThat(page.content.map { it.id }).containsExactlyInAnyOrderElementsOf(own)
        }
    }

    @Nested
    @DisplayName("countByReceiverIdAndIsRead 메서드")
    inner class CountByReceiverIdAndIsRead {

        @Test
        @DisplayName("읽지 않은 알림 개수를 조회할 수 있다")
        fun `읽지 않은 알림 개수 조회`() {
            repeat(3) {
                notificationRepository.save(createNotification())
            }
            val read = notificationRepository.save(createNotification())
            val readDomain = notificationRepository.findById(read.id!!)!!
            readDomain.markAsRead()
            notificationRepository.save(readDomain)

            val count = notificationRepository.countByReceiverIdAndIsRead(receiverId, false)

            assertThat(count).isEqualTo(3)
        }

        @Test
        @DisplayName("읽은 알림 개수를 조회할 수 있다")
        fun `읽은 알림 개수 조회`() {
            notificationRepository.save(createNotification())
            val read = notificationRepository.save(createNotification())
            val readDomain = notificationRepository.findById(read.id!!)!!
            readDomain.markAsRead()
            notificationRepository.save(readDomain)

            val count = notificationRepository.countByReceiverIdAndIsRead(receiverId, true)

            assertThat(count).isEqualTo(1)
        }

        @Test
        @DisplayName("알림이 없으면 0을 반환한다")
        fun `알림 개수 조회 - 없는 경우`() {
            val count = notificationRepository.countByReceiverIdAndIsRead(receiverId, false)

            assertThat(count).isEqualTo(0)
        }

        @Test
        @DisplayName("다른 수신자의 읽지 않은 알림은 개수에 들어가지 않는다")
        fun `읽지 않은 알림 개수 조회 - 다른 수신자의 알림 제외`() {
            notificationRepository.save(createNotification(saveOtherReceiver()))
            repeat(2) { notificationRepository.save(createNotification()) }

            val count = notificationRepository.countByReceiverIdAndIsRead(receiverId, false)

            assertThat(count).isEqualTo(2)
        }
    }

    @Nested
    @DisplayName("markAllAsReadByReceiverId 메서드")
    inner class MarkAllAsReadByReceiverId {

        @Test
        @DisplayName("수신자의 모든 알림을 읽음 처리할 수 있다")
        fun `전체 읽음 처리 - 정상 케이스`() {
            repeat(5) {
                notificationRepository.save(createNotification())
            }

            val updatedCount = notificationRepository.markAllAsReadByReceiverId(receiverId)

            assertThat(updatedCount).isEqualTo(5)
            val unreadCount = notificationRepository.countByReceiverIdAndIsRead(receiverId, false)
            assertThat(unreadCount).isEqualTo(0)
        }

        @Test
        @DisplayName("이미 읽은 알림은 영향을 받지 않는다")
        fun `전체 읽음 처리 - 이미 읽은 알림`() {
            val notification = notificationRepository.save(createNotification())
            val domain = notificationRepository.findById(notification.id!!)!!
            domain.markAsRead()
            notificationRepository.save(domain)

            val updatedCount = notificationRepository.markAllAsReadByReceiverId(receiverId)

            assertThat(updatedCount).isEqualTo(0)
        }

        @Test
        @DisplayName("다른 수신자의 알림은 영향을 받지 않는다")
        fun `전체 읽음 처리 - 다른 수신자`() {
            val otherId = saveOtherReceiver()
            val otherNotification = notificationRepository.save(createNotification(otherId))
            val ownNotification = notificationRepository.save(createNotification())

            notificationRepository.markAllAsReadByReceiverId(receiverId)

            val otherUnreadCount = notificationRepository.countByReceiverIdAndIsRead(otherId, false)
            assertThat(otherUnreadCount).isEqualTo(1)
            flushAndClear()
            assertThat(notificationRepository.findById(otherNotification.id!!)!!.isRead).isFalse()
            assertThat(notificationRepository.findById(ownNotification.id!!)!!.isRead).isTrue()
        }
    }

    @Nested
    @DisplayName("delete 메서드")
    inner class Delete {

        @Test
        @DisplayName("알림을 삭제할 수 있다")
        fun `삭제 - 정상 케이스`() {
            val saved = notificationRepository.save(createNotification())

            notificationRepository.delete(saved)

            val found = notificationRepository.findById(saved.id!!)
            assertThat(found).isNull()
            flushAndClear()
            assertThat(notificationRepository.findById(saved.id!!)).isNull()
        }
    }

    @Nested
    @DisplayName("existsSameNotification 메서드 - 다시 누른 좋아요 중복 확인 (명세 D4)")
    inner class ExistsSameNotification {

        @Test
        @DisplayName("받는 회원·보낸 회원·타입·관련 리소스 id가 모두 같은 알림이 있으면 true다")
        fun `같은 키의 알림이 있으면 true`() {
            saveFeedNotification(NotificationType.FEED_LIKE, senderId, FEED_ID)

            assertThat(existsSame(receiverId, senderId, NotificationType.FEED_LIKE, FEED_ID)).isTrue()
        }

        @Test
        @DisplayName("받는 회원·보낸 회원·타입·관련 리소스 id 가운데 하나만 달라도 false다")
        fun `키 가운데 하나만 달라도 false`() {
            saveFeedNotification(NotificationType.FEED_LIKE, senderId, FEED_ID)
            val other = saveOtherReceiver()

            assertThat(existsSame(other, senderId, NotificationType.FEED_LIKE, FEED_ID)).isFalse()
            assertThat(existsSame(receiverId, other, NotificationType.FEED_LIKE, FEED_ID)).isFalse()
            assertThat(existsSame(receiverId, senderId, NotificationType.FEED_COMMENT, FEED_ID)).isFalse()
            assertThat(existsSame(receiverId, senderId, NotificationType.FEED_LIKE, OTHER_FEED_ID)).isFalse()
        }

        @Test
        @DisplayName("같은 키의 알림이 여러 건이어도 첫 행 하나만 읽어 판정한다")
        fun `같은 키가 여러 건이어도 한 행만 읽는다`() {
            repeat(3) { saveFeedNotification(NotificationType.FEED_LIKE, senderId, FEED_ID) }

            val work = HibernateStatisticsDelta(entityManagerFactory).work {
                assertThat(existsSame(receiverId, senderId, NotificationType.FEED_LIKE, FEED_ID)).isTrue()
            }

            assertThat(work.rowsReturned).isEqualTo(1)
        }

        @Test
        @DisplayName("보낸 회원이 탈퇴해 sender_id가 NULL인 알림은 어느 보낸 회원과도 같지 않다")
        fun `sender_id가 NULL인 알림은 false`() {
            saveFeedNotification(NotificationType.FEED_LIKE, null, FEED_ID)

            assertThat(existsSame(receiverId, senderId, NotificationType.FEED_LIKE, FEED_ID)).isFalse()
        }

        private fun existsSame(receiver: Long, sender: Long, type: NotificationType, feedId: Long): Boolean =
            notificationRepository.existsSameNotification(receiver, sender, type, feedId)
    }

    @Nested
    @DisplayName("existsRecentForPush 메서드 - 푸시 쿨다운 확인 (명세 D15)")
    inner class ExistsRecentForPush {

        @Test
        @DisplayName("기준 시각 이후 같은 보낸 회원의 알림이 있으면 타입·리소스가 달라도 true다")
        fun `기준 시각 이후 같은 보낸 회원이면 true`() {
            moveCreatedAt(saveFeedNotification(NotificationType.FEED_COMMENT, senderId, OTHER_FEED_ID), SINCE)

            assertThat(recent(senderId, NotificationType.FEED_LIKE, FEED_ID)).isTrue()
        }

        @Test
        @DisplayName("기준 시각 이후 같은 타입·같은 리소스 알림이 있으면 보낸 회원이 달라도 true다")
        fun `기준 시각 이후 같은 타입과 리소스면 true`() {
            moveCreatedAt(saveFeedNotification(NotificationType.FEED_LIKE, saveOtherSender(), FEED_ID), SINCE)

            assertThat(recent(senderId, NotificationType.FEED_LIKE, FEED_ID)).isTrue()
        }

        @Test
        @DisplayName("기준 시각 이후 조건에 맞는 알림이 여러 건이어도 첫 행 하나만 읽어 판정한다")
        fun `여러 건이 맞아도 한 행만 읽는다`() {
            repeat(3) { moveCreatedAt(saveFeedNotification(NotificationType.FEED_LIKE, senderId, FEED_ID), SINCE) }

            val work = HibernateStatisticsDelta(entityManagerFactory).work {
                assertThat(recent(senderId, NotificationType.FEED_LIKE, FEED_ID)).isTrue()
            }

            assertThat(work.rowsReturned).isEqualTo(1)
        }

        @Test
        @DisplayName("기준 시각보다 앞선 알림만 있으면 false다")
        fun `기준 시각 이전 알림은 false`() {
            val notificationId = saveFeedNotification(NotificationType.FEED_LIKE, senderId, FEED_ID)
            moveCreatedAt(notificationId, SINCE.minusSeconds(1))

            assertThat(recent(senderId, NotificationType.FEED_LIKE, FEED_ID)).isFalse()
        }

        @Test
        @DisplayName("다른 받는 회원의 알림이면 false다")
        fun `다른 받는 회원의 알림은 false`() {
            val other = saveOtherReceiver()
            moveCreatedAt(saveFeedNotification(NotificationType.FEED_LIKE, senderId, FEED_ID, other), SINCE)

            assertThat(recent(senderId, NotificationType.FEED_LIKE, FEED_ID)).isFalse()
        }

        @Test
        @DisplayName("다른 보낸 회원의 다른 타입이나 다른 리소스 알림이면 false다")
        fun `다른 보낸 회원이고 타입이나 리소스가 다르면 false`() {
            val otherSender = saveOtherSender()
            moveCreatedAt(saveFeedNotification(NotificationType.FEED_COMMENT, otherSender, FEED_ID), SINCE)
            moveCreatedAt(saveFeedNotification(NotificationType.FEED_LIKE, otherSender, OTHER_FEED_ID), SINCE)

            assertThat(recent(senderId, NotificationType.FEED_LIKE, FEED_ID)).isFalse()
        }

        private fun recent(sender: Long, type: NotificationType, feedId: Long): Boolean =
            notificationRepository.existsRecentForPush(receiverId, sender, type, feedId, SINCE)
    }

    private fun saveFeedNotification(
        type: NotificationType,
        sender: Long?,
        feedId: Long,
        receiver: Long = receiverId
    ): Long {
        val notification = Notification.create(
            type = type, senderId = sender, receiverId = receiver, content = "알림", relatedResourceId = feedId,
            relatedResourceType = "FEED"
        )
        return notificationRepository.save(notification).requireId().value
    }

    private fun moveCreatedAt(notificationId: Long, createdAt: LocalDateTime) {
        jdbcTemplate.update("UPDATE notification SET created_at = ? WHERE id = ?", createdAt, notificationId)
    }

    private fun saveOtherSender(): Long = createAndSaveMember(
        memberId = "othersender",
        nickname = "다른발신자",
        email = "othersender@example.com",
        socialId = "othersender123"
    ).id

    private fun createNotification(receiver: Long = receiverId): Notification {
        return Notification.create(
            type = NotificationType.FEED_LIKE,
            senderId = senderId,
            receiverId = receiver,
            content = "테스트 알림 내용"
        )
    }

    private fun saveOtherReceiver(): Long = createAndSaveMember(
        memberId = "other",
        nickname = "다른유저",
        email = "other@example.com",
        socialId = "other123"
    ).id

    private companion object {
        const val FEED_ID = 100L
        const val OTHER_FEED_ID = 200L
        val SINCE: LocalDateTime = LocalDateTime.of(2026, 12, 16, 21, 20, 0)
    }
}
