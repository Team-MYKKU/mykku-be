package com.example.mykku.admin.controller

import com.example.mykku.admin.service.AdminBoardService
import com.example.mykku.board.application.dto.BoardResult
import com.example.mykku.common.domain.vo.ContentVisibility
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.springframework.ui.ExtendedModelMap

@DisplayName("어드민 게시판 화면 - 공개 상태 모델 단위 테스트")
class AdminBoardViewControllerModelTest {

    private val adminBoardService: AdminBoardService = mock()
    private val controller = AdminBoardViewController(adminBoardService)

    @Test
    @DisplayName("목록은 이미 받은 게시판 결과의 공개 상태로 visibilityById를 만든다(추가 조회 없음)")
    fun `목록 공개 상태 모델`() {
        val boards = listOf(board(1L, ContentVisibility.PRIVATE), board(2L, ContentVisibility.TESTER_ONLY))
        whenever(adminBoardService.findAll()).thenReturn(boards)
        whenever(adminBoardService.countFeeds(listOf(1L, 2L))).thenReturn(emptyMap())
        val model = ExtendedModelMap()

        assertThat(controller.list(model)).isEqualTo("admin/board/list")

        assertThat(model).containsEntry("boards", boards).containsEntry(
            "visibilityById", mapOf(1L to ContentVisibility.PRIVATE, 2L to ContentVisibility.TESTER_ONLY)
        )
        verify(adminBoardService).findAll()
        verify(adminBoardService).countFeeds(listOf(1L, 2L))
        verifyNoMoreInteractions(adminBoardService)
    }

    @Test
    @DisplayName("게시판이 없으면 visibilityById는 빈 LinkedHashMap이다(템플릿 SpEL이 get을 부를 수 있다)")
    fun `빈 목록 모델`() {
        whenever(adminBoardService.findAll()).thenReturn(emptyList())
        whenever(adminBoardService.countFeeds(emptyList())).thenReturn(emptyMap())
        val model = ExtendedModelMap()

        controller.list(model)

        assertThat(model["visibilityById"]).isInstanceOf(LinkedHashMap::class.java)
    }

    @Test
    @DisplayName("작성 화면은 공개 상태 선택지를 비공개·테스터만·공개 순서로 넘긴다")
    fun `작성 화면 공개 상태 선택지`() {
        val model = ExtendedModelMap()

        assertThat(controller.createForm(model)).isEqualTo("admin/board/create")

        assertThat(model["visibilityOptions"] as List<*>).containsExactly(
            ContentVisibility.PRIVATE, ContentVisibility.TESTER_ONLY, ContentVisibility.PUBLIC
        )
    }

    @Test
    @DisplayName("수정 화면은 게시판 결과와 함께 boardVisibility를 넘긴다")
    fun `수정 화면 공개 상태 모델`() {
        val board = board(7L, ContentVisibility.TESTER_ONLY)
        whenever(adminBoardService.findById(7L)).thenReturn(board)
        val model = ExtendedModelMap()

        assertThat(controller.editForm(7L, model)).isEqualTo("admin/board/edit")

        assertThat(model).containsEntry("board", board).containsEntry("boardVisibility", ContentVisibility.TESTER_ONLY)
    }

    private fun board(id: Long, visibility: ContentVisibility) =
        BoardResult(id = id, title = "게시판$id", logo = "https://example.com/$id.png", visibility = visibility)
}
