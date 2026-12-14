package com.example.mykku.feed.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.board.exception.BoardException
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.application.port.output.ContestTagRepository
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.entity.ContestParticipation
import com.example.mykku.contest.domain.entity.ContestTag
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.domain.vo.ContestTagId
import com.example.mykku.feed.application.dto.CreateFeedCommand
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.application.port.output.FeedTagRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.entity.FeedTag
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.image.ImageCleanupPort
import com.example.mykku.image.ImageUploadService
import com.example.mykku.image.dto.ImageUploadResult
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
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
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.springframework.mock.web.MockMultipartFile
import org.springframework.web.multipart.MultipartFile
import java.time.Clock
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("피드 작성 UseCase 단위 테스트")
class CreateFeedUseCaseImplTest {

    @Mock
    private lateinit var feedRepository: FeedRepository

    @Mock
    private lateinit var feedImageRepository: FeedImageRepository

    @Mock
    private lateinit var feedTagRepository: FeedTagRepository

    @Mock
    private lateinit var boardRepository: BoardRepository

    @Mock
    private lateinit var imageUploadService: ImageUploadService

    @Mock
    private lateinit var contestRepository: ContestRepository

    @Mock
    private lateinit var contestTagRepository: ContestTagRepository

    @Mock
    private lateinit var contestParticipationRepository: ContestParticipationRepository

    @Mock
    private lateinit var activityEventPublisher: ActivityEventPublisher

    @Mock
    private lateinit var imageCleanupPort: ImageCleanupPort

    private var clock: Clock = Clock.systemDefaultZone()

    private val useCase: CreateFeedUseCaseImpl
        get() = CreateFeedUseCaseImpl(
            clock,
            feedRepository,
            feedImageRepository,
            feedTagRepository,
            boardRepository,
            imageUploadService,
            contestRepository,
            contestTagRepository,
            contestParticipationRepository,
            activityEventPublisher,
            imageCleanupPort
        )

