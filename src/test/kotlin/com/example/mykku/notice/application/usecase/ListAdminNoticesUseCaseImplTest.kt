package com.example.mykku.notice.application.usecase

import com.example.mykku.notice.application.dto.AdminNoticePageResult
import com.example.mykku.notice.application.dto.AdminNoticeSummaryResult
import com.example.mykku.notice.application.dto.ListAdminNoticesQuery
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.CREATED_AT
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.INSTANT
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.KST_MICROS
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.NOTICE_ID
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.stored
import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.util.DefaultTimeZone
import com.example.mykku.util.TickingClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("어드민 공지 목록 UseCase 단위 테스트")
class ListAdminNoticesUseCaseImplTest {

    @Mock
    private lateinit var noticeRepository: NoticeRepository

    @Test
    @DisplayName("받은 쪽 정보로 목록을 그대로 나눠 담고(본문 없음), 보이는 고정 수는 KST 마이크로초 지금 시각(시계 한 번)으로 센다")
    fun `목록과 보이는 고정 수`() {
        val clock = TickingClock(INSTANT)
        val notices = listOf(stored(status = NoticeStatus.DRAFT, publishedAt = null), stored())
        whenever(noticeRepository.findAllForAdmin(PAGEABLE)).thenReturn(PageImpl(notices, PAGEABLE, 5))
        whenever(noticeRepository.countVisiblePinned(KST_MICROS)).thenReturn(4)

        val result = ListAdminNoticesUseCaseImpl(clock, noticeRepository).execute(ListAdminNoticesQuery(PAGEABLE))

        assertThat(result.notices.content)
            .containsExactly(summary(NoticeStatus.DRAFT, null), summary(NoticeStatus.PUBLISHED, CREATED_AT))
        assertThat(result.notices.copy(content = emptyList())).isEqualTo(
            AdminNoticePageResult(emptyList(), page = 1, size = 2, totalElements = 5, totalPages = 3, isLast = false)
        )
        assertThat(result.visiblePinnedCount).isEqualTo(4)
        assertThat(clock.reads).isEqualTo(1)
    }

    @Test
    @DisplayName("JVM 기본 시간대가 UTC여도 보이는 고정 수의 기준 시각은 KST 값이다")
    fun `JVM UTC에서도 KST`() {
        whenever(noticeRepository.findAllForAdmin(PAGEABLE)).thenReturn(PageImpl(emptyList(), PAGEABLE, 0))
        whenever(noticeRepository.countVisiblePinned(KST_MICROS)).thenReturn(4)
        val useCase = ListAdminNoticesUseCaseImpl(TickingClock(INSTANT), noticeRepository)

        val result = DefaultTimeZone.with("UTC") { useCase.execute(ListAdminNoticesQuery(PAGEABLE)) }

        assertThat(result.notices.content).isEmpty()
        assertThat(result.visiblePinnedCount).isEqualTo(4)
        verify(noticeRepository).countVisiblePinned(KST_MICROS)
    }

    private fun summary(status: NoticeStatus, publishedAt: LocalDateTime?) =
        AdminNoticeSummaryResult(NOTICE_ID, "제목", status, true, publishedAt, CREATED_AT)

    private companion object {
        val PAGEABLE: PageRequest = PageRequest.of(1, 2)
    }
}
