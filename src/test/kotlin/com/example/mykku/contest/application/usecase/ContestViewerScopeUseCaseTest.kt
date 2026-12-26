package com.example.mykku.contest.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.application.dto.GetContestQuery
import com.example.mykku.contest.application.dto.GetContestWinnerDetailQuery
import com.example.mykku.contest.application.dto.GetContestWinnersListQuery
import com.example.mykku.contest.application.dto.GetMyAwardFeedsQuery
import com.example.mykku.contest.application.dto.GetMyAwardsPreviewQuery
import com.example.mykku.contest.application.dto.GetMyAwardsQuery
import com.example.mykku.contest.application.dto.GetMyParticipatedContestsQuery
import com.example.mykku.contest.application.dto.GetMyWinnerStatusQuery
import com.example.mykku.contest.application.port.output.AwardFeedPort
import com.example.mykku.contest.application.port.output.ContestImageRepository
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.application.port.output.ContestTagRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.member.application.port.output.MemberRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verifyNoInteractions
import org.springframework.data.domain.PageRequest
import java.time.Clock

@ExtendWith(MockitoExtension::class)
@DisplayName("콘테스트 조회 UseCase 보는 범위 단위 테스트 - 앱 전용 포트는 어드민 범위면 저장소를 부르기 전에 IllegalStateException이다")
class ContestViewerScopeUseCaseTest {

    @Mock private lateinit var contestRepository: ContestRepository
    @Mock private lateinit var contestImageRepository: ContestImageRepository
    @Mock private lateinit var contestTagRepository: ContestTagRepository
    @Mock private lateinit var contestWinnerRepository: ContestWinnerRepository
    @Mock private lateinit var contestParticipationRepository: ContestParticipationRepository
    @Mock private lateinit var feedRepository: FeedRepository
    @Mock private lateinit var feedImageRepository: FeedImageRepository
    @Mock private lateinit var memberRepository: MemberRepository
    @Mock private lateinit var awardFeedPort: AwardFeedPort
    @Mock private lateinit var boardRepository: BoardRepository

    private val clock: Clock = Clock.systemDefaultZone()
    private val awardFeedReader: AwardFeedReader by lazy { AwardFeedReader(feedRepository, boardRepository) }

    @AfterEach
    fun noRepositoryCalls() {
        verifyNoInteractions(
            contestRepository, contestImageRepository, contestTagRepository, contestWinnerRepository,
            contestParticipationRepository, feedRepository, feedImageRepository, memberRepository, awardFeedPort,
            boardRepository
        )
    }

    @Test
    @DisplayName("상세·수상작·내 수상 여부")
    fun `상세와 수상작과 내 수상 여부`() {
        assertThrows<IllegalStateException> {
            GetContestUseCaseImpl(clock, contestRepository, contestImageRepository, contestTagRepository)
                .execute(GetContestQuery(CONTEST_ID, ADMIN))
        }
        assertThrows<IllegalStateException> {
            GetContestWinnerDetailUseCaseImpl(
                contestRepository, contestWinnerRepository, contestParticipationRepository, awardFeedReader,
                feedImageRepository, memberRepository
            ).execute(GetContestWinnerDetailQuery(CONTEST_ID, ADMIN))
        }
        assertThrows<IllegalStateException> {
            GetMyWinnerStatusUseCaseImpl(contestRepository, contestWinnerRepository)
                .execute(GetMyWinnerStatusQuery(CONTEST_ID, MEMBER_PK, ADMIN))
        }
    }

    @Test
    @DisplayName("전체 수상자·내 수상·내 수상 피드")
    fun `전체 수상자와 내 수상`() {
        assertThrows<IllegalStateException> { winnersListUseCase().execute(GetContestWinnersListQuery(ADMIN)) }
        assertThrows<IllegalStateException> {
            myAwardContestsUseCase().execute(GetMyAwardsQuery(MEMBER_PK, PAGE, ADMIN))
        }
        assertThrows<IllegalStateException> {
            GetMyAwardFeedsUseCaseImpl(contestWinnerRepository, contestParticipationRepository, awardFeedPort)
                .execute(GetMyAwardFeedsQuery(MEMBER_PK, PAGE, ADMIN))
        }
    }

    @Test
    @DisplayName("내 수상 미리보기·내 참여 콘테스트")
    fun `미리보기와 내 참여`() {
        assertThrows<IllegalStateException> {
            GetMyAwardsPreviewUseCaseImpl(contestWinnerRepository, contestRepository)
                .execute(GetMyAwardsPreviewQuery(MEMBER_PK, ADMIN))
        }
        assertThrows<IllegalStateException> {
            GetMyParticipatedContestsUseCaseImpl(
                clock, contestParticipationRepository, contestTagRepository, contestWinnerRepository
            ).execute(GetMyParticipatedContestsQuery(MEMBER_PK, PAGE, ADMIN))
        }
    }

    private fun winnersListUseCase() = GetContestWinnersListUseCaseImpl(
        contestRepository, contestWinnerRepository, contestParticipationRepository, feedImageRepository, awardFeedReader
    )

    private fun myAwardContestsUseCase() = GetMyAwardContestsUseCaseImpl(
        contestWinnerRepository, contestRepository, contestParticipationRepository, awardFeedReader, feedImageRepository
    )

    private companion object {
        const val CONTEST_ID = 7L
        const val MEMBER_PK = 3L
        val ADMIN = ViewerScope.ADMIN
        val PAGE: PageRequest = PageRequest.of(0, 20)
    }
}
