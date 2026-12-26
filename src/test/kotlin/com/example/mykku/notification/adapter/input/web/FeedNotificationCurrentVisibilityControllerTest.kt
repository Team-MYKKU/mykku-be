package com.example.mykku.notification.adapter.input.web

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.notification.application.event.FeedCommentedEvent
import com.example.mykku.notification.application.event.FeedLikedEvent
import com.example.mykku.notification.application.event.NotificationEventListener
import com.example.mykku.notification.support.CapturedNotificationLogs
import com.example.mykku.notification.support.CommunityNotificationControllerTestSupport
import com.example.mykku.notification.support.CommunityNotificationLogs
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("알림은 저장 직전에 피드의 지금 게시판 공개 상태도 본다 - 쓰기 뒤 숨겨진 피드는 대기 중이던 알림·푸시가 없다(B-P2)")
class FeedNotificationCurrentVisibilityControllerTest : CommunityNotificationControllerTestSupport() {

    @Autowired
    private lateinit var notificationEventListener: NotificationEventListener

    @Test
    @DisplayName("좋아요·댓글을 쓴 뒤 알림을 처리하기 전에 게시판을 비공개로 바꾸면 작성자는 알림·푸시를 받지 않고 사유가 남는다")
    fun `처리 전에 게시판을 숨기면 알림이 없다`() {
        val events = queuedEvents()
        setBoardVisibility(feed.board.id!!, "PRIVATE")

        val logs = deliver(events)

        assertThat(notificationCount()).isZero()
        assertHiddenSkips(logs)
    }

    @Test
    @DisplayName("좋아요·댓글을 쓴 뒤 알림을 처리하기 전에 피드를 테스터만 게시판으로 옮기면 일반 회원 작성자는 알림·푸시를 받지 않는다")
    fun `처리 전에 피드를 숨김 게시판으로 옮기면 알림이 없다`() {
        val events = queuedEvents()
        val testerBoard = createAndSaveBoard(title = "테스터 게시판").id!!
        setBoardVisibility(testerBoard, "TESTER_ONLY")
        jdbcTemplate.update("UPDATE feed SET board_id = ? WHERE id = ?", testerBoard, feed.id)

        val logs = deliver(events)

        assertThat(notificationCount()).isZero()
        assertHiddenSkips(logs)
    }

    @Test
    @DisplayName("작성자가 테스터면 처리 전에 테스터만으로 바뀐 게시판의 피드 알림도 지금처럼 받는다")
    fun `테스터 작성자는 테스터만 게시판 알림을 받는다`() {
        markTester(author.id)
        val events = queuedEvents()
        setBoardVisibility(feed.board.id!!, "TESTER_ONLY")

        val logs = deliver(events)

        assertThat(notificationRows().map { it.type to it.receiverId })
            .containsExactly("FEED_LIKE" to author.id, "FEED_COMMENT" to author.id)
        assertThat(logs.pushedReceiverIds).containsOnly(author.id)
    }

    @Test
    @DisplayName("쓰기 때 테스터만 게시판이던 피드가 처리 전에 지워지면 쓰기 때 공개 상태로 판정해 일반 회원 작성자는 알림을 받지 않는다")
    fun `처리 전에 지워진 숨김 게시판 피드는 알림이 없다`() {
        val events = queuedEvents(writtenAs = ContentVisibility.TESTER_ONLY)
        jdbcTemplate.update("DELETE FROM feed WHERE id = ?", feed.id)

        val logs = deliver(events)

        assertThat(notificationCount()).isZero()
        assertHiddenSkips(logs)
    }

    @Test
    @DisplayName("쓰기 때 공개 게시판이던 피드가 처리 전에 지워지면 지금처럼 알림을 만든다")
    fun `처리 전에 지워진 공개 게시판 피드는 지금처럼 알림을 만든다`() {
        val events = queuedEvents()
        jdbcTemplate.update("DELETE FROM feed WHERE id = ?", feed.id)

        deliver(events)

        assertThat(notificationRows().map { it.type to it.receiverId })
            .containsExactly("FEED_LIKE" to author.id, "FEED_COMMENT" to author.id)
    }

    private fun queuedEvents(
        writtenAs: ContentVisibility = ContentVisibility.PUBLIC
    ): Pair<FeedLikedEvent, FeedCommentedEvent> =
        FeedLikedEvent(feed.id!!, author.id, actor.id, ACTOR_NICKNAME, writtenAs) to
            FeedCommentedEvent(
                feedId = feed.id!!,
                feedAuthorPk = author.id,
                commenterPk = actor.id,
                commenterNickname = ACTOR_NICKNAME,
                commentContent = "대기 중 댓글",
                contentVisibility = writtenAs
            )

    private fun deliver(events: Pair<FeedLikedEvent, FeedCommentedEvent>): CapturedNotificationLogs =
        CommunityNotificationLogs.during {
            notificationEventListener.handleFeedLikedEvent(events.first)
            notificationEventListener.handleFeedCommentedEvent(events.second)
        }

    private fun setBoardVisibility(boardId: Long, visibility: String) {
        jdbcTemplate.update("UPDATE board SET visibility = ? WHERE id = ?", visibility, boardId)
    }

    private fun assertHiddenSkips(logs: CapturedNotificationLogs) {
        assertThat(logs.pushedReceiverIds).isEmpty()
        assertThat(logs.errors).isEmpty()
        assertThat(logs.messages.filter { it.contains("reason=HIDDEN_CONTENT") }).hasSize(2)
    }
}
