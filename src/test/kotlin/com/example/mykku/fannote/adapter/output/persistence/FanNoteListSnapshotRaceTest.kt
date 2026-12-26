package com.example.mykku.fannote.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.util.ListRace
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate

@DisplayName("덕질노트 목록은 숨김 행 확인과 목록·개수 조회 사이에 바뀐 행 때문에 공개된 적 없는 덕질노트를 내지 않는다(B-P2b)")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FanNoteListSnapshotRaceTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var clock: Clock

    @AfterEach
    fun clean() {
        jdbcTemplate.update("DELETE FROM fan_note")
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(ListRace.Isolation::class)
    @DisplayName("첫 조회 뒤 비공개 덕질노트가 새로 생겨도 일반 회원 목록·개수에 없다")
    fun `첫 조회 뒤 생긴 비공개 덕질노트`(isolation: ListRace.Isolation) {
        seedPublicNotes()

        val page = listRacing(isolation) { saveNote(ContentVisibility.PRIVATE, DAY.plusDays(9)) }

        assertThat(answerOf(page)).isEqualTo(publicAnswer())
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(ListRace.Isolation::class)
    @DisplayName("첫 조회 때 있던 비공개 덕질노트가 그 뒤 지워져도 일반 회원 목록·개수에 없다")
    fun `첫 조회 뒤 지워진 비공개 덕질노트`(isolation: ListRace.Isolation) {
        seedPublicNotes()
        val hidden = saveNote(ContentVisibility.PRIVATE, DAY.plusDays(9))

        val page = listRacing(isolation) { jdbcTemplate.update("DELETE FROM fan_note WHERE id = ?", hidden) }

        assertThat(answerOf(page)).isEqualTo(publicAnswer())
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(ListRace.Isolation::class)
    @DisplayName("첫 조회 뒤 공개 덕질노트를 비공개로 바꾸면 바꾸기 전이나 뒤 어느 한 시점의 목록·개수다")
    fun `첫 조회 뒤 비공개로 바뀐 덕질노트`(isolation: ListRace.Isolation) {
        val latest = seedPublicNotes().last()
        val before = publicAnswer()

        val page = listRacing(isolation) {
            jdbcTemplate.update("UPDATE fan_note SET visibility = 'PRIVATE' WHERE id = ?", latest)
        }

        assertThat(answerOf(page)).isIn(before, publicAnswer())
    }

    private fun listRacing(isolation: ListRace.Isolation, change: () -> Unit): Page<Long> {
        val race = ListRace(transactionManager, change)
        val adapter = FanNoteRepositoryAdapter(RacingFanNoteJpaRepository(fanNoteJpaRepository, race::afterRead), clock)
        return race.within(isolation) { adapter.findAll(PAGE, ViewerScope.GENERAL).map { it.id.value } }
    }

    private fun seedPublicNotes(): List<Long> = (0L..2L).map { saveNote(ContentVisibility.PUBLIC, DAY.plusDays(it)) }

    private fun saveNote(visibility: ContentVisibility, productionDate: LocalDate): Long =
        fanNoteJpaRepository.save(
            FanNoteJpaEntity(title = "노트", productionDate = productionDate, visibility = visibility)
        ).id!!

    private fun publicAnswer(): ListRace.Answer {
        val ids = jdbcTemplate.queryForList(
            "SELECT id FROM fan_note WHERE visibility = 'PUBLIC' ORDER BY production_date DESC",
            Long::class.java
        )
        return ListRace.Answer(ids.take(PAGE.pageSize), ids.size.toLong())
    }

    private fun answerOf(page: Page<Long>): ListRace.Answer = ListRace.Answer(page.content, page.totalElements)

    private class RacingFanNoteJpaRepository(
        private val delegate: FanNoteJpaRepository,
        private val afterRead: () -> Unit
    ) : FanNoteJpaRepository by delegate {

        override fun existsByVisibilityNotIn(visibilities: Set<ContentVisibility>): Boolean =
            delegate.existsByVisibilityNotIn(visibilities).also { afterRead() }

        override fun findAll(pageable: Pageable): Page<FanNoteJpaEntity> =
            delegate.findAll(pageable).also { afterRead() }

        override fun findByVisibilityIn(visibilities: Set<ContentVisibility>, pageable: Pageable) =
            delegate.findByVisibilityIn(visibilities, pageable).also { afterRead() }
    }

    private companion object {
        val DAY: LocalDate = LocalDate.of(2026, 3, 1)
        val PAGE: PageRequest = PageRequest.of(0, 2, Sort.by(Sort.Direction.DESC, "productionDate"))
    }
}
