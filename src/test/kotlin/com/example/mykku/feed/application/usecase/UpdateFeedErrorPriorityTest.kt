package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.exception.BaseException
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.common.web.toUploadFile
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
import com.example.mykku.image.ImageCleanupPort
import com.example.mykku.image.ImageUploadService
import com.example.mykku.image.dto.ImageUploadResult
import com.example.mykku.image.dto.UploadFile
import com.example.mykku.image.exception.ImageErrorCode
import com.example.mykku.image.exception.ImageException
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.role.application.usecase.RepresentativeRoleReader
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.springframework.mock.web.MockMultipartFile
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName(
    "피드 수정 에러 우선순위 현재 동작 - FD001→FD201→FD102→FD101→FD103→업로드(IM1xx)→FD108→C101(태그 null 원소)→FD104→" +
        "FD106/107→저장→BO001 " +
        "(두 오류를 함께 넣어 앞 코드가 나오고 뒤 단계 포트를 부르지 않음을 고정, READ-22 기준. " +
        "FD103까지는 업로드 전 사전 검사, FD108부터는 피드 행을 잠근 쓰기 트랜잭션이다 BUG-20. " +
        "사전 검사의 FD102·FD101·FD103 거절은 피드 행을 잠그고 같은 검사를 다시 한 결과다, 교차 리뷰)"
)
class UpdateFeedErrorPriorityTest {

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

    @Test
    @DisplayName("FD001 - 없는 피드면 작성자·이미지 수가 함께 틀려도 FD001이고 다른 포트를 부르지 않는다")
    fun `FD001이 FD201·FD102보다 먼저다`() {
        whenever(feedRepository.findOwner(FeedId.of(FEED_ID))).thenReturn(null)

        assertCode(command(newImages = images(11)), OTHER_PK, FeedErrorCode.FEED_NOT_FOUND)

        verifyNoMoreInteractions(feedRepository)
        verifyNoInteractions(feedImageRepository, feedTagRepository, imageUploadService, imageCleanupPort)
    }

    @Test
    @DisplayName("FD201 - 작성자가 아니면 이미지 수가 10장을 넘어도 FD201이고 이미지 수를 세지 않으며 피드 행을 잠그지 않는다")
    fun `FD201이 FD102보다 먼저다`() {
        stubOwner()

        assertCode(command(newImages = images(11)), OTHER_PK, FeedErrorCode.FEED_FORBIDDEN_ACCESS)

        verifyNoMoreInteractions(feedRepository)
        verifyNoInteractions(feedImageRepository, feedTagRepository, imageUploadService, imageCleanupPort)
    }

    @Test
    @DisplayName("FD102 - 최종 이미지가 10장을 넘으면 내용이 1000자를 넘어도 잠근 뒤 다시 세어 FD102이고 삭제·업로드하지 않는다")
    fun `FD102가 FD101보다 먼저다`() {
        stubWritable()
        whenever(feedImageRepository.countByFeedId(FeedId.of(FEED_ID))).thenReturn(10)

        val command = command(content = TOO_LONG_CONTENT, newImages = images(1))

        assertCode(command, OWNER_PK, FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED)

        verifyLockedRecount()
        verifyNoMoreInteractions(feedImageRepository)
        verifyNoInteractions(feedTagRepository, imageUploadService, imageCleanupPort)
    }

    @Test
    @DisplayName("FD101 - 내용이 1000자를 넘으면 남의 이미지 ID를 지우려 해도 잠근 뒤 다시 검사해 FD101이고 삭제할 이미지를 찾지 않는다")
    fun `FD101이 FD103보다 먼저다`() {
        stubWritable()
        whenever(feedImageRepository.countByFeedId(FeedId.of(FEED_ID))).thenReturn(1)

        val command = command(content = TOO_LONG_CONTENT, deleteImageIds = listOf(99L))

        assertCode(command, OWNER_PK, FeedErrorCode.FEED_CONTENT_TOO_LONG)

        verifyLockedRecount()
        verifyNoMoreInteractions(feedImageRepository)
        verifyNoInteractions(feedTagRepository, imageUploadService, imageCleanupPort)
    }

