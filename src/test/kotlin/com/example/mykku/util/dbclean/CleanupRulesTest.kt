package com.example.mykku.util.dbclean

import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.kotlin.mock
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("DatabaseCleaner 판별 규칙")
class CleanupRulesTest {

    @Test
    fun `스키마의 첫 정리는 질의 없이 모든 테이블을 TRUNCATE 대상으로 고른다`() {
        val entityManager = mock<EntityManager>()
        val tables = SchemaTables("schema", TABLES, TABLES)

        val dirty = DirtyTables(NativeSql(entityManager), tables).since(null, emptyMap())

        assertThat(dirty).isEqualTo(TABLES)
        verifyNoInteractions(entityManager)
    }

    @Test
    fun `쓰기 수는 기록이 없는 테이블을 0으로 비교하고 기록이 없는 테이블을 따로 고른다`() {
        val before = mapOf("board" to 1L, "member" to 2L)
        val after = mapOf("board" to 1L, "member" to 3L, "role" to 0L)

        assertThat(TableWriteCounts.changed(TABLES, before, after)).containsExactly("member")
        assertThat(TableWriteCounts.unrecorded(TABLES, before)).containsExactly("role")
    }

    @Test
    fun `검증 모드 속성은 true와 false만 받는다`() {
        assertThat(listOf("true", "TRUE").map { CleanupVerification.enabledBy(it) }).containsOnly(true)
        assertThat(listOf(null, "false").map { CleanupVerification.enabledBy(it) }).containsOnly(false)
        listOf("", "yes", "1").forEach { value ->
            assertThatThrownBy { CleanupVerification.enabledBy(value) }
                .isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    @Test
    fun `build_gradle_kts는 -PdbCleanerVerify를 같은 이름의 시스템 속성으로 테스트 JVM에 넘긴다`() {
        val buildScript = Files.readString(Path.of("build.gradle.kts"), UTF_8)
        val property = CleanupVerification.PROPERTY

        assertThat(buildScript).`as`(GUIDE)
            .contains("systemProperty(\"$property\", providers.gradleProperty(\"$property\").getOrElse(\"false\"))")
    }

    private companion object {
        val TABLES = listOf("board", "member", "role")
        const val GUIDE = "-PdbCleanerVerify=true는 이 시스템 속성으로만 테스트 JVM의 CleanupVerification에 닿는다"
    }
}
