package com.example.mykku.contest.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestListFilter
import com.example.mykku.contest.domain.vo.ContestSortType
import com.example.mykku.contest.domain.vo.ContestStatusType
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("ContestRepositoryAdapter 공개 상태 통합 테스트")
class ContestVisibilityRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var contestRepository: ContestRepository

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Nested
    @DisplayName("매핑·저장")
    inner class Mapping {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(ContentVisibility::class)
        @DisplayName("visibility 컬럼 값을 findById로 그대로 읽는다")
        fun `공개 상태를 읽는다`(visibility: ContentVisibility) {
            val id = saveContest(visibility)
            flushAndClear()

            assertThat(contestRepository.findById(ContestId(id))!!.visibility).isEqualTo(visibility)
        }

        @Test
        @DisplayName("생성 저장은 도메인의 공개 상태로 INSERT하고, 기존 콘테스트 저장(수정·수상자 지정)은 공개 상태를 쓰지 않는다")
        fun `수정 저장은 공개 상태를 쓰지 않는다`() {
            val id = saveContest(ContentVisibility.TESTER_ONLY)
            flushAndClear()
            val contest = contestRepository.findById(ContestId(id))!!
            jdbcTemplate.update("UPDATE contest SET visibility = 'PRIVATE' WHERE id = ?", id)

            contest.markWinnerSelected()
            contestRepository.save(contest)
            flushAndClear()

            assertThat(visibilityRow(id)).isEqualTo("PRIVATE")
            assertThat(contestRepository.findById(ContestId(id))!!.status).isEqualTo(ContestStatusType.WINNER_SELECTED)
        }
    }

    @Nested
    @DisplayName("updateVisibility 메서드는")
    inner class UpdateVisibility {

        @Test
        @DisplayName("그 행의 공개 상태만 바꾸고 참을 돌려주며, 같은 값으로 바꿔도 참이다")
        fun `바꾼다`() {
            val target = saveContest(ContentVisibility.PUBLIC)
            val other = saveContest(ContentVisibility.PUBLIC)

            assertThat(contestRepository.updateVisibility(ContestId(target), ContentVisibility.TESTER_ONLY)).isTrue()
            assertThat(contestRepository.updateVisibility(ContestId(target), ContentVisibility.TESTER_ONLY)).isTrue()

            assertThat(visibilityRow(target)).isEqualTo("TESTER_ONLY")
            assertThat(visibilityRow(other)).isEqualTo("PUBLIC")
        }

        @Test
        @DisplayName("없는 콘테스트면 거짓이다")
        fun `없는 콘테스트`() {
            val other = saveContest(ContentVisibility.PUBLIC)

            assertThat(contestRepository.updateVisibility(ContestId(other + 1000), ContentVisibility.PRIVATE)).isFalse()
        }

        @Test
        @DisplayName("같은 트랜잭션에서 바꾸기 전에 읽어 둔 콘테스트를 바꾼 뒤 다시 읽으면 새 값이다(영속성 컨텍스트를 비운다)")
        fun `바꾼 뒤 다시 읽으면 새 값`() {
            val id = ContestId(saveContest(ContentVisibility.PUBLIC))
            assertThat(contestRepository.findById(id)!!.visibility).isEqualTo(ContentVisibility.PUBLIC)

            contestRepository.updateVisibility(id, ContentVisibility.PRIVATE)

            assertThat(contestRepository.findById(id)!!.visibility).isEqualTo(ContentVisibility.PRIVATE)
        }
    }

    @Nested
    @DisplayName("findWithPagination 보는 범위")
    inner class ListScope {

        @Test
        @DisplayName("어드민 범위는 공개 상태와 상관없이 모든 콘테스트를 지금 쿼리로 읽는다")
        fun `어드민 범위는 전부`() {
            val ids = ContentVisibility.entries.map { saveContest(it) }

            val page =
                contestRepository.findWithPagination(ContestListFilter.ALL, ContestSortType.LATEST, PAGE, NOW, ADMIN)

            assertThat(page.content.map { it.id.value }).containsExactlyInAnyOrderElementsOf(ids)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(value = ContestListFilter::class, names = ["PENDING_SELECTION", "WINNER_SELECTED"])
        @DisplayName("어드민 전용 필터를 앱 범위로 부르면 IllegalStateException이다(영속 예외 변환으로 감싸진다, 앱 경로에서는 닿을 수 없다)")
        fun `어드민 전용 필터는 앱 범위로 못 부른다`(filter: ContestListFilter) {
            assertThatThrownBy {
                contestRepository.findWithPagination(filter, ContestSortType.LATEST, PAGE, NOW, ViewerScope.TESTER)
            }.hasRootCauseInstanceOf(IllegalStateException::class.java).hasRootCauseMessage(ADMIN_ONLY_MESSAGE + filter)
        }
    }

    @Nested
    @DisplayName("findByStatusAndVisibilityInOrderByIdAsc 메서드는")
    inner class WinnersList {

        @Test
        @DisplayName("상태와 공개 상태 집합으로 거르고 id 오름차순으로 읽는다")
        fun `상태와 공개 상태로 id 오름차순`() {
            val ids = ContentVisibility.entries.map { saveContest(it, ContestStatusType.WINNER_SELECTED) }
            saveContest(ContentVisibility.PUBLIC, ContestStatusType.ACTIVE)

            val tester = contestRepository.findByStatusAndVisibilityInOrderByIdAsc(
                ContestStatusType.WINNER_SELECTED, ViewerScope.TESTER.visibilities
            )

            assertThat(tester.map { it.id.value }).containsExactly(ids[1], ids[2])
        }
    }

    private fun saveContest(
        visibility: ContentVisibility,
        status: ContestStatusType = ContestStatusType.ACTIVE
    ): Long {
        val entity = ContestJpaEntity(
            title = "콘테스트", startedAt = NOW.minusDays(1), expiredAt = NOW.plusDays(1),
            status = status, thumbnailUrl = "https://example.com/thumbnail.jpg", visibility = visibility
        )
        return contestJpaRepository.save(entity).id!!
    }

    private fun visibilityRow(id: Long): String =
        jdbcTemplate.queryForObject("SELECT visibility FROM contest WHERE id = ?", String::class.java, id)!!

    private companion object {
        const val ADMIN_ONLY_MESSAGE = "어드민 전용 목록 필터는 어드민 보는 범위로만 부릅니다: "
        val ADMIN = ViewerScope.ADMIN
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 10, 12, 0)
        val PAGE: PageRequest = PageRequest.of(0, 10)
    }
}