    @Test
    @DisplayName("FD103 - 지울 이미지가 이 피드 것이 아니면 새 이미지가 업로드에 실패할 파일이어도 잠근 뒤 다시 세어 FD103이고 업로드하지 않는다")
    fun `FD103이 업로드 오류보다 먼저다`() {
        stubWritable()
        whenever(feedImageRepository.countByFeedId(FeedId.of(FEED_ID))).thenReturn(1)
        whenever(feedImageRepository.countByIdInAndFeedId(listOf(99L), FeedId.of(FEED_ID))).thenReturn(0)

        val command = command(deleteImageIds = listOf(99L), newImages = images(1))

        assertCode(command, OWNER_PK, FeedErrorCode.FEED_IMAGE_NOT_FOUND)

        verify(feedImageRepository, times(2)).countByIdInAndFeedId(listOf(99L), FeedId.of(FEED_ID))
        verifyLockedRecount()
        verifyNoInteractions(feedTagRepository, imageUploadService, imageCleanupPort)
    }

    @Test
    @DisplayName("사전 검사가 FD102로 거절했어도 피드 행을 잠그고 다시 보니 그사이 지워졌으면 다시 검사한 결과인 FD001이다")
    fun `잠근 뒤 다시 검사한 FD001을 낸다`() {
        stubOwner()
        whenever(feedImageRepository.countByFeedId(FeedId.of(FEED_ID))).thenReturn(10)

        assertCode(command(newImages = images(1)), OWNER_PK, FeedErrorCode.FEED_NOT_FOUND)

        verify(feedRepository).findByIdForUpdate(FeedId.of(FEED_ID))
        verifyNoInteractions(feedTagRepository, imageUploadService, imageCleanupPort)
    }

    @Test
    @DisplayName("사전 검사가 FD101로 거절했어도 잠그고 다시 세니 이미지가 10장을 넘으면 앞 순위인 FD102다(차례로 보낸 결과)")
    fun `잠근 뒤 다시 검사한 앞 순위 오류를 낸다`() {
        stubWritable()
        whenever(feedImageRepository.countByFeedId(FeedId.of(FEED_ID))).thenReturn(1, 10)

        val command = command(content = TOO_LONG_CONTENT, newImages = images(1))

        assertCode(command, OWNER_PK, FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED)

        verifyLockedRecount()
        verifyNoInteractions(feedTagRepository, imageUploadService, imageCleanupPort)
    }

    @Test
    @DisplayName("FD001(숨김) - 사전 검사가 피드 바로 뒤에 게시판 공개 상태를 읽어 범위 밖이면 남의 글·이미지 초과여도 FD001이다")
    fun `숨김 게시판 FD001이 FD201보다 먼저다`() {
        whenever(feedRepository.findOwner(FeedId.of(FEED_ID))).thenReturn(FeedOwner(OWNER_PK))
        whenever(feedRepository.findBoardVisibilityById(FeedId.of(FEED_ID))).thenReturn(ContentVisibility.PRIVATE)

        assertCode(command(newImages = images(11)), OTHER_PK, FeedErrorCode.FEED_NOT_FOUND)

        verifyNoMoreInteractions(feedRepository)
        verifyNoInteractions(feedImageRepository, feedTagRepository, imageUploadService, imageCleanupPort)
    }

    @Test
    @DisplayName("사전 검사가 FD102로 거절했어도 피드 행을 잠그고 다시 볼 때 게시판이 숨겨졌으면 다시 검사한 결과인 FD001이다")
    fun `잠근 뒤 다시 검사한 숨김 FD001을 낸다`() {
        whenever(feedRepository.findOwner(FeedId.of(FEED_ID))).thenReturn(FeedOwner(OWNER_PK))
        whenever(feedRepository.findBoardVisibilityById(FeedId.of(FEED_ID)))
            .thenReturn(ContentVisibility.PUBLIC, ContentVisibility.PRIVATE)
        whenever(feedRepository.findByIdForUpdate(FeedId.of(FEED_ID))).thenReturn(feed())
        whenever(feedImageRepository.countByFeedId(FeedId.of(FEED_ID))).thenReturn(10)

        assertCode(command(newImages = images(1)), OWNER_PK, FeedErrorCode.FEED_NOT_FOUND)

        verify(feedImageRepository, times(1)).countByFeedId(FeedId.of(FEED_ID))
        verifyNoInteractions(feedTagRepository, imageUploadService, imageCleanupPort)
    }

