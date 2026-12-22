package com.example.mykku.member.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.util.PreviousImageFlyway
import com.example.mykku.util.ScratchSchema
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.annotation.Autowired
import java.io.File
import java.time.LocalDateTime
import javax.sql.DataSource

@DisplayName("V42 회원 테스터 표시(is_tester) 마이그레이션 테스트")
class MemberTesterMigrationTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    @DisplayName(
        "V41 스키마에 있던 회원은 V42를 올리면 is_tester가 거짓이고 다른 컬럼은 그대로이며 기록은 성공이고, " +
            "V42 뒤 is_tester는 tinyint(1) NOT NULL DEFAULT 0이라 is_tester를 빼고 넣은 회원도 거짓을 받으며, " +
            "V42 파일이 없는 이전 마이그레이션 목록(되돌린 이전 이미지)으로도 V42가 적용된 스키마의 검증·마이그레이션이 그대로 끝난다"
    )
    fun `V41에서 올리면 기존 회원은 테스터가 아니고 빼고 넣은 회원도 아니며 V42가 없는 이전 이미지도 검증을 지난다`(@TempDir previous: File) {
        ScratchSchema(dataSource, SCHEMA_SUFFIX).use { scratch ->
            scratch.migrateTo("41")
            insertMember(scratch, 7L, "before")
            scratch.migrateTo(VERSION)

            assertExistingMemberIsNotTester(scratch)
            assertTesterColumnAndDefault(scratch)
            assertPreviousImagePasses(scratch, previous)
        }
    }

    private fun assertExistingMemberIsNotTester(scratch: ScratchSchema) {
        assertThat(scratch.rows("SELECT id, member_id, is_tester FROM ${scratch.table(MEMBER)}"))
            .containsExactly(listOf(7L, "before", false))
        assertThat(history(scratch)).containsExactly(listOf(VERSION, "add is tester to member", true))
    }

    private fun assertTesterColumnAndDefault(scratch: ScratchSchema) {
        insertMember(scratch, 9L, "after")

        assertThat(column(scratch)).containsExactly(listOf("tinyint(1)", "NO", "0"))
        assertThat(scratch.rows("SELECT is_tester FROM ${scratch.table(MEMBER)} WHERE id = 9"))
            .containsExactly(listOf(false))
    }

    private fun assertPreviousImagePasses(scratch: ScratchSchema, previous: File) {
        assertThat(PreviousImageFlyway.copyMigrationsBefore(VERSION.toInt(), previous)).hasSize(VERSION.toInt() - 1)
        val flyway = PreviousImageFlyway.of(dataSource, scratch.name, previous)

        flyway.validate()
        assertThat(flyway.migrate().migrationsExecuted).isZero()
        assertThat(flyway.info().current().version.version).isEqualTo(VERSION)
    }

    private fun insertMember(scratch: ScratchSchema, id: Long, memberId: String) {
        scratch.update(
            "INSERT INTO ${scratch.table(MEMBER)} (id, member_id, nickname, profile_image, provider, social_id, " +
                "email, email_verified, created_at, updated_at) VALUES (?, ?, ?, '', 'GOOGLE', ?, ?, 0, ?, ?)",
            id, memberId, "닉$id", "social-$id", "m$id@example.com", CREATED_AT, CREATED_AT
        )
    }

    private fun column(scratch: ScratchSchema): List<List<Any?>> = scratch.rows(
        "SELECT COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT FROM information_schema.COLUMNS " +
            "WHERE TABLE_SCHEMA = '${scratch.name}' AND TABLE_NAME = '$MEMBER' AND COLUMN_NAME = 'is_tester'"
    )

    private fun history(scratch: ScratchSchema): List<List<Any?>> = scratch.rows(
        "SELECT version, description, success FROM ${scratch.table("flyway_schema_history")} " +
            "WHERE version = '$VERSION'"
    )

    private companion object {
        const val SCHEMA_SUFFIX = "_v42"
        const val MEMBER = "member"
        const val VERSION = "42"
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
