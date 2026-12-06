package com.example.mykku.achievement.application.usecase

import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.adapter.output.persistence.repository.MemberActivityCountJpaRepository
import com.example.mykku.achievement.application.port.input.AwardTitlesUseCase
import com.example.mykku.achievement.domain.TitleThreshold
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.application.dto.AcquireRoleCommand
import com.example.mykku.role.application.port.input.AcquireRoleUseCase
import com.example.mykku.role.application.port.output.MemberRoleRepository
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.SessionFactory
import org.hibernate.stat.Statistics
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("AwardTitlesService 통합 테스트")
class AwardTitlesServiceTest : BaseControllerTest() {

    @Autowired
    private lateinit var awardTitlesUseCase: AwardTitlesUseCase

    @Autowired
    private lateinit var memberRoleRepository: MemberRoleRepository

    @Autowired
    private lateinit var memberRepository: MemberRepository

    @Autowired
    private lateinit var acquireRoleUseCase: AcquireRoleUseCase

    @Autowired
    private lateinit var memberActivityCountJpaRepository: MemberActivityCountJpaRepository

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private fun seedRole(name: String): RoleJpaEntity {
        return roleJpaRepository.save(RoleJpaEntity(name = name, description = name))
    }

    private fun earnedTitleNames(memberId: Long): List<String> {
        return memberRoleRepository.findByMemberIdWithRole(memberId).map { it.role.name }
    }

    private fun activityCount(memberId: Long, activityType: ActivityType): Long? {
        return memberActivityCountJpaRepository.findByMemberIdAndActivityType(memberId, activityType)?.count
    }

    @Test
    @DisplayName("피드 업로드 1회면 첫 번째 칭호를 부여한다")
    fun awardsFirstTitleOnFirstActivity() {
        seedRole("이 몸 등장")
        val member = createAndSaveMember(email = "award_first@test.com", socialId = "award_first")

        awardTitlesUseCase.handleActivity(member.id, ActivityType.FEED_UPLOAD)

        assertThat(earnedTitleNames(member.id)).containsExactly("이 몸 등장")
    }

    @Test
    @DisplayName("임계치 미만 반복 활동에서는 이미 보유한 칭호를 중복 부여하지 않는다")
    fun doesNotAwardDuplicateBelowNextThreshold() {
        seedRole("이 몸 등장")
        seedRole("영역전개")
        val member = createAndSaveMember(email = "award_dup@test.com", socialId = "award_dup")

        repeat(3) { awardTitlesUseCase.handleActivity(member.id, ActivityType.FEED_UPLOAD) }

        assertThat(earnedTitleNames(member.id)).containsExactly("이 몸 등장")
    }

    @Test
    @DisplayName("누적 카운트가 다음 임계치를 넘으면 추가 칭호를 부여한다")
    fun awardsNextTierWhenThresholdCrossed() {
        seedRole("이 몸 등장")
        seedRole("영역전개")
        val member = createAndSaveMember(email = "award_next@test.com", socialId = "award_next")

        repeat(5) { awardTitlesUseCase.handleActivity(member.id, ActivityType.FEED_UPLOAD) }

        assertThat(earnedTitleNames(member.id)).containsExactlyInAnyOrder("이 몸 등장", "영역전개")
    }

    @Test
    @DisplayName("대표 칭호가 없던 멤버는 첫 부여 칭호가 대표로 설정된다")
    fun setsRepresentativeWhenNone() {
        seedRole("이 몸 등장")
        val firstMeeting = seedRole("첫 만남")
        val member = createAndSaveMember(email = "award_rep@test.com", socialId = "award_rep")
        assertThat(member.role).isNull()

        awardTitlesUseCase.handleActivity(member.id, ActivityType.FIRST_LOGIN)

        val reloaded = memberRepository.findById(MemberPk.of(member.id))
        assertThat(reloaded!!.roleId).isEqualTo(firstMeeting.id)
        assertThat(earnedTitleNames(member.id)).containsExactly("첫 만남")
    }

    @Test
    @DisplayName("이미 대표 칭호가 있으면 새 칭호를 부여해도 대표 칭호는 유지된다")
    fun keepsRepresentativeWhenAlreadySet() {
        seedRole("이 몸 등장")
        seedRole("영역전개")
        val member = createAndSaveMember(email = "award_keeprep@test.com", socialId = "award_keeprep")

        awardTitlesUseCase.handleActivity(member.id, ActivityType.FEED_UPLOAD)
        val representativeRoleId = memberRepository.findById(MemberPk.of(member.id))!!.roleId
        repeat(4) { awardTitlesUseCase.handleActivity(member.id, ActivityType.FEED_UPLOAD) }

        assertThat(representativeRoleId).isNotNull()
        assertThat(earnedTitleNames(member.id)).containsExactlyInAnyOrder("이 몸 등장", "영역전개")
        assertThat(memberRepository.findById(MemberPk.of(member.id))!!.roleId).isEqualTo(representativeRoleId)
    }

