package com.example.mykku.notification.application.usecase

import com.example.mykku.notification.application.dto.GetNotificationSettingsQuery
import com.example.mykku.notification.application.dto.NotificationSettingResult
import com.example.mykku.notification.application.dto.UpdateNotificationSettingCommand
import com.example.mykku.notification.application.port.output.NotificationSettingRepository
import com.example.mykku.notification.domain.entity.NotificationSetting
import com.example.mykku.notification.domain.vo.NotificationSettingId
import com.example.mykku.notification.domain.vo.NotificationType
import com.example.mykku.notification.domain.vo.NotificationType.FEED_COMMENT
import com.example.mykku.notification.domain.vo.NotificationType.FEED_LIKE
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("알림 설정 서비스 - 조회 보충·변경의 포트 호출 순서와 저장 인자 현재 동작 (READ-27 기준)")
class ManageNotificationSettingUseCaseImplTest {

    @Mock
    private lateinit var notificationSettingRepository: NotificationSettingRepository

    @InjectMocks
    private lateinit var service: ManageNotificationSettingUseCaseImpl

    @Test
    @DisplayName("설정이 없으면 선언 순서의 켜진 설정을 saveAll 한 번으로 저장하고 저장 결과 순서로 준다")
    fun `설정 없음 - 선언 순서의 켜진 설정을 한 번에 저장한다`() {
        stubExisting()
        whenever(notificationSettingRepository.saveAll(any())).thenAnswer { persisted(it.getArgument(0), 10L) }

        val result = service.getOrCreateSettings(GetNotificationSettingsQuery(MEMBER_ID))

        assertThat(savedAllInOrder()).containsExactly("null:7:FEED_LIKE:true", "null:7:FEED_COMMENT:true")
        assertThat(result).containsExactly(
            NotificationSettingResult(10L, FEED_LIKE, true),
            NotificationSettingResult(11L, FEED_COMMENT, true)
        )
    }

    @Test
    @DisplayName("일부만 있으면 빠진 타입만 선언 순서로 켜서 saveAll 한 번으로 저장하고 기존 행 뒤에 붙인다")
    fun `일부 누락 - 빠진 타입만 저장해 기존 행 뒤에 붙인다`() {
        stubExisting(stored(3L, FEED_COMMENT, false))
        whenever(notificationSettingRepository.saveAll(any())).thenAnswer { persisted(it.getArgument(0), 20L) }

        val result = service.getOrCreateSettings(GetNotificationSettingsQuery(MEMBER_ID))

        assertThat(savedAllInOrder()).containsExactly("null:7:FEED_LIKE:true")
        assertThat(result).containsExactly(
            NotificationSettingResult(3L, FEED_COMMENT, false),
            NotificationSettingResult(20L, FEED_LIKE, true)
        )
    }

    @Test
    @DisplayName("모든 타입이 있으면 saveAll을 부르지 않고 조회한 순서 그대로 준다")
    fun `전부 있음 - 저장하지 않는다`() {
        stubExisting(stored(5L, FEED_COMMENT, true), stored(4L, FEED_LIKE, false))

        val result = service.getOrCreateSettings(GetNotificationSettingsQuery(MEMBER_ID))

        inOrder(notificationSettingRepository) {
            verify(notificationSettingRepository).findAllByMemberId(MEMBER_ID)
        }
        verifyNoMoreInteractions(notificationSettingRepository)
        assertThat(result).containsExactly(
            NotificationSettingResult(5L, FEED_COMMENT, true),
            NotificationSettingResult(4L, FEED_LIKE, false)
        )
    }

    @Test
    @DisplayName("변경 - 저장된 설정이 있으면 그 설정의 값을 바꿔 save하고 새로 만들지 않는다")
    fun `변경 - 저장된 설정을 바꿔 저장한다`() {
        val existing = stored(8L, FEED_LIKE, true)
        whenever(notificationSettingRepository.findByMemberIdAndNotificationType(MEMBER_ID, FEED_LIKE))
            .thenReturn(existing)
        whenever(notificationSettingRepository.save(any())).thenAnswer { it.getArgument<NotificationSetting>(0) }

        val result = service.updateSetting(UpdateNotificationSettingCommand(MEMBER_ID, FEED_LIKE, false))

        assertThat(savedInOrder(FEED_LIKE)).containsExactly("8:7:FEED_LIKE:false")
        assertThat(result).isEqualTo(NotificationSettingResult(8L, FEED_LIKE, false))
    }

    @Test
    @DisplayName("변경 - 저장된 설정이 없으면 요청 값으로 새 설정을 만들어 save한다")
    fun `변경 - 없으면 요청 값으로 새로 만든다`() {
        whenever(notificationSettingRepository.findByMemberIdAndNotificationType(MEMBER_ID, FEED_COMMENT))
            .thenReturn(null)
        whenever(notificationSettingRepository.save(any())).thenAnswer {
            persisted(listOf(it.getArgument(0)), 30L).single()
        }

        val result = service.updateSetting(UpdateNotificationSettingCommand(MEMBER_ID, FEED_COMMENT, false))

        assertThat(savedInOrder(FEED_COMMENT)).containsExactly("null:7:FEED_COMMENT:false")
        assertThat(result).isEqualTo(NotificationSettingResult(30L, FEED_COMMENT, false))
    }

    private fun stubExisting(vararg settings: NotificationSetting) {
        whenever(notificationSettingRepository.findAllByMemberId(MEMBER_ID)).thenReturn(settings.toList())
    }

    private fun savedAllInOrder(): List<String> {
        val captor = argumentCaptor<List<NotificationSetting>>()
        inOrder(notificationSettingRepository) {
            verify(notificationSettingRepository).findAllByMemberId(MEMBER_ID)
            verify(notificationSettingRepository).saveAll(captor.capture())
        }
        verifyNoMoreInteractions(notificationSettingRepository)
        return captor.firstValue.map(::describe)
    }

    private fun savedInOrder(type: NotificationType): List<String> {
        val captor = argumentCaptor<NotificationSetting>()
        inOrder(notificationSettingRepository) {
            verify(notificationSettingRepository).findByMemberIdAndNotificationType(MEMBER_ID, type)
            verify(notificationSettingRepository).save(captor.capture())
        }
        verifyNoMoreInteractions(notificationSettingRepository)
        return captor.allValues.map(::describe)
    }

    private fun describe(setting: NotificationSetting): String =
        "${setting.id?.value}:${setting.memberId}:${setting.notificationType}:${setting.isEnabled}"

    private fun persisted(settings: List<NotificationSetting>, firstId: Long): List<NotificationSetting> =
        settings.mapIndexed { index, setting -> stored(firstId + index, setting.notificationType, setting.isEnabled) }

    private fun stored(id: Long, type: NotificationType, isEnabled: Boolean): NotificationSetting =
        NotificationSetting.reconstitute(NotificationSettingId.of(id), MEMBER_ID, type, isEnabled, TIME, TIME)

    companion object {
        private const val MEMBER_ID = 7L
        private val TIME: LocalDateTime = LocalDateTime.of(2026, 12, 18, 10, 0)
    }
}