    @Test
    @DisplayName("사전 검사 뒤 게시판이 숨겨지면 피드 행을 잠근 쓰기가 게시판을 다시 읽어 FD001이고 이미지·태그·피드를 바꾸지 않는다")
    fun `잠근 쓰기의 숨김 FD001`() {
        stubWritable()
        whenever(boardRepository.findById(BoardId(BOARD_ID))).thenReturn(board(ContentVisibility.TESTER_ONLY))

        assertCode(command(tags = listOf("정상")), OWNER_PK, FeedErrorCode.FEED_NOT_FOUND)

        verify(feedImageRepository, never()).findByFeedId(FeedId.of(FEED_ID))
        verify(feedRepository, never()).update(any())
        verifyNoInteractions(feedTagRepository)
    }

    @Test
    @DisplayName("IM1xx - 업로드가 실패하면 태그가 8개여도 업로드 오류이고 태그를 지우지 않는다")
    fun `업로드 오류가 FD104보다 먼저다`() {
        stubOwner()
        whenever(imageUploadService.uploadImages(any(), any())).thenThrow(ImageException.imageInvalidFormat())

        assertCode(command(newImages = images(1), tags = EIGHT_TAGS), OWNER_PK, ImageErrorCode.IMAGE_INVALID_FORMAT)

        verifyNoInteractions(feedTagRepository, imageCleanupPort)
    }

    @Test
    @DisplayName("FD108 - 업로드 결과 크기가 0이면 태그가 8개여도 FD108이고 정리 등록 뒤 태그를 지우지 않는다")
    fun `FD108이 FD104보다 먼저다`() {
        stubWritable()
        stubExistingImages(0)
        stubUpload(width = 0)

        val command = command(newImages = images(1), tags = EIGHT_TAGS)

        assertCode(command, OWNER_PK, FeedErrorCode.IMAGE_INVALID_DIMENSIONS)

        inOrder(imageUploadService, imageCleanupPort) {
            verify(imageUploadService).uploadImages(any(), any())
            verify(imageCleanupPort).deleteOnRollback(listOf(UPLOADED_URL))
        }
        verifyNoInteractions(feedTagRepository)
    }

    @Test
    @DisplayName("FD104 - 태그가 8개면 21자 태그가 섞여도 FD104이고, 지금은 개수 검사 전에 기존 태그 삭제를 먼저 부른다")
    fun `FD104가 FD106보다 먼저다`() {
        stubWritable()
        stubExistingImages(0)

        val command = command(tags = EIGHT_TAGS.dropLast(1) + LONG_TAG)

        assertCode(command, OWNER_PK, FeedErrorCode.FEED_TAG_LIMIT_EXCEEDED)

        inOrder(feedTagRepository) { verify(feedTagRepository).deleteAllByFeedId(FeedId.of(FEED_ID)) }
        verifyNoMoreInteractions(feedTagRepository)
        verifyNoMoreInteractions(feedRepository)
    }

    @Test
    @DisplayName("C101 - 태그에 null 원소가 있으면 8개여도 FD104가 아니라 C101이고, 기존 태그 삭제를 먼저 부른 뒤 저장하지 않는다 (BUG-19)")
    fun `태그 null 원소의 C101이 FD104보다 먼저다`() {
        stubWritable()
        stubExistingImages(0)

        assertCode(command(tags = withNullElement(EIGHT_TAGS)), OWNER_PK, CommonErrorCode.INVALID_INPUT)

        inOrder(feedTagRepository) { verify(feedTagRepository).deleteAllByFeedId(FeedId.of(FEED_ID)) }
        verifyNoMoreInteractions(feedTagRepository)
        verifyNoMoreInteractions(feedRepository)
    }

    @Test
    @DisplayName("FD106/FD107 - 태그 이름이 틀리면 피드를 저장하지 않는다")
    fun `FD106·FD107이 저장보다 먼저다`() {
        stubWritable()
        stubExistingImages(0)

        assertCode(command(tags = listOf("정상", LONG_TAG)), OWNER_PK, FeedErrorCode.TAG_TITLE_TOO_LONG)
        assertCode(command(tags = listOf("정상", "샵#")), OWNER_PK, FeedErrorCode.TAG_INVALID_FORMAT)

        verifyNoMoreInteractions(feedRepository)
    }

