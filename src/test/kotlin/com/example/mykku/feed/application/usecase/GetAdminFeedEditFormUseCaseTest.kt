package com.example.mykku.feed.application.usecase

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.board.exception.BoardException
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedTagJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedTagJpaRepository
import com.example.mykku.feed.application.dto.AdminFeedImageResult
import com.example.mykku.feed.application.dto.GetAdminBoardFeedQuery
import com.example.mykku.feed.application.port.input.GetAdminFeedEditFormUseCase
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.HibernateStatisticsDelta
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("어드민 공식 글 수정 화면 읽기(댓글 트리 없음) 통합 테스트")
class GetAdminFeedEditFormUseCaseTest : BaseControllerTest() {

    @Autowired
    private lateinit var getAdminFeedEditFormUseCase: GetAdminFeedEditFormUseCase

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedTagJpaRepository: FeedTagJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private lateinit var board: BoardJpaEntity
    private lateinit var author: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        createAndSaveBoard(title = "먼저 만든 게시판")
        board = createAndSaveBoard(title = "공지 게시판")
        author = createAndSaveMember(memberId = "writer", email = "w@example.com", socialId = "w")
    }

    @Test
    @DisplayName("게시판·제목·본문·태그·이미지(id 오름차순)·작성자 PK만 읽는다")
    fun `수정 화면에 필요한 값을 읽는다`() {
        val feed = saveFeed(board)
        val urls = createAndSaveFeedImages(feed, "a.jpg", "b.jpg")
        listOf("공지", "안내").forEach { feedTagJpaRepository.save(FeedTagJpaEntity(feed = feed, title = it)) }

        val result = getAdminFeedEditFormUseCase.execute(GetAdminBoardFeedQuery(board.id!!, feed.id!!))

        assertThat(listOf(result.id, result.board.id, result.board.title)).containsExactly(feed.id, board.id, "공지 게시판")
        assertThat(listOf(result.title, result.content)).containsExactly("공지", "\n첫 줄은 비었다")
        assertThat(result.tags).containsExactly("공지", "안내")
        assertThat(result.images.map(AdminFeedImageResult::url)).containsExactlyElementsOf(urls)
        assertThat(result.authorPk).isEqualTo(author.id)
    }

    @Test
    @DisplayName("댓글·답글이 많아도 댓글을 읽는 질의를 하나도 돌리지 않는다(댓글 트리를 만들지 않는다)")
    fun `댓글을 읽지 않는다`() {
        val busy = saveFeed(board)
        val parent = feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "댓글", feed = busy, member = author))
        repeat(12) {
            feedCommentJpaRepository.save(
                FeedCommentJpaEntity(content = "답글 $it", feed = busy, parentComment = parent, member = author)
            )
        }

        val commentQueries = HibernateStatisticsDelta(entityManagerFactory)
            .queryExecutions({ it.contains("FeedComment") || it.contains("feed_comment") }) { read(busy) }

        assertThat(commentQueries).isZero()
    }

    @Test
    @DisplayName("없는 게시판은 BO001, 다른 게시판의 글이거나 없는 글은 FD001이다")
    fun `게시판·글이 맞지 않으면 실패한다`() {
        val elsewhere = saveFeed(createAndSaveBoard(title = "다른 게시판"))

        val noBoard = assertThrows<BoardException> {
            getAdminFeedEditFormUseCase.execute(GetAdminBoardFeedQuery(999999L, 1L))
        }
        val otherBoard = assertThrows<FeedException> { read(elsewhere) }
        val missing = assertThrows<FeedException> {
            getAdminFeedEditFormUseCase.execute(GetAdminBoardFeedQuery(board.id!!, 999999L))
        }

        assertThat(noBoard.errorCode).isEqualTo(BoardErrorCode.BOARD_NOT_FOUND)
        assertThat(listOf(otherBoard.errorCode, missing.errorCode)).containsOnly(FeedErrorCode.FEED_NOT_FOUND)
    }

    private fun read(feed: FeedJpaEntity) =
        getAdminFeedEditFormUseCase.execute(GetAdminBoardFeedQuery(board.id!!, feed.id!!))

    private fun saveFeed(target: BoardJpaEntity): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = "공지", content = "\n첫 줄은 비었다", board = target, member = author))
}
