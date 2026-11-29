package com.example.mykku.achievement.application.usecase

import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.adapter.output.persistence.repository.MemberActivityCountJpaRepository
import com.example.mykku.achievement.application.port.input.AwardTitlesUseCase
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.application.port.output.MemberRoleRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("AwardTitlesService 통합 테스트")
class AwardTitlesServiceTest : BaseControllerTest() {

    @Autowired
    private lateinit var awardTitlesUseCase: AwardTitlesUseCase

    @Autowired
    private lateinit var memberRoleRepository: MemberRoleRepository

    @Autowired
    private lateinit var memberRepository: MemberRepository

    @Autowired
    private lateinit var memberActivityCountJpaRepository: MemberActivityCountJpaRepository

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
}
