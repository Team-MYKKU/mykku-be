package com.example.mykku.common.exception

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.type.filter.AssignableTypeFilter
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("ErrorCodeRegistry 테스트")
class ErrorCodeRegistryTest {

    @Test
    @DisplayName("등록된 에러 코드 문자열은 서로 겹치지 않는다")
    fun `에러 코드 중복 없음`() {
        val codes = ErrorCodeRegistry.getAllErrorCodes().map { it.code }

        assertThat(codes).doesNotHaveDuplicates()
    }

    @Test
    @DisplayName("DomainErrorCode를 구현한 모든 enum 상수의 (name, code) 묶음은 레지스트리에 등록된 묶음과 집합·개수가 같다")
    fun `모든 에러 코드 enum 등록`() {
        val registered = ErrorCodeRegistry.getAllErrorCodes().map { it.name to it.code }

        val declared = enumsAssignableTo(DomainErrorCode::class.java).flatMap { enumClass ->
            enumClass.enumConstants.map { (it as DomainErrorCode).name to it.code }
        }

        assertThat(declared).isNotEmpty
        assertThat(declared.toSet()).isEqualTo(registered.toSet())
        assertThat(declared).hasSameSizeAs(registered)
    }

    @Test
    @DisplayName("ERROR_CODES.md 표의 코드·이름·HTTP 상태는 공개 목록과 같고, 메시지 열은 목록의 message로 시작한다")
    fun `문서 표는 공개 목록과 같다`() {
        val rows = documentedRows()
        assertThat(rows.map { it.code }).doesNotHaveDuplicates()
        val documented = rows.associateBy { it.code }
        val registered = ErrorCodeRegistry.getAllErrorCodes()

        assertThat(documented.keys).containsExactlyInAnyOrderElementsOf(registered.map { it.code })
        registered.forEach { info ->
            val row = documented.getValue(info.code)
            assertThat(row.name to row.status).`as`(info.code).isEqualTo(info.name to info.status)
            assertThat(row.message).`as`(info.code).startsWith(info.message)
        }
    }

    @Test
    @DisplayName("도메인 코드는 번호 대역과 HTTP 상태가 맞고, 어긋나는 코드는 역사적 예외 목록과 같다")
    fun `번호 대역 규칙과 역사적 예외`() {
        val mismatched = ErrorCodeRegistry.getAllErrorCodes()
            .filterNot { it.domain == "common" }
            .filterNot { it.status in BAND_STATUSES.getValue(it.code.first { c -> c.isDigit() }) }
            .associate { it.code to it.status }

        assertThat(mismatched).isEqualTo(HISTORICAL_BAND_EXCEPTIONS)
    }

    @Test
    @DisplayName("운영 코드가 참조하지 않는 에러 코드는 허용 목록과 같다 (새로 생기면 쓰거나 문서와 목록에 적는다)")
    fun `참조 없는 에러 코드 허용 목록`() {
        val sources = Files.walk(MAIN_SOURCE_ROOT).use { paths ->
            paths.filter { it.toString().endsWith(".kt") }.toList().associateWith { Files.readString(it) }
        }

        val callSites = sources.values.joinToString("\n")

        val unreferenced = enumsAssignableTo(DomainErrorCode::class.java).flatMap { enumClass ->
            val declaration = Regex("""\benum class ${enumClass.simpleName}\b""")
            val others = sources.values.filterNot { declaration.containsMatchIn(it) }
            enumClass.enumConstants.map { it as DomainErrorCode }
                .filterNot { constant ->
                    val reference = "${enumClass.simpleName}.${constant.name}"
                    others.any { isUsedIn(it, reference, callSites) }
                }
                .map { it.code }
        }

        assertThat(unreferenced).containsExactlyInAnyOrderElementsOf(NOT_THROWN)
    }

    @Test
    @DisplayName("ERROR_CODES.md에서 '현재 반환되지 않음'으로 표시한 코드는 던지는 곳이 없는 코드와 다른 응답에 가려지는 코드다")
    fun `문서의 현재 반환되지 않음 표시`() {
        val marked = documentedRows().filter { NOT_RETURNED_MARK in it.message }.map { it.code }

        assertThat(marked).containsExactlyInAnyOrderElementsOf(NOT_THROWN + SHADOWED)
    }

