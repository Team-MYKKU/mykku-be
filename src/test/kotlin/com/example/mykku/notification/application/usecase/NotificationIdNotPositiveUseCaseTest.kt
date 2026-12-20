package com.example.mykku.notification.application.usecase

import com.example.mykku.notification.application.dto.DeleteNotificationCommand
import com.example.mykku.notification.application.dto.MarkAsReadCommand
import com.example.mykku.notification.application.port.output.NotificationRepository
import com.example.mykku.notification.exception.NotificationErrorCode
import com.example.mykku.notification.exception.NotificationException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions

@DisplayName("알림 읽음·삭제 - 0 이하 알림 ID는 알림을 조회하지 않고 NF001이다 (BUG-33)")
class NotificationIdNotPositiveUseCaseTest {

    private val notificationRepository: NotificationRepository = mock()

    @ParameterizedTest
    @ValueSource(longs = [0L, -1L])
    fun `읽음 처리`(notificationId: Long) {
        val useCase = MarkNotificationReadUseCaseImpl(notificationRepository)

        val exception = assertThrows<NotificationException> {
            useCase.markAsRead(MarkAsReadCommand(notificationId, MEMBER_PK))
        }

        assertThat(exception.errorCode).isEqualTo(NotificationErrorCode.NOTIFICATION_NOT_FOUND)
        verifyNoInteractions(notificationRepository)
    }

    @ParameterizedTest
    @ValueSource(longs = [0L, -1L])
    fun `삭제`(notificationId: Long) {
        val useCase = DeleteNotificationUseCaseImpl(notificationRepository)

        val exception = assertThrows<NotificationException> {
            useCase.deleteNotification(DeleteNotificationCommand(notificationId, MEMBER_PK))
        }

        assertThat(exception.errorCode).isEqualTo(NotificationErrorCode.NOTIFICATION_NOT_FOUND)
        verifyNoInteractions(notificationRepository)
    }

    private companion object {
        const val MEMBER_PK = 7L
    }
}
