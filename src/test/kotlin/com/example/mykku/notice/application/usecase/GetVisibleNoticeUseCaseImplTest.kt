package com.example.mykku.notice.application.usecase

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.notice.application.dto.GetVisibleNoticeQuery
import com.example.mykku.notice.application.dto.NoticeDetailResult
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.CREATED_AT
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
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@DisplayName("앱 공지 상세 UseCase 단위 테스트")
class GetVisibleNoticeUseCaseImplTest {

    @Mock
    private lateinit var noticeRepository: NoticeRepository

    @Test
    @DisplayName("KST 마이크로초 지금 시각(시계 한 번)으로 보이는 공지만 읽고 id·제목·본문·고정·게시 시각을 돌려준다")
    fun `보이는 공지 상세`() {
        val clock = TickingClock(INSTANT)
        whenever(noticeRepository.findVisibleById(ID, KST_MICROS)).thenReturn(stored())

        val result = GetVisibleNoticeUseCaseImpl(clock, noticeRepository).execute(GENERAL_QUERY)

        assertThat(result).isEqualTo(NoticeDetailResult(NOTICE_ID, "제목", "본문", true, CREATED_AT))
        assertThat(clock.reads).isEqualTo(1)
        verify(noticeRepository).findVisibleById(ID, KST_MICROS)
        verifyNoMoreInteractions(noticeRepository)
    }

    @Test
    @DisplayName("보이는 공지가 없으면(없는 id·비공개·게시 전·삭제를 가리지 않고) NT001이다")
    fun `보이지 않으면 NT001`() {
        whenever(noticeRepository.findVisibleById(ID, KST_MICROS)).thenReturn(null)
        val useCase = GetVisibleNoticeUseCaseImpl(TickingClock(INSTANT), noticeRepository)

        val exception = assertThrows<NoticeException> { useCase.execute(GENERAL_QUERY) }

        assertThat(exception.errorCode).isEqualTo(NoticeErrorCode.NOTICE_NOT_FOUND)
        verify(noticeRepository).findVisibleById(ID, KST_MICROS)
        verifyNoMoreInteractions(noticeRepository)
    }

    @Test
    @DisplayName("저장소가 게시 시각 없는 공지를 보이는 공지로 돌려주면 IllegalStateException이다(BaseException 아님, 응답은 500 C402)")
    fun `게시 시각 없는 공지는 불변식 위반`() {
        whenever(noticeRepository.findVisibleById(ID, KST_MICROS)).thenReturn(stored(publishedAt = null))
        val useCase = GetVisibleNoticeUseCaseImpl(TickingClock(INSTANT), noticeRepository)

        assertThrows<IllegalStateException> { useCase.execute(GENERAL_QUERY) }
    }

    @Test
    @DisplayName("테스터 범위는 테스터 상세 쿼리로 읽고, 게시한 적 없는 테스터만 공지의 게시 시각은 작성 시각이다")
    fun `테스터 범위 상세`() {
        val never = stored(status = NoticeStatus.TESTER_ONLY, publishedAt = null)
        whenever(noticeRepository.findVisibleToTestersById(ID, KST_MICROS)).thenReturn(never)
        val useCase = GetVisibleNoticeUseCaseImpl(TickingClock(INSTANT), noticeRepository)

        val result = useCase.execute(GetVisibleNoticeQuery(NOTICE_ID, ViewerScope.TESTER))

        assertThat(result.publishedAt).isEqualTo(CREATED_AT)
        verify(noticeRepository).findVisibleToTestersById(ID, KST_MICROS)
        verifyNoMoreInteractions(noticeRepository)
    }

    @Test
    @DisplayName("공개했던 테스터만 공지는 처음 공개한 시각을 그대로 보인다")
    fun `공개했던 테스터만 공지`() {
        val shared = stored(status = NoticeStatus.TESTER_ONLY, publishedAt = KST_MICROS)
        whenever(noticeRepository.findVisibleToTestersById(ID, KST_MICROS)).thenReturn(shared)
        val useCase = GetVisibleNoticeUseCaseImpl(TickingClock(INSTANT), noticeRepository)

        val result = useCase.execute(GetVisibleNoticeQuery(NOTICE_ID, ViewerScope.TESTER))

        assertThat(result.publishedAt).isEqualTo(KST_MICROS)
    }

    @Test
    @DisplayName("어드민 범위로 부르면 공지를 읽기 전에 IllegalStateException이다(앱 전용 포트)")
    fun `어드민 범위는 거부`() {
        val useCase = GetVisibleNoticeUseCaseImpl(TickingClock(INSTANT), noticeRepository)

        val query = GetVisibleNoticeQuery(NOTICE_ID, ViewerScope.ADMIN)

        assertThrows<IllegalStateException> { useCase.execute(query) }

        verifyNoMoreInteractions(noticeRepository)
    }

    @Test
    @DisplayName("JVM 기본 시간대가 UTC여도 가시성 기준 시각은 KST 값이다")
    fun `JVM UTC에서도 KST`() {
        whenever(noticeRepository.findVisibleById(ID, KST_MICROS)).thenReturn(stored())
        val useCase = GetVisibleNoticeUseCaseImpl(TickingClock(INSTANT), noticeRepository)

        val result = DefaultTimeZone.with("UTC") { useCase.execute(GENERAL_QUERY) }

        assertThat(result.id).isEqualTo(NOTICE_ID)
        verify(noticeRepository).findVisibleById(ID, KST_MICROS)
    }

    private companion object {
        val GENERAL_QUERY = GetVisibleNoticeQuery(NOTICE_ID, ViewerScope.GENERAL)
    }
}