    /**
     * 예외 클래스 파일 안의 참조는 그 참조가 든 팩토리가 운영 코드에서 호출될 때만 사용으로 센다.
     * 팩토리 밖(생성자 기본값 등)의 참조와 다른 파일의 참조는 그대로 사용으로 센다.
     */
    private fun isUsedIn(source: String, constant: String, callSites: String): Boolean {
        val reference = Regex("""\b${Regex.escape(constant)}\b""")
        if (!reference.containsMatchIn(source)) return false
        val exceptionName = EXCEPTION_CLASS.find(source)?.groupValues?.get(1) ?: return true

        val chunks = source.split(FUNCTION_START)
        return chunks.withIndex().any { (index, chunk) ->
            val factory = FUNCTION_NAME.find(chunk)?.groupValues?.get(1)
            reference.containsMatchIn(chunk) &&
                (index == 0 || factory == null || Regex("""\b$exceptionName\.$factory\(""").containsMatchIn(callSites))
        }
    }

    private data class DocumentedRow(val code: String, val name: String, val status: Int, val message: String)

    private fun documentedRows(): List<DocumentedRow> =
        Files.readAllLines(ERROR_CODES_DOC).mapNotNull { line ->
            DOC_ROW.matchEntire(line)?.destructured?.let { (code, name, status, message) ->
                DocumentedRow(code, name, status.toInt(), message.trim())
            }
        }

    @Test
    @DisplayName("추상 멤버가 있어 상수마다 서브클래스가 생기는 enum도 스캔 결과에서 빠지지 않는다")
    fun `추상 멤버를 가진 enum도 스캔한다`() {
        assertThat(enumsAssignableTo(ScanProbe::class.java)).containsExactly(AbstractMemberProbe::class.java)
    }

    private fun enumsAssignableTo(type: Class<*>): List<Class<*>> {
        val scanner = object : ClassPathScanningCandidateComponentProvider(false) {
            override fun isCandidateComponent(beanDefinition: AnnotatedBeanDefinition): Boolean =
                beanDefinition.metadata.isIndependent
        }
        scanner.addIncludeFilter(AssignableTypeFilter(type))
        return scanner.findCandidateComponents("com.example.mykku")
            .map { Class.forName(it.beanClassName) }
            .filter { it.isEnum }
    }

    private companion object {
        val MAIN_SOURCE_ROOT: Path = Path.of("src/main/kotlin")
        val ERROR_CODES_DOC: Path = Path.of("docs/ERROR_CODES.md")
        const val NOT_RETURNED_MARK = "현재 반환되지 않음"
        val EXCEPTION_CLASS = Regex("""\bclass (\w+)\([^)]*\)\s*:\s*BaseDomainException\(""")
        val FUNCTION_START = Regex("""\n\s*(?=fun )""")
        val FUNCTION_NAME = Regex("""^fun (\w+)\(""")

        // 상수는 공개 목록에 남기고(번호 재사용 금지) 던지는 곳은 없다. 연결하면 여기서 빼고 문서 표시도 지운다
        val NOT_THROWN = listOf(
            "AD001", "AD102", "AD201", "AD401", "AU401", "BL002", "CN107", "CN301", "EM501", "EV303", "FN002",
            "IM105", "NF002", "NF003", "NF101", "NF102", "NF401", "PR101", "PR102", "PR103", "PR104",
            "RL101", "RL103", "RL104",
        )

        // 던지는 곳은 있지만 앞에서 다른 응답이 먼저 나간다: C102(정렬 방향을 받는 API 없음), CN106(요청 검증 C101),
        // IM102(업로드 한도 413 C205)
        val SHADOWED = listOf("C102", "CN106", "IM102")
        val DOC_ROW = Regex("""\|\s*([A-Z]+\d{3})\s*\|\s*(\w+)\s*\|\s*(\d{3})\s*\|(.*)\|\s*""")

        // ERROR_CODES.md '번호 체계'. 첫 숫자 → 허용 HTTP 상태
        val BAND_STATUSES = mapOf(
            '0' to setOf(404),
            '1' to setOf(400),
            '2' to setOf(401, 403),
            '3' to setOf(409),
            '4' to setOf(500, 503),
            '5' to setOf(429),
        )

        // 대역과 상태가 다른 기존 코드. 상태·코드는 그대로 두고, 여기에 새 코드를 더하지 않는다
        val HISTORICAL_BAND_EXCEPTIONS = mapOf(
            "EV302" to 404,
            "EV303" to 400,
            "EV401" to 400,
            "EV402" to 400,
            "EV403" to 400,
            "EV404" to 404,
        )
    }

    private interface ScanProbe

    private enum class AbstractMemberProbe : ScanProbe {
        ONLY {
            override fun label(): String = "only"
        };

        abstract fun label(): String
    }
}
