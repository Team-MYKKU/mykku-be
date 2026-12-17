package com.example.mykku.feed.application.usecase

import com.example.mykku.feed.application.dto.FeedResult
import com.example.mykku.feed.application.dto.GetFeedsByIdsQuery
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageRequest
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("ID 목록 피드 페이지 조회 단위 테스트 (ARCH-08)")
class GetFeedsByIdsUseCaseImplTest {

    @Mock
    private lateinit var feedRepository: FeedRepository

    @Mock
    private lateinit var feedResultAssembler: FeedResultAssembler

    @InjectMocks
    private lateinit var useCase: GetFeedsByIdsUseCaseImpl

    @Test
    @DisplayName("작성일 최신순으로 정렬한 뒤 메모리에서 잘라 조립하고 보는 사람 id를 넘긴다")
    fun `정렬·페이지·조립`() {
        val (old, mid, new) = listOf(feed(1, 1), feed(2, 2), feed(3, 3))
        whenever(feedRepository.findAllByIds(IDS)).thenReturn(listOf(mid, old, new))
        val assembled = listOf(mock<FeedResult>())
        whenever(feedResultAssembler.assemble(listOf(old), VIEWER_ID)).thenReturn(assembled)

        val result = useCase.execute(GetFeedsByIdsQuery(IDS, VIEWER_ID, PageRequest.of(1, 2)))

        verify(feedResultAssembler).assemble(listOf(old), VIEWER_ID)
        assertThat(result.feeds).isSameAs(assembled)
        assertThat(listOf(result.currentPage, result.totalPages, result.size)).containsExactly(1, 2, 2)
        assertThat(result.totalElements).isEqualTo(3)
        assertThat(listOf(result.hasNext, result.hasPrevious)).containsExactly(false, true)
    }

    @Test
    @DisplayName("남은 피드가 없으면 빈 목록을 조립하고 hasPrevious는 page>0이다")
    fun `피드 0건`() {
        whenever(feedRepository.findAllByIds(IDS)).thenReturn(emptyList())
        whenever(feedResultAssembler.assemble(emptyList(), VIEWER_ID)).thenReturn(emptyList())

        val result = useCase.execute(GetFeedsByIdsQuery(IDS, VIEWER_ID, PageRequest.of(2, 20)))

        assertThat(listOf(result.currentPage, result.totalPages, result.size)).containsExactly(2, 0, 20)
        assertThat(listOf(result.hasNext, result.hasPrevious)).containsExactly(false, true)
    }

    @Test
    @DisplayName("시작 위치는 Int 곱이라 넘치면 음수가 되어 subList가 실패한다")
    fun `Int 곱 넘침`() {
        whenever(feedRepository.findAllByIds(IDS)).thenReturn(listOf(feed(1, 1)))

        val query = GetFeedsByIdsQuery(IDS, VIEWER_ID, PageRequest.of(Int.MAX_VALUE, 20))

        val thrown = runCatching { useCase.execute(query) }

        assertThat(thrown.exceptionOrNull()).isInstanceOf(IndexOutOfBoundsException::class.java)
    }

    private fun feed(id: Long, hour: Long): Feed =
        Feed.reconstitute(id, "글$id", "내용", 0, 0, 1L, 7L, BASE.plusHours(hour), BASE.plusHours(hour))

    private companion object {
        const val VIEWER_ID = 7L
        val IDS = listOf(FeedId.of(1), FeedId.of(2), FeedId.of(3))
        val BASE: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
    }
}
