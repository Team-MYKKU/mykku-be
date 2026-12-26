package com.example.mykku.feed.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.board.exception.BoardException
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.web.toUploadFile
import com.example.mykku.feed.application.dto.CreateFeedCommand
import com.example.mykku.feed.application.port.output.FeedContestParticipationPort
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.application.port.output.FeedTagRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.entity.FeedTag
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.image.ImageCleanupPort
import com.example.mykku.image.ImageUploadService
import com.example.mykku.image.dto.ImageUploadResult
import com.example.mykku.image.dto.UploadFile
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.springframework.mock.web.MockMultipartFile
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
    private lateinit var feedContestParticipationPort: FeedContestParticipationPort

    @Mock
    private lateinit var activityEventPublisher: ActivityEventPublisher

    @Mock
    private lateinit var imageCleanupPort: ImageCleanupPort

    private val useCase: CreateFeedUseCaseImpl
        get() = CreateFeedUseCaseImpl(
            feedRepository,
            feedImageRepository,
            feedTagRepository,
            boardRepository,
            imageUploadService,
            feedContestParticipationPort,
            activityEventPublisher,
            imageCleanupPort
        )

    @Test
    @DisplayName("태그를 저장한 뒤 회원·피드 id와 저장한 태그 제목을 참여 기록 포트에 넘기고, FEED_UPLOAD는 그 전에 1번 발행한다")
    fun `저장한 태그로 참여 기록을 위임한다`() {
        stubBoardAndFeedSaving()

        useCase.execute(command(listOf("태그A", "태그B")), member())

        inOrder(activityEventPublisher, feedTagRepository, feedContestParticipationPort) {
            verify(activityEventPublisher).publish(ActivityEvent(MEMBER_PK, ActivityType.FEED_UPLOAD))
            verify(feedTagRepository).saveAll(any(), FeedId(eq(FEED_ID)))
            verify(feedContestParticipationPort)
                .recordParticipation(
                    MEMBER_PK, FEED_ID, listOf("태그A", "태그B"), ViewerScope.GENERAL, ContentVisibility.PUBLIC
                )
        }
        verifyNoMoreInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("참여 기록을 끈 명령(공식 계정 글)은 참여 기록 포트를 부르지 않고 태그는 그대로 저장한다")
    fun `참여 기록을 끄면 콘테스트를 조회하지 않고 태그는 저장한다`() {
        stubBoardAndFeedSaving()

        val result = useCase.execute(command(listOf("태그A")).copy(recordContestParticipation = false), member())

        assertThat(result.tags).containsExactly("태그A")
        verify(feedTagRepository).saveAll(any(), FeedId(eq(FEED_ID)))
        verifyNoInteractions(feedContestParticipationPort)
        verify(activityEventPublisher).publish(ActivityEvent(MEMBER_PK, ActivityType.FEED_UPLOAD))
        verifyNoMoreInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("태그 없이 작성하면 참여 기록 포트를 부르지 않는다")
    fun `태그가 없으면 콘테스트를 조회하지 않는다`() {
        stubBoardAndFeedSaving()

        useCase.execute(command(emptyList()), member())

        verifyNoInteractions(feedContestParticipationPort)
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
        verifyNoInteractions(feedContestParticipationPort, activityEventPublisher)
    }

    @Test
    @DisplayName("작성 범위 밖 게시판은 없는 게시판과 같은 BOARD_NOT_FOUND이고 업로드·저장·발행을 하지 않는다")
    fun `범위 밖 게시판은 BO001이고 업로드하지 않는다`() {
        whenever(boardRepository.findById(BoardId(BOARD_ID))).thenReturn(board(ContentVisibility.TESTER_ONLY))

        val exception = assertThrows<BoardException> {
            useCase.execute(command(listOf("태그A"), images = listOf(image())), member())
        }

        assertThat(exception.errorCode).isEqualTo(BoardErrorCode.BOARD_NOT_FOUND)
        verifyNoInteractions(imageUploadService, feedRepository, feedImageRepository, feedTagRepository)
        verifyNoInteractions(feedContestParticipationPort, activityEventPublisher)
    }

    @Test
    @DisplayName("게시판 판정 범위(boardScope)가 어드민이면 비공개 게시판에도 쓰고, 참여 기록 범위는 작성 회원의 범위다(섞지 않는다)")
    fun `게시판 범위와 참여 범위는 따로다`() {
        stubBoardAndFeedSaving(ContentVisibility.PRIVATE)

        useCase.execute(command(listOf("태그A")).copy(boardScope = ViewerScope.ADMIN), member())

        verify(feedContestParticipationPort)
            .recordParticipation(MEMBER_PK, FEED_ID, listOf("태그A"), ViewerScope.GENERAL, ContentVisibility.PRIVATE)
    }

    @Test
    @DisplayName("현재 동작: 참여 기록(진행 중 콘테스트 판정 시각 읽기)은 이미지 업로드가 끝난 뒤에 한다")
    fun `콘테스트 판정 시각은 업로드 뒤에 읽는다`() {
        stubBoardAndFeedSaving()
        whenever(imageUploadService.uploadImages(any(), eq("feed-images"))).thenReturn(
            listOf(ImageUploadResult(url = "https://example.com/1.jpg", width = 1, height = 1))
        )

        useCase.execute(command(listOf("태그A"), images = listOf(image())), member())

        inOrder(imageUploadService, feedContestParticipationPort) {
            verify(imageUploadService).uploadImages(any(), eq("feed-images"))
            verify(feedContestParticipationPort)
                .recordParticipation(MEMBER_PK, FEED_ID, listOf("태그A"), ViewerScope.GENERAL, ContentVisibility.PUBLIC)
        }
    }

    private fun stubBoardAndFeedSaving(visibility: ContentVisibility = ContentVisibility.PUBLIC) {
        whenever(boardRepository.findById(BoardId(BOARD_ID))).thenReturn(board(visibility))
        whenever(feedRepository.save(any(), eq(BOARD_ID), eq(MEMBER_PK))).thenReturn(savedFeed())
        whenever(feedTagRepository.saveAll(any(), FeedId(eq(FEED_ID)))).thenAnswer { it.getArgument<List<FeedTag>>(0) }
    }

    private fun command(tags: List<String>, images: List<UploadFile> = emptyList()) = CreateFeedCommand(
        title = "제목",
        content = "내용",
        boardId = BOARD_ID,
        images = images,
        tags = tags,
        boardScope = ViewerScope.GENERAL
    )

    private fun image(): UploadFile =
        MockMultipartFile("images", "image.png", "image/png", "fake-image".toByteArray()).toUploadFile()

    private fun board(visibility: ContentVisibility = ContentVisibility.PUBLIC): Board =
        Board.reconstitute(BoardId(BOARD_ID), "게시판", "logo.png", NOW, NOW, visibility = visibility)

    private fun savedFeed(): Feed = Feed.reconstitute(
        id = FEED_ID,
        title = "제목",
        content = "내용",
        likeCount = 0,
        commentCount = 0,
        boardId = BOARD_ID,
        memberPk = MEMBER_PK,
        createdAt = NOW,
        updatedAt = NOW
    )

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
        createdAt = NOW
    )

    private companion object {
        const val MEMBER_PK = 1L
        const val BOARD_ID = 3L
        const val FEED_ID = 10L
        val NOW: LocalDateTime = LocalDateTime.of(2026, 1, 1, 12, 0)
    }
}