    @Test
    @DisplayName("새로 부여된 칭호는 미확인 상태로 저장된다")
    fun awardedTitleIsUnchecked() {
        seedRole("여름이었다")
        val member = createAndSaveMember(email = "award_unchecked@test.com", socialId = "award_unchecked")

        awardTitlesUseCase.handleActivity(member.id, ActivityType.LIKE_PRESS)

        val unchecked = memberRoleRepository.findUncheckedByMemberIdWithRole(member.id)
        assertThat(unchecked.map { it.role.name }).containsExactly("여름이었다")
    }

    @Test
    @DisplayName("role 시드가 없는 칭호는 예외 없이 건너뛰고 활동 카운트는 1로 올린다")
    fun skipsMissingRoleWithoutFailing() {
        val member = createAndSaveMember(email = "award_missing@test.com", socialId = "award_missing")

        awardTitlesUseCase.handleActivity(member.id, ActivityType.DAILYMESSAGE_VIEW)

        assertThat(earnedTitleNames(member.id)).isEmpty()
        assertThat(activityCount(member.id, ActivityType.DAILYMESSAGE_VIEW)).isEqualTo(1L)
    }

    @Test
    @DisplayName("시드가 없어 건너뛴 칭호는 나중에 시드하면 다음 활동에서 임계치 순서대로 부여되고 첫 칭호가 대표가 된다")
    fun awardsSkippedTitlesOnNextActivityAfterLateSeed() {
        val member = createAndSaveMember(email = "award_late@test.com", socialId = "award_late")
        repeat(5) { awardTitlesUseCase.handleActivity(member.id, ActivityType.FEED_UPLOAD) }
        seedRole("여름이었다")
        val feedFirst = seedRole("이 몸 등장")
        seedRole("영역전개")

        awardTitlesUseCase.handleActivity(member.id, ActivityType.FEED_UPLOAD)

        assertThat(activityCount(member.id, ActivityType.FEED_UPLOAD)).isEqualTo(6L)
        val awarded = memberRoleRepository.findUncheckedByMemberIdWithRole(member.id).map { it.role.name }
        assertThat(awarded).containsExactly("이 몸 등장", "영역전개")
        assertThat(memberRepository.findById(MemberPk.of(member.id))!!.roleId).isEqualTo(feedFirst.id)
    }

    @Test
    @DisplayName(
        "세 칭호와 다른 활동 칭호('첫 만남', 지연 프록시로 남는 role)를 가진 회원의 활동은 SQL 4개(집계 upsert·조회, " +
            "칭호 이름 IN 조회, 보유 칭호 조회) 이하로 끝나고 보유 칭호 행을 다시 쓰지 않는다 (OPS-10)"
    )
    fun activityWithAllTitlesHeldDoesNotRewriteHeldTitles() {
        TitleThreshold.forActivity(ActivityType.FANNOTE_VIEW).forEach { seedRole(it.roleName) }
        seedRole(TitleThreshold.FIRST_MEETING.roleName)
        val member = createAndSaveMember(email = "award_held@test.com", socialId = "award_held")
        awardTitlesUseCase.handleActivity(member.id, ActivityType.FIRST_LOGIN)
        repeat(30) { awardTitlesUseCase.handleActivity(member.id, ActivityType.FANNOTE_VIEW) }
        val heldBefore = memberRoleRows(member.id)

        val statements = countStatements { awardTitlesUseCase.handleActivity(member.id, ActivityType.FANNOTE_VIEW) }

        assertThat(statements).isLessThanOrEqualTo(4L)
        assertThat(memberRoleRows(member.id)).hasSize(4).isEqualTo(heldBefore)
        assertThat(activityCount(member.id, ActivityType.FANNOTE_VIEW)).isEqualTo(31L)
    }

