package com.example.mykku.contest.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.application.dto.SetContestWinnersCommand
import com.example.mykku.contest.application.dto.WinnerSelectionCommand
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.contest.exception.ContestException
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.util.MutableClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Clock
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("수상자 선정 UseCase 단위 테스트")
class SetContestWinnersUseCaseImplTest {

    @Mock
    private lateinit var contestRepository: ContestRepository

    @Mock
    private lateinit var contestParticipationRepository: ContestParticipationRepository

    @Mock
    private lateinit var contestWinnerRepository: ContestWinnerRepository

    @Mock
    private lateinit var feedRepository: FeedRepository

    @Mock
    private lateinit var memberRepository: MemberRepository

    private var clock: Clock = Clock.systemDefaultZone()

    private val useCase: SetContestWinnersUseCaseImpl
        get() = SetContestWinnersUseCaseImpl(
            clock,
            contestRepository,
            contestParticipationRepository,
            contestWinnerRepository,
            feedRepository,
            memberRepository
        )

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["0", "4", "1,4"])
    @DisplayName("순위가 1~3 밖인 수상자가 있으면 CN106(DTO 검증이 먼저라 HTTP로는 C101)이고 수상자 저장·삭제와 콘테스트 저장을 하지 않는다")
    fun `execute - 순위가 1~3 밖이면 CN106`(ranks: String) {
        whenever(contestRepository.findByIdForUpdate(CONTEST_ID)).thenReturn(expiredContest())

        val exception = assertThrows<ContestException> { useCase.execute(command(ranks)) }

        assertThat(exception.errorCode).isEqualTo(ContestErrorCode.INVALID_WINNER_RANK)
        verify(contestWinnerRepository, never()).deleteAllByParticipationIds(any())
        verify(contestWinnerRepository, never()).saveAll(any())
        verify(contestRepository, never()).save(any())
    }

    @Test
    @DisplayName("마감 1ns 전이면 다른 검증보다 먼저 CN110이다")
    fun `execute - 마감 1ns 전이면 CN110`() {
        whenever(contestRepository.findByIdForUpdate(CONTEST_ID)).thenReturn(expiredContest())
        clock = MutableClock.fixedAt(EXPIRED_AT.minusNanos(1))

        val exception = assertThrows<ContestException> { useCase.execute(command("0")) }

        assertThat(exception.errorCode).isEqualTo(ContestErrorCode.CONTEST_NOT_EXPIRED)
    }

    @Test
    @DisplayName("마감 시각과 같은 순간이면 종료로 보고 다음 검증(순위)으로 넘어간다")
    fun `execute - 마감 시각과 같으면 종료로 본다`() {
        whenever(contestRepository.findByIdForUpdate(CONTEST_ID)).thenReturn(expiredContest())
        clock = MutableClock.fixedAt(EXPIRED_AT)

        val exception = assertThrows<ContestException> { useCase.execute(command("0")) }

        assertThat(exception.errorCode).isEqualTo(ContestErrorCode.INVALID_WINNER_RANK)
    }

    private fun command(ranks: String): SetContestWinnersCommand {
        val selections = ranks.split(",").mapIndexed { index, rank ->
            WinnerSelectionCommand(
                participationId = index + 1L,
                winnerRank = rank.toInt(),
                awardTitle = null,
                description = ""
            )
        }
        return SetContestWinnersCommand(contestId = CONTEST_ID.value, winners = selections)
    }

    private fun expiredContest(): Contest {
        return Contest.reconstitute(
            id = CONTEST_ID,
            title = "종료된 공모전",
            subTitle = null,
            description = null,
            startedAt = EXPIRED_AT.minusDays(30),
            expiredAt = EXPIRED_AT,
            thumbnailUrl = "https://example.com/thumbnail.jpg",
            status = ContestStatusType.ACTIVE,
            createdAt = EXPIRED_AT.minusDays(31),
            updatedAt = EXPIRED_AT.minusDays(31),
            visibility = ContentVisibility.PUBLIC
        )
    }

    private companion object {
        val CONTEST_ID = ContestId(1L)
        val EXPIRED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 31, 23, 59, 59)
    }
}
