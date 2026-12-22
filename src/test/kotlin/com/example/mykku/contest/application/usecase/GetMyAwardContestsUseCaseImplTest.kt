package com.example.mykku.contest.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.application.dto.GetMyAwardsQuery
import com.example.mykku.contest.application.dto.MyAwardContestResult
import com.example.mykku.contest.application.dto.PagedMyAwardsResult
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.entity.ContestParticipation
import com.example.mykku.contest.domain.entity.ContestWinner
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestParticipationId
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.domain.vo.ContestWinnerId
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import java.time.LocalDateTime

@DisplayName("내 수상 콘테스트 목록 UseCase - 조회 순서·인자와 페이지 값 복사 현재 동작 (READ-22 기준)")
class GetMyAwardContestsUseCaseImplTest {

    private val contestWinnerRepository = mock<ContestWinnerRepository>()
    private val contestRepository = mock<ContestRepository>()
    private val contestParticipationRepository = mock<ContestParticipationRepository>()
    private val feedRepository = mock<FeedRepository>()
    private val feedImageRepository = mock<FeedImageRepository>()
    private val awardFeedReader = AwardFeedReader(feedRepository, mock<BoardRepository>())

    @Test
    @DisplayName("수상 → 콘테스트(중복 없이) → 참여 기록 → 피드 → 썸네일 순서로 한 번씩 읽고, 피드 ID는 참여 기록 조회 결과 순서다")
    fun `조회 순서와 인자`() {
        givenTwoAwards()

        execute()

        verifyReadOrder()
        verifyNoMoreInteractions(contestWinnerRepository, contestRepository, contestParticipationRepository)
        verifyNoMoreInteractions(feedRepository, feedImageRepository)
    }

    @Test
    @DisplayName("결과는 수상 순서이고 page·size·totalElements·totalPages·isLast는 수상 페이지 값을 그대로 쓴다")
    fun `결과 순서와 페이지 값`() {
        givenTwoAwards()

        val result = execute()

        assertThat(result.copy(content = emptyList())).isEqualTo(PagedMyAwardsResult(emptyList(), 1, 2, 5, 3, false))
        assertThat(result.content).containsExactly(
            MyAwardContestResult(CONTEST, "콘", THUMB, 1, "대상", "소감", FIRST_FEED, "첫 피드", IMAGE),
            MyAwardContestResult(CONTEST, "콘", THUMB, 2, null, "", SECOND_FEED, "둘째 피드", THUMB)
        )
    }

    private fun verifyReadOrder() {
        val feedIds = listOf(FeedId(SECOND_FEED), FeedId(FIRST_FEED))
        inOrder(
            contestWinnerRepository, contestRepository, contestParticipationRepository, feedRepository,
            feedImageRepository
        ) {
            verify(contestWinnerRepository).findByMemberIdAndContestVisibilityIn(MEMBER_PK, PUBLIC_ONLY, PAGEABLE)
            verify(contestRepository).findAllByIds(listOf(ContestId.of(CONTEST)))
            verify(contestParticipationRepository).findAllByIdIn(listOf(FIRST.participationId, SECOND.participationId))
            verify(feedRepository).findAllByIds(feedIds)
            verify(feedImageRepository).findThumbnailUrlsByFeedIds(feedIds)
        }
    }

    private fun givenTwoAwards() {
        whenever(contestWinnerRepository.findByMemberIdAndContestVisibilityIn(MEMBER_PK, PUBLIC_ONLY, PAGEABLE))
            .thenReturn(PageImpl(listOf(FIRST, SECOND), PAGEABLE, 5))
        whenever(contestRepository.findAllByIds(listOf(ContestId.of(CONTEST)))).thenReturn(listOf(CONTEST_ROW))
        whenever(contestParticipationRepository.findAllByIdIn(listOf(FIRST.participationId, SECOND.participationId)))
            .thenReturn(
                listOf(participation(SECOND_PARTICIPATION, SECOND_FEED), participation(FIRST_PARTICIPATION, FIRST_FEED))
            )
        whenever(feedRepository.findAllByIds(listOf(FeedId(SECOND_FEED), FeedId(FIRST_FEED))))
            .thenReturn(listOf(feed(FIRST_FEED, "첫 피드"), feed(SECOND_FEED, "둘째 피드")))
        whenever(feedImageRepository.findThumbnailUrlsByFeedIds(listOf(FeedId(SECOND_FEED), FeedId(FIRST_FEED))))
            .thenReturn(mapOf(FeedId(FIRST_FEED) to IMAGE))
    }

    private fun execute(): PagedMyAwardsResult {
        val useCase = GetMyAwardContestsUseCaseImpl(
            contestWinnerRepository, contestRepository, contestParticipationRepository, awardFeedReader,
            feedImageRepository
        )
        return useCase.execute(GetMyAwardsQuery(MEMBER_PK, PAGEABLE, ViewerScope.GENERAL))
    }

    private companion object {
        val PUBLIC_ONLY = setOf(ContentVisibility.PUBLIC)
        const val MEMBER_PK = 5L
        const val CONTEST = 1L
        const val FIRST_PARTICIPATION = 2L
        const val SECOND_PARTICIPATION = 6L
        const val FIRST_FEED = 3L
        const val SECOND_FEED = 7L
        const val THUMB = "https://cdn.example.com/contest/thumbnail.jpg"
        const val IMAGE = "https://cdn.example.com/feed/3.jpg"
        val PAGEABLE: PageRequest = PageRequest.of(1, 2)
        val AT: LocalDateTime = LocalDateTime.of(2026, 11, 1, 10, 0)
        val CONTEST_ROW: Contest = Contest.reconstitute(
            ContestId.of(CONTEST), "콘", null, null, AT, AT.plusDays(10), THUMB, ContestStatusType.WINNER_SELECTED,
            AT, AT,
            visibility = ContentVisibility.PUBLIC
        )
        val FIRST: ContestWinner = winner(4L, 1, "대상", "소감", FIRST_PARTICIPATION)
        val SECOND: ContestWinner = winner(8L, 2, null, "", SECOND_PARTICIPATION)

        fun winner(id: Long, rank: Int, title: String?, speech: String, participationId: Long): ContestWinner =
            ContestWinner.reconstitute(
                ContestWinnerId.of(id), rank, title, "설명", speech, ContestId.of(CONTEST),
                ContestParticipationId.of(participationId), AT, AT
            )

        fun participation(id: Long, feedId: Long): ContestParticipation = ContestParticipation.reconstitute(
            ContestParticipationId.of(id), ContestId.of(CONTEST), feedId, MEMBER_PK, AT, AT
        )

        fun feed(id: Long, title: String): Feed = Feed.reconstitute(id, title, "본문", 0, 0, 9L, MEMBER_PK, AT, AT)
    }
}
