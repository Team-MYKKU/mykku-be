package com.example.mykku.contest.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.application.port.output.ContestTagRepository
import com.example.mykku.contest.domain.entity.ContestTag
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.contest.exception.ContestException
import com.example.mykku.util.HibernateStatisticsDelta
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("ContestTagRepositoryAdapter 통합 테스트")
class ContestTagRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var contestTagRepository: ContestTagRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Nested
    @DisplayName("saveAll 메서드")
    inner class SaveAllTest {

        @Test
        @DisplayName("여러 콘테스트 태그를 한번에 저장할 수 있다")
        fun saveAllContestTags() {
            val contest = createAndSaveContest()
            val tags = listOf(
                ContestTag.create(title = "태그1", contestId = ContestId(contest.id!!)),
                ContestTag.create(title = "태그2", contestId = ContestId(contest.id!!)),
                ContestTag.create(title = "태그3", contestId = ContestId(contest.id!!))
            )

            val savedTags = contestTagRepository.saveAll(tags)

            assertThat(savedTags).hasSize(3)
            assertThat(savedTags.map { it.title }).containsExactlyInAnyOrder("태그1", "태그2", "태그3")
        }

        @Test
        @DisplayName("빈 리스트로 저장하면 빈 리스트를 반환한다")
        fun saveAllEmptyList() {
            val savedTags = contestTagRepository.saveAll(emptyList())

            assertThat(savedTags).isEmpty()
        }

        @Test
        @DisplayName("존재하지 않는 콘테스트에 태그 저장시 예외가 발생한다")
        fun saveAllWithInvalidContest() {
            val tags = listOf(
                ContestTag.create(title = "태그1", contestId = ContestId(999999L))
            )

            val exception = assertThrows<ContestException> { contestTagRepository.saveAll(tags) }

            assertThat(exception.errorCode).isEqualTo(ContestErrorCode.CONTEST_NOT_FOUND)
        }
    }

    @Nested
    @DisplayName("findByContestIds 메서드")
    inner class FindByContestIdsTest {

        @Test
        @DisplayName("콘테스트 ID 목록으로 태그를 조회할 수 있다")
        fun findByContestIds() {
            val contest1 = createAndSaveContest(title = "콘테스트1")
            val contest2 = createAndSaveContest(title = "콘테스트2")

            contestTagRepository.saveAll(
                listOf(
                    ContestTag.create("태그1", ContestId(contest1.id!!)),
                    ContestTag.create("태그2", ContestId(contest1.id!!)),
                    ContestTag.create("태그3", ContestId(contest2.id!!))
                )
            )

            val tags = contestTagRepository.findByContestIds(
                listOf(ContestId(contest1.id!!), ContestId(contest2.id!!))
            )

            assertThat(tags).hasSize(3)
        }

        @Test
        @DisplayName("빈 콘테스트 ID 목록으로 조회하면 빈 리스트를 반환한다")
        fun findByContestIdsEmpty() {
            val tags = contestTagRepository.findByContestIds(emptyList())

            assertThat(tags).isEmpty()
        }

        @Test
        @DisplayName("존재하지 않는 콘테스트 ID로 조회하면 빈 리스트를 반환한다")
        fun findByContestIdsNotFound() {
            val tags = contestTagRepository.findByContestIds(listOf(ContestId(999999L)))

            assertThat(tags).isEmpty()
        }

        @Test
        @DisplayName("특정 콘테스트의 태그만 조회할 수 있다")
        fun findBySpecificContestId() {
            val contest1 = createAndSaveContest(title = "콘테스트1")
            val contest2 = createAndSaveContest(title = "콘테스트2")

            contestTagRepository.saveAll(
                listOf(
                    ContestTag.create("태그1", ContestId(contest1.id!!)),
                    ContestTag.create("태그2", ContestId(contest1.id!!)),
                    ContestTag.create("태그3", ContestId(contest2.id!!))
                )
            )

            val tags = contestTagRepository.findByContestIds(listOf(ContestId(contest1.id!!)))

            assertThat(tags).hasSize(2)
            assertThat(tags.all { it.contestId.value == contest1.id }).isTrue()
        }
    }

    @Nested
    @DisplayName("findPublicContestTagTitlesIn 메서드")
    inner class FindPublicContestTagTitlesInTest {

        @Test
        @DisplayName("태그 제목 목록 중 공개 콘테스트 태그의 제목을 돌려준다")
        fun findPublicContestTagTitlesIn() {
            val contest = createAndSaveContest()
            contestTagRepository.saveAll(
                listOf(
                    ContestTag.create("태그A", ContestId(contest.id!!)),
                    ContestTag.create("태그B", ContestId(contest.id!!)),
                    ContestTag.create("태그C", ContestId(contest.id!!))
                )
            )

            val titles = contestTagRepository.findPublicContestTagTitlesIn(listOf("태그A", "태그B"))

            assertThat(titles).containsExactlyInAnyOrder("태그A", "태그B")
        }

        @Test
        @DisplayName("빈 제목 목록으로 조회하면 SQL 없이 빈 집합을 반환한다")
        fun findPublicContestTagTitlesInEmpty() {
            val statements = HibernateStatisticsDelta(entityManagerFactory).statements {
                assertThat(contestTagRepository.findPublicContestTagTitlesIn(emptyList())).isEmpty()
            }

            assertThat(statements).isZero()
        }

        @Test
        @DisplayName("존재하지 않는 제목으로 조회하면 빈 집합을 반환한다")
        fun findPublicContestTagTitlesInNotFound() {
            assertThat(contestTagRepository.findPublicContestTagTitlesIn(listOf("존재하지않는태그"))).isEmpty()
        }

        @Test
        @DisplayName("일부만 존재하는 제목으로 조회하면 존재하는 것만, 여러 공개 콘테스트에 같은 제목이 있으면 한 번만 반환한다")
        fun findPublicContestTagTitlesInPartial() {
            listOf(createAndSaveContest(), createAndSaveContest()).forEach {
                contestTagRepository.saveAll(listOf(ContestTag.create("존재하는태그", ContestId(it.id!!))))
            }

            val titles = contestTagRepository.findPublicContestTagTitlesIn(listOf("존재하는태그", "없는태그"))

            assertThat(titles).containsExactly("존재하는태그")
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(value = ContentVisibility::class, names = ["PRIVATE", "TESTER_ONLY"])
        @DisplayName("비공개·테스터만 콘테스트의 태그는 세지 않는다(보는 사람과 무관)")
        fun findPublicContestTagTitlesInHidden(visibility: ContentVisibility) {
            val contest = createAndSaveContest()
            contestTagRepository.saveAll(listOf(ContestTag.create("숨김태그", ContestId(contest.id!!))))
            jdbcTemplate.update("UPDATE contest SET visibility = ? WHERE id = ?", visibility.name, contest.id)
            flushAndClear()

            assertThat(contestTagRepository.findPublicContestTagTitlesIn(listOf("숨김태그"))).isEmpty()
        }

        @Test
        @DisplayName("같은 제목이 숨긴 콘테스트와 공개 콘테스트에 함께 있으면 공개 쪽 때문에 참이다")
        fun findPublicContestTagTitlesInMixed() {
            val hidden = createAndSaveContest()
            val public = createAndSaveContest()
            listOf(hidden, public).forEach {
                contestTagRepository.saveAll(listOf(ContestTag.create("함께태그", ContestId(it.id!!))))
            }
            jdbcTemplate.update("UPDATE contest SET visibility = 'TESTER_ONLY' WHERE id = ?", hidden.id)
            flushAndClear()

            assertThat(contestTagRepository.findPublicContestTagTitlesIn(listOf("함께태그"))).containsExactly("함께태그")
        }
    }

    @Nested
    @DisplayName("deleteAllByContestId 메서드")
    inner class DeleteAllByContestIdTest {

        @Test
        @DisplayName("그 콘테스트의 태그만 지우고 같은 제목이 있어도 다른 콘테스트의 태그는 남긴다")
        fun `콘테스트 태그 삭제 - 다른 콘테스트의 태그는 같은 제목이어도 남는다`() {
            val target = createAndSaveContest(title = "태그를 지울 콘테스트")
            val other = createAndSaveContest(title = "태그가 남는 콘테스트")
            saveTags(target, "덕질", "굿즈")
            val keptIds = saveTags(other, "덕질", "포토카드")

            contestTagRepository.deleteAllByContestId(ContestId(target.id!!))
            flushAndClear()

            assertThat(tagIdsOf(target, other)).containsExactlyInAnyOrderElementsOf(keptIds)
        }

        @Test
        @DisplayName("없는 콘테스트 ID면 예외 없이 끝나고 있는 콘테스트의 태그는 그대로 남긴다")
        fun `콘테스트 태그 삭제 - 없는 콘테스트 ID는 아무것도 지우지 않는다`() {
            val contest = createAndSaveContest()
            val keptIds = saveTags(contest, "덕질", "굿즈")

            contestTagRepository.deleteAllByContestId(ContestId(999999L))
            flushAndClear()

            assertThat(tagIdsOf(contest)).containsExactlyInAnyOrderElementsOf(keptIds)
        }

        private fun saveTags(contest: ContestJpaEntity, vararg titles: String): List<Long> {
            val tags = titles.map { ContestTag.create(it, ContestId(contest.id!!)) }
            return contestTagRepository.saveAll(tags).map { it.id.value }
        }

        private fun tagIdsOf(vararg contests: ContestJpaEntity): List<Long> {
            return contestTagRepository.findByContestIds(contests.map { ContestId(it.id!!) }).map { it.id.value }
        }
    }
}
