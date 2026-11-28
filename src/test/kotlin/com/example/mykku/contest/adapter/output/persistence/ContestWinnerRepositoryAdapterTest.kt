package com.example.mykku.contest.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestWinnerJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestWinnerJpaRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.contest.domain.entity.ContestWinner
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestParticipationId
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.domain.vo.ContestWinnerId
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.contest.exception.ContestException
import com.example.mykku.feed.adapter.output.persistence.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("ContestWinnerRepositoryAdapter 통합 테스트")
class ContestWinnerRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var contestWinnerRepository: ContestWinnerRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var contestWinnerJpaRepository: ContestWinnerJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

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

    private fun createAndSaveWinner(
        contest: ContestJpaEntity,
        participation: ContestParticipationJpaEntity,
        winnerRank: Int = 1,
        description: String = "1등 상품"
    ): ContestWinnerJpaEntity {
        val winner = ContestWinnerJpaEntity(
            winnerRank = winnerRank,
            description = description,
            contest = contest,
            participation = participation
        )
        return contestWinnerJpaRepository.save(winner)
    }

    private fun saveMember(no: Int): MemberJpaEntity {
        return createAndSaveMember(memberId = "member$no", email = "member$no@example.com", socialId = "social$no")
    }

    private fun createAndSaveSelectedContest(title: String): ContestJpaEntity {
        return createAndSaveContest(
            title = title,
            startedAt = SELECTED_CONTEST_STARTED_AT,
            expiredAt = SELECTED_CONTEST_EXPIRED_AT,
            status = ContestStatusType.WINNER_SELECTED
        )
    }

    private fun saveParticipation(contest: ContestJpaEntity, member: MemberJpaEntity): ContestParticipationJpaEntity {
        return createAndSaveParticipation(contest, member, createAndSaveFeed(member = member))
    }

    private fun awardOf(contest: ContestJpaEntity, member: MemberJpaEntity, winnerRank: Int): ContestWinnerJpaEntity {
        return createAndSaveWinner(contest, saveParticipation(contest, member), winnerRank = winnerRank)
    }

    private fun saveTwoWinnersOf(contest: ContestJpaEntity): List<Long> {
        return listOf(awardOf(contest, saveMember(1), 1), awardOf(contest, saveMember(2), 2)).map { it.id!! }
    }

    private fun winnerIdsOf(contest: ContestJpaEntity): List<Long> {
        return contestWinnerRepository.findByContestId(ContestId(contest.id!!)).map { it.id.value }
    }

    @Nested
    @DisplayName("save 메서드")
    inner class SaveTest {

        @Test
        @DisplayName("콘테스트 우승자를 저장할 수 있다")
        fun saveContestWinner() {
            val member = createAndSaveMember()
            val contest = createAndSaveContest()
            val feed = createAndSaveFeed(member = member)
            val participation = createAndSaveParticipation(contest, member, feed)

            val winner = ContestWinner.create(
                winnerRank = 1,
                awardTitle = "최우수상",
                description = "1등 상품",
                contestId = ContestId(contest.id!!),
                participationId = ContestParticipationId(participation.id!!)
            )

            val saved = contestWinnerRepository.save(winner)

            assertThat(saved.id.value).isGreaterThan(0)
            assertThat(saved.winnerRank).isEqualTo(1)
            assertThat(saved.awardTitle).isEqualTo("최우수상")
            assertThat(saved.description).isEqualTo("1등 상품")
            assertThat(saved.contestId.value).isEqualTo(contest.id)
            assertThat(saved.participationId.value).isEqualTo(participation.id)
        }

        @Test
        @DisplayName("존재하지 않는 콘테스트에 우승자 저장시 예외가 발생한다")
        fun saveWinnerWithInvalidContest() {
            val member = createAndSaveMember()
            val contest = createAndSaveContest()
            val feed = createAndSaveFeed(member = member)
            val participation = createAndSaveParticipation(contest, member, feed)
            val winner = ContestWinner.create(
                winnerRank = 1,
                awardTitle = "최우수상",
                description = "1등 상품",
                contestId = ContestId(999999L),
                participationId = ContestParticipationId(participation.id!!)
            )

            val exception = assertThrows<ContestException> { contestWinnerRepository.save(winner) }

            assertThat(exception.errorCode).isEqualTo(ContestErrorCode.CONTEST_NOT_FOUND)
        }

        @Test
        @DisplayName("존재하지 않는 참여에 우승자 저장시 예외가 발생한다")
        fun saveWinnerWithInvalidParticipation() {
            val contest = createAndSaveContest()

            val winner = ContestWinner.create(
                winnerRank = 1,
                awardTitle = "최우수상",
                description = "1등 상품",
                contestId = ContestId(contest.id!!),
                participationId = ContestParticipationId(999999L)
            )

            val exception = assertThrows<ContestException> { contestWinnerRepository.save(winner) }

            assertThat(exception.errorCode).isEqualTo(ContestErrorCode.PARTICIPATION_NOT_FOUND)
        }
    }

    @Nested
    @DisplayName("saveAll 메서드")
    inner class SaveAllTest {

        @Test
        @DisplayName("여러 우승자를 한번에 저장할 수 있다")
        fun saveAllWinners() {
            val member1 = createAndSaveMember(memberId = "member1")
            val member2 = createAndSaveMember(memberId = "member2")
            val contest = createAndSaveContest()
            val feed1 = createAndSaveFeed(title = "피드1", member = member1)
            val feed2 = createAndSaveFeed(title = "피드2", member = member2)
            val participation1 = createAndSaveParticipation(contest, member1, feed1)
            val participation2 = createAndSaveParticipation(contest, member2, feed2)

            val winners = listOf(
                ContestWinner.create(
                    winnerRank = 1,
                    awardTitle = "최우수상",
                    description = "1등 상품",
                    contestId = ContestId(contest.id!!),
                    participationId = ContestParticipationId(participation1.id!!)
                ),
                ContestWinner.create(
                    winnerRank = 2,
                    awardTitle = "우수상",
                    description = "2등 상품",
                    contestId = ContestId(contest.id!!),
                    participationId = ContestParticipationId(participation2.id!!)
                )
            )

            val savedWinners = contestWinnerRepository.saveAll(winners)

            assertThat(savedWinners).hasSize(2)
            assertThat(savedWinners.map { it.winnerRank }).containsExactlyInAnyOrder(1, 2)
            assertThat(savedWinners.map { it.awardTitle }).containsExactlyInAnyOrder("최우수상", "우수상")
        }

        @Test
        @DisplayName("빈 리스트로 저장하면 빈 리스트를 반환한다")
        fun saveAllEmptyList() {
            val savedWinners = contestWinnerRepository.saveAll(emptyList())

            assertThat(savedWinners).isEmpty()
        }
    }

    @Nested
    @DisplayName("findById 메서드")
    inner class FindByIdTest {

        @Test
        @DisplayName("ID로 우승자를 조회할 수 있다")
        fun findById() {
            val member = createAndSaveMember()
            val contest = createAndSaveContest()
            val feed = createAndSaveFeed(member = member)
            val participation = createAndSaveParticipation(contest, member, feed)
            val savedWinner = createAndSaveWinner(contest, participation)

            val found = contestWinnerRepository.findById(ContestWinnerId(savedWinner.id!!))

            assertThat(found).isNotNull
            assertThat(found!!.winnerRank).isEqualTo(1)
        }

        @Test
        @DisplayName("존재하지 않는 ID로 조회하면 null을 반환한다")
        fun findByIdNotFound() {
            val found = contestWinnerRepository.findById(ContestWinnerId(999999L))

            assertThat(found).isNull()
        }
    }

    @Nested
    @DisplayName("findByContestId 메서드")
    inner class FindByContestIdTest {

        @Test
        @DisplayName("콘테스트 ID로 우승자 목록을 조회할 수 있다")
        fun findByContestId() {
            val member1 = createAndSaveMember(memberId = "member1")
            val member2 = createAndSaveMember(memberId = "member2")
            val contest = createAndSaveContest()
            val feed1 = createAndSaveFeed(title = "피드1", member = member1)
            val feed2 = createAndSaveFeed(title = "피드2", member = member2)
            val participation1 = createAndSaveParticipation(contest, member1, feed1)
            val participation2 = createAndSaveParticipation(contest, member2, feed2)
            createAndSaveWinner(contest, participation1, winnerRank = 1)
            createAndSaveWinner(contest, participation2, winnerRank = 2)

            val winners = contestWinnerRepository.findByContestId(ContestId(contest.id!!))

            assertThat(winners).hasSize(2)
        }

        @Test
        @DisplayName("존재하지 않는 콘테스트 ID로 조회하면 빈 리스트를 반환한다")
        fun findByContestIdNotFound() {
            val winners = contestWinnerRepository.findByContestId(ContestId(999999L))

            assertThat(winners).isEmpty()
        }
    }

    @Nested
    @DisplayName("findByContestIds 메서드")
    inner class FindByContestIdsTest {

        @Test
        @DisplayName("여러 콘테스트 ID로 우승자 목록을 조회할 수 있다")
        fun findByContestIds() {
            val member = createAndSaveMember()
            val contest1 = createAndSaveContest(title = "콘테스트1")
            val contest2 = createAndSaveContest(title = "콘테스트2")
            val feed1 = createAndSaveFeed(title = "피드1", member = member)
            val feed2 = createAndSaveFeed(title = "피드2", member = member)
            val participation1 = createAndSaveParticipation(contest1, member, feed1)
            val participation2 = createAndSaveParticipation(contest2, member, feed2)
            createAndSaveWinner(contest1, participation1)
            createAndSaveWinner(contest2, participation2)

            val winners = contestWinnerRepository.findByContestIds(
                listOf(ContestId(contest1.id!!), ContestId(contest2.id!!))
            )

            assertThat(winners).hasSize(2)
        }

        @Test
        @DisplayName("빈 콘테스트 ID 목록으로 조회하면 빈 리스트를 반환한다")
        fun findByContestIdsEmpty() {
            val winners = contestWinnerRepository.findByContestIds(emptyList())

            assertThat(winners).isEmpty()
        }
    }

    @Nested
    @DisplayName("existsByContestId 메서드")
    inner class ExistsByContestIdTest {

        @Test
        @DisplayName("콘테스트에 우승자가 있는지 확인할 수 있다")
        fun existsByContestId() {
            val member = createAndSaveMember()
            val contest = createAndSaveContest()
            val feed = createAndSaveFeed(member = member)
            val participation = createAndSaveParticipation(contest, member, feed)
            createAndSaveWinner(contest, participation)

            val exists = contestWinnerRepository.existsByContestId(ContestId(contest.id!!))

            assertThat(exists).isTrue()
        }

        @Test
        @DisplayName("우승자가 없는 콘테스트는 false를 반환한다")
        fun existsByContestIdNotFound() {
            val contest = createAndSaveContest()

            val exists = contestWinnerRepository.existsByContestId(ContestId(contest.id!!))

            assertThat(exists).isFalse()
        }
    }

    @Nested
    @DisplayName("deleteAllByContestId 메서드")
    inner class DeleteAllByContestIdTest {

        @Test
        @DisplayName("콘테스트의 모든 우승자를 삭제할 수 있다")
        fun deleteAllByContestId() {
            val member1 = createAndSaveMember(memberId = "member1")
            val member2 = createAndSaveMember(memberId = "member2")
            val contest = createAndSaveContest()
            val feed1 = createAndSaveFeed(title = "피드1", member = member1)
            val feed2 = createAndSaveFeed(title = "피드2", member = member2)
            val participation1 = createAndSaveParticipation(contest, member1, feed1)
            val participation2 = createAndSaveParticipation(contest, member2, feed2)
            createAndSaveWinner(contest, participation1, winnerRank = 1)
            createAndSaveWinner(contest, participation2, winnerRank = 2)

            contestWinnerRepository.deleteAllByContestId(ContestId(contest.id!!))

            val exists = contestWinnerRepository.existsByContestId(ContestId(contest.id!!))
            assertThat(exists).isFalse()
        }

        @Test
        @DisplayName("존재하지 않는 콘테스트 ID로 삭제해도 예외가 발생하지 않는다")
        fun deleteAllByContestIdNotFound() {
            val contest = createAndSaveSelectedContest("남는 콘테스트")
            val keptIds = saveTwoWinnersOf(contest)

            contestWinnerRepository.deleteAllByContestId(ContestId(999999L))
            flushAndClear()

            assertThat(winnerIdsOf(contest)).containsExactlyInAnyOrderElementsOf(keptIds)
        }
    }

    @Nested
    @DisplayName("deleteAllByParticipationIds 메서드")
    inner class DeleteAllByParticipationIdsTest {

        @Test
        @DisplayName("참여 ID 목록으로 우승자를 삭제할 수 있다")
        fun deleteAllByParticipationIds() {
            val member1 = createAndSaveMember(memberId = "member1")
            val member2 = createAndSaveMember(memberId = "member2")
            val contest = createAndSaveContest()
            val feed1 = createAndSaveFeed(title = "피드1", member = member1)
            val feed2 = createAndSaveFeed(title = "피드2", member = member2)
            val participation1 = createAndSaveParticipation(contest, member1, feed1)
            val participation2 = createAndSaveParticipation(contest, member2, feed2)
            createAndSaveWinner(contest, participation1, winnerRank = 1)
            createAndSaveWinner(contest, participation2, winnerRank = 2)

            contestWinnerRepository.deleteAllByParticipationIds(
                listOf(ContestParticipationId(participation1.id!!))
            )

            val winners = contestWinnerRepository.findByContestId(ContestId(contest.id!!))
            assertThat(winners).hasSize(1)
            assertThat(winners[0].participationId.value).isEqualTo(participation2.id)
        }

        @Test
        @DisplayName("빈 참여 ID 목록으로 삭제해도 예외가 발생하지 않는다")
        fun deleteAllByParticipationIdsEmpty() {
            val contest = createAndSaveSelectedContest("남는 콘테스트")
            val keptIds = saveTwoWinnersOf(contest)

            contestWinnerRepository.deleteAllByParticipationIds(emptyList())
            flushAndClear()

            assertThat(winnerIdsOf(contest)).containsExactlyInAnyOrderElementsOf(keptIds)
        }
    }

    @Nested
    @DisplayName("findByMemberIdAndContestIds 메서드")
    inner class FindByMemberIdAndContestIdsTest {

        @Test
        @DisplayName("같은 콘테스트와 다른 콘테스트의 다른 회원 수상은 빼고 그 회원의 수상만 조회한다")
        fun `회원별 수상 조회 - 다른 회원의 수상은 제외한다`() {
            val member = createAndSaveMember(memberId = "member1")
            val otherMember = createAndSaveMember(memberId = "member2", email = "other@example.com", socialId = "67890")
            val contest1 = createAndSaveContest(title = "콘테스트1")
            val contest2 = createAndSaveContest(title = "콘테스트2")
            val myWinner = createAndSaveWinner(contest1, participationOf(contest1, member), winnerRank = 2)
            createAndSaveWinner(contest1, participationOf(contest1, otherMember), winnerRank = 1)
            createAndSaveWinner(contest2, participationOf(contest2, otherMember), winnerRank = 1)
            flushAndClear()

            val contestIds = listOf(ContestId(contest1.id!!), ContestId(contest2.id!!))
            val winners = contestWinnerRepository.findByMemberIdAndContestIds(member.id, contestIds)

            assertThat(winners.map { it.id.value }).containsExactly(myWinner.id!!)
            assertThat(winners.single().winnerRank).isEqualTo(2)
        }

        @Test
        @DisplayName("요청한 콘테스트 ID 목록에 없는 콘테스트의 수상은 조회하지 않는다")
        fun `회원별 수상 조회 - 요청하지 않은 콘테스트의 수상은 제외한다`() {
            val member = createAndSaveMember()
            val requested = createAndSaveContest(title = "요청 콘테스트")
            val notRequested = createAndSaveContest(title = "요청하지 않은 콘테스트")
            val requestedWinner = createAndSaveWinner(requested, participationOf(requested, member))
            createAndSaveWinner(notRequested, participationOf(notRequested, member))
            flushAndClear()

            val winners = contestWinnerRepository.findByMemberIdAndContestIds(
                member.id,
                listOf(ContestId(requested.id!!))
            )

            assertThat(winners.map { it.id.value }).containsExactly(requestedWinner.id!!)
        }

        @Test
        @DisplayName("빈 콘테스트 ID 목록이면 수상이 있어도 빈 리스트를 반환한다")
        fun `회원별 수상 조회 - 빈 콘테스트 ID 목록이면 빈 리스트다`() {
            val member = createAndSaveMember()
            val contest = createAndSaveContest()
            createAndSaveWinner(contest, participationOf(contest, member))
            flushAndClear()

            val winners = contestWinnerRepository.findByMemberIdAndContestIds(member.id, emptyList())

            assertThat(winners).isEmpty()
        }

        private fun participationOf(contest: ContestJpaEntity, member: MemberJpaEntity): ContestParticipationJpaEntity {
            return createAndSaveParticipation(contest, member, createAndSaveFeed(member = member))
        }
    }

    @Nested
    @DisplayName("findByContestIdAndMemberId 메서드")
    inner class FindByContestIdAndMemberIdTest {

        @Test
        @DisplayName("같은 콘테스트의 다른 회원 수상과 다른 콘테스트의 그 회원 수상은 빼고 요청한 콘테스트·회원의 수상을 돌려준다")
        fun `콘테스트·회원 수상 조회 - 요청한 콘테스트와 회원의 수상만 돌려준다`() {
            val member = saveMember(1)
            val contest = createAndSaveSelectedContest("요청 콘테스트")
            val otherContest = createAndSaveSelectedContest("다른 콘테스트")
            val myWinner = awardOf(contest, member, 2)
            awardOf(contest, saveMember(2), 1)
            awardOf(otherContest, member, 1)
            flushAndClear()

            val found = contestWinnerRepository.findByContestIdAndMemberId(ContestId(contest.id!!), member.id)

            assertThat(found?.id?.value).isEqualTo(myWinner.id)
            assertThat(found?.winnerRank).isEqualTo(2)
        }

        @Test
        @DisplayName("그 회원이 참여만 하고 다른 회원이 수상한 콘테스트면 null을 돌려준다")
        fun `콘테스트·회원 수상 조회 - 다른 회원만 수상한 콘테스트면 null이다`() {
            val member = saveMember(1)
            val contest = createAndSaveSelectedContest("다른 회원 수상 콘테스트")
            saveParticipation(contest, member)
            awardOf(contest, saveMember(2), 1)
            flushAndClear()

            val found = contestWinnerRepository.findByContestIdAndMemberId(ContestId(contest.id!!), member.id)

            assertThat(found).isNull()
        }

        @Test
        @DisplayName("그 회원의 수상이 다른 콘테스트에만 있으면 참여 중인 요청 콘테스트는 null을 돌려준다")
        fun `콘테스트·회원 수상 조회 - 다른 콘테스트의 수상만 있으면 null이다`() {
            val member = saveMember(1)
            val contest = createAndSaveContest(title = "진행 중 콘테스트")
            saveParticipation(contest, member)
            awardOf(createAndSaveSelectedContest("수상한 콘테스트"), member, 1)
            flushAndClear()

            val found = contestWinnerRepository.findByContestIdAndMemberId(ContestId(contest.id!!), member.id)

            assertThat(found).isNull()
        }
    }

    @Nested
    @DisplayName("findByMemberId 메서드")
    inner class FindByMemberIdTest {

        private lateinit var member: MemberJpaEntity
        private lateinit var newestFirst: List<Long>

        @BeforeEach
        fun saveAwardsOfTwoMembers() {
            member = saveMember(1)
            val other = saveMember(2)
            val contests = (1..4).map { createAndSaveSelectedContest("콘테스트$it") }
            val oldest = awardAt(contests[0], member, 2, AWARDED_AT.minusDays(3))
            val newest = awardAt(contests[1], member, 1, AWARDED_AT.minusDays(1))
            val middle = awardAt(contests[2], member, 1, AWARDED_AT.minusDays(2))
            awardAt(contests[0], other, 1, AWARDED_AT)
            awardAt(contests[3], other, 1, AWARDED_AT.minusDays(4))
            flushAndClear()
            newestFirst = listOf(newest, middle, oldest)
        }

        @Test
        @DisplayName("정렬 없는 첫 페이지(크기 2)는 다른 회원 수상 없이 그 회원의 수상을 선정 시각(created_at) 내림차순으로 2건 담는다")
        fun `회원 수상 페이지 조회 - 첫 페이지는 최신 수상 2건이다`() {
            val page = contestWinnerRepository.findByMemberId(member.id, PageRequest.of(0, 2))

            assertThat(page.content.map { it.id.value }).containsExactlyElementsOf(newestFirst.take(2))
            assertThat(page.number).isEqualTo(0)
            assertThat(page.size).isEqualTo(2)
            assertThat(page.totalElements).isEqualTo(3)
            assertThat(page.totalPages).isEqualTo(2)
            assertThat(page.isLast).isFalse()
        }

        @Test
        @DisplayName("정렬 없는 두 번째 페이지(크기 2)에는 그 회원의 가장 오래된 수상 1건만 남고 마지막 페이지다")
        fun `회원 수상 페이지 조회 - 마지막 페이지는 가장 오래된 수상이다`() {
            val page = contestWinnerRepository.findByMemberId(member.id, PageRequest.of(1, 2))

            assertThat(page.content.map { it.id.value }).containsExactly(newestFirst.last())
            assertThat(page.number).isEqualTo(1)
            assertThat(page.totalElements).isEqualTo(3)
            assertThat(page.totalPages).isEqualTo(2)
            assertThat(page.isLast).isTrue()
        }

        @Test
        @DisplayName("페이지 없이 조회하면 다른 회원의 수상은 빼고 그 회원의 수상 전체를 선정 시각 내림차순으로 돌려준다")
        fun `회원 수상 전체 조회 - 그 회원의 수상만 최신순으로 돌려준다`() {
            val winners = contestWinnerRepository.findByMemberId(member.id)

            assertThat(winners.map { it.id.value }).containsExactlyElementsOf(newestFirst)
        }

        private fun awardAt(contest: ContestJpaEntity, owner: MemberJpaEntity, rank: Int, at: LocalDateTime): Long {
            val winner = awardOf(contest, owner, rank)
            jdbcTemplate.update("UPDATE contest_winner SET created_at = ? WHERE id = ?", at, winner.id)
            return winner.id!!
        }
    }

    @Nested
    @DisplayName("countByContestIds 메서드")
    inner class CountByContestIdsTest {

        @Test
        @DisplayName("요청한 콘테스트마다 수상자 수를 콘테스트 id 키로 주고, 수상자 없는 콘테스트와 요청하지 않은 콘테스트는 키가 없다")
        fun `콘테스트별 수상자 수 - 수상자가 있는 요청 콘테스트만 키가 된다`() {
            val members = (1..3).map { saveMember(it) }
            val threeWinners = createAndSaveSelectedContest("수상자 3명")
            val oneWinner = createAndSaveSelectedContest("수상자 1명")
            val noWinner = createAndSaveContest(title = "참여만 있는 콘테스트")
            members.forEachIndexed { index, member -> awardOf(threeWinners, member, index + 1) }
            awardOf(oneWinner, members[0], 1)
            saveParticipation(noWinner, members[1])
            awardOf(createAndSaveSelectedContest("요청하지 않은 콘테스트"), members[2], 1)
            flushAndClear()

            val requested = listOf(threeWinners, oneWinner, noWinner).map { ContestId(it.id!!) }
            val counts = contestWinnerRepository.countByContestIds(requested)

            assertThat(counts).isEqualTo(mapOf(threeWinners.id!! to 3, oneWinner.id!! to 1))
        }
    }

    private companion object {
        val SELECTED_CONTEST_STARTED_AT: LocalDateTime = LocalDateTime.of(2026, 10, 1, 0, 0)
        val SELECTED_CONTEST_EXPIRED_AT: LocalDateTime = LocalDateTime.of(2026, 10, 15, 0, 0)
        val AWARDED_AT: LocalDateTime = LocalDateTime.of(2026, 11, 1, 12, 0)
    }
}
