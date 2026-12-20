package com.example.mykku.notification.adapter.output.event

import com.example.mykku.BaseControllerTest
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.notification.support.CommunityApi
import com.example.mykku.notification.support.CommunityNotificationLogs
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("커뮤니티 알림 기본값 - 설정 없이 뜬 서버는 꺼져 있고 허용 목록이 비어 좋아요 뒤에도 알림·푸시가 없다 (명세 D18)")
class CommunityNotificationDefaultOffTest : BaseControllerTest() {

    @Autowired
    private lateinit var communityNotificationProperties: CommunityNotificationProperties

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `주입된 설정은 기본값과 같은 꺼짐이고 받는 회원 허용 목록이 비어 있다`() {
        assertThat(communityNotificationProperties.enabled)
            .isEqualTo(CommunityNotificationProperties().enabled)
            .isFalse()
        assertThat(communityNotificationProperties.receiverAllowlist).isEmpty()
    }

    @Test
    fun `기본값에서는 다른 회원이 피드에 좋아요를 눌러도 알림과 푸시가 없다`() {
        val author = createAndSaveMember(memberId = "offauthor", email = "offauthor@example.com", socialId = "oa")
        val liker = createAndSaveMember(memberId = "offliker", email = "offliker@example.com", socialId = "ol")
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "기본값 피드", content = "내용", board = createAndSaveBoard(), member = author)
        )

        val logs = CommunityNotificationLogs.during {
            assertThat(CommunityApi.likeFeed(getBearerToken(liker.id), feed.id!!).statusCode).isEqualTo(200)
        }

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notification", Int::class.java)).isZero()
        assertThat(logs.pushedReceiverIds).isEmpty()
        assertThat(logs.errors).isEmpty()
    }
}
