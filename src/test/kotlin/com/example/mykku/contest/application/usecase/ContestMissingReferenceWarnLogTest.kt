package com.example.mykku.contest.application.usecase

import ch.qos.logback.classic.Level
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.application.dto.ContestParticipantsResult
import com.example.mykku.contest.application.dto.ContestWinnerDetailResult
import com.example.mykku.contest.application.dto.CurrentContestWinnerResult
import com.example.mykku.contest.application.dto.GetContestParticipantsQuery
import com.example.mykku.contest.application.dto.GetContestWinnerDetailQuery
import com.example.mykku.contest.application.dto.GetMyAwardsQuery
import com.example.mykku.contest.application.dto.MyAwardContestResult
import com.example.mykku.contest.application.dto.SetContestWinnersCommand
import com.example.mykku.contest.application.dto.SetContestWinnersResult
import com.example.mykku.contest.application.dto.WinnerSelectionCommand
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
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.util.LogCapture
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

@DisplayName("콘테스트 조립 - 참조 행이 없어 빈 값 기본값을 낼 때만 WARN을 남기고 값은 그대로다 (READ-25)")
class ContestMissingReferenceWarnLogTest {

    private val contestWinnerRepository = mock<ContestWinnerRepository>()
    private val contestRepository = mock<ContestRepository>()
    private val contestParticipationRepository = mock<ContestParticipationRepository>()
    private val contestTagRepository = mock<ContestTagRepository>()
    private val feedRepository = mock<FeedRepository>()
    private val feedImageRepository = mock<FeedImageRepository>()
    private val awardFeedReader = AwardFeedReader(feedRepository, mock<BoardRepository>())
    private val memberRepository = mock<MemberRepository>()
    private val likeFeedRepository = mock<LikeFeedRepository>()

    @Test
    @DisplayName("내 수상 목록 - 콘테스트가 없으면 콘테스트 WARN 한 줄을 남기고 contestTitle·thumbnailUrl은 빈 문자열이다")
    fun `내 수상 목록 - 콘테스트 없음`() {
        givenMyAwards(contests = emptyList(), participations = listOf(PARTICIPATION), feeds = listOf(FEED))

        val (items, warnings) = warningsOf(GetMyAwardContestsUseCaseImpl::class.java) { myAwards() }

        assertThat(warnings).containsExactly(
            "내 수상 목록에서 콘테스트를 찾지 못해 contestTitle·thumbnailUrl을 빈 문자열로 냅니다: winnerId=4, contestId=1"
        )
        assertThat(items).containsExactly(MyAwardContestResult(CONTEST, "", "", 1, "대상", "소감", FEED_ID, "피드", null))
    }

    @Test
    @DisplayName("내 수상 목록 - 참여 기록이 없으면 참여 기록 WARN 한 줄만 남기고 feedId 0·feedTitle 빈 문자열이다")
    fun `내 수상 목록 - 참여 기록 없음`() {
        givenMyAwards(contests = listOf(CONTEST_ROW), participations = emptyList(), feeds = emptyList())

        val (items, warnings) = warningsOf(GetMyAwardContestsUseCaseImpl::class.java) { myAwards() }

        assertThat(warnings).containsExactly(
            "내 수상 목록에서 참여 기록을 찾지 못해 feedId를 0, feedTitle을 빈 문자열로 냅니다: winnerId=4, participationId=2"
        )
        assertThat(items).containsExactly(MyAwardContestResult(CONTEST, "콘", THUMB, 1, "대상", "소감", 0L, "", THUMB))
    }

    @Test
    @DisplayName("내 수상 목록 - 피드가 없으면 피드 WARN 한 줄을 남기고 feedTitle은 빈 문자열, 피드 이미지가 남아 있어도 콘테스트 썸네일이다")
    fun `내 수상 목록 - 피드 없음`() {
        givenMyAwards(contests = listOf(CONTEST_ROW), participations = listOf(PARTICIPATION), feeds = emptyList())
        whenever(feedImageRepository.findThumbnailUrlsByFeedIds(any())).thenReturn(mapOf(FeedId(FEED_ID) to IMAGE))

        val (items, warnings) = warningsOf(GetMyAwardContestsUseCaseImpl::class.java) { myAwards() }

        assertThat(warnings).containsExactly(
            "내 수상 목록에서 피드를 찾지 못해 feedTitle을 빈 문자열로 냅니다: winnerId=4, feedId=3"
        )
        assertThat(items)
            .containsExactly(MyAwardContestResult(CONTEST, "콘", THUMB, 1, "대상", "소감", FEED_ID, "", THUMB))
    }

