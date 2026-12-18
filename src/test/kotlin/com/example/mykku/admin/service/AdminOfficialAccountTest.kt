package com.example.mykku.admin.service

import com.example.mykku.admin.config.AdminOfficialAccountProperties
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.admin.exception.OfficialAccountException
import com.example.mykku.admin.exception.OfficialAccountProblem
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource
import org.springframework.core.io.ClassPathResource
import java.time.LocalDateTime

@DisplayName("어드민 공식 계정 조회 단위 테스트 (회원 PK + 아이디)")
class AdminOfficialAccountTest {

    private val properties = AdminOfficialAccountProperties()
    private val memberRepository: MemberRepository = mock()
    private val officialAccount = AdminOfficialAccount(properties, memberRepository)

    @Test
    @DisplayName("회원 PK나 아이디 중 하나라도 비면 회원을 찾지 않고 NOT_CONFIGURED이고, 쓰기는 AD101로 막는다")
    fun `PK나 아이디가 비면 NOT_CONFIGURED`() {
        listOf<Pair<Long?, String>>(null to "official", PK to "", PK to "   ", null to "").forEach { (pk, id) ->
            configure(pk, id)

            assertThat(officialAccount.status().problem).isEqualTo(OfficialAccountProblem.NOT_CONFIGURED)
            assertProblem(OfficialAccountProblem.NOT_CONFIGURED)
        }
        verifyNoInteractions(memberRepository)
    }

    @Test
    @DisplayName("설정한 PK의 회원이 없으면(탈퇴 등) MEMBER_NOT_FOUND이고, 그 아이디를 가진 다른 회원이 있어도 쓰지 않는다")
    fun `PK의 회원이 없으면 MEMBER_NOT_FOUND`() {
        configure(PK, " official ")

        val status = officialAccount.status()

        assertThat(status.problem).isEqualTo(OfficialAccountProblem.MEMBER_NOT_FOUND)
        assertThat(listOf(status.configuredMemberPk, status.configuredMemberId)).containsExactly(PK, "official")
        assertProblem(OfficialAccountProblem.MEMBER_NOT_FOUND)
        verify(memberRepository, never()).findByMemberId(any())
    }

    @Test
    @DisplayName("PK 회원의 지금 아이디가 설정 아이디와 다르면(아이디 변경·재사용, 대소문자만 달라도) MEMBER_ID_MISMATCH다")
    fun `PK 회원의 아이디가 다르면 MEMBER_ID_MISMATCH`() {
        listOf("renamed", "Official").forEach { currentId ->
            configure(PK, "official")
            whenever(memberRepository.findById(MemberPk.of(PK))).thenReturn(member(currentId, nickname = "공식"))

            assertThat(officialAccount.status().problem).isEqualTo(OfficialAccountProblem.MEMBER_ID_MISMATCH)
            assertProblem(OfficialAccountProblem.MEMBER_ID_MISMATCH)
        }
    }

    @Test
    @DisplayName("PK 회원의 닉네임이 없어 프로필이 미완성이면 PROFILE_INCOMPLETE다")
    fun `프로필 미완성이면 PROFILE_INCOMPLETE`() {
        configure(PK, "official")
        whenever(memberRepository.findById(MemberPk.of(PK))).thenReturn(member("official", nickname = null))

        assertThat(officialAccount.status().problem).isEqualTo(OfficialAccountProblem.PROFILE_INCOMPLETE)
        assertProblem(OfficialAccountProblem.PROFILE_INCOMPLETE)
    }

    @Test
    @DisplayName("PK 회원의 아이디가 설정과 같고 프로필이 완성이면 ready이고, 공식 글은 작성자 PK로만 판단한다")
    fun `PK와 아이디가 맞으면 ready`() {
        configure(PK, "official")
        val member = member("official", nickname = "공식")
        whenever(memberRepository.findById(MemberPk.of(PK))).thenReturn(member)

        val status = officialAccount.status()

        assertThat(status.ready).isTrue()
        assertThat(listOf(status.memberId, status.nickname)).containsExactly("official", "공식")
        assertThat(listOf(status.isAuthorOf(PK), status.isAuthorOf(PK + 1), status.isAuthorOf(null)))
            .containsExactly(true, false, false)
        assertThat(officialAccount.requireMember()).isSameAs(member)
        verify(memberRepository, never()).findByMemberId(any())
    }

    @Test
    @DisplayName("member-pk를 빈 값으로 두면 null로 묶이고 공식 계정은 NOT_CONFIGURED로 막힌다")
    fun `빈 member-pk는 null로 묶인다`() {
        val source = MapConfigurationPropertySource(
            mapOf("admin.official-account.member-pk" to "", "admin.official-account.member-id" to "mykku")
        )

        val bound = Binder(source).bind("admin.official-account", AdminOfficialAccountProperties::class.java).get()

        assertThat(bound.memberPk).isNull()
        assertThat(bound.memberId).isEqualTo("mykku")
        assertThat(AdminOfficialAccount(bound, memberRepository).status().problem)
            .isEqualTo(OfficialAccountProblem.NOT_CONFIGURED)
    }

    @Test
    @DisplayName("dev 설정은 공식 계정을 회원 PK 18, 아이디 mykku로 묶는다")
    fun `dev 설정의 공식 계정`() {
        val devProfile =
            YamlPropertiesFactoryBean().apply { setResources(ClassPathResource("application-dev.yml")) }.getObject()!!
        val source = MapConfigurationPropertySource(
            devProfile.entries
                .filter { (key, _) -> key.toString().startsWith("admin.official-account.") }
                .associate { (key, value) -> key.toString() to value.toString() }
        )

        val bound = Binder(source).bind("admin.official-account", AdminOfficialAccountProperties::class.java).get()

        assertThat(bound.memberPk).isEqualTo(18L)
        assertThat(bound.memberId).isEqualTo("mykku")
    }

    private fun configure(pk: Long?, id: String) {
        properties.memberPk = pk
        properties.memberId = id
    }

    private fun assertProblem(problem: OfficialAccountProblem) {
        val exception = assertThrows<OfficialAccountException> { officialAccount.requireMember() }
        assertThat(exception.errorCode).isEqualTo(AdminErrorCode.INVALID_REQUEST)
        assertThat(exception.problem).isEqualTo(problem)
    }

    private fun member(memberId: String, nickname: String?): Member = Member.reconstitute(
        id = PK,
        memberId = memberId,
        nickname = nickname,
        roleId = null,
        profileImage = "",
        provider = SocialProvider.EMAIL,
        socialId = null,
        email = "official-test@example.com",
        password = "encoded",
        emailVerified = true,
        createdAt = NOW
    )

    private companion object {
        const val PK = 7L
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
