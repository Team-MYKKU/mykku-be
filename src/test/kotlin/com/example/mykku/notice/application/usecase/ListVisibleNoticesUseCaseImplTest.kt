package com.example.mykku.notice.application.usecase

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.notice.application.dto.ListVisibleNoticesQuery
import com.example.mykku.notice.application.dto.NoticeSummaryResult
import com.example.mykku.notice.application.dto.PagedNoticesResult
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.CREATED_AT
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.INSTANT
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.KST_MICROS
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.NOTICE_ID
import com.example.mykku.notice.domain.vo.NoticeStatus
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
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest

@ExtendWith(MockitoExtension::class)
@DisplayName("앱 공지 목록 UseCase 단위 테스트")
class ListVisibleNoticesUseCaseImplTest {

    @Mock
    private lateinit var noticeRepository: NoticeRepository

    @Test
    @DisplayName("KST 마이크로초 지금 시각(시계 한 번)과 받은 쪽 요청으로 보이는 공지를 읽고, 항목과 쪽 정보를 그대로 담는다")
    fun `보이는 공지 쪽`() {
        val clock = TickingClock(INSTANT)
        whenever(noticeRepository.findVisible(KST_MICROS, PAGEABLE)).thenReturn(PageImpl(SUMMARIES, PAGEABLE, 5))

        val result = ListVisibleNoticesUseCaseImpl(clock, noticeRepository).execute(GENERAL_QUERY)

        assertThat(result).isEqualTo(
            PagedNoticesResult(SUMMARIES, page = 1, size = 2, totalElements = 5, totalPages = 3, isLast = false)
        )
        assertThat(clock.reads).isEqualTo(1)
        verify(noticeRepository).findVisible(KST_MICROS, PAGEABLE)
        verifyNoMoreInteractions(noticeRepository)
    }

    @Test
    @DisplayName("보이는 공지가 없으면 빈 항목에 전체 수 0·쪽 수 0이고 마지막 쪽이다")
    fun `빈 목록`() {
        val first = PageRequest.of(0, 20)
        whenever(noticeRepository.findVisible(KST_MICROS, first)).thenReturn(PageImpl(emptyList(), first, 0))

        val result = ListVisibleNoticesUseCaseImpl(TickingClock(INSTANT), noticeRepository)
            .execute(ListVisibleNoticesQuery(first, ViewerScope.GENERAL))

        assertThat(result).isEqualTo(
            PagedNoticesResult(emptyList(), page = 0, size = 20, totalElements = 0, totalPages = 0, isLast = true)
        )
    }

    @Test
    @DisplayName("테스터 범위는 테스터 목록 쿼리로 읽는다")
    fun `테스터 범위 목록`() {
        whenever(noticeRepository.findVisibleToTesters(KST_MICROS, PAGEABLE))
            .thenReturn(PageImpl(SUMMARIES, PAGEABLE, 5))

        val result = ListVisibleNoticesUseCaseImpl(TickingClock(INSTANT), noticeRepository)
            .execute(ListVisibleNoticesQuery(PAGEABLE, ViewerScope.TESTER))

        assertThat(result.content).isEqualTo(SUMMARIES)
        verify(noticeRepository).findVisibleToTesters(KST_MICROS, PAGEABLE)
        verifyNoMoreInteractions(noticeRepository)
    }

    @Test
    @DisplayName("어드민 범위로 부르면 공지를 읽기 전에 IllegalStateException이다(앱 전용 포트)")
    fun `어드민 범위는 거부`() {
        val useCase = ListVisibleNoticesUseCaseImpl(TickingClock(INSTANT), noticeRepository)

        val query = ListVisibleNoticesQuery(PAGEABLE, ViewerScope.ADMIN)

        assertThrows<IllegalStateException> { useCase.execute(query) }

        verifyNoMoreInteractions(noticeRepository)
    }

    @Test
    @DisplayName("JVM 기본 시간대가 UTC여도 가시성 기준 시각은 KST 값이다")
    fun `JVM UTC에서도 KST`() {
        whenever(noticeRepository.findVisible(KST_MICROS, PAGEABLE)).thenReturn(PageImpl(SUMMARIES, PAGEABLE, 5))
        val useCase = ListVisibleNoticesUseCaseImpl(TickingClock(INSTANT), noticeRepository)

        val result = DefaultTimeZone.with("UTC") { useCase.execute(GENERAL_QUERY) }

        assertThat(result.content).isEqualTo(SUMMARIES)
        verify(noticeRepository).findVisible(KST_MICROS, PAGEABLE)
    }

    private companion object {
        val PAGEABLE: PageRequest = PageRequest.of(1, 2)
        val GENERAL_QUERY = ListVisibleNoticesQuery(PAGEABLE, ViewerScope.GENERAL)
        val SUMMARIES = listOf(
            NoticeSummaryResult(NOTICE_ID, "고정 공지", true, CREATED_AT),
            NoticeSummaryResult(NOTICE_ID - 1, "일반 공지", false, CREATED_AT.minusDays(1))
        )
    }
}