    @Test
    @DisplayName("내 수상 목록 - 콘테스트와 참여 기록이 함께 없으면 콘테스트 WARN 다음 참여 기록 WARN 두 줄이고 피드 WARN은 없다")
    fun `내 수상 목록 - 콘테스트와 참여 기록 함께 없음`() {
        givenMyAwards(contests = emptyList(), participations = emptyList(), feeds = emptyList())

        val (items, warnings) = warningsOf(GetMyAwardContestsUseCaseImpl::class.java) { myAwards() }

        assertThat(warnings).containsExactly(
            "내 수상 목록에서 콘테스트를 찾지 못해 contestTitle·thumbnailUrl을 빈 문자열로 냅니다: winnerId=4, contestId=1",
            "내 수상 목록에서 참여 기록을 찾지 못해 feedId를 0, feedTitle을 빈 문자열로 냅니다: winnerId=4, participationId=2"
        )
        assertThat(items).containsExactly(MyAwardContestResult(CONTEST, "", "", 1, "대상", "소감", 0L, "", null))
    }

    @Test
    @DisplayName("내 수상 목록 - 참조 행이 모두 있고 피드 이미지만 없으면(썸네일 대체) WARN이 없다")
    fun `내 수상 목록 - 이미지 없음은 WARN 없음`() {
        givenMyAwards(contests = listOf(CONTEST_ROW), participations = listOf(PARTICIPATION), feeds = listOf(FEED))

        val (items, warnings) = warningsOf(GetMyAwardContestsUseCaseImpl::class.java) { myAwards() }

        assertThat(warnings).isEmpty()
        assertThat(items.map { it.feedImageUrl }).containsExactly(THUMB)
    }

    @Test
    @DisplayName("수상작 상세 - 피드가 없으면 피드 WARN 한 줄을 남기고 feedTitle은 빈 문자열, 이미지는 콘테스트 썸네일이다")
    fun `수상작 상세 - 피드 없음`() {
        givenWinnerDetail(participation = PARTICIPATION, feeds = emptyList())

        val (detail, warnings) = warningsOf(GetContestWinnerDetailUseCaseImpl::class.java) { winnerDetail() }

        assertThat(warnings).containsExactly(
            "수상작 상세에서 피드를 찾지 못해 feedTitle을 빈 문자열로 냅니다: winnerId=4, feedId=3"
        )
        assertThat(detail.winners.map { it.feedTitle to it.feedImageUrl }).containsExactly("" to THUMB)
    }

    @Test
    @DisplayName("수상작 상세 - 작성자 탈퇴(닉네임·프로필 빈 문자열)와 이미지 없음(썸네일 대체)은 WARN이 없다")
    fun `수상작 상세 - 탈퇴 작성자는 WARN 없음`() {
        givenWinnerDetail(participation = WITHDRAWN_PARTICIPATION, feeds = listOf(FEED))

        val (detail, warnings) = warningsOf(GetContestWinnerDetailUseCaseImpl::class.java) { winnerDetail() }

        assertThat(warnings).isEmpty()
        assertThat(detail.winners.map { listOf(it.authorNickname, it.authorProfileImage, it.feedImageUrl) })
            .containsExactly(listOf("", "", THUMB))
    }

    @Test
    @DisplayName("어드민 참여자 - 현재 수상자의 참여 기록이 없으면 참여 기록 WARN 한 줄만 남긴다")
    fun `어드민 참여자 - 현재 수상자 참여 기록 없음`() {
        givenParticipants(page = emptyList(), winnerParticipations = emptyList(), feeds = emptyList())

        val (result, warnings) = warningsOf(GetContestParticipantsUseCaseImpl::class.java) { participants() }

        assertThat(warnings).containsExactly(
            "어드민 참여자 화면에서 현재 수상자의 참여 기록을 찾지 못해 feedTitle을 빈 문자열, authorMemberId를 null로 냅니다: " +
                "winnerId=4, participationId=2"
        )
        assertThat(result.currentWinners)
            .containsExactly(CurrentContestWinnerResult(PARTICIPATION_ID, 1, "대상", "설명", "", null))
    }

