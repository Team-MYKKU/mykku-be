package com.example.mykku.feed.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.web.toUploadFile
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.feed.application.dto.UpdateFeedCommand
import com.example.mykku.feed.application.port.output.FeedBlockFilterPort
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.port.output.FeedContestTagPort
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedOwner
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.application.port.output.FeedTagRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.entity.FeedImage
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.image.ImageCleanupPort
import com.example.mykku.image.ImageUploadService
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.role.application.usecase.RepresentativeRoleReader
import java.time.LocalDateTime
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.mock.web.MockMultipartFile
import com.example.mykku.image.dto.UploadFile

@ExtendWith(MockitoExtension::class)
@DisplayName("피드 수정 UseCase 단위 테스트")
class UpdateFeedUseCaseImplTest {

    @Mock
    private lateinit var feedRepository: FeedRepository

    @Mock
    private lateinit var feedImageRepository: FeedImageRepository

    @Mock
    private lateinit var feedTagRepository: FeedTagRepository

    @Mock
    private lateinit var feedCommentRepository: FeedCommentRepository

    @Mock
    private lateinit var boardRepository: BoardRepository

    @Mock
    private lateinit var representativeRoleReader: RepresentativeRoleReader

    @Mock
    private lateinit var feedContestTagPort: FeedContestTagPort

    @Mock
    private lateinit var imageUploadService: ImageUploadService

    @Mock
    private lateinit var likeFeedRepository: LikeFeedRepository

    @Mock
    private lateinit var feedBlockFilterPort: FeedBlockFilterPort

    @Mock
    private lateinit var imageCleanupPort: ImageCleanupPort

    private val useCase: UpdateFeedUseCaseImpl by lazy {
        val assembler = FeedDetailAssembler(
            representativeRoleReader, feedContestTagPort, likeFeedRepository, feedCommentRepository, feedBlockFilterPort
        )
        val writer = FeedUpdateWriter(
            feedRepository, feedImageRepository, feedTagRepository, imageCleanupPort, assembler,
            FeedVisibilityGuard(boardRepository, feedCommentRepository)
        )
        UpdateFeedUseCaseImpl(
            FeedUpdatePrecheck(feedRepository, feedImageRepository), imageUploadService, imageCleanupPort, writer
        )
    }

    @BeforeEach
    fun setUp() {
        whenever(feedRepository.findOwner(FeedId.of(FEED_ID))).thenReturn(FeedOwner(OWNER_PK))
    }

    @Test
    @DisplayName("작성자가 아니면 FEED_FORBIDDEN_ACCESS이고 태그·이미지 변경, 이미지 업로드, 피드 저장을 하지 않는다")
    fun `작성자가 아니면 FD201이고 아무것도 바꾸지 않는다`() {
        val command = command(deleteImageIds = listOf(IMAGE_ID), newImages = listOf(newImage()))

        val exception = assertThrows<FeedException> { useCase.execute(command, member(OTHER_PK)) }

        assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_FORBIDDEN_ACCESS)
        verify(feedTagRepository, never()).deleteAllByFeedId(FeedId(any()))
        verify(feedTagRepository, never()).saveAll(any(), FeedId(any()))
        verify(feedImageRepository, never()).saveAll(any(), FeedId(any()))
        verify(feedImageRepository, never()).deleteAllByIds(any())
        verify(imageUploadService, never()).uploadImages(any(), any())
        verify(feedRepository, never()).update(any())
    }

    @Test
    @DisplayName("이미지 삭제 포트에는 조회 결과가 아니라 요청한 deleteImageIds를 순서 그대로 넘긴다")
    fun `deleteAllByIds에는 요청한 deleteImageIds를 순서 그대로 넘긴다`() {
        val requested = listOf(3L, 1L, 2L)
        whenever(feedImageRepository.countByFeedId(FeedId.of(FEED_ID))).thenReturn(3)
        whenever(feedImageRepository.countByIdInAndFeedId(requested, FeedId.of(FEED_ID))).thenReturn(3)
        whenever(feedRepository.findByIdForUpdate(FeedId.of(FEED_ID))).thenReturn(feed())
        whenever(feedImageRepository.findByFeedId(FeedId.of(FEED_ID))).thenReturn(images(1L, 2L, 3L))
        whenever(feedImageRepository.findAllByIdInAndFeedId(requested, FeedId.of(FEED_ID)))
            .thenReturn(images(1L, 2L, 3L))
        whenever(feedRepository.update(any())).thenAnswer { it.getArgument<Feed>(0) }
        whenever(boardRepository.findById(BoardId(BOARD_ID))).thenReturn(board())

        useCase.execute(command(requested, newImages = emptyList(), tags = null), member(OWNER_PK))

        verify(feedImageRepository).deleteAllByIds(listOf(3L, 1L, 2L))
    }

    private fun command(
        deleteImageIds: List<Long>,
        newImages: List<UploadFile>,
        tags: List<String>? = listOf("새태그")
    ) = UpdateFeedCommand(
        feedId = FEED_ID,
        title = "새 제목",
        content = "새 내용",
        tags = tags,
        deleteImageIds = deleteImageIds,
        newImages = newImages,
        boardScope = ViewerScope.GENERAL
    )

    private fun newImage(): UploadFile =
        MockMultipartFile("images", "new.png", "image/png", "fake-image".toByteArray()).toUploadFile()

    private fun images(vararg ids: Long): List<FeedImage> =
        ids.map { FeedImage.reconstitute(it, "https://cdn.example.com/feed/$it.jpg", 10, 10, FEED_ID, NOW, NOW) }

    private fun board(): Board =
        Board.reconstitute(BoardId(BOARD_ID), "게시판", "logo.png", NOW, NOW, visibility = ContentVisibility.PUBLIC)

    private fun feed(): Feed = Feed.reconstitute(
        id = FEED_ID,
        title = "제목",
        content = "내용",
        likeCount = 0,
        commentCount = 0,
        boardId = BOARD_ID,
        memberPk = OWNER_PK,
        createdAt = NOW,
        updatedAt = NOW
    )

    private fun member(pk: Long): Member = Member.reconstitute(
        id = pk,
        memberId = "member$pk",
        nickname = "회원$pk",
        roleId = null,
        profileImage = "",
        provider = SocialProvider.GOOGLE,
        socialId = "social-$pk",
        email = "member$pk@test.com",
        password = null,
        emailVerified = true,
        createdAt = NOW
    )

    private companion object {
        const val FEED_ID = 10L
        const val BOARD_ID = 3L
        const val OWNER_PK = 1L
        const val OTHER_PK = 2L
        const val IMAGE_ID = 5L
        val NOW: LocalDateTime = LocalDateTime.of(2026, 1, 1, 12, 0)
    }
}
