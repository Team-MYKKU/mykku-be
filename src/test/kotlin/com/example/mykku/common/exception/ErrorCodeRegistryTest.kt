package com.example.mykku.common.exception

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.type.filter.AssignableTypeFilter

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

    private interface ScanProbe

    private enum class AbstractMemberProbe : ScanProbe {
        ONLY {
            override fun label(): String = "only"
        };

        abstract fun label(): String
    }
}
