package com.example.mykku.event.application.usecase

import ch.qos.logback.classic.Level
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.application.dto.UpdateEventCommand
import com.example.mykku.event.application.port.output.EventImageRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.entity.EventImage
import com.example.mykku.event.domain.vo.EventContent
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventImageId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("이벤트 수정 UseCase - 검증 순서와 저장·이미지 교체의 포트 호출 순서 현재 동작 (READ-22 기준)")
class UpdateEventUseCaseImplTest {

    @Mock
    private lateinit var eventRepository: EventRepository

    @Mock
    private lateinit var eventImageRepository: EventImageRepository

    @InjectMocks
    private lateinit var useCase: UpdateEventUseCaseImpl

    @Test
    @DisplayName("성공 - 이벤트·이미지 조회 뒤 저장, 이미지 삭제·저장 순서이고 이미지는 유지 다음 새 순서다")
    fun `성공 경로의 포트 호출 순서`() {
        stubEvent(EventStatusType.ACTIVE)
        stubImages(A, B)

        useCase.execute(command(keep = listOf(B), new = listOf(C)))

        val images = argumentCaptor<List<EventImage>>()
        inOrder(eventRepository, eventImageRepository) {
            verify(eventRepository).findByIdForUpdate(EVENT_ID)
            verify(eventImageRepository).findByEventIds(listOf(EVENT_ID))
            verify(eventRepository).save(any())
            verify(eventImageRepository).deleteAllByEventId(EVENT_ID)
            verify(eventImageRepository).saveAll(images.capture())
        }
        verifyNoMoreInteractions(eventRepository, eventImageRepository)
        assertThat(images.firstValue.map { "${it.orderIndex}:${it.url}" }).containsExactly("0:$B", "1:$C")
    }

    @Test
    @DisplayName("성공 - 썸네일을 바꾸고 이미지를 빼면 INFO 한 줄에 바꾸기 전 썸네일과 뺀 이미지 URL을 남긴다")
    fun `교체 로그는 바꾸기 전 썸네일과 뺀 이미지를 남긴다`() {
        stubEvent(EventStatusType.ACTIVE)
        stubImages(A, B)

        val logs = LogCapture(UpdateEventUseCaseImpl::class.java).use { capture ->
            useCase.execute(command(keep = listOf(B), new = emptyList(), thumbnailUrl = NEW_THUMB))
            capture.messages(Level.INFO)
        }

        assertThat(logs).containsExactly("event images replaced id=1, previousThumbnail=$THUMB, removedImages=[$A]")
    }

    @Test
    @DisplayName("EV001 - 없는 이벤트면 이미지를 읽지 않는다")
    fun `없는 이벤트는 이미지를 읽지 않는다`() {
        whenever(eventRepository.findByIdForUpdate(EVENT_ID)).thenReturn(null)

        assertCode(command(keep = listOf(FOREIGN), new = emptyList()), EventErrorCode.EVENT_NOT_FOUND)

        verifyNoInteractions(eventImageRepository)
    }

    @Test
    @DisplayName("EV104 - 유지 이미지가 남의 URL이면 수상자 선정 뒤 기간 변경이어도 EV104이고 저장하지 않는다")
    fun `유지 이미지 검증이 기간 잠금 검증보다 먼저다`() {
        stubEvent(EventStatusType.WINNER_SELECTED)
        stubImages(A)

        val command = command(keep = listOf(FOREIGN), new = emptyList(), shifted = true)

        assertCode(command, EventErrorCode.INVALID_KEEP_IMAGE_URLS)

        verifyNoMoreInteractions(eventRepository, eventImageRepository)
    }

    @Test
    @DisplayName("EV101 - 이미지가 10장을 넘으면 기간이 역전돼도 EV101이고 저장하지 않는다")
    fun `이미지 장수 검증이 기간 검증보다 먼저다`() {
        stubEvent(EventStatusType.ACTIVE)
        stubImages(A)

        val command = command(keep = listOf(A), new = TEN_NEW, reversed = true)

        assertCode(command, EventErrorCode.EVENT_IMAGE_LIMIT_EXCEEDED)

        verifyNoMoreInteractions(eventRepository, eventImageRepository)
    }

    private fun assertCode(command: UpdateEventCommand, expected: EventErrorCode) {
        val exception = assertThrows<EventException> { useCase.execute(command) }
        assertThat(exception.errorCode).isEqualTo(expected)
    }

    private fun stubEvent(status: EventStatusType) {
        whenever(eventRepository.findByIdForUpdate(EVENT_ID)).thenReturn(event(status))
    }

    private fun stubImages(vararg urls: String) {
        whenever(eventImageRepository.findByEventIds(listOf(EVENT_ID))).thenReturn(urls.toList().mapIndexed(::image))
    }

    private fun image(index: Int, url: String): EventImage =
        EventImage.reconstitute(EventImageId(index + 1L), url, index, EVENT_ID, NOW, NOW)

    private fun command(
        keep: List<String>,
        new: List<String>,
        reversed: Boolean = false,
        shifted: Boolean = false,
        thumbnailUrl: String? = null
    ) = UpdateEventCommand(
        eventId = EVENT_ID.value,
        content = content(reversed, shifted),
        thumbnailUrl = thumbnailUrl,
        keepImageUrls = keep,
        newImageUrls = new
    )

    private fun content(reversed: Boolean, shifted: Boolean): EventContent {
        val start = if (shifted) START.plusDays(1) else START
        return EventContent("새 제목", null, null, if (reversed) END else start, if (reversed) start else END, null)
    }

    private fun event(status: EventStatusType): Event = Event.reconstitute(
        id = EVENT_ID,
        title = "제목",
        subTitle = null,
        description = null,
        startedAt = START,
        expiredAt = END,
        thumbnailUrl = THUMB,
        type = EventType.GENERAL,
        googleFormUrl = null,
        status = status,
        createdAt = NOW,
        updatedAt = NOW,
        visibility = ContentVisibility.PUBLIC
    )

    private companion object {
        val EVENT_ID = EventId(1L)
        const val A = "https://cdn.example.com/a.jpg"
        const val B = "https://cdn.example.com/b.jpg"
        const val C = "https://cdn.example.com/c.jpg"
        const val FOREIGN = "https://cdn.example.com/other-event.jpg"
        const val THUMB = "https://cdn.example.com/thumb.jpg"
        const val NEW_THUMB = "https://cdn.example.com/new-thumb.jpg"
        val TEN_NEW = (1..10).map { "https://cdn.example.com/new-$it.jpg" }
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 1, 10, 0)
        val START: LocalDateTime = LocalDateTime.of(2026, 12, 1, 0, 0)
        val END: LocalDateTime = LocalDateTime.of(2026, 12, 31, 0, 0)
    }
}
