package com.example.mykku.member.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.util.PreviousImageFlyway
import com.example.mykku.util.ScratchSchema
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.assertj.core.api.Assertions.catchThrowable
import org.flywaydb.core.api.FlywayException
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DuplicateKeyException
import java.io.File
import java.sql.SQLException
import java.time.LocalDateTime
import javax.sql.DataSource

@DisplayName("V49 회원 소셜 계정(provider, social_id) UNIQUE 마이그레이션 테스트 (BUG-01)")
class MemberSocialAccountUniqueMigrationTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    @DisplayName(
        "V48 스키마에 같은 소셜 계정 행이 있으면 V49는 1062로 실패하고 V38 인덱스가 그대로 남으며, 실패 기록이 남은 채로 이전 이미지는 " +
            "검증·마이그레이션을 지나고 새 이미지는 행을 정리해도 repair 전까지 막히며, 정리하고 repair하면 V49가 " +
            "기존 행(EMAIL 회원의 social_id NULL 포함)을 그대로 두고 UNIQUE로 바뀌고, V49 뒤 같은 provider·social_id만 거부되며, " +
            "V49 파일이 없는 이전 마이그레이션 목록(되돌린 이전 이미지)으로도 검증·마이그레이션이 그대로 끝난다"
    )
    fun `같은 소셜 계정 행은 V49를 막고 정리·repair 뒤 V49는 기존 행을 두고 같은 계정만 거부하며 이전 이미지는 언제나 검증을 지난다`(
        @TempDir previous: File
    ) {
        assertThat(PreviousImageFlyway.copyMigrationsBefore(VERSION.toInt(), previous)).hasSize(VERSION.toInt() - 1)
        ScratchSchema(dataSource, SCHEMA_SUFFIX).use { scratch ->
            scratch.migrateTo("48")
            EXISTING.forEach { insertMember(scratch, it) }
            assertDuplicateBlocksMigration(scratch)
            assertRecoveryNeedsCleanupAndRepair(scratch, previous)
            scratch.migrateTo(VERSION)

            assertExistingRowsAndHistory(scratch)
            assertOnlySameSocialAccountIsRejected(scratch)
            assertPreviousImagePasses(scratch, previous)
        }
    }

    private fun assertDuplicateBlocksMigration(scratch: ScratchSchema) {
        insertMember(scratch, DUPLICATE)

        val failure = catchThrowable { scratch.migrateTo(VERSION) }

        assertThat(failure).isInstanceOf(FlywayException::class.java)
        assertThat(sqlErrorCodes(failure)).contains(DUPLICATE_ENTRY)
        assertThat(socialAccountIndexes(scratch)).containsExactly(listOf("idx_member_provider_social_id", 1L))
        assertThat(history(scratch)).containsExactly(listOf(VERSION, false))
    }

    private fun assertRecoveryNeedsCleanupAndRepair(scratch: ScratchSchema, previous: File) {
        val rolledBack = PreviousImageFlyway.of(dataSource, scratch.name, previous)
        rolledBack.validate()
        assertThat(rolledBack.migrate().migrationsExecuted).isZero()
        scratch.update("DELETE FROM ${scratch.table(MEMBER)} WHERE id = ?", DUPLICATE.id)

        assertThatThrownBy { scratch.migrateTo(VERSION) }.isInstanceOf(FlywayException::class.java)
        assertThat(history(scratch)).containsExactly(listOf(VERSION, false))
        scratch.repair()
        assertThat(history(scratch)).isEmpty()
    }

    private fun assertExistingRowsAndHistory(scratch: ScratchSchema) {
        assertThat(scratch.rows("SELECT id, provider, social_id, email FROM ${scratch.table(MEMBER)} ORDER BY id"))
            .containsExactlyElementsOf(EXISTING.map { listOf(it.id, it.provider, it.socialId, it.email) })
        assertThat(history(scratch)).containsExactly(listOf(VERSION, true))
        assertThat(socialAccountIndexes(scratch)).containsExactly(listOf("uk_member_provider_social_id", 0L))
    }

    private fun assertOnlySameSocialAccountIsRejected(scratch: ScratchSchema) {
        insertMember(scratch, Row(9, "EMAIL", null, "email-after@example.com"))
        insertMember(scratch, Row(10, "NAVER", SOCIAL_ID, "naver-after@example.com"))

        assertThatThrownBy { insertMember(scratch, Row(11, "GOOGLE", SOCIAL_ID, "google-again@example.com")) }
            .isInstanceOf(DuplicateKeyException::class.java)
        assertThat(scratch.rows("SELECT id FROM ${scratch.table(MEMBER)} WHERE id >= 9 ORDER BY id"))
            .containsExactly(listOf(9L), listOf(10L))
    }

    private fun assertPreviousImagePasses(scratch: ScratchSchema, previous: File) {
        val flyway = PreviousImageFlyway.of(dataSource, scratch.name, previous)

        flyway.validate()
        assertThat(flyway.migrate().migrationsExecuted).isZero()
        assertThat(flyway.info().current().version.version).isEqualTo(VERSION)
    }

    private fun insertMember(scratch: ScratchSchema, row: Row) {
        scratch.update(
            "INSERT INTO ${scratch.table(MEMBER)} (id, member_id, nickname, profile_image, provider, social_id, " +
                "email, email_verified, created_at, updated_at) VALUES (?, NULL, NULL, '', ?, ?, ?, 0, ?, ?)",
            row.id, row.provider, row.socialId, row.email, CREATED_AT, CREATED_AT
        )
    }

    private fun socialAccountIndexes(scratch: ScratchSchema): List<List<Any?>> = scratch.rows(
        "SELECT INDEX_NAME, CAST(MAX(NON_UNIQUE) AS SIGNED) FROM information_schema.STATISTICS " +
            "WHERE TABLE_SCHEMA = '${scratch.name}' AND TABLE_NAME = '$MEMBER' " +
            "AND COLUMN_NAME IN ('provider', 'social_id') GROUP BY INDEX_NAME"
    )

    private fun history(scratch: ScratchSchema): List<List<Any?>> = scratch.rows(
        "SELECT version, success FROM ${scratch.table("flyway_schema_history")} WHERE version = '$VERSION'"
    )

    private fun sqlErrorCodes(failure: Throwable): List<Int> =
        generateSequence(failure) { it.cause }.filterIsInstance<SQLException>().map { it.errorCode }.toList()

    private data class Row(val id: Long, val provider: String, val socialId: String?, val email: String)

    private companion object {
        const val SCHEMA_SUFFIX = "_v49"
        const val MEMBER = "member"
        const val VERSION = "49"
        const val SOCIAL_ID = "social-49"
        const val DUPLICATE_ENTRY = 1062
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 26, 9, 0)
        val EXISTING = listOf(
            Row(1, "EMAIL", null, "email-1@example.com"),
            Row(2, "EMAIL", null, "email-2@example.com"),
            Row(3, "GOOGLE", SOCIAL_ID, "google@example.com"),
            Row(4, "KAKAO", SOCIAL_ID, "kakao@example.com")
        )
        val DUPLICATE = Row(5, "GOOGLE", SOCIAL_ID, "google-duplicate@example.com")
    }
}
