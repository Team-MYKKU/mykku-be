package com.example.mykku.notification.adapter.input.web

import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.support.CommunityApi
import com.example.mykku.notification.support.CommunityNotificationControllerTestSupport
import com.example.mykku.notification.support.CommunityNotificationLogs
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("숨김 게시판 피드의 알림 - 받는 회원(피드 작성자)이 그 피드를 볼 수 있을 때만 만든다(N1, D8)")
class FeedNotificationVisibilityControllerTest : CommunityNotificationControllerTestSupport() {

    private lateinit var tester: MemberJpaEntity
    private lateinit var testerAuthor: MemberJpaEntity
    private lateinit var generalFeed: FeedJpaEntity
    private lateinit var testerFeed: FeedJpaEntity

    @BeforeEach
    fun seed() {
        tester = saveMember("cntester", "테스터덕후")
        testerAuthor = saveMember("cntesterauthor", "테스터작성")
        markTester(tester.id)
        markTester(testerAuthor.id)
        val board = createAndSaveBoard(title = "테스터 게시판")
        generalFeed = feedJpaRepository.save(
            FeedJpaEntity(title = "일반 글", content = "본문", board = board, member = author)
        )
        testerFeed = feedJpaRepository.save(
            FeedJpaEntity(title = "테스터 글", content = "본문", board = board, member = testerAuthor)
        )
        jdbcTemplate.update("UPDATE board SET visibility = 'TESTER_ONLY' WHERE id = ?", board.id)
    }

    @Test
    @DisplayName("테스터가 일반 회원의 숨김 게시판 글에 좋아요·댓글을 해도 그 회원은 알림·푸시를 받지 않고, 사유를 로그에 남긴다")
    fun `볼 수 없는 작성자에게는 알림이 없다`() {
        val logs = CommunityNotificationLogs.during {
            assertThat(CommunityApi.likeFeed(token(tester), generalFeed.id!!).statusCode).isEqualTo(200)
            assertThat(CommunityApi.comment(token(tester), generalFeed.id!!, "테스트 댓글").statusCode).isEqualTo(200)
        }

        assertThat(notificationCount()).isZero()
        assertThat(logs.pushedReceiverIds).isEmpty()
        assertThat(logs.errors).isEmpty()
        assertThat(logs.messages.filter { it.contains("reason=HIDDEN_CONTENT") }).hasSize(2)
    }

    @Test
    @DisplayName("테스터가 다른 테스터의 테스터만 게시판 글에 좋아요·댓글을 하면 지금처럼 알림 두 건을 만든다")
    fun `볼 수 있는 작성자에게는 알림이 간다`() {
        val logs = CommunityNotificationLogs.during {
            assertThat(CommunityApi.likeFeed(token(tester), testerFeed.id!!).statusCode).isEqualTo(200)
            assertThat(CommunityApi.comment(token(tester), testerFeed.id!!, "테스트 댓글").statusCode).isEqualTo(200)
        }

        assertThat(notificationRows().map { it.type to it.receiverId })
            .containsExactly("FEED_LIKE" to testerAuthor.id, "FEED_COMMENT" to testerAuthor.id)
        assertThat(logs.pushedReceiverIds).containsOnly(testerAuthor.id)
    }

    @Test
    @DisplayName("공개 게시판 글은 지금처럼 알림을 만든다(받는 회원 조회가 늘지 않는 것은 리스너 문장 수 고정값이 본다)")
    fun `공개 게시판 글은 지금처럼`() {
        CommunityApi.likeFeed(token(actor), feed.id!!).then().statusCode(200)

        assertThat(notificationRows().map { it.type to it.receiverId }).containsExactly("FEED_LIKE" to author.id)
    }
}
