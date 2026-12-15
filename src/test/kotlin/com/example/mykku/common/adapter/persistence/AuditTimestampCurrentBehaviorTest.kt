package com.example.mykku.common.adapter.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.fannote.application.port.output.FanNotePageRepository
import com.example.mykku.fannote.application.port.output.FanNoteRepository
import com.example.mykku.fannote.domain.entity.FanNote
import com.example.mykku.fannote.domain.entity.FanNotePage
import com.example.mykku.fannote.domain.vo.FanNoteId
import com.example.mykku.fannote.domain.vo.FanNotePageId
import com.example.mykku.preference.application.port.output.GenrePreferenceRepository
import com.example.mykku.preference.application.port.output.GoodsPreferenceRepository
import com.example.mykku.preference.application.port.output.MoodPreferenceRepository
import com.example.mykku.preference.domain.entity.MemberGenrePreference
import com.example.mykku.preference.domain.entity.MemberGoodsPreference
import com.example.mykku.preference.domain.entity.MemberMoodPreference
import com.example.mykku.preference.domain.vo.GenreType
import com.example.mykku.preference.domain.vo.GoodsType
import com.example.mykku.preference.domain.vo.MoodType
import com.example.mykku.preference.domain.vo.PreferenceId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 덕질노트·덕질노트 페이지·취향 3종의 created_at·updated_at은 도메인 값이 아니라 JPA 감사 값이다.
 * 도메인 create/update가 채우는 시각은 저장되지 않는다. 이 테스트는 DB에 남는 감사 값의 현재 동작을 고정한다.
 */
@DisplayName("덕질노트·취향 감사 시각 현재 동작 테스트")
class AuditTimestampCurrentBehaviorTest : BaseRepositoryTest() {

    @Autowired private lateinit var fanNoteRepository: FanNoteRepository
    @Autowired private lateinit var fanNotePageRepository: FanNotePageRepository
    @Autowired private lateinit var genrePreferenceRepository: GenrePreferenceRepository
    @Autowired private lateinit var goodsPreferenceRepository: GoodsPreferenceRepository
    @Autowired private lateinit var moodPreferenceRepository: MoodPreferenceRepository
    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    private val timestampRow = RowMapper { rs, _ ->
        rs.getObject("created_at", LocalDateTime::class.java) to rs.getObject("updated_at", LocalDateTime::class.java)
    }

    @Nested
    @DisplayName("덕질노트")
    inner class FanNoteCase {

        @Test
        @DisplayName("삽입하면 도메인 시각이 아니라 감사 시각이 created_at·updated_at에 같은 값으로 남는다")
        fun `삽입`() {
            val fanNote = FanNote.reconstitute(FanNoteId(0), TITLE, null, null, PRODUCTION_DATE, null, PAST, PAST_LATER)
            val id = fanNoteRepository.save(fanNote).id.value
            flushAndClear()

            assertAuditInsert(timestamps("fan_note", id))
        }

        @Test
        @DisplayName("필드가 바뀐 수정은 updated_at만 갱신하고 created_at은 그대로다")
        fun `필드가 바뀐 수정`() {
            val id = savePastFanNote()

            val fanNote = fanNoteRepository.findById(FanNoteId(id))!!
            fanNoteRepository.save(fanNote.updateInfo("새 제목", null, null, PRODUCTION_DATE, null))
            flushAndClear()

            val (createdAt, updatedAt) = timestamps("fan_note", id)
            assertThat(createdAt).isEqualTo(PAST)
            assertThat(updatedAt).isAfter(PAST)
        }

        @Test
        @DisplayName("필드가 같은 수정은 UPDATE가 없어 updated_at도 그대로다")
        fun `필드가 같은 수정`() {
            val id = savePastFanNote()

            val fanNote = fanNoteRepository.findById(FanNoteId(id))!!
            fanNoteRepository.save(fanNote.updateInfo(TITLE, null, null, PRODUCTION_DATE, null))
            flushAndClear()

            assertThat(timestamps("fan_note", id)).isEqualTo(PAST to PAST)
        }
    }

