package com.example.mykku.contest.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.domain.entity.ContestParticipation
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestParticipationId
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest

@DisplayName("ContestParticipationRepositoryAdapter 통합 테스트")
class ContestParticipationRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var contestParticipationRepository: ContestParticipationRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    private fun createAndSaveFeed(
        title: String = "테스트 피드",
        content: String = "테스트 내용",
        member: MemberJpaEntity
    ): FeedJpaEntity {
        val board = createAndSaveBoard()
        val feed = FeedJpaEntity(
            title = title,
            content = content,
            board = board,
            member = member
        )
        return feedJpaRepository.save(feed)
    }

    private fun createAndSaveParticipation(
        contest: ContestJpaEntity,
        member: MemberJpaEntity,
        feed: FeedJpaEntity
    ): ContestParticipationJpaEntity {
        val participation = ContestParticipationJpaEntity(
            contest = contest,
            member = member,
            feed = feed
        )
        return contestParticipationJpaRepository.save(participation)
    }

    private fun saveParticipation(contest: ContestJpaEntity, member: MemberJpaEntity): ContestParticipationJpaEntity {
        return createAndSaveParticipation(contest, member, createAndSaveFeed(member = member))
    }

    private fun saveMember(no: Int): MemberJpaEntity {
        return createAndSaveMember(memberId = "member$no", email = "member$no@example.com", socialId = "social$no")
    }

    @Nested
    @DisplayName("save 메서드")
    inner class SaveTest {

        @Test
        @DisplayName("콘테스트 참여를 저장할 수 있다")
        fun saveContestParticipation() {
            val member = createAndSaveMember()
            val contest = createAndSaveContest()
            val feed = createAndSaveFeed(member = member)
            val participation = ContestParticipation.create(
                contestId = ContestId(contest.id!!),
                feedId = feed.id!!,
                memberPk = member.id
            )

            val saved = contestParticipationRepository.save(participation)

            assertThat(saved.id.value).isGreaterThan(0)
            assertThat(saved.contestId.value).isEqualTo(contest.id)
            assertThat(saved.feedId).isEqualTo(feed.id)
        }
    }

    @Nested
    @DisplayName("findById 메서드")
    inner class FindByIdTest {

        @Test
        @DisplayName("ID로 참여를 조회할 수 있다")
        fun findById() {
            val member = createAndSaveMember()
            val contest = createAndSaveContest()
            val feed = createAndSaveFeed(member = member)
            val savedParticipation = createAndSaveParticipation(contest, member, feed)

            val found = contestParticipationRepository.findById(
                ContestParticipationId(savedParticipation.id!!)
            )

            assertThat(found).isNotNull
            assertThat(found!!.contestId.value).isEqualTo(contest.id)
        }

        @Test
        @DisplayName("존재하지 않는 ID로 조회하면 null을 반환한다")
        fun findByIdNotFound() {
            val found = contestParticipationRepository.findById(ContestParticipationId(999999L))

            assertThat(found).isNull()
        }
    }

    @Nested
    @DisplayName("findAllByIdIn 메서드")
    inner class FindAllByIdInTest {

        @Test
        @DisplayName("ID 목록으로 참여 목록을 조회할 수 있다")
        fun findAllByIdIn() {
            val member = createAndSaveMember()
            val contest = createAndSaveContest()
            val feed1 = createAndSaveFeed(title = "피드1", member = member)
            val feed2 = createAndSaveFeed(title = "피드2", member = member)
            val participation1 = createAndSaveParticipation(contest, member, feed1)
            val participation2 = createAndSaveParticipation(contest, member, feed2)

            val found = contestParticipationRepository.findAllByIdIn(
                listOf(
                    ContestParticipationId(participation1.id!!),
                    ContestParticipationId(participation2.id!!)
                )
            )

            assertThat(found).hasSize(2)
        }

        @Test
        @DisplayName("빈 ID 목록으로 조회하면 빈 리스트를 반환한다")
        fun findAllByIdInEmpty() {
            val found = contestParticipationRepository.findAllByIdIn(emptyList())

            assertThat(found).isEmpty()
        }
    }

    @Nested
    @DisplayName("findByContestId 메서드")
    inner class FindByContestIdTest {

        @Test
        @DisplayName("콘테스트 ID로 참여 목록을 페이지네이션으로 조회할 수 있다")
        fun findByContestId() {
            val member = createAndSaveMember()
            val contest = createAndSaveContest()
            val feed1 = createAndSaveFeed(title = "피드1", member = member)
            val feed2 = createAndSaveFeed(title = "피드2", member = member)
            createAndSaveParticipation(contest, member, feed1)
            createAndSaveParticipation(contest, member, feed2)

            val page = contestParticipationRepository.findByContestId(
                ContestId(contest.id!!),
                PageRequest.of(0, 10)
            )

            assertThat(page.content).hasSize(2)
            assertThat(page.totalElements).isEqualTo(2)
        }
    }

    @Nested
    @DisplayName("findByFeedId 메서드")
    inner class FindByFeedIdTest {

        @Test
        @DisplayName("피드 ID로 참여 목록을 조회할 수 있다")
        fun findByFeedId() {
            val member = createAndSaveMember()
            val contest1 = createAndSaveContest(title = "콘테스트1")
            val contest2 = createAndSaveContest(title = "콘테스트2")
            val feed = createAndSaveFeed(member = member)
            createAndSaveParticipation(contest1, member, feed)
            createAndSaveParticipation(contest2, member, feed)

            val participations = contestParticipationRepository.findByFeedId(feed.id!!)

            assertThat(participations).hasSize(2)
        }

        @Test
        @DisplayName("존재하지 않는 피드 ID로 조회하면 빈 리스트를 반환한다")
        fun findByFeedIdNotFound() {
            val participations = contestParticipationRepository.findByFeedId(999999L)

            assertThat(participations).isEmpty()
        }
    }

    @Nested
    @DisplayName("findContestsByMemberId 메서드")
    inner class FindContestsByMemberIdTest {

        @Test
        @DisplayName("회원 ID로 참여한 콘테스트 목록을 조회할 수 있다")
        fun findContestsByMemberId() {
            val member = createAndSaveMember()
            val contest1 = createAndSaveContest(title = "콘테스트1")
            val contest2 = createAndSaveContest(title = "콘테스트2")
            val feed1 = createAndSaveFeed(title = "피드1", member = member)
            val feed2 = createAndSaveFeed(title = "피드2", member = member)
            createAndSaveParticipation(contest1, member, feed1)
            createAndSaveParticipation(contest2, member, feed2)

            val page = contestParticipationRepository.findContestsByMemberIdAndVisibilityIn(
                member.id,
                VISIBLE,
                PageRequest.of(0, 10)
            )

            assertThat(page.content).hasSize(2)
        }

        @Test
        @DisplayName("존재하지 않는 회원 ID로 조회하면 빈 페이지를 반환한다")
        fun findContestsByMemberIdNotFound() {
            val page = contestParticipationRepository.findContestsByMemberIdAndVisibilityIn(
                999999L,
                VISIBLE,
                PageRequest.of(0, 10)
            )

            assertThat(page.content).isEmpty()
        }

        @Test
        @DisplayName("다른 회원의 참여는 회원 참여 콘테스트 목록과 totalElements에 들어가지 않는다")
        fun `회원 참여 콘테스트 조회 - 다른 회원의 참여는 제외한다`() {
            val member = createAndSaveMember(memberId = "member1")
            val otherMember = createAndSaveMember(memberId = "member2", email = "other@example.com", socialId = "67890")
            val shared = createAndSaveContest(title = "함께 참여한 콘테스트")
            val mine = createAndSaveContest(title = "나만 참여한 콘테스트")
            val othersOnly = createAndSaveContest(title = "다른 회원만 참여한 콘테스트")
            listOf(shared, mine).forEach { saveParticipation(it, member) }
            listOf(shared, othersOnly).forEach { saveParticipation(it, otherMember) }
            flushAndClear()

            val page = contestParticipationRepository
                .findContestsByMemberIdAndVisibilityIn(member.id, VISIBLE, PageRequest.of(0, 10))

            assertThat(page.content.map { it.id.value }).containsExactlyInAnyOrder(shared.id!!, mine.id!!)
            assertThat(page.totalElements).isEqualTo(2)
        }
    }

    @Nested
    @DisplayName("existsByMemberIdAndContestIdAndFeedId 메서드")
    inner class ExistsByMemberIdAndContestIdAndFeedIdTest {

        @Test
        @DisplayName("특정 피드로 참여했는지 확인할 수 있다")
        fun existsByMemberIdAndContestIdAndFeedId() {
            val member = createAndSaveMember()
            val contest = createAndSaveContest()
            val feed = createAndSaveFeed(member = member)
            createAndSaveParticipation(contest, member, feed)

            val exists = contestParticipationRepository.existsByMemberIdAndContestIdAndFeedId(
                member.id,
                ContestId(contest.id!!),
                feed.id!!
            )

            assertThat(exists).isTrue()
        }

        @Test
        @DisplayName("해당 피드로 참여하지 않은 경우 false를 반환한다")
        fun existsByMemberIdAndContestIdAndFeedIdNotFound() {
            val member = createAndSaveMember()
            val contest = createAndSaveContest()
            val feed = createAndSaveFeed(member = member)

            val exists = contestParticipationRepository.existsByMemberIdAndContestIdAndFeedId(
                member.id,
                ContestId(contest.id!!),
                feed.id!!
            )

            assertThat(exists).isFalse()
        }
    }

    @Nested
    @DisplayName("deleteAllByIds 메서드")
    inner class DeleteAllByIdsTest {

        @Test
        @DisplayName("참여 id 목록으로 삭제할 수 있다")
        fun deleteAllByIds() {
            val member = createAndSaveMember()
            val contest = createAndSaveContest()
            val feed1 = createAndSaveFeed(title = "피드1", member = member)
            val feed2 = createAndSaveFeed(title = "피드2", member = member)
            val participation1 = createAndSaveParticipation(contest, member, feed1)
            val participation2 = createAndSaveParticipation(contest, member, feed2)

            val ids = listOf(participation1.toDomain().id, participation2.toDomain().id)

            contestParticipationRepository.deleteAllByIds(ids)

            val counts = contestParticipationRepository.countByContestIds(listOf(ContestId(contest.id!!)))
            assertThat(counts).doesNotContainKey(contest.id!!)
        }

        @Test
        @DisplayName("빈 목록으로 삭제해도 예외가 발생하지 않는다")
        fun deleteAllByIdsEmpty() {
            val contest = createAndSaveContest(title = "남는 콘테스트")
            val member = createAndSaveMember()
            val keptIds = List(2) { saveParticipation(contest, member).id!! }

            contestParticipationRepository.deleteAllByIds(emptyList())
            flushAndClear()

            val page = contestParticipationRepository.findByContestId(ContestId(contest.id!!), PageRequest.of(0, 10))
            assertThat(page.content.map { it.id.value }).containsExactlyInAnyOrderElementsOf(keptIds)
        }
    }

    @Nested
    @DisplayName("countByContestIds 메서드")
    inner class CountByContestIdsTest {

        @Test
        @DisplayName(
            "요청한 콘테스트마다 참여 행 수(한 회원이 피드 2건으로 참여하면 2건)를 콘테스트 id 키로 주고, " +
                "참여가 없는 콘테스트와 요청하지 않은 콘테스트는 키가 없다"
        )
        fun `콘테스트별 참여 수 - 참여가 있는 요청 콘테스트만 키가 된다`() {
            val members = (1..2).map { saveMember(it) }
            val threeEntries = createAndSaveContest(title = "참여 3건 콘테스트")
            val oneEntry = createAndSaveContest(title = "참여 1건 콘테스트")
            val noEntry = createAndSaveContest(title = "참여 없는 콘테스트")
            listOf(members[0], members[0], members[1]).forEach { saveParticipation(threeEntries, it) }
            saveParticipation(oneEntry, members[0])
            saveParticipation(createAndSaveContest(title = "요청하지 않은 콘테스트"), members[1])
            flushAndClear()

            val requested = listOf(threeEntries, oneEntry, noEntry).map { ContestId(it.id!!) }
            val counts = contestParticipationRepository.countByContestIds(requested)

            assertThat(counts).isEqualTo(mapOf(threeEntries.id!! to 3, oneEntry.id!! to 1))
        }
    }

    private companion object {
        val VISIBLE = ViewerScope.GENERAL.visibilities
    }
}
