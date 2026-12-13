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
        val documented = documentedRows().associateBy { it.code }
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
        val ERROR_CODES_DOC: Path = Path.of("docs/ERROR_CODES.md")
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