    @Nested
    @DisplayName("덕질노트 페이지")
    inner class FanNotePageCase {

        @Test
        @DisplayName("save·saveAll 삽입 모두 도메인 시각이 아니라 감사 시각이 같은 값으로 남는다")
        fun `삽입`() {
            val fanNoteId = saveFanNote().id.value
            val viaSave = fanNotePageRepository.save(pastPage(fanNoteId, 1)).id.value
            val viaSaveAll = fanNotePageRepository.saveAll(listOf(pastPage(fanNoteId, 2), pastPage(fanNoteId, 3)))
                .map { it.id.value }
            flushAndClear()

            (listOf(viaSave) + viaSaveAll).forEach { assertAuditInsert(timestamps("fan_note_page", it)) }
        }

        private fun pastPage(fanNoteId: Long, pageNumber: Int) =
            FanNotePage.reconstitute(FanNotePageId(0), fanNoteId, pageNumber, IMAGE_URL, PAST, PAST_LATER)

        @Test
        @DisplayName("필드가 바뀐 수정은 updated_at만 갱신하고 created_at은 그대로다")
        fun `필드가 바뀐 수정`() {
            val id = savePastPage()

            val page = fanNotePageRepository.findById(FanNotePageId(id))!!
            fanNotePageRepository.save(page.updatePage(2, IMAGE_URL))
            flushAndClear()

            val (createdAt, updatedAt) = timestamps("fan_note_page", id)
            assertThat(createdAt).isEqualTo(PAST)
            assertThat(updatedAt).isAfter(PAST)
        }

        @Test
        @DisplayName("필드가 같은 수정은 UPDATE가 없어 updated_at도 그대로다")
        fun `필드가 같은 수정`() {
            val id = savePastPage()

            val page = fanNotePageRepository.findById(FanNotePageId(id))!!
            fanNotePageRepository.save(page.updatePage(1, IMAGE_URL))
            flushAndClear()

            assertThat(timestamps("fan_note_page", id)).isEqualTo(PAST to PAST)
        }

        private fun savePastPage(): Long {
            val fanNoteId = saveFanNote().id.value
            val id = fanNotePageRepository.save(FanNotePage.create(fanNoteId, 1, IMAGE_URL)).id.value
            flushAndClear()
            setTimestamps("fan_note_page", id)
            return id
        }
    }

    @Nested
    @DisplayName("취향 3종")
    inner class PreferenceCase {

        @Test
        @DisplayName("삽입하면 도메인 시각이 아니라 감사 시각이 같은 값으로, 초 단위(TIMESTAMP)로 남는다")
        fun `삽입`() {
            val memberId = createAndSaveMember(memberId = "audit1", email = "audit1@example.com", socialId = "a1").id!!
            val id = PreferenceId(0)
            genrePreferenceRepository.saveAll(
                listOf(MemberGenrePreference.reconstitute(id, memberId, GenreType.KPOP, PAST, PAST_LATER))
            )
            goodsPreferenceRepository.saveAll(
                listOf(MemberGoodsPreference.reconstitute(id, memberId, GoodsType.entries[0], PAST, PAST_LATER))
            )
            moodPreferenceRepository.saveAll(
                listOf(MemberMoodPreference.reconstitute(id, memberId, MoodType.entries[0], PAST, PAST_LATER))
            )
            flushAndClear()
            listOf("member_genre_preference", "member_goods_preference", "member_mood_preference").forEach { table ->
                val (createdAt, updatedAt) = jdbcTemplate.queryForObject(
                    "SELECT created_at, updated_at FROM $table WHERE member_id = ?",
                    timestampRow,
                    memberId
                )!!
                assertThat(createdAt).describedAs(table).isEqualTo(updatedAt).isAfter(PAST_LATER)
                assertThat(createdAt.nano).describedAs(table).isZero()
            }
        }
    }

    private fun saveFanNote(): FanNote =
        fanNoteRepository.save(FanNote.create(TITLE, null, null, PRODUCTION_DATE, null))

    private fun savePastFanNote(): Long {
        val id = saveFanNote().id.value
        flushAndClear()
        setTimestamps("fan_note", id)
        return id
    }

    private fun assertAuditInsert(stored: Pair<LocalDateTime, LocalDateTime>) {
        assertThat(stored.first).isEqualTo(stored.second).isAfter(PAST_LATER)
    }

    private fun setTimestamps(table: String, id: Long) {
        jdbcTemplate.update("UPDATE $table SET created_at = ?, updated_at = ? WHERE id = ?", PAST, PAST, id)
    }

    private fun timestamps(table: String, id: Long): Pair<LocalDateTime, LocalDateTime> =
        jdbcTemplate.queryForObject(
            "SELECT created_at, updated_at FROM $table WHERE id = ?",
            timestampRow,
            id
        )!!

    private companion object {
        const val TITLE = "덕질노트"
        const val IMAGE_URL = "https://example.com/page.jpg"
        val PRODUCTION_DATE: LocalDate = LocalDate.of(2025, 1, 1)
        val PAST: LocalDateTime = LocalDateTime.of(2020, 1, 1, 0, 0)
        val PAST_LATER: LocalDateTime = LocalDateTime.of(2020, 1, 2, 0, 0)
    }
}
