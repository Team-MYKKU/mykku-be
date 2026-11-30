package com.example.mykku.email.adapter.input.web

import com.example.mykku.email.EmailAuthService
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

abstract class TemporaryPasswordSaveTestSupport : EmailAuthConnectionTestSupport() {

    @Autowired
    protected lateinit var emailAuthService: EmailAuthService

    @Autowired
    protected lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    protected val email = uniqueEmail("temp-boundary")

    protected fun saveMemberWithRole(): Pair<MemberJpaEntity, RoleJpaEntity> {
        val role = roleJpaRepository.save(RoleJpaEntity(name = ROLE_NAME))
        return createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!, role = role) to role
    }

    protected fun assertStoredPasswordIsMailed(member: MemberJpaEntity) {
        val mailed = recordingEmailSender.sentTemporaryPasswords.single().temporaryPassword
        val stored = storedPassword(member)
        assertThat(passwordEncoder.matches(mailed, stored)).isTrue()
        assertThat(passwordEncoder.matches(OLD_PASSWORD, stored)).isFalse()
    }

    protected fun roleIdOf(member: MemberJpaEntity): Long? =
        jdbcTemplate.queryForObject(ROLE_ID_QUERY, Long::class.javaObjectType, member.id)

    private companion object {
        const val ROLE_NAME = "임시 비밀번호 경계 칭호"
        const val ROLE_ID_QUERY = "SELECT role_id FROM member WHERE id = ?"
    }
}
