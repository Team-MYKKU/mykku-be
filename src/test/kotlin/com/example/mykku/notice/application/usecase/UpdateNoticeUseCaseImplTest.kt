package com.example.mykku.notice.application.usecase

import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.application.dto.UpdateNoticeCommand
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.ID
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.INSTANT
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.KST_MICROS
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.NOTICE_ID
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.stored
import com.example.mykku.notice.exception.NoticeErrorCode
import com.example.mykku.notice.exception.NoticeException
import com.example.mykku.util.DefaultTimeZone
import com.example.mykku.util.TickingClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@DisplayName("공지 수정 UseCase 단위 테스트")
class UpdateNoticeUseCaseImplTest {

    @Mock
    private lateinit var noticeRepository: NoticeRepository

    @Test
    @DisplayName("제목·본문·고정과 KST 마이크로초 지금 시각(시계 한 번)으로 수정하고, 수정 뒤 다시 읽은 공지를 돌려준다")
    fun `수정 뒤 다시 읽기`() {
        val clock = TickingClock(INSTANT)
        whenever(noticeRepository.updateContent(ID, "새 제목", "새 본문", false, KST_MICROS)).thenReturn(1)
        whenever(noticeRepository.findById(ID)).thenReturn(stored())

        val result = UpdateNoticeUseCaseImpl(clock, noticeRepository).execute(command())

        assertThat(result).isEqualTo(AdminNoticeResult.from(stored()))
        assertThat(clock.reads).isEqualTo(1)
        verify(noticeRepository).updateContent(ID, "새 제목", "새 본문", false, KST_MICROS)
    }

    @Test
    @DisplayName("JVM 기본 시간대가 UTC여도 수정 시각은 KST 값이다")
    fun `JVM UTC에서도 KST`() {
        whenever(noticeRepository.updateContent(ID, "새 제목", "새 본문", false, KST_MICROS)).thenReturn(1)
        whenever(noticeRepository.findById(ID)).thenReturn(stored())

        DefaultTimeZone.with("UTC") { execute() }

        verify(noticeRepository).updateContent(ID, "새 제목", "새 본문", false, KST_MICROS)
    }

    @Test
    @DisplayName("영향 행이 0이면(없는 id·이미 삭제) NT001이고 다시 읽지 않는다")
    fun `영향 행 0이면 NT001`() {
        whenever(noticeRepository.updateContent(ID, "새 제목", "새 본문", false, KST_MICROS)).thenReturn(0)

        val exception = assertThrows<NoticeException> { execute() }

        assertThat(exception.errorCode).isEqualTo(NoticeErrorCode.NOTICE_NOT_FOUND)
        verify(noticeRepository).updateContent(ID, "새 제목", "새 본문", false, KST_MICROS)
        verifyNoMoreInteractions(noticeRepository)
    }

    @Test
    @DisplayName("수정한 뒤 다시 읽기가 비어 있어도(그 사이 삭제) 500이 아니라 NT001이다")
    fun `다시 읽기가 비면 NT001`() {
        whenever(noticeRepository.updateContent(ID, "새 제목", "새 본문", false, KST_MICROS)).thenReturn(1)
        whenever(noticeRepository.findById(ID)).thenReturn(null)

        val exception = assertThrows<NoticeException> { execute() }

        assertThat(exception.errorCode).isEqualTo(NoticeErrorCode.NOTICE_NOT_FOUND)
    }

    private fun execute() = UpdateNoticeUseCaseImpl(TickingClock(INSTANT), noticeRepository).execute(command())

    private fun command() = UpdateNoticeCommand(NOTICE_ID, "새 제목", "새 본문", isPinned = false)
}
