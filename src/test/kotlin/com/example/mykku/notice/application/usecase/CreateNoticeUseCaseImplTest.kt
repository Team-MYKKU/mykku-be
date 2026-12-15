package com.example.mykku.notice.application.usecase

import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.application.dto.CreateNoticeCommand
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.INSTANT
import com.example.mykku.notice.application.usecase.NoticeUseCaseFixtures.KST_MICROS
import com.example.mykku.notice.domain.entity.Notice
import com.example.mykku.notice.domain.vo.NoticeId
import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.util.DefaultTimeZone
import com.example.mykku.util.TickingClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@DisplayName("공지 작성 UseCase 단위 테스트")
class CreateNoticeUseCaseImplTest {

    @Mock
    private lateinit var noticeRepository: NoticeRepository

    @Test
    @DisplayName("게시로 만들면 시계를 한 번만 읽어 KST로 바꾸고 마이크로초로 자른 시각을 게시 시각으로 저장한다")
    fun `게시로 작성 - 시계 한 번, KST, 마이크로초`() {
        val clock = TickingClock(INSTANT)

        val saved = create(clock, NoticeStatus.PUBLISHED)

        assertThat(clock.reads).isEqualTo(1)
        assertThat(saved.publishedAt).isEqualTo(KST_MICROS)
        assertThat(saved.status).isEqualTo(NoticeStatus.PUBLISHED)
        assertThat(listOf(saved.title, saved.content)).containsExactly("점검 안내", "본문")
        assertThat(saved.isPinned).isTrue()
    }

    @Test
    @DisplayName("비공개로 만들면 게시 시각 없이 저장한다")
    fun `비공개로 작성 - 게시 시각 없음`() {
        val saved = create(TickingClock(INSTANT), NoticeStatus.DRAFT)

        assertThat(saved.status).isEqualTo(NoticeStatus.DRAFT)
        assertThat(saved.publishedAt).isNull()
    }

    @ParameterizedTest(name = "{displayName} [JVM {0}]")
    @ValueSource(strings = ["UTC", "America/Los_Angeles", "Asia/Seoul"])
    @DisplayName("JVM 기본 시간대와 무관하게 게시 시각은 KST 값이다")
    fun `JVM 시간대와 무관한 KST`(zone: String) {
        val saved = DefaultTimeZone.with(zone) { create(TickingClock(INSTANT), NoticeStatus.PUBLISHED) }

        assertThat(saved.publishedAt).isEqualTo(KST_MICROS)
    }

    @Test
    @DisplayName("결과는 저장소가 돌려준 공지(id·작성 시각 포함)를 그대로 옮긴다")
    fun `결과는 저장 결과`() {
        whenever(noticeRepository.save(any())).thenAnswer { withId(it.getArgument(0)) }

        val useCase = CreateNoticeUseCaseImpl(TickingClock(INSTANT), noticeRepository)

        val result = useCase.execute(command(NoticeStatus.DRAFT))

        val expected = withId(Notice.create("점검 안내", "본문", true, NoticeStatus.DRAFT, KST_MICROS))
        assertThat(result).isEqualTo(AdminNoticeResult.from(expected))
        assertThat(result.id).isEqualTo(SAVED_ID)
    }

    private fun create(clock: TickingClock, status: NoticeStatus): Notice {
        whenever(noticeRepository.save(any())).thenAnswer { withId(it.getArgument(0)) }
        CreateNoticeUseCaseImpl(clock, noticeRepository).execute(command(status))
        val captor = argumentCaptor<Notice>()
        verify(noticeRepository).save(captor.capture())
        return captor.firstValue
    }

    private fun command(status: NoticeStatus) = CreateNoticeCommand("점검 안내", "본문", isPinned = true, status = status)

    private fun withId(notice: Notice): Notice = Notice.reconstitute(
        NoticeId(SAVED_ID), notice.title, notice.content, notice.isPinned, notice.status, notice.publishedAt,
        notice.createdAt, notice.updatedAt
    )

    private companion object {
        const val SAVED_ID = 7L
    }
}
