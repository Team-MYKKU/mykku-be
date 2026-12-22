package com.example.mykku.admin.controller

import com.example.mykku.admin.service.AdminFanNoteService
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.fannote.adapter.input.web.FanNoteDetailResponse
import com.example.mykku.fannote.application.dto.FanNoteDetailResult
import com.example.mykku.fannote.application.dto.FanNoteListResult
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.ui.ExtendedModelMap
import java.time.LocalDate

@DisplayName("어드민 덕질노트 화면 - 공개 상태 모델 단위 테스트")
class AdminFanNoteViewControllerModelTest {

    private val adminFanNoteService: AdminFanNoteService = mock()
    private val controller = AdminFanNoteViewController(adminFanNoteService)

    @Test
    @DisplayName("목록은 이미 받은 쪽 결과의 공개 상태로 visibilityById를 만들고, 화면 목록은 앱 응답 DTO로 바꾼다")
    fun `목록 공개 상태 모델`() {
        val page = PageImpl(listOf(listItem(1L, ContentVisibility.PRIVATE), listItem(2L, ContentVisibility.PUBLIC)))
        whenever(adminFanNoteService.findAll(PAGEABLE)).thenReturn(page)
        val model = ExtendedModelMap()

        assertThat(controller.list(PAGEABLE, model)).isEqualTo("admin/fannote/list")

        assertThat(model).containsEntry(
            "visibilityById", mapOf(1L to ContentVisibility.PRIVATE, 2L to ContentVisibility.PUBLIC)
        )
        assertThat(model["visibilityById"]).isInstanceOf(LinkedHashMap::class.java)
    }

    @Test
    @DisplayName("작성 화면은 공개 상태 선택지를 비공개·테스터만·공개 순서로 넘긴다")
    fun `작성 화면 공개 상태 선택지`() {
        val model = ExtendedModelMap()

        assertThat(controller.createForm(model)).isEqualTo("admin/fannote/create")

        assertThat(model["visibilityOptions"] as List<*>).containsExactly(
            ContentVisibility.PRIVATE, ContentVisibility.TESTER_ONLY, ContentVisibility.PUBLIC
        )
    }

    @Test
    @DisplayName("수정 화면은 앱 상세 응답 DTO와 함께 fanNoteVisibility를 따로 넘긴다")
    fun `수정 화면 공개 상태 모델`() {
        val detail = FanNoteDetailResult(7L, "노트", null, null, DATE, null, emptyList(), ContentVisibility.TESTER_ONLY)
        whenever(adminFanNoteService.findById(7L)).thenReturn(detail)
        val model = ExtendedModelMap()

        assertThat(controller.editForm(7L, model)).isEqualTo("admin/fannote/edit")

        assertThat(model).containsEntry("fanNote", FanNoteDetailResponse.from(detail))
            .containsEntry("fanNoteVisibility", ContentVisibility.TESTER_ONLY)
    }

    private fun listItem(id: Long, visibility: ContentVisibility) =
        FanNoteListResult(id, "노트$id", null, null, DATE, null, visibility)

    private companion object {
        val PAGEABLE: PageRequest = PageRequest.of(0, 20)
        val DATE: LocalDate = LocalDate.of(2026, 12, 1)
    }
}