    @Test
    @DisplayName("다음 임계값을 넘긴 활동은 새 칭호 행만 쓰고 이미 가진 칭호 행은 그대로 둔다 (OPS-10)")
    fun crossingNextThresholdWritesOnlyNewTitle() {
        TitleThreshold.forActivity(ActivityType.FANNOTE_VIEW).forEach { seedRole(it.roleName) }
        val member = createAndSaveMember(email = "award_cross@test.com", socialId = "award_cross")
        repeat(14) { awardTitlesUseCase.handleActivity(member.id, ActivityType.FANNOTE_VIEW) }
        val heldBefore = memberRoleRows(member.id)

        awardTitlesUseCase.handleActivity(member.id, ActivityType.FANNOTE_VIEW)

        assertThat(memberRoleRows(member.id).take(1)).hasSize(1).isEqualTo(heldBefore)
        assertThat(earnedTitleNames(member.id)).containsExactlyInAnyOrder("초보 오타쿠", "중수 오타쿠")
    }

    @Test
    @DisplayName(
        "어드민이 준 무관한 칭호가 많아도 세 칭호를 가진 회원의 활동 한 번은 SQL 수·읽는 행 수·읽는 엔티티 수가 " +
            "무관한 칭호가 없는 회원과 같고 칭호 행을 새로 쓰지 않는다 (OPS-10, 교차 리뷰 2)"
    )
    fun heldTitleLookupIsBoundedByCandidateTitles() {
        FAN_NOTE_TITLES.forEach { seedRole(it.roleName) }
        val unrelated = (1..UNRELATED).map { seedRole("어드민 칭호 $it") }
        val plain = memberHoldingFanNoteTitles("award_plain")
        val decorated = memberHoldingFanNoteTitles("award_decorated")
        unrelated.forEach { acquireRoleUseCase.acquireRole(AcquireRoleCommand(decorated.id, it.id!!)) }
        val decoratedRows = memberRoleRows(decorated.id)

        val plainWork = measure { awardTitlesUseCase.handleActivity(plain.id, ActivityType.FANNOTE_VIEW) }
        val decoratedWork = measure { awardTitlesUseCase.handleActivity(decorated.id, ActivityType.FANNOTE_VIEW) }

        assertThat(decoratedWork).isEqualTo(plainWork)
        assertThat(memberRoleRows(decorated.id)).isEqualTo(decoratedRows).hasSize(FAN_NOTE_TITLES.size + UNRELATED)
    }

    private fun memberHoldingFanNoteTitles(socialId: String): MemberJpaEntity {
        val member = createAndSaveMember(memberId = socialId, email = "$socialId@test.com", socialId = socialId)
        repeat(FAN_NOTE_TITLES.maxOf { it.threshold }.toInt()) {
            awardTitlesUseCase.handleActivity(member.id, ActivityType.FANNOTE_VIEW)
        }
        return member
    }

    private fun measure(action: () -> Unit): QueryWork {
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        val wasEnabled = statistics.isStatisticsEnabled
        statistics.isStatisticsEnabled = true
        val before = QueryWork.of(statistics)
        try {
            action()
        } finally {
            statistics.isStatisticsEnabled = wasEnabled
        }
        return QueryWork.of(statistics) - before
    }

    private fun memberRoleRows(memberId: Long): List<MemberRoleRow> = jdbcTemplate.query(
        "SELECT id, role_id, updated_at FROM member_role WHERE member_id = ? ORDER BY id",
        { rs, _ -> MemberRoleRow(rs.getLong("id"), rs.getLong("role_id"), rs.getObject(UPDATED_AT, TIME)) },
        memberId
    )

    private fun countStatements(action: () -> Unit): Long {
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        statistics.clear()
        statistics.isStatisticsEnabled = true
        try {
            action()
        } finally {
            statistics.isStatisticsEnabled = false
        }
        return statistics.prepareStatementCount
    }

    private data class MemberRoleRow(val id: Long, val roleId: Long, val updatedAt: LocalDateTime)

    private data class QueryWork(val statements: Long, val entityLoads: Long, val rowsReturned: Long) {

        operator fun minus(before: QueryWork): QueryWork =
            QueryWork(
                statements - before.statements,
                entityLoads - before.entityLoads,
                rowsReturned - before.rowsReturned
            )

        companion object {
            fun of(statistics: Statistics): QueryWork = QueryWork(
                statements = statistics.prepareStatementCount,
                entityLoads = statistics.entityLoadCount,
                rowsReturned = statistics.queries.sumOf { statistics.getQueryStatistics(it).executionRowCount }
            )
        }
    }

    private companion object {
        const val UPDATED_AT = "updated_at"
        const val UNRELATED = 10
        val TIME = LocalDateTime::class.java
        val FAN_NOTE_TITLES = TitleThreshold.forActivity(ActivityType.FANNOTE_VIEW)
    }
}
