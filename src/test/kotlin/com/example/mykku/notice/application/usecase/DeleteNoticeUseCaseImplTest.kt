package com.example.mykku.notice.application.usecase

import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.ID
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.NOTICE_ID
import com.example.mykku.notice.exception.NoticeErrorCode
import com.example.mykku.notice.exception.NoticeException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@DisplayName("공지 삭제 UseCase 단위 테스트")
class DeleteNoticeUseCaseImplTest {

    @Mock
    private lateinit var noticeRepository: NoticeRepository

    @Test
    @DisplayName("한 행을 지우면 끝난다")
    fun `삭제`() {
        whenever(noticeRepository.deleteById(ID)).thenReturn(1)

        assertDoesNotThrow { DeleteNoticeUseCaseImpl(noticeRepository).execute(NOTICE_ID) }

        verify(noticeRepository).deleteById(ID)
    }

    @Test
    @DisplayName("지운 행이 0이면(없는 id·이미 삭제) NT001이다")
    fun `영향 행 0이면 NT001`() {
        whenever(noticeRepository.deleteById(ID)).thenReturn(0)

        val exception = assertThrows<NoticeException> { DeleteNoticeUseCaseImpl(noticeRepository).execute(NOTICE_ID) }

        assertThat(exception.errorCode).isEqualTo(NoticeErrorCode.NOTICE_NOT_FOUND)
    }
}
