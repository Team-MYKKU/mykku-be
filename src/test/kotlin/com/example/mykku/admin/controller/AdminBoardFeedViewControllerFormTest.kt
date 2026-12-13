package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.feed.OfficialAccountStatus
import com.example.mykku.admin.exception.OfficialAccountProblem
import com.example.mykku.admin.service.AdminOfficialAccount
import com.example.mykku.board.application.dto.BoardResult
import com.example.mykku.board.application.port.input.GetBoardUseCase
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.feed.application.dto.AdminFeedAuthorResult
import com.example.mykku.feed.application.dto.AdminFeedDetailResult
import com.example.mykku.feed.application.dto.AdminFeedImageResult
import com.example.mykku.feed.application.dto.GetAdminBoardFeedQuery
import com.example.mykku.feed.application.port.input.GetAdminBoardFeedUseCase
import com.example.mykku.feed.application.port.input.ListAdminBoardFeedsUseCase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.ui.ExtendedModelMap
import java.time.LocalDateTime

@DisplayName("어드민 게시판 글 화면 - 공식 글 작성·수정 화면 모델 단위 테스트")
class AdminBoardFeedViewControllerFormTest {

    private val getAdminBoardFeedUseCase: GetAdminBoardFeedUseCase = mock()
    private val getBoardUseCase: GetBoardUseCase = mock()
    private val adminOfficialAccount: AdminOfficialAccount = mock()
    private val controller = AdminBoardFeedViewController(
        mock<ListAdminBoardFeedsUseCase>(),
        getAdminBoardFeedUseCase,
        getBoardUseCase,
        adminOfficialAccount
    )

    @Test
    @DisplayName("작성 화면은 feed-form에 게시판·공식 계정 상태·create 모드를 넘긴다(미설정이어도 화면은 열린다)")
    fun `작성 화면 모델`() {
        val notConfigured = OfficialAccountStatus(null, null, null, null, OfficialAccountProblem.NOT_CONFIGURED)
        whenever(getBoardUseCase.getBoard(BoardId.of(BOARD_ID))).thenReturn(BOARD)
        whenever(adminOfficialAccount.status()).thenReturn(notConfigured)
        val model = ExtendedModelMap()

        val view = controller.createFormPage(BOARD_ID, model)

        assertThat(view).isEqualTo("admin/board/feed-form")
        assertThat(model).containsEntry("board", BOARD).containsEntry("officialAccount", notConfigured)
            .containsEntry("mode", "create").doesNotContainKey("feed")
    }

    @Test
    @DisplayName("수정 화면은 작성자 PK가 공식 계정 PK이면 officialFeed=true, 아이디가 같아도 PK가 다르거나 탈퇴 회원 글이면 false다")
    fun `수정 화면 모델`() {
        whenever(getBoardUseCase.getBoard(BoardId.of(BOARD_ID))).thenReturn(BOARD)
        whenever(adminOfficialAccount.status()).thenReturn(READY)

        assertThat(editModel(OFFICIAL_AUTHOR, OFFICIAL_PK))
            .containsEntry("mode", "edit").containsEntry("officialFeed", true).containsEntry("officialAccount", READY)
        assertThat(editModel(OFFICIAL_AUTHOR, OFFICIAL_PK + 1)).containsEntry("officialFeed", false)
        assertThat(editModel(AdminFeedAuthorResult.of(null), null)).containsEntry("officialFeed", false)
    }

    @Test
    @DisplayName("글 상세 화면은 공식 계정 상태와 공식 글 여부를 함께 넘긴다")
    fun `상세 화면 모델`() {
        whenever(adminOfficialAccount.status()).thenReturn(READY)
        whenever(getAdminBoardFeedUseCase.execute(GetAdminBoardFeedQuery(BOARD_ID, FEED_ID)))
            .thenReturn(detail(OFFICIAL_AUTHOR, OFFICIAL_PK))
        val model = ExtendedModelMap()

        assertThat(controller.detailPage(BOARD_ID, FEED_ID, model)).isEqualTo("admin/board/feed-detail")
        assertThat(model).containsEntry("officialFeed", true).containsEntry("officialAccount", READY)
    }

    private fun editModel(author: AdminFeedAuthorResult, authorPk: Long?): ExtendedModelMap {
        whenever(getAdminBoardFeedUseCase.execute(GetAdminBoardFeedQuery(BOARD_ID, FEED_ID)))
            .thenReturn(detail(author, authorPk))
        val model = ExtendedModelMap()
        assertThat(controller.editFormPage(BOARD_ID, FEED_ID, model)).isEqualTo("admin/board/feed-form")
        return model
    }

    private fun detail(author: AdminFeedAuthorResult, authorPk: Long?) = AdminFeedDetailResult(
        id = FEED_ID,
        boardId = BOARD_ID,
        boardTitle = BOARD.title,
        title = "공지",
        content = "본문",
        images = listOf(AdminFeedImageResult(5L, "https://example.com/5.jpg")),
        tags = listOf("공지"),
        author = author,
        authorPk = authorPk,
        createdAt = LocalDateTime.of(2026, 12, 1, 9, 0),
        likeCount = 0,
        commentCount = 0,
        comments = emptyList(),
        boardPinnedFeed = null
    )

    private companion object {
        const val BOARD_ID = 3L
        const val FEED_ID = 30L
        val BOARD = BoardResult(id = BOARD_ID, title = "공지게시판", logo = "https://example.com/logo.png")
        const val OFFICIAL_PK = 70L
        val OFFICIAL_AUTHOR = AdminFeedAuthorResult("official", "공식", withdrawn = false)
        val READY = OfficialAccountStatus(OFFICIAL_PK, "official", "official", "공식", problem = null)
    }
}
