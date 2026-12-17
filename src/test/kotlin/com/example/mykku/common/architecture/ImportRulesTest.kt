package com.example.mykku.common.architecture

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("import 규칙 - 계층·도메인 경계 (ARCH-19)")
class ImportRulesTest {

    @Test
    fun `application은 어느 도메인의 adapter도 import하지 않는다`() {
        assertThat(violations(APPLICATION) { ADAPTER_IMPORT.matches(it) }).`as`(GUIDE).isEmpty()
    }

    @Test
    fun `application은 Spring web·서블릿 타입을 import하지 않는다`() {
        assertThat(violations(APPLICATION) { WEB_IMPORT.matches(it) }).`as`(GUIDE).isEmpty()
    }

    @Test
    fun `domain은 application·adapter·Spring·JPA를 import하지 않는다`() {
        assertThat(violations(DOMAIN) { DOMAIN_FORBIDDEN.matches(it) }).`as`(GUIDE).isEmpty()
    }

    @Test
    fun `application은 다른 도메인의 입력 포트를 import하지 않는다`() {
        val found = violations(APPLICATION) { file, line -> otherDomain(file, line, INPUT_PORT_IMPORT) }

        assertThat(found).`as`(GUIDE).isEmpty()
    }

    @Test
    fun `다른 도메인의 usecase 패키지는 허용한 공유 리더만 import한다`() {
        val found = crossDomainImports(USECASE_IMPORT).filterNot { it in SHARED_READERS }

        assertThat(found).`as`(GUIDE).isEmpty()
    }

    @Test
    fun `출력 포트를 빼면 도메인 간 application import에 순환이 없다`() {
        val edges = crossDomainEdges()

        assertThat(cycles(edges)).`as`(GUIDE).isEmpty()
    }

    private fun violations(layer: String, rule: (String) -> Boolean): List<String> =
        violations(layer) { _, line -> rule(line) }

    private fun violations(layer: String, rule: (Path, String) -> Boolean): List<String> =
        layerSources(layer).flatMap { file ->
            imports(file).filter { rule(file, it) }.map { "${relative(file)}: $it" }
        }

    private fun otherDomain(file: Path, line: String, pattern: Regex): Boolean =
        pattern.matchEntire(line)?.groupValues?.get(1)?.let { it != domainOf(file) } ?: false

    private fun crossDomainImports(pattern: Regex): Set<String> =
        layerSources(APPLICATION).flatMap { file ->
            imports(file).mapNotNull { line ->
                pattern.matchEntire(line)?.takeIf { it.groupValues[1] != domainOf(file) }
                    ?.let { "${domainOf(file)} <- $line" }
            }
        }.toSet()

    private fun crossDomainEdges(): Map<String, Set<String>> =
        layerSources(APPLICATION).flatMap { file ->
            imports(file).mapNotNull { APPLICATION_IMPORT.matchEntire(it) }
                .filterNot { it.groupValues[2].startsWith(OUTPUT_PORT) }
                .map { domainOf(file) to it.groupValues[1] }
                .filter { (from, to) -> from != to }
        }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }

    private fun cycles(edges: Map<String, Set<String>>): List<List<String>> =
        edges.keys.mapNotNull { start -> pathBack(start, start, edges, mutableSetOf()) }

    private fun pathBack(
        node: String,
        start: String,
        edges: Map<String, Set<String>>,
        seen: MutableSet<String>
    ): List<String>? {
        for (next in edges[node].orEmpty()) {
            if (next == start) return listOf(node, start)
            if (seen.add(next)) pathBack(next, start, edges, seen)?.let { return listOf(node) + it }
        }
        return null
    }

    private fun layerSources(layer: String): List<Path> = Files.walk(SOURCE_ROOT).use { paths ->
        paths.filter { Files.isRegularFile(it) && it.toString().endsWith(".kt") && layerOf(it) == layer }.toList()
    }

    private fun imports(file: Path): List<String> =
        Files.readAllLines(file, UTF_8).filter { it.startsWith("import ") }
            .map { it.removePrefix("import ").substringBefore(" as ").trim() }

    private fun domainOf(file: Path): String = SOURCE_ROOT.relativize(file).getName(0).toString()

    private fun layerOf(file: Path): String? =
        SOURCE_ROOT.relativize(file).takeIf { it.nameCount > 2 }?.getName(1)?.toString()

    private fun relative(file: Path): String = SOURCE_ROOT.relativize(file).joinToString("/")

    private companion object {
        val SOURCE_ROOT: Path = Path.of("src/main/kotlin/com/example/mykku")
        const val APPLICATION = "application"
        const val DOMAIN = "domain"
        const val OUTPUT_PORT = "port.output."
        const val BASE = "com\\.example\\.mykku"
        val ADAPTER_IMPORT = Regex("$BASE\\.[a-z]+\\.adapter\\..*")
        val WEB_IMPORT = Regex("(org\\.springframework\\.(web|http)|jakarta\\.servlet)\\..*")
        val DOMAIN_FORBIDDEN =
            Regex("($BASE\\.[a-z]+\\.(application|adapter)|org\\.springframework|jakarta\\.persistence)\\..*")
        val INPUT_PORT_IMPORT = Regex("$BASE\\.([a-z]+)\\.application\\.port\\.input\\..*")
        val USECASE_IMPORT = Regex("$BASE\\.([a-z]+)\\.application\\.usecase\\..*")
        val APPLICATION_IMPORT = Regex("$BASE\\.([a-z]+)\\.application\\.(.*)")
        const val COMMENT_USECASE = "com.example.mykku.comment.application.usecase"
        const val MEMBER_USECASE = "com.example.mykku.member.application.usecase"
        const val ROLE_USECASE = "com.example.mykku.role.application.usecase"
        val SHARED_READERS = setOf(
            "comment <- $MEMBER_USECASE.MemberRoleReader",
            "dailymessage <- $COMMENT_USECASE.CommentResultReader",
            "dailymessage <- $COMMENT_USECASE.CommentSubtree",
            "feed <- $COMMENT_USECASE.CommentResultReader",
            "feed <- $COMMENT_USECASE.CommentSubtree",
            "feed <- $MEMBER_USECASE.MemberRoleReader",
            "feed <- $ROLE_USECASE.RepresentativeRoleReader",
            "member <- $ROLE_USECASE.RepresentativeRoleReader"
        )
        const val GUIDE = "CLAUDE.md 계층 규칙: 다른 도메인 기능은 출력 포트(소비 측 포트 + 위임 어댑터, D20)로 쓴다"
    }
}