    @Test
    @DisplayName("BO001 - 게시판은 피드 바로 뒤에 읽고(공개 판정), 없으면(고아) 저장 뒤 응답 조립에서 BO001이며 피드 저장은 이미 불렀다")
    fun `BO001은 저장 뒤다`() {
        stubWritable()
        whenever(feedImageRepository.findByFeedId(FeedId.of(FEED_ID))).thenReturn(emptyList())
        whenever(feedTagRepository.saveAll(any(), FeedId(any()))).thenAnswer { it.getArgument(0) }
        whenever(feedRepository.update(any())).thenAnswer { it.getArgument<Feed>(0) }
        whenever(boardRepository.findById(BoardId(BOARD_ID))).thenReturn(null)

        assertCode(command(tags = listOf("정상")), OWNER_PK, BoardErrorCode.BOARD_NOT_FOUND)

        inOrder(feedRepository, feedImageRepository, boardRepository) {
            verify(feedRepository).findByIdForUpdate(FeedId.of(FEED_ID))
            verify(boardRepository).findById(BoardId(BOARD_ID))
            verify(feedRepository).update(any())
            verify(feedImageRepository).findByFeedId(FeedId.of(FEED_ID))
        }
    }

    private fun assertCode(command: UpdateFeedCommand, memberPk: Long, expected: DomainErrorCode) {
        val exception = assertThrows<BaseException> { useCase.execute(command, member(memberPk)) }
        assertThat(exception.errorCode).isEqualTo(expected)
    }

    private fun verifyLockedRecount() {
        inOrder(feedRepository, feedImageRepository) {
            verify(feedRepository).findOwner(FeedId.of(FEED_ID))
            verify(feedImageRepository).countByFeedId(FeedId.of(FEED_ID))
            verify(feedRepository).findByIdForUpdate(FeedId.of(FEED_ID))
            verify(feedImageRepository).countByFeedId(FeedId.of(FEED_ID))
        }
    }

    private fun stubOwner() {
        whenever(feedRepository.findOwner(FeedId.of(FEED_ID))).thenReturn(FeedOwner(OWNER_PK))
        whenever(feedRepository.findBoardVisibilityById(FeedId.of(FEED_ID))).thenReturn(ContentVisibility.PUBLIC)
    }

    private fun stubWritable() {
        stubOwner()
        whenever(feedRepository.findByIdForUpdate(FeedId.of(FEED_ID))).thenReturn(feed())
    }

    private fun stubExistingImages(count: Int) {
        val existing = (1..count).map {
            FeedImage.reconstitute(it.toLong(), "https://cdn/$it.jpg", 10, 10, FEED_ID, NOW, NOW)
        }
        whenever(feedImageRepository.findByFeedId(FeedId.of(FEED_ID))).thenReturn(existing)
    }

    private fun stubUpload(width: Int) {
        whenever(imageUploadService.uploadImages(any(), any()))
            .thenReturn(listOf(ImageUploadResult(UPLOADED_URL, width, 10)))
    }

    private fun command(
        content: String? = null,
        tags: List<String>? = null,
        deleteImageIds: List<Long> = emptyList(),
        newImages: List<UploadFile> = emptyList()
    ) = UpdateFeedCommand(FEED_ID, null, content, tags, deleteImageIds, newImages, ViewerScope.GENERAL)

    @Suppress("UNCHECKED_CAST")
    private fun withNullElement(tags: List<String>): List<String> = (tags + null) as List<String>

    private fun images(count: Int): List<UploadFile> =
        (1..count).map { MockMultipartFile("images", "new$it.png", "image/png", "img".toByteArray()).toUploadFile() }

    private fun board(visibility: ContentVisibility): Board =
        Board.reconstitute(BoardId(BOARD_ID), "게시판", "logo.png", NOW, NOW, visibility = visibility)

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
        const val UPLOADED_URL = "https://cdn.example.com/feed-images/new.png"
        val TOO_LONG_CONTENT = "가".repeat(1001)
        val LONG_TAG = "가".repeat(21)
        val EIGHT_TAGS = (1..8).map { "태그$it" }
        val NOW: LocalDateTime = LocalDateTime.of(2026, 1, 1, 12, 0)
    }
}
