package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.feed.application.dto.FeedResult
import com.example.mykku.feed.application.dto.GetFeedsByIdsQuery
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageRequest
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("ID 목록 피드 페이지 조회 단위 테스트 (ARCH-08·BUG-45)")
class GetFeedsByIdsUseCaseImplTest {

    @Mock
    private lateinit var feedRepository: FeedRepository

    @Mock
    private lateinit var boardRepository: BoardRepository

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

        val result = useCase.execute(GetFeedsByIdsQuery(IDS, VIEWER_ID, PageRequest.of(1, 2), ViewerScope.GENERAL))

        verify(feedResultAssembler).assemble(listOf(old), VIEWER_ID)
        assertThat(result.feeds).isSameAs(assembled)
        assertThat(listOf(result.currentPage, result.totalPages, result.size)).containsExactly(1, 2, 2)
        assertThat(result.totalElements).isEqualTo(3)
        assertThat(listOf(result.hasNext, result.hasPrevious)).containsExactly(false, true)
    }

    @Test
    @DisplayName("피드를 먼저 읽고 그 뒤 숨김 게시판 id 집합을 읽어 거른다(두 조회 사이에 숨긴 게시판의 피드도 빠진다, B-P2b)")
    fun `피드 뒤에 숨김 게시판 집합`() {
        whenever(feedRepository.findAllByIds(IDS)).thenReturn(emptyList())
        whenever(feedResultAssembler.assemble(emptyList(), VIEWER_ID)).thenReturn(emptyList())

        useCase.execute(GetFeedsByIdsQuery(IDS, VIEWER_ID, PageRequest.of(0, 20), ViewerScope.GENERAL))

        inOrder(feedRepository, boardRepository) {
            verify(feedRepository).findAllByIds(IDS)
            verify(boardRepository).findIdsHiddenFrom(ViewerScope.GENERAL.visibilities)
        }
    }

    @Test
    @DisplayName("남은 피드가 없으면 빈 목록을 조립하고 hasPrevious는 page>0이다")
    fun `피드 0건`() {
        whenever(feedRepository.findAllByIds(IDS)).thenReturn(emptyList())
        whenever(feedResultAssembler.assemble(emptyList(), VIEWER_ID)).thenReturn(emptyList())

        val result = useCase.execute(GetFeedsByIdsQuery(IDS, VIEWER_ID, PageRequest.of(2, 20), ViewerScope.GENERAL))

        assertThat(listOf(result.currentPage, result.totalPages, result.size)).containsExactly(2, 0, 20)
        assertThat(listOf(result.hasNext, result.hasPrevious)).containsExactly(false, true)
    }

    @ParameterizedTest(name = "page={0}, size={1}")
    @CsvSource("2147483647,20", "2147484,1000", "16777216,256", "2147483,1000", "2147483647,1")
    @DisplayName("시작·끝 위치를 Long 오프셋으로 계산해 page×size나 (page+1)×size가 Int 최대값을 넘어도 빈 목록·hasNext=false다 (BUG-45)")
    fun `Long 오프셋`(page: Int, size: Int) {
        whenever(feedRepository.findAllByIds(IDS)).thenReturn(listOf(feed(1, 1)))
        whenever(feedResultAssembler.assemble(emptyList(), VIEWER_ID)).thenReturn(emptyList())

        val query = GetFeedsByIdsQuery(IDS, VIEWER_ID, PageRequest.of(page, size), ViewerScope.GENERAL)
        val result = useCase.execute(query)

        assertThat(result.feeds).isEmpty()
        assertThat(listOf(result.currentPage, result.totalPages, result.size)).containsExactly(page, 1, size)
        assertThat(result.totalElements).isEqualTo(1)
        assertThat(listOf(result.hasNext, result.hasPrevious)).containsExactly(false, true)
    }

    @Test
    @DisplayName("숨김 게시판의 피드는 정렬·페이지 앞에서 빠져 개수·쪽 수도 보이는 피드만 센다")
    fun `숨김 게시판 피드는 페이지 앞에서 빠진다`() {
        val hidden = Feed.reconstitute(4, "숨김", "내용", 0, 0, HIDDEN_BOARD, 7L, BASE.plusHours(9), BASE.plusHours(9))
        val (old, new) = listOf(feed(1, 1), feed(2, 2))
        whenever(boardRepository.findIdsHiddenFrom(ViewerScope.GENERAL.visibilities))
            .thenReturn(setOf(BoardId(HIDDEN_BOARD)))
        whenever(feedRepository.findAllByIds(IDS)).thenReturn(listOf(hidden, old, new))
        whenever(feedResultAssembler.assemble(listOf(new), VIEWER_ID)).thenReturn(emptyList())

        val result = useCase.execute(GetFeedsByIdsQuery(IDS, VIEWER_ID, PageRequest.of(0, 1), ViewerScope.GENERAL))

        verify(feedResultAssembler).assemble(listOf(new), VIEWER_ID)
        assertThat(listOf(result.totalElements, result.totalPages.toLong())).containsExactly(2L, 2L)
    }

    private fun feed(id: Long, hour: Long): Feed =
        Feed.reconstitute(id, "글$id", "내용", 0, 0, 1L, 7L, BASE.plusHours(hour), BASE.plusHours(hour))

    private companion object {
        const val VIEWER_ID = 7L
        const val HIDDEN_BOARD = 9L
        val IDS = listOf(FeedId.of(1), FeedId.of(2), FeedId.of(3))
        val BASE: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
    }
}