    @Test
    @DisplayName("어드민 참여자 - 피드가 없는 참여 기록은 참여자 목록과 현재 수상자에서 각각 피드 WARN을 남긴다")
    fun `어드민 참여자 - 피드 없음`() {
        val participations = listOf(PARTICIPATION)
        givenParticipants(page = participations, winnerParticipations = participations, feeds = emptyList())

        val (result, warnings) = warningsOf(GetContestParticipantsUseCaseImpl::class.java) { participants() }

        assertThat(warnings).containsExactly(MISSING_PARTICIPANT_FEED, MISSING_PARTICIPANT_FEED)
        assertThat(result.participants.content.map { it.feedTitle to it.feedId }).containsExactly("" to FEED_ID)
        assertThat(result.currentWinners.map { it.feedTitle }).containsExactly("")
    }

    @Test
    @DisplayName("어드민 참여자 - 탈퇴 작성자(authorWithdrawn)와 이미지 없음은 WARN이 없다")
    fun `어드민 참여자 - 탈퇴 작성자는 WARN 없음`() {
        val participations = listOf(WITHDRAWN_PARTICIPATION)
        givenParticipants(page = participations, winnerParticipations = participations, feeds = listOf(FEED))

        val (result, warnings) = warningsOf(GetContestParticipantsUseCaseImpl::class.java) { participants() }

        assertThat(warnings).isEmpty()
        assertThat(result.participants.content.map { it.authorWithdrawn to it.imageUrl }).containsExactly(true to null)
    }

    @Test
    @DisplayName("어드민 수상자 저장 - 피드가 없으면 피드 WARN 한 줄을 남기고 feedTitle은 빈 문자열이다")
    fun `어드민 수상자 저장 - 피드 없음`() {
        givenSetWinners(participation = PARTICIPATION, feeds = emptyList())

        val (result, warnings) = warningsOf(SetContestWinnersUseCaseImpl::class.java) { setWinners() }

        assertThat(warnings).containsExactly(
            "어드민 수상자 저장 응답에서 참여 기록의 피드를 찾지 못해 feedTitle을 빈 문자열로 냅니다: participationId=2, feedId=3"
        )
        assertThat(result.winners.map { it.feedTitle }).containsExactly("")
    }

    @Test
    @DisplayName("어드민 수상자 저장 - 탈퇴 작성자(authorNickname 빈 문자열)는 WARN이 없다")
    fun `어드민 수상자 저장 - 탈퇴 작성자는 WARN 없음`() {
        givenSetWinners(participation = WITHDRAWN_PARTICIPATION, feeds = listOf(FEED))

        val (result, warnings) = warningsOf(SetContestWinnersUseCaseImpl::class.java) { setWinners() }

        assertThat(warnings).isEmpty()
        assertThat(result.winners.map { it.feedTitle to it.authorNickname }).containsExactly("피드" to "")
    }

    private fun <T> warningsOf(type: Class<*>, block: () -> T): Pair<T, List<String>> =
        LogCapture(type).use { logs -> block() to logs.messages(Level.WARN) }

    private fun givenMyAwards(contests: List<Contest>, participations: List<ContestParticipation>, feeds: List<Feed>) {
        whenever(contestWinnerRepository.findByMemberIdAndContestVisibilityIn(MEMBER_PK, PUBLIC_ONLY, PAGEABLE))
            .thenReturn(PageImpl(listOf(WINNER), PAGEABLE, 1))
        whenever(contestRepository.findAllByIds(any())).thenReturn(contests)
        whenever(contestParticipationRepository.findAllByIdIn(any())).thenReturn(participations)
        whenever(feedRepository.findAllByIds(any())).thenReturn(feeds)
    }

    private fun givenWinnerDetail(participation: ContestParticipation, feeds: List<Feed>) {
        whenever(contestRepository.findById(ContestId.of(CONTEST))).thenReturn(CONTEST_ROW)
        whenever(contestWinnerRepository.findByContestId(ContestId.of(CONTEST))).thenReturn(listOf(WINNER))
        whenever(contestParticipationRepository.findAllByIdIn(any())).thenReturn(listOf(participation))
        whenever(feedRepository.findAllByIds(any())).thenReturn(feeds)
    }

    private fun givenParticipants(
        page: List<ContestParticipation>,
        winnerParticipations: List<ContestParticipation>,
        feeds: List<Feed>
    ) {
        whenever(contestRepository.findById(ContestId.of(CONTEST))).thenReturn(CONTEST_ROW)
        whenever(contestParticipationRepository.findByContestId(any(), any())).thenReturn(PageImpl(page))
        whenever(contestWinnerRepository.findByContestId(ContestId.of(CONTEST))).thenReturn(listOf(WINNER))
        whenever(contestParticipationRepository.findAllByIdIn(any())).thenReturn(winnerParticipations)
        whenever(feedRepository.findAllByIds(any())).thenReturn(feeds)
    }

