package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.dailymessage.AdminDailyMessageResponse
import com.example.mykku.admin.service.AdminDailyMessageService
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.dailymessage.application.dto.DailyMessageResult
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageImpl
import org.springframework.ui.ExtendedModelMap
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

@DisplayName("어드민 하루 덕담 화면 - 공개 상태 모델 단위 테스트")
class AdminDailyMessageViewControllerModelTest {

    private val adminDailyMessageService: AdminDailyMessageService = mock()
    private val controller = AdminDailyMessageViewController(
        adminDailyMessageService, Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC)
    )

    @Test
    @DisplayName("목록은 이미 받은 쪽 결과의 공개 상태로 visibilityById를 만들고, 화면 목록은 지금 응답 DTO로 바꾼다")
    fun `목록 공개 상태 모델`() {
        val results = listOf(result(1L, ContentVisibility.PRIVATE), result(2L, ContentVisibility.PUBLIC))
        whenever(adminDailyMessageService.findAll(any())).thenReturn(PageImpl(results))
        val model = ExtendedModelMap()

        assertThat(controller.listPage(0, 20, model)).isEqualTo("admin/dailymessage/list")

        assertThat(model).containsEntry(
            "visibilityById", mapOf(1L to ContentVisibility.PRIVATE, 2L to ContentVisibility.PUBLIC)
        )
        assertThat(model["visibilityById"]).isInstanceOf(LinkedHashMap::class.java)
        assertThat((model["messages"] as Page<*>).content).containsExactlyElementsOf(
            results.map(AdminDailyMessageResponse::from)
        )
    }

    @Test
    @DisplayName("빈 쪽이면 visibilityById는 빈 맵이다")
    fun `빈 목록 공개 상태 모델`() {
        whenever(adminDailyMessageService.findAll(any())).thenReturn(PageImpl(emptyList()))
        val model = ExtendedModelMap()

        controller.listPage(0, 20, model)

        assertThat(model["visibilityById"] as Map<*, *>).isEmpty()
    }

    @Test
    @DisplayName("생성 화면은 공개 상태 선택지를 비공개·테스터만·공개 순서로 넘기고 기본 날짜는 그대로다")
    fun `생성 화면 공개 상태 선택지`() {
        val model = ExtendedModelMap()

        assertThat(controller.createPage(model)).isEqualTo("admin/dailymessage/create")

        assertThat(model["visibilityOptions"] as List<*>).containsExactly(
            ContentVisibility.PRIVATE, ContentVisibility.TESTER_ONLY, ContentVisibility.PUBLIC
        )
        assertThat(model).containsEntry("defaultDate", LocalDate.of(2026, 12, 1))
    }

    @Test
    @DisplayName("수정 화면은 지금처럼 결과를 message로 넘기고 dailyMessageVisibility를 따로 넘긴다")
    fun `수정 화면 공개 상태 모델`() {
        val message = result(7L, ContentVisibility.TESTER_ONLY)
        whenever(adminDailyMessageService.findById(7L)).thenReturn(message)
        val model = ExtendedModelMap()

        assertThat(controller.editPage(7L, model)).isEqualTo("admin/dailymessage/edit")

        assertThat(model).containsEntry("message", message)
            .containsEntry("dailyMessageVisibility", ContentVisibility.TESTER_ONLY)
    }

    private fun result(id: Long, visibility: ContentVisibility) = DailyMessageResult(
        id, "덕담$id", "내용", LocalDate.of(2026, 11, id.toInt()), LocalDateTime.of(2026, 11, 1, 9, 0), visibility
    )
}
