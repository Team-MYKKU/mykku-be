package com.example.mykku.common.domain

import com.example.mykku.block.domain.entity.KeywordBlock
import com.example.mykku.block.domain.entity.MemberBlock
import com.example.mykku.notification.domain.entity.FcmToken
import com.example.mykku.notification.domain.entity.Notification
import com.example.mykku.notification.domain.entity.NotificationSetting
import com.example.mykku.notification.domain.vo.NotificationType
import com.example.mykku.report.domain.entity.Report
import com.example.mykku.report.domain.vo.ReportReason
import com.example.mykku.report.domain.vo.ReportTargetType
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("알림·차단·신고 영속 id 접근자 단위 테스트")
class PersistedIdNotificationBlockReportTest {

    @Test
    @DisplayName("저장 전(create) 알림·FCM 토큰·알림 설정·회원 차단·키워드 차단·신고의 requireId()는 IllegalStateException을 던진다")
    fun `requireId - 저장 전 객체는 IllegalStateException`() {
        listOf(
            {
                Notification.create(type = NotificationType.FEED_LIKE, senderId = 2L, receiverId = 1L, content = "알림")
                    .requireId()
            },
            { FcmToken.create(memberId = 1L, token = "token", deviceId = "device").requireId() },
            { NotificationSetting.create(memberId = 1L, notificationType = NotificationType.FEED_LIKE).requireId() },
            { MemberBlock.create(blockerId = 1L, blockedId = 2L).requireId() },
            { KeywordBlock.create(memberId = 1L, keyword = "키워드").requireId() },
            {
                Report.create(
                    reporterPk = 1L, targetType = ReportTargetType.FEED, targetId = 3L, targetMemberPk = 2L,
                    reason = ReportReason.ABUSE, detail = null
                ).requireId()
            }
        ).forEach { read ->
            assertThatThrownBy { read() }.isExactlyInstanceOf(IllegalStateException::class.java)
        }
    }
}
