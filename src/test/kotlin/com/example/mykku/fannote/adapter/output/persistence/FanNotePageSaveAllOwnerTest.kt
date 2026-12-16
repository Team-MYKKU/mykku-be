package com.example.mykku.fannote.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.fannote.application.port.output.FanNotePageRepository
import com.example.mykku.fannote.application.port.output.FanNoteRepository
import com.example.mykku.fannote.domain.entity.FanNote
import com.example.mykku.fannote.domain.entity.FanNotePage
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("덕질노트 페이지 saveAll의 소유 덕질노트 현재 동작 (P35-③ MAINT-51 기준)")
class FanNotePageSaveAllOwnerTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var fanNoteRepository: FanNoteRepository

    @Autowired
    private lateinit var fanNotePageRepository: FanNotePageRepository

    @Test
    @DisplayName("두 덕질노트의 페이지를 한 목록으로 넘기면 모두 첫 페이지의 덕질노트에 저장된다")
    fun `혼합 목록은 첫 덕질노트에 붙는다`() {
        val first = saveFanNote("첫 덕질노트")
        val second = saveFanNote("둘째 덕질노트")

        fanNotePageRepository.saveAll(listOf(page(first, 1, "a.jpg"), page(second, 2, "b.jpg")))
        flushAndClear()

        assertThat(fanNotePageRepository.findByFanNoteIdOrderByPageNumber(first.id).map { it.imageUrl })
            .containsExactly("a.jpg", "b.jpg")
        assertThat(fanNotePageRepository.findByFanNoteIdOrderByPageNumber(second.id)).isEmpty()
    }

    private fun saveFanNote(title: String): FanNote =
        fanNoteRepository.save(FanNote.create(title, null, null, LocalDate.of(2026, 1, 1), null))

    private fun page(owner: FanNote, number: Int, url: String): FanNotePage =
        FanNotePage.create(fanNoteId = owner.id.value, pageNumber = number, imageUrl = url)
}
