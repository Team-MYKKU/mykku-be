package com.example.mykku.dailymessage.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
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

@DisplayName("하루 덕담 목록은 숨김 행 확인과 목록·개수 조회 사이에 바뀐 행 때문에 공개된 적 없는 덕담을 내지 않는다(B-P2b)")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DailyMessageListSnapshotRaceTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var clock: Clock

    @AfterEach
    fun clean() {
        jdbcTemplate.update("DELETE FROM daily_message")
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(ListRace.Isolation::class)
    @DisplayName("첫 조회 뒤 비공개 덕담이 새로 생겨도 일반 회원 목록·개수에 없다")
    fun `첫 조회 뒤 생긴 비공개 덕담`(isolation: ListRace.Isolation) {
        seedPublicMessages()

        val page = listRacing(isolation) { saveMessage(ContentVisibility.PRIVATE, DAY.plusDays(9)) }

        assertThat(answerOf(page)).isEqualTo(publicAnswer())
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(ListRace.Isolation::class)
    @DisplayName("첫 조회 때 있던 비공개 덕담이 그 뒤 지워져도 일반 회원 목록·개수에 없다")
    fun `첫 조회 뒤 지워진 비공개 덕담`(isolation: ListRace.Isolation) {
        seedPublicMessages()
        val hidden = saveMessage(ContentVisibility.PRIVATE, DAY.plusDays(9))

        val page = listRacing(isolation) { jdbcTemplate.update("DELETE FROM daily_message WHERE id = ?", hidden) }

        assertThat(answerOf(page)).isEqualTo(publicAnswer())
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(ListRace.Isolation::class)
    @DisplayName("첫 조회 뒤 공개 덕담을 비공개로 바꾸면 바꾸기 전이나 뒤 어느 한 시점의 목록·개수다")
    fun `첫 조회 뒤 비공개로 바뀐 덕담`(isolation: ListRace.Isolation) {
        val latest = seedPublicMessages().last()
        val before = publicAnswer()

        val page = listRacing(isolation) {
            jdbcTemplate.update("UPDATE daily_message SET visibility = 'PRIVATE' WHERE id = ?", latest)
        }

        assertThat(answerOf(page)).isIn(before, publicAnswer())
    }

    private fun listRacing(isolation: ListRace.Isolation, change: () -> Unit): Page<Long> {
        val race = ListRace(transactionManager, change)
        val racing = RacingDailyMessageJpaRepository(dailyMessageJpaRepository, race::afterRead)
        val adapter = DailyMessageRepositoryAdapter(racing, clock)
        return race.within(isolation) {
            adapter.findByDateBeforeOrEqual(DAY.plusDays(30), ViewerScope.GENERAL, PAGE).map { it.id.value }
        }
    }

    private fun seedPublicMessages(): List<Long> =
        (0L..2L).map { saveMessage(ContentVisibility.PUBLIC, DAY.plusDays(it)) }

    private fun saveMessage(visibility: ContentVisibility, date: LocalDate): Long =
        dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "덕담", content = "본문", date = date, visibility = visibility)
        ).id!!

    private fun publicAnswer(): ListRace.Answer {
        val ids = jdbcTemplate.queryForList(
            "SELECT id FROM daily_message WHERE visibility = 'PUBLIC' ORDER BY date DESC",
            Long::class.java
        )
        return ListRace.Answer(ids.take(PAGE.pageSize), ids.size.toLong())
    }

    private fun answerOf(page: Page<Long>): ListRace.Answer = ListRace.Answer(page.content, page.totalElements)

    private class RacingDailyMessageJpaRepository(
        private val delegate: DailyMessageJpaRepository,
        private val afterRead: () -> Unit
    ) : DailyMessageJpaRepository by delegate {

        override fun existsByVisibilityNotIn(visibilities: Set<ContentVisibility>): Boolean =
            delegate.existsByVisibilityNotIn(visibilities).also { afterRead() }

        override fun findByDateBeforeOrEqual(date: LocalDate, pageable: Pageable): Page<DailyMessageJpaEntity> =
            delegate.findByDateBeforeOrEqual(date, pageable).also { afterRead() }

        override fun findByDateBeforeOrEqualAndVisibilityIn(
            date: LocalDate,
            visibilities: Set<ContentVisibility>,
            pageable: Pageable
        ): Page<DailyMessageJpaEntity> =
            delegate.findByDateBeforeOrEqualAndVisibilityIn(date, visibilities, pageable).also { afterRead() }
    }

    private companion object {
        val DAY: LocalDate = LocalDate.of(2026, 3, 1)
        val PAGE: PageRequest = PageRequest.of(0, 2, Sort.by(Sort.Direction.DESC, "date"))
    }
}
