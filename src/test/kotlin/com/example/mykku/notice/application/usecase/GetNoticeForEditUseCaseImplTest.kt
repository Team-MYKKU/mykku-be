package com.example.mykku.notice.application.usecase

import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.ID
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.NOTICE_ID
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.stored
import com.example.mykku.notice.exception.NoticeErrorCode
import com.example.mykku.notice.exception.NoticeException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@DisplayName("어드민 공지 수정 화면 조회 UseCase 단위 테스트")
class GetNoticeForEditUseCaseImplTest {

    @Mock
    private lateinit var noticeRepository: NoticeRepository

    @Test
    @DisplayName("공지가 있으면 상태·게시 시각·수정 시각까지 그대로 돌려준다")
    fun `공지가 있으면 결과`() {
        whenever(noticeRepository.findById(ID)).thenReturn(stored())

        val result = GetNoticeForEditUseCaseImpl(noticeRepository).execute(NOTICE_ID)

        assertThat(result).isEqualTo(AdminNoticeResult.from(stored()))
    }

    @Test
    @DisplayName("없으면 NT001이다")
    fun `없으면 NT001`() {
        whenever(noticeRepository.findById(ID)).thenReturn(null)
        val useCase = GetNoticeForEditUseCaseImpl(noticeRepository)

        val exception = assertThrows<NoticeException> { useCase.execute(NOTICE_ID) }

        assertThat(exception.errorCode).isEqualTo(NoticeErrorCode.NOTICE_NOT_FOUND)
    }
}
