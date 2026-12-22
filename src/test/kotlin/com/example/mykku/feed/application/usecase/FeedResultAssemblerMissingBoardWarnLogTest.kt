package com.example.mykku.feed.application.usecase

import ch.qos.logback.classic.Level
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.feed.application.port.output.FeedBlockFilterPort
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.port.output.FeedContestTagPort
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedTagRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.member.application.usecase.MemberRoleReader
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@DisplayName("피드 목록 조립 - 게시판 행이 없을 때만 WARN을 남기고 board는 빈 문자열 그대로다 (READ-25)")
class FeedResultAssemblerMissingBoardWarnLogTest {

    private val boardRepository = mock<BoardRepository>()
    private val memberRoleReader = mock<MemberRoleReader>()
    private val assembler = FeedResultAssembler(
        mock<FeedImageRepository>(), mock<FeedTagRepository>(), mock<FeedCommentRepository>(), boardRepository,
        memberRoleReader, mock<FeedContestTagPort>(), mock<LikeFeedRepository>(), mock<FeedBlockFilterPort>()
    )

    @Test
    @DisplayName("게시판이 없는 피드만 WARN 한 줄을 남기고 board가 빈 문자열이며, 탈퇴 작성자(author null)·이미지 없음은 WARN이 없다")
    fun `게시판 없음만 WARN`() {
        whenever(boardRepository.findByIds(any())).thenReturn(listOf(board(KEPT_BOARD, "남은 게시판")))
        whenever(memberRoleReader.findMembers(any())).thenReturn(mapOf(AUTHOR_PK to author()))

        val (results, warnings) = LogCapture(FeedResultAssembler::class.java).use { logs ->
            assembler.assemble(listOf(feed(1L, MISSING_BOARD, null), feed(2L, KEPT_BOARD, AUTHOR_PK)), null) to
                logs.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly("피드 목록에서 게시판을 찾지 못해 board를 빈 문자열로 냅니다: feedId=1, boardId=10")
        assertThat(results.map { it.board }).containsExactly("", "남은 게시판")
        assertThat(results.map { it.author?.memberId }).containsExactly(null, "author")
        assertThat(results.map { it.images }).containsExactly(emptyList(), emptyList())
    }

    @Test
    @DisplayName("게시판이 모두 있으면 WARN이 없다")
    fun `게시판이 모두 있으면 WARN 없음`() {
        whenever(boardRepository.findByIds(any())).thenReturn(listOf(board(KEPT_BOARD, "남은 게시판")))

        val warnings = LogCapture(FeedResultAssembler::class.java).use { logs ->
            assembler.assemble(listOf(feed(2L, KEPT_BOARD, null)), null)
            logs.messages(Level.WARN)
        }

        assertThat(warnings).isEmpty()
    }

    private fun feed(id: Long, boardId: Long, memberPk: Long?): Feed =
        Feed.reconstitute(id, "제목$id", "본문$id", 0, 0, boardId, memberPk, AT, AT)

    private fun board(id: Long, title: String): Board =
        Board.reconstitute(BoardId(id), title, "logo.png", AT, AT, visibility = ContentVisibility.PUBLIC)

    private fun author(): Member = Member.reconstitute(
        id = AUTHOR_PK,
        memberId = "author",
        nickname = "작성자",
        roleId = null,
        profileImage = "",
        provider = SocialProvider.GOOGLE,
        socialId = "social",
        email = "author@example.com",
        password = null,
        emailVerified = false,
        createdAt = AT
    )

    private companion object {
        const val MISSING_BOARD = 10L
        const val KEPT_BOARD = 20L
        const val AUTHOR_PK = 5L
        val AT: LocalDateTime = LocalDateTime.of(2026, 11, 1, 10, 0)
    }
}
