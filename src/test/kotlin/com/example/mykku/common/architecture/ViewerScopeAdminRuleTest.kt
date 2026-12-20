package com.example.mykku.common.architecture

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("보는 범위 규칙 - ViewerScope.ADMIN은 어드민·정의·영속 어댑터 분기에서만 쓴다")
class ViewerScopeAdminRuleTest {

    @Test
    fun `앱 컨트롤러·UseCase·도메인은 ViewerScope ADMIN을 쓰지 않는다`() {
        val found = sources().flatMap { file -> adminUses(file).map { "${relative(file)}: $it" } }
            .filterNot { allowed(it) }

        assertThat(found).`as`(GUIDE).isEmpty()
    }

    @Test
    fun `규칙은 이름으로 고르는 우회(valueOf·entries·values·별표 import)도 ADMIN 사용으로 본다`() {
        val bypasses = listOf(
            "ViewerScope.valueOf(\"ADMIN\")", "ViewerScope.entries.last()", "ViewerScope.values()[2]",
            "import com.example.mykku.common.domain.vo.ViewerScope.*",
            "import com.example.mykku.common.domain.vo.ViewerScope.ADMIN"
        )

        assertThat(bypasses).allMatch { ADMIN_LITERAL.containsMatchIn(it) }
        assertThat(ADMIN_LITERAL.containsMatchIn("ViewerScope.of(member.isTester)")).isFalse()
    }

    @Test
    fun `규칙은 실제 사용 자리를 본다(어드민 패키지에 ViewerScope ADMIN이 있다)`() {
        val adminUses = sources().filter { relative(it).startsWith(ADMIN_PACKAGE) }.flatMap { adminUses(it) }

        assertThat(adminUses).isNotEmpty()
    }

    private fun sources(): List<Path> = Files.walk(SOURCE_ROOT).use { paths ->
        paths.filter { it.toString().endsWith(".kt") }.toList()
    }

    private fun adminUses(file: Path): List<String> =
        Files.readAllLines(file).map { it.trim() }.filter { ADMIN_LITERAL.containsMatchIn(it) }

    private fun allowed(found: String): Boolean =
        found.startsWith(ADMIN_PACKAGE) || found.startsWith(DEFINITION) || PERSISTENCE_ADAPTER.containsMatchIn(found)

    private fun relative(file: Path): String = SOURCE_ROOT.relativize(file).joinToString("/")

    private companion object {
        val SOURCE_ROOT: Path = Path.of("src/main/kotlin/com/example/mykku")
        const val ADMIN_PACKAGE = "admin/"
        const val DEFINITION = "common/domain/vo/ViewerScope.kt:"
        val PERSISTENCE_ADAPTER = Regex("^\\w+/adapter/output/persistence/[^/]+\\.kt:")
        val ADMIN_LITERAL = Regex("ViewerScope\\.(ADMIN|valueOf|entries|values)\\b|import [\\w.]*\\bViewerScope\\.\\*")
        const val GUIDE = "ViewerScope.ADMIN은 어드민이 함께 쓰는 앱 UseCase를 부르는 admin/ 코드, ViewerScope 정의, " +
            "영속 어댑터의 ADMIN 분기에서만 쓴다. 앱 컨트롤러·UseCase가 넘기면 숨김 콘텐츠가 앱에 샌다(CLAUDE.md 보는 범위)"
    }
}
