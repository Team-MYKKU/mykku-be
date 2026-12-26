package com.example.mykku.fannote.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.fannote.application.port.output.FanNoteRepository
import com.example.mykku.fannote.domain.entity.FanNote
import com.example.mykku.fannote.domain.vo.FanNoteId
import com.example.mykku.util.SqlShapes
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

@DisplayName("FanNoteRepositoryAdapter 공개 상태 통합 테스트")
class FanNoteVisibilityRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var fanNoteRepository: FanNoteRepository

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Nested
    @DisplayName("매핑·저장")
    inner class Mapping {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(ContentVisibility::class)
        @DisplayName("visibility 컬럼 값을 findById로 그대로 읽는다")
        fun `공개 상태를 읽는다`(visibility: ContentVisibility) {
            val id = saveNote(visibility, LocalDate.of(2026, 1, 1))
            flushAndClear()

            assertThat(fanNoteRepository.findById(FanNoteId(id))!!.visibility).isEqualTo(visibility)
        }

        @Test
        @DisplayName("생성 저장은 도메인의 공개 상태로 INSERT하고, 수정 저장은 공개 상태를 쓰지 않는다")
        fun `수정 저장은 공개 상태를 쓰지 않는다`() {
            val created = fanNoteRepository.save(
                FanNote.create("새 노트", null, null, LocalDate.of(2026, 1, 1), null, ContentVisibility.TESTER_ONLY)
            )
            flushAndClear()
            val note = fanNoteRepository.findById(created.id)!!
            jdbcTemplate.update("UPDATE fan_note SET visibility = 'PRIVATE' WHERE id = ?", created.id.value)

            fanNoteRepository.save(note.updateInfo("바뀐 제목", null, null, LocalDate.of(2026, 2, 1), null))
            flushAndClear()

            assertThat(row(created.id.value)).containsEntry("visibility", "PRIVATE").containsEntry("title", "바뀐 제목")
        }
    }

    @Nested
    @DisplayName("updateVisibility 메서드는")
    inner class UpdateVisibility {

        @Test
        @DisplayName("그 행의 공개 상태만 바꾸고 참이며, 같은 값도 참이고, 없는 덕질노트면 거짓이다")
        fun `바꾼다`() {
            val target = saveNote(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, 1))
            val other = saveNote(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, 2))

            assertThat(fanNoteRepository.updateVisibility(FanNoteId(target), ContentVisibility.TESTER_ONLY)).isTrue()
            assertThat(fanNoteRepository.updateVisibility(FanNoteId(target), ContentVisibility.TESTER_ONLY)).isTrue()
            assertThat(fanNoteRepository.updateVisibility(FanNoteId(other + 1000), ContentVisibility.PRIVATE)).isFalse()

            assertThat(row(target)).containsEntry("visibility", "TESTER_ONLY")
            assertThat(row(other)).containsEntry("visibility", "PUBLIC")
        }

        @Test
        @DisplayName("같은 트랜잭션에서 바꾸기 전에 읽어 둔 덕질노트를 바꾼 뒤 다시 읽으면 새 값이다")
        fun `바꾼 뒤 다시 읽으면 새 값`() {
            val id = FanNoteId(saveNote(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, 1)))
            assertThat(fanNoteRepository.findById(id)!!.visibility).isEqualTo(ContentVisibility.PUBLIC)

            fanNoteRepository.updateVisibility(id, ContentVisibility.PRIVATE)

            assertThat(fanNoteRepository.findById(id)!!.visibility).isEqualTo(ContentVisibility.PRIVATE)
        }
    }

    @Nested
    @DisplayName("findAll 보는 범위")
    inner class ListScope {

        @Test
        @DisplayName("일반은 공개만, 테스터는 공개·테스터만, 어드민은 전부를 제작일 최신순으로 읽고 개수도 범위 안만 센다")
        fun `범위별 목록`() {
            val ids = listOf(
                saveNote(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, 1)),
                saveNote(ContentVisibility.TESTER_ONLY, LocalDate.of(2026, 1, 3)),
                saveNote(ContentVisibility.PRIVATE, LocalDate.of(2026, 1, 4)),
                saveNote(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, 2))
            )

            assertThat(page(ViewerScope.GENERAL)).containsExactly(ids[3], ids[0])
            assertThat(page(ViewerScope.TESTER)).containsExactly(ids[1], ids[3], ids[0])
            assertThat(page(ViewerScope.ADMIN)).containsExactly(ids[2], ids[1], ids[3], ids[0])
            assertThat(fanNoteRepository.findAll(PageRequest.of(0, 1, LATEST), ViewerScope.GENERAL).totalElements)
                .isEqualTo(2)
        }

        @Test
        @DisplayName("읽은 쪽에는 숨긴 덕질노트가 없고 다른 쪽에만 있어도 개수·쪽 수는 보이는 덕질노트만 센다")
        fun `숨긴 행이 쪽 밖에만 있어도 개수는 보이는 행만`() {
            (1..3).forEach { saveNote(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, it)) }
            saveNote(ContentVisibility.PRIVATE, LocalDate.of(2025, 12, 1))

            val first = fanNoteRepository.findAll(PageRequest.of(0, 2, LATEST), ViewerScope.GENERAL)

            assertThat(first.content.map { it.visibility }).containsOnly(ContentVisibility.PUBLIC)
            assertThat(first.totalElements to first.totalPages).isEqualTo(3L to 2)
        }

        @Test
        @DisplayName("보는 범위 밖 덕질노트가 없으면 공개 상태 조건 없는 지금 쿼리만, 있으면 그 쿼리를 먼저 읽은 뒤 조건 붙은 쿼리로 다시 읽는다")
        fun `숨긴 덕질노트가 없으면 지금 쿼리`() {
            saveNote(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, 1))
            saveNote(ContentVisibility.TESTER_ONLY, LocalDate.of(2026, 1, 2))

            assertThat(listQueries(ViewerScope.TESTER)).containsExactly(1, 0)
            assertThat(listQueries(ViewerScope.GENERAL)).containsExactly(1, 1)
        }

        private fun listQueries(scope: ViewerScope): List<Int> {
            val selects = SqlShapes.capture { page(scope) }.filter { it.startsWith("select") && FROM_FAN_NOTE in it }
            return listOf(
                selects.count { !VISIBILITY_IN.containsMatchIn(it) && !VISIBILITY_NOT_IN.containsMatchIn(it) },
                selects.count { VISIBILITY_IN.containsMatchIn(it) }
            )
        }

        private fun page(scope: ViewerScope): List<Long> =
            fanNoteRepository.findAll(PageRequest.of(0, 10, LATEST), scope).content.map { it.id.value }
    }

    private fun saveNote(visibility: ContentVisibility, productionDate: LocalDate): Long =
        fanNoteJpaRepository.save(
            FanNoteJpaEntity(title = "노트", productionDate = productionDate, visibility = visibility)
        ).id!!

    private fun row(id: Long): Map<String, Any?> =
        jdbcTemplate.queryForMap("SELECT visibility, title FROM fan_note WHERE id = ?", id)

    private companion object {
        val LATEST: Sort = Sort.by(Sort.Direction.DESC, "productionDate")
        val VISIBILITY_IN = Regex("\\.visibility in \\(")
        val VISIBILITY_NOT_IN = Regex("\\.visibility not in \\(")
        const val FROM_FAN_NOTE = "from fan_note "
    }
}