    private fun givenSetWinners(participation: ContestParticipation, feeds: List<Feed>) {
        whenever(contestRepository.findByIdForUpdate(ContestId.of(CONTEST))).thenReturn(CONTEST_ROW)
        whenever(contestParticipationRepository.findAllByIdIn(any())).thenReturn(listOf(participation))
        whenever(contestWinnerRepository.saveAll(any())).thenReturn(listOf(WINNER))
        whenever(feedRepository.findAllByIds(any())).thenReturn(feeds)
    }

    private fun myAwards(): List<MyAwardContestResult> {
        val useCase = GetMyAwardContestsUseCaseImpl(
            contestWinnerRepository, contestRepository, contestParticipationRepository, awardFeedReader,
            feedImageRepository
        )
        return useCase.execute(GetMyAwardsQuery(MEMBER_PK, PAGEABLE, ViewerScope.GENERAL)).content
    }

    private fun winnerDetail(): ContestWinnerDetailResult {
        val useCase = GetContestWinnerDetailUseCaseImpl(
            contestRepository, contestWinnerRepository, contestParticipationRepository, awardFeedReader,
            feedImageRepository, memberRepository
        )
        return useCase.execute(GetContestWinnerDetailQuery(CONTEST, ViewerScope.GENERAL))
    }

    private fun participants(): ContestParticipantsResult {
        val useCase = GetContestParticipantsUseCaseImpl(
            CLOCK, contestRepository, contestTagRepository, contestParticipationRepository, contestWinnerRepository,
            feedRepository, feedImageRepository, memberRepository, likeFeedRepository
        )
        return useCase.execute(GetContestParticipantsQuery(CONTEST, 0, 20))
    }

    private fun setWinners(): SetContestWinnersResult {
        val useCase = SetContestWinnersUseCaseImpl(
            CLOCK, contestRepository, contestParticipationRepository, contestWinnerRepository, feedRepository,
            memberRepository
        )
        val selection = WinnerSelectionCommand(PARTICIPATION_ID, 1, "대상", "설명")
        return useCase.execute(SetContestWinnersCommand(CONTEST, listOf(selection)))
    }

    private companion object {
        val PUBLIC_ONLY = setOf(ContentVisibility.PUBLIC)
        const val MEMBER_PK = 5L
        const val CONTEST = 1L
        const val PARTICIPATION_ID = 2L
        const val FEED_ID = 3L
        const val THUMB = "https://cdn.example.com/contest/thumbnail.jpg"
        const val IMAGE = "https://cdn.example.com/feed/3.jpg"
        const val MISSING_PARTICIPANT_FEED =
            "어드민 참여자 화면에서 참여 기록의 피드를 찾지 못해 feedTitle을 빈 문자열로 냅니다: participationId=2, feedId=3"
        val PAGEABLE: PageRequest = PageRequest.of(0, 20)
        val AT: LocalDateTime = LocalDateTime.of(2026, 11, 1, 10, 0)
        val CLOCK: Clock =
            Clock.fixed(AT.plusMonths(1).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault())
        val CONTEST_ROW: Contest = Contest.reconstitute(
            ContestId.of(CONTEST), "콘", null, null, AT, AT.plusDays(10), THUMB, ContestStatusType.WINNER_SELECTED,
            AT, AT,
            visibility = ContentVisibility.PUBLIC
        )
        val PARTICIPATION: ContestParticipation = participation(MEMBER_PK)
        val WITHDRAWN_PARTICIPATION: ContestParticipation = participation(null)
        val WINNER: ContestWinner = ContestWinner.reconstitute(
            ContestWinnerId.of(4L), 1, "대상", "설명", "소감", ContestId.of(CONTEST),
            ContestParticipationId.of(PARTICIPATION_ID), AT, AT
        )
        val FEED: Feed = Feed.reconstitute(FEED_ID, "피드", "본문", 0, 0, 7L, MEMBER_PK, AT, AT)

        fun participation(memberPk: Long?): ContestParticipation = ContestParticipation.reconstitute(
            ContestParticipationId.of(PARTICIPATION_ID), ContestId.of(CONTEST), FEED_ID, memberPk, AT, AT
        )
    }
}
