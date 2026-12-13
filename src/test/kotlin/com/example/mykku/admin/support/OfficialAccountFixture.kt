package com.example.mykku.admin.support

import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

object OfficialAccountFixture {
    const val MEMBER_PK = 900_000_001L
    const val MEMBER_ID = "testofficial"
    const val NICKNAME = "공식계정"

    fun insert(jdbcTemplate: JdbcTemplate, nickname: String? = NICKNAME, memberId: String = MEMBER_ID) {
        jdbcTemplate.update(INSERT, MEMBER_PK, memberId, nickname, "$memberId@example.com", CREATED_AT, CREATED_AT)
    }

    private const val INSERT = "INSERT INTO member " +
        "(id, member_id, nickname, profile_image, provider, email, password, email_verified, created_at, updated_at) " +
        "VALUES (?, ?, ?, '', 'EMAIL', ?, 'encoded', true, ?, ?)"
    private val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
}
