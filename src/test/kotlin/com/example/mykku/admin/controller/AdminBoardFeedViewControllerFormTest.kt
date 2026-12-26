package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.feed.OfficialAccountStatus
import com.example.mykku.admin.exception.OfficialAccountProblem
import com.example.mykku.admin.service.AdminOfficialAccount
import com.example.mykku.board.application.dto.BoardResult
import com.example.mykku.board.application.dto.GetBoardQuery
import com.example.mykku.board.application.port.input.GetBoardUseCase
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.feed.application.dto.AdminFeedAuthorResult
import com.example.mykku.feed.application.dto.AdminFeedDetailResult
import com.example.mykku.feed.application.dto.AdminFeedEditBoard
import com.example.mykku.feed.application.dto.AdminFeedEditResult
import com.example.mykku.feed.application.dto.AdminFeedImageResult
import com.example.mykku.feed.application.dto.GetAdminBoardFeedQuery
import com.example.mykku.feed.application.port.input.GetAdminBoardFeedUseCase
import com.example.mykku.feed.application.port.input.GetAdminFeedEditFormUseCase
import com.example.mykku.feed.application.port.input.ListAdminBoardFeedsUseCase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.ui.ExtendedModelMap
import java.time.LocalDateTime

@DisplayName("어드민 게시판 글 화면 - 공식 글 작성·수정 화면 모델 단위 테스트")
class AdminBoardFeedViewControllerFormTest {

    private val getAdminBoardFeedUseCase: GetAdminBoardFeedUseCase = mock()
    private val getAdminFeedEditFormUseCase: GetAdminFeedEditFormUseCase = mock()
    private val getBoardUseCase: GetBoardUseCase = mock()
    private val adminOfficialAccount: AdminOfficialAccount = mock()
    private val controller = AdminBoardFeedViewController(
        mock<ListAdminBoardFeedsUseCase>(),
        getAdminBoardFeedUseCase,
        getAdminFeedEditFormUseCase,
        getBoardUseCase,
        adminOfficialAccount
    )

    @Test
    @DisplayName("작성 화면은 feed-form에 게시판·공식 계정 상태·create 모드를 넘긴다(미설정이어도 화면은 열린다)")
    fun `작성 화면 모델`() {
        val notConfigured = OfficialAccountStatus(null, null, null, null, OfficialAccountProblem.NOT_CONFIGURED)
        whenever(getBoardUseCase.execute(GetBoardQuery(BOARD_ID))).thenReturn(BOARD)
        whenever(adminOfficialAccount.status()).thenReturn(notConfigured)
        val model = ExtendedModelMap()

        val view = controller.createFormPage(BOARD_ID, model)

        assertThat(view).isEqualTo("admin/board/feed-form")
        assertThat(model).containsEntry("board", BOARD).containsEntry("officialAccount", notConfigured)
            .containsEntry("mode", "create").doesNotContainKey("feed")
    }

    @Test
    @DisplayName("수정 화면은 수정 전용 읽기만 쓰고(댓글을 읽는 상세 읽기는 부르지 않음), 작성자 PK가 공식 계정 PK일 때만 officialFeed=true다")
    fun `수정 화면 모델`() {
        whenever(adminOfficialAccount.status()).thenReturn(READY)

        val official = editModel(OFFICIAL_PK)
        assertThat(official).containsEntry("mode", "edit").containsEntry("officialFeed", true)
            .containsEntry("officialAccount", READY).containsEntry("feed", edit(OFFICIAL_PK))
            .containsEntry("board", AdminFeedEditBoard(BOARD_ID, BOARD.title))
        assertThat(editModel(OFFICIAL_PK + 1)).containsEntry("officialFeed", false)
        assertThat(editModel(null)).containsEntry("officialFeed", false)
        verifyNoInteractions(getAdminBoardFeedUseCase, getBoardUseCase)
    }

    @Test
    @DisplayName("글 상세 화면은 공식 계정 상태와 공식 글 여부를 넘기고, 작성자 아이디가 같아도 PK가 다르면 공식 글이 아니다")
    fun `상세 화면 모델`() {
        whenever(adminOfficialAccount.status()).thenReturn(READY)

        assertThat(detailModel(OFFICIAL_PK)).containsEntry("officialFeed", true).containsEntry("officialAccount", READY)
        assertThat(detailModel(OFFICIAL_PK + 1)).containsEntry("officialFeed", false)
        assertThat(detailModel(null)).containsEntry("officialFeed", false)
    }

    private fun detailModel(authorPk: Long?): ExtendedModelMap {
        whenever(getAdminBoardFeedUseCase.execute(GetAdminBoardFeedQuery(BOARD_ID, FEED_ID)))
            .thenReturn(detail(authorPk))
        val model = ExtendedModelMap()
        assertThat(controller.detailPage(BOARD_ID, FEED_ID, model)).isEqualTo("admin/board/feed-detail")
        return model
    }

    private fun editModel(authorPk: Long?): ExtendedModelMap {
        whenever(getAdminFeedEditFormUseCase.execute(GetAdminBoardFeedQuery(BOARD_ID, FEED_ID)))
            .thenReturn(edit(authorPk))
        val model = ExtendedModelMap()
        assertThat(controller.editFormPage(BOARD_ID, FEED_ID, model)).isEqualTo("admin/board/feed-form")
        return model
    }

    private fun edit(authorPk: Long?) = AdminFeedEditResult(
        id = FEED_ID,
        board = AdminFeedEditBoard(BOARD_ID, BOARD.title),
        title = "공지",
        content = "본문",
        tags = listOf("공지"),
        images = listOf(AdminFeedImageResult(5L, "https://example.com/5.jpg")),
        authorPk = authorPk
    )

    private fun detail(authorPk: Long?) = AdminFeedDetailResult(
        id = FEED_ID,
        boardId = BOARD_ID,
        boardTitle = BOARD.title,
        title = "공지",
        content = "본문",
        images = listOf(AdminFeedImageResult(5L, "https://example.com/5.jpg")),
        tags = listOf("공지"),
        author = AdminFeedAuthorResult("official", "공식", withdrawn = false),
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
        const val OFFICIAL_PK = 70L
        val BOARD = BoardResult(
            id = BOARD_ID, title = "공지게시판", logo = "https://example.com/logo.png", visibility = ContentVisibility.PUBLIC
        )
        val READY = OfficialAccountStatus(OFFICIAL_PK, "official", "official", "공식", problem = null)
    }
}