    @Test
    @DisplayName("두 콘테스트의 요구 태그를 함께 만족하면 참여를 두 번 저장하고 CONTEST_PARTICIPATE 2번, FEED_UPLOAD 1번을 발행한다")
    fun `두 콘테스트를 함께 만족하면 CONTEST_PARTICIPATE를 두 번 발행한다`() {
        stubBoardAndFeedSaving()
        stubActiveContests(mapOf(1L to listOf("태그A"), 2L to listOf("태그A", "태그B")))

        useCase.execute(command(listOf("태그A", "태그B")), member())

        val saved = argumentCaptor<ContestParticipation>()
        verify(contestParticipationRepository, times(2)).save(saved.capture())
        assertThat(saved.allValues.map { listOf(it.contestId.value, it.feedId, it.memberId) })
            .containsExactly(listOf(1L, FEED_ID, MEMBER_PK), listOf(2L, FEED_ID, MEMBER_PK))
        verify(activityEventPublisher, times(2)).publish(ActivityEvent(MEMBER_PK, ActivityType.CONTEST_PARTICIPATE))
        verify(activityEventPublisher).publish(ActivityEvent(MEMBER_PK, ActivityType.FEED_UPLOAD))
        verifyNoMoreInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("콘테스트마다 자기 요구 태그로 판정해 한 콘테스트만 만족하면 그 참여만 저장하고 CONTEST_PARTICIPATE를 1번 발행한다")
    fun `한 콘테스트만 만족하면 그 콘테스트 참여만 저장한다`() {
        stubBoardAndFeedSaving()
        stubActiveContests(mapOf(1L to listOf("태그A"), 2L to listOf("태그A", "태그B")))

        useCase.execute(command(listOf("태그A")), member())

        val saved = argumentCaptor<ContestParticipation>()
        verify(contestParticipationRepository).save(saved.capture())
        assertThat(saved.allValues.map { listOf(it.contestId.value, it.feedId, it.memberId) })
            .containsExactly(listOf(1L, FEED_ID, MEMBER_PK))
        verify(activityEventPublisher).publish(ActivityEvent(MEMBER_PK, ActivityType.CONTEST_PARTICIPATE))
        verify(activityEventPublisher).publish(ActivityEvent(MEMBER_PK, ActivityType.FEED_UPLOAD))
        verifyNoMoreInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("같은 회원·콘테스트·피드의 참여가 이미 있으면 참여를 저장하지 않고 CONTEST_PARTICIPATE를 발행하지 않는다")
    fun `이미 참여 기록이 있으면 저장과 CONTEST_PARTICIPATE를 건너뛴다`() {
        stubBoardAndFeedSaving()
        stubActiveContests(mapOf(1L to listOf("태그A")))
        whenever(
            contestParticipationRepository.existsByMemberIdAndContestIdAndFeedId(MEMBER_PK, ContestId(1L), FEED_ID)
        ).thenReturn(true)

        useCase.execute(command(listOf("태그A")), member())

        verify(contestParticipationRepository, never()).save(any())
        verify(activityEventPublisher).publish(ActivityEvent(MEMBER_PK, ActivityType.FEED_UPLOAD))
        verifyNoMoreInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("참여 기록을 끈 명령(공식 계정 글)은 콘테스트 태그를 만족해도 콘테스트를 조회·저장하지 않고 태그는 그대로 저장한다")
    fun `참여 기록을 끄면 콘테스트를 조회하지 않고 태그는 저장한다`() {
        stubBoardAndFeedSaving()

        val result = useCase.execute(command(listOf("태그A")).copy(recordContestParticipation = false), member())

        assertThat(result.tags).containsExactly("태그A")
        verify(feedTagRepository).saveAll(any(), FeedId(eq(FEED_ID)))
        verifyNoInteractions(contestRepository, contestTagRepository, contestParticipationRepository)
        verify(activityEventPublisher).publish(ActivityEvent(MEMBER_PK, ActivityType.FEED_UPLOAD))
        verifyNoMoreInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("태그 없이 작성하면 콘테스트·콘테스트 태그·참여 저장소를 부르지 않는다")
    fun `태그가 없으면 콘테스트를 조회하지 않는다`() {
        stubBoardAndFeedSaving()

        useCase.execute(command(emptyList()), member())

        verifyNoInteractions(contestRepository, contestTagRepository, contestParticipationRepository)
        verify(activityEventPublisher).publish(ActivityEvent(MEMBER_PK, ActivityType.FEED_UPLOAD))
        verifyNoMoreInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("게시판이 없으면 BOARD_NOT_FOUND이고 이미지 업로드, 피드·이미지·태그·참여 저장, 이벤트 발행을 하지 않는다")
    fun `게시판이 없으면 BO001이고 업로드·저장·발행을 하지 않는다`() {
        val command = command(listOf("태그A"), images = listOf(image()))

        val exception = assertThrows<BoardException> { useCase.execute(command, member()) }

        assertThat(exception.errorCode).isEqualTo(BoardErrorCode.BOARD_NOT_FOUND)
        verify(boardRepository).findById(BoardId(BOARD_ID))
        verifyNoInteractions(imageUploadService, feedRepository, feedImageRepository, feedTagRepository)
        verifyNoInteractions(contestRepository, contestTagRepository, contestParticipationRepository)
        verifyNoInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("현재 동작: 진행 중 콘테스트 판정 시각은 이미지 업로드가 끝난 뒤에 읽는다(업로드 도중 마감된 콘테스트는 참여하지 않는다)")
    fun `콘테스트 판정 시각은 업로드 뒤에 읽는다`() {
        stubBoardAndFeedSaving()
        stubActiveContests(mapOf(1L to listOf("태그A")))
        var uploadFinishedAt: LocalDateTime? = null
        whenever(imageUploadService.uploadImages(any(), eq("feed-images"))).thenAnswer {
            uploadFinishedAt = LocalDateTime.now()
            listOf(ImageUploadResult(url = "https://example.com/1.jpg", width = 1, height = 1))
        }

        useCase.execute(command(listOf("태그A"), images = listOf(image())), member())

        val judgedAt = argumentCaptor<LocalDateTime>()
        verify(contestRepository).findByStatusAndExpiredAtAfter(eq(ContestStatusType.ACTIVE), judgedAt.capture())
        assertThat(judgedAt.firstValue).isAfterOrEqualTo(uploadFinishedAt)
    }

    @Test
    @DisplayName("업로드 도중 시계가 마감 시각에 닿으면, 콘테스트 판정에는 그 마감 시각이 쓰인다(expiredAt > now라 참여하지 않는다)")
    fun `업로드 도중 마감되면 마감 시각으로 판정한다`() {
        val mutableClock = MutableClock().also { it.set(NOW) }
        clock = mutableClock
        stubBoardAndFeedSaving()
        whenever(contestRepository.findByStatusAndExpiredAtAfter(eq(ContestStatusType.ACTIVE), any()))
            .thenReturn(emptyList())
        whenever(imageUploadService.uploadImages(any(), eq("feed-images"))).thenAnswer {
            mutableClock.set(NOW.plusDays(7))
            listOf(ImageUploadResult(url = "https://example.com/1.jpg", width = 1, height = 1))
        }

        useCase.execute(command(listOf("태그A"), images = listOf(image())), member())

        verify(contestRepository).findByStatusAndExpiredAtAfter(ContestStatusType.ACTIVE, NOW.plusDays(7))
        verifyNoInteractions(contestParticipationRepository)
    }

    private fun stubBoardAndFeedSaving() {
        whenever(boardRepository.findById(BoardId(BOARD_ID))).thenReturn(board())
        whenever(feedRepository.save(any(), eq(BOARD_ID), eq(MEMBER_PK))).thenReturn(savedFeed())
        whenever(feedTagRepository.saveAll(any(), FeedId(eq(FEED_ID)))).thenAnswer { it.getArgument<List<FeedTag>>(0) }
    }

    private fun stubActiveContests(tagsByContest: Map<Long, List<String>>) {
        val contests = tagsByContest.keys.map(::contest)
        val tags = tagsByContest.flatMap { (contestId, titles) -> titles.map { contestTag(contestId, it) } }
        whenever(contestRepository.findByStatusAndExpiredAtAfter(eq(ContestStatusType.ACTIVE), any()))
            .thenReturn(contests)
        whenever(contestTagRepository.findByContestIds(contests.map { it.id })).thenReturn(tags)
    }

    private fun command(tags: List<String>, images: List<MultipartFile> = emptyList()) = CreateFeedCommand(
        title = "제목",
        content = "내용",
        boardId = BOARD_ID,
        images = images,
        tags = tags
    )

    private fun image(): MultipartFile =
        MockMultipartFile("images", "image.png", "image/png", "fake-image".toByteArray())

    private fun board(): Board = Board.reconstitute(BoardId(BOARD_ID), "게시판", "logo.png", NOW, NOW)

    private fun savedFeed(): Feed = Feed.reconstitute(
        id = FEED_ID,
        title = "제목",
        content = "내용",
        likeCount = 0,
        commentCount = 0,
        boardId = BOARD_ID,
        memberId = MEMBER_PK,
        createdAt = NOW,
        updatedAt = NOW
    )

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
        updatedAt = NOW
    )

    private fun contestTag(contestId: Long, title: String): ContestTag =
        ContestTag.reconstitute(ContestTagId(0L), title, ContestId(contestId), NOW, NOW)

    private fun member(): Member = Member.reconstitute(
        id = MEMBER_PK,
        memberId = "tester",
        nickname = "테스터",
        roleId = null,
        profileImage = "",
        provider = SocialProvider.GOOGLE,
        socialId = "social-1",
        email = "tester@test.com",
        password = null,
        emailVerified = true,
        createdAt = NOW,
        updatedAt = NOW
    )

    private companion object {
        const val MEMBER_PK = 1L
        const val BOARD_ID = 3L
        const val FEED_ID = 10L
        val NOW: LocalDateTime = LocalDateTime.of(2026, 1, 1, 12, 0)
    }
}
