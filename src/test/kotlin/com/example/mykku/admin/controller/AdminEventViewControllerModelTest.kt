package com.example.mykku.admin.controller

import com.example.mykku.admin.service.AdminEventService
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.event.application.dto.EventEditResult
import com.example.mykku.event.application.dto.EventListResult
import com.example.mykku.event.application.dto.EventWinnerAnnouncementResult
import com.example.mykku.event.application.dto.EventWinnerSelectionResult
import com.example.mykku.event.application.dto.GetEventDeletionSummariesQuery
import com.example.mykku.event.application.dto.GetEventForEditQuery
import com.example.mykku.event.application.dto.GetEventTypesByIdsQuery
import com.example.mykku.event.application.dto.GetEventWinnerAnnouncementQuery
import com.example.mykku.event.application.dto.GetEventWinnerSelectionQuery
import com.example.mykku.event.application.dto.PagedEventsResult
import com.example.mykku.event.application.port.input.GetEventDeletionSummariesUseCase
import com.example.mykku.event.application.port.input.GetEventForEditUseCase
import com.example.mykku.event.application.port.input.GetEventTypesByIdsUseCase
import com.example.mykku.event.application.port.input.GetEventWinnerAnnouncementUseCase
import com.example.mykku.event.application.port.input.GetEventWinnerSelectionUseCase
import com.example.mykku.event.domain.vo.EventListFilter
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.ui.ExtendedModelMap
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("어드민 이벤트 화면 - 공개 상태 모델 단위 테스트")
class AdminEventViewControllerModelTest {

    private val adminEventService: AdminEventService = mock()
    private val getEventWinnerSelectionUseCase: GetEventWinnerSelectionUseCase = mock()
    private val getEventWinnerAnnouncementUseCase: GetEventWinnerAnnouncementUseCase = mock()
    private val getEventDeletionSummariesUseCase: GetEventDeletionSummariesUseCase = mock()
    private val getEventForEditUseCase: GetEventForEditUseCase = mock()
    private val getEventTypesByIdsUseCase: GetEventTypesByIdsUseCase = mock()
    private val controller = AdminEventViewController(
        adminEventService, getEventWinnerSelectionUseCase, getEventWinnerAnnouncementUseCase,
        getEventDeletionSummariesUseCase, getEventForEditUseCase, getEventTypesByIdsUseCase
    )

    @Test
    @DisplayName("목록은 쪽 결과의 공개 상태로 visibilityById를 만든다(추가 조회 없음)")
    fun `목록 공개 상태 모델`() {
        val events = page(listItem(1L, ContentVisibility.PRIVATE), listItem(2L, ContentVisibility.TESTER_ONLY))
        whenever(adminEventService.findAll(0, 20, EventListFilter.ALL)).thenReturn(events)
        whenever(getEventDeletionSummariesUseCase.execute(GetEventDeletionSummariesQuery(listOf(1L, 2L))))
            .thenReturn(emptyMap())
        whenever(getEventTypesByIdsUseCase.execute(GetEventTypesByIdsQuery(listOf(1L, 2L)))).thenReturn(emptyMap())
        val model = ExtendedModelMap()

        assertThat(controller.listPage(0, 20, EventListFilter.ALL, model)).isEqualTo("admin/event/list")

        assertThat(model).containsEntry(
            "visibilityById", mapOf(1L to ContentVisibility.PRIVATE, 2L to ContentVisibility.TESTER_ONLY)
        )
    }

    @Test
    @DisplayName("작성 화면은 유형과 함께 공개 상태 선택지를 비공개·테스터만·공개 순서로 넘긴다")
    fun `작성 화면 공개 상태 선택지`() {
        val model = ExtendedModelMap()

        assertThat(controller.createPage(model)).isEqualTo("admin/event/create")

        assertThat(model).containsEntry("eventTypes", AdminEventService.creatableTypes())
        assertThat(model["visibilityOptions"] as List<*>).containsExactly(
            ContentVisibility.PRIVATE, ContentVisibility.TESTER_ONLY, ContentVisibility.PUBLIC
        )
    }

    @Test
    @DisplayName("수정 화면은 수정 결과와 함께 eventVisibility를 넘긴다")
    fun `수정 화면 공개 상태 모델`() {
        val event = editResult(ContentVisibility.TESTER_ONLY)
        whenever(getEventForEditUseCase.execute(GetEventForEditQuery(7L))).thenReturn(event)
        val model = ExtendedModelMap()

        assertThat(controller.editPage(7L, model)).isEqualTo("admin/event/edit")

        assertThat(model).containsEntry("event", event).containsEntry("eventVisibility", ContentVisibility.TESTER_ONLY)
    }

    @Test
    @DisplayName("당첨자 화면은 발표 공지를 어드민 보는 범위로 읽는다(숨긴 이벤트도 404가 아니다)")
    fun `당첨자 화면은 어드민 범위`() {
        val announcement = EventWinnerAnnouncementResult(7L, "이벤트", "공지", "내용", LocalDate.of(2026, 12, 1))
        whenever(getEventWinnerSelectionUseCase.execute(GetEventWinnerSelectionQuery(7L))).thenReturn(selection())
        whenever(getEventWinnerAnnouncementUseCase.execute(GetEventWinnerAnnouncementQuery(7L, ViewerScope.ADMIN)))
            .thenReturn(announcement)
        val model = ExtendedModelMap()

        controller.winnersPage(7L, model)

        assertThat(model).containsEntry("announcement", announcement)
        verify(getEventWinnerAnnouncementUseCase).execute(GetEventWinnerAnnouncementQuery(7L, ViewerScope.ADMIN))
    }

    private fun listItem(id: Long, visibility: ContentVisibility) = EventListResult(
        id = id, title = "이벤트$id", subTitle = null, description = null, startedAt = AT, expiredAt = AT,
        status = EventStatusType.ACTIVE, thumbnailUrl = "https://example.com/$id.jpg", visibility = visibility
    )

    private fun page(vararg items: EventListResult) = PagedEventsResult(
        content = items.toList(), page = 0, size = 20, totalElements = items.size.toLong(), totalPages = 1,
        isLast = true
    )

    private fun editResult(visibility: ContentVisibility) = EventEditResult(
        id = 7L, title = "이벤트", subTitle = null, description = null, startedAt = AT, expiredAt = AT,
        status = EventStatusType.ACTIVE, thumbnailUrl = "https://example.com/7.jpg", imageUrls = emptyList(),
        type = EventType.GENERAL, googleFormUrl = null, visibility = visibility
    )

    private fun selection() = EventWinnerSelectionResult(
        eventId = 7L, title = "이벤트", startedAt = AT, expiredAt = AT, status = EventStatusType.ACTIVE,
        winnerSelectable = false, winnerMemberIds = emptyList(), withdrawnWinnerCount = 0, type = EventType.GENERAL,
        entrantCount = 0
    )

    private companion object {
        val AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
