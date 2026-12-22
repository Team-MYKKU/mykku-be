package com.example.mykku.fannote.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.fannote.application.port.output.FanNotePageRepository
import com.example.mykku.fannote.application.port.output.FanNoteRepository
import com.example.mykku.fannote.domain.entity.FanNote
import com.example.mykku.fannote.domain.entity.FanNotePage
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("덕질노트 페이지 saveAll은 한 덕질노트의 페이지만 받는다 (MAINT-51)")
class FanNotePageSaveAllOwnerTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var fanNoteRepository: FanNoteRepository

    @Autowired
    private lateinit var fanNotePageRepository: FanNotePageRepository

    @Test
    @DisplayName("두 덕질노트의 페이지를 한 목록으로 넘기면 IllegalArgumentException이고 아무것도 저장하지 않는다")
    fun `혼합 목록은 거부하고 저장하지 않는다`() {
        val first = saveFanNote("첫 덕질노트")
        val second = saveFanNote("둘째 덕질노트")

        assertThatThrownBy { fanNotePageRepository.saveAll(listOf(page(first, 1, "a.jpg"), page(second, 2, "b.jpg"))) }
            .isInstanceOf(IllegalArgumentException::class.java)
        flushAndClear()

        assertThat(fanNotePageRepository.findByFanNoteIdOrderByPageNumber(first.id)).isEmpty()
        assertThat(fanNotePageRepository.findByFanNoteIdOrderByPageNumber(second.id)).isEmpty()
    }

    private fun saveFanNote(title: String): FanNote =
        fanNoteRepository.save(
            FanNote.create(title, null, null, LocalDate.of(2026, 1, 1), null, ContentVisibility.PUBLIC)
        )

    private fun page(owner: FanNote, number: Int, url: String): FanNotePage =
        FanNotePage.create(fanNoteId = owner.id.value, pageNumber = number, imageUrl = url)
}
