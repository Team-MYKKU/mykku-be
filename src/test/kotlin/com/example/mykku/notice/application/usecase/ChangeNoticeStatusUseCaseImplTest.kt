package com.example.mykku.notice.application.usecase

import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.application.dto.ChangeNoticeStatusCommand
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.ID
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.INSTANT
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.KST_MICROS
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.NOTICE_ID
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.stored
import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.notice.exception.NoticeErrorCode
import com.example.mykku.notice.exception.NoticeException
import com.example.mykku.util.DefaultTimeZone
import com.example.mykku.util.TickingClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@DisplayName("공지 게시 상태 전환 UseCase 단위 테스트")
class ChangeNoticeStatusUseCaseImplTest {

    @Mock
    private lateinit var noticeRepository: NoticeRepository

    @Test
    @DisplayName("PUBLISHED를 요청하면 게시 쿼리만 KST 마이크로초 지금 시각(시계 한 번)으로 부르고 다시 읽은 공지를 돌려준다")
    fun `게시 요청은 publish`() {
        val clock = TickingClock(INSTANT)
        whenever(noticeRepository.publish(ID, KST_MICROS)).thenReturn(1)
        whenever(noticeRepository.findById(ID)).thenReturn(stored())

        val result = ChangeNoticeStatusUseCaseImpl(clock, noticeRepository).execute(command(NoticeStatus.PUBLISHED))

        assertThat(result).isEqualTo(AdminNoticeResult.from(stored()))
        assertThat(clock.reads).isEqualTo(1)
        verify(noticeRepository).publish(ID, KST_MICROS)
        verify(noticeRepository).findById(ID)
        verifyNoMoreInteractions(noticeRepository)
    }

    @Test
    @DisplayName("DRAFT를 요청하면 비공개 쿼리만 부른다(게시 시각은 SQL이 건드리지 않는다)")
    fun `비공개 요청은 unpublish`() {
        val draft = stored(status = NoticeStatus.DRAFT)
        whenever(noticeRepository.unpublish(ID, KST_MICROS)).thenReturn(1)
        whenever(noticeRepository.findById(ID)).thenReturn(draft)

        val result = execute(NoticeStatus.DRAFT)

        assertThat(result).isEqualTo(AdminNoticeResult.from(draft))
        verify(noticeRepository).unpublish(ID, KST_MICROS)
        verify(noticeRepository).findById(ID)
        verifyNoMoreInteractions(noticeRepository)
    }

    @Test
    @DisplayName("JVM 기본 시간대가 UTC여도 게시 시각 후보는 KST 값이다")
    fun `JVM UTC에서도 KST`() {
        whenever(noticeRepository.publish(ID, KST_MICROS)).thenReturn(1)
        whenever(noticeRepository.findById(ID)).thenReturn(stored())

        DefaultTimeZone.with("UTC") { execute(NoticeStatus.PUBLISHED) }

        verify(noticeRepository).publish(ID, KST_MICROS)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(NoticeStatus::class)
    @DisplayName("영향 행이 0이면(없는 id·이미 삭제) NT001이고 다시 읽지 않는다")
    fun `영향 행 0이면 NT001`(status: NoticeStatus) {
        when (status) {
            NoticeStatus.PUBLISHED -> whenever(noticeRepository.publish(ID, KST_MICROS)).thenReturn(0)
            NoticeStatus.DRAFT -> whenever(noticeRepository.unpublish(ID, KST_MICROS)).thenReturn(0)
            NoticeStatus.TESTER_ONLY -> whenever(noticeRepository.shareWithTesters(ID, KST_MICROS)).thenReturn(0)
        }

        val exception = assertThrows<NoticeException> { execute(status) }

        assertThat(exception.errorCode).isEqualTo(NoticeErrorCode.NOTICE_NOT_FOUND)
        verify(noticeRepository, never()).findById(ID)
    }

    @Test
    @DisplayName("전환한 뒤 다시 읽기가 비어 있어도(그 사이 삭제) NT001이다")
    fun `다시 읽기가 비면 NT001`() {
        whenever(noticeRepository.publish(ID, KST_MICROS)).thenReturn(1)
        whenever(noticeRepository.findById(ID)).thenReturn(null)

        val exception = assertThrows<NoticeException> { execute(NoticeStatus.PUBLISHED) }

        assertThat(exception.errorCode).isEqualTo(NoticeErrorCode.NOTICE_NOT_FOUND)
    }

    @Test
    @DisplayName("TESTER_ONLY를 요청하면 테스터 공유 쿼리만 부르고 다시 읽은 공지를 돌려준다(게시 시각은 건드리지 않는다)")
    fun `테스터만 요청은 shareWithTesters`() {
        whenever(noticeRepository.shareWithTesters(ID, KST_MICROS)).thenReturn(1)
        whenever(noticeRepository.findById(ID)).thenReturn(stored(status = NoticeStatus.TESTER_ONLY))

        val result = execute(NoticeStatus.TESTER_ONLY)

        assertThat(result.status).isEqualTo(NoticeStatus.TESTER_ONLY)
        verify(noticeRepository).shareWithTesters(ID, KST_MICROS)
        verify(noticeRepository).findById(ID)
        verifyNoMoreInteractions(noticeRepository)
    }

    private fun execute(status: NoticeStatus) =
        ChangeNoticeStatusUseCaseImpl(TickingClock(INSTANT), noticeRepository).execute(command(status))

    private fun command(status: NoticeStatus) = ChangeNoticeStatusCommand(NOTICE_ID, status)
}
