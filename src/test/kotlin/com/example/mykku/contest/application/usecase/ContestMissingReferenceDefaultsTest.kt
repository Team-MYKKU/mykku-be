package com.example.mykku.contest.application.usecase

import com.example.mykku.contest.application.dto.ContestParticipantsResult
import com.example.mykku.contest.application.dto.CurrentContestWinnerResult
import com.example.mykku.contest.application.dto.GetContestParticipantsQuery
import com.example.mykku.contest.application.dto.GetMyAwardsQuery
import com.example.mykku.contest.application.dto.MyAwardContestResult
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.application.port.output.ContestTagRepository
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
import com.example.mykku.like.application.port.output.LikeFeedPort
import com.example.mykku.member.application.port.output.MemberRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId

@DisplayName("콘테스트 조립 - 참조 행이 없을 때만 닿는 빈 값 기본값 현재 동작 (READ-25 기준, 경합에서만 닿는 참여 기록 없음 포함)")
class ContestMissingReferenceDefaultsTest {

    private val contestWinnerRepository = mock<ContestWinnerRepository>()
    private val contestRepository = mock<ContestRepository>()
    private val contestParticipationRepository = mock<ContestParticipationRepository>()
    private val contestTagRepository = mock<ContestTagRepository>()
    private val feedRepository = mock<FeedRepository>()
    private val feedImageRepository = mock<FeedImageRepository>()
    private val memberRepository = mock<MemberRepository>()
    private val likeFeedPort = mock<LikeFeedPort>()

    @Test
    @DisplayName("내 수상 목록 - 콘테스트가 없으면 contestTitle·thumbnailUrl이 빈 문자열이고 피드 이미지가 없으면 feedImageUrl은 null이다")
    fun `내 수상 목록 - 콘테스트 없음`() {
        givenMyAwards(contests = emptyList(), participations = listOf(PARTICIPATION), feeds = listOf(FEED))

        assertThat(myAwards())
            .containsExactly(MyAwardContestResult(CONTEST, "", "", 1, "대상", "소감", FEED_ID, "피드", null))
    }

    @Test
    @DisplayName("내 수상 목록 - 참여 기록이 없으면(경합) feedId 0·feedTitle 빈 문자열이고 이미지는 콘테스트 썸네일이다")
    fun `내 수상 목록 - 참여 기록 없음`() {
        givenMyAwards(contests = listOf(CONTEST_ROW), participations = emptyList(), feeds = emptyList())

        assertThat(myAwards())
            .containsExactly(MyAwardContestResult(CONTEST, "콘", THUMB, 1, "대상", "소감", 0L, "", THUMB))
    }

    @Test
    @DisplayName("내 수상 목록 - 피드가 없으면 feedId는 참여 기록 값, feedTitle 빈 문자열, 피드 이미지가 남아 있어도 콘테스트 썸네일이다")
    fun `내 수상 목록 - 피드 없음`() {
        givenMyAwards(contests = listOf(CONTEST_ROW), participations = listOf(PARTICIPATION), feeds = emptyList())
        whenever(feedImageRepository.findThumbnailUrlsByFeedIds(any())).thenReturn(mapOf(FeedId(FEED_ID) to IMAGE))

        assertThat(myAwards())
            .containsExactly(MyAwardContestResult(CONTEST, "콘", THUMB, 1, "대상", "소감", FEED_ID, "", THUMB))
    }

    @Test
    @DisplayName("어드민 참여자 - 현재 수상자의 참여 기록이 없으면(경합) feedTitle 빈 문자열·authorMemberId null이다")
    fun `어드민 참여자 - 현재 수상자 참여 기록 없음`() {
        givenParticipants(page = emptyList(), winnerParticipations = emptyList())

        val result = participants()

        assertThat(result.currentWinners)
            .containsExactly(CurrentContestWinnerResult(PARTICIPATION_ID, 1, "대상", "설명", "", null))
    }

