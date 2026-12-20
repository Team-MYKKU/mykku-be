package com.example.mykku.fannote.domain

import com.example.mykku.fannote.domain.entity.FanNotePage
import com.example.mykku.fannote.domain.vo.FanNotePageId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@DisplayName("FanNotePage 도메인 엔티티 테스트")
class FanNotePageTest {

    @Nested
    @DisplayName("create 메서드")
    inner class Create {

        @Test
        @DisplayName("정상적으로 팬노트 페이지를 생성한다")
        fun `팬노트 페이지 생성 - 정상 케이스`() {
            val fanNotePage = FanNotePage.create(
                fanNoteId = 1L,
                pageNumber = 1,
                imageUrl = "https://example.com/page1.jpg"
            )

            assertThat(fanNotePage.id.value).isEqualTo(0L)
            assertThat(fanNotePage.fanNoteId).isEqualTo(1L)
            assertThat(fanNotePage.pageNumber).isEqualTo(1)
            assertThat(fanNotePage.imageUrl).isEqualTo("https://example.com/page1.jpg")
        }

        @Test
        @DisplayName("팬노트 페이지 생성시 id는 0으로 설정된다")
        fun `팬노트 페이지 생성 - 초기 id 값`() {
            val fanNotePage = createFanNotePage()

            assertThat(fanNotePage.id).isEqualTo(FanNotePageId(0L))
        }

        @Test
        @DisplayName("다양한 페이지 번호로 팬노트 페이지를 생성한다")
        fun `팬노트 페이지 생성 - 다양한 페이지 번호`() {
            val page1 = FanNotePage.create(fanNoteId = 1L, pageNumber = 1, imageUrl = "https://example.com/1.jpg")
            val page5 = FanNotePage.create(fanNoteId = 1L, pageNumber = 5, imageUrl = "https://example.com/5.jpg")
            val page100 = FanNotePage.create(fanNoteId = 1L, pageNumber = 100, imageUrl = "https://example.com/100.jpg")

            assertThat(page1.pageNumber).isEqualTo(1)
            assertThat(page5.pageNumber).isEqualTo(5)
            assertThat(page100.pageNumber).isEqualTo(100)
        }

        @Test
        @DisplayName("다른 fanNoteId를 가진 페이지들을 생성한다")
        fun `팬노트 페이지 생성 - 다른 fanNoteId`() {
            val pageForNote1 =
                FanNotePage.create(fanNoteId = 1L, pageNumber = 1, imageUrl = "https://example.com/1.jpg")
            val pageForNote2 =
                FanNotePage.create(fanNoteId = 2L, pageNumber = 1, imageUrl = "https://example.com/2.jpg")

            assertThat(pageForNote1.fanNoteId).isEqualTo(1L)
            assertThat(pageForNote2.fanNoteId).isEqualTo(2L)
        }
    }

    @Nested
    @DisplayName("reconstitute 메서드")
    inner class Reconstitute {

        @Test
        @DisplayName("저장된 데이터로 FanNotePage를 복원한다")
        fun `복원 - 정상 케이스`() {
            val id = FanNotePageId(100L)

            val fanNotePage = FanNotePage.reconstitute(
                id = id,
                fanNoteId = 50L,
                pageNumber = 3,
                imageUrl = "https://example.com/restored-page.jpg"
            )

            assertThat(fanNotePage.id).isEqualTo(id)
            assertThat(fanNotePage.id.value).isEqualTo(100L)
            assertThat(fanNotePage.fanNoteId).isEqualTo(50L)
            assertThat(fanNotePage.pageNumber).isEqualTo(3)
            assertThat(fanNotePage.imageUrl).isEqualTo("https://example.com/restored-page.jpg")
        }

        @Test
        @DisplayName("다양한 페이지 번호로 복원한다")
        fun `복원 - 다양한 페이지 번호`() {

            val page0 = FanNotePage.reconstitute(
                id = FanNotePageId(1L),
                fanNoteId = 1L,
                pageNumber = 0,
                imageUrl = "https://example.com/0.jpg"
            )
            val page999 = FanNotePage.reconstitute(
                id = FanNotePageId(2L),
                fanNoteId = 1L,
                pageNumber = 999,
                imageUrl = "https://example.com/999.jpg"
            )

            assertThat(page0.pageNumber).isEqualTo(0)
            assertThat(page999.pageNumber).isEqualTo(999)
        }
    }

    private fun createFanNotePage(): FanNotePage {
        return FanNotePage.create(
            fanNoteId = 1L,
            pageNumber = 1,
            imageUrl = "https://example.com/page1.jpg"
        )
    }

    private fun createReconstitutedFanNotePage(): FanNotePage {
        return FanNotePage.reconstitute(
            id = FanNotePageId(1L),
            fanNoteId = 1L,
            pageNumber = 1,
            imageUrl = "https://example.com/page1.jpg"
        )
    }
}
