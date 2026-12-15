package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.feed.PageWindow
import com.example.mykku.notice.application.dto.AdminNoticeListResult
import com.example.mykku.notice.application.dto.AdminNoticePageResult
import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.application.dto.ListAdminNoticesQuery
import com.example.mykku.notice.application.port.input.GetNoticeForEditUseCase
import com.example.mykku.notice.application.port.input.ListAdminNoticesUseCase
import com.example.mykku.notice.domain.vo.NoticeStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageRequest
import org.springframework.ui.ExtendedModelMap
import java.time.LocalDateTime

@DisplayName("어드민 공지사항 화면 - 뷰 이름과 모델 단위 테스트")
class AdminNoticeViewControllerModelTest {

    private val listAdminNoticesUseCase: ListAdminNoticesUseCase = mock()
    private val getNoticeForEditUseCase: GetNoticeForEditUseCase = mock()
    private val controller = AdminNoticeViewController(listAdminNoticesUseCase, getNoticeForEditUseCase)

    @Test
    @DisplayName("목록은 notice/list에 쪽 결과·쪽 번호 창·보이는 고정 수·경고 기준(3)을 넘기고, page·size는 검사한 Pageable(정렬 없음)로 보낸다")
    fun `목록 모델`() {
        val result = AdminNoticeListResult(page(page = 2, totalPages = 9), visiblePinnedCount = 4)
        whenever(listAdminNoticesUseCase.execute(ListAdminNoticesQuery(PageRequest.of(2, 5)))).thenReturn(result)
        val model = ExtendedModelMap()

        val view = controller.listPage(2, 5, model)

        assertThat(view).isEqualTo("admin/notice/list")
        assertThat(model).containsEntry("notices", result.notices).containsEntry("visiblePinnedCount", 4L)
            .containsEntry("pageWindow", PageWindow.around(2, 9)).containsEntry("pinnedWarningThreshold", 3)
        verifyNoInteractions(getNoticeForEditUseCase)
    }

    @Test
    @DisplayName("작성 화면은 모델 없이 notice/create다")
    fun `작성 화면`() {
        assertThat(controller.createPage()).isEqualTo("admin/notice/create")

        verifyNoInteractions(listAdminNoticesUseCase, getNoticeForEditUseCase)
    }

    @Test
    @DisplayName("수정 화면은 notice/edit에 수정 전용 읽기 결과를 notice로 넘긴다")
    fun `수정 화면 모델`() {
        val notice = AdminNoticeResult(7L, "제목", "본문", NoticeStatus.DRAFT, true, null, CREATED_AT, CREATED_AT)
        whenever(getNoticeForEditUseCase.execute(7L)).thenReturn(notice)
        val model = ExtendedModelMap()

        assertThat(controller.editPage(7L, model)).isEqualTo("admin/notice/edit")

        assertThat(model).containsOnlyKeys("notice").containsEntry("notice", notice)
        verifyNoInteractions(listAdminNoticesUseCase)
    }

    private fun page(page: Int, totalPages: Int) = AdminNoticePageResult(
        content = emptyList(), page = page, size = 5, totalElements = 41, totalPages = totalPages, isLast = false
    )

    private companion object {
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