    @Test
    @DisplayName("어드민 참여자 - 피드가 없는 참여 기록과 현재 수상자는 feedTitle이 빈 문자열이다")
    fun `어드민 참여자 - 피드 없음`() {
        givenParticipants(page = listOf(PARTICIPATION), winnerParticipations = listOf(PARTICIPATION))

        val result = participants()

        assertThat(result.currentWinners.map { it.feedTitle }).containsExactly("")
        assertThat(result.participants.content.map { it.feedTitle to it.feedId }).containsExactly("" to FEED_ID)
    }

    private fun givenMyAwards(contests: List<Contest>, participations: List<ContestParticipation>, feeds: List<Feed>) {
        whenever(contestWinnerRepository.findByMemberId(MEMBER_PK, PAGEABLE))
            .thenReturn(PageImpl(listOf(WINNER), PAGEABLE, 1))
        whenever(contestRepository.findAllByIds(any())).thenReturn(contests)
        whenever(contestParticipationRepository.findAllByIdIn(any())).thenReturn(participations)
        whenever(feedRepository.findAllByIds(any())).thenReturn(feeds)
    }

    private fun givenParticipants(page: List<ContestParticipation>, winnerParticipations: List<ContestParticipation>) {
        whenever(contestRepository.findById(ContestId.of(CONTEST))).thenReturn(CONTEST_ROW)
        whenever(contestParticipationRepository.findByContestId(any(), any())).thenReturn(PageImpl(page))
        whenever(contestWinnerRepository.findByContestId(ContestId.of(CONTEST))).thenReturn(listOf(WINNER))
        whenever(contestParticipationRepository.findAllByIdIn(any())).thenReturn(winnerParticipations)
    }

    private fun myAwards(): List<MyAwardContestResult> {
        val useCase = GetMyAwardContestsUseCaseImpl(
            contestWinnerRepository, contestRepository, contestParticipationRepository, feedRepository,
            feedImageRepository
        )
        return useCase.execute(GetMyAwardsQuery(MEMBER_PK, PAGEABLE)).content
    }

    private fun participants(): ContestParticipantsResult {
        val useCase = GetContestParticipantsUseCaseImpl(
            CLOCK, contestRepository, contestTagRepository, contestParticipationRepository, contestWinnerRepository,
            feedRepository, feedImageRepository, memberRepository, likeFeedPort
        )
        return useCase.execute(GetContestParticipantsQuery(CONTEST, 0, 20))
    }

    private companion object {
        const val MEMBER_PK = 5L
        const val CONTEST = 1L
        const val PARTICIPATION_ID = 2L
        const val FEED_ID = 3L
        const val THUMB = "https://cdn.example.com/contest/thumbnail.jpg"
        const val IMAGE = "https://cdn.example.com/feed/3.jpg"
        val PAGEABLE: PageRequest = PageRequest.of(0, 20)
        val AT: LocalDateTime = LocalDateTime.of(2026, 11, 1, 10, 0)
        val CLOCK: Clock =
            Clock.fixed(AT.plusMonths(1).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault())
        val CONTEST_ROW: Contest = Contest.reconstitute(
            ContestId.of(CONTEST), "콘", null, null, AT, AT.plusDays(10), THUMB, ContestStatusType.WINNER_SELECTED,
            AT, AT
        )
        val PARTICIPATION: ContestParticipation = ContestParticipation.reconstitute(
            ContestParticipationId.of(PARTICIPATION_ID), ContestId.of(CONTEST), FEED_ID, MEMBER_PK, AT, AT
        )
        val WINNER: ContestWinner = ContestWinner.reconstitute(
            ContestWinnerId.of(4L), 1, "대상", "설명", "소감", ContestId.of(CONTEST),
            ContestParticipationId.of(PARTICIPATION_ID), AT, AT
        )
        val FEED: Feed = Feed.reconstitute(FEED_ID, "피드", "본문", 0, 0, 7L, MEMBER_PK, AT, AT)
    }
}
