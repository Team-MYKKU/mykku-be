package com.example.mykku.fannote.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.fannote.application.port.output.FanNotePageRepository
import com.example.mykku.fannote.application.port.output.FanNoteRepository
import com.example.mykku.fannote.domain.entity.FanNote
import com.example.mykku.fannote.domain.entity.FanNotePage
import com.example.mykku.fannote.domain.vo.FanNoteId
import com.example.mykku.fannote.domain.vo.FanNotePageId
import com.example.mykku.fannote.exception.FanNoteErrorCode
import com.example.mykku.fannote.exception.FanNoteException
import com.example.mykku.image.ImageCleanupPort
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDate

@ExtendWith(MockitoExtension::class)
@DisplayName("덕질노트 삭제 유스케이스 단위 테스트 (ARCH-11)")
class DeleteFanNoteUseCaseImplTest {

    @Mock
    private lateinit var fanNoteRepository: FanNoteRepository

    @Mock
    private lateinit var fanNotePageRepository: FanNotePageRepository

    @Mock
    private lateinit var imageCleanupPort: ImageCleanupPort

    @InjectMocks
    private lateinit var useCase: DeleteFanNoteUseCaseImpl

    @Test
    @DisplayName("FN001 확인 → 페이지 URL 수집 → 페이지 삭제 → 덕질노트 삭제 → 커버·페이지 URL의 커밋 후 정리 등록 순서다")
    fun `삭제 순서와 정리 대상`() {
        whenever(fanNoteRepository.findById(ID)).thenReturn(fanNote("cover.jpg"))
        whenever(fanNotePageRepository.findByFanNoteIdOrderByPageNumber(ID)).thenReturn(pages("p1.jpg", "p2.jpg"))

        useCase.execute(ID.value)

        inOrder(fanNoteRepository, fanNotePageRepository, imageCleanupPort) {
            verify(fanNoteRepository).findById(ID)
            verify(fanNotePageRepository).findByFanNoteIdOrderByPageNumber(ID)
            verify(fanNotePageRepository).deleteByFanNoteId(ID)
            verify(fanNoteRepository).deleteById(ID)
            verify(imageCleanupPort).deleteAfterCommit(listOf("cover.jpg", "p1.jpg", "p2.jpg"))
        }
        verifyNoMoreInteractions(fanNoteRepository, fanNotePageRepository, imageCleanupPort)
    }

    @Test
    @DisplayName("커버가 없으면 페이지 URL만 정리 대상이다")
    fun `커버 없는 덕질노트`() {
        whenever(fanNoteRepository.findById(ID)).thenReturn(fanNote(null))
        whenever(fanNotePageRepository.findByFanNoteIdOrderByPageNumber(ID)).thenReturn(pages("p1.jpg"))

        useCase.execute(ID.value)

        verify(imageCleanupPort).deleteAfterCommit(listOf("p1.jpg"))
    }

    @Test
    @DisplayName("없는 덕질노트는 FN001이고 페이지 조회·삭제·정리 등록이 없다")
    fun `없는 덕질노트`() {
        whenever(fanNoteRepository.findById(ID)).thenReturn(null)

        val exception = assertThrows<FanNoteException> { useCase.execute(ID.value) }

        assertThat(exception.errorCode).isEqualTo(FanNoteErrorCode.FAN_NOTE_NOT_FOUND)
        verifyNoInteractions(fanNotePageRepository, imageCleanupPort)
    }

    private fun fanNote(cover: String?): FanNote =
        FanNote.reconstitute(ID, "덕질노트", null, null, LocalDate.of(2026, 1, 1), cover, ContentVisibility.PUBLIC)

    private fun pages(vararg urls: String): List<FanNotePage> =
        urls.mapIndexed { index, url -> FanNotePage.reconstitute(FanNotePageId(index + 1L), ID.value, index + 1, url) }

    private companion object {
        val ID = FanNoteId(7L)
    }
}
