package com.example.mykku.contest.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.application.dto.RecordContestParticipationCommand
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.application.port.output.ContestTagRepository
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.entity.ContestParticipation
import com.example.mykku.contest.domain.entity.ContestTag
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.domain.vo.ContestTagId
import com.example.mykku.util.MutableClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("콘테스트 자동 참여 기록 UseCase 단위 테스트 (ARCH-19, 피드 작성에서 옮김)")
class RecordContestParticipationUseCaseImplTest {

    @Mock
    private lateinit var contestRepository: ContestRepository

    @Mock
    private lateinit var contestTagRepository: ContestTagRepository

    @Mock
    private lateinit var contestParticipationRepository: ContestParticipationRepository

    @Mock
    private lateinit var activityEventPublisher: ActivityEventPublisher

    private val clock = MutableClock().also { it.set(NOW) }

    private val useCase: RecordContestParticipationUseCaseImpl
        get() = RecordContestParticipationUseCaseImpl(
            clock,
            contestRepository,
            contestTagRepository,
            contestParticipationRepository,
            activityEventPublisher
        )

    @Test
    @DisplayName("두 콘테스트의 요구 태그를 함께 만족하면 참여를 콘테스트 순서대로 저장하고 저장마다 CONTEST_PARTICIPATE를 발행한다")
    fun `두 콘테스트를 함께 만족하면 CONTEST_PARTICIPATE를 두 번 발행한다`() {
        stubActiveContests(mapOf(1L to listOf("태그A"), 2L to listOf("태그A", "태그B")))

        useCase.execute(command(listOf("태그A", "태그B")))

        val saved = argumentCaptor<ContestParticipation>()
        verify(contestParticipationRepository, times(2)).save(saved.capture())
        assertThat(saved.allValues.map { listOf(it.contestId.value, it.feedId, it.memberPk) })
            .containsExactly(listOf(1L, FEED_ID, MEMBER_PK), listOf(2L, FEED_ID, MEMBER_PK))
        inOrder(contestParticipationRepository, activityEventPublisher) {
            verify(contestParticipationRepository).save(saved.firstValue)
            verify(activityEventPublisher).publish(ActivityEvent(MEMBER_PK, ActivityType.CONTEST_PARTICIPATE))
            verify(contestParticipationRepository).save(saved.secondValue)
            verify(activityEventPublisher).publish(ActivityEvent(MEMBER_PK, ActivityType.CONTEST_PARTICIPATE))
        }
        verifyNoMoreInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("콘테스트마다 자기 요구 태그로 판정해 한 콘테스트만 만족하면 그 참여만 저장하고 CONTEST_PARTICIPATE를 1번 발행한다")
    fun `한 콘테스트만 만족하면 그 콘테스트 참여만 저장한다`() {
        stubActiveContests(mapOf(1L to listOf("태그A"), 2L to listOf("태그A", "태그B")))

        useCase.execute(command(listOf("태그A", "태그A")))

        val saved = argumentCaptor<ContestParticipation>()
        verify(contestParticipationRepository).save(saved.capture())
        assertThat(saved.allValues.map { listOf(it.contestId.value, it.feedId, it.memberPk) })
            .containsExactly(listOf(1L, FEED_ID, MEMBER_PK))
        verify(activityEventPublisher).publish(ActivityEvent(MEMBER_PK, ActivityType.CONTEST_PARTICIPATE))
        verifyNoMoreInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("같은 회원·콘테스트·피드의 참여가 이미 있으면 참여를 저장하지 않고 CONTEST_PARTICIPATE를 발행하지 않는다")
    fun `이미 참여 기록이 있으면 저장과 CONTEST_PARTICIPATE를 건너뛴다`() {
        stubActiveContests(mapOf(1L to listOf("태그A")))
        whenever(
            contestParticipationRepository.existsByMemberIdAndContestIdAndFeedId(MEMBER_PK, ContestId(1L), FEED_ID)
        ).thenReturn(true)

        useCase.execute(command(listOf("태그A")))

        verify(contestParticipationRepository, never()).save(any())
        verifyNoInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("진행 중 콘테스트가 없으면 콘테스트 태그와 참여를 읽지 않는다")
    fun `진행 중 콘테스트가 없으면 태그를 읽지 않는다`() {
        whenever(activeContests { any() }).thenReturn(emptyList())

        useCase.execute(command(listOf("태그A")))

        verifyNoInteractions(contestTagRepository, contestParticipationRepository, activityEventPublisher)
    }

    @Test
    @DisplayName("판정 시각은 호출 시점의 시계 값이다(업로드 도중 마감 시각에 닿으면 그 시각으로 판정한다)")
    fun `업로드 도중 마감되면 마감 시각으로 판정한다`() {
        whenever(activeContests { any() }).thenReturn(emptyList())
        clock.set(NOW.plusDays(7))

        useCase.execute(command(listOf("태그A")))

        verify(contestRepository)
            .findByStatusAndExpiredAtAfterAndVisibilityIn(ContestStatusType.ACTIVE, NOW.plusDays(7), PUBLIC_ONLY)
    }

    @Test
    @DisplayName("작성자가 테스터면 공개·테스터만 콘테스트를 진행 중 후보로 읽는다(작성자 보는 범위)")
    fun `테스터 작성자는 테스터만 콘테스트까지 본다`() {
        whenever(contestRepository.findByStatusAndExpiredAtAfterAndVisibilityIn(any(), any(), any()))
            .thenReturn(emptyList())

        useCase.execute(command(listOf("태그A")).copy(scope = ViewerScope.TESTER))

        verify(contestRepository).findByStatusAndExpiredAtAfterAndVisibilityIn(
            ContestStatusType.ACTIVE, NOW, setOf(ContentVisibility.PUBLIC, ContentVisibility.TESTER_ONLY)
        )
    }

    @Test
    @DisplayName("테스터만 게시판 글은 테스터 작성자라도 테스터만 콘테스트만 진행 중 후보로 읽는다(D9)")
    fun `테스터만 게시판 글은 테스터만 콘테스트만`() {
        whenever(contestRepository.findByStatusAndExpiredAtAfterAndVisibilityIn(any(), any(), any()))
            .thenReturn(emptyList())

        useCase.execute(command(listOf("태그A"), ContentVisibility.TESTER_ONLY).copy(scope = ViewerScope.TESTER))

        verify(contestRepository).findByStatusAndExpiredAtAfterAndVisibilityIn(
            ContestStatusType.ACTIVE, NOW, setOf(ContentVisibility.TESTER_ONLY)
        )
    }

    @Test
    @DisplayName("작성자 범위와 게시판 공개 상태가 겹치지 않으면(예: 일반 작성자의 비공개 게시판 글) 콘테스트를 읽지 않는다")
    fun `대상 공개 상태가 비면 콘테스트를 읽지 않는다`() {
        useCase.execute(command(listOf("태그A"), ContentVisibility.PRIVATE))

        verifyNoInteractions(contestRepository, contestTagRepository, contestParticipationRepository)
        verifyNoInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("어드민 보는 범위로 부르면 콘테스트를 읽기 전에 IllegalStateException이다(피드 작성자는 앱 회원뿐이다)")
    fun `어드민 범위는 거부한다`() {
        assertThrows<IllegalStateException> {
            useCase.execute(command(listOf("태그A")).copy(scope = ViewerScope.ADMIN))
        }

        verifyNoInteractions(contestRepository, contestTagRepository, contestParticipationRepository)
    }

    private fun stubActiveContests(tagsByContest: Map<Long, List<String>>) {
        val contests = tagsByContest.keys.map(::contest)
        val tags = tagsByContest.flatMap { (contestId, titles) -> titles.map { contestTag(contestId, it) } }
        whenever(activeContests { eq(NOW) }).thenReturn(contests)
        whenever(contestTagRepository.findByContestIds(contests.map { it.id })).thenReturn(tags)
    }

    private fun activeContests(at: () -> LocalDateTime) = contestRepository
        .findByStatusAndExpiredAtAfterAndVisibilityIn(eq(ContestStatusType.ACTIVE), at(), eq(PUBLIC_ONLY))

    private fun command(tags: List<String>, boardVisibility: ContentVisibility = ContentVisibility.PUBLIC) =
        RecordContestParticipationCommand(MEMBER_PK, FEED_ID, tags, ViewerScope.GENERAL, boardVisibility)

    private fun contest(id: Long): Contest = Contest.reconstitute(
        id = ContestId(id),
        title = "콘테스트",
        subTitle = null,
        description = null,
        startedAt = NOW.minusDays(1),
        expiredAt = NOW.plusDays(7),
        thumbnailUrl = "https://example.com/thumbnail.jpg",
        status = ContestStatusType.ACTIVE,
        createdAt = NOW,
        updatedAt = NOW,
        visibility = ContentVisibility.PUBLIC
    )

    private fun contestTag(contestId: Long, title: String): ContestTag =
        ContestTag.reconstitute(ContestTagId(0L), title, ContestId(contestId), NOW, NOW)

    private companion object {
        val PUBLIC_ONLY = setOf(ContentVisibility.PUBLIC)
        const val MEMBER_PK = 1L
        const val FEED_ID = 10L
        val NOW: LocalDateTime = LocalDateTime.of(2026, 1, 1, 12, 0)
    }
}
