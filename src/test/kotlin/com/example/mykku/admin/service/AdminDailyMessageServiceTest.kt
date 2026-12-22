package com.example.mykku.admin.service

import com.example.mykku.admin.dto.dailymessage.AdminDailyMessageResponse
import com.example.mykku.admin.dto.dailymessage.DailyMessageCreateRequest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.dailymessage.application.dto.CreateDailyMessageCommand
import com.example.mykku.dailymessage.application.dto.DailyMessageResult
import com.example.mykku.dailymessage.application.port.input.CreateDailyMessageUseCase
import com.example.mykku.dailymessage.application.port.input.DeleteDailyMessageUseCase
import com.example.mykku.dailymessage.application.port.input.GetAllDailyMessagesUseCase
import com.example.mykku.dailymessage.application.port.input.GetDailyMessageUseCase
import com.example.mykku.dailymessage.application.port.input.UpdateDailyMessageUseCase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("AdminDailyMessageService 테스트")
class AdminDailyMessageServiceTest {

    private val createDailyMessageUseCase: CreateDailyMessageUseCase = mock()
    private val getAllDailyMessagesUseCase: GetAllDailyMessagesUseCase = mock()
    private val adminDailyMessageService = AdminDailyMessageService(
        createDailyMessageUseCase,
        getAllDailyMessagesUseCase,
        mock<DeleteDailyMessageUseCase>(),
        mock<UpdateDailyMessageUseCase>(),
        mock<GetDailyMessageUseCase>()
    )

    @Test
    @DisplayName("생성 응답은 유스케이스 결과를 그대로 옮기고 createdAt의 나노초도 바꾸지 않는다")
    fun `create - 결과 값 그대로`() {
        val result = DailyMessageResult(
            id = 7L,
            title = "오늘의 메시지",
            content = "내용7",
            date = LocalDate.of(2025, 1, 22),
            createdAt = LocalDateTime.of(2025, 1, 22, 9, 30, 15, 123_456_789),
            visibility = ContentVisibility.PUBLIC
        )
        whenever(
            createDailyMessageUseCase.execute(
                CreateDailyMessageCommand(
                    title = "오늘의 메시지",
                    content = "내용7",
                    date = LocalDate.of(2025, 1, 22),
                    visibility = ContentVisibility.PUBLIC
                )
            )
        ).thenReturn(result)

        val response = adminDailyMessageService.create(
            DailyMessageCreateRequest(title = "오늘의 메시지", content = "내용7", date = LocalDate.of(2025, 1, 22))
        )

        assertThat(response).isEqualTo(
            AdminDailyMessageResponse(
                id = 7L,
                title = "오늘의 메시지",
                content = "내용7",
                date = LocalDate.of(2025, 1, 22),
                createdAt = LocalDateTime.of(2025, 1, 22, 9, 30, 15, 123_456_789)
            )
        )
    }

    @Test
    @DisplayName("목록 응답은 항목 순서와 값, 페이지 정보를 유스케이스 결과 그대로 준다")
    fun `findAll - 결과 값 그대로`() {
        val pageable = PageRequest.of(1, 2)
        val results = listOf(
            summary(id = 3L, title = "첫째", createdAt = LocalDateTime.of(2025, 1, 1, 8, 0, 0, 1)),
            summary(id = 4L, title = "둘째", createdAt = LocalDateTime.of(2025, 1, 2, 8, 0, 0, 999_999_999))
        )
        whenever(getAllDailyMessagesUseCase.execute(pageable)).thenReturn(PageImpl(results, pageable, 5))

        val page = adminDailyMessageService.findAll(pageable)

        assertThat(page.content.map { listOf(it.id, it.title, it.content, it.date, it.createdAt) }).containsExactly(
            listOf(3L, "첫째", "내용3", LocalDate.of(2025, 1, 3), LocalDateTime.of(2025, 1, 1, 8, 0, 0, 1)),
            listOf(4L, "둘째", "내용4", LocalDate.of(2025, 1, 4), LocalDateTime.of(2025, 1, 2, 8, 0, 0, 999_999_999))
        )
        assertThat(page.pageable).isEqualTo(pageable)
        assertThat(page.totalElements).isEqualTo(5)
    }

    private fun summary(id: Long, title: String, createdAt: LocalDateTime) = DailyMessageResult(
        id = id,
        title = title,
        content = "내용$id",
        date = LocalDate.of(2025, 1, id.toInt()),
        createdAt = createdAt,
        visibility = ContentVisibility.PUBLIC
    )
}
