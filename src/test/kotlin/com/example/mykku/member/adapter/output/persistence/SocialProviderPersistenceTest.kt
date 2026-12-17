package com.example.mykku.member.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("member.provider ENUM 컬럼과 SocialProvider 영속성")
class SocialProviderPersistenceTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var memberRepository: MemberRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("provider 컬럼은 NULL을 허용하는 ENUM이고 값 목록이 SocialProvider 상수 이름과 순서까지 같다")
    fun `provider 컬럼 정의가 SocialProvider 상수와 같다`() {
        val column = jdbcTemplate.queryForMap(
            "SELECT COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT FROM information_schema.COLUMNS " +
                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'member' AND COLUMN_NAME = 'provider'"
        )

        val expected = SocialProvider.entries.joinToString(",", "enum(", ")") { "'${it.name}'" }
        assertThat(column["COLUMN_TYPE"]).isEqualTo(expected)
        assertThat(column["IS_NULLABLE"]).isEqualTo("YES")
        assertThat(column["COLUMN_DEFAULT"]).isNull()
    }

    @Test
    @DisplayName("SocialProvider 상수 전부를 provider로 저장하면 컬럼에 상수 이름이 들어가고 같은 상수로 다시 읽힌다")
    fun `모든 SocialProvider 상수를 저장하고 다시 읽는다`() {
        val saved = SocialProvider.entries.associateWith { saveSocialMember(it) }
        flushAndClear()

        saved.forEach { (provider, id) ->
            assertThat(storedProvider(id)).isEqualTo(provider.name)
            assertThat(memberRepository.findById(MemberPk.of(id))).extracting { it?.provider }.isEqualTo(provider)
        }
    }

    @Test
    @DisplayName("provider가 null인 회원은 컬럼이 NULL로 저장되고 provider가 null로 읽힌다")
    fun `provider가 없는 회원은 NULL로 저장된다`() {
        val id = memberRepository.save(memberWithoutProvider()).id.value
        flushAndClear()

        val loaded = memberRepository.findById(MemberPk.of(id))
        assertThat(storedProvider(id)).isNull()
        assertThat(loaded).isNotNull
        assertThat(loaded!!.provider).isNull()
    }

    private fun saveSocialMember(provider: SocialProvider): Long = memberRepository.save(
        Member.createSocialMember(
            profileImage = "profile.png",
            provider = provider,
            socialId = "social-${provider.name}",
            email = "${provider.name.lowercase()}@example.com"
        )
    ).id.value

    private fun memberWithoutProvider(): Member = Member.reconstitute(
        id = 0,
        memberId = null,
        nickname = null,
        roleId = null,
        profileImage = "profile.png",
        provider = null,
        socialId = null,
        email = "none@example.com",
        password = null,
        emailVerified = false,
        createdAt = LocalDateTime.of(2026, 1, 1, 0, 0)
    )

    private fun storedProvider(id: Long): String? =
        jdbcTemplate.queryForObject("SELECT provider FROM member WHERE id = ?", String::class.java, id)
}
