package com.example.mykku.common.domain

import com.example.mykku.email.dto.ResetPasswordRequest
import com.example.mykku.email.dto.SignupRequest
import com.example.mykku.member.adapter.input.web.dto.ChangePasswordRequest
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.reflect.KClass

@DisplayName("비밀번호 정책 상수 - 조합한 정규식·메시지와 세 DTO의 제약이 상수 추출 전 리터럴과 바이트가 같다 (MAINT-30)")
class PasswordPolicyTest {

    @Test
    fun `가입·재설정 정규식과 변경 정규식은 상수 추출 전 리터럴과 같다`() {
        assertThat(PasswordPolicy.EMAIL_AUTH_REGEX).isEqualTo(EMAIL_AUTH_REGEX_LITERAL)
        assertThat(PasswordPolicy.CHANGE_REGEX).isEqualTo(CHANGE_REGEX_LITERAL)
        assertThat(PasswordPolicy.EMAIL_AUTH_REGEX.toByteArray()).isEqualTo(EMAIL_AUTH_REGEX_LITERAL.toByteArray())
        assertThat(PasswordPolicy.CHANGE_REGEX.toByteArray()).isEqualTo(CHANGE_REGEX_LITERAL.toByteArray())
    }

    @Test
    fun `최소 길이·특수문자 집합·메시지는 상수 추출 전 값과 같다`() {
        assertThat(PasswordPolicy.MIN_LENGTH).isEqualTo(8)
        assertThat(PasswordPolicy.SPECIAL_CHARACTERS).isEqualTo("@$!%*#?&")
        assertThat(PasswordPolicy.SIZE_MESSAGE).isEqualTo(SIZE_MESSAGE_LITERAL)
        assertThat(PasswordPolicy.EMAIL_AUTH_PATTERN_MESSAGE).isEqualTo(EMAIL_AUTH_PATTERN_MESSAGE_LITERAL)
        assertThat(PasswordPolicy.CHANGE_PATTERN_MESSAGE).isEqualTo(CHANGE_PATTERN_MESSAGE_LITERAL)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("passwordFields")
    fun `세 DTO의 비밀번호 필드는 제약 구성과 정규식·플래그·메시지가 상수 추출 전과 같다`(field: PasswordField) {
        val annotations = field.type.java.getDeclaredField(field.name).annotations

        assertThat(annotations.map { it.annotationClass }).containsExactlyInAnyOrderElementsOf(field.constraints)
        assertThat(annotations.filterIsInstance<NotBlank>().single().message).isEqualTo(field.notBlankMessage)
        val pattern = annotations.filterIsInstance<Pattern>().single()
        assertThat(pattern.regexp).isEqualTo(field.regexp)
        assertThat(pattern.flags).isEmpty()
        assertThat(pattern.message).isEqualTo(field.patternMessage)
        annotations.filterIsInstance<Size>().forEach {
            assertThat(listOf(it.min, it.max, it.message)).containsExactly(8, Int.MAX_VALUE, SIZE_MESSAGE_LITERAL)
        }
    }

    data class PasswordField(
        val type: KClass<*>,
        val name: String,
        val constraints: List<KClass<out Annotation>>,
        val notBlankMessage: String,
        val regexp: String,
        val patternMessage: String
    ) {
        override fun toString(): String = "${type.simpleName}.$name"
    }

    companion object {
        private const val EMAIL_AUTH_REGEX_LITERAL = "^(?=.*[A-Za-z])(?=.*\\d)(?=.*[@$!%*#?&])[A-Za-z\\d@$!%*#?&]+$"
        private const val CHANGE_REGEX_LITERAL = "^(?=.*[A-Za-z])(?=.*\\d)(?=.*[@$!%*#?&])[A-Za-z\\d@$!%*#?&]{8,}$"
        private const val SIZE_MESSAGE_LITERAL = "비밀번호는 최소 8자 이상이어야 합니다"
        private const val EMAIL_AUTH_PATTERN_MESSAGE_LITERAL = "비밀번호는 영문, 숫자, 특수문자를 모두 포함해야 합니다"
        private const val CHANGE_PATTERN_MESSAGE_LITERAL = "비밀번호는 8자 이상, 영문, 숫자, 특수문자를 포함해야 합니다"
        private val EMAIL_AUTH_CONSTRAINTS = listOf(NotBlank::class, Size::class, Pattern::class)

        @JvmStatic
        fun passwordFields(): List<PasswordField> = listOf(
            PasswordField(
                SignupRequest::class, "password", EMAIL_AUTH_CONSTRAINTS, "비밀번호는 필수입니다",
                EMAIL_AUTH_REGEX_LITERAL, EMAIL_AUTH_PATTERN_MESSAGE_LITERAL
            ),
            PasswordField(
                ResetPasswordRequest::class, "newPassword", EMAIL_AUTH_CONSTRAINTS, "새 비밀번호는 필수입니다",
                EMAIL_AUTH_REGEX_LITERAL, EMAIL_AUTH_PATTERN_MESSAGE_LITERAL
            ),
            PasswordField(
                ChangePasswordRequest::class, "newPassword", listOf(NotBlank::class, Pattern::class),
                "새 비밀번호는 필수입니다", CHANGE_REGEX_LITERAL, CHANGE_PATTERN_MESSAGE_LITERAL
            )
        )
    }
}
