package com.example.mykku.contest.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.application.dto.GetMyAwardFeedsQuery
import com.example.mykku.contest.application.port.output.AwardFeedPort
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.contest.domain.entity.ContestParticipation
import com.example.mykku.contest.domain.entity.ContestWinner
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestParticipationId
import com.example.mykku.contest.domain.vo.ContestWinnerId
import com.example.mykku.feed.application.dto.PagedFeedsResult
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageRequest
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("내 수상 피드 유스케이스 단위 테스트 (ARCH-08)")
class GetMyAwardFeedsUseCaseImplTest {

    @Mock
    private lateinit var contestWinnerRepository: ContestWinnerRepository

    @Mock
    private lateinit var contestParticipationRepository: ContestParticipationRepository

    @Mock
    private lateinit var awardFeedPort: AwardFeedPort

    @InjectMocks
    private lateinit var useCase: GetMyAwardFeedsUseCaseImpl

    @Test
    @DisplayName("수상이 없으면 참여·피드를 읽지 않고 totalPages=0, hasPrevious=false로 끝난다")
    fun `수상 없음`() {
        whenever(contestWinnerRepository.findAllByMemberIdAndContestVisibilityIn(MEMBER_ID, PUBLIC_ONLY))
            .thenReturn(emptyList())

        val result = useCase.execute(GetMyAwardFeedsQuery(MEMBER_ID, PageRequest.of(3, 20), ViewerScope.GENERAL))

        assertThat(result).isEqualTo(PagedFeedsResult(emptyList(), 3, 0, 0, 20, hasNext = false, hasPrevious = false))
        verifyNoInteractions(contestParticipationRepository, awardFeedPort)
    }

    @Test
    @DisplayName("수상 참여의 피드 ID를 처음 나온 순서로 중복 없이 넘기고 결과를 그대로 돌려준다")
    fun `수상 피드 ID 위임`() {
        val pageable = PageRequest.of(0, 20)
        whenever(contestWinnerRepository.findAllByMemberIdAndContestVisibilityIn(MEMBER_ID, PUBLIC_ONLY))
            .thenReturn(listOf(winner(1, 11), winner(2, 12)))
        val participationIds = listOf(ContestParticipationId(11), ContestParticipationId(12))
        whenever(contestParticipationRepository.findAllByIdIn(participationIds)).thenReturn(
            listOf(participation(11, 5), participation(12, 3), participation(13, 5))
        )
        val expected = mock<PagedFeedsResult>()
        whenever(awardFeedPort.findPagedFeeds(listOf(5L, 3L), MEMBER_ID, pageable, ViewerScope.GENERAL))
            .thenReturn(expected)

        assertThat(useCase.execute(GetMyAwardFeedsQuery(MEMBER_ID, pageable, ViewerScope.GENERAL))).isSameAs(expected)
    }

    private fun winner(id: Long, participationId: Long): ContestWinner = ContestWinner.reconstitute(
        ContestWinnerId(id), 1, null, "설명", "", ContestId(1), ContestParticipationId(participationId), BASE, BASE
    )

    private fun participation(id: Long, feedId: Long): ContestParticipation =
        ContestParticipation.reconstitute(ContestParticipationId(id), ContestId(1), feedId, MEMBER_ID, BASE, BASE)

    private companion object {
        val PUBLIC_ONLY = setOf(ContentVisibility.PUBLIC)
        const val MEMBER_ID = 7L
        val BASE: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
    }
}
